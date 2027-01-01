package cn.crownatlas;

import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.LegacyFleetAudit.*;
import static cn.crownatlas.Relief.SEA;

/** Offline, fresh terrain. Certifies the three outflow centre lines, not
 * shipping schedules, simultaneous traffic or the small-boat network.
 * A straight formation of four 14.5-wide rigs needs 58 + 3*2 + 2*2 m.
 * One turning ship fits in a disc of radius hypot(12.5, .5). Cover all
 * columns touched by a 34 m disc translated along the 12 m chart chords,
 * including both end caps. No step-size assumption between stations. */
public final class WaterProfileAudit {
    private static final double RADIUS=max(hypot(12.5,.5),(4*14.5+3*2+2*2)/2);
    private static final double COAST=28; // three rigs plus space at the turn lights
    private static final int AIR=86-SEA, DEPTH=4;
    private final Set<RiverSpan> crossings=new HashSet<>();
    private int checks,depth=999,air=999;

    private void chord(P a,P b,double radius){
        double dx=b.x()-a.x(),dz=b.z()-a.z(),len=dx*dx+dz*dz;
        if(len==0)throw new AssertionError("Repeated river point "+a);
        double check=radius+sqrt(.5); // cell centre to far corner
        // Sweep along the longer axis. The other coordinate changes by
        // at most one per step, hence the sqrt(2) projected strip bound.
        boolean east=abs(dx)>=abs(dz);
        double step=east?dx:dz,slope=(east?dz:dx)/step;
        int r=(int)floor(check),w=(int)ceil(check*sqrt(2));
        for(int i=(int)min(0,step)-r;i<=max(0,step)+r;i++){
            int mid=(int)round(i*slope);
            for(int j=mid-w;j<=mid+w;j++){
                int px=east?i:j,pz=east?j:i;
                double f=Relief.clamp((px*dx+pz*dz)/len);
                double u=px-f*dx,v=pz-f*dz;
                if(u*u+v*v>check*check)continue;
                int x=a.x()+px,z=a.z()+pz;
                // Includes complete light and landmark bounding boxes, road
                // obstructions, reserved footprints and the bridge soffit.
                int value=column(x,z),draft=value&255,roof=(value>>8)-1;
                if(value<0||draft<DEPTH||roof>=0&&roof<AIR)
                    throw new AssertionError("Obstruction "+x+","+z+" near "+a+".."+b+
                        (value<0?" column="+value:" depth="+draft+" air="+roof));
                checks++;
                depth=min(depth,draft);
                if(roof>=0){
                    air=min(air,roof);
                    crossings.add(Atlas.tile(x,z).crossing);
                }
            }
        }
    }
    // Width is descriptive. Trace the normal through columns until the
    // first bank, clipping open sea at 192 m either side of the centre.
    private static double bank(int x,int z,double dx,double dz){
        double tx=1/abs(dx),tz=1/abs(dz),a=tx*.5,b=tz*.5,d=0;
        while(d<192){
            if(!Atlas.at(x,z).water())return d;
            d=min(a,b);
            if(a<=d){a+=tx;x+=dx>0?1:-1;}
            if(b<=d){b+=tz;z+=dz>0?1:-1;}
        }
        return 192;
    }
    private static double[] widths(Outflow.Channel c){
        var widths=new ArrayList<Double>();
        for(int v=c.head+672;v<c.end-3180;v+=8){
            int x=c.x(v),z=c.z(v),dx=c.x(v+6)-c.x(v-6),dz=c.z(v+6)-c.z(v-6);
            double len=hypot(dx,dz);
            widths.add(bank(x,z,-dz/len,dx/len)+bank(x,z,dz/len,-dx/len));
        }
        return widths.stream().mapToDouble(Double::doubleValue).sorted().toArray();
    }
    private void verify(Outflow.Channel c){
        if(Relief.coast(c.x(c.end),c.z(c.end))>=-520||Inland.shore(c.x(c.head),c.z(c.head))>=0)
            throw new AssertionError("Disconnected end "+c.name);
        // A reversed chart starts at the other end. Its chord grid need
        // not coincide with the outward grid on a non-multiple of 12.
        for(boolean out:new boolean[]{true,false}){
            var pts=line(out?c.head:c.end,out?c.end:c.head,c::x,c::z);
            for(int i=1;i<pts.size();i++)chord(pts.get(i-1),pts.get(i),RADIUS);
        }
        var spans=Atlas.graph.spans.stream().filter(b->b.river==c).toList();
        if(crossings.size()!=spans.size()||!crossings.containsAll(spans)||air==999)
            throw new AssertionError("Incomplete crossing survey "+c.name);
        double[] w=widths(c);
        System.out.printf(Locale.ROOT,
            "OUTFLOW %s checks=%d bridges=%d clearance=%.0f depth=%d air=%d midstream min/p10/median=%.1f/%.1f/%.1f%n",
            c.name,checks,crossings.size(),RADIUS*2,depth,air,w[0],w[w.length/10],w[w.length/2]);
    }
    private static void connectors(){
        var lake=new WaterProfileAudit();
        var sea=new WaterProfileAudit();
        int inner=0,outer=0;
        for(var e:SkiffLines.trunks()){
            boolean inland=e.a()<21;
            if(inland)inner++;else outer++;
            var p=e.pts();
            for(int i=2;i<p.size();i+=2){
                P a=new P(p.get(i-2),p.get(i-1)),b=new P(p.get(i),p.get(i+1));
                (inland?lake:sea).chord(a,b,inland?RADIUS:COAST);
            }
        }
        if(inner!=3||outer!=4)throw new AssertionError("Missing lake or coastal connector");
        System.out.printf(Locale.ROOT,
            "CONNECTORS lake=%d width=%.0f depth=%d checks=%d coast=%d width=%.0f depth=%d checks=%d%n",
            inner,RADIUS*2,lake.depth,lake.checks,outer,COAST*2,sea.depth,sea.checks);
    }
    // The side waters are short excursions. Keep each tested reach
    // separate: a ford, embankment or bog can interrupt the next one.
    private static void rowing(String name,int... points){
        int minimum=999,checks=0;
        double distance=0;
        for(int i=2;i<points.length;i+=2){
            int x=points[i-2],z=points[i-1],dx=points[i]-x,dz=points[i+1]-z;
            int n=max(abs(dx),abs(dz));
            distance+=hypot(dx,dz);
            for(int k=0;k<=n;k++){
                int a=x+(int)round(dx*(double)k/n),b=z+(int)round(dz*(double)k/n);
                for(int u=a-2;u<=a+2;u++)for(int v=b-2;v<=b+2;v++){
                    var c=Atlas.at(u,v);
                    // OldBridge has a dedicated vaulted opening here,
                    // m=4..7 in the block writer. Its soffit is y>=69.
                    boolean vault=u>=243&&u<=248&&abs(v)<=3&&c.span()&&c.road()&&c.y()==72;
                    if(SEA-c.bed()<2||c.reserved()||c.spur()||c.quay()||!vault&&(c.span()||c.road()))
                        throw new AssertionError("Blocked rowing reach "+name+" at "+u+","+v);
                    minimum=min(minimum,SEA-c.bed());
                    checks++;
                }
            }
        }
        System.out.printf(Locale.ROOT,"LOCAL %s length=%d depth=%d columns=%d%n",
            name,round(distance),minimum,checks);
    }
    public static void main(String... args){
        if(RiverSpan.AIR<AIR||Outflow.SHIPPING<RADIUS)throw new AssertionError("Undersized river reserve");
        for(var c:Outflow.channels)new WaterProfileAudit().verify(c);
        connectors();
        rowing("valley",266,-666,169,-203,169,-177,176,-137,183,-110,217,-44,245,-6,
            245,0,246,9,335,149,335,266,259,655,250,679);
        rowing("west-bog",569,60,561,75,561,175,564,235,586,270,605,280);
        rowing("east-bog",770,628,819,696,820,764);
        rowing("north-pool",436,-562,498,-539);
        rowing("reed-pool",494,-407,490,-361,475,-335);
    }
}
