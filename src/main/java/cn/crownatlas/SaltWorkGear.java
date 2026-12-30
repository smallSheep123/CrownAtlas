package cn.crownatlas;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;

/** The salt workers use the existing humanoid layer, crate and real paper item. */
final class SaltWorkGear extends OutfitParts<SaltWorkGear.Cut> {
    enum Cut { SALTER, FACTOR }
    private static final String KEY="coast";
    SaltWorkGear(ModelPart root){super(root,KEY,Cut.values());}

    private static void fit(PartDefinition root,Cut cut,int joint,CubeListBuilder cubes){
        fit(root,KEY,cut,joint,cubes);
    }
    static void define(PartDefinition root){
        // Low crown, flat straw brim and a sun-darkened leather back panel.
        // The crate starts in front of the hips. Leave the upper chest free.
        var hat=fabric(CAP).addBox(-4.23f,-8.78f,-4.19f,8.46f,2.64f,8.38f);
        dye(hat,EDGE).addBox(-4.32f,-7.31f,-4.28f,8.64f,.94f,8.56f);
        dye(hat,CAP).addBox(-5.36f,-6.49f,-5.01f,10.72f,.64f,10.02f);
        fit(root,Cut.SALTER,HEAD,hat);
        var bib=fabric(HIDE).addBox(-3.72f,.05f,1.96f,7.44f,8.42f,.65f)
                .addBox(-3.88f,9.7f,-2.48f,7.76f,6.86f,.6f);
        dye(bib,ROPE).addBox(-4.24f,9.12f,-2.57f,8.48f,1.14f,5.14f);
        dye(bib,WOOD).addBox(3.73f,8.2f,1.62f,.9f,5.83f,.83f);
        dye(bib,IRON).addBox(3.43f,13.25f,.83f,1.37f,2.04f,2.1f);
        fit(root,Cut.SALTER,BODY,bib);

        var braid=fabric(HAIR).addBox(-2.31f,-5.17f,3.64f,4.62f,3.93f,2.49f)
                .addBox(-4.24f,-5.07f,-2.56f,.56f,4.25f,1.58f)
                .addBox(3.68f,-5.07f,-2.56f,.56f,4.25f,1.58f);
        dye(braid,EDGE).addBox(-2.44f,-3.65f,4.07f,4.88f,.84f,2.17f);
        fit(root,Cut.FACTOR,HEAD,braid);
        var bodice=fabric(CAP).addBox(-4.14f,1.96f,-2.15f,8.28f,6.59f,4.3f);
        dye(bodice,ROPE).addBox(-4.27f,8.39f,-2.28f,8.54f,1.16f,4.56f);
        dye(bodice,COAT).addBox(-4.31f,9.47f,-2.34f,8.62f,3.18f,4.68f);
        dye(bodice,GILT).addBox(.12f,8.17f,-2.43f,1.28f,1.51f,.35f);
        fit(root,Cut.FACTOR,BODY,bodice);
        for(int j:new int[]{RIGHT,LEFT}){
            float x=j==RIGHT?-1:1;
            var shoulder=fabric(HIDE).addBox(x-2.32f,-2.29f,-2.33f,4.64f,2.52f,4.66f);
            dye(shoulder,LINEN).addBox(x-2.29f,2.19f,-2.24f,4.58f,2.55f,4.48f);
            fit(root,Cut.SALTER,j,shoulder);
            var cuff=fabric(LINEN).addBox(x-2.19f,1.02f,-2.23f,4.38f,2.56f,4.46f);
            fit(root,Cut.FACTOR,j,cuff);
            // Two folds attached to each leg swing independently. Keep the
            // inner edges just short of the middle seam on a standing pose.
            float start=j==RIGHT?-2.59f:-1.88f;
            var skirt=fabric(COAT).addBox(start,-.27f,-2.53f,4.47f,8.37f,.72f)
                    .addBox(start,-.27f,1.81f,4.47f,8.37f,.72f);
            dye(skirt,CAP).addBox(j==RIGHT?-2.54f:1.89f,-.23f,-1.96f,.65f,8.24f,3.92f);
            fit(root,Cut.FACTOR,j==RIGHT?RLEG:LLEG,skirt);
        }
    }
    void select(Wayfarer npc,SaltStreet.Job job,boolean rain){
        var cut=job==SaltStreet.PAN?Cut.SALTER:job==SaltStreet.CRANE?Cut.FACTOR:null;
        if(!change(cut))return;
        boolean shirt=!rain&&npc.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        boolean skirt=npc.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
        var row=kit[cut.ordinal()];
        for(int i=0;i<row.length;i++)if(row[i]!=null)row[i].visible=switch(i){
            case HEAD -> !rain&&npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
            case RLEG,LLEG -> skirt;
            default -> shirt;
        };
    }
    void move(WayfarerModel pose,Wayfarer npc,float age){
        if(last==null||!npc.isAlive()||npc.isSwimming())return;
        boolean work=npc.activity()==Wayfarer.Activity.WORK;
        boolean walking=npc.activity()==Wayfarer.Activity.WALK;
        if(!walking&&!work)return;
        float t=npc.actingFor(age),beat=t%98,weight=Mth.sin(t*.115f);
        float hold=work?Mth.clamp(Math.min((beat-8)/13,(75-beat)/19),0,1):0;
        if(last==Cut.SALTER){
            if(npc.hauling()){
                pose.leftLeg.xRot*=.7f;pose.rightLeg.xRot*=.7f;
                pose.body.xRot=-.046f;
            }else if(work){
                pose.body.xRot=.16f*hold;
                pose.rightArm.setRotation(-.14f-hold*(.88f+.27f*weight),-.19f*hold,.14f);
                pose.leftArm.setRotation(-.28f-.27f*hold,.14f*hold,-.11f);
                pose.head.xRot+=hold*.32f;
            }
        }else if(npc.getMainHandItem().is(Items.PAPER)){
            pose.rightArm.setRotation(-.51f-.69f*hold+.034f*weight,-.28f*hold,.19f);
            if(work){
                pose.leftArm.setRotation(-.14f-hold*(.77f+.31f*weight),.62f*hold,-.083f);
                pose.head.xRot+=hold*(.25f+.048f*weight);
                pose.head.yRot-=hold*.11f;
            }
        }
    }
}
