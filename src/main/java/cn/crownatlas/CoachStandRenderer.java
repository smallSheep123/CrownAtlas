package cn.crownatlas;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A hanging wheel and a lantern belong to a staffed stop. Draw after the
 * world, never in the clerk's portrait. No block, entity or light is placed. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class CoachStandRenderer {
    private CoachStandRenderer(){}
    private record Post(String id,BlockPos foot,AABB bounds,AABB search,CoachStand stand,Block ground){
        static Post of(CoachStand s){
            BlockPos p=new BlockPos(s.x(),s.y(),s.z());
            AABB box=new AABB(p).expandTowards(0,2,0);
            return new Post(Waystation.id(s.from(),s.to()),p,box,box.inflate(7,3,7),s,Surface.coachGround(s));
        }
        float rotation(){
            // The original north-road signs follow the gate. The west
            // road bends as it leaves the village, so use its local tangent.
            return switch(CoachMotion.direction(stand.from(),stand.to())){
                case Routes.N -> 180;
                case Routes.W,Routes.E -> -CoachMotion.station(stand.from(),stand.to()).yaw();
                default -> 0;
            };
        }
        boolean keeper(Wayfarer w){
            return w.isAlive()&&!w.isRemoved()&&!w.isInvisible()&&id.equals(w.identity())&&
                    search.intersects(w.getBoundingBox())&&!bounds.intersects(w.getBoundingBox());
        }
        boolean clear(ClientLevel world){
            var chunk=WetRoadClient.loaded(world,foot.getX(),foot.getZ());
            if(chunk==null||!chunk.getBlockState(foot.below()).is(ground))return false;
            return chunk.getBlockState(foot).isAir()&&chunk.getBlockState(foot.above()).isAir()&&
                    chunk.getBlockState(foot.above(2)).isAir();
        }
    }
    // Resolve the surveyed ground only once a world and player are present.
    private static final class Signs {
        static final List<Post> POSTS=CoachStand.ALL.stream().map(Post::of).toList();
    }
    private static final MultiBufferSource.BufferSource MODELS=MultiBufferSource.immediate(new BufferBuilder(65536));
    private static Post active;
    private static int actor;

    private static boolean attended(ClientLevel level){
        return active!=null&&level.getEntity(actor) instanceof Wayfarer w&&active.keeper(w);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        var level=mc.level;
        var p=mc.player;
        if(p==null||level==null){active=null;return;}
        if(attended(level)&&active.foot.closerToCenterThan(p.position(),60))return;
        active=null;
        if(p.tickCount%10!=0)return;
        for(var post:Signs.POSTS){
            if(!post.foot.closerToCenterThan(p.position(),60)||!post.clear(level))continue;
            // Only search a single local box while waiting for the clerk's
            // first tracking packet. Thereafter a single id lookup suffices.
            for(var w:level.getEntitiesOfClass(Wayfarer.class,post.search,post::keeper)){
                active=post;actor=w.getId();return;
            }
        }
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES||active==null||
                !event.getFrustum().isVisible(active.bounds))return;
        var world=Minecraft.getInstance().level;
        if(world==null||!attended(world)||!active.clear(world))return;
        var p=active.foot;
        var eye=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        pose.pushPose();
        try{
            pose.translate(p.getX()+.5-eye.x,p.getY()-eye.y,p.getZ()+.5-eye.z);
            float turn=active.rotation();
            if(turn!=0)pose.mulPose(Axis.YP.rotationDegrees(turn));
            var out=MODELS.getBuffer(WindshipRenderer.SHEET);
            int light=LevelRenderer.getLightColor(world,p.above());
            WindshipRenderer.draw(out,pose,light,CoachMesh.POST);
            WindshipRenderer.draw(out,pose,LightTexture.pack(14,LightTexture.sky(light)),CoachMesh.LAMP);
            pose.translate(-.09,2.11,0);
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pose.scale(.64f,.64f,.64f);
            WindshipRenderer.draw(out,pose,light,CoachMesh.BIG);
        }finally{pose.popPose();MODELS.endBatch();}
    }
}
