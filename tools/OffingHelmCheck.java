package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.OffingCourseCheck.*;
import static cn.crownatlas.OffingCourse.Result.*;

/** Boundary checks for the one-shot helm return, including legitimate
 * steering which cancels the offer. "full" tests every reaction tick. */
public final class OffingHelmCheck {
    private static int count,earliest=999,latest,slowest,risk;
    private enum Mode { GUIDE, DIRECT, REPEAT, CHANGE, AT_RISK }
    private static void noEscape(VesselCourse c,int side){
        for(int command:new int[]{0,-side}){
            var o=pursuit(c,side,0);
            var moving=c.order(true,2,command,false);
            for(int n=0;n<180;n++){
                moving=moving.tick();
                if(!o.advance(moving,true,-8,OPEN))break;
                check(o.result()!=OUTSAILED,"unearned escape");
                if(o.returnDue(moving)){
                    var p=SailingLane.between(c.from(),c.to()).at(moving.progress());
                    check(side*ShipFrame.of(p.x(),p.z(),p.yaw()).u(moving.x(),moving.z())>2.8,
                            "early handback without drift");
                    check(!o.returnDue(moving),"double handback");
                    moving=moving.order(false,2,0,false);
                }
            }
        }
    }
    private static void test(VesselCourse c,int side,int wind,int delay,Mode mode){
        var o=pursuit(c,side,wind);
        int escaped=-1,released=-1,due=0;
        for(int t=0;t<850;t++){
            if(t==delay){
                check(o.turnWindow()==(delay<=240),"cue");
                o.ordered();c=c.order(true,2,0,false);
            }
            if(t==delay+2){o.ordered();c=c.order(true,2,side,false);}
            c=c.tick();
            check(c.speed()==.5&&!c.anchor(),"grounded");
            if(!o.advance(c,true,-8,OPEN))break;
            if(o.result()!=OUTSAILED)continue;
            if(escaped<0){
                escaped=t;
                earliest=min(earliest,t+1-delay);latest=max(latest,t+1-delay);
                check(!o.turnWindow()&&!o.handoff()&&o.hook()==0,"no boarding after escape");
            }
            int age=t-escaped;
            if(age==0&&mode==Mode.DIRECT){o.ordered();c=c.order(false,2,0,false);released=t;}
            if(age==34&&mode==Mode.REPEAT){o.ordered();c=c.order(true,2,side,false);}
            if(age==34&&mode==Mode.CHANGE)c=c.order(true,2,0,false); // even without the normal event
            boolean warned=c.atRisk();
            if(o.returnDue(c)){
                check(++due==1&&(mode==Mode.GUIDE||mode==Mode.AT_RISK),"duplicate or cancelled");
                check(mode==Mode.AT_RISK?warned&&age<35:age==35,"return timing");
                if(warned&&age<35)risk++;
                check(!o.returnDue(c),"not consumed");
                c=c.order(false,2,0,false);released=t;
            }
            if(age==35&&(mode==Mode.REPEAT||mode==Mode.CHANGE)){
                check(due==0,"unwanted guidance");c=c.order(false,2,0,false);released=t;
            }
        }
        check(o.result()==OUTSAILED&&escaped>=0&&released>=escaped,"no escape");
        double distance=hypot(c.x()-o.pose().x(),c.z()-o.pose().z());
        check(distance>=60&&distance<=88,"retired too close to player");
        for(int i=0;i<=450;i++){
            if(EscortCourse.cruising(c)){slowest=max(slowest,o.elapsed()+i-released);count++;return;}
            c=c.tick();
        }
        throw new AssertionError("failed return");
    }
    public static void main(String[] args){
        boolean full=args.length>0&&args[0].equals("full");
        for(int leg:LEGS){
            var c=start(leg);
            for(int side:new int[]{1,-1}){
                noEscape(c,side);
                for(int wind:new int[]{-20,0,20})
                    for(int delay=0;delay<=240;delay+=full?1:6)test(c,side,wind,delay,Mode.GUIDE);
                test(c,side,0,120,Mode.DIRECT);
                test(c,side,0,0,Mode.REPEAT);
                test(c,side,0,0,Mode.CHANGE);
            }
            if(leg==76)test(c,-1,0,270,Mode.AT_RISK);
        }
        check(risk==1,"early warning");
        System.out.printf("OffingHelmCheck returns=%d turn=%d..%d early=%d rejoinVerifiedByTick=%d%n",
                count,earliest,latest,risk,slowest);
    }
}
