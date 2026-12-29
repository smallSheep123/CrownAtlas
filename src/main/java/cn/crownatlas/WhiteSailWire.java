package cn.crownatlas;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.WhiteSailRelay.*;

/** Extra packets on the conversation channel. A request names a live
 * conversation or a receipt, never a payee, position or payment amount. */
final class WhiteSailWire {
    private WhiteSailWire(){}
    private static SimpleChannel wire;
    private record Choice(int id,UUID uuid,int session,long serial,Action action){}
    private record Drop(long serial){}
    record Update(UUID player,Marker marker,Result result){}

    static void writeOffer(FriendlyByteBuf b,Offer offer){
        b.writeEnum(offer.action()).writeEnum(offer.kind()).writeVarLong(offer.serial());
    }
    static Offer readOffer(FriendlyByteBuf b){
        return new Offer(b.readEnum(Action.class),b.readEnum(QuayRelay.Kind.class),b.readVarLong());
    }
    static void writeUpdate(FriendlyByteBuf b,Update state){
        b.writeUUID(state.player());
        b.writeNullable(state.marker(),(out,goal)->out.writeVarLong(goal.serial()).writeEnum(goal.kind()));
        b.writeNullable(state.result(),FriendlyByteBuf::writeEnum);
    }
    static Update readUpdate(FriendlyByteBuf b){
        return new Update(b.readUUID(),b.readNullable(in->
                new Marker(in.readVarLong(),in.readEnum(QuayRelay.Kind.class),POST)),b.readNullable(in->in.readEnum(Result.class)));
    }
    static void register(SimpleChannel channel){
        wire=channel;
        channel.registerMessage(2,Choice.class,
                (m,b)->b.writeVarInt(m.id).writeUUID(m.uuid).writeVarInt(m.session).writeVarLong(m.serial).writeEnum(m.action),
                b->new Choice(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarLong(),b.readEnum(Action.class)),
                (m,s)->{
                    var ctx=s.get();
                    var player=ctx.getSender();
                    if(player!=null)ctx.enqueueWork(()->{
                        if(player.level().getEntity(m.id) instanceof Wayfarer actor&&actor.getUUID().equals(m.uuid))
                            sync(player,reply(player,actor,m.session,m.serial,m.action));
                    });
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(3,Drop.class,(m,b)->b.writeVarLong(m.serial),b->new Drop(b.readVarLong()),
                (m,s)->{
                    var ctx=s.get();
                    var player=ctx.getSender();
                    if(player!=null)ctx.enqueueWork(()->sync(player,deposit(player,m.serial)));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(4,Update.class,(m,b)->writeUpdate(b,m),WhiteSailWire::readUpdate,
                (m,s)->{
                    var ctx=s.get();
                    ctx.enqueueWork(()->WhiteSailClient.accept(m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e)->restore(e));
        bus.addListener((PlayerEvent.PlayerRespawnEvent e)->restore(e));
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->restore(e));
    }
    private static void restore(PlayerEvent event){
        if(event.getEntity() instanceof ServerPlayer p)sync(p,null);
    }
    private static void sync(ServerPlayer p,Result result){
        wire.send(PacketDistributor.PLAYER.with(()->p),new Update(p.getUUID(),marker(p),result));
    }
    static void choose(Wayfarer actor,int session,Offer offer){
        wire.sendToServer(new Choice(actor.getId(),actor.getUUID(),session,offer.serial(),offer.action()));
    }
    static void deliver(long serial){wire.sendToServer(new Drop(serial));}
}
