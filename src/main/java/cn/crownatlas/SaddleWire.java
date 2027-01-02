package cn.crownatlas;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Only the server selects a horse, asks its price and names its owner. */
final class SaddleWire {
    private SaddleWire(){}
    private static final String VERSION="3";
    private static final SimpleChannel WIRE=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("crownatlas:saddle"),()->VERSION,VERSION::equals,VERSION::equals);
    static final String PREFIX="journey.crownatlas.saddle.";
    static Component msg(String key,Object...args){return Component.translatable(PREFIX+key,args);}

    record Offer(long token,int actor,UUID horse,long cash,int price){}
    private record Choice(long token,boolean buy){}
    private record Pending(Offer offer,long until){}
    private static final Map<ServerPlayer,Pending> pending=new WeakHashMap<>();

    static void register(){
        WIRE.registerMessage(0,Offer.class,(m,b)->{
            b.writeLong(m.token);b.writeVarInt(m.actor);b.writeUUID(m.horse);b.writeVarLong(m.cash);b.writeVarInt(m.price);
        },b->new Offer(b.readLong(),b.readVarInt(),b.readUUID(),b.readVarLong(),b.readVarInt()),(m,source)->{
            var ctx=source.get();ctx.enqueueWork(()->SaddleClient.open(m));ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(1,Choice.class,(m,b)->{b.writeLong(m.token);b.writeBoolean(m.buy);},
                b->new Choice(b.readLong(),b.readBoolean()),(m,source)->{
                    var ctx=source.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->accept(p,m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        SaddleFreightWire.register(WIRE);
        LandTradeWire.register(WIRE);
    }
    static void choose(Offer offer,boolean buy){WIRE.sendToServer(new Choice(offer.token,buy));}

    static void show(ServerPlayer p,Horse horse){
        if(!SaddleYard.local(p,horse))return;
        var book=VoyageBook.get(p.serverLevel());
        if(book.locked()){EscortWire.tell(p,"broken");return;}
        if(!SaddleYard.available(p,book)){p.displayClientMessage(msg("blocked"),true);return;}
        var offer=new Offer(ThreadLocalRandom.current().nextLong(),horse.getId(),horse.getUUID(),
                book.coins(p.getUUID()),SaddleBook.PRICE);
        pending.put(p,new Pending(offer,p.serverLevel().getGameTime()+800));
        WIRE.send(PacketDistributor.PLAYER.with(()->p),offer);
    }
    private static void accept(ServerPlayer p,Choice choice){
        var q=pending.get(p);
        if(q==null||q.offer.token!=choice.token)return;
        pending.remove(p);
        if(!choice.buy)return;
        var level=p.serverLevel();
        if(level.getGameTime()>=q.until||!SaddleYard.buy(p,q.offer)){
            p.displayClientMessage(msg("expired"),true);
            return;
        }
        FreightWire.sync(p);
        p.displayClientMessage(msg("done",VoyageBook.get(level).coins(p.getUUID())),false);
        p.displayClientMessage(SaddleYard.gold(p.position())?msg("gold.first"):LandTradeWire.msg("first"),false);
    }
}
