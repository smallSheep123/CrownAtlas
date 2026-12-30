package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.PortGulls.*;

/** Headless motion, contact, weather and shipping checks. No Forge bootstrap. */
public final class PortGullCheck {
    private PortGullCheck(){}
    private static double maxSpeed,maxTurn,closest=1000,low=100,high;
    private static long sampled,feeding,flight,perch;
    private static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
    }
    private static void trace(int port,int mode){
        Bird[] flock=new Bird[COUNT];
        Pose[] now=new Pose[COUNT],old=new Pose[COUNT];
        for(int i=0;i<COUNT;i++){
            flock[i]=new Bird(i,port);
            now[i]=new Pose();old[i]=new Pose();
            flock[i].sample(old[i],0);
        }
        int lifted=-1;
        for(int t=1;t<=3600;t++){
            boolean cast=mode==1&&(t%640<96||t%640>591);
            boolean feet=mode==2&&(t%470==35||t%290==4);
            for(int i=0;i<COUNT;i++){
                Bird b=flock[i];
                b.step(cast,feet);
                Pose p=now[i],prev=old[i];b.sample(p,t);
                double d=hypot(hypot(p.u-prev.u,p.v-prev.v),p.y-prev.y);
                double turn=abs(IEEEremainder(p.yaw-prev.yaw,2*PI));
                maxSpeed=max(maxSpeed,d);maxTurn=max(maxTurn,turn);
                low=min(low,p.y);high=max(high,p.y);sampled++;
                if(d>.53||!Double.isFinite(p.wing)||!Double.isFinite(p.roll)||p.y<63.745)
                    throw new AssertionError("discontinuity "+i+" t="+t+" d="+d+" y="+p.y);
                check(abs(p.roll)<=.48&&p.spread>=0&&p.spread<=1,"pose limits");
                if(b.perched()){
                    check(p.y==67&&((p.u==-24&&p.v==192)||(p.u==6&&p.v==172)),"bollard contact");
                    check(p.spread==0,"folded");perch++;
                }
                if(p.floatOnWater>.95){
                    check(i==FISHER&&p.u>1&&p.u<5&&p.v>195&&p.v<198&&p.y<=64.13,"water contact");
                    feeding++;
                }
                if(p.spread>.8)flight++;
                if(i==WEST&&lifted==-1&&p.y>68)lifted=t;
                if(port>=4)check(abs(p.u-SailingLane.BERTH_U)>8.15,"stay clear of the sailing corridor");
                check(!(abs(p.u+22)<5&&p.v<185&&p.v>173),"cargo crane");
                check(!(port%4==3&&abs(p.u-24)<11&&abs(p.v-190)<4),"east crane");
                for(int j=0;j<i;j++){
                    var q=now[j];
                    double gap=hypot(hypot(p.u-q.u,p.v-q.v),p.y-q.y);
                    closest=min(closest,gap);check(gap>1.75,"separate flight paths");
                }
                prev.between(p,p,0);
            }
        }
        check(lifted>0,"launch");
        if(mode==0)check(lifted>=178,"normal rest");
        if(mode==1||mode==2)check(lifted<27,"respond to casting off and an approaching player");
    }
    private static void lanes(){
        int crossings=0;
        for(int from=4;from<=8;from++)for(int to=4;to<=8;to++){
            var lane=SailingLane.between(from,to);
            if(lane==null)continue;
            var h=HarbourPlan.ALL[from];
            crossings++;
            for(int i=0;i<COUNT;i++){
                var b=new Bird(i,from);var p=new Pose();
                for(int tick=0;tick<=490;tick++){
                    b.step(tick<170,false);b.sample(p,tick);
                    var at=lane.at(tick*.25);
                    var s=ShipFrame.of(at.x(),at.z(),at.yaw());
                    double x=h.x+.5+h.ux*p.u+h.vx*p.v,z=h.z+.5+h.uz*p.u+h.vz*p.v;
                    check(!inSails(s.u(x,z),s.v(x,z),p.y),"departure sail exclusion");
                }
            }
        }
        check(crossings==6,"scheduled departures");
    }
    public static void main(String[] args){
        for(var h:HarbourPlan.ALL){
            for(int mode=0;mode<3;mode++)trace(h.id,mode);
            System.out.printf("port=%d western_perch=%d,67,%d inner_perch=%d,67,%d%n",
                h.id,h.x(-24,192),h.z(-24,192),h.x(6,172),h.z(6,172));
        }
        lanes();
        check(flight>sampled/2&&feeding>1000&&perch>1000,"varied actions");
        check(maxTurn<toRadians(23),"no snapped turns");
        check(light(6000,0,0)==1&&light(16000,0,0)==0,"night");
        check(light(6000,1,0)==0&&light(6000,0,1)==0&&light(6000,.62f,0)<.2,"weather");
        check(proximity(0)==0&&proximity(6)==1&&proximity(RANGE)==0,"clip");
        check(stride(6*6)==1&&stride(27*27)==2&&stride(45*45)==4,"LOD");
        System.out.printf(java.util.Locale.ROOT,
            "PORT_GULL_OK samples=%d flight=%d feed=%d perch=%d separation=%.2f y=%.2f..%.2f speed=%.2fm/s turn=%.2fdeg%n",
            sampled,flight,feeding,perch,closest,low,high,20*maxSpeed,toDegrees(maxTurn));
    }
}
