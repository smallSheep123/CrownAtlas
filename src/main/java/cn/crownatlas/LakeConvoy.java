package cn.crownatlas;

import cn.crownatlas.LakeCourse.Pose;
import static java.lang.Math.*;

/** Optional White Sail sortie. All four hulls use one elapsed-tick clock.
 * A stopped or unloaded formation must not run ahead of the passenger. */
final class LakeConvoy {
    private LakeConvoy(){}
    static final int LIGHTS=LakeCourse.LIGHTS,TURN,BACKING,LAST,FORM,BREAK;
    static final int RAMP=192;
    private static final int OUT=LIGHTS+50,HOME,OFFSET;
    private static final double CHANNEL=38.5,RADIUS=33,SHIFT=108;
    private static final double[] LANES={4.5,21.5,55.5};
    private static final Pose[] lake;
    private static final Pose[][] escorts=new Pose[LANES.length][];

    static Pose at(int tick){
        if(tick<0||tick>LAST)throw new IllegalArgumentException("invalid convoy tick");
        if(tick<=OUT)return LakeCourse.at(tick);
        if(tick>=HOME)return LakeCourse.at(tick-OFFSET);
        return lake[tick-OUT];
    }
    static Pose wing(int tick,int lane){
        if(tick<0||tick>LAST||lane<0||lane>=LANES.length)
            throw new IllegalArgumentException("invalid escort position");
        var track=escorts[lane];
        return track[max(0,min(track.length-1,tick-FORM+RAMP))];
    }
    static {
        // Splice only on the two full-speed straight runs outside the lights.
        var start=LakeCourse.at(OUT);
        int join=LakeCourse.TURN;
        while(join<LakeCourse.BACKING&&LakeCourse.at(join).x()>2488.5)join++;
        var finish=LakeCourse.at(join);
        double pace=start.speed();
        if(start.yaw()!=-90||finish.yaw()!=90||pace<=0||pace!=finish.speed()||
                abs(start.z()-CHANNEL)>1e-6||abs(finish.z()-CHANNEL)>1e-6)
            throw new IllegalStateException("changed White Sail fairway");

        // The southbound half-circle ends 66 m south of the fairway.
        // Two equal, oppositely curved arcs ease the westbound return onto
        // the inlet. Their shared tangent is continuous at the midpoint.
        double rise=2*RADIUS,angle=2*atan2(rise,SHIFT);
        double radius=(SHIFT*SHIFT+rise*rise)/(4*rise),arc=radius*angle;
        double east=2790.5;
        double length=east-start.x()+PI*RADIUS+east-finish.x()-SHIFT+2*arc;
        int ticks=(int)round(length/pace);
        // Share the sub-tick remainder over both straights. Neither splice
        // has a short final step or a discontinuity in speed or bearing.
        east+=(ticks*pace-length)*.5;
        HOME=OUT+ticks;
        OFFSET=HOME-join;
        LAST=LakeCourse.LAST+OFFSET;
        BACKING=LakeCourse.BACKING+OFFSET;
        TURN=OUT+(int)round((east-start.x()+PI*RADIUS*.5)/pace);
        lake=new Pose[ticks];
        for(int i=1;i<ticks;i++){
            double d=i*pace-(east-start.x()),left=(ticks-i)*pace;
            if(d<=0)lake[i]=new Pose(start.x()+i*pace,CHANNEL,-90,pace,0);
            else if(d<PI*RADIUS){
                double a=d/RADIUS;
                lake[i]=new Pose(east+RADIUS*sin(a),CHANNEL+RADIUS*(1-cos(a)),(float)(toDegrees(a)-90),pace,0);
            }else if(left>=2*arc)lake[i]=new Pose(finish.x()+SHIFT+left-2*arc,CHANNEL+rise,90,pace,0);
            else{
                boolean first=left>arc;
                double a=(first?2*arc-left:left)/radius;
                double dx=radius*sin(a),dz=radius*(1-cos(a));
                lake[i]=new Pose(finish.x()+(first?SHIFT-dx:dx),CHANNEL+(first?rise-dz:dz),
                        (float)(90+toDegrees(a)),pace,0);
            }
        }
        // The lead catches the waiting ships as they gather speed. The last
        // ship is stationary again before the passenger begins the turn.
        FORM=OUT+(int)round((2535.5-start.x())/pace)+RAMP/2;
        BREAK=FORM+(int)ceil(140/pace);
        if(at(BREAK+RAMP).yaw()!=-90)throw new IllegalStateException("short formation leg");
        for(int lane=0;lane<LANES.length;lane++){
            var track=escorts[lane]=new Pose[BREAK-FORM+2*RAMP+1];
            for(int i=0;i<track.length;i++){
                int tick=FORM-RAMP+i;
                int lag=tick<FORM?FORM-tick:tick>BREAK?tick-BREAK:0;
                double drift=pace*lag*lag/(2*RAMP);
                double x=at(tick).x()+(tick<FORM?drift:-drift);
                track[i]=new Pose(x,LANES[lane],-90,pace*(RAMP-lag)/RAMP,0);
            }
        }
    }
}
