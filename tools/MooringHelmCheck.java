package cn.crownatlas;

import static cn.crownatlas.MooringPass.*;
import static java.lang.Math.*;

/** Steering-only pressure test on actual generated water, including cold
 * seams, reciprocal helm orders, late joins and standard pilot recovery. */
public final class MooringHelmCheck {
    private static int paths,sweeps,legacy,yields,brakes,coldStops,wet,drills,paused,loops;
    private static double gap=100,late=100,step,drift;
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private static final class Lake implements Water{
        int col=Integer.MIN_VALUE,row,until;
        public boolean open(double x,double z){
            if(until>0)return false;
            int cx=(int)floor(x),cz=(int)floor(z);
            if(col!=cx||row!=cz){
                for(int i=cx-3;i<=cx+3;i++)for(int j=cz-3;j<=cz+3;j++){
                    int n=LegacyFleetAudit.column(i,j);
                    if(n<2||n>=256)return false;
                    wet++;
                }
                col=cx;row=cz;
            }
            return true;
        }
    }
    private static double space(ShipFrame f,double x,double z){
        return hypot(max(0,abs(f.u(x,z))-4.75),max(0,abs(f.v(x,z))-12.75))-2.75;
    }
    private static void pass(VesselCourse c,SeaEncounterRoute.Site site,int delay,int pulse,int release,int missing){
        double x=site.x(),z=site.z();
        boolean old=false,moved=false;
        double[] previousX={x,x,x,x},previousZ={z,z,z,z};
        int side=site.side(),held=0;
        var lake=new Lake();
        lake.until=missing;
        check(arrival(site,c)&&lake.open(x,z)==(missing==0),"arrival");
        for(int t=0;t<release+1350;t++){
            if(pulse<0){
                if(t<release&&t%(-pulse)==0)c=c.order(true,2,(t/(-pulse)&1)==0?-side:side,false);
            }else{
                if(t==delay)c=c.order(true,2,-side,false);
                if(t==delay+pulse&&delay>=0)c=c.order(true,2,0,false);
            }
            if(t==release||c.anchor())c=c.order(false,2,0,false);
            var previous=ShipFrame.of(c.x(),c.z(),c.yaw());
            var next=c.tick();
            if(!clear(next,x,z)){
                held++;
                if(missing>0)coldStops++;else brakes++;
                c=c.halt().order(c.manual(),c.sail(),c.rudder(),c.anchor());
            }else c=next;
            lake.until--;
            var move=avoid(c,previous,x,z,site.side(),lake);
            if(move!=null){
                moved=true;
                step=max(step,hypot(move.x()-x,move.z()-z));
                x=move.x();z=move.z();
                check(step<.312&&lake.until<=0,"discontinuous movement");
                drift=max(drift,hypot(x-site.x(),z-site.z()));
            }
            var f=ShipFrame.of(c.x(),c.z(),c.yaw());
            old|=abs(f.u(site.x(),site.z()))<4.5&&abs(f.v(site.x(),site.z()))<12.5;
            gap=min(gap,space(f,x,z));sweeps++;
            check(clear(c,x,z)&&gap>1.1,"overlap");
            for(int n=1;n<=3;n++){
                int i=(t-n)&3;
                late=min(late,space(f,previousX[i],previousZ[i]));
            }
            previousX[t&3]=x;previousZ[t&3]=z;
            if(delay<0)check(!moved&&held==0,"normal route changed");
            if(t>=release&&!c.manual()&&c.progress()>site.along()+78&&EscortCourse.cruising(c)){
                check(!arrival(site,c),"spawn behind ship");
                if(pulse<0)loops++;
                if(missing==0&&held>0)paused++;
                paths++;if(old)legacy++;if(moved)yields++;
                return;
            }
        }
        throw new AssertionError("no return "+site+" course="+c+" delay="+delay+" pulse="+pulse+
                " release="+release+" held="+held+" missing="+missing);
    }
    public static void main(String[] args){
        boolean full=args.length>0&&"full".equals(args[0]);
        for(int leg:new int[]{45,54,67,76,78,87}){
            var c=VesselCourse.start(leg/10,leg%10).order(false,2,0,false);
            for(var site:SeaEncounterRoute.sites(c.from(),c.to())){
                while(c.progress()<site.along()-78){c=c.tick();check(!c.anchor(),"grounded");}
                pass(c,site,-1,0,0,0);
                var lateJoin=c;
                for(int t=0;t<156;t++)lateJoin=lateJoin.tick();
                check(!arrival(site,lateJoin),"late join on the rail");
                for(int delay=0;delay<=120;delay+=full?5:20)
                for(int pulse=10;pulse<=100;pulse+=full?5:15)
                    pass(c,site,delay,pulse,delay+pulse+80,0);
                pass(c,site,0,22,172,255);
                for(int pulse:new int[]{20,42,60,144,267,534})pass(c,site,0,-pulse,pulse*4,0);
                drills++;
            }
        }
        System.out.printf("MooringHelmCheck marks=%d paths=%d oldHullCrossings=%d yields=%d ticks=%d "+
            "water=%d pauses=%d brakes=%d coldStops=%d loops=%d room=%.3f lag3=%.3f maxStep=%.3f maxDrift=%.2f%n",
            drills,paths,legacy,yields,sweeps,wet,paused,brakes,coldStops,loops,gap,late,step,drift);
        check(drills==24&&legacy>100&&late>.10&&coldStops>0,"coverage");
    }
}
