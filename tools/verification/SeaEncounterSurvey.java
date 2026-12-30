package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import static cn.crownatlas.SeaEncounterRoute.*;
import static java.lang.Math.*;

/** Offline extension of the existing shipping-chart survey. Nothing is
 * loaded from or written to a Minecraft world. Check both potential shores
 * of the fairway even though the route book selects one fixed side. */
public final class SeaEncounterSurvey {
    private record Mark(double x,double z,double rx,double rz){
        double distance(double a,double b){
            return hypot(max(0,abs(x-a)-rx),max(0,abs(z-b)-rz));
        }
        boolean blocks(double a,double b,double dx,double dz){
            double p=x-a,q=z-b;
            return abs(p-dx*.5)<=abs(dx)*.5+rx&&abs(q-dz*.5)<=abs(dz)*.5+rz&&
                    abs(p*dz-q*dx)<=rx*abs(dz)+rz*abs(dx);
        }
    }
    private static final List<Mark> buoy=new ArrayList<>(),rock=new ArrayList<>(),reserved=new ArrayList<>();
    private static double light=1e6,land=1e6,square=1e6,fork=1e6,tallest;
    private static int sites,water,depth=999,worst,earliest=SIGHT*2,hidden;
    private static double gap(List<Mark> marks,double x,double z){
        double result=1e6;
        for(var m:marks)result=min(result,m.distance(x,z));
        return result;
    }
    private static int chunk(double x){return (int)floor(x)>>4;}
    private static void column(int x,int z){
        int v=LegacyFleetAudit.column(x,z);
        if(v<3||v>=256)throw new AssertionError("obstruction "+x+","+z+" code="+v);
        depth=min(depth,v);
        water++;
    }
    private static void site(SailingLane lane,Site site,int side){
        var p=lane.at(site.along());
        var c=ShipFrame.of(p.x(),p.z(),p.yaw());
        double x=c.wx(side*OFFSET,0),z=c.wz(side*OFFSET,0);
        var h=EscortHull.of(new EscortCourse.Pose(x,z,p.yaw(),EscortCourse.Phase.BEAM));
        double b=gap(buoy,x,z),g=gap(rock,x,z),q=gap(reserved,x,z);
        light=min(light,b);land=min(land,g);square=min(square,q);
        fork=min(fork,hypot(x+12305,z-Tidewater.offshore(-12305)));
        // Bound the full 8.2 m escort template and include loaded-water padding.
        int x0=Integer.MAX_VALUE,x1=Integer.MIN_VALUE,z0=x0,z1=x1;
        for(int i=(int)floor(x)-6;i<=(int)floor(x)+6;i++)
            for(int j=(int)floor(z)-6;j<=(int)floor(z)+6;j++){
                if(!h.overlaps(i+.5,j+.5,.5,.5,.56))continue;
                column(i,j);
                x0=min(x0,i>>4);x1=max(x1,i>>4);
                z0=min(z0,j>>4);z1=max(z1,j>>4);
            }
        // No dry rock or span between the working rail and the hull.
        for(int i=0;i<=(int)(OFFSET-4)*2;i++)for(int j=-36;j<=36;j++){
            double u=side*(4+i*.5),v=j*.5;
            column((int)floor(c.wx(u,v)),(int)floor(c.wz(u,v)));
        }
        var nearby=buoy.stream().filter(m->m.distance(x,z)<=110).toList();
        int clear=2*SIGHT,count=0,chunks=0;
        for(int n=2*SIGHT;n>=-2*WINDOW;n--){
            var ship=lane.at(site.along()-.5*n);
            var f=ShipFrame.of(ship.x(),ship.z(),ship.yaw());
            int required=0;
            // Entire convex deck, including its ends. Linear extrema
            // for each world axis occur at these vertices.
            for(int a:new int[]{-1,1})for(int t:new int[]{-1,1})for(int corner=0;corner<2;corner++){
                double u=a*(corner==0?4.5:.5),v=t*(corner==0?8:12.5);
                int cx=chunk(f.wx(u,v)),cz=chunk(f.wz(u,v));
                required=max(required,max(max(cx-x0,x1-cx),max(cz-z0,z1-cz)));
                tallest=max(tallest,hypot(f.wx(u,v)-x,f.wz(u,v)-z));
            }
            chunks=max(chunks,required);
            double ax=f.wx(side*3.12,.60),az=f.wz(side*3.12,.60);
            boolean obscured=false;
            for(var m:nearby)if(m.blocks(ax,az,x-ax,z-az)){obscured=true;break;}
            if(obscured||required>6){
                if(n<=2*WINDOW)throw new AssertionError("blind cast "+site);
                clear=n-1;count++;
            }
        }
        earliest=min(earliest,clear);hidden+=count;worst=max(worst,chunks);sites++;
        System.out.printf(Locale.ROOT,"%d%d %d %+d %s %.2f %.2f %.2f %.1f %.1f %.1f %d %d %d%n",
                lane.from(),lane.to(),site.along(),side,side==site.side()?"chosen":"other",x,z,p.yaw(),b,g,q,
                clear-2*WINDOW,chunks,count);
    }
    public static void main(String[] args){
        for(var b:Tidewater.lights()){
            double r=b.kind()<2?1.5:4.5;
            buoy.add(new Mark(b.x()+.5,b.z()+.5,r,r));
        }
        for(var m:SeaMarks.sites())rock.add(new Mark(m.x()+.5,m.z()+.5,m.rx()+.5,m.rz()+.5));
        for(var pair:Tidewater.lanes){
            var a=Tidewater.cities[pair[0]];var b=Tidewater.cities[pair[1]];
            var pos=ShippingChart.square(ShippingChart.offshore(a,b),a.sign()).centre();
            reserved.add(new Mark(pos.x()+.5,pos.z()+.5,96.5,96.5));
        }
        System.out.println("route m side status x z yaw light landmark reserve cueTicks chunks obscured");
        for(int leg:new int[]{45,54,67,76,78,87}){
            var lane=SailingLane.between(leg/10,leg%10);
            for(var mark:sites(leg/10,leg%10))for(int side:new int[]{-1,1})site(lane,mark,side);
        }
        System.out.printf(Locale.ROOT,"SURVEY sites=%d water=%d depth=%d light=%.2f mark=%.2f "+
                "square=%.2f fork=%.2f chunks=%d horizon=%.2f cue=%d hidden=%d%n",
                sites,water,depth,light,land,square,fork,worst,tallest,earliest-2*WINDOW,hidden);
        if(depth<3||light<24||land<115||square<135||fork<360||earliest-2*WINDOW<120||
                worst>6||hidden!=0||tallest>96)
            throw new AssertionError("unexpected sea exposure");
    }
}
