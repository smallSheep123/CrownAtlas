package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.OffingCourseCheck.*;
import static cn.crownatlas.OffingCourse.Result.*;

/** Exercise accepted helm orders, early payment, and a long boarding.
 * No world, player, already-escaped ship, or manually projected pose. */
public final class RaidCourseCheck {
    private static int cases,guided,boarding,escapes,ceded,wait;
    private static double gap=99,exit=99,maxStep,maxTurn;

    private static void test(VesselCourse c,int side,int wind,int helm,int steer,int release,int payment,int stay){
        var o=pursuit(c,side,wind);
        int cue=o.beamTick(),hook=0,steps=0;
        boolean paid=false,early=false;
        for(int t=0;t<1750;t++){
            if(t==helm){
                check(o.turnWindow(),"helm closed");
                o.ordered();c=c.order(true,2,0,false);
            }
            if(t==helm+2&&steer!=0){
                check(o.turnWindow(),"rudder closed");
                o.ordered();c=c.order(true,2,side*steer,false);
            }
            if(t==release&&c.manual()){
                o.ordered();c=c.order(false,2,0,false);
            }
            if(t==payment){
                check(!o.handoff(),"too late");
                o.withdraw();paid=true;
            }
            if(o.handoff()){
                check(!paid&&hook==60&&EscortCourse.cruising(c),"premature boarding");
                if(++steps>=stay)o.withdraw();
                else o.holdForClimb();
            }
            var before=o.pose();
            c=c.tick();
            if(!o.advance(c,true,-8,OPEN))break;
            var after=o.pose();
            var host=new SailingLane.Pose(c.x(),c.z(),c.yaw(),false);
            gap=min(gap,EscortCourse.separation(host,after));
            maxStep=max(maxStep,before.distance(after));
            maxTurn=max(maxTurn,before.turn(after));
            if(o.hanging()){
                check(!paid&&EscortCourse.cruising(c),"premature throw");
                hook++;
            }
            if(o.returnDue(c)){
                if(o.result()==PURSUIT){
                    check(!early&&c.manual()&&side*c.rudder()<=0,"cancelled escape");
                    early=true;guided++;
                }
                check(!o.returnDue(c),"repeat handback");
                c=c.order(false,2,0,false);
            }
        }
        if(o.result()==ABORTED)throw new AssertionError("aborted "+c.from()+"->"+c.to()+" side="+side+
                " wind="+wind+" helm="+helm+" rudder="+steer+" release="+release+" paid="+payment+
                " t="+o.elapsed()+"/"+cue+" awaiting="+(o.beamTick()-cue));
        double range=hypot(c.x()-o.pose().x(),c.z()-o.pose().z());
        exit=min(exit,range);wait=max(wait,o.beamTick()-cue);
        check(range>=60&&range<=88&&o.elapsed()<1750,"exit");
        if(payment>=0){
            check(paid&&o.result()==REPELLED&&steps==0,"paid twice");
            ceded++;
        }else if(o.result()==OUTSAILED){
            check(steer==1&&hook==0&&!early,"escaped on idle or wrong helm");
            escapes++;
        }else{
            check(o.result()==REPELLED&&hook==60&&steps==stay,"missing handoff");
            boarding++;
        }
        cases++;
    }
    public static void main(String...args){
        boolean full=args.length>0&&args[0].equals("full");
        for(int leg:LEGS){
            var c=start(leg);
            for(int side:new int[]{1,-1})for(int wind:new int[]{-20,0,20}){
                int close=316-wind;
                for(int payment:new int[]{0,110,close-51,close-50,close-1,close,close+15,close+40,close+79,close+80,close+120})
                    test(c,side,wind,-100,0,-1,payment,0);
                test(c,side,wind,-100,0,-1,-1,575);
                for(int h=0;h<=238;h+=full?7:119){
                    test(c,side,wind,h,0,-1,-1,90);
                    test(c,side,wind,h,-1,-1,-1,90);
                    test(c,side,wind,h,1,-1,-1,90);
                    for(int lapse:new int[]{20,47,52,54})
                        test(c,side,wind,h,1,h+lapse,-1,90);
                }
                test(c,side,wind,225,1,245,-1,90);
                test(c,side,wind,240,0,-1,-1,90);
            }
        }
        check(gap>=EscortCourse.GAP&&maxStep<=.92&&maxTurn<=1&&guided>0&&escapes>0,"sweep");
        System.out.printf("RaidCourseCheck paths=%d guided=%d boarded=%d escaped=%d paid=%d lag=%d gap=%.3f exit=%.2f step=%.4f turn=%.3f%n",
                cases,guided,boarding,escapes,ceded,wait,gap,exit,maxStep,maxTurn);
    }
}
