package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import static java.lang.Math.*;

/**
 * Distances along the three scheduled passages, in blocks. Geometry comes
 * from the same harbour frames and offshore channels as the chart. No world,
 * Atlas graph, chunk access or per-tick path finding. A return sailing uses
 * the other harbour's turning basin, so it has its own final approach.
 */
public final class SailingLane {
    public static final int DECK_Y=67;
    static final int BERTH_U=-12, GATE_U=-17, BERTH_V=200;
    private static final int BASIN_V=266, LEAD_V=294;
    public record Pose(double x,double z,float yaw,boolean astern){}
    private final int from,to;
    private final Leg[] legs;
    private final double asternAt;

    private static final class Services {
        static final List<SailingLane> ALL=build();
        static List<SailingLane> build(){
            var list=new ArrayList<SailingLane>();
            for(var pair:Tidewater.lanes){
                var a=Tidewater.cities[pair[0]];
                var b=Tidewater.cities[pair[1]];
                list.add(new SailingLane(a,b));
                list.add(new SailingLane(b,a));
            }
            return List.copyOf(list);
        }
    }
    /** Harbour IDs, not town IDs. There is no direct 6 to 8 service. */
    public static SailingLane between(int from,int to){
        for(var lane:Services.ALL)if(lane.from==from&&lane.to==to)return lane;
        return null;
    }
    private static Tidewater.Haven haven(int port){
        for(var h:Tidewater.cities)if(h.style()==port)return h;
        throw new IllegalArgumentException("No sea berth "+port);
    }
    private static int across(Tidewater.Haven h){return (h.style()%2==0?1:-1)*h.sign();}
    private static Point local(Tidewater.Haven h,int u,int v){
        return new Point(h.x()+.5+across(h)*u,h.portZ()+.5+h.sign()*v);
    }
    public static Pose berth(int port){
        var h=haven(port);
        var p=local(h,BERTH_U,BERTH_V);
        return new Pose(p.x,p.z,h.sign()>0?0:-180,false);
    }
    public static Pose gangway(int port){
        var h=haven(port);
        var p=local(h,GATE_U,BERTH_V);
        return new Pose(p.x,p.z,-90*across(h),false);
    }
    public int from(){return from;}
    public int to(){return to;}
    public double length(){return legs[legs.length-1].end();}
    /** Bring speed down to zero here, then back down the berth line. */
    public double asternAt(){return asternAt;}

    private record Point(double x,double z){
        double distance(Point b){return hypot(x-b.x,z-b.z);}
        double angle(Point b){return atan2(b.z-z,b.x-x);}
    }
    private static double wrap(double radians){return IEEEremainder(radians,2*PI);}

