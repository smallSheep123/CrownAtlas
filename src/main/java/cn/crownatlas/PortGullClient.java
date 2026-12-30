package cn.crownatlas;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.PortGulls.*;
import static java.lang.Math.*;

/** Client scenery only. No entities are spawned, tracked by the server or
 * ticked outside a daylight harbour. Observe ship packets via join/leave,
 * rather than enumerating mobs on the deck or searching the world. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class PortGullClient {
    private PortGullClient(){}
    private static final Set<Windship> ships=Collections.newSetFromMap(new WeakHashMap<>());
    private static final class Gull {
        final Bird bird;
        final Pose a=new Pose(),b=new Pose(),frame=new Pose();
        int since,span=1;
        boolean clear;
        Gull(int id,int port,int clock){
            bird=new Bird(id,port);bird.sample(b,clock);a.between(b,b,0);
        }
    }
    private static final Gull[] flock=new Gull[COUNT];
    private static ClientLevel world;
    private static HarbourPlan port;
    private static Windship vessel;
    private static int clock;
    private static boolean sight;
    private static double opacity,winged;
    @SubscribeEvent public static void join(EntityJoinLevelEvent e){
        if(e.getLevel().isClientSide&&e.getEntity() instanceof Windship s)ships.add(s);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e){
        if(e.getLevel().isClientSide&&e.getEntity() instanceof Windship s){
            ships.remove(s);if(vessel==s)vessel=null;
        }
    }
    private static void clear(){
        if(world==null)return;
        world=null;port=null;vessel=null;
        sight=false;opacity=0;
        java.util.Arrays.fill(flock,null);
    }
    static LevelChunk loaded(ClientLevel level,int x,int z){
        return level.getChunkSource().getChunk(x>>4,z>>4,ChunkStatus.FULL,false);
    }
    static int top(ClientLevel level,int x,int z){
        var chunk=loaded(level,x,z);
        return chunk==null?Integer.MAX_VALUE:chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
    }
    static boolean water(ClientLevel level,int x,int z){
        var c=loaded(level,x,z);
        return c!=null&&c.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15)==63
                &&c.getBlockState(new BlockPos(x,63,z)).is(Blocks.WATER);
    }
    private static HarbourPlan near(int x,int z){
        for(var h:HarbourPlan.ALL){
            int u=h.u(x,z),v=h.v(x,z);
            if(abs(u)<=76&&v>=126&&v<=279)return h;
        }
        return null;
    }
    private static boolean sightline(ClientLevel level,Vec3 eye,int u,int v){
        int x=port.x(u,v),z=port.z(u,v);
        if(!water(level,x,z))return false;
        double dx=x+.5-eye.x,dz=z+.5-eye.z;
        int steps=(int)ceil(1.35*max(abs(dx),abs(dz)));
        if(steps>40)return false;
        for(int k=1;k<steps;k++){
            double s=k/(double)steps;
            int px=(int)floor(eye.x+s*dx),pz=(int)floor(eye.z+s*dz);
            int y=top(level,px,pz);
            if(y>63&&y+1>eye.y+s*(64-eye.y))return false;
        }
        return true;
    }
    private static boolean canSeeWater(ClientLevel level,Vec3 eye,int u,int v){
        if(top(level,(int)floor(eye.x),(int)floor(eye.z))>=eye.y)return false;
        // A maximum of three short lines to known clear water, twice per second.
        // Sight the water beyond the lip of the wharf. A ray to the first
        // wet block ends below the decking and hides the whole harbour.
        int x=min(10,max(-10,u)),z=min(231,max(185,v));
        return sightline(level,eye,x,z)||sightline(level,eye,x,z+10)||
                sightline(level,eye,x<0?x+7:x-7,z-5);
    }
    private static boolean free(ClientLevel level,Gull gull){
        Pose pose=gull.b;
        int x=(int)floor(port.x+.5+port.ux*pose.u+port.vx*pose.v);
        int z=(int)floor(port.z+.5+port.uz*pose.u+port.vz*pose.v);
        if(gull.bird.perched()){
            var c=loaded(level,x,z);
            return c!=null&&top(level,x,z)==66&&c.getBlockState(new BlockPos(x,66,z))
                    .is(Blocks.STRIPPED_DARK_OAK_LOG);
        }
        if(pose.y<=64.8)return water(level,x,z);
        return top(level,x,z)<pose.y-.8;
    }
    static Windship observe(ClientLevel level,double x,double z,double radius){
        Windship found=null;
        double nearest=radius*radius;
        for(var s:ships){
            if(s==null||s.level()!=level||s.isRemoved())continue;
            double d=s.distanceToSqr(x,67,z);
            if(d<nearest){found=s;nearest=d;}
        }
        return found;
    }
    private static void reset(){
        clear();CoastGullClient.clear();
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        var level=mc.level;
        if(level!=world)clear();
        if(level==null||mc.player==null||!HighlandSky.KEY.equals(level.dimensionType().effectsLocation())){
            reset();return;
        }
        if(mc.isPaused())return;
        var camera=mc.gameRenderer.getMainCamera();
        if(!camera.isInitialized()||camera.getEntity()==null||camera.getEntity().level()!=level||
                camera.getFluidInCamera()!=FogType.NONE){reset();return;}
        Vec3 eye=camera.getPosition();
        if(eye.y<64||eye.y>102){reset();return;}
        clock++;
        CoastGullClient.tick(level,eye,clock,opacity>0);
        if(world==null&&clock%10!=0)return;
        float thunder=level.getThunderLevel(1);
        double ordinary=light(level.getDayTime(),level.getRainLevel(1),thunder);
        // One adult shelters on the west post. Rain alone keeps the old
        // empty-quay behaviour. A bird already out completes its approach.
        double day=max(ordinary,light(level.getDayTime(),0,0)*smooth(thunder/.38)*.82);
        if(day<=0){clear();return;}
        winged=ordinary/day;
        var pos=camera.getBlockPosition();
        var h=near(pos.getX(),pos.getZ());
        if(h==null){clear();return;}
        boolean fresh=port!=h;
        if(fresh){
            clear();world=level;port=h;
            for(int i=0;i<COUNT;i++)flock[i]=new Gull(i,h.id,clock);
        }
        int u=h.u(pos.getX(),pos.getZ()),v=h.v(pos.getX(),pos.getZ());
        if(fresh||clock%10==0){
            sight=!CoastGulls.outer(h,v)&&canSeeWater(level,eye,u,v);
            vessel=observe(level,h.x(-12,200)+.5,h.z(-12,200)+.5,53);
        }
        opacity+=max(-.095,min(.065,(sight?day:0)-opacity));
        if(opacity<=0)return;
        boolean cast=vessel!=null&&!vessel.mooring()&&!vessel.drill();
        for(var gull:flock){
            Pose p=gull.b;
            double x=h.x+.5+h.ux*p.u+h.vx*p.v,z=h.z+.5+h.uz*p.u+h.vz*p.v;
            double d=eye.distanceToSqr(x,p.y+.23,z);
            boolean alarm=cast&&vessel.distanceToSqr(x,p.y,z)<31*31;
            gull.bird.step(alarm,d<2.45*2.45,thunder>.06f);
            if(!fresh&&++gull.since<gull.span)continue;
            gull.a.between(gull.b,gull.b,0);
            gull.bird.sample(gull.b,clock);
            gull.span=stride(d);gull.since=0;
            gull.clear=d<(RANGE+2)*(RANGE+2)&&free(level,gull);
        }
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES||
                e.getCamera().getFluidInCamera()!=FogType.NONE)return;
        if(port==null||opacity<=0){CoastGullClient.draw(e);return;}
        var mc=Minecraft.getInstance();
        if(world!=mc.level||mc.player==null||vessel!=null&&(vessel.alert()!=0||vessel.hook()!=0||vessel.drill()))return;
        boolean guard=mc.player.isUsingItem()||mc.player.swinging||vessel!=null&&!vessel.mooring();
        Vec3 eye=e.getCamera().getPosition();
        var look=e.getCamera().getLookVector();
        var h=port;
        boolean rendered=false;
        float light=.15f+.85f*world.getSkyDarken(e.getPartialTick());
        for(var gull:flock){
            if(!gull.clear)continue;
            Pose p=gull.frame;
            p.between(gull.a,gull.b,min(1,(gull.since+e.getPartialTick())/gull.span));
            double x=h.x+.5+h.ux*p.u+h.vx*p.v,z=h.z+.5+h.uz*p.u+h.vz*p.v;
            double dx=x-eye.x,dy=p.y-eye.y,dz=z-eye.z;
            double forward=look.x()*dx+look.y()*dy+look.z()*dz;
            if(forward< -1)continue;
            double distance=sqrt(dx*dx+dy*dy+dz*dz);
            double alpha=opacity*proximity(distance)*(gull.bird.id==WEST?1:winged);
            if(guard)alpha*=CoastGulls.guard(distance,forward);
            if(alpha<.025||loaded(world,(int)floor(x),(int)floor(z))==null)continue;
            if(vessel!=null){
                var f=vessel.frame();
                if(inSails(f.u(x,z),f.v(x,z),p.y))continue;
            }
            double du=sin(p.yaw),dv=cos(p.yaw);
            double yaw=atan2(h.ux*du+h.vx*dv,h.uz*du+h.vz*dv);
            PortGullModel.draw(e.getPoseStack(),dx,dy,dz,yaw,p,(h.id&1)==0?1:-1,
                    light,alpha,distance,gull.bird.id);
            rendered=true;
        }
        if(rendered)PortGullModel.flush();
    }
}
