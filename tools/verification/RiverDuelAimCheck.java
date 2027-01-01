package cn.crownatlas;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Only a preflight for the camera script, not evidence of an in-game hit.
 * Sweep the unenchanted, fully drawn, zero-spread reference trajectory
 * through a moving torso with packet delays and a slightly displaced sailor. */
public final class RiverDuelAimCheck {
    private static Vec3 eye(int tick,int lag,double u,double v){
        var f=SouthCourse.at(false,tick-lag).frame();
        return new Vec3(f.wx(u,v),LakeCourse.DECK_Y+1.62,f.wz(u,v));
    }
    private static boolean reaches(int tick,int lag,int delay,double u,double v){
        var aim=AtlasSmokeRiverAim.lead(tick,eye(tick,lag,u,v)).normalize().scale(3.);
        var p=eye(tick+delay,lag,u,v).add(0,-.1,0);
        for(int n=0;n<9;n++){
            var f=SouthConvoy.wing(tick+delay+n,2).frame();
            double x=f.wx(-3.1,3.1),y=LakeCourse.DECK_Y,z=f.wz(-3.1,3.1);
            var torso=new AABB(x-.54,y+.1,z-.54,x+.54,y+1.8,z+.54);
            var to=p.add(aim);
            if(torso.contains(p)||torso.clip(p,to).isPresent())return true;
            p=to;aim=aim.scale(.99).add(0,-.05,0);
        }
        return false;
    }
    public static void main(String[] args){
        int checks=0;
        for(int t=4120;t<RiverDuel.CLOSE-10;t++)
            for(int lag=0;lag<=4;lag++)for(int delay=0;delay<=2;delay++)
                for(double u:new double[]{1.4,2.,2.25})for(double v:new double[]{4.1,4.5,4.9}){
                    if(!reaches(t,lag,delay,u,v))throw new AssertionError(t+" lag="+lag+" extra="+delay+" at "+u+" "+v);
                    checks++;
                }
        System.out.println("DUEL_AIM_OK reference="+checks+" open="+RiverDuel.OPEN+" close="+RiverDuel.CLOSE+
                " berth="+SouthCourse.last(false));
    }
}
