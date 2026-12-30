package cn.crownatlas;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.Waystation.msg;

/** A live, face-to-face decision. Only the scene actually holding the
 * merchant's ticket can call for help or remove part of this load. */
final class BridgeWire {
    private BridgeWire(){}
    enum State {
        ROAD("greet"),WOODS("forest"),ALARM("alarm"),BACK("return"),ROBBED("robbed"),ARRIVED("arrived");
        final String line;
        State(String line){this.line=line;}
    }
    record Offer(int actor,UUID id,int session,State state,long token){}
    private record Pending(Offer offer,BridgeConsignment.Ticket ticket){}
    private record Choice(long token,boolean take){}
    private static final Map<ServerPlayer,Pending> offers=new WeakHashMap<>();
    private static SimpleChannel channel;
    static void register(SimpleChannel wire){
        channel=wire;
        wire.registerMessage(20,Offer.class,(m,b)->b.writeVarInt(m.actor).writeUUID(m.id)
                        .writeVarInt(m.session).writeEnum(m.state).writeLong(m.token),
                b->new Offer(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readEnum(State.class),b.readLong()),
                (m,src)->{
                    var ctx=src.get();
                    ctx.enqueueWork(()->TravellerClient.bridge(m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        wire.registerMessage(21,Choice.class,(m,b)->b.writeLong(m.token).writeBoolean(m.take),
                b->new Choice(b.readLong(),b.readBoolean()),(m,src)->{
                    var ctx=src.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->accept(p,m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void release(ServerPlayer p){offers.remove(p);}
    static void choose(Offer m,boolean take){channel.sendToServer(new Choice(m.token,take));}
    private static boolean valid(ServerPlayer p,Wayfarer w,VoyageBook book){
        var l=p.serverLevel();
        return RoadCamp.single(l)&&!book.locked()&&book.bridge.party.merchant()==w&&w!=null&&
                p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&!p.hasDisconnected()&&
                w.level()==l&&w.isAlive()&&!w.isRemoved()&&w.speakingTo(p)&&
                l.getEntity(w.getUUID())==w&&l.isPositionEntityTicking(w.blockPosition())&&
                p.distanceToSqr(w)<=25&&w.hasLineOfSight(p)&&p.hasLineOfSight(w);
    }
    static State state(BridgeJourney road){
        if(road.robbed())return State.ROBBED;
        return switch(road.trip().stage()){
            case INTERCEPTED->State.ALARM;
            case RETURNING,RETREATED,LOST->State.BACK;
            case DELIVERED->State.ARRIVED;
            default->road.trip().plan().woods()?State.WOODS:State.ROAD;
        };
    }
    private static boolean actionable(ServerPlayer p,VoyageBook book){
        var l=p.serverLevel();
        return !p.isCreative()&&!p.isPassenger()&&!p.isSleeping()&&p.onGround()&&
                !book.escorts.active(p.getUUID())&&RoadCamp.get(l).count()>0&&
                book.bridge.journey.canTake(l.getGameTime());
    }
    static void show(ServerPlayer p,Wayfarer w){
        var l=p.serverLevel();var book=VoyageBook.get(l);
        if(!valid(p,w,book)){w.endConversation();return;}
        var road=book.bridge.journey;
        long token=actionable(p,book)?ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE):0;
        var offer=new Offer(w.getId(),w.getUUID(),w.conversation(),state(road),token);
        if(token!=0)offers.put(p,new Pending(offer,road.trip().ticket()));
        channel.send(PacketDistributor.PLAYER.with(()->p),offer);
    }
    private static void accept(ServerPlayer p,Choice answer){
        var q=offers.get(p);
        if(q==null||answer.token!=q.offer.token)return;
        release(p);
        var l=p.serverLevel();var book=VoyageBook.get(l);
        var w=book.bridge.party.merchant();
        var j=book.bridge.journey;
        if(!valid(p,w,book)||w.getId()!=q.offer.actor||!w.getUUID().equals(q.offer.id)||
                w.conversation()!=q.offer.session||!actionable(p,book)||j.trip().ticket()!=q.ticket){
            p.displayClientMessage(msg("bridge.stale"),false);
            return;
        }
        if(answer.take){
            if(!book.bridge.take(book,p.getUUID(),q.ticket,l.getGameTime())){
                p.displayClientMessage(msg("bridge.stale"),false);return;
            }
            p.displayClientMessage(msg("bridge.taken",2,2),false);
        }
        // This is the existing party at the fire. No second gang, remote
        // wanted flag or automatic victory is created by the conversation.
        book.march.ringAlarm(l.getGameTime());
        w.endConversation();
    }
}
