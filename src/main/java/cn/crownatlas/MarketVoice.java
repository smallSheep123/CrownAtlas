package cn.crownatlas;

import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static cn.crownatlas.MarketLife.Job.*;
import static cn.crownatlas.Wayfarer.Activity.WORK;
import static net.minecraft.world.level.block.Blocks.*;

/** Local, one-shot foley. Work cycles start with the same synced activity
 * as RedWorkGear. Never run from a draw call or walk the entity list. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class MarketVoice {
    private MarketVoice(){}

    private record Bench(MarketLife.Job job,Wayfarer.Role role,BlockPos feet,Direction facing,BlockPos tool){}
    private static final Bench[] counters=counters();
    private static Bench[] counters(){
        var result=new Bench[MarketLife.Job.values().length];
        for(var route:MarketLife.workers()){
            var j=MarketLife.job(route.id());
            if(j.beat()==0)continue;
            var stop=route.stops()[route.outward()];
            var feet=new BlockPos(stop.x(),stop.y(),stop.z());
            var facing=Direction.fromYRot(stop.facing());
            result[j.ordinal()]=new Bench(j,route.role(),feet,facing,feet.relative(facing));
        }
        return result;
    }

    // One impact at the end of the 23..27 downstroke. Other gestures
    // repeat more often than they sound. Allow for the clip's own attack.
    static boolean beat(MarketLife.Job job,int t){
        if(t<0)return false;
        return switch(job){
            case SMITH -> t%job.beat()==27;
            case TAILOR -> stroke(t,.32,Math.PI/2,3,2);
            case FLETCHER -> stroke(t,.21,Math.PI*1.5,2,0);
            case SCRIBE -> stroke(t,.12,Math.PI/2,1,6);
            default -> false;
        };
    }
    private static boolean stroke(int tick,double rate,double first,int skip,int lead){
        // Ignore the initial part of the motion, while turning to the desk.
        if(tick<14)return false;
        double phase=(tick+lead)*rate-first;
        int turn=(int)Math.round(phase/(2*Math.PI));
        return turn%skip==0&&Math.round((turn*2*Math.PI+first)/rate)-lead==tick;
    }
    static float gain(MarketLife.Job j,double d2){
        int radius=switch(j){case SMITH -> 13;case FLETCHER -> 9;default -> 7;};
        float volume=switch(j){case SMITH -> .13f;case TAILOR -> .30f;case FLETCHER -> .165f;case SCRIBE -> .095f;default -> 0;};
        return d2<radius*radius?volume*(float)(1-d2/(radius*radius)):0;
    }

    record Hit(int actor,MarketLife.Job job,int age,int height,float volume){}
    private static WeakReference<ClientLevel> world=new WeakReference<>(null);
    private static int smith=-1,cooldown;
    private static boolean lifted;
    private static Hit latest;
    private static SimpleSoundInstance playing;
    private static final RandomSource local=RandomSource.create();

    static Hit last(){return latest;}
    static SimpleSoundInstance current(){return playing;}
    static boolean raised(Wayfarer mob){
        return lifted&&mob.getId()==smith&&mob.level()==world.get()&&mob.activity()==WORK;
    }
    private static boolean quiet(Minecraft mc,ClientLevel level){
        return mc.player==null||mc.screen!=null||mc.isPaused()||mc.getCameraEntity()!=mc.player||
                !mc.player.isAlive()||mc.player.isUnderWater()||level.isRaining()||
                !HighlandSky.KEY.equals(level.dimensionType().effectsLocation());
    }
    private static boolean onSite(Wayfarer mob,Bench b){
        return mob.isAlive()&&!mob.isRemoved()&&!mob.isInWaterOrBubble()&&mob.role()==b.role&&
                b.job.id.equals(mob.identity())&&mob.activity()==WORK&&b.feet.equals(mob.blockPosition())&&
                Math.abs(Mth.wrapDegrees(mob.getYRot()-b.facing.toYRot()))<=20&&
                mob.getMainHandItem().is(b.job.prop(WORK));
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        var mc=Minecraft.getInstance();
        var level=mc.level;
        if(world.get()!=level){
            stop(mc);world=new WeakReference<>(level);
            smith=-1;lifted=false;latest=null;cooldown=0;
        }
        if(event.phase==TickEvent.Phase.START){
            if(cooldown>0)cooldown--;
            return;
        }
        if(playing==null)return;
        var b=counters[latest.job.ordinal()];
        if(cooldown==0||level==null||quiet(mc,level)||
                !(level.getEntity(latest.actor) instanceof Wayfarer mob)||!onSite(mob,b)||
                gain(b.job,mc.player.getEyePosition().distanceToSqr(playing.getX(),playing.getY(),playing.getZ()))==0||
                height(level,b)!=latest.height)stop(mc);
    }
    private static void stop(Minecraft mc){
        if(playing!=null)mc.getSoundManager().stop(playing);
        playing=null;
    }
    // Only inspect a known, fully received column. The old forge has the
    // anvil one block higher. An unloaded or changed bench stays silent.
    private static int height(ClientLevel level,Bench b){
        var p=b.tool;
        var c=level.getChunkSource().getChunk(p.getX()>>4,p.getZ()>>4,ChunkStatus.FULL,false);
        if(c==null)return -1;
        var base=c.getBlockState(p);
        boolean high=b.job==SMITH&&base.is(STRIPPED_DARK_OAK_LOG)&&c.getBlockState(p.above()).is(BlockTags.ANVIL);
        boolean valid=switch(b.job){
            case SMITH -> high||base.is(BlockTags.ANVIL);
            case TAILOR -> base.is(LOOM);
            case FLETCHER -> base.is(FLETCHING_TABLE);
            case SCRIBE -> base.is(CARTOGRAPHY_TABLE);
            default -> false;
        };
        int offset=high?2:1;
        return valid&&c.getBlockState(p.above(offset)).isAir()?offset:-1;
    }
    private static boolean clear(ClientLevel level,Vec3 eye,Vec3 source){
        int x0=Mth.floor(Math.min(eye.x,source.x))>>4,x1=Mth.floor(Math.max(eye.x,source.x))>>4;
        int z0=Mth.floor(Math.min(eye.z,source.z))>>4,z1=Mth.floor(Math.max(eye.z,source.z))>>4;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)
            if(level.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false)==null)return false;
        return level.clip(new ClipContext(eye,source,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY,Minecraft.getInstance().player)).getType()==HitResult.Type.MISS;
    }
    @SubscribeEvent public static void work(LivingEvent.LivingTickEvent event){
        if(!(event.getEntity() instanceof Wayfarer mob)||!(mob.level() instanceof ClientLevel level)||
                level!=world.get()||mob.activity()!=WORK)return;
        var job=MarketLife.job(mob.identity());
        if(job==null)return;
        var b=counters[job.ordinal()];
        if(b==null||!b.feet.equals(mob.blockPosition()))return;
        int t=(int)mob.actingFor(mob.tickCount);
        boolean strike=beat(job,t);
        int h=-1;
        if(job==SMITH&&(smith!=mob.getId()||strike||t%10==0)){
            smith=mob.getId();h=height(level,b);lifted=h==2;
        }
        if(!strike||cooldown>0||!onSite(mob,b))return;
        var mc=Minecraft.getInstance();
        if(quiet(mc,level))return;
        var eye=mc.player.getEyePosition();
        if(eye.distanceToSqr(mob.position())>16*16)return;
        if(job!=SMITH)h=height(level,b);
        if(h<0)return;
        var point=Vec3.atBottomCenterOf(b.tool).add(-.24*b.facing.getStepX(),h+.055,-.24*b.facing.getStepZ());
        float volume=gain(job,eye.distanceToSqr(point));
        if(volume<=0||!clear(level,eye,point))return;
        SoundEvent sound=switch(job){
            // ANVIL_HIT is a stone step and ANVIL_USE already contains three blows.
            case SMITH -> SoundEvents.ANVIL_LAND;
            case TAILOR -> SoundEvents.SHEEP_SHEAR;
            case FLETCHER -> SoundEvents.VILLAGER_WORK_FLETCHER;
            case SCRIBE -> SoundEvents.BOOK_PAGE_TURN;
            default -> throw new IllegalStateException();
        };
        stop(mc);
        float pitch=(job==SMITH?1.31f:1.04f)+local.nextFloat()*.08f;
        playing=new SimpleSoundInstance(sound,SoundSource.AMBIENT,volume,pitch,local,point.x,point.y,point.z);
        mc.getSoundManager().play(playing);
        latest=new Hit(mob.getId(),job,t,h,volume);cooldown=26;
        if(job==SMITH&&t/job.beat()%2==0&&eye.distanceToSqr(point)<8*8)
            level.addParticle(ParticleTypes.SMALL_FLAME,point.x,point.y,point.z,.016,.024,-.007);
    }
}
