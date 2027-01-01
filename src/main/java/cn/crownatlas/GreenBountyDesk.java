package cn.crownatlas;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Only Bernard's current listener can act on a quoted band. An inquiry
 * replaces the previous offer without signing on or collecting silver. */
final class GreenBountyDesk {
    private GreenBountyDesk(){}
    private static SimpleChannel wire;
    private static long serial;
    private static final Map<Wayfarer,Pending> quotes=new WeakHashMap<>();
    private record Pending(int session,long token,GreenBounty.Offer offer){}
    enum Act { ASK, TAKE, COLLECT }

    private record Ask(int actor,UUID id,int session,int request,long token,Act act){
        void write(FriendlyByteBuf b){
            b.writeVarInt(actor).writeUUID(id).writeVarInt(session).writeVarInt(request).writeLong(token);
            b.writeEnum(act);
        }
        static Ask read(FriendlyByteBuf b){
            return new Ask(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarInt(),b.readLong(),b.readEnum(Act.class));
        }
    }
    record Page(int actor,UUID id,int session,int request,long token,GreenBounty.Status status){
        void write(FriendlyByteBuf b){
            b.writeVarInt(actor).writeUUID(id).writeVarInt(session).writeVarInt(request).writeLong(token);
            b.writeEnum(status);
        }
        static Page read(FriendlyByteBuf b){
            return new Page(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarInt(),b.readLong(),
                    b.readEnum(GreenBounty.Status.class));
        }
    }
    static void register(SimpleChannel channel){
        wire=channel;
        channel.registerMessage(35,Ask.class,Ask::write,Ask::read,(m,source)->{
            var ctx=source.get();var player=ctx.getSender();
            if(player!=null)ctx.enqueueWork(()->answer(player,m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(36,Page.class,Page::write,Page::read,(m,source)->{
            var ctx=source.get();
            ctx.enqueueWork(()->TravellerClient.bounty(m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void ask(Wayfarer w,int session,int request,Page seen,Act act){
        wire.sendToServer(new Ask(w.getId(),w.getUUID(),session,request,seen==null?0:seen.token,act));
    }
    private static void answer(ServerPlayer p,Ask m){
        var w=GrainDesk.speaker(p,m.actor,m.id,m.session);
        var l=p.serverLevel();
        if(w==null||p.isPassenger()||p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL||
                l.dimension()!=Level.OVERWORLD||!RoadCamp.single(l))return;
        var book=VoyageBook.get(l);
        var camp=RoadCamp.get(l);
        var who=p.getUUID();
        long now=l.getGameTime();
        boolean paid=false;
        if(m.act==Act.ASK){
            if(m.token!=0)return;
            quotes.remove(w);
        }else{
            var pending=quotes.get(w);
            if(pending==null||pending.session!=m.session||pending.token!=m.token||
                    !pending.offer.owner().equals(who))return;
            quotes.remove(w);
            if(m.act==Act.TAKE)GreenBounty.accept(book,camp,who,pending.offer,now);
            else if(GreenBounty.collect(book,camp,who,pending.offer,now)){
                paid=true;
                FreightWire.sync(p);
            }
        }
        var status=paid?GreenBounty.Status.PAID:GreenBounty.status(book,camp,who);
        var offer=paid?null:GreenBounty.quote(book,camp,who);
        long token=offer==null?0:++serial;
        if(offer!=null)quotes.put(w,new Pending(m.session,token,offer));
        wire.send(PacketDistributor.PLAYER.with(()->p),new Page(m.actor,m.id,m.session,m.request,token,status));
    }
}
