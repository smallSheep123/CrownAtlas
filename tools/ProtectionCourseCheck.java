package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.OffingCourse.Result.*;
import static cn.crownatlas.OffingCourseCheck.*;

/** A protected passage is the only opt-in exception to a quiet first voyage.
 * Sail the measured river channel, including the actual last legal turn.
 * "full" also sweeps every helm delay in head, cross and following winds. */
public final class ProtectionCourseCheck {
    private static int cases,turns,restores,chunks;
    private static double gap=99,warning=99,exit=99,target=1e6;
    private static int chunk(double d){return (int)floor(d)>>4;}
    static OffingCourse begin(VesselCourse c,int wind){
        double a=asin(wind/(62*.33)),bearing=toRadians(c.yaw());
        var o=OffingCourse.begin(c,1,true,true,bearing+a,1,OPEN);
        var other=OffingCourse.begin(c,1,true,true,bearing+PI-a,1,OPEN);
        check(o!=null&&other!=null&&o.side==(c.from()==6||c.from()==7?1:-1)&&
                o.mark().equals(other.mark())&&o.beamTick()==520-wind,"bank and wind");
        return o;
    }
    private static void inspect(VesselCourse c,EscortCourse.Pose p){
        var f=ShipFrame.of(c.x(),c.z(),c.yaw());
        for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2)for(int end=0;end<=1;end++){
            double u=i*(end==0?4.5:.5),v=j*(end==0?8.5:12.5);
            int x=chunk(f.wx(u,v)),z=chunk(f.wz(u,v));
            chunks=max(chunks,max(max(x-chunk(p.x()-5.3),chunk(p.x()+5.3)-x),
                    max(z-chunk(p.z()-5.3),chunk(p.z()+5.3)-z)));
        }
        for(var m:SeaEncounterRoute.sites(c.from(),c.to()))
            target=min(target,min(hypot(p.x()-m.x(),p.z()-m.z()),hypot(c.x()-m.x(),c.z()-m.z())));
        gap=min(gap,EscortCourse.separation(new SailingLane.Pose(c.x(),c.z(),c.yaw(),false),p));
    }
    private static void path(VesselCourse c,int wind,int helm,int stay,int payment){
        var o=begin(c,wind);
        var f=ShipFrame.of(c.x(),c.z(),c.yaw());
        var p=o.pose();
        warning=min(warning,hypot(max(0,abs(f.u(p.x(),p.z()))-4.5),max(0,abs(f.v(p.x(),p.z()))-12.5)));
        inspect(c,p);
        int climb=0,hook=0;
        for(int t=0;t<1600;t++){
            if(helm>=0&&t==helm){o.ordered();c=c.order(true,2,0,false);}
            if(helm>=0&&t==helm+2){
                check(o.turnWindow(),"late order refused");
                o.ordered();c=c.order(true,2,o.side,false);
            }
            if(t==payment)o.withdraw();
            if(o.handoff()){
                if(++climb==stay)o.withdraw();
                else o.holdForClimb();
            }
            c=c.tick();
            var last=o.pose();
            if(!o.advance(c,true,-8,OPEN)){
                if(o.result()!=(helm>=0?OUTSAILED:REPELLED))throw new AssertionError(
                        c.from()+"->"+c.to()+" w="+wind+" h="+helm+" t="+t+" result="+o.result());
                exit=min(exit,hypot(c.x()-last.x(),c.z()-last.z()));
                if(helm>=0){
                    check(hook==0&&climb==0,"caught after escape");
                    for(int i=0;i<400&&!EscortCourse.cruising(c);i++)c=c.tick();
                    check(EscortCourse.cruising(c),"pilot did not recover");
                    turns++;
                }else if(payment<0)check(hook==60&&climb==stay,"incomplete assault");
                else check(climb==0,"boarding continued after payment");
                cases++;return;
            }
            if(o.returnDue(c))c=c.order(false,2,0,false);
            if(o.hanging())hook++;
            inspect(c,o.pose());
            int step=o.handoff()?climb+1:0;
            if(step<=389&&o.mark()!=null&&(t%73==0||step==64||step==389||t==240)){
                var fresh=OffingCourse.restore(c,o.mark(),step);
                check(fresh.pose().equals(o.pose())&&fresh.mark().equals(o.mark())&&
                        fresh.hook()==o.hook()&&fresh.result()==o.result(),"changed on resume");
                o=fresh;restores++;
            }
        }
        throw new AssertionError("cutter did not leave");
    }
    public static void main(String...args){
        boolean full=args.length>0&&args[0].equals("full");
        for(int leg:LEGS){
            int from=leg/10,to=leg%10,at=OffingCourse.station(from,to,true);
            var c=VesselCourse.start(from,to).order(false,2,0,false);
            int ticks=0;
            while(c.progress()<at){
                check(++ticks<4000&&OffingCourse.begin(c,1,true,true,0,0,NEVER)==null,"early trigger");
                c=c.tick();
            }
            check(at>=600&&at<=2500&&ticks>=1200,"first minute");
            check(OffingCourse.begin(c,1,false,true,0,0,NEVER)==null&&
                    OffingCourse.begin(c,0,true,true,0,0,NEVER)==null&&
                    OffingCourse.begin(c,2,true,false,0,0,NEVER)==null&&
                    OffingCourse.begin(c.tick(),1,true,true,0,0,NEVER)==null,"invalid trigger");
            check(OffingCourse.begin(start(leg),1,true,true,0,0,NEVER)==null,"second attack");
            for(int w=-20;w<=20;w++){
                path(c,w,-1,575,-1);
                path(c,w,238,0,-1);
                if(w%20==0){
                    path(c,w,-1,90,-1);
                    for(int t:new int[]{0,150,274-w,275-w,334,340,390-w,440-w,480-w,530-w,610-w})path(c,w,-1,0,t);
                    for(int d=0;d<238;d+=full?1:119)path(c,w,d,0,-1);
                }
            }
        }
        System.out.printf("ProtectionCourseCheck paths=%d helm=%d restores=%d warning=%.2f gap=%.3f exit=%.2f "+
                "target=%.2f chunks=%d%n",cases,turns,restores,warning,gap,exit,target,chunks);
        check(chunks<=6&&warning>=60&&gap>=EscortCourse.GAP&&exit>=60&&target>SeaEncounterRoute.SIGHT,"sweep");
    }
}
