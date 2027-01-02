package cn.crownatlas;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;
import static cn.crownatlas.BendJourney.*;

/** The descending bend before Sandford. Distances are measured from
 * Goldvale's east coach stop. Positive side distances are southeast. */
final class BendRoad {
    private BendRoad(){}
    private static final CoachMotion.Line ROAD=CoachMotion.route(123,134);
    private static final CoachMotion.Pose ORIGIN=ROAD.at(123,1815);
    private static final double DX=-sin(toRadians(ORIGIN.yaw())),DZ=cos(toRadians(ORIGIN.yaw()));

    static double mile(Vec3 p){return 1815+(p.x-ORIGIN.x())*DX+(p.z-ORIGIN.z())*DZ;}
    static double side(Vec3 p){return (p.z-ORIGIN.z())*DX-(p.x-ORIGIN.x())*DZ;}
    static boolean field(Vec3 p){
        double s=mile(p),u=side(p);
        return s>=1798&&s<=1832&&u>3.4&&u<14&&p.y>=94&&p.y<=108;
    }
    static Vec3 point(double s,double u){
        var road=ROAD.at(123,s);
        double angle=toRadians(road.yaw());
        double x=road.x()-cos(angle)*u,z=road.z()-sin(angle)*u;
        return ground(x,z);
    }
    static Vec3 ground(double x,double z){
        var cell=Atlas.at((int)floor(x),(int)floor(z));
        return new Vec3(x,cell.y()+1+((cell.road()||cell.spur())&&cell.grade()>=.5?.5:0),z);
    }
    // At the far stop the two guards stand on either side of the mule.
    // Check the actual saved feet, including the vertical step, before
    // treating anyone as a stationary member of the file.
    static boolean atStop(int i,Vec3 feet){
        if(i<0||i>PACK||feet==null)return false;
        var stop=point(1853+(i==0?3.5:i==1?-3.5:0),5.5);
        return feet.subtract(stop).horizontalDistance()<=1.6&&abs(feet.y-stop.y)<1.55;
    }
    // Two rock faces lie further out, at 18 and 20 blocks. The low
    // terrace between those and the ambush has a continuous packed grade.
    private static double shoulder(int i,double s,boolean warned){
        double detour=warned?max(0,min(1,min((s-1794)/14,(1843-s)/15))):0;
        // Lead the wider mule half a block inside the file to miss a
        // raised outer corner at 1812 that catches the loaded hoof.
        return 5.5+(i==PACK?10:10.5)*detour;
    }
    private static Vec3 file(int i,double base,boolean detour,Vec3 feet){
        double s=base+(i==0?3.5:i==1?-3.5:0);
        if(feet!=null&&s>mile(feet)+3)s=mile(feet)+3;
        return point(s,shoulder(i,s,detour));
    }
    // Live actors receive only walking targets. The unloaded roster may
    // project along the same route, never onto the middle of a carriage.
    static Vec3 goal(BendJourney run,int i,long now,Vec3 feet){
        long age=now-run.start();
        boolean band=i>PACK;
        double out=max(0,(now-run.ended())/7.);
        switch(run.result()){
            case WIN -> {return file(i,min(1853,1804+out),false,feet);}
            case LOSS -> {
                // The surviving robbers come back for the SAME mule,
                // then break away to the terrace, clear of the road.
                double pull=min(12,max(0,out-12));
                return point(1803-pull+(i==3?-2.7:i==4?2.7:0),5.5+pull*.91);
            }
            case HOLD -> {
                return band?point(min(1856,1816+out)+(i==3?-2:2),8):
                        file(i,max(1769,1804-out),false,null);
            }
            default -> {}
        }
        if(run.opened()>=0){
            if(i==PACK)return point(1803,5.5);
            return point(band?1814:1810,i==0||i==3?5.7:8.5);
        }
        if(band)return i==3?point(1814,7):point(1817,8.2);
        double s=1771+max(0,age-DEPART)/7.;
        return file(i,min(run.warned()?1853:1810,s),run.warned(),feet);
    }
}
