package cn.crownatlas;

import static cn.crownatlas.HookCast.*;

/** Optional service-geometry fixture for RailCourseCheck. Uses already
 * compiled navigation classes without starting a game or opening a save. */
public final class RailSeaCheck {
    private static void passage(int from,int to){
        var lane=SailingLane.between(from,to);
        int left=0,right=0,shorter=0,earliest=WINDOW;
        for(double start=330.8059439010353;start<lane.length()-600;start+=530.5){
            var pos=lane.at(start);
            var c=new VesselCourse(from,to,start,pos.x(),pos.z(),pos.yaw(),.5,0,false,2,false,0);
            for(int side:new int[]{-1,1}){
                var run=EscortCourse.plan(c,side);
                if(run==null||run.side!=side)continue;
                int at=-1,frames=0;
                for(int n=0;n<run.duration();n++)if(run.ahead(n).phase()==EscortCourse.Phase.BEAM){
                    if(at<0)at=n;
                    frames++;
                }
                if(frames<3*PERIOD){shorter++;continue;}
                if(side>0)left++;else right++;
                var track=new ShipFrame[292];
                for(int i=0;i<track.length;i++){
                    var p=lane.at(start+.5*(at+i-4));
                    track[i]=ShipFrame.of(p.x(),p.z(),p.yaw());
                }
                for(int lag=1;lag<=3;lag++)for(boolean storm:new boolean[]{false,true}){
                    int last=RailCourseCheck.run(track,side,lag,.175,LAND,10,true,from,storm);
                    earliest=Math.min(earliest,WINDOW-1-last);
                }
            }
        }
        if(left==0||right==0)throw new AssertionError("missing flank "+from+"->"+to);
        System.out.println(from+"->"+to+" port="+left+" starboard="+right+" shorter="+shorter+
                " traversals="+6*(left+right)+" spare="+earliest);
    }
    public static void main(String[] args){
        for(int[] p:new int[][]{{4,5},{6,7},{7,8}}){
            passage(p[0],p[1]);
            passage(p[1],p[0]);
        }
    }
}
