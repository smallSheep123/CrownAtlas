package cn.crownatlas;

import java.util.List;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.Relief.*;

/** A bridge is pegged where the surveyed road crosses the centre of a
 * navigable river. Stations run along the road. Openings are measured
 * across the water, so even the diagonal crossings keep their clear width. */
final class RiverSpan {
    enum Form { VAULT, BRACE, TRESTLE, NEEDLE }
    static final int RUN=272;
    // PassageClearance tests every column from sea + 1 up to and
    // including y=86. Older low arches admitted only rowing craft.
    static final int AIR=86-SEA;
    final Outflow.Channel river;
    final int x,z,route,a,b;
    final double station,skew;
    final Form form;
    private RiverSpan(Outflow.Channel river,Point p,double station,int route,int a,int b,double previous){
        this.river=river;this.station=station;this.route=route;this.a=a;this.b=b;
        x=(int)round(p.x());z=(int)round(p.z());
        int v=river.v(x,z),lo=max(river.head,v-18),hi=min(river.end,v+18);
        skew=hypot(river.x(hi)-river.x(lo),river.z(hi)-river.z(lo))/(hi-lo);
        // Lead with the bank grade and the kind of road at this crossing.
        if(route==PASS || route==HUNT)form=Form.NEEDLE;
        else if(river.axis==0&&route==CART)form=Form.BRACE;
        else if(previous<74)form=Form.TRESTLE;
        else if(route==CART||river.axis<0&&previous<100||river.axis>0&&previous<78)form=Form.BRACE;
        else form=Form.VAULT;
    }
    // Common channel order for the printed route book and all test views.
    static List<RiverSpan> ordered(){
        var rivers=java.util.Arrays.asList(Outflow.channels);
        return Atlas.graph.spans.stream()
            .sorted(java.util.Comparator.comparingInt((RiverSpan s)->rivers.indexOf(s.river))
                .thenComparingInt(s->s.river.v(s.x,s.z))).toList();
    }
    private static int gap(Outflow.Channel c,Point p){
        int x=(int)round(p.x()),z=(int)round(p.z()),v=c.v(x,z);
        if(v<c.head||v>c.end)return Integer.MAX_VALUE;
        return c.u(x,z)-c.u(c.x(v),c.z(v));
    }
    static void plan(List<RiverSpan> spans,List<Point> path,double[] d,double[] h,
                     double limit,int route,int a,int b){
        for(int i=1;i<d.length;i++){
            Point p=path.get(i-1),q=path.get(i);
            Outflow.Channel c=Outflow.near((int)round(p.x()),(int)round(p.z()));
            if(c==null)continue;
            int from=gap(c,p),to=gap(c,q);
            if(abs(from)>90||abs(to)>90||!(from<0&&to>=0||from>0&&to<=0))continue;
            double f=from/(double)(from-to),s=mix(d[i-1],d[i],f);
            var crossing=new RiverSpan(c,p.at(q,f),s,route,a,b,mix(h[i-1],h[i],f));
            spans.add(crossing);
            // Rounded crest and short vertical curves on each approach.
            // Limit the steepest part of the ramp to one metre in eight.
            double rise=min(limit,.125);
            double peak=SEA+1+AIR+8.75;
            for(int j=0;j<d.length;j++){
                double run=abs(d[j]-s);
                if(run>=RUN)continue;
                double curve=run<=64?run*run/128:run-32;
                double y=peak-rise*curve;
                // Smooth maximum retains the existing grade on higher banks.
                double k=max(0,1.5-abs(y-h[j]));
                double target=max(h[j],y)+k*k/6;
                if((j==0||j==d.length-1)&&target>h[j]+1e-7)
                    throw new IllegalStateException("Bridge ramp reaches gate "+a+" "+b);
                h[j]=target;
            }
        }
    }
    static RiverSpan on(Atlas.Tile tile,int x,int z,double station,int route){
        var s=tile.crossing;
        if(s==null||route!=s.route||abs(station-s.station)>=RUN||abs(x-s.x)>RUN||abs(z-s.z)>RUN)return null;
        return s;
    }
    // Keep the original riverbanks beneath a long ramp instead of moving
    // them up with the carriageway. Ease the last three metres into the soil.
    double support(double grade,double raw,double along){
        return fade((grade-raw-2.0)/3.0)*fade((RUN-abs(along-station))/28.);
    }

    // A pier's long axis follows the river. On a bend, compensate for the
    // slope of the centreline; otherwise an oblique opening looks pinched.
    int cross(int x,int z){
        return (int)round(river.distance(x,z)/skew);
    }
    int half(){return Outflow.SHIPPING+switch(form){case VAULT -> 12;case BRACE -> 10;case TRESTLE -> 9;case NEEDLE -> 8;};}
    int shaft(){return switch(form){case NEEDLE -> 2;case TRESTLE -> 3;default -> 4;};}
    // First solid course below the deck in the navigation opening.
    // Both the actual block writer and the offline ship survey use this.
    int soffit(Atlas.Cell c,int across){
        double u=min(1,across/(double)half());
        int rib=switch(form){
            case VAULT -> 3+(int)round(min(18,c.y()-SEA-9)*(1-sqrt(max(0,1-u*u))));
            case BRACE -> 2+max(0,across-half()+11);
            case TRESTLE -> 3+max(0,across-half()+8)*2/3;
            case NEEDLE -> 2+max(0,across-half()+12);
        };
        int floor=c.y()-rib;
        // When a diagonal meets a lower bank, retain a rectangle for the
        // full mast. Do not shave the crown beam on an invalid approach.
        if(across<=Outflow.SHIPPING+4)floor=min(c.y()-2,max(floor,SEA+1+AIR));
        return max(floor,c.bed()+1);
    }
    static int air(int x,int z,Atlas.Cell c){
        if(!c.span())return c.water()?999:0;
        var s=on(Atlas.tile(x,z),x,z,c.along(),c.route());
        if(s==null)return 0;
        int across=s.cross(x,z);
        // No passage is promised through the random gaps in the side bays.
        return across>=s.half()?0:max(0,s.soffit(c,across)-SEA-1);
    }
}
