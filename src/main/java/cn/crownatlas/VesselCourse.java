package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.SailingLane.returnClear;

/**
 * One ship's immutable navigation state. All distances are in blocks and
 * speed is signed blocks per server tick. A negative speed is stern first.
 * The helm follows the ordered rudder, so an order is not a heading change.
 * No player, clock, view distance, chunk or world access is needed here.
 */
public record VesselCourse(int from,int to,double progress,double x,double z,float yaw,
                           double speed,float rudder,boolean manual,int sail,boolean anchor,float helm) {
    private static final double FULL=.5, REEFED=.26, BRAKE=.009, THRUST=.004;
    private static final double MAX_OFFSET=96;

    public VesselCourse {
        var lane=SailingLane.between(from,to);
        if(lane==null||!Double.isFinite(progress)||progress<0||progress>lane.length()
                ||!Double.isFinite(x)||!Double.isFinite(z)||abs(x)>30_000_000||abs(z)>30_000_000
                ||!Float.isFinite(yaw)||!Double.isFinite(speed)||abs(speed)>FULL
                ||!Float.isFinite(rudder)||abs(rudder)>1||!Float.isFinite(helm)||abs(helm)>1
                ||sail<0||sail>2)throw new IllegalArgumentException("Invalid vessel course");
    }
    public VesselCourse(int from,int to,double progress,double x,double z,float yaw,double speed,
                        float rudder,boolean manual,int sail,boolean anchor){
        this(from,to,progress,x,z,yaw,speed,rudder,manual,sail,anchor,0);
    }
    public static VesselCourse start(int from,int to){
        if(SailingLane.between(from,to)==null)throw new IllegalArgumentException("No scheduled passage");
        var p=SailingLane.berth(from);
        return new VesselCourse(from,to,0,p.x(),p.z(),p.yaw(),0,0,false,0,true);
    }
    public VesselCourse order(boolean manual,int sail,float rudder,boolean anchor){
        return new VesselCourse(from,to,progress,x,z,yaw,speed,rudder,manual,sail,anchor,helm);
    }
    public VesselCourse halt(){
        return new VesselCourse(from,to,progress,x,z,yaw,0,0,manual,0,true);
    }
    // Giving the wheel to the pilot never raises a dropped anchor or a
    // furled sail. Bring a coasting ship to a normal hold so that RESUME
    // is available from anywhere on deck. Preserve half sail on walk-away.
    VesselCourse handover(boolean requested){
        if(anchor||sail==0)return order(false,0,0,true);
        return order(false,requested?2:sail,0,false);
    }
    private SailingLane lane(){return SailingLane.between(from,to);}
    private static double wrap(double degrees){return IEEEremainder(degrees,360);}
    private static double approach(double a,double b,double amount){
        return a+max(-amount,min(amount,b-a));
    }
    private boolean aligned(SailingLane.Pose p){
        return hypot(x-p.x(),z-p.z())<1e-7&&abs(wrap((double)yaw-p.yaw()))<max(.0001,ulp(yaw));
    }
    public boolean arrived(){
        var lane=lane();
        return progress==lane.length()&&speed==0&&aligned(lane.at(progress));
    }
    /** Harbour pilots retain the helm past the outer piles and on entry. */
    public boolean pilotage(){return progress<130||lane().length()-progress<210;}

    private static double allowance(SailingLane.Pose centre){
        int bx=(int)floor(centre.x()),bz=(int)floor(centre.z());
        var h=Tidewater.reach(bx,bz);
        return h==null?MAX_OFFSET:min(MAX_OFFSET,max(10,h.width(h.distance(bz))-18));
    }
    /** A warning ahead of the hard chart guard. Terrain and moving ships
     * remain the responsibility of the server approving the proposed tick. */
    public boolean atRisk(){
        if(!SailingLane.safe(x,z,yaw))return true;
        if(!manual||pilotage())return false;
        var lane=lane();
        double run=max(4,speed*speed/(2*.016));
        double a=toRadians(yaw),px=x-run*sin(a),pz=z+run*cos(a);
        var centre=lane.at(lane.project(px,pz,progress));
        return hypot(px-centre.x(),pz-centre.z())>allowance(centre)||!returnClear(px,pz,yaw,centre);
    }
    private double pace(SailingLane lane,boolean reverse,double remaining){
        double aim=anchor||sail==0?0:sail==2?FULL:REEFED;
        if(reverse)aim=min(aim,.12);
        else{
            aim=min(aim,.17+max(0,progress-108)*.006);
            aim=min(aim,.145+max(0,remaining-110)*.006);
        }
        // Leave one tick of braking in reserve so the final partial step
        // can record zero speed without a larger last-tick deceleration.
        double braking=remaining<=BRAKE*.5?remaining:sqrt(2*BRAKE*remaining+2.25*BRAKE*BRAKE)-1.5*BRAKE;
        aim=min(aim,braking);
        double current=abs(speed);
        return approach(current,aim,aim>current?THRUST:anchor?.016:sail==0?.005:BRAKE);
    }
    public VesselCourse tick(){
        var lane=lane();
        var centre=lane.at(progress);
        if(progress==lane.length()&&speed==0&&aligned(centre))
            return anchor&&sail==0&&!manual&&rudder==0&&helm==0?this:
                    new VesselCourse(from,to,progress,x,z,yaw,0,0,false,0,true);
        if(!SailingLane.safe(x,z,yaw))return halt();
        boolean steering=manual&&!pilotage();
        float wheel=(float)approach(helm,steering?rudder:0,.045);
        boolean reverse=centre.astern();
        double stop=reverse?lane.length():lane.asternAt();
        double remaining=stop-progress;
        double move=min(remaining,pace(lane,reverse,remaining));
        if(move<=0){
            if(speed==0&&wheel==helm)return this;
            return new VesselCourse(from,to,progress,x,z,yaw,0,rudder,manual,sail,anchor,wheel);
        }
        if(steering)return steer(lane,move,wheel);
        if(!aligned(centre))return recover(lane,centre,move,wheel);
        double s=move>=remaining?stop:progress+move;
        var p=lane.at(s);
        if(!SailingLane.safe(p.x(),p.z(),p.yaw()))return halt();
        double nextSpeed=s==stop?0:reverse?-move:move;
        boolean moored=s==lane.length();
        return new VesselCourse(from,to,s,p.x(),p.z(),(float)(yaw+wrap((double)p.yaw()-yaw)),
                nextSpeed,moored?0:rudder,!moored&&manual,moored?0:sail,moored||anchor,moored?0:wheel);
    }

    private VesselCourse steer(SailingLane lane,double move,float wheel){
        double turn=wheel*move*1.35;
        double heading=toRadians(yaw+turn*.5);
        double px=x-move*sin(heading),pz=z+move*cos(heading);
        float bow=(float)(yaw+turn);
        double s=lane.project(px,pz,progress);
        var centre=lane.at(s);
        if(hypot(px-centre.x(),pz-centre.z())>allowance(centre)||!returnClear(px,pz,bow,centre))return halt();
        return new VesselCourse(from,to,s,px,pz,bow,move,rudder,manual,sail,anchor,wheel);
    }

    private VesselCourse recover(SailingLane lane,SailingLane.Pose centre,double move,float wheel){
        double dx=x-centre.x(),dz=z-centre.z(),error=hypot(dx,dz);
        double angle=wrap((double)yaw-centre.yaw());
        if(error>MAX_OFFSET+1)return halt();
        // Spend part of this tick's travel correcting cross-track drift.
        // Reduce headway for a large change of bearing and settle onto the
        // exact track before entering the narrow part of either harbour.
        double fix=min(error,move*min(.32,.025+error*.05));
        double fraction=error==0?0:fix/error;
        // Point the bow into the correction. The intercept angle shallows
        // near the line and disappears before the pilot takes the berth.
        double bearing=toRadians(centre.yaw());
        double cross=-dx*cos(bearing)-dz*sin(bearing);
        double intercept=pilotage()?0:toDegrees(atan2(-cross,max(20,3*error)));
        double headway=pilotage()?0:max(0,1-abs(wrap(angle-intercept))/90);
        double advance=sqrt(move*move-fix*fix)*headway;
        var ahead=lane.at(progress+advance);
        double px=ahead.x()+dx*(1-fraction),pz=ahead.z()+dz*(1-fraction);
        if(hypot(px-x,pz-z)>move+1e-9){
            // On a bend the correction and forward motion need not be
            // perpendicular. Budget them independently in that case.
            advance=(move-fix)*headway;
            ahead=lane.at(progress+advance);
            px=ahead.x()+dx*(1-fraction);pz=ahead.z()+dz*(1-fraction);
        }
        double correction=wrap(ahead.yaw()+intercept-yaw);
        float bow=(float)(yaw+approach(0,correction,.85));
        if(returnClear(px,pz,bow,ahead))
            return new VesselCourse(from,to,progress+advance,px,pz,bow,move,rudder,manual,sail,anchor,wheel);

        // A mark blocks the forward part of the correction. Hold station
        // and use the clear withdrawal checked before accepting the helm.
        var pull=withdraw(centre,move,wheel,0);
        if(SailingLane.safe(pull.x,pull.z,pull.yaw))return pull;
        // A previously saved heading can be legal, yet a turn on the spot
        // could sweep the stern over a mark. Find space for that turn along
        // the line, then inch less than a quarter block toward it.
        if(error<.001&&!pilotage()){
            boolean forward=true,backward=true;
            for(int i=1;i<=64&&(forward||backward);i++){
                for(int sign=-1;sign<=1;sign+=2){
                    if(sign>0?!forward:!backward)continue;
                    var station=lane.at(progress+sign*i*.25);
                    if(!SailingLane.safe(station.x(),station.z(),yaw)){
                        if(sign>0)forward=false;else backward=false;
                    }else if(returnClear(station.x(),station.z(),yaw,station)){
                        double nudge=min(.18,move),s=progress+sign*nudge;
                        var next=lane.at(s);
                        if(SailingLane.safe(next.x(),next.z(),yaw))
                            return new VesselCourse(from,to,s,next.x(),next.z(),yaw,nudge,rudder,false,sail,anchor,wheel);
                    }
                }
            }
        }
        return halt();
    }

    // At a real obstruction the caller can try a combined withdrawal,
    // cross-track motion alone, or just turn the bow. A final short reverse
    // clears a staggered corner without gaining any distance on the route.
    VesselCourse withdrawal(int mode){
        if(anchor||sail==0||manual||arrived())return null;
        var centre=lane().at(progress);
        if(aligned(centre)||centre.astern())return null;
        if(mode==3){
            if(pilotage())return null;
            var back=lane().at(progress-.1);
            double dx=x-centre.x(),dz=z-centre.z();
            double keep=1-min(1,.02/hypot(dx,dz));
            return new VesselCourse(from,to,progress-.1,back.x()+dx*keep,back.z()+dz*keep,
                    yaw,-.1,0,false,sail,false);
        }
        var p=withdraw(centre,min(.12,abs(speed)+THRUST),0,mode);
        return p.x==x&&p.z==z&&p.yaw==yaw?null:p;
    }
    private VesselCourse withdraw(SailingLane.Pose centre,double move,float wheel,int mode){
        double dx=mode==2?0:x-centre.x(),dz=mode==2?0:z-centre.z();
        double angle=mode==1?0:wrap((double)yaw-centre.yaw());
        double t=min(1,move/max(hypot(dx,dz),.6*abs(angle)));
        return new VesselCourse(from,to,progress,x-dx*t,z-dz*t,(float)(yaw-angle*t),move,
                rudder,manual,sail,anchor,wheel);
    }
}
