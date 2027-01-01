package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Intent;
import cn.crownatlas.combat.Duelist.Way;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Short moving legs. The only long probe is a rate-limited vanilla path
 * around a stationary obstruction, never a path through missing columns. */
final class RoadFooting extends MoveControl {
    private final boolean laden;
    private long retry,until;
    private int pathRequests;
    int pathRequests(){return pathRequests;}
    private Vec3 detour;
    private int side=1;
    private float face;
    private boolean jumping;
    private record Step(Vec3 at,double scale,boolean jump){}
    private Step forward,left,right,back;
    RoadFooting(Mob body,boolean laden){
        super(body);
        this.laden=laden;
    }
    static boolean finite(Vec3 p){
        return p!=null&&Double.isFinite(p.y)&&abs(p.x)<=29999984&&abs(p.z)<=29999984&&abs(p.y)<4096;
    }
    static boolean loaded(ServerLevel l,Vec3 a,Vec3 b,int pad){
        var source=l.getChunkSource();
        int maxX=(Mth.floor(max(a.x,b.x))+pad)>>4,maxZ=(Mth.floor(max(a.z,b.z))+pad)>>4;
        for(int x=(Mth.floor(min(a.x,b.x))-pad)>>4;x<=maxX;x++)
            for(int z=(Mth.floor(min(a.z,b.z))-pad)>>4;z<=maxZ;z++)
                if(!source.hasChunk(x,z))return false;
        return true;
    }
    void halt(){
        operation=Operation.WAIT;
        detour=null;
        mob.setSpeed(0);mob.setXxa(0);
    }
    // Never install a live vanilla path: asynchronous recalculation could
    // outlive this order or load chunks after the owner leaves the scene.
    private Vec3 around(ServerLevel l,Vec3 goal,long now){
        if(now<retry)return null;
        retry=now+12;
        var at=mob.position();
        int pad=Mth.ceil(mob.getAttributeValue(Attributes.FOLLOW_RANGE))+10;
        if(pad>32||!loaded(l,at,at,pad))return null;
        var leg=goal.subtract(at);
        if(leg.length()>8)leg=leg.normalize().scale(8);
        pathRequests++;
        var path=mob.getNavigation().createPath(BlockPos.containing(at.add(leg)),0);
        if(path==null)return null;
        for(int i=0;i<path.getNodeCount();i++){
            Vec3 p=path.getEntityPosAtNode(mob,i);
            if(p.subtract(at).horizontalDistance()>.48){until=now+17;return p;}
        }
        return null;
    }
    static boolean obstructed(double u,double v,double distance,double dx,double dz,double gap){
        double along=u*dx+v*dz;
        return along>.03&&along<gap+min(.43,distance)&&abs(u*dz-v*dx)<gap;
    }
    private Step free(ServerLevel level,Vec3 target,List<LivingEntity> people){
        double x=target.x-mob.getX(),z=target.z-mob.getZ(),distance=hypot(x,z);
        if(distance<.04)return null;
        double stride=min(.83,distance);
        double u=x/distance,v=z/distance;
        double px=mob.getX()+u*stride,pz=mob.getZ()+v*stride;
        var next=laden?StreetLifeGround.laden(level,px,mob.getY(),pz):
                StreetLifeGround.footing(level,px,mob.getY(),pz);
        if(next==null||!level.isPositionEntityTicking(BlockPos.containing(next)))return null;
        double rise=next.y-mob.getY();
        if(rise< -1.01||rise>1.01)return null;
        for(var other:people){
            double dx=other.getX()-mob.getX(),dz=other.getZ()-mob.getZ();
            double gap=(mob.getBbWidth()+other.getBbWidth())*.5+.07;
            if(obstructed(u,v,distance,dx,dz,gap))return null;
        }
        return new Step(next,min(1,distance*2),rise>.601);
    }
    private List<LivingEntity> nearby(ServerLevel level){
        return level.getEntitiesOfClass(LivingEntity.class,mob.getBoundingBox().inflate(1.25,.1,1.25),
                e->e!=mob&&e.isAlive()&&!e.isSpectator());
    }
    private Step plan(Vec3 goal){
        var at=mob.position();
        if(!(mob.level() instanceof ServerLevel level)||!finite(goal)||goal.subtract(at).horizontalDistance()<.32)return null;
        var now=level.getGameTime();
        if(detour!=null&&(now>=until||detour.subtract(at).horizontalDistance()<.36||
                detour.subtract(at).dot(goal.subtract(at))<-.8))detour=null;
        var close=nearby(level);
        Step move=detour==null?null:free(level,detour,close);
        if(move!=null)return move;
        detour=null;
        move=free(level,goal,close);
        if(move!=null)return move;
        // A walking companion is not a map obstacle. Commit briefly to a
        // passing side so two actors do not jitter in opposite directions.
        var d=goal.subtract(at).multiply(1,0,1).normalize();
        if(!close.isEmpty())for(int pass=0;pass<2;pass++){
            int sign=pass==0?side:-side;
            var around=at.add(d.x*.28+sign*d.z*.9,0,d.z*.28-sign*d.x*.9);
            move=free(level,around,close);
            if(move!=null){
                detour=around;side=sign;until=now+7;return move;
            }
        }
        detour=around(level,goal,now);
        return detour==null?null:free(level,detour,close);
    }
    private void follow(Step step,double speed,float facing){
        if(step==null){halt();return;}
        face=facing;jumping=step.jump();
        var p=step.at();
        setWantedPosition(p.x,p.y,p.z,step.scale()*speed);
    }
    void walk(Vec3 goal,double speed,float facing){follow(plan(goal),speed,facing);}
    // Probe the two flanks only for a real guard. A sidestep or backward
    // step never goes over a drop or turns into a path toward the attacker.
    Set<Way> ways(Vec3 goal,boolean close,boolean flank,boolean tired){
        forward=left=right=back=null;
        if(close&&!tired){
            forward=plan(goal);
            return forward==null?Set.of():Set.of(Way.FORWARD);
        }
        if(!flank&&!tired)return Set.of();
        var here=mob.position();
        var f=goal.subtract(here).multiply(1,0,1).normalize();
        var level=(ServerLevel)mob.level();
        var people=nearby(level);
        var ways=EnumSet.noneOf(Way.class);
        if(flank){
            var near=here.add(f.scale(.17));
            left=free(level,near.add(f.z,0,-f.x),people);
            right=free(level,near.add(-f.z,0,f.x),people);
            if(flat(left))ways.add(Way.LEFT);
            if(flat(right))ways.add(Way.RIGHT);
        }
        if(tired){
            back=free(level,here.subtract(f),people);
            if(flat(back))ways.add(Way.BACK);
        }
        return ways;
    }
    private boolean flat(Step s){return s!=null&&abs(s.at().y-mob.getY())<=.601;}
    boolean plant(ServerLevel level,RoadMelee.Plant plant,int until){
        if(plant==null||mob.isInWaterOrBubble())return false;
        double left=plant.remaining(mob.getX(),mob.getZ(),until);
        if(left<.04)return false;
        var end=mob.position().add(plant.u()*left,0,plant.v()*left);
        if(!loaded(level,mob.position(),end,1))return false;
        if(!mob.onGround()){
            // No movement input in the air. Recheck the ground and the
            // original heading next tick, with no extra strike time.
            var below=StreetLifeGround.footing(level,mob.getX(),mob.getY(),mob.getZ());
            return below!=null&&RoadMelee.Plant.waitForGround(until,mob.getY()-below.y,
                    mob.getDeltaMovement().y,mob.hurtTime);
        }
        var next=free(level,end,nearby(level));
        if(!flat(next))return false;
        follow(next,plant.pace(left,mob.hurtTime),plant.yaw());
        return true;
    }
    void act(Intent intent,float yaw){
        switch(intent){
            case CLOSE -> follow(forward,1.08,yaw);
            case LEFT -> follow(left,.79,yaw);
            case RIGHT -> follow(right,.79,yaw);
            case RETREAT -> follow(back,.79,yaw);
            default -> halt();
        }
    }
    @Override public void tick(){
        if(operation!=Operation.MOVE_TO){mob.setSpeed(0);mob.setXxa(0);return;}
        operation=Operation.WAIT;
        double dx=wantedX-mob.getX(),dz=wantedZ-mob.getZ();
        float move=(float)toDegrees(atan2(-dx,dz));
        float yaw=Mth.approachDegrees(mob.getYRot(),Float.isFinite(face)?face:move,32);
        mob.setYRot(yaw);
        float pace=(float)(speedModifier*mob.getAttributeValue(Attributes.MOVEMENT_SPEED));
        if(jumping&&mob.onGround())mob.getJumpControl().jump();
        if(!Float.isFinite(face)){
            mob.setSpeed(abs(Mth.wrapDegrees(move-yaw))<65?pace:0);
            mob.setXxa(0);
        }else{
            double angle=toRadians(move-yaw);
            mob.setSpeed(pace);
            mob.setZza((float)(pace*cos(angle)));
            mob.setXxa((float)(-pace*sin(angle)));
        }
    }
}
