package cn.crownatlas;

import static java.lang.Math.*;

/** QA-only landmarks. These reads use the same timetable and pier geometry as
 * the integrated server. The JDK check is independent of the MC route. */
final class AtlasSmokeSouthWay {
    private AtlasSmokeSouthWay(){}
    static final int[] SLOPE={5686,5645,5630,5615,5591,5580,5570};
    static final double LIGHT_Z=2257.5;
    static final int RED=6559,GREEN=6601;
    static boolean passing(LakeCourse.Pose old,LakeCourse.Pose at){
        return (old.z()>=LIGHT_Z)!=(at.z()>=LIGHT_Z)&&at.x()>RED+1&&at.x()<GREEN;
    }
    static boolean anchor(LakeCourse.Pose at){
        return at.z()>=2390&&at.z()<=2420&&at.x()>=5666&&at.x()<=5691;
    }
    static int x(int point){return point<SLOPE.length?SLOPE[point]:5570;}
    static int z(int point){
        return point<SLOPE.length?SouthLanding.centre(SLOPE[point]):point==SLOPE.length?2700:2696;
    }
    // Board seams are deliberately narrow. A ladder projects only three
    // sixteenths east from the driven post, not a full cube into the channel.
    private static void pier(LakeCourse.Pose p,int n,boolean bay){
        int x=bay?SouthCourse.BAY_X:SouthLanding.X,z=bay?SouthCourse.BAY_Z:SouthLanding.Z;
        if(abs(p.x()-x)>22||abs(p.z()-z)>40)return;
        var hull=new PassageClearance.Footprint(p.frame());
        boolean blocked=bay?hull.overlaps(6553.5,2326.5,3.5,25.5,false):
                hull.overlaps(5704.5,z+.5,2.5,11.5,false)||hull.overlaps(5694,z+.5,8,2.5,false);
        for(int offset:new int[]{-9,bay?-3:9})
            blocked|=hull.overlaps(x+1+3./32,z+offset+.5,3./32,.5,false);
        if(blocked)throw new AssertionError("contact with pier or ladder at "+n+" "+p);
    }
    private static void survey(boolean up){
        int light=-1,hold=-1,beam=-1,blocked=0;
        var old=SouthCourse.at(up,0);
        for(int n=0;n<=SouthCourse.last(up);n++){
            var pose=SouthCourse.at(up,n);
            pier(pose,n,true);
            pier(pose,n,false);
            if(passing(old,pose)){
                if(light!=-1)throw new AssertionError("re-crossed channel lights");
                light=n;
            }
            if(!up&&hold==-1&&anchor(pose))hold=n;
            if(abs(n-SouthCourse.bridge(up))<90){
                var c=Atlas.at((int)floor(pose.x()),(int)floor(pose.z()));
                if(beam==-1&&c.span()&&c.road()&&c.y()>=87)beam=n;
            }
            if(abs(pose.z()-LIGHT_Z)<16&&abs(pose.x()-6580.5)<38){
                var hull=new PassageClearance.Footprint(pose.frame());
                for(int x:new int[]{RED,GREEN})if(hull.overlaps(x+.5,LIGHT_Z,1.5,1.5,false)){
                    if(blocked++==0)System.out.println("SOUTH_BUOY_CONTACT up="+up+" n="+n+" x="+x+" "+pose);
                }
            }
            old=pose;
        }
        System.out.println("SOUTH_LINE up="+up+" length="+SouthCourse.last(up)+" lights="+light+" hold="+hold+
                " span="+beam+" centre="+SouthCourse.bridge(up)+" blocked="+blocked);
        if(blocked>0||beam<0||light<0||!(up?beam<light:light<hold&&hold<beam))
            throw new AssertionError("missing or obstructed navigation marks");
    }
    public static void main(String[] args){
        // Sample every quarter metre of the proposed walk, including the
        // turns on the ascending footpath and the seam to the king's road.
        int x=SouthLanding.X,z=SouthLanding.Z,points=0;
        for(int i=0;i<SLOPE.length+2;i++){
            int a=x(i),b=z(i);
            int steps=(int)ceil(hypot(a-x,b-z)*4);
            for(int j=1;j<=steps;j++){
                int dx=(int)floor(x+.5+(a-x)*j/(double)steps),dz=(int)floor(z+.5+(b-z)*j/(double)steps);
                if(!SouthLanding.deck(dx,dz)&&SouthLanding.tread(dx,dz)==0&&
                        !(dz<2700&&Atlas.at(dx,dz).road()&&!Atlas.at(dx,dz).span()))
                    throw new AssertionError("left dry path "+dx+","+dz);
                points++;
            }
            x=a;z=b;
        }
        var road=Atlas.at(x,z);
        System.out.println("SOUTH_WALK points="+points+" end="+x+","+z+" feet="+(road.y()+1+(road.step()?.5:0)));
        survey(false);survey(true);
    }
}
