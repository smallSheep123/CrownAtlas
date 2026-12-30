package cn.crownatlas;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import static cn.crownatlas.OutfitParts.*;

/** A weathered swatch, a palm for pushing the needle and a bone case.
 * These belong to the traveller, never to the player's consignment. */
final class SailmakerGear {
    private final ModelPart hat,collar,palm,casework,sample,spread;
    private boolean active;
    SailmakerGear(ModelPart root){
        hat=root.getChild("head").getChild("felt");
        var torso=root.getChild("body");
        collar=torso.getChild("oilWool");
        casework=torso.getChild("needles");
        sample=torso.getChild("oldSail");
        spread=torso.getChild("seam");
        palm=root.getChild("right_arm").getChild("sailPalm");
    }
    private static void put(PartDefinition p,String name,CubeListBuilder shape){
        p.addOrReplaceChild(name,shape,PartPose.ZERO);
    }
    static void define(PartDefinition root){
        var crown=fabric(CAP).addBox(-4.31f,-8.6f,-4.32f,8.62f,2.22f,8.64f);
        dye(crown,CAP).addBox(-3.8f,-9.28f,-3.63f,7.6f,.72f,7.53f);
        dye(crown,EDGE).addBox(-4.55f,-7.14f,-4.62f,9.1f,.81f,9.23f);
        put(root.getChild("head"),"felt",crown);
        var body=root.getChild("body");
        var coat=fabric(COAT).addBox(-4.29f,-.21f,-2.34f,8.58f,2.81f,4.68f)
                .addBox(-4.27f,8.84f,-2.31f,8.54f,3.19f,4.62f);
        dye(coat,EDGE).addBox(-4.29f,11.7f,-2.39f,8.58f,.52f,4.78f);
        dye(coat,GILT).addBox(1.47f,.65f,-2.48f,.76f,.76f,.25f);
        put(body,"oilWool",coat);
        var kit=fabric(LINEN).addBox(-3.95f,7.5f,-3.19f,1.18f,4.36f,1.19f);
        dye(kit,HIDE).addBox(-4.1f,7.32f,-3.36f,1.48f,.88f,1.43f)
                .addBox(-4.1f,9.38f,-3.36f,1.48f,.55f,1.43f);
        put(body,"needles",kit);
        var leather=fabric(HIDE).addBox(-3.13f,6.53f,-2.17f,4.28f,2.38f,4.34f);
        dye(leather,GILT).addBox(-.78f,7.35f,-2.33f,1.75f,1.48f,.24f);
        dye(leather,DARK).addBox(-.53f,7.54f,-2.41f,1.18f,.7f,.14f);
        put(root.getChild("right_arm"),"sailPalm",leather);
        var roll=fabric(LINEN).addBox(.57f,5.65f,-5.4f,4.5f,2.75f,3.24f);
        dye(roll,EDGE).addBox(1.71f,5.51f,-5.53f,.87f,3.03f,3.52f);
        put(body,"oldSail",roll);
        var seam=fabric(LINEN).addBox(-3.85f,5.65f,-8.66f,7.67f,.94f,4.96f)
                .addBox(1.91f,5.06f,-8.68f,1.93f,.72f,5.01f);
        dye(seam,EDGE).addBox(-3.9f,5.5f,-7.8f,7.83f,.58f,.48f);
        put(body,"seam",seam);
    }
    void select(Wayfarer w,boolean yes,boolean rain){
        boolean jacket=yes&&w.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        hat.visible=yes&&!rain&&w.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        collar.visible=jacket&&!rain;
        palm.visible=casework.visible=jacket;
        active=yes&&w.isAlive()&&!w.isSwimming()&&w.getMainHandItem().isEmpty()&&w.getOffhandItem().isEmpty();
        spread.visible=active&&w.activity()==Wayfarer.Activity.WORK;
        sample.visible=active&&!spread.visible;
    }
    void move(WayfarerModel pose,Wayfarer w,float t){
        if(!active)return;
        float sway=Mth.sin(t*.127f);
        if(spread.visible){
            // Turn the seam towards the light; the other hand tests a stitch.
            float pinch=Mth.sin(t*.208f);
            pose.leftArm.setRotation(-1.03f+.05f*sway,.23f,-.045f);
            pose.rightArm.setRotation(-1.26f+.13f*pinch,-.34f-.107f*sway,.086f);
            pose.head.xRot=Mth.clamp(.39f+.049f*pinch,.28f,.48f);
            pose.head.yRot=.09f*sway;
            spread.y=.29f*sway;
        }else{
            pose.leftArm.setRotation(-.91f+.028f*sway,.22f,-.022f);
            sample.y=.07f*sway;
            if(w.activity()==Wayfarer.Activity.WALK)pose.rightArm.xRot*=.67f;
        }
    }
}
