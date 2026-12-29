package cn.crownatlas;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import static cn.crownatlas.OutfitParts.*;

/** Mabel's mould case is a piece of her costume, never a hold cargo slot. */
final class ChandlerGear {
    private final ModelPart scarf,collar,apron,casework,cloth,hem,skirtR,skirtL,sleeveR,sleeveL;
    private boolean active;
    ChandlerGear(ModelPart root){
        var body=root.getChild("body");
        scarf=root.getChild("head").getChild("mouldScarf");
        collar=body.getChild("mouldCape");
        apron=body.getChild("mouldApron");
        casework=body.getChild("mouldBox");
        cloth=body.getChild("mouldCover");
        hem=body.getChild("mouldHem");
        skirtR=root.getChild("right_leg").getChild("mouldSkirt");
        skirtL=root.getChild("left_leg").getChild("mouldSkirt");
        sleeveR=root.getChild("right_arm").getChild("mouldCuff");
        sleeveL=root.getChild("left_arm").getChild("mouldCuff");
    }
    private static void add(PartDefinition p,String id,CubeListBuilder shape){
        p.addOrReplaceChild(id,shape,PartPose.ZERO);
    }
    static void define(PartDefinition root){
        var head=fabric(CAP).addBox(-4.27f,-8.38f,-4.12f,8.54f,1.93f,8.44f)
                .addBox(-4.22f,-6.65f,1.98f,8.44f,4.36f,2.48f);
        dye(head,HAIR).addBox(-1.93f,-3.61f,4.06f,3.86f,3.04f,2.08f);
        add(root.getChild("head"),"mouldScarf",head);
        var body=root.getChild("body");
        var top=fabric(COAT).addBox(-4.42f,-.26f,-2.36f,8.84f,2.19f,4.72f)
                .addBox(-4.37f,.67f,2.18f,8.74f,5.87f,1.12f);
        dye(top,DARK).addBox(2.82f,8.26f,1.28f,1.79f,3.12f,1.74f);
        add(body,"mouldCape",top);
        body.addOrReplaceChild("mouldHem",fabric(COAT).addBox(-4.28f,-.36f,.02f,8.56f,5.81f,.94f),
                PartPose.offset(0,6.43f,2.38f));
        add(body,"mouldApron",fabric(LINEN).addBox(-3.51f,3.19f,-2.24f,7.02f,9.21f,.44f));
        // The arm bones pass alongside the case, allowing the head to turn.
        var box=fabric(HIDE).addBox(-3.5f,6.12f,-7.5f,7,3.88f,4);
        dye(box,IRON).addBox(-3.58f,5,-7.6f,7.16f,1.21f,4.2f);
        dye(box,ROPE).addBox(-2.41f,4.89f,-7.75f,.69f,5.19f,4.49f)
                .addBox(1.72f,4.89f,-7.75f,.69f,5.19f,4.49f)
                .addBox(-3.62f,7.02f,-7.81f,7.24f,.64f,4.58f)
                .addBox(1.47f,6.81f,-8.19f,1.17f,1.07f,.59f);
        add(body,"mouldBox",box);
        add(body,"mouldCover",fabric(COAT).addBox(-3.71f,4.03f,-7.96f,7.42f,2.89f,5.75f));
        for(boolean left:new boolean[]{true,false}){
            var skirt=fabric(EDGE).addBox(left?-1.99f:-2.41f,-.04f,-2.23f,4.4f,8.7f,4.46f);
            dye(skirt,LINEN).addBox(left?-1.99f:-1.51f,.07f,-2.39f,3.5f,6.19f,.28f);
            add(root.getChild(left?"left_leg":"right_leg"),"mouldSkirt",skirt);
            add(root.getChild(left?"left_arm":"right_arm"),"mouldCuff",
                    fabric(COAT).addBox(left?-1.13f:-3.13f,4.49f,-2.16f,4.26f,2.96f,4.32f));
        }
    }
    void select(Wayfarer npc,boolean matches,boolean rain){
        active=matches&&npc.isAlive()&&!npc.isSwimming()&&npc.getMainHandItem().isEmpty()&&npc.getOffhandItem().isEmpty();
        boolean coat=matches&&npc.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        scarf.visible=matches&&!rain&&npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        collar.visible=apron.visible=hem.visible=coat&&!rain;
        sleeveR.visible=sleeveL.visible=coat;
        skirtR.visible=skirtL.visible=matches&&npc.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
        casework.visible=active;
        cloth.visible=active&&rain&&coat;
    }
    void move(WayfarerModel pose,Wayfarer npc,float age){
        if(!active)return;
        float wave=Mth.sin(age*.121f);
        boolean walking=npc.activity()==Wayfarer.Activity.WALK;
        float bob=walking?.19f*Mth.sin(age*.36f):.083f*wave;
        pose.rightArm.setRotation(-.96f+.076f*bob,-.077f,.008f);
        pose.leftArm.setRotation(-.96f+.076f*bob,.077f,-.008f);
        pose.head.xRot=Math.min(.435f,pose.head.xRot);
        cloth.y=casework.y=bob;
        hem.xRot=.077f+.028f*wave+(walking?.036f:0);
        if(!walking)pose.body.yRot+=.016f*wave;
    }
}
