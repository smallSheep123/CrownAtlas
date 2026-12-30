package cn.crownatlas;

import java.util.ArrayList;
import java.util.Locale;
import static cn.crownatlas.SeaEncounterRoute.*;
import static java.lang.Math.*;

/** World-free regression for fixed targets, both working rails, every
 * half-metre ship position and the two optional throws. */
public final class SeaEncounterCheck {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static final int[] SERVICES={45,54,67,76,78,87};
    private static double hull=99,escort=99,room=99,rope,between=1e9;
    private static int samples,actions;

    // The actual multipart mast, freight and gunwale boxes are axis-aligned.
    private static void solid(ShipFrame f,double u,double v,double x,double z,double w,double d){
        double rx=abs(f.c())*w+abs(f.s())*d,rz=abs(f.s())*w+abs(f.c())*d;
        double gap=max(abs(f.wx(u,v)-f.wx(x,z))-rx,abs(f.wz(u,v)-f.wz(x,z))-rz)-.30;
        room=min(room,gap);
        check(gap>0,"blocked rail approach");
    }
    private static void walk(ShipFrame f){
        for(int i=-26;i<=26;i++){
            double u=i*.12,v=.60;
            check(f.covers(f.wx(u,v),f.wz(u,v),0),"outside deck");
            for(int s:new int[]{-1,1}){
                solid(f,u,v,0,s*5,.34,.34);
                for(int j=-8;j<=8;j++)solid(f,u,v,s*4.38,j,.12,.505);
            }
            for(int j=0;j<6;j++)solid(f,u,v,ShipFrame.crateX(j),ShipFrame.crateZ(j),.49,.49);
            for(int j=0;j<2;j++)solid(f,u,v,ShipFrame.parcelX(j),ShipFrame.parcelZ(j),
                    ShipFrame.PARCEL_U,ShipFrame.PARCEL_V);
        }
    }
    private static void verify(SailingLane lane,Site mark,int side){
        int m=mark.along();
        var p=lane.at(m);
        var centre=ShipFrame.of(p.x(),p.z(),p.yaw());
        double x=centre.wx(side*OFFSET,0),z=centre.wz(side*OFFSET,0);
        var target=new EscortCourse.Pose(x,z,p.yaw(),EscortCourse.Phase.BEAM);
        check(EscortHull.of(target).charted(),"charted obstacle "+mark);
        if(side==mark.side())check(hypot(mark.x()-x,mark.z()-z)<.0001&&mark.yaw()==p.yaw(),"stale target");
        check(lane.curvatureLimit(m-WINDOW,m+WINDOW)==0,"curved throw "+m);
        walk(centre);
        for(int n=-2*SIGHT;n<=2*SIGHT;n++){
            var ship=lane.at(m+.5*n);
            var f=ShipFrame.of(ship.x(),ship.z(),ship.yaw());
            double u=side*f.u(x,z),v=f.v(x,z);
            hull=min(hull,EscortCourse.separation(ship,target));
            if(hull<8||ship.astern())throw new AssertionError("ship clearance "+m+" t="+n+" gap="+hull);
            // The fencing cutter occupies at most 12.30 m of offset, plus
            // its oriented outline. Allow an extra 11 degrees of toe-in.
            if(abs(v)<=10){
                double a=toRadians(11+abs(IEEEremainder(ship.yaw()-p.yaw(),360)));
                escort=min(escort,u-12.3-EscortCourse.BEAM*(1+cos(a))-EscortCourse.LENGTH*sin(a));
                check(escort>=EscortCourse.GAP,"working cutter clearance");
            }
            samples++;
            if(abs(n)>WINDOW*2)continue;
            check(abs(u-OFFSET)<.001&&abs(v+.5*n)<.001,"moving target");
            for(double rail:new double[]{2.5,3.12})for(double pos:new double[]{-.1,.6,1.5}){
                double d=hypot(hypot(u-rail,v-pos),68.62-64.35);
                rope=max(rope,d);
                check(d<REACH,"short line");
                // Test the throw over the widest axis-aligned section.
                double t=(5.01-rail)/(u-rail);
                check(68.62-(68.62-64.35)*t+4*1.7*t*(1-t)>68.08,"fouled rail");
                actions++;
            }
            // At the recommended stance the visual rail ends at u=4.625.
            check(68.62-4.27*(4.625-3.12)/(u-3.12)>68.08,"hidden float");
        }
    }
    public static void main(String[] args){
        var all=new ArrayList<Site>();
        check(sites(6,8).isEmpty()&&sites(3,15).isEmpty(),"invented passage");
        check((SIGHT-WINDOW)*2>=120&&PREPARE>WINDOW&&PREPARE<SIGHT,"no advance cue");
        for(int leg:SERVICES){
            var lane=SailingLane.between(leg/10,leg%10);
            var list=sites(leg/10,leg%10);
            check(list.size()>=3&&list.size()<=5,"encounter opportunities");
            int prior=0;
            for(var site:list){
                check(site.along()-prior>=1200&&site.along()<lane.length()-1500&&
                        abs(site.side())==1&&list.get(site.index())==site,"site order");
                for(var q:all)between=min(between,hypot(site.x()-q.x(),site.z()-q.z()));
                all.add(site);
                for(int side:new int[]{-1,1})verify(lane,site,side);
                prior=site.along();
            }
        }
        check(between>100,"shared sighting");
        System.out.printf(Locale.ROOT,"ENCOUNTER routes=%d sites=%d samples=%d throws=%d "+
                "hull=%.3f cutter=%.3f walk=%.3f rope=%.3f nearest=%.2f%n",
                SERVICES.length,all.size(),samples,actions,hull,escort,room,rope,between);
    }
}
