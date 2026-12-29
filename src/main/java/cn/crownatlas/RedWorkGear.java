package cn.crownatlas;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import static cn.crownatlas.MarketLife.Job.*;

/** The street outfits ride the regular humanoid bones. No extra actors or draw pass. */
final class RedWorkGear {
    private static final String[] BONES={"head","body","right_arm","left_arm","right_leg","left_leg"};
    private static final int HEAD=0,BODY=1,RIGHT=2,LEFT=3,RLEG=4,LLEG=5;
    private static final int CAP=0,DARK=1,HAIR=2,COAT=3,LINEN=4,HIDE=5,
            IRON=6,EDGE=7,GILT=8,STEEL=9,WOOD=12,RED=13;
    private static final MarketLife.Job[] JOBS=MarketLife.Job.values();
    private final ModelPart[][] kit=new ModelPart[JOBS.length][BONES.length];
    private MarketLife.Job last;

    RedWorkGear(ModelPart root){
        for(var j:JOBS)for(int n=0;n<BONES.length;n++){
            var parent=root.getChild(BONES[n]);
            String name="ridge"+j.ordinal();
            if(parent.hasChild(name)){
                var part=parent.getChild(name);
                kit[j.ordinal()][n]=part;
                part.visible=false;
            }
        }
    }
    private static CubeListBuilder dye(CubeListBuilder parts,int tile){
        return switch(tile){
            case WOOD -> parts.texOffs(92,8);
            case RED -> parts.texOffs(60,8);
            default -> parts.texOffs(tile%3*42,32+tile/3*20);
        };
    }
    private static CubeListBuilder fabric(int tile){
        return dye(CubeListBuilder.create(),tile);
    }
    private static void fit(PartDefinition root,MarketLife.Job job,int joint,CubeListBuilder cubes){
        root.getChild(BONES[joint]).addOrReplaceChild("ridge"+job.ordinal(),cubes,PartPose.ZERO);
    }
    static void define(PartDefinition root){
        var band=fabric(HAIR).addBox(-4.18f,-8.15f,-4.09f,8.36f,1.4f,8.28f);
        dye(band,CAP).addBox(-4.27f,-6.95f,-4.21f,8.54f,1.08f,8.54f)
                .addBox(2.3f,-6.7f,4.13f,2,1.4f,1.2f)
                .addBox(2.76f,-5.42f,4.26f,1,2.2f,.53f);
        fit(root,PORTER,HEAD,band);
        var frame=fabric(HIDE);
        for(int x:new int[]{-4,2}){
            frame.addBox(x,-.38f,-2.38f,2,1.51f,5)
                    .addBox(x+.34f,1,-2.43f,1.35f,7.9f,.55f);
        }
        dye(frame,WOOD).addBox(-3.62f,-1,2.25f,1,12,1).addBox(2.62f,-1,2.25f,1,12,1);
        dye(frame,HIDE).addBox(-4,9.84f,2.11f,8,1.2f,3).addBox(-3.65f,2,2.44f,7.3f,1.12f,1);
        fit(root,PORTER,BODY,frame);

        // Leave the centre of the muzzle free for the speech pose.
        var beard=fabric(HAIR).addBox(-3.5f,-1.26f,-4.28f,7,1.64f,1)
                .addBox(-2.45f,.21f,-4.15f,4.9f,.71f,.92f);
        for(float x:new float[]{-4.08f,2.93f})beard.addBox(x,-3,-4.13f,1.15f,3.2f,3.25f);
        fit(root,SMITH,HEAD,beard);
        var bib=fabric(EDGE).addBox(-3.74f,2.5f,-2.6f,7.48f,7.67f,.74f);
        dye(bib,DARK).addBox(-3.96f,.4f,-2.46f,1.41f,4,.55f).addBox(2.55f,.4f,-2.46f,1.41f,4,.55f)
                .addBox(-4.28f,8.68f,-2.75f,8.56f,1.25f,5.46f);
        dye(bib,GILT).addBox(-3.19f,3,-2.75f,.7f,.7f,.23f).addBox(2.49f,3,-2.75f,.7f,.7f,.23f);
        dye(bib,IRON).addBox(3.9f,8.1f,.1f,.76f,6,.6f).addBox(3.86f,8.1f,1.1f,.76f,5.5f,.54f);
        fit(root,SMITH,BODY,bib);
        var mallet=fabric(WOOD).addBox(-1.48f,5.9f,-.47f,.96f,8.27f,.94f);
        dye(mallet,IRON).addBox(-2.33f,12.7f,-2.2f,2.66f,2.54f,4.76f);
        dye(mallet,STEEL).addBox(-2.26f,12.8f,2.56f,2.52f,2.32f,.43f);
        fit(root,SMITH,RIGHT,mallet);
        fit(root,SMITH,LEFT,fabric(DARK).addBox(-1.24f,3,-2.24f,4.48f,5.06f,4.48f));

        var braid=fabric(HAIR).addBox(-4.12f,-8.26f,-4.06f,8.24f,1.54f,8.26f)
                .addBox(3.32f,-6.88f,-2.02f,1.02f,5.83f,5.74f);
        for(int i=0;i<4;i++)braid.addBox(3.18f+(i%2)*.43f,-2.54f+i*1.24f,2.15f,1.66f,1.61f,1.75f);
        dye(braid,EDGE).addBox(3.44f,2.2f,2.2f,1.5f,.81f,1.53f);
        fit(root,FLETCHER,HEAD,braid);
        var quiver=fabric(HIDE).addBox(-4.35f,-.28f,2.22f,3.56f,10.22f,3.1f);
        dye(quiver,EDGE).addBox(-4.58f,-.52f,2.05f,4,1.21f,3.45f)
                .addBox(-4.53f,8.92f,2.12f,3.9f,1.21f,3.33f);
        for(int i=0;i<3;i++){
            dye(quiver,WOOD).addBox(-3.88f+i,-3.74f+i*.55f,4,.42f,4,.42f);
            dye(quiver,i==1?EDGE:LINEN).addBox(-4.02f+i,-4.86f+i*.55f,3.86f,.72f,1.77f,.72f);
        }
        fit(root,FLETCHER,BODY,quiver);
        var bracer=fabric(HIDE).addBox(-1.18f,3.2f,-2.19f,4.36f,4.83f,4.38f);
        dye(bracer,EDGE).addBox(-1.28f,4.3f,-2.29f,4.56f,.75f,4.58f).addBox(-1.28f,6.8f,-2.29f,4.56f,.71f,4.58f);
        fit(root,FLETCHER,LEFT,bracer);

        var guard=fabric(IRON).addBox(-4.27f,-8.69f,-4.34f,8.54f,3,8.68f)
                .addBox(-3.35f,-9.55f,-3.45f,6.7f,.98f,6.9f);
        dye(guard,STEEL).addBox(-4.64f,-6.3f,-4.62f,9.28f,.66f,9.24f)
                .addBox(-.48f,-6.21f,-4.28f,.96f,2.93f,.51f);
        dye(guard,DARK).addBox(-4.3f,-5.92f,2.1f,8.6f,5.18f,2.12f);
        dye(guard,EDGE).addBox(-.51f,-9.85f,-3.58f,1.02f,.63f,7.16f);
        fit(root,WATCH,HEAD,guard);
        fit(root,WATCH,BODY,fabric(IRON).addBox(-4.17f,-.21f,-2.21f,8.34f,1.41f,4.53f)
                .addBox(-4.42f,8.67f,-2.44f,8.84f,1.32f,4.88f));
        var shield=fabric(HIDE).addBox(3.04f,-.2f,-5.61f,1,12,11.22f);
        dye(shield,IRON).addBox(3.12f,-1.12f,-4.65f,1.14f,1,9.3f)
                .addBox(3.12f,11.75f,-4.65f,1.14f,1,9.3f);
        dye(shield,COAT).addBox(4,-.15f,-5.26f,.37f,11.72f,5.26f);
        dye(shield,LINEN).addBox(4,-.15f,0,.37f,11.72f,5.26f);
        dye(shield,IRON).addBox(4.37f,3.5f,-2,1.39f,4,4);
        dye(shield,STEEL).addBox(5.76f,4.5f,-1,.52f,2,2);
        fit(root,WATCH,LEFT,shield);
        var shaft=fabric(WOOD).addBox(-.55f,-18,-.55f,1.1f,31,1.1f);
        dye(shaft,DARK).addBox(-.71f,-19,-.71f,1.42f,3,1.42f);
        dye(shaft,STEEL).addBox(-1,-22,-.42f,2,3,.84f).addBox(-.5f,-24,-.4f,1,2,.8f);
        root.getChild("right_arm").addOrReplaceChild("ridge"+WATCH.ordinal(),shaft,
                PartPose.offsetAndRotation(-1,8.57f,0,.54f,0,0));

        var kerchief=fabric(CAP).addBox(-4.23f,-8.26f,-4.17f,8.46f,2.26f,8.48f)
                .addBox(-4.21f,-6.09f,1.99f,8.42f,3.35f,2.22f);
        dye(kerchief,LINEN).addBox(-4.32f,-6.6f,-4.29f,8.64f,.59f,8.7f);
        dye(kerchief,HAIR).addBox(-2.35f,-4.09f,3.81f,4.7f,3.54f,2.98f);
        fit(root,TAILOR,HEAD,kerchief);
        var apron=fabric(LINEN).addBox(-3,3,-2.53f,6,7.58f,.59f);
        dye(apron,EDGE).addBox(-4.2f,8.56f,-2.62f,8.4f,1.41f,5.24f);
        dye(apron,COAT).addBox(-2.43f,7,-2.74f,3,1.46f,.51f);
        fit(root,TAILOR,BODY,apron);
        var pins=fabric(EDGE).addBox(-1.27f,5.24f,-2.27f,4.54f,1.54f,4.54f);
        dye(pins,STEEL).addBox(3.14f,4.66f,-.26f,.44f,1.8f,.43f).addBox(3.14f,4.33f,.7f,.44f,1.8f,.43f);
        fit(root,TAILOR,LEFT,pins);

        var cap=fabric(CAP).addBox(-4.25f,-8.66f,-4.24f,8.5f,2.54f,8.48f)
                .addBox(-3.24f,-9.32f,-3.83f,7.85f,1,7.68f);
        dye(cap,EDGE).addBox(-4.41f,-6.81f,-4.39f,8.82f,.84f,8.78f);
        dye(cap,GILT).addBox(-3.43f,-7.34f,-4.56f,1.22f,1.17f,.37f);
        fit(root,SCRIBE,HEAD,cap);
        var stole=fabric(LINEN).addBox(-4.32f,-.25f,-2.43f,8.64f,1.71f,4.86f)
                .addBox(-3.58f,1.22f,-2.48f,1.33f,6.81f,.61f).addBox(2.25f,1.22f,-2.48f,1.33f,6.81f,.61f)
                .addBox(-2.82f,9.64f,-2.7f,3.81f,4.16f,.82f);
        dye(stole,HIDE).addBox(-3,9.43f,-2.88f,4.17f,4.55f,.32f);
        dye(stole,GILT).addBox(-1.18f,11.02f,-3.18f,1,1.05f,.4f);
        fit(root,SCRIBE,BODY,stole);
        for(int leg:new int[]{RLEG,LLEG}){
            float x=leg==RLEG?-2.2f:-1.81f;
            fit(root,SMITH,leg,fabric(EDGE).addBox(x,.01f,-2.46f,4,4.12f,.51f));
            for(var j:new MarketLife.Job[]{TAILOR,SCRIBE,WATCH}){
                var skirt=fabric(j==WATCH&&leg==LLEG?LINEN:COAT)
                        .addBox(x,.01f,-2.32f,4,j==WATCH?3.47f:6.79f,4.64f);
                if(j==TAILOR)dye(skirt,LINEN).addBox(x,.01f,-2.64f,4,5.43f,.42f);
                fit(root,j,leg,skirt);
            }
        }
    }
    void select(Wayfarer npc,MarketLife.Job job,boolean rainCap){
        if(last!=null&&last!=job)for(var p:kit[last.ordinal()])if(p!=null)p.visible=false;
        last=job;
        if(job==null)return;
        boolean coat=npc.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        boolean legs=npc.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
        boolean tools=npc.isAlive()&&!npc.isSwimming()&&npc.activity()!=Wayfarer.Activity.REST;
        var row=kit[job.ordinal()];
        for(int i=0;i<row.length;i++)if(row[i]!=null)row[i].visible=switch(i){
            case HEAD -> (!rainCap||job==SMITH)&&npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
            case BODY -> coat&&(!rainCap||job!=PORTER&&job!=FLETCHER);
            case RIGHT -> tools&&npc.getMainHandItem().isEmpty();
            case LEFT -> job==WATCH?tools&&npc.getOffhandItem().isEmpty():coat;
            default -> legs;
        };
    }

