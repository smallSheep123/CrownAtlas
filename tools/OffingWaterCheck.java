package cn.crownatlas;

import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;
import static cn.crownatlas.OffingCourseCheck.*;
import static java.lang.Math.*;

/** Additional offline test using the generated terrain and reservations.
 * No save is opened. Actual loaded water is still authoritative in play. */
public final class OffingWaterCheck {
    private static final List<Mark> lights=new ArrayList<>(),land=new ArrayList<>(),reserve=new ArrayList<>();
    private static final HashSet<Long> cells=new HashSet<>();
    private static int depth=999,chunks,poses;
    private static double light=1e6,rock=1e6,book=1e6,fork=1e6,sight=1e6,worst;
    private record Mark(double x,double z,double w,double d){
        double distance(double i,double j){return hypot(max(0,abs(x-i)-w),max(0,abs(z-j)-d));}
    }
    private static int chunk(double x){return (int)floor(x)>>4;}
    private static void sample(int x,int z){
        if(!cells.add(((long)x<<32)^(z&0xffffffffL)))return;
        int n=LegacyFleetAudit.column(x,z);
        if(n<3||n>=256)throw new AssertionError("bad water x="+x+" z="+z+" code="+n);
        depth=min(depth,n);
    }
    private static void merchant(VesselCourse c){
        var f=ShipFrame.of(c.x(),c.z(),c.yaw());
        double edge=.5*(abs(f.c())+abs(f.s()));
        for(int x=(int)floor(c.x()-14);x<=floor(c.x()+14);x++)
            for(int z=(int)floor(c.z()-14);z<=floor(c.z()+14);z++)
                if(abs(f.u(x+.5,z+.5))<4.5+edge&&abs(f.v(x+.5,z+.5))<12.5+edge)sample(x,z);
    }
    private static void survey(VesselCourse c,EscortCourse.Pose p,boolean deep){
        poses++;
        double x=p.x(),z=p.z();
        var h=EscortHull.of(p);
        var f=ShipFrame.of(c.x(),c.z(),c.yaw());
        for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2)for(int end=0;end<=1;end++){
            double u=i*(end==0?4.5:.5),v=j*(end==0?8.5:12.5);
            double px=f.wx(u,v),pz=f.wz(u,v);
            worst=max(worst,hypot(px-x,pz-z));
            int cx=chunk(px),cz=chunk(pz);
            chunks=max(chunks,max(max(cx-chunk(x-5.3),chunk(x+5.3)-cx),
                    max(cz-chunk(z-5.3),chunk(z+5.3)-cz)));
        }
        if(!deep)return;
        for(var m:lights)light=min(light,m.distance(x,z));
        for(var m:land)rock=min(rock,m.distance(x,z));
        for(var m:reserve)book=min(book,m.distance(x,z));
        for(var t:SeaEncounterRoute.sites(c.from(),c.to()))
            sight=min(sight,min(hypot(t.x()-x,t.z()-z),hypot(t.x()-c.x(),t.z()-c.z())));
        fork=min(fork,hypot(x+12305,z-Tidewater.offshore(-12305)));
        for(int i=(int)floor(x-5.3);i<=(int)floor(x+5.3);i++)
            for(int j=(int)floor(z-5.3);j<=(int)floor(z+5.3);j++)
                if(h.overlaps(i+.5,j+.5,.5,.5,.56))sample(i,j);
    }
    private static void sail(VesselCourse c,int side,int wind,int delay){
        var o=pursuit(c,side,wind);
        survey(c,o.pose(),true);
        for(int i=0;i<1050;i++){
            if(i==delay)c=c.order(true,2,0,false);
            if(delay>=0&&i==delay+2)c=c.order(true,2,side,false);
            c=c.tick();
            if(wind==0&&delay>=0&&delay%120==0&&i>=delay)merchant(c);
            if(!o.advance(c,true,0,OPEN))break;
            survey(c,o.pose(),delay<0);
            if(o.returnDue(c))c=c.order(false,2,0,false);
        }
        check(o.result()==(delay<0?OffingCourse.Result.ALONGSIDE:OffingCourse.Result.OUTSAILED),"wrong result");
        if(wind==0&&delay>=0&&delay%120==0){
            for(int i=0;i<300&&!EscortCourse.cruising(c);i++)merchant(c=c.tick());
            check(EscortCourse.cruising(c),"not back on course");
        }
    }
    public static void main(String[] args){
        for(var b:Tidewater.lights()){
            double w=b.kind()<2?1.5:4.5;lights.add(new Mark(b.x()+.5,b.z()+.5,w,w));
        }
        for(var m:SeaMarks.sites())land.add(new Mark(m.x()+.5,m.z()+.5,m.rx()+.5,m.rz()+.5));
        for(var pair:Tidewater.lanes){
            var a=Tidewater.cities[pair[0]];var b=Tidewater.cities[pair[1]];
            var p=ShippingChart.square(ShippingChart.offshore(a,b),a.sign()).centre();
            reserve.add(new Mark(p.x()+.5,p.z()+.5,96.5,96.5));
        }
        for(int leg:LEGS){
            var c=start(leg);
            System.out.printf("leg %d at %.2f x %.2f z %.2f yaw %.2f%n",leg,c.progress(),c.x(),c.z(),c.yaw());
            for(int side:new int[]{1,-1})for(int w:new int[]{-20,0,20}){
                sail(c,side,w,-1);
                for(int delay=0;delay<=240;delay+=12)sail(c,side,w,delay);
            }
        }
        System.out.printf("OffingWaterCheck cells=%d depth=%d poses=%d maxRange=%.2f chunks=%d "+
                "light=%.2f land=%.2f reserve=%.2f encounter=%.2f fork=%.2f%n",
                cells.size(),depth,poses,worst,chunks,light,rock,book,sight,fork);
        check(chunks<=6&&worst<96&&light>3&&rock>22&&book>100&&sight>440&&fork>300,"route margin");
    }
}
