package cn.crownatlas;

import static java.lang.Math.*;

/** A short, optional interception, measured along the same real shipping
 * lane as the merchantman. No world, ship entity or voyage data is mutated. */
final class EscortCourse {
    enum Phase { IDLE, OVERTAKE, CLOSE, BEAM, BREAK, RETIRE }
    record Pose(double x,double z,float yaw,Phase phase){
        ShipFrame frame(){return ShipFrame.of(x,z,yaw);}
        double distance(Pose b){return hypot(x-b.x,z-b.z);}
        double turn(Pose b){return abs(IEEEremainder((double)yaw-b.yaw,360));}
    }
    static final double BEAM=1.45, LENGTH=4.1, NEAR=7.95, DECK=65.15;
    static final double PORT=285, GAP=1.3;
    private static final int RUN=174, IN=76, OUT=88, AWAY=138;
    private static final int[] STATIONS={288,176,100};
    private static final double[] FLANKS={12.3,10.8,9.55};
    private final Pose[] path;
    private final int from,to;
    final int side;
    final double origin;
    private final SailingLane lane;
    private int tick;
    private double cursor;
    private boolean leaving;
    private Pose current;
    private EscortCourse(SailingLane lane,double origin,int side,Pose[] path){
        this.lane=lane;this.origin=origin;this.side=side;this.path=path;
        from=lane.from();to=lane.to();current=path[0];
    }
    int duration(){return path.length-1;}
    int elapsed(){return tick;}
    Pose pose(){return current;}
    Pose ahead(int frames){return path[min(path.length-1,(int)ceil(cursor+frames))];}
    boolean withdrawing(){return leaving;}
    void withdraw(){leaving=true;}
    static boolean cruising(VesselCourse c){
        if(c==null||c.manual()||c.anchor()||c.pilotage()||abs(c.speed()-.5)>.00001||c.sail()!=2)return false;
        var lane=SailingLane.between(c.from(),c.to());
        if(lane==null||c.progress()<PORT+37||c.progress()>lane.length()-PORT)return false;
        var p=lane.at(c.progress());
        return !p.astern()&&hypot(c.x()-p.x(),c.z()-p.z())<.01&&abs(IEEEremainder(c.yaw()-p.yaw(),360))<.02;
    }
    static EscortCourse plan(VesselCourse c,int preferred){
        if(!cruising(c))return null;
        var lane=SailingLane.between(c.from(),c.to());
        int side=preferred<0?-1:1;
        // Allow the challenger to leave early when a headland is near.
        for(int stay:STATIONS)for(double width:FLANKS)for(int turn:new int[]{side,-side}){
            var candidate=trial(lane,c.progress(),turn,width,stay);
            if(candidate!=null)return candidate;
        }
        return null;
    }
    private static double ease(double x){return x*x*(3-2*x);}
    private static EscortCourse trial(SailingLane lane,double start,int side,double wide,int stay){
        int end=RUN+IN+stay+OUT+AWAY;
        if(start+.5*end>lane.length()-PORT)return null;
        var result=new Pose[end+1];
        Pose prev=null;
        for(int i=0;i<=end;i++){
            double m=start+i*.5,behind,offset,approach=0;
            Phase phase;
            if(i<RUN){
                double t=(double)i/RUN;
                behind=36-30*ease(t);offset=wide;phase=Phase.OVERTAKE;
            }else if(i<RUN+IN){
                double t=(double)(i-RUN)/IN,rate=6*t*(1-t)/IN;
                behind=6*(1-ease(t));offset=wide-(wide-NEAR)*ease(t);phase=Phase.CLOSE;
                approach=atan2(side*(wide-NEAR)*rate,.5+6*rate);
            }else if(i<RUN+IN+stay){
                behind=0;offset=NEAR;phase=Phase.BEAM;
            }else if(i<RUN+IN+stay+OUT){
                double t=(double)(i-RUN-IN-stay)/OUT,rate=6*t*(1-t)/OUT;
                behind=4*t*t;offset=NEAR+(wide-NEAR)*ease(t);phase=Phase.BREAK;
                approach=atan2(-side*(wide-NEAR)*rate,.5-8*t/OUT);
            }else{
                double t=(double)(i-RUN-IN-stay-OUT)/AWAY;
                behind=4+AWAY*t*(8./OUT+t*(35./AWAY-8./OUT));
                offset=wide;phase=Phase.RETIRE;
            }
            // Follow the local tangent at the skiff's own station. Using the
            // mothership's yaw 36 m ahead would sweep the stern across a buoy.
            var base=lane.at(m-behind);
            var host=lane.at(m);
            if(base.astern()||host.astern())return null;
            var frame=ShipFrame.of(base.x(),base.z(),base.yaw());
            var p=new Pose(frame.wx(offset*side,0),frame.wz(offset*side,0),
                    (float)(base.yaw()+toDegrees(approach)),phase);
            if(!EscortHull.of(p).charted()||separation(host,p)<GAP)return null;
            if(prev!=null&&(p.distance(prev)>.91||p.turn(prev)>.98))return null;
            if(i>0&&abs(IEEEremainder(host.yaw()-lane.at(m-.5).yaw(),360))>.47)return null;
            result[i]=p;prev=p;
        }
        return new EscortCourse(lane,start,side,result);
    }
    /** Separating distance along a merchantman axis. Its whole 9 by 25 m
     * rectangle is reserved even where the actual bow narrows. */
    static double separation(SailingLane.Pose f,Pose p){
        var hull=ShipFrame.of(f.x(),f.z(),f.yaw());
        double a=toRadians(p.yaw-f.yaw()),c=abs(cos(a)),s=abs(sin(a));
        return max(abs(hull.u(p.x,p.z))-4.5-BEAM*c-LENGTH*s,
                abs(hull.v(p.x,p.z))-12.5-BEAM*s-LENGTH*c);
    }
    boolean advance(VesselCourse c){
        if(!cruising(c)||c.from()!=from||c.to()!=to)return false;
        double delta=c.progress()-origin-tick*.5;
        if(abs(delta)<.001)return true;
        if(abs(delta-.5)>.001||cursor>=duration())return false;
        tick++;
        if(leaving&&c.progress()-origin-.5*cursor>=36)return false;
        double rate=leaving?.32:1;
        cursor=min(duration(),cursor+rate);
        int i=(int)cursor;
        Pose next=path[i];
        if(leaving){
            double t=cursor-i;
            var q=path[min(i+1,duration())];
            next=new Pose(next.x+(q.x-next.x)*t,next.z+(q.z-next.z)*t,
                    (float)(next.yaw+IEEEremainder(q.yaw-next.yaw,360)*t),Phase.RETIRE);
        }
        if(next.distance(current)>.92||next.turn(current)>1||
                separation(lane.at(c.progress()),next)<GAP||!EscortHull.of(next).charted())return false;
        current=next;
        return true;
    }
}
