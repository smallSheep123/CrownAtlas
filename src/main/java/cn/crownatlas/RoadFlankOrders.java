package cn.crownatlas;

import cn.crownatlas.RoadFlank.Point;
import cn.crownatlas.combat.Duelist.Pose;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Optional footwork after normal combat decisions. A watchman must have
 * personally passed RoadWatch's hostility, range, loading and sight tests.
 * Only ordinary RoadFooting can issue a step. */
final class RoadFlankOrders {
    private final RoadFlank group=new RoadFlank();
    void reset(){group.reset();}

    private static Point point(Entity e){return e==null?null:new Point(e.getX(),e.getZ());}
    void tick(long now,ServerPlayer player,RoadFighter[] watch,int visible){
        if(visible==0){reset();return;}
        var first=(visible&1)==0?null:watch[0];
        var bow=(visible&2)==0?null:watch[1];
        var second=(visible&4)==0?null:watch[2];
        var archer=bow!=null&&bow.getMainHandItem().is(Items.BOW)?bow:null;
        var plan=group.plan(now,point(player),point(first),point(archer),point(second),player.isBlocking());
        order(player,first,plan.first());
        order(player,second,plan.second());
        order(player,bow,plan.bow());
    }

    private static void order(ServerPlayer p,RoadFighter f,Point goal){
        if(f==null||!f.isAlive()||!f.onWatch()||f.retreating()||f.isUsingItem()||
                f.effort().tired()||f.effort().recovering()||!(f.getMoveControl() instanceof RoadFooting feet))return;
        double dx=p.getX()-f.getX(),dz=p.getZ()-f.getZ();
        boolean step=f.pose()==Pose.WINDUP;
        if(step){
            if(!RoadFlank.stepIn((int)f.ageInPose(f.tickCount),hypot(dx,dz))||
                    !RoadMelee.inArc(dx,dz,f.getYRot(),.72))return;
            goal=point(p);
        }else{
            if(f.pose()!=Pose.OPEN)return;
            if(goal==null){
                // Once in reach, keep closing on an open shoulder instead
                // of standing on the very edge of an opponent's sword.
                if(f.getMainHandItem().is(Items.BOW)||!RoadFlank.press(hypot(dx,dz),
                        p.isBlocking()&&RoadMelee.inArc(-dx,-dz,p.getYHeadRot(),0)))return;
                goal=point(p);
            }
        }
        // The bow never walks while drawing. The swordsman can take a
        // short step at the start of a cut, but the locked finish stays put.
        double x=goal.x()-f.getX(),z=goal.z()-f.getZ();
        double distance=hypot(x,z);
        if(distance<.38){feet.halt();return;}
        double k=min(.83,distance)/distance;
        Vec3 leg=f.position().add(k*x,0,k*z);
        var level=p.serverLevel();
        if(!RoadFooting.loaded(level,f.position(),leg,2))return;
        // Never replace a valid approach with a speculative detour over
        // a drop, into a wall or through an unloaded strip of country.
        var ground=StreetLifeGround.footing(level,leg.x,leg.y,leg.z);
        if(ground==null||abs(ground.y-leg.y)>(step?.601:1.01))return;
        float yaw=(float)toDegrees(atan2(-dx,dz));
        feet.walk(ground,f.getMainHandItem().is(Items.BOW)?.79:1.08,yaw);
    }
}
