package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;

/** One bunk passage per reach. Sail the short side of each landmark in full.
 * A stop cannot be on, or within the lead-in to, a bridge or sea crossing. */
record AtlasSmokeDeltaPlan(boolean cape,boolean up,int hold,int wake,int mark,int last) {
    static AtlasSmokeDeltaPlan leg(boolean up,int number){
        boolean cape=up==(number==1);
        int n=DeltaCourse.last(cape,up);
        int mark=cape?DeltaCourse.sea(up):DeltaCourse.bridge(up);
        boolean after=mark<n-mark;
        return new AtlasSmokeDeltaPlan(cape,up,after?mark+190:112,after?n-360:mark-240,mark,n);
    }
    boolean early(){return mark<hold;}
    LakeCourse.Pose at(int tick){return DeltaCourse.at(cape,up,tick);}

    // Exercise the deck collision strips along both walks, including delayed
    // commands. Also report the real sea clearance on the *awake* part.
    public static void main(String[] args){
        var deck=new DeckFloor();
        for(boolean up:new boolean[]{false,true})for(int i=1;i<=2;i++){
            var a=leg(up,i);
            if(a.wake-a.hold-15<900||a.hold<80||a.wake>=a.last||
                    !a.early()&&a.mark-a.wake!=240)throw new AssertionError("rest interval "+a);
            double coast=Double.MAX_VALUE;
            int salt=-1;
            for(int n=1;n<a.last;n++)if(n<a.hold||n>a.wake){
                var pose=a.at(n);
                if(a.cape){
                    double edge=Relief.coast((int)pose.x(),(int)pose.z());
                    coast=min(coast,edge);
                    if(salt<0&&edge<0)salt=n;
                }
            }
            var p=a.at(a.mark);
            var c=Atlas.at((int)p.x(),(int)p.z());
            System.out.printf(Locale.ROOT,"QA_DELTA_PLAN up=%s i=%d cape=%s last=%d mark=%d hold=%d wake=%d physical=%d at=%.2f,%.2f road=%s span=%s y=%d sea=%d coast=%.2f%n",
                    up,i,a.cape,a.last,a.mark,a.hold,a.wake,a.last-a.wake+a.hold,p.x(),p.z(),c.road(),c.span(),c.y(),salt,a.cape?coast:0);
            if(a.cape?salt<0:!c.span())throw new AssertionError("missed landmark "+a);
            for(int n=a.hold;n<=a.hold+16;n++){
                var f=a.at(n==a.hold+16?a.wake:n).frame();
                for(int k=0;k<=66;k++){
                    double t=k/66.,u=-2.1-.6*t,v=-6.65*t,x=f.wx(u,v),z=f.wz(u,v);
                    if(!f.covers(x,z,-.36)||!deck.slice(f,(int)round(z-f.z()))||x<deck.minX||x>deck.maxX||
                            k==66&&!BerthPassage.berth(f.u(x,z),f.v(x,z)))
                        throw new AssertionError("bad bedding approach "+a+" at "+n+" step "+k);
                }
            }
        }
    }
}
