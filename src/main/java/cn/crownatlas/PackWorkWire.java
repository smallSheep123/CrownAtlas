package cn.crownatlas;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.PackWork.*;

/** The player may only reply to a live conversation. No packet specifies
 * a position, wallet, distance, reward or another player's identifier. */
final class PackWorkWire {
    private PackWorkWire(){}
    private static SimpleChannel wire;
    private record Reply(int id,UUID actor,int session,long leg,Choice action){}
    static void write(FriendlyByteBuf b,Offer offer){
        b.writeVarLong(offer.leg()).writeEnum(offer.choice()).writeByte(offer.remaining());
    }
    static Offer read(FriendlyByteBuf b){
        return new Offer(b.readVarLong(),b.readEnum(Choice.class),b.readUnsignedByte());
    }
    static void register(SimpleChannel channel){
        wire=channel;
        channel.registerMessage(8,Reply.class,(m,b)->b.writeVarInt(m.id).writeUUID(m.actor)
                .writeVarInt(m.session).writeVarLong(m.leg).writeEnum(m.action),
                b->new Reply(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarLong(),b.readEnum(Choice.class)),
                (m,s)->{
                    var ctx=s.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->answer(p,m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void choose(Wayfarer actor,int session,Offer offer){
        wire.sendToServer(new Reply(actor.getId(),actor.getUUID(),session,offer.leg(),offer.choice()));
    }
    static Component text(String key,Object...args){
        return Component.translatable("journey.crownatlas.packWork."+key,args);
    }
    private static boolean walking(ServerPlayer p){
        return p!=null&&p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&!p.isPassenger()&&
                !p.getAbilities().flying&&!p.isFallFlying()&&!p.isInWaterOrBubble();
    }
    static Offer view(ServerPlayer p,Wayfarer actor){
        if(!PackRoad.GUIDE.equals(actor.identity())||!walking(p)||!actor.speakingTo(p)||
                p.distanceToSqr(actor)>25||!p.hasLineOfSight(actor))return null;
        var level=p.serverLevel();
        if(level.dimension()!=Level.OVERWORLD||!(level.getChunkSource().getGenerator() instanceof MapGenerator))return null;
        var train=PackTrain.present(level);
        if(train==null||train.actor()!=actor||actor.level()!=level)return null;
        var book=VoyageBook.get(level);
        return book.locked()||book.assigned(p)||book.escorts.active(p.getUUID())||book.parcels.carrying(p.getUUID())?null:
                book.packWork.offer(p.getUUID(),train.leg(),train.marker(),train.moving());
    }
    private static void answer(ServerPlayer p,Reply m){
        var level=p.serverLevel();
        if(!(level.getEntity(m.id) instanceof Wayfarer actor)||!actor.getUUID().equals(m.actor)||
                actor.conversation()!=m.session||!actor.speakingTo(p)||!PackRoad.GUIDE.equals(actor.identity()))return;
        var offer=view(p,actor);
        var book=VoyageBook.get(level);var who=p.getUUID();
        if(offer==null||offer.leg()!=m.leg||offer.choice()!=m.action||
                m.action==Choice.CLAIM&&book.coins(who)>Long.MAX_VALUE-1024||
                !book.packWork.choose(who,offer,(int)Math.round(actor.getX()*100),level.getGameTime(),()->book.credit(who,PRICE))){
            p.displayClientMessage(text("unavailable"),true);
            return;
        }
        book.setDirty();actor.endConversation();
        p.displayClientMessage(switch(m.action){
            case TAKE -> text("accepted");
            case LEAVE -> text("left");
            case CLAIM -> text("paid",PRICE,book.coins(who));
        },true);
    }

    static void sample(ServerLevel level,VoyageBook book){
        var work=book.packWork;
        long now=level.getGameTime();
        if(book.locked()||work.helper()==null||now%4!=0)return;
        var p=level.getPlayerByUUID(work.helper());
        var train=PackTrain.present(level);
        ServerPlayer player=p instanceof ServerPlayer who?who:null;
        boolean near=walking(player)&&train!=null&&train.near(player)&&!book.assigned(player);
        int cm=0;
        if(near){
            var stats=player.getStats();
            long walk=(long)stats.getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM))
                    +stats.getValue(Stats.CUSTOM.get(Stats.SPRINT_ONE_CM))
                    +stats.getValue(Stats.CUSTOM.get(Stats.CROUCH_ONE_CM));
            cm=work.foot.read(now,player.getX(),player.getY(),player.getZ(),walk,
                    stats.getValue(Stats.CUSTOM.get(Stats.JUMP)),player.onGround());
        }
        Notice notice=work.observe(now,train==null?0:train.leg(),near,near?train.marker():0,
                near?(int)Math.round(player.getX()*100):0,cm,near&&train.offRoad(),near&&train.atShelter());
        if(near||notice!=Notice.NONE)book.setDirty();
        if(player==null||!player.isAlive()||notice==Notice.NONE)return;
        player.displayClientMessage(switch(notice){
            case READY -> text("ready");
            case PROGRESS -> text("progress",work.left());
            case TRAILING -> text("trailing",work.seconds(now));
            case LOST -> text("lost");
            case NONE -> throw new AssertionError();
        },true);
    }
}
