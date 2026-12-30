package cn.crownatlas;

import static cn.crownatlas.SeaEncounterRoute.*;
import static java.lang.Math.*;

/** Local geometry shared by the prompt and the server. The server uses its
 * own pose, direction and progress, never a distance or result sent by a peer. */
final class MooringPass {
    private MooringPass(){}
    enum Cue { RAIL, AIM_AT_MARK, DISTANT, PREPARE_LINE, CAST_LINE }
    static Site at(VesselCourse course){
        var marks=sites(course.from(),course.to());
        for(int i=0;i<marks.size();i++){
            var mark=marks.get(i);
            double ahead=mark.along()-course.progress();
            if(ahead>SIGHT)return null;
            if(ahead>=-SIGHT)return mark;
        }
        return null;
    }
    static boolean fishing(long run,int index){
        // Alternate the two encounters. On the return route do not require
        // a previous voyage to have been kept alive as a loaded hull.
        return ((run^index)&1)==0;
    }
    static boolean valid(VesselCourse course,int mask,long sailingTicks){
        if(mask<=0||sailingTicks<0)return false;
        // A captain can sail back past a paid site or cut across a bend.
        // Distance from the original berth is a lower bound on the trip,
        // unlike the current or nominal progress along the scheduled lane.
        var start=SailingLane.berth(course.from());
        double reach=.5*sailingTicks+SIGHT;
        int possible=0;
        var sites=sites(course.from(),course.to());
        for(int i=0;i<sites.size();i++){
            var s=sites.get(i);
            if(hypot(s.x()-start.x(),s.z()-start.z())<=reach)possible|=1<<s.index();
        }
        return (mask&~possible)==0;
    }
    static boolean onRail(ShipFrame f,int side,double x,double z){
        double u=side*f.u(x,z),v=f.v(x,z);
        return u>=2.5&&Math.abs(v)<9&&u<=ShipFrame.halfWidth(v)+.1;
    }
    static Cue cue(double ahead,double dx,double dy,double dz,double vx,double vy,double vz,boolean rail){
        if(!rail)return Cue.RAIL;
        double d=dx*dx+dy*dy+dz*dz;
        if(!(d>0)||!(dx*vx+dy*vy+dz*vz>=AIM*sqrt(d)))return Cue.AIM_AT_MARK;
        if(abs(ahead)<=WINDOW&&d<=REACH*REACH)return Cue.CAST_LINE;
        if(ahead>=-WINDOW&&ahead<=PREPARE&&d<=(REACH+10)*(REACH+10))return Cue.PREPARE_LINE;
        return Cue.DISTANT;
    }
    // The helmsman may leave the shipping lane. A chance meeting is never
    // allowed to start through the hull, behind it, or on the wrong side.
    static boolean approach(Site s,VesselCourse c){
        var f=ShipFrame.of(c.x(),c.z(),c.yaw());
        return s.side()*f.u(s.x(),s.z())>=8&&hypot(s.x()-c.x(),s.z()-c.z())<93;
    }
    static boolean arrival(Site s,VesselCourse c){
        // A late chunk, a U-turn or a relog must not conjure a new boat
        // within arm's reach. Existing boats stay visible while passing.
        return approach(s,c)&&hypot(s.x()-c.x(),s.z()-c.z())>=54&&
                ShipFrame.of(c.x(),c.z(),c.yaw()).v(s.x(),s.z())>24;
    }

    // Reserve the full merchant rectangle and all rotations of the 5.4 m
    // skiff, with an extra metre for sweep and remote interpolation.
    static boolean clear(VesselCourse c,double x,double z){
        if(abs(c.x()-x)>20||abs(c.z()-z)>20)return true;
        var f=ShipFrame.of(c.x(),c.z(),c.yaw());
        return room(f.u(x,z),f.v(x,z));
    }
    private static boolean room(double u,double v){
        double x=max(0,abs(u)-4.75),z=max(0,abs(v)-12.75);
        return x*x+z*z>=3.90*3.90;
    }
    record Shift(double x,double z){}
    interface Water {boolean open(double x,double z);}
    static Shift avoid(VesselCourse c,ShipFrame previous,double x,double z,int side,Water water){
        if((c.anchor()||c.sail()==0)&&abs(c.speed())<.001||abs(x-c.x())>40||abs(z-c.z())>40)return null;
        var f=ShipFrame.of(c.x(),c.z(),c.yaw());
        double u=f.u(x,z),v=f.v(x,z);
        if(v>36||v< -17.5||abs(u)>=10.5)return null;
        // A turning bow can sweep faster than a small boat. Choose the
        // closer side at interception using the last real hull frame.
        double lead=previous!=null&&c.speed()>.05?max(0,min(20,(v-17)*2)):0;
        double wish=lead>0?u+lead*(u-previous.u(x,z)):u;
        double du=copySign(min(.26,10.5-abs(u)),abs(wish)<.05?side:wish);
        if(abs(du)<1e-7)return null;
        double dv=min(.17,abs(du)*.66)*min(1,max(0,(v-14)/8));
        for(int i=0;i<5;i++){
            if(i==1&&dv==0)continue;
            double a=i<2?du:i<4?du*.58:0;
            double b=switch(i){case 0->dv;case 1->0;case 3->-copySign(.24,v);default->copySign(.24,v);};
            if(!room(u+a,v+b))continue;
            double px=x+f.c()*a-f.s()*b,pz=z+f.s()*a+f.c()*b;
            if(water.open(px,pz))return new Shift(px,pz);
        }
        return null;
    }
}
