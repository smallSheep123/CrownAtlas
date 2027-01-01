package cn.crownatlas;

import cn.crownatlas.LakeCourse.Pose;
import static java.lang.Math.*;

/** Downstream only. The packet keeps SouthCourse's original journey clock.
 * Its path already bends twice between the last lights and the high arch.
 * Translate that path in world space so no outer ship has to accelerate
 * around the bends or swing across a neighbouring lane. */
final class SouthConvoy {
    private SouthConvoy(){}
    static final int FORM=4052,BREAK=4320,RAMP=104;
    // West (outer), west (inner), east. The slight fore/aft stagger puts
    // all four beams nearly abreast where the packet crosses the skew arch.
    private static final double[] EAST={-38,-20,17.5};
    static int count(){return EAST.length;}

    static Pose wing(int tick,int lane){
        if(tick<0||tick>SouthCourse.last(false)||lane<0||lane>=count())
            throw new IllegalArgumentException("outside south escort timetable");
        var track=Table.escorts[lane];
        return track[max(0,min(track.length-1,tick-FORM+RAMP))];
    }

    private static final class Table {
        static final Pose[][] escorts=new Pose[count()][BREAK-FORM+2*RAMP+1];
        static {
            // Integrate a linear speed ramp in packet ticks. Outside this
            // interval the boats wait at their real first and last positions.
            for(int t=FORM-RAMP;t<=BREAK+RAMP;t++){
                int lag=max(0,max(FORM-t,t-BREAK));
                double phase=t+(t<FORM?1:-1)*lag*lag/(2.*RAMP);
                int lo=(int)phase;
                double f=phase-lo;
                var a=SouthCourse.at(false,lo);
                var b=SouthCourse.at(false,lo+1);
                double x=a.x()+(b.x()-a.x())*f,z=a.z()+(b.z()-a.z())*f;
                float yaw=(float)(a.yaw()+(b.yaw()-a.yaw())*f);
                double speed=a.speed()*(1.-lag/(double)RAMP);
                for(int i=0;i<count();i++)
                    escorts[i][t-FORM+RAMP]=new Pose(x+EAST[i],z-.2*EAST[i],yaw,speed,0);
            }
        }
    }
}
