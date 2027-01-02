package cn.crownatlas;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.abs;

/**
 * Cached geometry of one directed road polyline. A position comes from actual
 * arc length, never from vertex count or a compass shortcut. Pure arithmetic:
 * no world, tick, entity or place name. Build once per directed exit, then
 * query every soldier every tick; a query is a binary search and a few flops.
 *
 * <p>Conventions. Mileage runs from the departure end of this polyline. The
 * forward tangent is the unit direction of the segment being travelled, so at
 * a bend it takes the outgoing segment and jumps rather than curves; callers
 * blend turns themselves and must never teleport a follower to a vertex frame.
 * Positive lateral offset is the traveller's right, obtained by rotating the
 * tangent clockwise seen from above (rx=-tz, rz=tx). Reversing travel negates
 * the tangent and recomputes that right, so it stays the traveller's right.
 * Duplicate vertices are dropped. A line with no length is legal and frames to
 * its single point with zero directions. Mileage is clamped to both ends;
 * NaN or infinite mileage is rejected. Nothing here leaves this polyline, so a
 * parallel nearby road can never capture a position.</p>
 */
public final class MarchLine {
    /** A point on the line with unit forward and unit right directions. */
    public record Frame(double x,double z,double tx,double tz,double rx,double rz,int segment,double metres){
        /** The same point walked the other way; the right hand becomes the former left. */
        public Frame reversed(){return new Frame(x,z,-tx,-tz,-rx,-rz,segment,metres);}
        /** A point offset `right` metres to the traveller's right and `ahead` metres forward. */
        public double offsetX(double right,double ahead){return x+rx*right+tx*ahead;}
        public double offsetZ(double right,double ahead){return z+rz*right+tz*ahead;}
        /** Compass letter of the forward tangent by its dominant axis, or "?" when still. */
        public String heading(){
            if(tx==0&&tz==0)return "?";
            return abs(tx)>=abs(tz)?(tx>0?"e":"w"):(tz>0?"s":"n");
        }
        /** Degrees clockwise from north (-z): 0 north, 90 east, 180 south, 270 west; NaN when still. */
        public double bearing(){
            if(tx==0&&tz==0)return Double.NaN;
            double b=Math.toDegrees(Math.atan2(tx,-tz));
            return b<0?b+360:b;
        }
    }
    private static final Map<RegionalRoads.Exit,MarchLine>CACHE=new HashMap<>();
    private final double[] x,z,cum;
    /** Total arc length in metres; never negative. */
    public final double length;

    /** The cached line for a directed exit. Exits are few and immutable, so this map is bounded. */
    public static synchronized MarchLine of(RegionalRoads.Exit exit){
        if(exit==null)throw new IllegalArgumentException("null exit");
        return CACHE.computeIfAbsent(exit,e->new MarchLine(e.line()));
    }
    public static synchronized int cached(){return CACHE.size();}

    public MarchLine(List<Point> line){
        if(line==null)throw new IllegalArgumentException("null line");
        var xs=new ArrayList<Double>();var zs=new ArrayList<Double>();
        for(var p:line){
            if(p==null||!Double.isFinite(p.x())||!Double.isFinite(p.z()))throw new IllegalArgumentException("bad vertex");
            int n=xs.size();
            if(n>0&&xs.get(n-1)==p.x()&&zs.get(n-1)==p.z())continue;
            xs.add(p.x());zs.add(p.z());
        }
        int n=xs.size();
        x=new double[n];z=new double[n];cum=new double[n];
        for(int i=0;i<n;i++){x[i]=xs.get(i);z[i]=zs.get(i);}
        for(int i=1;i<n;i++)cum[i]=cum[i-1]+Math.hypot(x[i]-x[i-1],z[i]-z[i-1]);
        length=n==0?0:cum[n-1];
    }

    /** Vertices after duplicate removal, for callers that need the bends. */
    public int vertices(){return x.length;}

    /** Arc length at vertex i, i in [0, vertices). */
    public double vertexMetres(int i){
        if(i<0||i>=x.length)throw new IndexOutOfBoundsException(i);
        return cum[i];
    }

    /** The frame at `metres` from the departure end, clamped into [0, length]. */
    public Frame at(double metres){
        if(!Double.isFinite(metres))throw new IllegalArgumentException("mileage "+metres);
        int n=x.length;
        if(n==0)return new Frame(0,0,0,0,0,0,0,0);
        double m=Math.max(0,Math.min(length,metres));
        if(n==1)return new Frame(x[0],z[0],0,0,0,0,0,0);
        int s=segment(m);
        double tx=x[s+1]-x[s],tz=z[s+1]-z[s],len=cum[s+1]-cum[s];
        tx/=len;tz/=len;
        double t=len==0?0:(m-cum[s])/len;
        return new Frame(x[s]+(x[s+1]-x[s])*t,z[s]+(z[s+1]-z[s])*t,tx,tz,-tz,tx,s,m);
    }
    /** Segment index holding m: the segment whose [cum[s],cum[s+1]) contains m; the last segment owns the end. */
    private int segment(double m){
        int lo=0,hi=x.length-2;
        while(lo<hi){
            int mid=(lo+hi+1)>>>1;
            if(cum[mid]<=m)lo=mid;else hi=mid-1;
        }
        return lo;
    }

    /** Mileage of the point on this line closest to (px,pz). A vertex belongs to its
     * outgoing segment, matching at(): the projection of an exact vertex returns that
     * vertex's cumulative length, and on a fold or tie the smaller mileage wins. */
    public double nearest(double px,double pz){
        if(!Double.isFinite(px)||!Double.isFinite(pz))throw new IllegalArgumentException("bad point");
        int n=x.length;
        if(n<=1)return 0;
        double best=Double.MAX_VALUE,bestM=0;
        for(int i=0;i<n-1;i++){
            double ax=x[i],az=z[i],bx=x[i+1]-ax,bz=z[i+1]-az;
            double l2=bx*bx+bz*bz;
            double t=l2==0?0:Math.max(0,Math.min(1,((px-ax)*bx+(pz-az)*bz)/l2));
            double dist=Math.hypot(ax+bx*t-px,az+bz*t-pz);
            // A later segment replaces the incumbent only when it is closer by
            // more than rounding noise; otherwise the earlier, smaller mileage stays.
            double scale=Math.max(Math.max(Math.abs(px),Math.abs(pz)),
                    Math.max(Math.max(Math.abs(ax),Math.abs(az)),Math.max(Math.abs(x[i+1]),Math.abs(z[i+1]))));
            if(dist+8*Math.ulp(scale)<best){
                best=dist;
                // Read the cumulative table directly at the ends of a segment so
                // the result is bit-identical to the vertex length at() searches on.
                bestM=t>=1?cum[i+1]:t<=0?cum[i]:cum[i]+(cum[i+1]-cum[i])*t;
            }
        }
        return bestM;
    }
}
