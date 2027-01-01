package cn.crownatlas;

import cn.crownatlas.LakeCourse.Path;
import cn.crownatlas.LakeCourse.Pose;
import cn.crownatlas.LakeCourse.Run;
import static java.lang.Math.*;

/** The same packet works in both directions. Distances are measured from
 * the two real quays, including the turns and the slow astern manoeuvres. */
final class SouthCourse {
    private SouthCourse(){}
    static final int VERSION=1;
    static final int BAY_X=6556,BAY_Z=2316;
    static boolean district(double x,double z){return x>5450&&x<6830&&z>1900&&z<2940;}
    static boolean west(double x){return x<(BAY_X+SouthLanding.X)*.5;}
    static boolean nearBank(double x,double z,double radius){
        boolean vineyard=west(x);
        double dx=x-(vineyard?SouthLanding.X:BAY_X)-.5;
        double dz=z-(vineyard?SouthLanding.Z:BAY_Z)-.5;
        return dx*dx+dz*dz<=radius*radius;
    }
    private static final double BX=BAY_X+5.875,BZ=BAY_Z+.5;
    private static final double VX=SouthLanding.X+5.875,VZ=SouthLanding.Z+.5;
    private static final Pose BAY=new Pose(BX,BZ,180,0,1);
    private static final Pose VINE=new Pose(VX,VZ,0,0,-1);
    private static final Run REVERSE=new Run(27.,42,.20);
    private static final double BACK_IN=25;
    private static final Run BERTH=new Run(BACK_IN,46,.20);

    // Build once on demand. No ticks, entities, chunk loads or terrain reads
    // in a distant player's world. Keep the old Whiteport table independent.
    private static final class Timetable {
        static final Trip OUT=lay(false),IN=lay(true);
    }
    private record Trip(Pose[] track,int bridge){}
    private static Trip trip(boolean upstream){return upstream?Timetable.IN:Timetable.OUT;}
    static Pose at(boolean upstream,int tick){
        var track=trip(upstream).track;
        if(tick<0||tick>=track.length)throw new IllegalArgumentException("outside packet timetable");
        return track[tick];
    }
    static int last(boolean upstream){return trip(upstream).track.length-1;}
    static int bridge(boolean upstream){return trip(upstream).bridge;}
    private static void quarter(Path p,double radius){
        p.run(abs(radius)*PI*.5,1/radius);
    }
    private static Trip lay(boolean upstream){
        Path p;
        int first=0,tail=0;
        if(!upstream){
            p=new Path(BX,BZ,1.5*PI);
            p.run(29,0);
            p.shift(58,18.625);
            p.run(32,0);
            quarter(p,-98);
            p.run(721,0);
            quarter(p,-95);
            p.run(130,0);
            // Pass the two pairs of navigation lights downstream. Follow
            // the right bank only after the entire stern clears the bridge.
            p.shift(190,-24.5);
            p.shift(150,-43);
            p.shift(63,22.125);
            p.run(27,0);
        }else{
            // Back free of the timber piles before turning in the wide pool.
            first=REVERSE.ticks();
            p=new Path(VX,VZ-27,PI*.5);
            p.run(30*PI,-1./30);
            p.shift(110,-62.875);
            p.shift(103,-18);
            p.shift(190,-24.5);
            p.run(130,0);
            quarter(p,95);
            p.run(721,0);
            quarter(p,98);
            // South Bay's entrance lights are 39 m closer to the pier than
            // Whiteport's. Keep to the centre until both floats are astern.
            p.run(67,0);
            p.shift(27,-18.625);
            p.run(18.625*PI,1/18.625);
            tail=BERTH.ticks();
        }
        var ahead=new Run(p.length(),96,LakeCourse.CRUISE_SPEED);
        int n=first+ahead.ticks()+tail;
        Pose[] a=new Pose[n+1];
        for(int t=0;t<first;t++)
            a[t]=new Pose(VX,VZ-REVERSE.distance(t),0,-REVERSE.speed(t),0);
        for(int t=0;t<=ahead.ticks();t++)
            a[first+t]=p.at(ahead.distance(t),ahead.speed(t));
        if(upstream){
            var end=a[n-tail];
            if(hypot(end.x()-BX,end.z()+BACK_IN-BZ)>1e-6||abs(end.yaw()-180)>.0001)
                throw new IllegalStateException("south bay turning basin");
            for(int t=1;t<=tail;t++)
                a[n-tail+t]=new Pose(BX,BZ-BACK_IN+BERTH.distance(t),180,-BERTH.speed(t),0);
        }
        Pose from=upstream?VINE:BAY,to=upstream?BAY:VINE;
        if(hypot(a[0].x()-from.x(),a[0].z()-from.z())>1e-6||
           hypot(a[n].x()-to.x(),a[n].z()-to.z())>1e-6||abs(a[n].yaw()-to.yaw())>.0001)
            throw new IllegalStateException("packet misses pier");
        a[0]=from;a[n]=to;
        int under=0;
        double closest=Double.POSITIVE_INFINITY;
        for(int i=1;i<n;i++){
            double d=abs(a[i].z()-2637+.4*(a[i].x()-5718));
            if(a[i].z()>2500&&d<closest){under=i;closest=d;}
        }
        if(closest>1)throw new IllegalStateException("missing arch");
        return new Trip(a,under);
    }
}
