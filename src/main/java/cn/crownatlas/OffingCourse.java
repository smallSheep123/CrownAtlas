package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.EscortCourse.Phase.*;
import cn.crownatlas.EscortCourse.Pose;

/** A single offshore interception. Caller owns identities, loaded-water
 * checks, side effects and the once-per-passage ledger. No entity queries. */
final class OffingCourse {
    enum Result { PURSUIT, OUTSAILED, REPELLED, ALONGSIDE, ABORTED }
    static final int CUT=60;
    private static final int IN=80, POST=100, CONTACT=HookCast.LAND-1+CUT;
    private static final double WIDE=12.45, ASTERN=73.5, TURN_OUT=5.6;
    private final SailingLane lane;
    private final double origin;
    private final int run;
    private final boolean contracted;
    final int side; // +u port, -u starboard. Rudder of this sign turns away.
    private final HookCast cast=new HookCast(); // never shared with paid drills
    private Pose pose;
    private Result result=Result.PURSUIT;
    private int ticks,retiring,escapedAt=-1,extension,waiting;
    private double cursor,rate=1,trim;
    private boolean ended,coast,recover;

    // One narrow trigger per directed leg, away from pilotage, salvage
    // and fishermen. No per-tick chart search, no trigger on late return.
    static int station(int from,int to){
        return station(from,to,false);
    }
    static int station(int from,int to,boolean contracted){
        if(contracted)return switch(from){
            case 4 -> to==5?632:-1;
            case 5 -> to==4?660:-1;
            case 6 -> to==7?600:-1;
            case 7 -> to==6||to==8?600:-1;
            case 8 -> to==7?808:-1;
            default -> -1;
        };
        return switch(from){
            case 4 -> to==5?10710:-1;
            case 5 -> to==4?15294:-1;
            case 6 -> to==7?8085:-1;
            case 7 -> to==6?8349:to==8?5972:-1;
            case 8 -> to==7?5896:-1;
            default -> -1;
        };
    }
    /** Passage is one-based per world and player, never the hull run.
     * available requires the participating player on board, no rival job
     * or prior event. Weather comes from StormWake.bearing and squall. */
    static OffingCourse begin(VesselCourse c,long passage,boolean available,double bearing,double storm,
                              java.util.function.Predicate<Pose> clear){
        return begin(c,passage,available,false,bearing,storm,clear);
    }
    // The river lights prohibit the wide offshore sprint. Use only the
    // surveyed bank and keep enough stern clearance for a late helm order.
    private static int bank(int from){return from==6||from==7?1:-1;}
    private static int sprint(boolean contracted){return contracted?440:316;}
    static OffingCourse begin(VesselCourse c,long passage,boolean available,boolean contracted,
                              double bearing,double storm,java.util.function.Predicate<Pose> clear){
        if(!available||passage<(contracted?1:2)||c==null||clear==null||
                !Double.isFinite(bearing)||!Double.isFinite(storm))return null;
        int at=station(c.from(),c.to(),contracted);
        if(at<0||c.progress()<at||c.progress()>=at+.5||!EscortCourse.cruising(c))return null;
        var air=StormWake.Wind.at(bearing,c.yaw(),0,max(0,min(1,storm)));
        int side=contracted?bank(c.from()):air.u()>0?-1:1;
        var chase=new OffingCourse(c,side,sprint(contracted)-(int)round(62*air.v()),c.progress(),contracted);
        return EscortHull.of(chase.pose).charted()&&clear.test(chase.pose)?chase:null;
    }
    private OffingCourse(VesselCourse c,int side,int run,double start,boolean contracted){
        this.contracted=contracted;
        lane=SailingLane.between(c.from(),c.to());origin=start;
        this.side=side;this.run=run;pose=at(0);
    }
    // Only an unresolved chase can resume. Before withdrawal the cursor
    // advances exactly once per tick; the wind and chosen station stay fixed.
    record Mark(double origin,int side,int run,int ticks,int waiting,double trim,int zone,boolean contracted){}
    Mark mark(){
        if(ended||retiring!=0||result!=Result.PURSUIT&&result!=Result.ALONGSIDE)return null;
        return new Mark(origin,side,run,ticks,waiting,trim,cast.zone(),contracted);
    }
    static OffingCourse restore(VesselCourse c,Mark m,int steps){
        int station=station(c.from(),c.to(),m.contracted),base=sprint(m.contracted);
        if(station<0||!Double.isFinite(m.origin)||m.origin<station||m.origin>=station+.5||
                abs(m.side)!=1||m.contracted&&m.side!=bank(c.from())||m.run<base-20||m.run>base+20||
                m.ticks<0||m.ticks>m.run+IN+120+CONTACT+388||
                m.waiting<0||m.waiting>120||m.waiting>0&&m.ticks<m.run+IN+m.waiting-1||
                !Double.isFinite(m.trim)||m.trim<-.23*m.ticks-1e-6||m.trim>.05*m.ticks+1e-6||
                c.speed()!=.5||c.anchor()||c.sail()!=2||c.pilotage()||steps<0||steps>=390)
            throw new IllegalArgumentException("pursuit timing");
        var o=new OffingCourse(c,m.side,m.run,m.origin,m.contracted);
        o.ticks=m.ticks;o.cursor=m.ticks;o.waiting=m.waiting;o.trim=m.trim;
        int age=m.ticks-o.beamTick()+1;
        if(steps!=max(0,age-CONTACT)||age>0&&(!EscortCourse.cruising(c)||
                abs(c.progress()-m.origin-.5*m.ticks-m.trim)>.01)||
                abs(c.progress()-m.origin-.5*m.ticks-m.trim)>8)
            throw new IllegalArgumentException("pursuit alignment");
        if(age>0&&steps==0){
            if(m.zone<0||m.zone>2)throw new IllegalArgumentException("hook station");
            for(int i=0;i<min(age,HookCast.LAND);i++)o.cast.tick(HookCast.v(m.zone));
        }else if(m.zone!=-1)throw new IllegalArgumentException("inactive hook");
        if(steps>0){o.result=Result.ALONGSIDE;o.extension=steps-1;}
        o.pose=o.at(o.cursor);
        var host=new SailingLane.Pose(c.x(),c.z(),c.yaw(),false);
        if(!EscortHull.of(o.pose).charted()||EscortCourse.separation(host,o.pose)<EscortCourse.GAP||
                !SailingLane.safe(c.x(),c.z(),c.yaw()))
            throw new IllegalArgumentException("unsafe chase");
        return o;
    }
    int elapsed(){return ticks;}
    int beamTick(){return run+IN+waiting;}
    // Three ticks per division. Derive this from the same clock that
    // actually expires the throw, including a cast restored mid-window.
    int lineTime(){return hanging()?(beamTick()+CONTACT-ticks+2)/3:0;}
    // Plenty of sea room for issuing the first helm order in these 12 s.
    // The chart guard remains authoritative beyond this recommendation.
    boolean turnWindow(){return !ended&&result==Result.PURSUIT&&ticks<=240;}
    /** Call on every accepted player command, including a repeat of the
     * same order. Poll returnDue once after a successful advance, never
     * from a client or a HUD getter. The caller may then issue RELEASE. */
    void ordered(){escapedAt=-1;recover=false;}
    void holdForClimb(){if(handoff()&&extension<480)extension++;}
    boolean returnDue(VesselCourse c){
        if(recover&&!ended&&result==Result.PURSUIT&&c!=null&&c.manual()&&
                !c.anchor()&&c.sail()==2&&c.from()==lane.from()&&c.to()==lane.to()){
            recover=false;return true;
        }
        if(escapedAt<0||ended)return false;
        if(c==null||c.from()!=lane.from()||c.to()!=lane.to()||!c.manual()||
                c.anchor()||c.sail()!=2||side*c.rudder()<.99){
            ordered();return false;
        }
        if(ticks-escapedAt<35&&!c.atRisk())return false;
        ordered();return true;
    }
    Pose pose(){return pose;}
    Result result(){return result;}
    boolean handoff(){return !ended&&result==Result.ALONGSIDE&&pose.phase()==BEAM;}
    int hook(){return result==Result.PURSUIT?cast.image(side):0;}
    int zone(){return cast.zone();}
    boolean hanging(){return result==Result.PURSUIT&&cast.hanging();}
    // From far astern, simply fall back. Once committed to the closing
    // turn, finish it before peeling away: reversing yaw mid-turn would
    // exceed the sweep limit or cut across the merchantman's stern.
    void withdraw(){coast=ticks<run-(contracted?165:50);result=Result.REPELLED;cast.clear();}
    /** Only after server ownership, empty hand and EscortWork.aim checks. */
    boolean turnAside(){
        if(!hanging()||!cast.turnAside())return false;
        result=Result.REPELLED;
        return true;
    }
    private static double ease(double t){return t*t*(3-2*t);}
    private Pose at(double time){
        double lag=0,u=EscortCourse.NEAR,turn=0;
        double wide=contracted?8.30:WIDE;
        var phase=BEAM;
        if(time<run){
            phase=OVERTAKE;lag=ASTERN-(ASTERN-6)*ease(time/run);u=wide;
        }else if(time<run+IN){
            phase=CLOSE;
            double t=(time-run)/IN,k=6*t*(1-t)/IN;
            lag=6*(1-ease(t));u=wide-(wide-EscortCourse.NEAR)*ease(t);
            turn=toDegrees(atan2(side*(wide-EscortCourse.NEAR)*k,.5+6*k));
        }
        if(retiring>0&&result!=Result.OUTSAILED&&!coast){
            double t=min(1,retiring/70.),k=6*t*(1-t)/70;
            double away=contracted?.35:2.65;
            u+=away*ease(t);
            turn=-toDegrees(atan2(side*away*k,.5));
        }
        var p=lane.at(origin+.5*time-lag+trim);
        var f=ShipFrame.of(p.x(),p.z(),p.yaw());
        return new Pose(f.wx(side*u,0),f.wz(side*u,0),(float)(p.yaw()+turn),
                retiring==0?phase:retiring<=70?BREAK:RETIRE);
    }
    private boolean abort(){
        ended=true;result=Result.ABORTED;cast.clear();return false;
    }

