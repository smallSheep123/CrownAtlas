package cn.crownatlas;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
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
    }
    @Override public ResourceLocation getTextureLocation(RoadFighter mob){return SKIN[mob.slot()];}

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
