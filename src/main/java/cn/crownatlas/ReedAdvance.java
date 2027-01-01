package cn.crownatlas;

import java.util.function.UnaryOperator;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedPatrol.*;
import static java.lang.Math.*;

/** One bounded movement order, from the west side of the fork to the
 * two shoulders four metres before the courier. Feet, wounds and combat
 * always belong to the issued patrol. This never advances a clock. */
final class ReedAdvance {
    private ReedAdvance(){}
    static final int LEASH=42;
    private static final CoachMotion.Line ROAD=CoachMotion.route(3,158);
    private static final CoachMotion.Pose STOP=ROAD.at(3,74);
    private static final double START=ROAD.at(3,0).x();

    static boolean ready(ReedPatrol r){
        return r.active()&&r.order()==null&&!r.bow(REAR)&&r.hp(0)>4&&r.hp(REAR)>4&&
                r.hp(BANDIT)>0&&(r.rescue()==Rescue.WAITING||r.rescue()==Rescue.SEEN);
    }
    static boolean lane(Vec3 p){
        if(!RoadFooting.finite(p)||p.x<START+114||p.x>START+146)return false;
        var gap=ReedPatrolMarch.across(p);
        return gap!=null&&gap.z>0;
    }
    static ReedOrder goal(UnaryOperator<Vec3> ground){
        var mid=new Vec3(STOP.x(),Atlas.at((int)STOP.x(),(int)STOP.z()).y()+1,STOP.z());
        var a=ground.apply(mid.add(0,0,-ReedOrder.GAP));
        var b=ground.apply(mid.add(0,0, ReedOrder.GAP));
        if(!RoadFooting.finite(a)||!RoadFooting.finite(b)||abs(a.y-b.y)>1.01||
                abs(a.y-mid.y)>1.1||abs(b.y-mid.y)>1.1)return null;
        return new ReedOrder(a,b);
    }
    static boolean destination(ReedOrder order){
        if(order==null||order.screen())return false;
        var mid=order.first().lerp(order.second(),.5);
        return abs(mid.x-STOP.x())<1e-6&&abs(mid.z-STOP.z())<1e-6&&
                abs(mid.y-Atlas.at((int)STOP.x(),(int)STOP.z()).y()-1)<=1.1;
    }
    static boolean formed(ReedOrder order,Vec3 first,Vec3 second){
        return first.distanceToSqr(order.first())<.65*.65&&second.distanceToSqr(order.second())<.65*.65;
    }

    // A local walking target, not a new entity position. The road is
    // almost east-west here. Keep the middle free and wait for a blocked
    // mate rather than advancing a single man all the way to the raider.
    static Vec3 step(ReedOrder order,int slot,Vec3 feet,Vec3 mate){
        var end=order.post(slot);
        if(feet.x<=end.x+1.5)return end;
        double x=feet.x-(mate.x-feet.x>2.5?0:1.5);
        var centre=ROAD.at(3,x-START);
        return new Vec3(x,feet.y,centre.z()+(slot==0?-ReedOrder.GAP:ReedOrder.GAP));
    }
}
