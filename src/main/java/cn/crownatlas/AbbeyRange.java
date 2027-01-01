package cn.crownatlas;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Vector3f;
import static cn.crownatlas.AbbeyTrail.*;
import static cn.crownatlas.BowLesson.*;
import static java.lang.Math.*;

/** An opted-in shot is still an ordinary arrow. The observer never changes
 * aim, charge, velocity, damage, pickup, durability or the target blocks. */
final class AbbeyRange {
    private AbbeyRange(){}
    private static final String TEXT="journey.crownatlas.range.";
    private static final DustParticleOptions GOLD=new DustParticleOptions(new Vector3f(1,.73f,.16f),.85f);
    private static final DustParticleOptions CYAN=new DustParticleOptions(new Vector3f(.18f,.94f,1),1);
    private static final DustParticleOptions WHITE=new DustParticleOptions(new Vector3f(1,1,.94f),1.25f);
    private static final Map<ServerPlayer,Shot> releases=new WeakHashMap<>();
    private static final Map<AbstractArrow,Shot> airborne=new WeakHashMap<>();
    private static final Map<ServerPlayer,Notice> feedback=new WeakHashMap<>();

    static void register(){
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST,AbbeyRange::release);
        bus.addListener(EventPriority.LOWEST,AbbeyRange::launched);
        bus.addListener(EventPriority.LOWEST,AbbeyRange::landed);
        bus.addListener(AbbeyRange::view);
    }
    private static Component msg(String key,Object...args){return Component.translatable(TEXT+key,args);}
    private static int stage(ServerPlayer p){return progress(p.getPersistentData(),p.getUUID());}
    static void explain(ServerPlayer p){
        int done=stage(p);
        if(done<0||done==LEARNED){p.sendSystemMessage(msg(done<0?"locked":"learned"));return;}
        p.sendSystemMessage(msg("invite"));
        p.sendSystemMessage(msg(next(done).key()));
    }
    private static boolean live(ServerPlayer p){
        return p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.level().dimension()==Level.OVERWORLD&&p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator;
    }
    private static boolean original(ServerPlayer p){
        var l=p.serverLevel();
        return generated(l,RACK)&&l.getBlockState(RACK).is(Blocks.FLETCHING_TABLE)&&
                p.getUUID().equals(AbbeyClaim.get(l).owner());
    }
    private static boolean material(ServerLevel level,Target t,BlockPos at){
        return level.getBlockState(at).is(t==FAR?Blocks.RED_SANDSTONE:Blocks.STRIPPED_ACACIA_LOG);
    }
    private static void release(ArrowLooseEvent event){
        if(!(event.getEntity() instanceof ServerPlayer p))return;
        releases.remove(p);
        if(!lane(p.position())||!p.onGround()||p.isPassenger()||!live(p)||!event.hasAmmo()||
                !event.getBow().is(Items.BOW)||event.getCharge()<0||BowItem.getPowerForTime(event.getCharge())<.1f)return;
        int done=stage(p);
        if(next(done)!=null&&original(p))
            releases.put(p,new Shot(p.getUUID(),done,p.position(),p.serverLevel().getGameTime()));
    }
    private static void launched(EntityJoinLevelEvent event){
        if(event.loadedFromDisk()||!(event.getLevel() instanceof ServerLevel level)||
                !(event.getEntity() instanceof AbstractArrow a)||!(a.getOwner() instanceof ServerPlayer p))return;
        var shot=releases.remove(p);
        if(shot!=null&&p.level()==level&&shot.fired()==level.getGameTime()&&a.tickCount==0&&
                a.position().distanceToSqr(p.getEyePosition())<.25&&a.getDeltaMovement().x<0)
            airborne.put(a,shot);
    }
    private static void landed(ProjectileImpactEvent event){
        if(!(event.getProjectile() instanceof AbstractArrow a)||!(a.level() instanceof ServerLevel l))return;
        var shot=airborne.remove(a);
        if(shot==null||event.getImpactResult()!=ProjectileImpactEvent.ImpactResult.DEFAULT||
                !(event.getRayTraceResult() instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK||
                !(a.getOwner() instanceof ServerPlayer p)||p.level()!=l||!live(p))return;
        var pos=hit.getBlockPos();
        var target=at(pos);
        if(target==null||!original(p)||!material(l,target,pos))return;
        var result=impact(p.getPersistentData(),p.getUUID(),shot,target,l.getGameTime());
        switch(result){
            case HIT->{
                feedback.remove(p);
                p.sendSystemMessage(msg("hit",shot.stage()+1,msg(next(shot.stage()+1).key())));
            }
            case LEARN->{feedback.remove(p);p.sendSystemMessage(msg("learned"));}
            case WRONG->p.sendSystemMessage(msg("wrong"));
            case RANGE->p.sendSystemMessage(msg("short"));
            default->{}
        }
    }

    private static boolean loaded(ServerLevel l,Vec3 a,Vec3 b){
        return ChartSight.loaded((x,z)->l.getChunkSource().getChunkNow(x,z)!=null,a.x,a.z,b.x,b.z);
    }
    private static BlockHitResult clip(ServerPlayer p,Vec3 from,Vec3 to){
        return p.serverLevel().clip(new ClipContext(from,to,ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,p));
    }
    record Reading(int metres,int rise,BlockPos block){}
    /** Trace against the first solid or liquid surface before considering
     * living silhouettes. Never extend a hit box beyond its visible face. */
    static Reading read(ServerPlayer p){
        var level=p.serverLevel();
        var from=p.getEyePosition();
        var look=p.getLookAngle();
        Vec3 to=null;
        for(int length=64;length>=8;length-=8){
            var end=from.add(look.scale(length));
            if(loaded(level,from,end)){to=end;break;}
        }
        if(to==null)return null;
        var ray=clip(p,from,to);
        Vec3 point=ray.getLocation();
        BlockPos block=ray.getType()==HitResult.Type.BLOCK?ray.getBlockPos():null;
        boolean found=block!=null;
        for(var body:level.getEntitiesOfClass(LivingEntity.class,new AABB(from,point).inflate(.01),
                b->b!=p&&b.isAlive()&&!b.isSpectator()&&!b.isInvisibleTo(p)&&!b.isPassengerOfSameVehicle(p))){
            var hit=body.getBoundingBox().clip(from,point);
            if(hit.isPresent()&&from.distanceToSqr(hit.get())+.001<from.distanceToSqr(point)){
                point=hit.get();block=null;found=true;
            }
        }
        return !found?null:new Reading((int)round(point.subtract(from).horizontalDistance()),
                (int)round(point.y-from.y),block);
    }
    private record Notice(long at,int stage,int metres,int rise){}
    private static boolean due(ServerPlayer p,long now,int done,int distance,int rise){
        var prev=feedback.get(p);
        if(prev!=null&&prev.stage==done&&now>=prev.at&&
                now-prev.at<(prev.metres==distance&&prev.rise==rise?48:12))return false;
        feedback.put(p,new Notice(now,done,distance,rise));
        return true;
    }
    private static void view(TickEvent.PlayerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.player instanceof ServerPlayer p)||p.tickCount%6!=0||
                !p.getMainHandItem().is(Items.BOW)||!live(p))return;
        int done=stage(p);
        var l=p.serverLevel();
        long now=l.getGameTime();
        if(done==LEARNED){
            if(!p.isShiftKeyDown())return;
            var reading=read(p);
            if(reading!=null&&due(p,now,done,reading.metres,reading.rise))
                p.displayClientMessage(msg("measure",reading.metres,(reading.rise>0?"+":"")+reading.rise),true);
            return;
        }
        var t=next(done);
        if(t==null||!lane(p.position())||!original(p)||!material(l,t,t.block()))return;
        var eye=p.getEyePosition();
        var aim=t.face();
        if(aim.subtract(eye).normalize().dot(p.getLookAngle())<.7||!loaded(l,eye,aim))return;
        var hit=clip(p,eye,aim.add(-.06,0,0));
        if(hit.getType()!=HitResult.Type.BLOCK||!t.matches(hit.getBlockPos()))return;
        int distance=t.shown(eye);
        if(due(p,now,done,distance,0))p.displayClientMessage(msg("step",msg(t.key()),distance),true);
        if(p.tickCount%18==0)
            l.sendParticles(p,t==NEAR?GOLD:t==MIDDLE?CYAN:WHITE,true,aim.x+.04,aim.y,aim.z,5,.025,.16,.12,.01);
    }
}
