package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;
import cn.crownatlas.conflict.Conflict.Phase;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandColors.msg;
import static net.minecraft.util.Mth.clamp;

/** The glass follows one visible body. No roster, reserve order, allegiance,
 * hidden opponent, direction of travel or casualty count is sent to the HUD. */
final class SandLens {
    private SandLens(){}
    record Face(UUID id,int entity){}
    record Sight(RoadFighter soldier,Phase phase){
        Face face(){return new Face(soldier.getUUID(),soldier.getId());}
        Component reading(Vec3 eye,Vec3 first){
            var f=soldier;
            int i=f.sandIndex();
            var held=f.getMainHandItem();
            var action=action(phase,first,f.position(),f.isUsingItem()&&f.getUseItem().is(Items.BOW),
                    SandFront.bow(i)&&held.getItem() instanceof SwordItem,f.isBlocking(),
                    f.swinging||f.pose()==Pose.WINDUP||f.pose()==Pose.RECOVERY);
            var name=msg(unit(i));
            return msg("glass."+(wounded(f.getHealth(),f.getMaxHealth())?"wounded":"report"),name,
                    Math.round(eye.distanceTo(f.getBoundingBox().getCenter())),msg("glass."+action));
        }
    }
    static boolean wounded(float hp,float max){return hp>0&&2*hp<=max;}
    static int visibility(int reach,boolean night,boolean rain,boolean thunder){
        return Math.min(reach,64-(night?20:0)-(rain?16:0)-(thunder?12:0));
    }
    static String unit(int i){
        return (SandFront.side(i)==1?"wheat":"copper")+(SandFront.bow(i)?"Bow":"Foot");
    }
    static String action(Phase phase,Vec3 first,Vec3 now,boolean draws,boolean blade,boolean shield,boolean fighting){
        boolean moving=first.subtract(now).horizontalDistanceSqr()>.25;
        if(phase==Phase.STANDOFF)return moving?"marching":"line";
        if(draws)return "aim";
        if(blade)return "sword";
        if(shield)return "guard";
        if(fighting)return "engaged";
        return moving?"advance":"line";
    }

    // The server is a few rendered frames ahead of a moving formation.
    // Prefer an exact silhouette. For an edge at most one degree off-axis
    // use a point INSIDE the actual body, with a second clear centre ray.
    record Aim(Vec3 body,Vec3 axis,boolean exact,double distance){
        boolean before(Aim old){
            return old==null||(old.exact!=exact?exact:distance<old.distance);
        }
    }
    static Aim aim(Vec3 eye,Vec3 end,AABB box){
        if(box.contains(eye))return null;
        var exact=box.clip(eye,end);
        if(exact.isPresent()){
            var hit=exact.get();
            return new Aim(hit,hit,true,eye.distanceToSqr(hit));
        }
        var ray=end.subtract(eye);
        double t=box.getCenter().subtract(eye).dot(ray)/ray.lengthSqr();
        if(!(t>0&&t<1))return null;
        var axis=eye.add(ray.scale(t));
        var point=new Vec3(clamp(axis.x,box.minX,box.maxX),clamp(axis.y,box.minY,box.maxY),
                clamp(axis.z,box.minZ,box.maxZ));
        double distance=eye.distanceToSqr(axis);
        if(point.distanceToSqr(axis)>Math.min(.45*.45,distance*.017*.017))return null;
        return new Aim(point,axis,false,distance);
    }
    static boolean obstructs(Vec3 eye,Aim target,AABB other){
        return other.contains(eye)||other.clip(eye,target.body).isPresent()||
                !target.exact&&other.clip(eye,target.axis).isPresent();
    }
    static boolean clear(ServerPlayer p,Vec3 eye,Vec3 at){
        var l=p.serverLevel();
        return ChartSight.loaded((x,z)->l.getChunkSource().getChunkNow(x,z)!=null,eye.x,eye.z,at.x,at.z)&&
                l.clip(new ClipContext(eye,at,ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,p))
                        .getType()==HitResult.Type.MISS;
    }

    static int range(ServerPlayer p,int reach){
        var level=p.serverLevel();
        int track=level.getServer().getScaledTrackingDistance(RoadCompany.FIGHTER.get().clientTrackingRange()*16);
        return visibility(Math.min(track,reach),level.isNight(),level.isRaining(),level.isThundering());
    }
    static Sight sight(ServerPlayer p,Vec3 eye,int reach){
        if(reach<8||reach>64||p.distanceToSqr(SandField.center())>128*128)return null;
        var front=SandFront.get(p.serverLevel());
        if(!front.scene.active()||front.locked()||front.batch()==null||
                front.phase()!=Phase.STANDOFF&&front.phase()!=Phase.WAR)return null;
        var soldier=identify(p,eye,range(p,reach),front.scene::fighter);
        return soldier==null?null:new Sight(soldier,front.phase());
    }
    // The same foreground and terrain rules apply to both formations.
    // Match the actual body, never just a uniform or shared slot number.
    static RoadFighter identify(ServerPlayer p,Vec3 eye,int reach,java.util.function.IntFunction<RoadFighter> line){
        if(reach<8||reach>64)return null;
        var level=p.serverLevel();
        var end=eye.add(p.getLookAngle().normalize().scale(reach));
        var bodies=level.getEntities(p,new AABB(eye,end).inflate(.6),e->e.isAlive()&&e.isPickable()&&
                !e.isSpectator()&&!e.isInvisibleTo(p));
        Aim best=null;
        RoadFighter soldier=null;
        for(var body:bodies){
            if(!(body instanceof RoadFighter f)||line.apply(f.sandIndex())!=f||
                    !p.getUUID().equals(f.owner())||f.gateSide()!=2+SandFront.side(f.sandIndex()))continue;
            var candidate=aim(eye,end,f.getBoundingBox());
            if(candidate!=null&&candidate.before(best)){best=candidate;soldier=f;}
        }
        if(soldier==null||!ScopeSurvey.inRange(eye,soldier.getBoundingBox().getCenter(),reach)||
                !SurveyWalk.surveyed(p,soldier.position(),reach)||!p.hasLineOfSight(soldier)||
                !clear(p,eye,best.body)||!best.exact&&!clear(p,eye,best.axis))return null;
        for(var other:bodies)if(other!=soldier&&obstructs(eye,best,other.getBoundingBox()))return null;
        return soldier;
    }
}
