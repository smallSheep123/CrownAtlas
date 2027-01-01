package cn.crownatlas;

import cn.crownatlas.LakeCourse.Path;
import cn.crownatlas.LakeCourse.Pose;
import cn.crownatlas.LakeCourse.Run;
import static java.lang.Math.*;

/** A closed run from the cape. The escorts only move on the straight
 * seaward leg, west of the buoy line. The packet alone makes both turns. */
final class CapeConvoy {
    private CapeConvoy(){}
    static final int VERSION=1,RAMP=96,FORM=512,BREAK=912;
    static final int START=FORM-RAMP,STOP=BREAK+RAMP,TURN,LAST;
    private static final double[] EAST={-40,-20,20};
    private static final double STRAIGHT=380;
    private static final Pose PIER=DeltaCourse.at(true,true,0);
    private static final Pose[] track;
    private static final Pose[][] escorts;
    static int count(){return EAST.length;}
    static Pose at(int tick){
        if(tick<0||tick>LAST)throw new IllegalArgumentException("outside cape run");
        return track[tick];
    }
    static Pose wing(int tick,int lane){
        if(tick<0||tick>LAST||lane<0||lane>=count())throw new IllegalArgumentException("cape escort");
        return escorts[lane][max(0,min(STOP-START,tick-START))];
    }
    static {
        var path=new Path(PIER.x(),PIER.z(),PI*.5);
        path.run(STRAIGHT,0);
        path.run(22*PI,-1./22);
        // Same final approach as the regular West Ferry -> Cape run.
        path.run(STRAIGHT+27,0);
        path.run(22*PI,-1./22);
        path.run(27,0);
        var run=new Run(path.length(),RAMP,LakeCourse.CRUISE_SPEED);
        TURN=run.when(STRAIGHT);
        LAST=run.ticks();
        track=new Pose[LAST+1];
        for(int t=1;t<LAST;t++)track[t]=path.at(run.distance(t),run.speed(t));
        var end=path.at(path.length(),0);
        if(hypot(end.x()-PIER.x(),end.z()-PIER.z())>1e-6||
                abs(IEEEremainder(end.yaw(),360))>.001||STOP>=TURN)
            throw new IllegalStateException("cape turn or landing");
        track[0]=track[LAST]=PIER;
        // Both trapezoids use the same unrounded cruise speed. The other
        // three vessels wait physically at the ends, including on the return.
        var flank=new Run(STOP-START,RAMP,run.pace());
        double from=at(FORM).z()-flank.distance(RAMP);
        escorts=new Pose[count()][flank.ticks()+1];
        for(int i=0;i<count();i++)for(int t=0;t<=flank.ticks();t++)
            escorts[i][t]=new Pose(PIER.x()+EAST[i],from+flank.distance(t),0,flank.speed(t),0);
    }
}
