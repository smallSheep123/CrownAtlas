package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;

/** Full player UVs, both clothing layers and articulated vanilla armour.
 * The off hand rises only for an actual use of the equipped shield. */
final class RoadFighterRenderer extends HumanoidMobRenderer<RoadFighter,RoadFighterRenderer.Body> {
    private static final ResourceLocation[] SKIN=new ResourceLocation[6];
    static {
        for(int n=0;n<6;n++)SKIN[n]=ResourceLocation.fromNamespaceAndPath("crownatlas",
                "textures/entity/road_"+(n<3?"militia":"raider")+n%3+".png");
    }
    RoadFighterRenderer(EntityRendererProvider.Context context){
        super(context,new Body(context.bakeLayer(ModelLayers.PLAYER)),.5f);
        addLayer(new HumanoidArmorLayer<>(this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),context.getModelManager()));
        addLayer(new ArmCloth(this));
    }
    @Override public ResourceLocation getTextureLocation(RoadFighter mob){return SKIN[mob.slot()];}

    /** Dyed wool over the sleeve or the actual pauldron. Friendlies also
     * have a cream edge so that recognition need not depend on hue. */
    private static final class ArmCloth extends RenderLayer<RoadFighter,Body>{
        private static final ResourceLocation WOOL=ResourceLocation.fromNamespaceAndPath("minecraft","textures/block/white_wool.png");
        private final ModelPart cloth,edge;
        ArmCloth(RoadFighterRenderer parent){
            super(parent);
            var mesh=new MeshDefinition();
            mesh.getRoot().addOrReplaceChild("cloth",CubeListBuilder.create().texOffs(0,0)
                    .addBox(-2,1.0f,-2,4,2.25f,4,new CubeDeformation(.39f,0,.39f)),PartPose.ZERO);
            mesh.getRoot().addOrReplaceChild("edge",CubeListBuilder.create().texOffs(0,8)
                    .addBox(-2,3.25f,-2,4,.75f,4,new CubeDeformation(.4f,0,.4f)),PartPose.ZERO);
            var root=LayerDefinition.create(mesh,16,16).bakeRoot();
            cloth=root.getChild("cloth");edge=root.getChild("edge");
        }
        @Override public void render(PoseStack stack,MultiBufferSource source,int light,RoadFighter mob,
                                float swing,float amount,float partial,float age,float yaw,float pitch){
            if(mob.isInvisible())return;
            boolean foe=mob.raider();
            var wool=source.getBuffer(RenderType.entityCutoutNoCull(WOOL));
            boolean plate=!mob.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty();
            for(int side=-1;side<=1;side+=2){
                stack.pushPose();
                (side<0?getParentModel().rightArm:getParentModel().leftArm).translateAndRotate(stack);
                stack.translate(side/16f,0,0);
                if(plate)stack.scale(1.29f,1,1.29f);
                cloth.render(stack,wool,light,OverlayTexture.NO_OVERLAY,foe?.79f:.06f,foe?.12f:.69f,foe?.07f:.68f,1);
                if(!foe)edge.render(stack,wool,light,OverlayTexture.NO_OVERLAY,1,.91f,.64f,1);
                stack.popPose();
            }
        }
    }

    static final class Body extends PlayerModel<RoadFighter> {
        Body(ModelPart root){super(root,false);}
        @Override public void setupAnim(RoadFighter mob,float swing,float weight,float age,float headYaw,float pitch){
            boolean drawing=mob.isUsingItem()&&mob.getMainHandItem().is(Items.BOW);
            rightArmPose=drawing?ArmPose.BOW_AND_ARROW:mob.getMainHandItem().isEmpty()?ArmPose.EMPTY:ArmPose.ITEM;
            leftArmPose=mob.getOffhandItem().isEmpty()?ArmPose.EMPTY:mob.isUsingItem()?ArmPose.BLOCK:ArmPose.ITEM;
            super.setupAnim(mob,swing,weight,age,headYaw,pitch);
            float t=mob.ageInPose(age);
            if(mob.retreating()){
                body.xRot=.16f;
                rightArm.xRot+=.36f;
                leftArm.xRot+=.16f;
            }else switch(mob.pose()){
                case WINDUP -> {
                    float raise=Mth.clamp(t/6,0,1);
                    raise=raise*raise*(3-2*raise);
                    rightArm.xRot=Mth.lerp(raise,rightArm.xRot,-2.56f);
                    rightArm.zRot=Mth.lerp(raise,rightArm.zRot,.44f);
                    rightArm.yRot=Mth.lerp(raise,rightArm.yRot,-.22f);
                    body.yRot=-.19f*raise;
                    leftArm.xRot-=.32f*raise;
                }
                case GUARD -> {
                    body.yRot=.16f;
                    rightArm.xRot-=.33f;
                    rightArm.zRot+=.16f;
                }
                case RECOVERY -> {
                    // Retain the actual swing, then let the blade drop.
                    float rest=Mth.clamp(1-t/13,0,1);
                    body.xRot+=.19f*rest;
                    if(!mob.swinging)rightArm.xRot+=.46f*rest;
                }
                default -> {}
            }
            rightSleeve.copyFrom(rightArm);leftSleeve.copyFrom(leftArm);jacket.copyFrom(body);
        }
    }
}