    /** Once per approved host tick. The callback checks the actual loaded
     * sea and nearby ships before a pose (including first spawn) is used.
     * False means discard, never hand off or pay. No participant, no probe. */
    boolean advance(VesselCourse c,boolean aboard,double deckV,java.util.function.Predicate<Pose> clear){
        if(ended)return false;
        if(!aboard||c==null||clear==null||!Double.isFinite(deckV)||lane.from()!=c.from()||
                lane.to()!=c.to()||c.pilotage()||c.anchor()||c.speed()<.49)return abort();
        ticks++;
        var base=lane.at(c.progress());
        var frame=ShipFrame.of(base.x(),base.z(),base.yaw());
        double cross=side*frame.u(c.x(),c.z());
        double angle=side*IEEEremainder(c.yaw()-base.yaw(),360);
        if(result==Result.PURSUIT&&ticks<beamTick()&&c.manual()&&side*c.helm()>.15&&
                cross<=-TURN_OUT&&angle>15){
            result=Result.OUTSAILED;
            escapedAt=ticks;
        }
        // Allow a late turn away to finish even after the command window.
        // A straight or adverse helm must not let the pilot drift into
        // the cutter on a bend. Two ticks cover command sequencing.
        recover=result==Result.PURSUIT&&c.manual()&&side*c.rudder()<=0&&
                (ticks>242||cross>2.8);
        // Recovering headway is lower than full speed after a turn.
        // Match the host progressively, limiting any extra speed until
        // the cutter is past the fastest part of its initial sprint.
        if(result==Result.PURSUIT&&ticks<=beamTick()){
            double loss=c.progress()-origin-.5*ticks-trim;
            trim+=max(-.23,min(ticks<run*.75?0:.05,loss));
            if(ticks==beamTick()&&(!EscortCourse.cruising(c)||abs(c.progress()-origin-.5*ticks-trim)>.001)){
                if(c.manual()||waiting>=120)return abort();
                waiting++;
            }
        }
        if(result==Result.OUTSAILED||result==Result.REPELLED&&(coast||ticks>beamTick())||ticks>=beamTick()+CONTACT+POST+extension){
            retiring++;
            if(retiring>70||result==Result.OUTSAILED||coast)rate=max(.16,rate-.032);
            // The 35-tick helm prompt must still get its final poll if
            // the helmsman turned immediately after the first sighting.
            double distance=hypot(c.x()-pose.x(),c.z()-pose.z());
            if(distance>88||retiring>36&&distance>76){
                ended=true;return false;
            }
            if(retiring>290)return abort();
        }
        cursor+=rate;
        var next=at(cursor);
        var ship=new SailingLane.Pose(c.x(),c.z(),c.yaw(),false);
        if(next.distance(pose)>.92||next.turn(pose)>1||EscortCourse.separation(ship,next)<EscortCourse.GAP||
                !EscortHull.of(next).charted())return abort();
        // A command alone is never an escape. Only hand off with the
        // merchantman physically back on line and under its normal pilot.
        if(result!=Result.REPELLED&&next.phase()==BEAM&&ticks>=beamTick()&&(!EscortCourse.cruising(c)||
                abs(c.progress()-origin-.5*ticks-trim)>.01))return abort();
        if(!clear.test(next))return abort();
        pose=next;
        if(next.phase()==BEAM&&result==Result.PURSUIT&&ticks>=beamTick()){
            // One throw only. Hold its final attached pose for exactly
            // CUT ticks. Do not advance the paid drill's repeat timer.
            if(ticks>=beamTick()+CONTACT){
                result=Result.ALONGSIDE;cast.clear();
            }else if(!cast.hanging())cast.tick(deckV);
        }
        return true;
    }
}
