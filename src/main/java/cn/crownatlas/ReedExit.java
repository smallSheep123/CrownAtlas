package cn.crownatlas;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedPatrol.*;

/** A quiet approach from the station side. This never awards a kill or
 * changes an enemy's pursuit or vision. The question is not a saved order. */
final class ReedExit {
    private ReedExit(){}
    static boolean available(ReedPatrol r){
        return r.active()&&r.order()==null&&r.hp(BANDIT)>0&&r.hp(0)>4&&r.hp(1)>4&&
                (r.rescue()==Rescue.WAITING||r.rescue()==Rescue.SEEN);
    }
    static boolean covered(ReedPatrol r,UUID who,Vec3 p){
        if(!available(r)||!r.owner().equals(who)||!ReedPatrolMarch.path(p))return false;
        var runner=r.feet(RUNNER);var foe=r.feet(BANDIT);
        if(runner==null||foe==null||p.x>runner.x-.5||p.distanceToSqr(runner)>3.25*3.25||
                foe.x<runner.x+8||p.distanceToSqr(foe)<=10*10)return false;
        for(int i=0;i<2;i++){
            var at=r.feet(i);
            if(at==null||at.x>runner.x||at.distanceToSqr(p)>12*12||
                    at.distanceToSqr(foe)<=10*10||!ReedPatrolMarch.path(at))return false;
        }
        return true;
    }

    record Offer(UUID run,UUID courier,int body,Vec3 from,long time){
        boolean matches(ReedPatrol r,UUID who,UUID actor,int entity,Vec3 p,long now){
            return run.equals(r.run())&&courier.equals(actor)&&body==entity&&now>=time&&
                    now-time>=8&&now-time<=200&&covered(r,who,p)&&from.distanceToSqr(p)<=1.25*1.25;
        }
    }
}
