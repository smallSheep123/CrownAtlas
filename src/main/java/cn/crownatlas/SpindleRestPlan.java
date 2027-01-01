package cn.crownatlas;

import java.util.UUID;

/** One server-side offer against a particular stop. No passenger, world
 * clock, payment, block loading or physical movement belongs to this plan. */
record SpindleRestPlan(UUID ship,UUID who,boolean upstream,int from,int to,int bridge,Object anchor) {
    static final int MIN_START=80,MIN_SKIP=900,BRIDGE_LEAD=240,APPROACH=360;

    // A short run to the next arch is still part of the real voyage. Wait
    // until that crossing has passed before offering the following reach.
    private static int next(boolean upstream,int from){
        for(int i=0;i<2;i++)if(from<=SpindleCourse.bridge(upstream,i))return i;
        return -1;
    }
    static int target(boolean upstream,int from){
        if(from<MIN_START||from>=SpindleCourse.last(upstream)-APPROACH)return -1;
        int arch=next(upstream,from);
        int to=arch<0?SpindleCourse.last(upstream)-APPROACH:SpindleCourse.bridge(upstream,arch)-BRIDGE_LEAD;
        return to-from>=MIN_SKIP?to:-1;
    }
    static SpindleRestPlan quote(LakeLaunch trip,UUID who){
        return trip==null?null:trip.restPlan(who);
    }
    static SpindleRestPlan offer(UUID ship,UUID who,boolean upstream,int from,Object anchor){
        int to=target(upstream,from);
        return to<0?null:new SpindleRestPlan(ship,who,upstream,from,to,next(upstream,from),anchor);
    }
    boolean valid(LakeLaunch trip,UUID passenger){
        return equals(quote(trip,passenger));
    }
    int skipped(){return to-from;}
    LakeCourse.Pose pose(){return SpindleCourse.at(upstream,to);}
}
