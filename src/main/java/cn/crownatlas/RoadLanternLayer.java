package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/** Client only. The lantern is drawn from the block atlas. It is never
 * equipped as an item and does not change the level's light map. */
final class RoadLanternLayer extends RenderLayer<Wayfarer,WayfarerModel> {
    private static final BlockState LAMP=Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true);
    private final BlockRenderDispatcher blocks;

    RoadLanternLayer(WayfarerRenderer parent,BlockRenderDispatcher blocks){
        super(parent);this.blocks=blocks;
    }
    static boolean carried(Wayfarer actor){
        boolean patrol=PierWatch.port(actor.identity())!=0;
        if(patrol){
            if(actor.activity()==Wayfarer.Activity.REST||
                    !PierWatch.duty(actor.level().getDayTime(),actor.level().isRaining()))return false;
        }else if(!LanternRoad.traveller(actor.identity())||!LanternRoad.dark(actor.level().getDayTime()))return false;
        if(!HighlandSky.KEY.equals(actor.level().dimensionType().effectsLocation())||
                actor.isInvisible()||!actor.isAlive()||actor.isSwimming()||actor.isInWaterOrBubble()||
                actor.isPassenger()||actor.hauling()||actor.getMainArm()!=HumanoidArm.RIGHT||
                !actor.getOffhandItem().isEmpty())return false;
        return switch(actor.activity()){
            case WALK,REST,SHELTER,IDLE,TALK -> true;
            case WORK -> patrol;
            default -> false;
        };
    }
    static void pose(WayfarerModel model,Wayfarer mob,float stride,float speed,float age){
        if(mob.activity()==Wayfarer.Activity.WORK&&PierWatch.port(mob.identity())!=0){
            // Compare the flame against the fixture overhead, then bring
            // the light down towards the iron mounting. The lamp hangs
            // vertically under the left grip through both movements.
            float t=mob.actingFor(age),up=PierWatch.lift(t),low=PierWatch.bend(t);
            model.leftArm.setRotation(-.98f-1.44f*up+.27f*low,-.22f,-.14f);
            model.rightArm.setRotation(-.25f-.38f*up-1.19f*low,-.18f,.13f);
            model.body.xRot=.22f*low;
            model.head.xRot=-.49f*up+.47f*low;
            model.head.zRot=-.055f*up;
            return;
        }
        boolean low=mob.activity()!=Wayfarer.Activity.WALK;
        model.leftArm.setRotation(LanternRoad.elbow(stride,speed,age,low),-.15f,-.13f);
    }
    @Override public void render(PoseStack pose,MultiBufferSource buffers,int light,Wayfarer actor,float stride,
                                 float speed,float partial,float age,float headYaw,float pitch){
        if(!carried(actor))return;
        var arm=getParentModel().leftArm;
        pose.pushPose();
        try{
            arm.translateAndRotate(pose);
            pose.translate(1f/16,8.9f/16,-.6f/16);
            // Invert ModelPart's ZYX rotations at the grip, not the elbow.
            pose.mulPose(Axis.XP.rotation(-arm.xRot));
            pose.mulPose(Axis.YP.rotation(-arm.yRot));
            pose.mulPose(Axis.ZP.rotation(-arm.zRot));
            pose.mulPose(Axis.XP.rotation((float)Math.PI+LanternRoad.sway(stride,speed,age)));
            pose.mulPose(Axis.YP.rotation(.38f));
            pose.scale(.86f,.86f,.86f);
            pose.translate(-.5,-.935,-.5);
            draw(blocks,pose,buffers,light);
        }finally{pose.popPose();}
    }
    static void draw(BlockRenderDispatcher blocks,PoseStack pose,MultiBufferSource buffers,int light){
        LanternGlow.grip(pose);
        blocks.renderSingleBlock(LAMP,pose,buffers,LightTexture.pack(15,LightTexture.sky(light)),
                OverlayTexture.NO_OVERLAY,ModelData.EMPTY,null);
    }
}
