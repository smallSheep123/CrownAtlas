package cn.crownatlas;

import java.util.UUID;
import java.util.function.UnaryOperator;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedPatrol.*;
import static java.lang.Math.*;

/** A mixed detail can deploy astride the road with the shield towards
 * East Post (decreasing X) and the bow back on the opposite verge.
 * Actual movement, target selection, shot checks and costs stay with
 * the two original guards. Only their accepted positions are durable. */
final class ReedScreen {
    private ReedScreen(){}
    static final double AHEAD=3.25,BEHIND=3.25;

    /** An ammunition check is never an order. A second click is bound
     * to this patrol, its living archer and the inspected piece of road. */
    record Offer(UUID run,UUID archer,Vec3 origin,long at){
        boolean matches(UUID id,UUID man,Vec3 feet,long now){
            return run.equals(id)&&archer.equals(man)&&now>=at&&now-at>=8&&now-at<=200&&
                    RoadFooting.finite(feet)&&origin.distanceToSqr(feet)<=1.25*1.25;
        }
    }
    static boolean available(ReedPatrol r){
        return r.active()&&r.order()==null&&r.bow(REAR)&&r.arrows()>0&&!r.helping()&&
                r.hp(0)>4&&r.hp(REAR)>4&&r.hp(BANDIT)>0&&!r.reserve(REAR).keepBlade();
    }
    // A raider already running at our shield must come to the line.
    // A seven-metre sortie would put the shield across the first shot.
    // Meet him outside sword reach, or turn at once if he gets past us.
    private static final double MEET=3.25;
    static boolean brace(ReedOrder post,Vec3 shield,Vec3 raider,Vec3 rear,int arrows){
        return post.screen()&&ReedPatrolMarch.cover(post,rear,raider,arrows,true)&&
                raider.x<post.first().x&&raider.distanceToSqr(post.first())>MEET*MEET&&
                raider.distanceToSqr(shield)>MEET*MEET;
    }
    static boolean road(Vec3 at){
        var gap=ReedPatrolMarch.across(at);
        if(gap==null||gap.z<=0)return false;
        // Both files need straight road past the inn and before the fork.
        var a=ReedPatrolMarch.across(at.add(-AHEAD,0,0));
        var b=ReedPatrolMarch.across(at.add(BEHIND,0,0));
        return a!=null&&a.z>0&&b!=null&&b.z>0;
    }
    static boolean valid(Vec3 first,Vec3 second){
        return abs(second.x-first.x-(AHEAD+BEHIND))<1e-6&&abs(second.z-first.z-2*ReedOrder.GAP)<1e-6&&
                abs(second.y-first.y)<=4.01&&road(first.add(AHEAD,(second.y-first.y)*.5,ReedOrder.GAP));
    }
    // Sample from the captain's actual footing on each side independently.
    // A high endpoint must not permit deploying over a gap in between.
    private static Vec3 trace(Vec3 at,double dx,double dz,UnaryOperator<Vec3> ground){
        int steps=(int)ceil(hypot(dx,dz)/.45);
        var prev=at;
        for(int i=1;i<=steps;i++){
            var p=ground.apply(new Vec3(at.x+dx*i/steps,prev.y,at.z+dz*i/steps));
            if(!RoadFooting.finite(p)||abs(p.y-prev.y)>1.01||!ReedPatrolMarch.path(p))return null;
            prev=p;
        }
        return prev;
    }
    static ReedOrder line(Vec3 at,UnaryOperator<Vec3> ground){
        if(!road(at))return null;
        var a=trace(at,-AHEAD,-ReedOrder.GAP,ground);
        if(a==null)return null;
        var b=trace(at,BEHIND,ReedOrder.GAP,ground);
        return b!=null&&valid(a,b)?new ReedOrder(a,b,true):null;
    }
}
