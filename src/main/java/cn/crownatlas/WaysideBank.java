package cn.crownatlas;
import static java.lang.Math.*;
import static cn.crownatlas.Relief.*;
import static cn.crownatlas.Routes.Place;

/**
 * Rolling approaches outside the occupied part of a roadside site. Limit
 * the hillside BEFORE cutting in the surveyed road. A station at the foot
 * of a 150 m mountain must not turn the entire climb into a circular wall.
 * In a hollow the skyline is broken by ribs which follow the local rock.
 */
final class WaysideBank {
    private WaysideBank(){}
    static final int RANGE=192;
    static double form(Atlas.Tile tile,int x,int z,double land) {
        if(land<=SEA+1||tile.banks.isEmpty())return land;
        double up=0,down=0;
        for(int i=0;i<tile.banks.size();i++){
            Place p=tile.banks.get(i);
            int dx=x-p.x(),dz=z-p.z();
            int rr=dx*dx+dz*dz;
            if(rr>=RANGE*RANGE)continue;
            double length=sqrt(rr),delta=land-p.y(),rise=abs(delta);
            // Cheap rejection outside each place's zone of influence.
            double run=max(0,length-29);
            if(rise<.10*run+.004*run*run)continue;
            // Wind and drainage act in world space. Use the same ribs when
            // a long bed of rock spans two camps, regardless of chunk order.
            double u=x*.84+z*.54,v=z*.84-x*.54;
            double channel=noise(7145,u+.24*v,v,49);
            double stratum=noise(5534,x,z,26);
            double ribs=noise(6614,u+channel*6,v*.65,17);
            double streak=1-fade(abs(noise(5704,u+8*stratum,v*.72,27))/.28);
            double widening=fade((length-16)/39.);
            double bend=widening*(channel*10+stratum*4);
            double d=max(0,length-20+bend);
            double slope=.20*d+.0087*d*d;
            double swell=widening*(ribs*2.1+stratum*1.6+noise(2014,x,z,7)*.68-(streak-.21)*2.3);
            double limit=max(.15,slope+swell);
            if(rise<=limit)continue;
            double excess=rise-limit;
            // Relax from the end of the approach, well before the outer
            // edge. A short fade can put two steep cuts on the same slope
            // where a mountain road passes a second, lower landmark.
            double change=excess*excess/(excess+6)*fade((RANGE-length)/(RANGE-60.));
            if(delta>0)down=max(down,change);
            else up=max(up,min((land-SEA-1)*1.20,change));
        }
        return land-down+up;
    }
    // Preserve every occupied square, including underground stairs and
    // the far corners of enclosures. Dissolve into the outer field.
    static double weight(int x,int z,int dx,int dz,int edge,double distance) {
        if(edge<=19)return 1;
        if(distance<=5||edge>=70)return 0;
        double a=max(0,abs(dx)-20),b=max(0,abs(dz)-20);
        double r=sqrt(a*a+b*b);
        double length=28+noise(3631,x,z,31)*6+noise(8017,x,z,14)*2.5;
        return (1-fade((r-2)/length))*fade((distance-5)/min(11,distance-5+edge-19));
    }
}
