package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;
import static cn.crownatlas.SailingLane.*;

/** Offline geometry check against the actual map survey, including bridge
 * soffits, daymarks, side berths, harbour cranes, reefs and reserved works.
 * Run with the survey tools and map classes on the class path. */
public final class SailingLaneCheck {
    private static final double HALF_LENGTH=12.5, HALF_BEAM=4.5;
    // The two yards are at stations +/-5. Allow the projecting canvas,
    // yard ends and the pennant above the 18-block mainmast.
    private static final double RIG_LENGTH=8, RIG_BEAM=7.25;
    private static final int AIR_DRAFT=23;
    private SailingLaneCheck(){}

    private static void require(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    private static double gap(Pose a,Pose b){return hypot(a.x()-b.x(),a.z()-b.z());}
    private static void pier(Tidewater.Haven h){
        int port=h.style();
        var plan=HarbourPlan.ALL[port];
        var ship=berth(port);
        var gate=gangway(port);
        require(ship.x()==plan.x(-12,200)+.5&&ship.z()==plan.z(-12,200)+.5,"ship origin");
        require(gate.x()==plan.x(-17,200)+.5&&gate.z()==plan.z(-17,200)+.5,"gate origin");
        require(gap(ship,gate)==HALF_BEAM+.5&&safe(ship.x(),ship.z(),ship.yaw()),"berth clearance");
        require(!safe(gate.x(),gate.z(),ship.yaw()),"gate collision");
        int depth=999;
        for(int u=-16;u<=-8;u++)for(int v=188;v<=212;v++){
            int x=plan.x(u,v),z=plan.z(u,v),c=LegacyFleetAudit.column(x,z);
            require(c>=2&&c<256,"pier obstruction "+x+","+z);
            depth=min(depth,c);
        }
        int bedLow=999,bedHigh=-999;
        for(int u=-23;u<=-17;u++)for(int v=199;v<=201;v++){
            int bed=Atlas.at(plan.x(u,v),plan.z(u,v)).bed();
            require(bed<Relief.SEA,"dry finger foundation");
            bedLow=min(bedLow,bed);bedHigh=max(bedHigh,bed);
        }
        System.out.printf(Locale.ROOT,
                "port=%d %s pier=%.1f,66,%.1f gate=%.1f,67,%.1f hull=%.1f,67,%.1f depth=%d " +
                "fingerBed=%d..%d centreFairway=15%n",port,h.name(),plan.x(-26,200)+.5,
                plan.z(-26,200)+.5,gate.x(),gate.z(),ship.x(),ship.z(),depth,bedLow,bedHigh);
    }

    private static final class Survey {
        int depth=999,air=999;
        double width=999,margin=999,maxCurve,maxSeaCurve;
        String nearest="";

        void sample(Pose p,double pad){
            double f=-sin(toRadians(p.yaw())),g=cos(toRadians(p.yaw()));
            double e=(abs(f)+abs(g))*.5;
            int x0=(int)floor(p.x()),z0=(int)floor(p.z());
            // A 25 x 9 hull plus a five-block halo. Projection onto either
            // ship axis separates a whole column from the swept rectangle.
            for(int x=x0-19;x<=x0+19;x++)for(int z=z0-19;z<=z0+19;z++){
                double dx=x+.5-p.x(),dz=z+.5-p.z();
                double along=abs(dx*f+dz*g)-e-pad;
                double cross=abs(dx*g-dz*f)-e-pad;
                if(along>HALF_LENGTH+4||cross>HALF_BEAM+4)continue;
                int c=LegacyFleetAudit.column(x,z);
                double spare=max(along-HALF_LENGTH,cross-HALF_BEAM);
                if(c>=0){
                    if(spare<=0)depth=min(depth,c&255);
                    if(c>=256&&(spare<=0||along<=RIG_LENGTH&&cross<=RIG_BEAM))air=min(air,(c>>>8)-1);
                    continue;
                }
                // The reserved harbour footprint (-4) includes low docks
                // and piles which the yards intentionally overhang. Its
                // crane is at v=179, well behind the after yard at v=195.
                if(c!=-4&&along<=RIG_LENGTH&&cross<=RIG_BEAM&&!lowLight(x,z,c))
                    throw new AssertionError("yard clearance "+x+","+z+" code="+c);
                if(spare<margin){
                    margin=spare;
                    nearest=x+","+z+" code="+c;
                }
                if(along<=HALF_LENGTH)width=min(width,2*cross);
            }
        }

        private boolean lowLight(int x,int z,int code){
            // Lateral buoy lanterns end at Y=69, below the canvas. The
            // taller turning lights must clear the full rig footprint.
            if(code!=-5)return false;
            for(var b:Atlas.tile(x,z).lights)
                if(b.kind()<2&&abs(x-b.x())<=1&&abs(z-b.z())<=1)return true;
            return false;
        }

        void run(SailingLane lane){
            double length=lane.length();
            require(gap(lane.at(-1),berth(lane.from()))<1e-6,"departure");
            require(gap(lane.at(length+1),berth(lane.to()))<1e-6,"arrival");
            require(!lane.at(lane.asternAt()-.01).astern()&&lane.at(lane.asternAt()).astern(),"gear change");
            require(abs(gap(lane.at(lane.asternAt()),berth(lane.to()))-(length-lane.asternAt()))<1e-6,"stern run");
            Pose p=lane.at(0);
            double s=0,nextProjection=0;
            while(s<length){
                boolean close=s<220||length-s<220;
                double step=min(close?.125:1,length-s);
                Pose q=lane.at(s+step);
                double curve=lane.curvatureLimit(s,s+step);
                maxCurve=max(maxCurve,curve);
                if(!close)maxSeaCurve=max(maxSeaCurve,curve);
                if(curve>1/11.99||abs(toRadians(q.yaw()-p.yaw()))>curve*step+2e-6||gap(p,q)>step+1e-7)
                    throw new AssertionError("jump "+s+" "+p+" "+q);
                if(!safe(p.x(),p.z(),p.yaw())||!safe(p.x(),p.z()))throw new AssertionError("chart guard "+s+" "+p);
                if(s>=nextProjection){
                    double result=lane.project(p.x(),p.z(),s-3);
                    if(abs(result-s)>1e-5)throw new AssertionError("projection "+s+" vs "+result);
                    nextProjection=s+15;
                }
                // Between samples the centre can move half a step. The
                // furthest corner also travels at most its angular arc.
                double pad=step*.5*(1+hypot(HALF_BEAM,HALF_LENGTH)*curve)+1e-5;
                sample(lane.at(s+step*.5),pad);
                p=q;s+=step;
            }
            System.out.printf(Locale.ROOT,"route=%d>%d blocks=%.3f asternAt=%.3f radius=%.2f seaRadius=%.2f " +
                    "depth=%d air=%s width>=%.2f hullMargin>=%.3f by %s%n",lane.from(),lane.to(),length,lane.asternAt(),
                    1/maxCurve,1/maxSeaCurve,depth,air==999?"sky":String.valueOf(air),
                    min(17,width),min(4,margin),nearest);
            require(maxSeaCurve<1/30.&&depth>=2&&air>=AIR_DRAFT&&margin>0,"hull envelope "+nearest);
        }
    }
    public static void main(String[] args){
        for(var h:Tidewater.cities)pier(h);
        for(var b:Tidewater.lights())require(!safe(b.x()+.5,b.z()+.5),"missed light");
        int count=0;
        for(int a=0;a<9;a++)for(int b=0;b<9;b++){
            var lane=between(a,b);
            if(lane==null)continue;
            require(min(a,b)!=5&&min(a,b)>=4&&abs(a-b)==1,"uncharted service");
            new Survey().run(lane);
            count++;
        }
        require(count==6,"schedule");
    }
}
