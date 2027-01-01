package cn.crownatlas;

import java.util.UUID;

/** One server-side offer against a particular stop. No passenger, world
 * clock, payment, block loading or physical movement belongs to this plan. */
record SpindleRestPlan(UUID ship,UUID who,boolean upstream,int from,int to,int bridge,Object anchor,RiverReach reach) {
    static final int MIN_START=80,MIN_SKIP=900,BRIDGE_LEAD=240,APPROACH=360;

    SpindleRestPlan(UUID ship,UUID who,boolean up,int from,int to,int bridge,Object anchor){
        this(ship,who,up,from,to,bridge,anchor,RiverReach.VINE);
    }

    // A short run to the next arch is still part of the real voyage. Wait
    // until that crossing has passed before offering the following reach.
    private static int next(RiverReach reach,boolean upstream,int from){
        for(int i=0;i<reach.count();i++)if(from<=reach.mark(upstream,i))return i;
        return -1;
    }
    static int target(boolean upstream,int from){
        return target(RiverReach.VINE,upstream,from);
    }
    static int target(LakeLaunch trip){
        return trip==null||trip.locked()||trip.docked()||trip.convoy()||!trip.longReach()?-1:
                target(trip.reach(),trip.upstream(),trip.tick());
    }
    private static int target(RiverReach reach,boolean upstream,int from){
        if(from<MIN_START||from>=reach.last(upstream)-APPROACH)return -1;
        int arch=next(reach,upstream,from);
        int to=arch<0?reach.last(upstream)-APPROACH:reach.mark(upstream,arch)-BRIDGE_LEAD;
        return to-from>=MIN_SKIP?to:-1;
    }
    static SpindleRestPlan quote(LakeLaunch trip,UUID who){
        return trip==null?null:trip.restPlan(who);
    }
    static SpindleRestPlan offer(LakeLaunch trip,UUID who,Object anchor){
        int to=target(trip);
        return to<0?null:new SpindleRestPlan(trip.ship(),who,trip.upstream(),trip.tick(),to,
                next(trip.reach(),trip.upstream(),trip.tick()),anchor,trip.reach());
    }
    boolean valid(LakeLaunch trip,UUID passenger){
        return equals(quote(trip,passenger));
    }
    int skipped(){return to-from;}
    LakeCourse.Pose pose(){return reach.at(upstream,to);}
}
