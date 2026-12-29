package cn.crownatlas;

import static cn.crownatlas.Relief.*;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/** Break up the planar faces of high road cuts beyond city gates.
 * Work in metres along the gate normal and across it. The two banks
 * drain independently. Do not sample neighbour heights or load chunks. */
final class MountainCut {
    private MountainCut(){}

    private static double lobe(double offset,double width){
        return 1-fade(abs(offset)/width);
    }

    static double relief(Atlas.Tile tile,CityPlan c,int x,int z,double distance,double rise,double above){
        if(distance<=8||distance>=98||rise<=24||above<=1)return 0;
        int side=abs(x)>abs(z)?(x>=0?0:2):(z>=0?1:3);
        int from=x*DX[side]+z*DZ[side],across=z*DX[side]-x*DZ[side];
        int u=from-c.radius[side];
        // Leave the gate apron, the roadway and the joins between sides alone.
        if(u<=18||from>=c.limit+102||from-abs(across)<=2||!c.hasGate(side))return 0;
        if(c.port!=null&&z*c.port.sign()>128)return 0;
        int flank=across-c.gateShift(side),v=abs(flank);
        if(v<=5||v>=108)return 0;
        double toe=fade((above-1)/16),shoulder=fade((distance-8)/19);
        double w=fade((rise-24)/56)*toe
                *fade((u-18)/28.)*fade((c.limit+102-from)/29.)
                *fade((from-abs(across)-2)/25.)
                *shoulder*fade((98-distance)/27)
                *fade((v-5)/12.)*fade((108-v)/30.);
        if(c.port!=null)w*=fade((128-c.port.sign()*z)/24.);
        if(w<=0)return 0;

        // Respect the entire survey used for baked gully corrections.
        for(int i=0;i<tile.banks.size();i++){
            var p=tile.banks.get(i);
            int d=max(abs(c.t.x()+x-p.x()),abs(c.t.z()+z-p.z()));
            if(d<=Gully.R)return 0;
            if(d<Gully.R+24)w*=fade((d-Gully.R)/24.);
        }

        // Oblique ribs, narrower tributaries and broken facets below them.
        int seed=1197+37*c.t.id()+7*side+(flank<0?3:0);
        double along=u-.55*v;
        double bend=8*noise(seed,along,v,41)+3*noise(seed+1,u,v,21);
        double a=along+bend,b=.34*v+.12*u;
        double ribs=noise(seed+2,a,b,22);
        double split=noise(seed+3,a+.32*v,b,10);
        double facets=noise(seed+4,.72*u+.38*v,.24*u-.88*v,7);
        double section=16*ribs+7*split+2*facets-2;
        double rock=1-.52*fade((rise-182)/96);
        double delta=w*rock*section;
        // A broad gully divides into two shorter, offset cuts. On the
        // lower bank, weathered shoulders reach closer to the road than
        // the main fold. Reuse its masks, including the survey exclusions.
        if(rise>84&&u>24&&u<92&&above<76&&v<79){
            // Both factors are positive after the w check. The ratios
            // stay bounded as either reaches the edge of its support.
            double foot=w*fade((above-1)/8)*fade((distance-8)/13)/(toe*shoulder);
            double exposure=foot*fade((rise-84)/68)*fade((u-24)/20.)*fade((92-u)/26.)
                    *fade((76-above)/38.)*fade((79-v)/22.);
            double skew=.4+.02*(hash(seed,7,0)%13);
            double span=8.6+2*ribs+1.4*split;
            double channel=u-skew*v+.43*bend+1.35*split-25-hash(seed,6,0)%19;
            double branch=u-.25*v+.34*bend+1.85*ribs+.85*split-45-hash(seed,5,0)%17;
            double lip=branch-7+.32*(v-20)+1.3*facets;
            double main=-5.3*lobe(channel,span)+3.25*lobe(channel+span,.85*span);
            double fork=-4*lobe(branch,6+split)+3.3*lobe(branch+7,5.6)*fade((45-v)/19.);
            double spur=(2.8*lobe(lip,4.7)-1.7*lobe(lip-5.8,5.3))*fade((33-v)/12.);
            delta+=exposure*rock*(main+fork*fade((59-v)/24.)+spur);
        }
        // Incise more than we raise. Merge channels into the foot of the
        // slope without dropping below the projected city ground.
        double room=above-1;
        return delta>=0?.58*delta:delta*room/sqrt(room*room+delta*delta);
    }
}
