package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;

/** Plain JDK regression for the two observed helm crossings on the Amber
 * passage. A clear final position alone is insufficient: vanilla resolves
 * the larger horizontal axis first, one box at a time. */
public final class HelmSweepCheck {
    private static final double BODY=.6000000238418579/2;
    private static final HelmShape FULL=new HelmShape(-8,.52,.16,1.65);
    private static final class Stats {
        int samples,hits,warnings;
        double worst,where;
        void point(double d,double m){
            samples++;
            if(d>.001)hits++;
            if(d>.25)warnings++;
            if(d>worst){worst=d;where=m;}
        }
    }
    private static final Stats legacy=new Stats(),now=new Stats();
    // A player's square footprint becomes a point against an expanded box.
    private record Box(double x,double z,double rx,double rz){
        static Box of(ShipFrame f,HelmShape h){
            return new Box(f.wx(0,h.v()),f.wz(0,h.v()),
                    BODY+abs(f.c())*h.halfWidth()+abs(f.s())*h.halfDepth(),
                    BODY+abs(f.s())*h.halfWidth()+abs(f.c())*h.halfDepth());
        }
        static double limit(double centre,double span,double start,double amount){
            if(amount>0&&start<=centre-span)return min(amount,centre-span-start);
            if(amount<0&&start>=centre+span)return max(amount,centre+span-start);
            return amount;
        }
        double moveX(double px,double pz,double delta){return abs(pz-z)>=rz?delta:limit(x,rx,px,delta);}
        double moveZ(double px,double pz,double delta){return abs(px-x)>=rx?delta:limit(z,rz,pz,delta);}
    }
    private static double clip(Box[] boxes,double x,double z,double dx,double dz){
        boolean zFirst=abs(dx)<abs(dz);
        double ax=dx,az=dz;
        if(zFirst){for(var b:boxes)az=b.moveZ(x,z,az);z+=az;}
        for(var b:boxes)ax=b.moveX(x,z,ax);
        x+=ax;
        if(!zFirst)for(var b:boxes)az=b.moveZ(x,z,az);
        return hypot(dx-ax,dz-az);
    }
    private static void require(boolean pass,String reason){if(!pass)throw new AssertionError(reason);}
    private static Box[] helm(ShipFrame frame){
        return new Box[]{Box.of(frame,HelmShape.WHEEL),Box.of(frame,HelmShape.POST)};
    }
    private static ShipFrame frame(SailingLane.Pose p){return ShipFrame.of(p.x(),p.z(),p.yaw());}
    private static void sweep(SailingLane line,double at,int lag,int hold){
        // Keep all centre and heading packets. Skip only 0/1/2 client
        // advances, then exercise every step through normal catch-up.
        var blend=new DeckMotion();
        double first=at-(lag+hold+1)*.5;
        var prev=frame(line.at(first));
        blend.reset(prev.x(),prev.z(),line.at(first).yaw());
        for(int i=1;i<=hold+4;i++){
            var packet=line.at(first+i*.5);
            blend.accept(packet.x(),packet.z());
            if(i<=hold)continue;
            require(blend.advance(packet.yaw()),"unexpected interpolation reset");
            var next=ShipFrame.of(blend.x(),blend.z(),blend.yaw());
            var ship=frame(line.at(first+(lag+i)*.5));
            var older=new Box[]{Box.of(ship,FULL)};
            var body=helm(ship);
            for(int side:new int[]{-1,1})for(int position=0;position<3;position++){
                double u=side*switch(position){case 0->1.5023;case 1->1.50549;default->1.50678;};
                double v=switch(position){case 0->-6.256;case 1->-6.209;default->-6.21169;};
                double px=prev.wx(u,v),pz=prev.wz(u,v);
                double dx=next.wx(u,v)-px,dz=next.wz(u,v)-pz;
                legacy.point(clip(older,px,pz,dx,dz),at);
                now.point(clip(body,px,pz,dx,dz),at);
            }
            prev=next;
        }
    }
    private static void physical(){
        require(HelmShape.POST.height()>=1.3&&HelmShape.WHEEL.height()>=1.6,"helm too low");
        for(int yaw=0;yaw<360;yaw++){
            var f=ShipFrame.of(0,0,yaw);var shapes=helm(f);
            // Both approaches must still strike a solid helm. Walking down
            // the open aisle must not be treated as a walk into its rim.
            for(int side:new int[]{-1,1}){
                double start=-8+side*1.2;
                double stop=-8+side*.2;
                double dx=f.wx(0,stop)-f.wx(0,start),dz=f.wz(0,stop)-f.wz(0,start);
                require(clip(shapes,f.wx(0,start),f.wz(0,start),dx,dz)>.15,"hollow helm");
                require(clip(shapes,f.wx(side*1.5,start),f.wz(side*1.5,start),dx,dz)<.001,"blocked aisle");
            }
        }
    }
    public static void main(String[] args){
        physical();
        for(int direction:new int[]{1,-1}){
            var lane=SailingLane.between(direction==1?7:8,direction==1?8:7);
            for(int start:new int[]{5420,8030}){
                int stop=start==5420?5550:8150;
                for(double p=start+.179820748346;p<stop;p+=.25){
                    double at=direction==1?p:lane.length()-p;
                    for(int lag=1;lag<=3;lag++)for(int hold=0;hold<=2;hold++)sweep(lane,at,lag,hold);
                }
            }
        }
        System.out.printf(Locale.ROOT,"HelmSweepCheck samples=%d oldWarnings=%d oldPeak=%.4f oldAt=%.3f "+
                "clips=%d warnings=%d peak=%.4f at=%.3f%n",
                now.samples,legacy.warnings,legacy.worst,legacy.where,now.hits,now.warnings,now.worst,now.where);
        require(legacy.warnings>0,"old hazard not exercised");
        require(now.warnings==0,"helm still blocks a normal packet");
    }
}
