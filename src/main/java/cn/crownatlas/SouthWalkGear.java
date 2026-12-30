package cn.crownatlas;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import static cn.crownatlas.FootTraffic.Purpose.*;

/** Five errand outfits. Only an actor's own joints are visible. */
final class SouthWalkGear extends OutfitParts<FootTraffic.Purpose> {
    private static final String KEY="south";
    private final ModelPart pail,water;
    SouthWalkGear(ModelPart root){
        super(root,KEY,FootTraffic.Purpose.values());
        pail=root.getChild("right_arm").getChild("pail");
        water=pail.getChild("water");
    }

    private static void fit(PartDefinition root,FootTraffic.Purpose job,int joint,CubeListBuilder cubes){
        fit(root,KEY,job,joint,cubes);
    }
    static void define(PartDefinition root){
        var cap=fabric(CAP).addBox(-4.32f,-8.81f,-4.27f,8.64f,2.23f,8.55f)
                .addBox(-4.32f,-6.76f,-5.39f,8.64f,.54f,1.41f);
        dye(cap,HIDE).addBox(4.12f,-7.52f,-1.8f,.56f,.91f,1.3f);
        dye(cap,LINEN).addBox(4.25f,-9.15f,-1.2f,.51f,2.04f,1.25f)
                .addBox(4.35f,-11.19f,-.55f,.46f,2.58f,1.81f)
                .addBox(4.43f,-12.35f,.59f,.36f,1.67f,1.08f);
        fit(root,RUNNER,HEAD,cap);
        var cape=fabric(COAT).addBox(-4.3f,-.23f,-2.41f,8.6f,3.63f,5)
                .addBox(-4.12f,3.12f,2.02f,8.24f,2.56f,.81f);
        dye(cape,EDGE).addBox(-3.6f,2.43f,-2.51f,1.76f,.82f,.21f);
        dye(cape,HIDE).addBox(1.75f,8.31f,-2.94f,2.86f,3.8f,1.55f);
        dye(cape,GILT).addBox(2.55f,9.12f,-3.16f,.98f,.71f,.32f);
        fit(root,RUNNER,BODY,cape);

        var brim=fabric(CAP).addBox(-5.23f,-6.79f,-5.09f,10.46f,.64f,10.19f)
                .addBox(-4.32f,-9.23f,-4.23f,8.64f,2.55f,8.43f);
        dye(brim,EDGE).addBox(-4.4f,-7.78f,-4.33f,8.8f,.93f,8.65f);
        for(int sign:new int[]{-1,1}){
            dye(brim,HAIR).addBox(sign*3.44f-.81f,-3.7f,3.62f,1.62f,5.5f,1.58f);
            dye(brim,LINEN).addBox(sign*3.44f-.89f,1.18f,3.57f,1.78f,.83f,1.69f);
        }
        fit(root,FLOWERS,HEAD,brim);
        var basket=fabric(ROPE).addBox(-3.8f,3.12f,2.06f,7.6f,6.32f,3.78f);
        dye(basket,DARK).addBox(-3.42f,3.01f,2.49f,6.84f,.36f,2.88f);
        for(float y:new float[]{2.71f,7.65f})
            dye(basket,CAP).addBox(-4.01f,y,1.99f,8.02f,.76f,4.05f);
        for(int x:new int[]{-3,2})
            dye(basket,HIDE).addBox(x,-.26f,-2.17f,1,3.69f,5.11f);
        fit(root,FLOWERS,BODY,basket);

        var wrap=fabric(LINEN).addBox(-4.26f,-8.96f,-4.22f,8.52f,2.66f,8.44f);
        dye(wrap,CAP).addBox(-4.47f,-7.65f,-4.43f,8.94f,1.55f,8.86f);
        dye(wrap,HAIR).addBox(-2.38f,-1.12f,-4.26f,4.76f,2.18f,1.21f);
        fit(root,PEDDLER,HEAD,wrap);
        var sack=fabric(HIDE).addBox(-3.83f,2.12f,2.09f,7.66f,8.32f,4.09f)
                .addBox(-4.72f,8.22f,-3.21f,2.52f,3.58f,2.21f);
        dye(sack,LINEN).addBox(-4.47f,-.37f,-2.52f,8.94f,2.45f,5.04f);
        dye(sack,EDGE).addBox(-4.18f,8.38f,-2.22f,8.36f,1.44f,4.44f);
        dye(sack,COAT).addBox(-5.13f,.29f,2.64f,10.26f,3.13f,3.82f);
        for(int x:new int[]{-4,3})
            dye(sack,DARK).addBox(x,.07f,2.48f,1,3.55f,4.17f);
        dye(sack,RED).addBox(-.82f,1.43f,6.37f,1.64f,.87f,.23f);
        fit(root,PEDDLER,BODY,sack);

        var hair=fabric(HAIR).addBox(-4.11f,-6.93f,3.53f,8.22f,6.7f,1.19f);
        dye(hair,GILT).addBox(-4.33f,-5.52f,-2.85f,.49f,.87f,2.33f);
        fit(root,WEAVER,HEAD,hair);
        var rolls=fabric(LINEN).addBox(-3.86f,.46f,2.19f,3.67f,11.83f,3.71f);
        dye(rolls,CAP).addBox(.16f,1.12f,2.2f,3.81f,11.94f,3.82f);
        for(int y:new int[]{3,9})
            dye(rolls,HIDE).addBox(-4.04f,y,2.02f,8.21f,1.23f,4.18f);
        for(int i=0;i<4;i++)
            dye(rolls,DARK).addBox(-3.89f+i*1.81f,i*2.09f,-2.23f,2.1f,2.33f,.33f);
        dye(rolls,RED).addBox(-1.83f,2.68f,-2.36f,1.68f,.94f,.22f);
        fit(root,WEAVER,BODY,rolls);

        var yoke=fabric(HIDE).addBox(1.41f,-.38f,-2.42f,3.05f,2.22f,5.34f);
        dye(yoke,DARK).addBox(-7.51f,1.22f,2.4f,15.02f,1.32f,1.59f);
        dye(yoke,ROPE).addBox(2.24f,1.03f,2.19f,1.4f,1.78f,2.11f)
                .addBox(2.44f,7.18f,1.96f,2.09f,3.37f,1.34f);
        dye(yoke,LINEN).addBox(1.92f,.25f,-2.49f,1.89f,.65f,.25f);
        fit(root,WATER,BODY,yoke);
        // Suspend the pail by its bail. This pivot stays at the palm when
        // the arm swings. The water level changes only at the cistern.
        var staves=fabric(HIDE).addBox(-2.63f,4.05f,-2.63f,5.26f,4.72f,5.26f);
        dye(staves,DARK).addBox(-2.32f,3.98f,-2.32f,4.64f,.34f,4.64f);
        for(float y:new float[]{4.78f,7.5f})
            dye(staves,DARK).addBox(-2.75f,y,-2.75f,5.5f,.48f,5.5f);
        for(float sign:new float[]{-1,1}){
            dye(staves,HIDE).addBox(-2.64f,3.5f,sign*2.44f-.23f,5.28f,1,.46f)
                    .addBox(sign*2.44f-.23f,3.5f,-2.21f,.46f,1,4.42f);
            dye(staves,IRON).addBox(-.28f,-.23f,sign*2.68f-.16f,.56f,5.31f,.32f);
        }
        dye(staves,DARK).addBox(-.44f,-.46f,-2.83f,.88f,.89f,5.66f);
        var bucket=root.getChild("right_arm").addOrReplaceChild("pail",staves,PartPose.offset(-1,8.69f,0));
        bucket.addOrReplaceChild("water",fabric(10).addBox(-2.22f,3.72f,-2.22f,4.44f,.29f,4.44f),PartPose.ZERO);
        fit(root,WATER,RIGHT,fabric(HIDE).addBox(-3.13f,6.22f,-2.18f,4.26f,2.13f,4.36f));
        for(int j=RLEG;j<=LLEG;j++){
            fit(root,RUNNER,j,fabric(LINEN).addBox(-2.08f,6.88f,-2.14f,4.16f,2.02f,4.28f));
            fit(root,WATER,j,fabric(EDGE).addBox(-2.11f,5.71f,-2.07f,4.22f,2.39f,4.14f));
            for(var job:new FootTraffic.Purpose[]{FLOWERS,PEDDLER,WEAVER}){
                float x=j==RLEG?-2.44f:-1.99f;
                float len=job==PEDDLER?5.12f:job==WEAVER?8.49f:7.64f;
                var skirt=fabric(job==WEAVER?EDGE:COAT).addBox(x,-.05f,-2.24f,4.43f,len,4.48f);
                dye(skirt,job==PEDDLER?EDGE:LINEN).addBox(x,len-.1f,-2.31f,4.43f,.72f,4.62f);
                fit(root,job,j,skirt);
            }
        }
    }

