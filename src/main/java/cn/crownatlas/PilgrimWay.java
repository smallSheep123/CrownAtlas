package cn.crownatlas;

import java.util.ArrayList;
import java.util.Arrays;
import static java.lang.Math.*;

/** A measured section of the public road. Progress is in metres of actual
 * road, including bends. Does not know about entities or server chunks. */
final class PilgrimWay {
    static final int COUNT=8;
    static final double STEP=5.5;
    static final double WAIT=28; // distance-equivalent pause to deliver at either stop
    private static final class Plan { static final PilgrimWay REED=survey(); }
    static PilgrimWay reed(){return Plan.REED;}

    record Point(double x,double z){
        double distance(Point p){return hypot(p.x-x,p.z-z);}
        Point at(Point p,double t){return new Point(x+(p.x-x)*t,z+(p.z-z)*t);}
    }
    record Place(double x,double z,double along,boolean east,double pause,int next,float yaw){}

    private final Point[] points;
    private final double[] metre;
    private final double length,dwell;
    private final int sign;
    private PilgrimWay(ArrayList<Point> list){this(list,-1,0);}
    PilgrimWay(ArrayList<Point> list,int sign,double dwell){
        if(sign!=-1&&(sign<1||sign>=list.size()-1)||!Double.isFinite(dwell)
                ||(sign==-1?dwell!=0:dwell<=0))throw new IllegalArgumentException("bad stop");
        this.sign=sign;
        this.dwell=dwell;
        points=list.toArray(Point[]::new);
        metre=new double[points.length];
        for(int i=1;i<metre.length;i++){
            double step=points[i].distance(points[i-1]);
            if(!(step>.1&&step<=STEP+.01))throw new IllegalStateException("broken road section");
            metre[i]=metre[i-1]+step;
        }
        length=metre[metre.length-1];
    }
    static void trace(ArrayList<Point> line,double x,double z){
        var to=new Point(x+.5,z+.5);
        if(line.isEmpty()){line.add(to);return;}
        Point from=line.get(line.size()-1);
        if(from.distance(to)<.15)return;
        int n=(int)ceil(from.distance(to)/STEP);
        for(int i=1;i<=n;i++)line.add(from.at(to,(double)i/n));
    }
    private static PilgrimWay survey(){
        var g=Atlas.graph;
        var from=g.towns.get(3).gate(Routes.E);
        var to=g.towns.get(158).gate(Routes.W);
        var line=new ArrayList<Point>();
        // Leave the carriageway before stopping. Use the eaves beside
        // the net mender and the free end of the blue cloth fish stall.
        trace(line,816,30);
        trace(line,816,33);
        trace(line,817,38);
        trace(line,from.x(),from.z());
        boolean started=false;
        for(var leg:g.legs){
            if(!started){
                if(leg.offset()!=0||!leg.a().equals(from)||leg.dx()<=0)continue;
                started=true;
            }
            if(!leg.a().equals(from))break;
            from=leg.b();
            trace(line,from.x(),from.z());
            if(from.equals(to)){
                trace(line,2170,38);
                trace(line,2308,38);
                trace(line,2308,58);
                return new PilgrimWay(line);
            }
        }
        throw new IllegalStateException("missing road from Reed Bay to White Sail");
    }
    double length(){return length;}
    double period(){return (length+dwell+WAIT)*2;}
    static double pace(int number){return (number&1)==0?.086:.059;}
    double start(int number){
        // Stagger the last inbound legs instead of making four pairs meet
        // at exactly the same moment. These are initial positions only.
        if(number==7)return phase(110,false);
        return period()*(number+.35)/COUNT-(number==3?36:0);
    }
    double cycle(double phase){
        double p=phase%period();
        return p<0?p+period():p;
    }
    Point point(int i){return points[i];}
    int last(){return points.length-1;}
    double at(int i){return metre[i];}
    int sign(){return sign;}
    double phase(double metres,boolean east){
        if(sign<0)return east?metres:2*length+WAIT-metres;
        double homeward=east?metres:length-metres;
        return (east?0:length+dwell+WAIT)+homeward+
                ((east?metres>at(sign):metres<at(sign))?dwell:0);
    }
    // A projected foot may be a few centimetres either side of the stop.
    // Require actual arrival and do not enter the pause twice on departure.
    double moving(int next,boolean east,double measured){
        double d=max(.001,min(length-.001,measured));
        if(sign>=0){
            double stop=at(sign);
            d=(east?next<=sign:next<sign)?min(d,stop-.001):max(d,stop+.001);
        }
        return phase(d,east);
    }
    Place locate(double phase){
        double p=cycle(phase);
        boolean east=p<length+dwell+WAIT;
        double t=east?p:p-(length+dwell+WAIT);
        if(sign>=0){
            double start=east?at(sign):length-at(sign);
            if(t>=start-1e-9&&t<start+dwell-1e-9){
                var stop=point(sign);
                return new Place(stop.x,stop.z,at(sign),east,start+dwell-t,sign,180);
            }
            if(t>=start+dwell-1e-9)t-=dwell;
            if(abs(t-start)<1e-9)t=start;
        }
        if(abs(t-length)<1e-9)t=length;
        double pause=max(0,t-length);
        double along=east?min(t,length):max(0,length-t);
        if(sign>=0&&abs(along-at(sign))<1e-9)along=at(sign);
        int k=Arrays.binarySearch(metre,along);
        int lo=k>=0?(east?k:k-1):-k-2;
        lo=max(0,min(lo,last()-1));
        Point a=points[lo],b=points[lo+1];
        double f=(along-metre[lo])/(metre[lo+1]-metre[lo]);
        Point r=a.at(b,f);
        double direction=east?1:-1;
        float yaw=(float)toDegrees(atan2((a.x-b.x)*direction,(b.z-a.z)*direction));
        return new Place(r.x,r.z,along,east,t>=length?WAIT-pause:0,east?lo+1:lo,yaw);
    }
    /** Only accept progress on this adjacent section. A detour or knockback
     * cannot skip a switchback or move the person to the other side of a hill. */
    double project(int next,boolean east,double x,double z){
        int lo=east?next-1:next;
        var a=points[lo];
        var b=points[lo+1];
        double d=metre[lo+1]-metre[lo];
        double a1=((x-a.x)*(b.x-a.x)+(z-a.z)*(b.z-a.z))/d;
        return metre[lo]+max(0,min(d,a1));
    }
    boolean reached(int next,boolean east,double x,double z){
        var goal=point(next);
        double d=hypot(x-goal.x,z-goal.z);
        if(d<.43)return true;
        // A bypass can pass abreast of a marker. Never walk backwards to
        // touch it, but require actual arrival at the covered end stops.
        return next>0&&next<last()&&next!=sign&&d<2.6&&abs(project(next,east,x,z)-at(next))<.28;
    }
}