    void move(WayfarerModel pose,Wayfarer npc,float age){
        var job=last;
        if(job==null||job==PORTER||!npc.isAlive()||npc.isSwimming())return;
        var action=npc.activity();
        boolean work=action==Wayfarer.Activity.WORK;
        if(action==Wayfarer.Activity.REST||action==Wayfarer.Activity.FIGHT)return;
        var r=pose.rightArm;
        var l=pose.leftArm;
        float t=npc.actingFor(age),breath=Mth.sin(age*.08f);
        switch(job){
            case WATCH -> {
                // Keep the long ash shaft upright even as its bearer walks.
                if(npc.getMainHandItem().isEmpty())r.setRotation(-.54f,0,.05f);
                if(npc.getOffhandItem().isEmpty())l.setRotation(-.43f-.036f*breath,.12f,-.15f);
            }
            case SMITH -> {
                if(!npc.getMainHandItem().isEmpty())return;
                if(!work){
                    r.setRotation(-.34f+.04f*breath,-.07f,.16f);
                    return;
                }
                // Tick-side observation also covers older, raised anvils.
                boolean raised=MarketVoice.raised(npc);
                float cycle=t%job.beat(),bottom=raised?-2.28f:-1.27f;
                float lift=Mth.clamp((cycle-4)/19f,0,1)*(1-Mth.clamp((cycle-23)/4f,0,1));
                float angle=Mth.lerp(lift,bottom,-2.91f);
                pose.body.yRot=-.04f+.14f*lift;
                pose.head.xRot=raised?-.09f:.21f-.14f*lift;
                r.setRotation(angle,-.26f,.04f+lift*.17f);
                l.setRotation(raised?-1.86f:-1.04f,.29f,-.07f);
            }
            case FLETCHER -> {
                if(!work)return;
                float turn=Mth.sin(t*.21f);
                r.setRotation(-1.23f-.11f*turn,-.54f+.11f*turn,.05f);
                l.setRotation(-1.19f+.04f*turn,.41f,-.07f);
                pose.head.xRot=.37f+.046f*turn;
                pose.head.zRot=.084f;
            }
            case TAILOR -> {
                if(!work)return;
                float snip=Mth.sin(t*.32f);
                r.setRotation(-1.14f+.14f*snip,-.28f+.17f*snip,.07f);
                l.setRotation(-1.22f+.07f*breath,.27f,-.04f);
                pose.head.xRot=.28f+.057f*snip;
            }
            case SCRIBE -> {
                if(!work)return;
                float page=Mth.sin(t*.12f);
                r.setRotation(-1.03f+.053f*page,-.41f,.077f);
                l.setRotation(-1.17f+.062f*page,.41f,-.047f);
                pose.head.xRot=.37f+.027f*breath;
                pose.head.yRot+=.123f*page;
            }
        }
    }
}