    void select(Wayfarer npc,FootTraffic.Purpose job,boolean rain){
        var a=npc.activity();
        pail.visible=job==WATER&&npc.isAlive()&&!npc.isSwimming()&&npc.getMainHandItem().isEmpty()&&
                (a==Wayfarer.Activity.WORK||a==Wayfarer.Activity.WALK||a==Wayfarer.Activity.TALK||a==Wayfarer.Activity.IDLE);
        water.visible=pail.visible&&npc.hauling();
        if(!change(job))return;
        boolean top=!rain&&npc.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        boolean bottom=npc.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
        var row=kit[job.ordinal()];
        for(int i=0;i<row.length;i++)if(row[i]!=null)row[i].visible=switch(i){
            case HEAD -> !rain&&npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
            case RLEG,LLEG -> bottom;
            default -> top;
        };
    }

    private void carry(ModelPart arm,float age,boolean still){
        float rock=still?0:Mth.sin(age*.215f)*(water.visible?.022f:.062f);
        arm.setRotation(still?-.12f:arm.xRot*(water.visible?.18f:.29f),0,.221f);
        pail.setRotation(-arm.xRot+rock,0,-arm.zRot);
    }
    void move(WayfarerModel pose,Wayfarer npc,float age){
        if(last==null||!npc.isAlive()||npc.isSwimming())return;
        boolean work=npc.activity()==Wayfarer.Activity.WORK;
        if(!work&&npc.activity()!=Wayfarer.Activity.WALK){
            if(pail.visible)carry(pose.rightArm,age,true);
            return;
        }
        var r=pose.rightArm;
        var l=pose.leftArm;
        var head=pose.head;
        float t=npc.actingFor(age);
        float wave=Mth.sin(t*.09f);
        float beat=(t+last.ordinal()*4)%(123+last.ordinal()*12);
        float hold=work?Mth.clamp(Math.min((beat-3)/10,(51-beat)/12),0,1):0;
        switch(last){
            case RUNNER -> {
                pose.body.xRot=work?0:.083f;
                r.setRotation(-.39f+.14f*wave-hold*.83f,-.16f-.31f*hold,.09f);
                if(work){
                    head.xRot=.39f*hold;
                    head.yRot+=.26f*wave*(1-hold);
                }
            }
            case FLOWERS -> {
                r.setRotation(-.63f-hold*.74f,.09f-.27f*hold,.14f+.14f*hold);
                head.zRot=.13f*hold;
                if(!work)pose.body.zRot=.036f*wave;
            }
            case PEDDLER -> {
                pose.body.xRot=.066f;
                r.setRotation(-.41f-.62f*hold+.091f*wave,-.16f,.14f);
                if(work)l.setRotation(-.11f-1.92f*hold,.48f*hold,-.09f);
            }
            case WEAVER -> {
                r.setRotation(-.55f-.72f*hold,-.09f-.42f*hold,.11f);
                l.setRotation(.04f+.67f*hold,-.21f*hold,-.13f);
                head.xRot+=.29f*hold;
            }
            case WATER -> {
                carry(r,age,work);
                pose.body.zRot=-.04f-.035f*wave;
                if(work)l.setRotation(-.19f-2.28f*hold,.41f*hold,-.13f-.28f*hold);
            }
        }
    }
}
