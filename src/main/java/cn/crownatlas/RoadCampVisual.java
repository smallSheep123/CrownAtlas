package cn.crownatlas;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** A low bivouac just south of the ford road. Use the player's block models
 * on the surveyed patch, never write to a chunk, reserve a plot or add a
 * fake wall/container. The tracked fighters supply the signal, even before
 * an order is signed. A cold fire remains when the last one dies. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class RoadCampVisual {
    private RoadCampVisual(){}
    static final BlockPos FIRE=new BlockPos(96,85,12);
    private static final AABB SITE=new AABB(93,85,9,100,87,16);
    private static final AABB WATCH=SITE.inflate(35,12,35);
    private static final BlockState WARM=CAMPFIRE.defaultBlockState(),COLD=WARM.setValue(LIT,false);
    private static final BlockState WOOD=SPRUCE_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X);
    private static final MultiBufferSource.BufferSource MODELS=MultiBufferSource.immediate(new BufferBuilder(16384));
    private static boolean ready,lit;

    private static boolean suitable(ClientLevel level,BlockPos at){
        var chunk=WetRoadClient.loaded(level,at.getX(),at.getZ());
        if(chunk==null)return false;
        var soil=chunk.getBlockState(at.below());
        return (soil.is(BlockTags.DIRT)||soil.is(PACKED_MUD)||soil.is(GRAVEL))&&
                chunk.getBlockState(at).isAir()&&chunk.getBlockState(at.above()).isAir()&&level.canSeeSky(at);
    }
    private static boolean local(Minecraft mc){
        var world=mc.level;
        var server=mc.getSingleplayerServer();
        return world!=null&&mc.player!=null&&world.dimension()==Level.OVERWORLD&&
                HighlandSky.KEY.equals(world.dimensionType().effectsLocation())&&
                mc.isLocalServer()&&server!=null&&!server.isPublished()&&
                mc.player.distanceToSqr(96.5,85,12.5)<76*76;
    }
    static boolean burning(){return ready&&lit;}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        if(!local(mc)){ready=lit=false;return;}
        if(mc.isPaused())return;
        var level=mc.level;
        ready=suitable(level,FIRE);
        lit=ready&&!level.getEntitiesOfClass(RoadFighter.class,WATCH,f->f.isAlive()&&f.raider()).isEmpty();
        if(lit&&level.getGameTime()%6==0){
            // Respect the client's particle budget and distance setting.
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,96.5,85.53,12.5,0,.071,0);
        }
    }
    private static void piece(Minecraft mc,PoseStack pose,BlockState block,int light,
                              double x,double y,double z,float w,float h,float d){
        pose.pushPose();
        try{
            pose.translate(x,y,z);
            pose.scale(w,h,d);
            mc.getBlockRenderer().renderSingleBlock(block,pose,MODELS,light,OverlayTexture.NO_OVERLAY,ModelData.EMPTY,null);
        }finally{pose.popPose();}
    }
    private static int light(ClientLevel world,BlockPos pos,int fire){
        int packed=LevelRenderer.getLightColor(world,pos);
        return LightTexture.pack(lit?Math.max(LightTexture.block(packed),fire):LightTexture.block(packed),
                LightTexture.sky(packed));
    }
    private static void bedroll(Minecraft mc,PoseStack pose,int dx,int dz,BlockState blanket){
        var at=FIRE.offset(dx,0,dz);
        if(!suitable(mc.level,at)||!suitable(mc.level,at.south()))return;
        int light=light(mc.level,at,9);
        piece(mc,pose,blanket,light,dx+.06,0,dz,.88f,1.2f,1);
        piece(mc,pose,blanket,light,dx+.06,0,dz+1,.88f,1.2f,1);
        piece(mc,pose,BROWN_WOOL.defaultBlockState(),light,dx+.09,.075,dz+.06,.82f,.18f,.31f);
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent event){
        if(!ready||event.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES||
                !event.getFrustum().isVisible(SITE))return;
        var mc=Minecraft.getInstance();
        if(!local(mc)||!suitable(mc.level,FIRE))return;
        Vec3 eye=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        pose.pushPose();
        try{
            pose.translate(96-eye.x,85-eye.y,12-eye.z);
            piece(mc,pose,lit?WARM:COLD,light(mc.level,FIRE,15),0,0,0,1,1,1);
            bedroll(mc,pose,-2,0,RED_CARPET.defaultBlockState());
            bedroll(mc,pose,1,-2,GRAY_CARPET.defaultBlockState());
            bedroll(mc,pose,1,2,BROWN_CARPET.defaultBlockState());
            var wood=FIRE.east(2);
            if(suitable(mc.level,wood)){
                int light=light(mc.level,wood,9);
                piece(mc,pose,WOOD,light,2.04,0,.12,.9f,.19f,.19f);
                piece(mc,pose,WOOD,light,2.12,0,.32,.82f,.19f,.19f);
                piece(mc,pose,WOOD,light,2.09,.19,.22,.86f,.19f,.19f);
            }
        }finally{pose.popPose();MODELS.endBatch();}
    }
}