    // A line has zero curvature. Otherwise the heading changes by exactly
    // curvature radians per block. This preserves speed through every arc.
    private record Leg(Point origin,double start,double length,double heading,double curvature){
        double end(){return start+length;}
        double angle(double s){return heading+s*curvature;}
        Point point(double s){
            if(curvature==0)return new Point(origin.x+s*cos(heading),origin.z+s*sin(heading));
            return new Point(origin.x+(sin(angle(s))-sin(heading))/curvature,
                    origin.z+(cos(heading)-cos(angle(s)))/curvature);
        }
        double project(Point p){
            double dx=p.x-origin.x,dz=p.z-origin.z;
            double forward=dx*cos(heading)+dz*sin(heading);
            if(curvature==0)return max(0,min(length,forward));
            double side=dz*cos(heading)-dx*sin(heading);
            double s=atan2(forward*curvature,1-side*curvature)/curvature;
            if(s>=0&&s<=length)return s;
            return origin.distance(p)<point(length).distance(p)?0:length;
        }
    }
    private int index(double s){
        int lo=0,hi=legs.length-1;
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            if(legs[mid].end()<=s)lo=mid+1;else hi=mid;
        }
        return lo;
    }
    /** Exact upper bound on radians of turn per block over a swept interval. */
    double curvatureLimit(double start,double end){
        double limit=0;
        for(int i=index(start);i<legs.length&&legs[i].start<end;i++)
            limit=max(limit,abs(legs[i].curvature));
        return limit;
    }
    /** World-space block centres. Unwrapped MC yaw keeps the bow continuous
     * at the north meridian and when propulsion switches to reverse. */
    public Pose at(double blocks){
        double s=max(0,min(length(),blocks));
        var leg=legs[index(s)];
        var p=leg.point(s-leg.start);
        boolean reverse=s>=asternAt;
        double bow=leg.angle(s-leg.start)-(reverse?PI:0);
        return new Pose(p.x,p.z,(float)(toDegrees(bow)-90),reverse);
    }
    /** Project manual steering onto the chart. Expand the search with
     * cross-track distance. At the tangent between the swing and the stern
     * run, prefer the previous leg if there are two equally good matches. */
    public double project(double x,double z,double previous){
        var p=new Point(x,z);
        double best=max(0,min(length(),previous));
        var last=at(best);
        double gap=hypot(x-last.x,z-last.z);
        double window=128+4*gap,limit=best+window;
        for(int i=index(best-window);i<legs.length&&legs[i].start<=limit;i++){
            var leg=legs[i];
            double s=leg.project(p),d=leg.point(s).distance(p);
            if(d<gap-1e-8||abs(d-gap)<1e-8&&abs(leg.start+s-previous)<abs(best-previous)){
                gap=d;best=leg.start+s;
            }
        }
        return best;
    }

    private static final class Course {
        final List<Leg> legs=new ArrayList<>();
        Point p;
        double heading,distance;
        Course(Point p,double heading){this.p=p;this.heading=heading;}
        void run(double length,double curvature){
            var leg=new Leg(p,distance,length,heading,curvature);
            legs.add(leg);
            p=leg.point(length);heading=leg.angle(length);distance=leg.end();
        }
        void line(Point end){
            double d=p.distance(end);
            if(d<1e-7)return;
            heading+=wrap(p.angle(end)-heading);
            run(d,0);
        }
        void turn(double angle,double radius){
            run(radius*abs(angle),copySign(1/radius,angle));
        }
        // Two tangent, opposed arcs change lanes without changing the
        // heading at either end. Their common chord bisects the offset.
        void shift(Point end){
            double angle=2*wrap(p.angle(end)-heading);
            double radius=p.distance(end)/(4*sin(abs(angle)/2));
            turn(angle,radius);
            turn(-angle,radius);
        }
        void round(Point a,Point b,Point c,boolean mouth){
            double approach=a.angle(b),change=wrap(b.angle(c)-approach);
            if(abs(change)<1e-7)return;
            double trim=mouth?60:.48*min(a.distance(b),b.distance(c));
            line(new Point(b.x-trim*cos(approach),b.z-trim*sin(approach)));
            // Anchor each tangent to the chart. Computing the next tangent
            // from the tail of a sub-block straight amplifies roundoff.
            heading+=wrap(approach-heading);
            turn(change,trim/tan(abs(change)*.5));
        }
    }
    // Follow 12-block chords as in ShippingChart, reserving longer tangent
    // runs on both sides of the mouth for a proper rounding of the headland.
    private static void channel(List<Point> points,Tidewater.Haven h,boolean outward){
        int start=160+LEAD_V,end=h.riverMouth()-84;
        int n=(int)round((end-start)/12.);
        for(int k=0;k<=n;k++){
            int v=start+(int)round((end-start)*(outward?k:n-k)/(double)n);
            points.add(new Point(h.channelX(v)+.5,h.waterZ(v)+.5));
        }
    }
    private static Point offshore(int x,int sign){
        return new Point(x+.5,sign*round(Tidewater.offshore(x))+.5);
    }
    private SailingLane(Tidewater.Haven a,Tidewater.Haven b){
        from=a.style();to=b.style();
        var course=new Course(local(a,BERTH_U,BERTH_V),a.sign()*PI/2);
        course.line(local(a,BERTH_U,217));
        course.shift(local(a,0,296));
        var points=new ArrayList<Point>();
        channel(points,a,true);
        int first=points.size();
        points.add(offshore(a.x(),a.sign()));
        int dx=Integer.signum(b.x()-a.x()),span=abs(b.x()-a.x())-168;
        int n=(int)round(span/12.);
        for(int k=0;k<=n;k++){
            int x=a.x()+dx*(84+(int)round(span*k/(double)n));
            points.add(offshore(x,a.sign()));
        }
        int last=points.size();
        points.add(offshore(b.x(),b.sign()));
        channel(points,b,false);
        for(int i=1;i<points.size()-1;i++)
            course.round(points.get(i-1),points.get(i),points.get(i+1),i==first||i==last);
        course.line(local(b,0,LEAD_V));
        // Pass the last buoy pair, swing in the basin outside both heads,
        // then back in on the same axis used for the next departure.
        course.shift(local(b,-BERTH_U,BASIN_V));
        course.turn(-across(b)*b.sign()*PI,-BERTH_U);
        asternAt=course.distance;
        course.heading+=PI;
        course.run(BASIN_V-BERTH_V,0);
        legs=course.legs.toArray(Leg[]::new);
    }

    /** Charted pier, reef and beacon reservations. The landing sites include
     * their underwater skirts. No terrain generation or world access. */
    private record Hazard(double x,double z,double rx,double rz,boolean high){}
    private static final class Marks {
        static final Hazard[] ALL=build();
        static final double MAX_RX=java.util.Arrays.stream(ALL).mapToDouble(Hazard::rx).max().orElseThrow();
        private static Hazard[] build(){
            var list=new ArrayList<Hazard>();
            for(var b:Tidewater.lights()){
                double w=b.kind()<2?1.5:4.5;
                list.add(new Hazard(b.x()+.5,b.z()+.5,w,w,b.kind()>=2));
            }
            for(var s:SeaMarks.sites())
                list.add(new Hazard(s.x()+.5,s.z()+.5,s.rx()+.5,s.rz()+.5,true));
            list.sort(java.util.Comparator.comparingDouble(Hazard::x));
            return list.toArray(Hazard[]::new);
        }
        static int first(double minX){
            int lo=0,hi=ALL.length;
            while(lo<hi){
                int mid=(lo+hi)>>>1;
                if(ALL[mid].x<minX)lo=mid+1;else hi=mid;
            }
            return lo;
        }
    }
    /** Waypoint clearance only, with a 9 by 9 beam footprint. */
    public static boolean safe(double x,double z){return safe(x,z,0,4.5,0);}
    /** Include the bow and stern when testing an actual vessel. */
    public static boolean safe(double x,double z,float yaw){
        return safe(x,z,yaw,12.5,0);
    }
    private static boolean safe(double x,double z,float yaw,double halfLength,double margin){
        if(!Double.isFinite(x)||!Double.isFinite(z)||!Float.isFinite(yaw))return false;
        double f=-sin(toRadians(yaw)),g=cos(toRadians(yaw));
        double w=halfLength*abs(f)+4.5*abs(g),d=halfLength*abs(g)+4.5*abs(f);
        for(var h:Tidewater.cities){
            double u=(x-.5-h.x())*across(h),v=(z-.5-h.portZ())*h.sign();
            if(abs(u)>100||v<90||v-d>253.5+margin)continue;
            if(v-d<184.5+margin)return false;
            for(int side=-1;side<=1;side+=2)
                if(intersects(59*side-u,219-v,41.5+margin,34.5+margin,f*across(h),g*h.sign(),halfLength,4.5))return false;
            if(v-d<202.5+margin&&v+d>197.5-margin&&u-w<GATE_U+.5+margin-1e-6)return false;
        }
        double radius=13.3+margin;
        for(int i=Marks.first(x-radius-Marks.MAX_RX);i<Marks.ALL.length;i++){
            var b=Marks.ALL[i];
            if(b.x>x+radius+Marks.MAX_RX)break;
            double dx=b.x-x,dz=b.z-z;
            if(abs(dx)>radius+b.rx||abs(dz)>radius+b.rz)continue;
            if(intersects(dx,dz,b.rx+margin,b.rz+margin,f,g,halfLength,4.5))return false;
            if(b.high&&halfLength>8&&intersects(dx,dz,b.rx+margin,b.rz+margin,f,g,8,7.25))return false;
        }
        return true;
    }
    private static boolean intersects(double x,double z,double w,double d,double f,double g,double halfLength,double halfWidth){
        return abs(x)<=w+halfLength*abs(f)+halfWidth*abs(g)&&abs(z)<=d+halfLength*abs(g)+halfWidth*abs(f)
                &&abs(x*f+z*g)<=halfLength+w*abs(f)+d*abs(g)
                &&abs(x*g-z*f)<=halfWidth+w*abs(g)+d*abs(f);
    }
    // A manual move must leave a clear withdrawal to the projected station.
    // First reject distant map objects using the entire swept range. Only
    // examine individual poses when that range contains a potential hazard.
    static boolean returnClear(double x,double z,float yaw,Pose centre){
        double x0=min(x,centre.x)-14,x1=max(x,centre.x)+14;
        double z0=min(z,centre.z)-14,z1=max(z,centre.z)+14;
        boolean near=false;
        for(int i=Marks.first(x0-Marks.MAX_RX);i<Marks.ALL.length;i++){
            var b=Marks.ALL[i];
            if(b.x>x1+Marks.MAX_RX)break;
            if(b.x+b.rx>=x0&&b.x-b.rx<=x1&&b.z+b.rz>=z0&&b.z-b.rz<=z1){near=true;break;}
        }
        if(!near)for(var h:Tidewater.cities){
            int edge=h.portZ()+h.sign()*254;
            if(h.x()+100>=x0&&h.x()-100<=x1&&max(h.portZ(),edge)>=z0&&min(h.portZ(),edge)<=z1){
                near=true;break;
            }
        }
        if(!near)return true;
        double dx=centre.x-x,dz=centre.z-z,turn=IEEEremainder((double)centre.yaw-yaw,360);
        int steps=1+(int)ceil(2*(hypot(dx,dz)+13.3*abs(toRadians(turn))));
        for(int i=0;i<=steps;i++){
            double t=(double)i/steps;
            // A corner can move at most a quarter block between samples.
            if(!safe(x+t*dx,z+t*dz,(float)(yaw+t*turn),12.5,.26))return false;
        }
        return true;
    }
}
