package cn.crownatlas;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.MarchDelivery.*;

/** One conversation, one server quote, one possible change of custody.
 * Closing the desk, buying a ticket or arriving never signs for a parcel. */
final class MarchWire {
    private MarchWire(){}
    private record Choice(long token){}
    private record Pending(long token,int actor,UUID npc,int session,String identity,long until,Quote quote){}
    private static final Map<ServerPlayer,Pending> pending=new WeakHashMap<>();
    private static SimpleChannel wire;

    static void put(FriendlyByteBuf b,Ticket t){b.writeEnum(t.kind()).writeVarInt(t.pay());}
    static Ticket get(FriendlyByteBuf b){return new Ticket(b.readEnum(Kind.class),b.readVarInt());}
    static Component msg(String key,Object... args){return Waystation.msg("march."+key,args);}
    static Component carry(Ticket t){
        return terms(t,false);
    }
    private static Component terms(Ticket t,boolean offer){
        var key=t.kind()==Kind.CANVAS?(offer?"canvasOffer":"canvasCarry"):(offer?"offer":"carry");
        return msg(key,msg(t.kind().key),Waystation.coachName(t.kind().destination),t.pay());
    }
    record Offer(Ticket ticket,Action action,long token){
        Offer {
            if(token<0||action.enabled()!=(token!=0))throw new IllegalArgumentException("invalid parcel offer");
        }
        static void write(FriendlyByteBuf b,Offer o){
            put(b,o.ticket);b.writeEnum(o.action).writeVarLong(o.token);
        }
        static Offer read(FriendlyByteBuf b){return new Offer(get(b),b.readEnum(Action.class),b.readVarLong());}
        Component note(){
            return switch(action){
                case TAKE->terms(ticket,true);
                case RETURN->carry(ticket);
                case CLOSED->RationWire.msg("closed");
                case DONE->msg("done");
                case BUSY->msg("busy");
                case OVERFLOW->RationWire.msg("overflow");
                case DELIVER->msg("deliver",msg(ticket.kind().key),ticket.pay());
            };
        }
        Component button(){
            return switch(action){
                case TAKE->msg("take",msg(ticket.kind().key));
                case RETURN->msg("return",msg(ticket.kind().key));
                default->note();
            };
        }
    }
    static void register(SimpleChannel channel){
        wire=channel;
        channel.registerMessage(33,Choice.class,(m,b)->b.writeVarLong(m.token),b->new Choice(b.readVarLong()),
                (m,s)->{
                    var ctx=s.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->accept(p,m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void release(ServerPlayer p){pending.remove(p);}
    static void choose(Offer offer){if(offer.action.enabled())wire.sendToServer(new Choice(offer.token));}

    // Validate the measured position, not just the NPC's display name.
    private static boolean present(ServerPlayer p,Wayfarer w,boolean driver){
        if(p.serverLevel().dimension()!=Level.OVERWORLD||p.isPassenger()||p.isSleeping())return false;
        return driver?Waystation.driver(p,w):RationWire.atCounter(p,w);
    }
    static Offer view(ServerPlayer p,Wayfarer w){
        var id=w.identity();
        boolean driver=Kind.coach(id);
        if(!driver&&Kind.seller(id)==null)return null;
        if(!present(p,w,driver))return null;
        var level=p.serverLevel();
        var b=VoyageBook.get(level);
        var q=b.parcels.quote(b,p.getUUID(),id,driver||RationWire.open(p,w),level.getDayTime());
        if(q==null)return null;
        long token=q.action().enabled()?ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE):0;
        if(token!=0)pending.put(p,new Pending(token,w.getId(),w.getUUID(),w.conversation(),id,
                level.getGameTime()+880,q));
        return new Offer(q.ticket(),q.action(),token);
    }
    private static void accept(ServerPlayer p,Choice choice){
        var a=pending.get(p);
        if(a==null||a.token!=choice.token)return;
        pending.remove(p);
        Waystation.release(p);
        var level=p.serverLevel();var b=VoyageBook.get(level);
        // White Sail's coachman is the *sender*. Both ends must still be
        // standing at their assigned coach, including a returned roll.
        boolean driver=Kind.coach(a.identity);
        if(!(level.getEntity(a.actor) instanceof Wayfarer w)||!w.getUUID().equals(a.npc)||
                !a.identity.equals(w.identity())||w.conversation()!=a.session||!w.speakingTo(p)){
            p.displayClientMessage(msg("stale"),true);
            return;
        }
        try{
            if(level.getGameTime()>=a.until||!present(p,w,driver)||
                    !b.parcels.commit(b,p.getUUID(),a.identity,driver||RationWire.open(p,w),level.getDayTime(),a.quote)){
                p.displayClientMessage(msg("stale"),true);
                return;
            }
        }finally{w.endConversation();}
        FreightWire.sync(p);
        var ticket=a.quote.ticket();
        var name=msg(ticket.kind().key);
        p.displayClientMessage(switch(a.quote.action()){
            case TAKE->carry(ticket);
            case RETURN->msg("returned",name);
            case DELIVER->msg("paid",name,ticket.pay(),b.coins(p.getUUID()));
            default->throw new IllegalStateException("inactive parcel offer");
        },false);
        if(a.quote.action()==Action.TAKE&&ticket.kind()==Kind.CANVAS)
            p.displayClientMessage(msg("route",Component.keybind("key.sneak"),
                    Component.keybind("journey.crownatlas.openChart")),false);
        if(ticket.kind()==Kind.SEED){
            if(a.quote.action()==Action.TAKE){
                p.displayClientMessage(Waystation.msg("rally.east"),false);
                if(b.coins(p.getUUID())>=SaddleBook.PRICE-ticket.pay()&&SaddleYard.canSuggest(p,b))
                    p.displayClientMessage(SaddleWire.msg("gold.seed",SaddleBook.PRICE,ticket.pay()),false);
            }
            if(a.quote.action()==Action.DELIVER){
                p.displayClientMessage(Waystation.msg("rally.gold",Waystation.fare(123,134)),false);
                if(SaddleYard.canSuggest(p,b))
                    p.displayClientMessage(SaddleWire.msg("gold.post",SaddleBook.PRICE),false);
            }
        }
    }
}
