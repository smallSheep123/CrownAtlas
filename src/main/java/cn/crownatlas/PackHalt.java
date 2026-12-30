package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static java.lang.Math.*;

/** The sheltered track runs parallel to the road, using the existing
 * clock for longitudinal distance. The animal follows the same curve
 * thirty-six ticks later. Waiting freezes both sets of footprints. */
final class PackHalt {
    private static final String KEY="rainBay";
    static final double X=134.5,Z=-5.5,HALF=12.5,ENTRY=13.5;
    static final int FIRST=44, LAST=280, DEPART=46;
    private static final double PARK=PackRoad.STRIDE*PackRoad.LAG*.5;
    private boolean active;
    private int age;
    boolean active(){return active;}
    boolean stopped(){return age>0&&age<LAST;}
    boolean working(){return age>=FIRST&&age<124;}
    boolean eating(){return age>=54&&age<151;}
    int age(){return age;}
    private static double u(PackRoad.Step s){return (s.east()?1:-1)*(s.guide().x()-X);}
    static boolean entry(PackRoad.Step s){
        double d=u(s)+ENTRY;
        return s.moving()&&d>=0&&d<PackRoad.STRIDE+.0001;
    }
    static double lane(double x){
        double t=max(0,min(1,(HALF-abs(x-X))/9));
        return .5+(Z-.5)*t*t*(3-2*t);
    }
    static boolean occupied(double x,double z,double radius){
        return abs(x-X)<=HALF-1&&abs(z-lane(x))<radius+(abs(x-X)<3?2.12:.97);
    }
    static PackRoad.Mark bend(PackRoad.Mark m){
        if(abs(m.x()-X)>=HALF)return m;
        double slope=(lane(m.x()+.015)-lane(m.x()-.015))/.03;
        double dx=copySign(1/hypot(1,slope),m.dx());
        return new PackRoad.Mark(m.x(),lane(m.x()),dx,slope*dx);
    }
    private static double ease(double t){t=max(0,min(1,t));return t*t*(3-2*t);}
    PackRoad.Step feet(PackRoad.Step s){
        if(!active)return s;
        var g=bend(s.guide());
        if(stopped()){
            // First clear the animal's shoulder, then take two steps
            // towards the near pannier. The same curve leads out.
            int t=min(age,LAST-age);
            g=new PackRoad.Mark(g.x()-(s.east()?1:-1)*2.03*ease((t-5)/34.),
                    Z+1.24*ease(t/18.),g.dx(),g.dz());
        }
        return new PackRoad.Step(g,bend(s.mule()),s.stop(),s.east(),s.grain());
    }
    void waitForSpace(int before){age=before;}
    void enter(){active=true;age=0;}
    void forget(){active=false;age=0;}
    boolean pause(PackRoad.Step s,boolean rain,boolean storm){
        if(!active)return false;
        if((s.east()?1:-1)*(s.mule().x()-X)>HALF+.1){forget();return false;}
        if(u(s)<PARK||age>=LAST)return false;
        // Finish the current knot, then lead out. A prolonged storm never
        // makes the player wait for the weather cycle on a live server.
        if(age>=124&&(!rain||!storm&&age>=184))age=max(age,LAST-DEPART);
        ++age;
        return true;
    }
    void write(CompoundTag t){if(active)t.putInt(KEY,age);else t.remove(KEY);}
    boolean restore(CompoundTag t,PackRoad.Clock c){
        if(!t.contains(KEY))return true;
        if(!t.contains(KEY,Tag.TAG_INT)||!c.centred())return false;
        var p=c.now();
        double d=u(p);
        int elapsed=t.getInt(KEY);
        if(!p.moving()||d< -ENTRY-.001||d>HALF+2*PARK+.21||elapsed<0||elapsed>LAST||
                elapsed==0&&d>PARK+.071||elapsed>0&&d<PARK||
                elapsed>0&&elapsed<LAST&&d>PARK+.071)return false;
        active=true;age=elapsed;return true;
    }
}
