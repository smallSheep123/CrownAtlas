package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Intent;
import cn.crownatlas.combat.Duelist.Pose;
import cn.crownatlas.combat.Duelist.Way;
import java.util.Set;
import static java.lang.Math.*;

/** Pure geometry and permissions. Standalone with Duelist and GuardLane. */
public final class GuardLaneCheck {
    private static final Set<Way> BOTH=Set.of(Way.LEFT,Way.RIGHT);
    private static int checks;
    private static void check(boolean ok,String reason){
        checks++;
        if(!ok)throw new AssertionError(reason);
    }
    private static void movement(){
        for(int slot=-1;slot<=6;slot++)for(Pose pose:Pose.values())for(Intent order:Intent.values())
            for(int flags=0;flags<4;flags++){
                boolean ok=GuardLane.available(slot,pose,order,(flags&1)!=0,(flags&2)!=0);
                check(ok==(slot>=0&&slot<=2&&flags==0&&pose==Pose.OPEN&&
                        (order==Intent.CLOSE||order==Intent.WAIT)),"interrupted combat");
            }
    }
    private static void angles(){
        for(int angle=0;angle<360;angle++){
            double x=-sin(toRadians(angle)),z=cos(toRadians(angle));
            for(double at:new double[]{-1.1,.3,2.7,4.5})for(int sign:new int[]{-1,1}){
                double side=sign*.36;
                double gx=x*at+z*side,gz=z*at-x*side;
                double offset=GuardLane.offset(x,0,z,gx,.5,gz,7*x,-.5,7*z);
                check(abs(offset-side)<1e-8,"swapped shoulders");
                var expected=sign>0?Intent.LEFT:Intent.RIGHT;
                check(new GuardLane().choose(0,0,offset,BOTH)==expected,"crossed in front of leader");
                check(new GuardLane().choose(0,0,offset,Set.of(sign>0?Way.RIGHT:Way.LEFT))==Intent.WAIT,
                        "moved through blocked side");
                check(Double.isNaN(GuardLane.offset(x,0,z,gx,0,gz,-7*x,0,-7*z)),"looked away");
                check(Double.isNaN(GuardLane.offset(x,0,z,gx,0,gz,7*x+z,0,7*z-x)),"chasing wrong foe");
            }
        }
    }
    private static void blocked(){
        var lane=new GuardLane();
        for(int t=0;t<90;t++)check(lane.choose(t,0,0,Set.of(Way.FORWARD,Way.BACK))==Intent.WAIT,
                "narrow path forced movement");
        check(lane.choose(90,0,0,Set.of(Way.RIGHT))==Intent.RIGHT,"blocked initial shoulder");
        check(lane.choose(91,0,.05,BOTH)==Intent.RIGHT,"flipped on aim jitter");
        check(lane.choose(92,0,.07,Set.of(Way.LEFT))==Intent.WAIT,"reversed mid-step");
        check(lane.choose(93,0,0,BOTH)==Intent.WAIT,"no pause on blocked shoulder");
        check(lane.choose(100,0,0,BOTH)==Intent.LEFT,"did not resume");
        check(lane.choose(101,0,-.23,BOTH)==Intent.WAIT,"cut across a changed aim");
    }
    private static void bounded(){
        for(int slot=0;slot<=2;slot++){
            var lane=new GuardLane();
            var direction=slot==1?Intent.RIGHT:Intent.LEFT;
            check(!lane.needed(-1,0),"negative tick");
            check(lane.choose(0,slot,.76,BOTH)==Intent.WAIT,"already clear");
            for(int t=0;t<10;t++){
                check(lane.choose(t,slot,0,BOTH)==direction,"slot bias");
                check(lane.choose(t,slot,0,BOTH)==Intent.WAIT,"duplicate tick");
            }
            for(int t=10;t<18;t++)check(lane.choose(t,slot,0,BOTH)==Intent.WAIT,"sustained camera steering");
            check(lane.choose(18,slot,0,BOTH)==direction,"cooldown locked");
            check(lane.choose(19,slot,slot==1?-.85:.85,BOTH)==direction,"oscillated at edge");
            check(lane.choose(20,slot,slot==1?-.92:.92,BOTH)==Intent.WAIT,"kept sidestepping");
        }
    }
    private static void skipped(double x,double y,double z,double gx,double gy,double gz,
                                double ex,double ey,double ez){
        double side=GuardLane.offset(x,y,z,gx,gy,gz,ex,ey,ez);
        check(!new GuardLane().needed(1,side),"unsafe lane " + side);
    }
    public static void main(String[] args){
        movement();angles();blocked();bounded();
        skipped(0,0,1,0,0,1,0,0,2.4); // toe to toe
        skipped(0,0,1,0,0,-2,0,0,5);
        skipped(0,0,1,0,0,5,0,0,3);
        skipped(0,0,1,0,0,6,0,0,10);
        skipped(0,0,1,0,0,2,0,0,12);
        skipped(0,0,1,0,1.5,2,0,0,6);
        skipped(0,0,1,0,0,2,0,2,6);
        skipped(0,1,0,0,0,2,0,0,6);
        skipped(0,.6,.8,0,0,2,0,0,6);
        for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY}){
            skipped(bad,0,1,0,0,2,0,0,5);
            skipped(0,0,1,0,bad,2,0,0,5);
            skipped(0,0,1,0,0,2,0,0,bad);
        }
        System.out.println("GUARD_LANE_OK checks="+checks);
    }
}
