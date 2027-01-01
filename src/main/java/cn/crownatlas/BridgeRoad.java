package cn.crownatlas;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.BridgeConsignment.Stage.*;
import static cn.crownatlas.Waystation.msg;

/** Server-only link between the single grain ledger, the persistent picket
 * and the two visible bodies. Only nearby, ticking columns get actors. */
final class BridgeRoad {
    final BridgeJourney journey;
    final BridgeParty party=new BridgeParty();
    BridgeRoad(BirchOffice office){journey=new BridgeJourney(office);}

    private BridgeParty.Leg leg(long step){
        var trip=journey.trip();
        return new BridgeParty.Leg(trip.plan().batch(),trip.plan().woods(),trip.stage()==RETURNING,
                trip.plan().metres(step),trip.crew().get(0).hp()>0,trip.crew().get(1).hp()>0,
                trip.stage()!=DELIVERED&&trip.ledger().cart().units()>0);
    }
    Component notice(long now){
        var trip=journey.trip();
        if(trip==null)return null;
        return switch(trip.stage()){
            case ROAD->msg("bridge."+(now<trip.time()?"ready":trip.plan().woods()?"woods":"direct"));
            case INTERCEPTED->msg("bridge.blocked");
            case CLEAR->msg("bridge."+(trip.plan().woods()?"woods":"direct"));
            case RETURNING->msg("bridge.retreat");
            case RETREATED->trip.distributed()!=0?msg("works.office.aidPaid"):
                    msg("bridge.lostFew",trip.stolen(),trip.ledger().cart().units());
            case DELIVERED->trip.stolen()==0?msg("bridge.sold",trip.sold()):msg("bridge.short",trip.sold(),trip.stolen());
            case LOST->msg("bridge.lost");
        };
    }
    private static boolean outside(ServerPlayer p){
        return p.distanceToSqr(68,p.getY(),14)>202*202;
    }
    boolean take(VoyageBook book,java.util.UUID who,BridgeConsignment.Ticket ticket,long now){
        if(this!=book.bridge||book.locked()||who==null||book.coins(who)>Long.MAX_VALUE-2||
                !journey.take(ticket,now))return false;
        // Two missing sacks bought for one silver each. The new balance
        // and their removal are written in the same VoyageBook.
        book.credit(who,2);
        return true;
    }
    void tick(ServerLevel level,VoyageBook book){
        if(book.locked()||!RoadCamp.single(level)){
            if(party.merchant()!=null||party.mule()!=null)party.retire();
            return;
        }
        var player=level.players().get(0);
        long now=level.getGameTime(),clock=level.getDayTime();
        int guards=RoadCamp.get(level).count();
        if(guards<0)return;
        boolean far=outside(player);
        var trip=journey.trip();
        if(trip==null||journey.finished()){
            // The view of yesterday's unloaded wagon cannot veto a new
            // morning dispatch. Give the driver a short stop for conversation.
            if(now%20!=0||!journey.schedule(now,clock,guards,book.escorts.active(player.getUUID()),BridgeWarning.get(level))){
                if(trip!=null){
                    if(far){
                        if(party.merchant()!=null||party.mule()!=null)party.retire();
                    }else party.unloading(level,null,now-trip.time()>300);
                }
                return;
            }
            book.setDirty();
            trip=journey.trip();
        }
        boolean local=false,reached=false;
        if(far){
            if(party.merchant()!=null||party.mule()!=null)party.retire();
            if(now%20!=0&&trip.side()==BridgeConsignment.Side.DISTANT)return;
        }else if(party.unloading(level,trip.plan().batch(),true)){
            // Advance the clock with zero progress until the same pair
            // reaches the loading post, or passes completely out of view.
            local=true;
        }else{
            var from=leg(trip.progress());
            long step=journey.request(now);
            var to=step==trip.progress()?from:leg(step);
            var observed=party.tick(level,from,to);
            local=observed.local();
            reached=observed.reached(to);
        }
        boolean fitted=trip.stage()==INTERCEPTED&&guards>0&&book.works.office.protects(journey.loaded());
        if(!journey.tick(now,clock,guards,local,reached))return;
        book.setDirty();
        if(journey.trip().stage()!=trip.stage()&&local&&party.merchant()!=null&&
                player.distanceToSqr(party.merchant())<=24*24&&player.hasLineOfSight(party.merchant()))
            player.displayClientMessage(fitted?msg("works.office.used"):
                    trip.stage()==INTERCEPTED&&journey.trip().stage()==CLEAR&&
                    journey.trip().stolen()==0?msg("bridge.saved"):notice(now),false);
    }
}
