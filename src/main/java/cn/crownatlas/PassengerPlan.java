package cn.crownatlas;

/** A speculative passage on the surveyed passenger lane. The caller owns
 * the actual vessel, voyage eligibility, loaded water and time accounting.
 * An active chase or a coast escort is never eligible for passenger rest. */
final class PassengerPlan {
    private PassengerPlan(){}
    enum Stop { SIGHT, DANGER, PORT }
    /** site is the zero-based leg index for SIGHT only. elapsed counts
     * accepted VesselCourse ticks, not calls to advance or server frames. */
    record Trip(VesselCourse start,VesselCourse end,int elapsed,Stop stop,int site){}

    private static final int LOOK_AHEAD=75;
    // At most half a block per tick. Stay on the ordinary pilot's path
    // for the last 12 seconds before the half-block interception gate.
    private static final int WARNING=120;

    static boolean solo(boolean dedicated,boolean integrated,boolean lan,int online,boolean host,boolean mainland){
        return !dedicated&&integrated&&!lan&&online==1&&host&&mainland;
    }
    static boolean warning(VesselCourse course){
        int station=OffingCourse.station(course.from(),course.to());
        return station>=0&&course.progress()>=station-WARNING&&course.progress()<station+.5;
    }

    /** One-shot reference for callers off the tick path. */
    static Trip plan(VesselCourse current,boolean nextEvent,boolean dangerAhead){
        var cursor=begin(current,nextEvent,dangerAhead);
        if(cursor==null)return null;
        cursor.advance(Integer.MAX_VALUE);
        return cursor.result();
    }

    /** The caller supplies the actual passenger raid roll for this crossing.
     * nextEvent=false skips optional sights, never a pending interception.
     * Do not plan a withdrawal or a helm recovery through unknown water. */
    static Cursor begin(VesselCourse current,boolean nextEvent,boolean dangerAhead){
        if(current==null||current.manual()||current.anchor()||current.sail()==0||
                current.rudder()!=0||current.helm()!=0||current.arrived())return null;
        int from=current.from(),to=current.to();
        var lane=SailingLane.between(from,to);
        double s=current.progress();
        var pose=lane.at(s);
        if(Math.hypot(current.x()-pose.x(),current.z()-pose.z())>=1e-7||
                Math.abs(Math.IEEEremainder((double)current.yaw()-pose.yaw(),360))>=.0001||
                !SailingLane.safe(current.x(),current.z(),current.yaw()))return null;

        double limit=lane.length();
        Stop stop=Stop.PORT;
        if(dangerAhead){
            int station=OffingCourse.station(from,to);
            if(station<0)return null;
            if(s<station+.5){
                limit=station-WARNING;
                if(s>=limit)return null;
                stop=Stop.DANGER;
            }
        }
        if(nextEvent)for(var mark:SeaEncounterRoute.sites(from,to)){
            double wake=mark.along()-LOOK_AHEAD;
            if(wake<=s)continue; // already here, including a fractional crossing
            if(wake<limit)return new Cursor(current,wake,Stop.SIGHT,mark);
            break;
        }
        return new Cursor(current,limit,stop,null);
    }

    /** A private simulation per request. No world side effects, no retained
     * history and no shared timer. Commit only a completed, still-current
     * trip once, after rechecking its start, voyage ID and passenger. */
    static final class Cursor {
        private final VesselCourse start;
        private final double limit;
        private final Stop stop;
        private final SeaEncounterRoute.Site mark;
        private VesselCourse course;
        private int elapsed;
        private boolean done;
        private Trip result;

        private Cursor(VesselCourse start,double limit,Stop stop,SeaEncounterRoute.Site mark){
            this.start=course=start;
            this.limit=limit;
            this.stop=stop;
            this.mark=mark;
        }
        int elapsed(){return elapsed;}
        Trip result(){return result;}
        void cancel(){done=true;result=null;}

        /** True when finished, cancelled or unsafe. Polling again never
         * advances time. No intermediate pose is an approved landing. */
        boolean advance(int budget){
            for(int i=0;!done&&i<budget;i++){
                var next=course.tick();
                if(next.progress()<=course.progress()||next.anchor()&&!next.arrived()){
                    cancel();
                    break;
                }
                course=next;
                elapsed++;
                if(course.progress()<limit)continue;
                done=true;
                if(stop==Stop.PORT&&!course.arrived())break;
                if(mark!=null&&(!mark.equals(MooringPass.at(course))||!MooringPass.arrival(mark,course)))break;
                result=new Trip(start,course,elapsed,stop,mark==null?-1:mark.index());
            }
            return done;
        }
    }
}
