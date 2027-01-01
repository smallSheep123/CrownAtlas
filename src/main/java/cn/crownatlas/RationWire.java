package cn.crownatlas;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.Rations.*;

/** One offer per connected person. The client replies with a conversation
 * identifier, never a seller, price, inventory, command or account number. */
final class RationWire {
    private RationWire(){}
    private record Reply(int entity,UUID actor,int session,long token){}
    private record Quote(Reply reply,UUID buyer,String place,Offer offer,Ticket held,long revision,long day,long until){}
    private static final Map<ServerPlayer,Quote> pending=new WeakHashMap<>();
    private static SimpleChannel wire;
    static Component msg(String key,Object... args){
        return Component.translatable("journey.crownatlas.ration."+key,args);
    }
    static void write(FriendlyByteBuf b,Offer o){
        b.writeEnum(o.kind()).writeEnum(o.action()).writeVarLong(o.cash()).writeByte(o.left());b.writeVarLong(o.token());
    }
    static Offer read(FriendlyByteBuf b){
        return new Offer(b.readEnum(Kind.class),b.readEnum(Action.class),b.readVarLong(),b.readUnsignedByte(),b.readVarLong());
    }
    static void register(SimpleChannel channel){
        wire=channel;
        channel.registerMessage(9,Reply.class,(r,b)->b.writeVarInt(r.entity).writeUUID(r.actor)
                .writeVarInt(r.session).writeVarLong(r.token),
                b->new Reply(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarLong()),(reply,source)->{
                    var ctx=source.get();
                    var player=ctx.getSender();
                    if(player!=null)ctx.enqueueWork(()->accept(player,reply));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void choose(Wayfarer actor,int session,Offer offer){
        if(offer.action().enabled())wire.sendToServer(new Reply(actor.getId(),actor.getUUID(),session,offer.token()));
    }
    static void release(ServerPlayer p){pending.remove(p);}
    static boolean present(ServerPlayer p,Wayfarer w){
        return (DESTINATION.equals(w.identity())||Kind.from(w.identity())!=null)&&atCounter(p,w);
    }
    static boolean atCounter(ServerPlayer p,Wayfarer w){
        var level=p.serverLevel();
        if(!p.isAlive()||p.isSpectator()||p.isRemoved()||!w.isAlive()||w.isRemoved()||
                w.level()!=level||!w.speakingTo(p)||w.distanceToSqr(p)>25||
                !(level.getChunkSource().getGenerator() instanceof MapGenerator)||
                !level.isPositionEntityTicking(w.blockPosition())||!p.hasLineOfSight(w)||!w.hasLineOfSight(p)||
                !Wayfarer.stableId(level,w.identity()).equals(w.getUUID()))return false;
        if(DESTINATION.equals(w.identity())){
            var h=HarbourPlan.ALL[7];
            return FreightWire.port(w)==7&&w.distanceToSqr(h.x(-24,166),66,h.z(-24,166))<64*64;
        }
        if(w.role()!=Wayfarer.Role.TRAVELLER)return false;
        var district=StreetLife.counters(level);
        var keeper=district==null?null:district.present(w.identity());
        if(keeper==null||keeper.body.get()!=w||keeper.keeper==null)return false;
        var counter=keeper.route.stops()[keeper.keeper.counter()];
        return w.distanceToSqr(counter.x()+.5,counter.y(),counter.z()+.5)<6.5*6.5;
    }
    static boolean open(ServerPlayer p,Wayfarer w){
        if(DESTINATION.equals(w.identity()))return true;
        var level=p.serverLevel();
        var r=StreetLife.counters(level).present(w.identity());
        // TALK already replaced WORK before this offer. Use the real street
        // clock and foot position, not the portrait's animation state.
        return !r.keeper.closed(Math.floorMod(level.getDayTime(),24000))&&r.fleeUntil<=level.getGameTime()&&
                !(level.isRaining()&&r.keeper.roof())&&w.onGround()&&!w.isOnFire()&&w.hurtTime<=0;
    }
    static Offer view(ServerPlayer p,Wayfarer w){
        var place=w.identity();
        var kind=Kind.from(place);
        if(kind==null&&!DESTINATION.equals(place)||!present(p,w))return null;
        var level=p.serverLevel();
        var book=VoyageBook.get(level);
        var who=p.getUUID();
        long now=level.getGameTime();
        var store=book.rations;
        var ticket=store.ticket(who);
        if(kind==null&&ticket==null)return null;
        if(ticket!=null)kind=ticket.kind();
        long localClock=Math.max(0,level.getDayTime());
        var action=store.check(book,who,place,open(p,w),localClock);
        long token=action.enabled()?ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE):0;
        var offer=new Offer(kind,action,book.coins(who),store.left(kind,localClock),token);
        if(action.enabled())pending.put(p,new Quote(new Reply(w.getId(),w.getUUID(),w.conversation(),token),
                who,place,offer,ticket,store.revision(),store.day(localClock),now+900));
        return offer;
    }
    private static void accept(ServerPlayer p,Reply reply){
        var q=pending.get(p);
        if(q==null||!q.buyer.equals(p.getUUID())||!q.reply.equals(reply))return;
        pending.remove(p);
        var level=p.serverLevel();
        long now=level.getGameTime();
        if(!(level.getEntity(reply.entity) instanceof Wayfarer w)||!w.getUUID().equals(reply.actor)||
                !q.place.equals(w.identity())||w.conversation()!=reply.session||now>=q.until||!present(p,w)){
            p.displayClientMessage(msg("stale"),true);
            return;
        }
        var book=VoyageBook.get(level);
        var who=p.getUUID();
        long clock=Math.max(0,level.getDayTime());
        long revision=book.rations.currentQuote(who,q.offer,q.held,q.revision,clock);
        var action=book.rations.commit(book,who,q.place,open(p,w),clock,q.offer.action(),
                revision,q.day,q.offer.cash());
        if(action.enabled())FreightWire.sync(p);
        long cash=book.coins(who);
        Component result=switch(action){
            case BUY->msg("bought",msg(q.offer.kind().key),cash).copy().append(" ")
                    .append(msg("locate",Component.keybind("key.inventory")));
            case GIVE->msg("delivered",PAY,cash);
            case RETURN->msg("returned",PRICE,cash);
            default->msg(action==Action.CARRY?"stale":action.key);
        };
        // Only the buyer needs the inventory shortcut. The personal receipt
        // may wrap at small widths and is available again in chat history.
        p.displayClientMessage(result,action!=Action.BUY);
    }
}
