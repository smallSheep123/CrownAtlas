package cn.crownatlas;

import static cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.EscortLedger.Act.*;
import static java.lang.Math.*;

/** Leave room for every already accepted job to finish, even when nobody
 * sends another order. Checked on load as well as before a command spends
 * anything. No extra fields in the save and no scan in the normal case. */
final class EscortCapacity {
    private EscortCapacity(){}
    // Open twice, progress, meal + end, seven possible deaths, three withdrawals.
    private static final int START_COST=2+6+2+(MULE+1)+GUARDS;

    // Automatic position snapshots do not change the revision. A guard
    // may retreat once and die once, and each ambusher can die once.
    private static int remaining(Company c){
        if(!c.active())return 0;
        int stages=switch(c.stage){
            case ROAD->6; // fork, two writes choosing the route, ambush, clear, arrival
            case FORK->5;
            case DIRECT->3;
            case FIGHT,WOODS->2;
            case CLEAR->1;
            default->0;
        };
        int n=stages+1+(c.ate?0:1); // close and the one scheduled meal
        for(int i=0;i<=MULE;i++)if(c.hp[i]>0)n++;
        if(c.stage==Stage.ROAD||c.stage==Stage.FORK||c.stage==Stage.DIRECT)n+=MULE-GUARDS;
        if(c.stage==Stage.ROAD||c.stage==Stage.FORK||c.stage==Stage.DIRECT||c.stage==Stage.FIGHT)
            n+=c.count()-Integer.bitCount(c.falling);
        return n+(c.paused?1:0);
    }

    // A board slot is needed for the receipt and, before the fork, the
    // compulsory choice. A stopped convoy must be able to resume as well.
    private static boolean board(EscortLedger e,int spend,int starts,int pending){
        long free=MAX_REVISION-e.revision-spend-2L*starts;
        long daily=min((long)Integer.MAX_VALUE-pending,(long)pending-Integer.MIN_VALUE)-starts;
        if(free>=3L*e.people.size()&&daily>=e.people.size())return true;
        if(free<0||daily<0)return false;
        for(var other:e.people.values())if(other.active()){
            free-=other.stage==Stage.ROAD||other.stage==Stage.FORK?2:1;
            if(other.paused)free--;
            if(free<0||--daily<0)return false;
        }
        return true;
    }

    static boolean saved(EscortLedger e){
        if(!board(e,0,0,e.pending))return false;
        for(var c:e.people.values())if(c.active()&&
                (c.delivered==Integer.MAX_VALUE||c.failed==Integer.MAX_VALUE||
                 c.revision>MAX_REVISION-remaining(c)))return false;
        return true;
    }

    static boolean optional(EscortLedger e,Company c){
        return c.revision<MAX_REVISION-remaining(c)&&board(e,1,0,e.pending);
    }

    static boolean order(EscortLedger e,Company c,Act act,long time){
        int pending=e.day(time)==e.day?e.pending:0;
        // START writes twice and reserves a full uneventful or fought job.
        if(act==START)return c.delivered<Integer.MAX_VALUE&&c.failed<Integer.MAX_VALUE&&
                c.revision<=MAX_REVISION-START_COST&&board(e,1,1,pending);
        if(act==ABORT||act==GIVE)
            return finish(e,c,act==GIVE,pending);
        // A stop is optional. Reserve its matching WALK before accepting it.
        if(act==STOP)
            return c.revision<=MAX_REVISION-remaining(c)-2&&board(e,2,0,pending);
        if(act==DIRECT||act==WOODS||act==WALK)
            return c.revision<=MAX_REVISION-remaining(c)&&board(e,0,0,pending);
        return optional(e,c);
    }

    static boolean finish(EscortLedger e,Company c,boolean delivered,int pending){
        if(e.revision>=MAX_REVISION||c.revision>=MAX_REVISION)return false;
        if(!delivered)return c.failed<Integer.MAX_VALUE&&(c.stage==Stage.ROAD||pending<Integer.MAX_VALUE);
        if(c.delivered==Integer.MAX_VALUE||pending==Integer.MIN_VALUE)return false;
        for(int i=0;i<GUARDS;i++)if(c.hp[i]>0&&c.trips[i]==Integer.MAX_VALUE)return false;
        return true;
    }
}
