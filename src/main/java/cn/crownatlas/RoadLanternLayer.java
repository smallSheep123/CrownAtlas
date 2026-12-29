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
        if(!LanternRoad.traveller(actor.identity())||!LanternRoad.dark(actor.level().getDayTime())||
                !HighlandSky.KEY.equals(actor.level().dimensionType().effectsLocation())||
                actor.isInvisible()||!actor.isAlive()||actor.isSwimming()||actor.isInWaterOrBubble()||
                actor.isPassenger()||actor.hauling()||actor.getMainArm()!=HumanoidArm.RIGHT||
                !actor.getOffhandItem().isEmpty())return false;
        return switch(actor.activity()){
            case WALK,REST,SHELTER,IDLE,TALK -> true;
            default -> false;
        };
    }
    static void pose(WayfarerModel model,Wayfarer mob,float stride,float speed,float age){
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
            blocks.renderSingleBlock(LAMP,pose,buffers,LightTexture.pack(15,LightTexture.sky(light)),
                    OverlayTexture.NO_OVERLAY,ModelData.EMPTY,null);
        }finally{pose.popPose();}
    }
}
