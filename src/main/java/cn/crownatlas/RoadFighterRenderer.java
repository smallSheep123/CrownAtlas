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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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
        addLayer(new Standard(this));
    }
    @Override public ResourceLocation getTextureLocation(RoadFighter mob){return SKIN[ReedField.skin(mob.slot())];}

    /** Back-mounted standards stay readable above the column. The wooden
     * socket follows the torso; only the hinged cloth and its braid sway. */
    private static final class Standard extends RenderLayer<RoadFighter,Body>{
        private final ModelPart wood,bronze,cloth,rim,wheat,copper;
        Standard(RoadFighterRenderer parent){
            super(parent);
            var mesh=new MeshDefinition();
            var root=mesh.getRoot();
            root.addOrReplaceChild("staff",CubeListBuilder.create().texOffs(0,0)
                    .addBox(-.55f,-30,-.55f,1.1f,39,1.1f),PartPose.ZERO);
            root.addOrReplaceChild("fittings",CubeListBuilder.create().texOffs(0,0)
                    .addBox(-1,-31,-1,2,2,2).addBox(-.5f,-32,-.5f,1,1,1)
                    .addBox(-.85f,-18,-.85f,1.7f,1.15f,1.7f)
                    .addBox(-.85f,1,-.85f,1.7f,3,1.7f).addBox(-.85f,6,-.85f,1.7f,2,1.7f),PartPose.ZERO);
            var silk=CubeListBuilder.create().texOffs(0,0).addBox(-.20f,-28,.5f,.4f,10,11.5f);
            for(int i=0;i<4;i++)silk.addBox(-.20f,-28+i,12,.4f,1,4-i).addBox(-.20f,-19-i,12,.4f,1,4-i);
            root.addOrReplaceChild("silk",silk,PartPose.ZERO);
            root.addOrReplaceChild("braid",CubeListBuilder.create().texOffs(0,0)
                    .addBox(-.28f,-28,1,.56f,.65f,15).addBox(-.28f,-18.65f,1,.56f,.65f,15)
                    .addBox(-.29f,-27.4f,1,.58f,8.8f,.8f),PartPose.ZERO);
            var wheatMark=CubeListBuilder.create().texOffs(0,0).addBox(-.32f,-26,6.45f,.64f,7,1);
            var ridge=CubeListBuilder.create().texOffs(0,0);
            for(int i=0;i<3;i++){
                wheatMark.addBox(-.31f,-26+2*i,4.5f,.62f,1,1).addBox(-.31f,-25+2*i,5.5f,.62f,1,1)
                        .addBox(-.31f,-26+2*i,8.5f,.62f,1,1).addBox(-.31f,-25+2*i,7.5f,.62f,1,1);
            }
            for(int i=-4;i<=4;i++){
                ridge.addBox(-.32f,-26+Math.abs(i),7+i,.64f,2,1);
                if(Math.abs(i)<=2)ridge.addBox(-.32f,-23+Math.abs(i),7+i,.64f,1,1);
            }
            root.addOrReplaceChild("wheat",wheatMark,PartPose.ZERO);
            root.addOrReplaceChild("ridge",ridge,PartPose.ZERO);
            var baked=LayerDefinition.create(mesh,64,64).bakeRoot();
            wood=baked.getChild("staff");bronze=baked.getChild("fittings");
            cloth=baked.getChild("silk");rim=baked.getChild("braid");
            wheat=baked.getChild("wheat");copper=baked.getChild("ridge");
        }
        @Override public void render(PoseStack stack,MultiBufferSource source,int light,RoadFighter mob,
                                     float swing,float amount,float partial,float age,float yaw,float pitch){
            if(mob.isInvisible()||mob.gateSide()<3||!mob.hasCustomName()||
                    !(mob.getCustomName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t)||
                    !t.getKey().equals("journey.crownatlas.west.banner"))return;
            var sheet=source.getBuffer(RenderType.entityCutoutNoCull(ArmCloth.WOOL));
            int overlay=OverlayTexture.NO_OVERLAY;
            boolean grain=mob.gateSide()==3;
            stack.pushPose();getParentModel().body.translateAndRotate(stack);
            stack.translate(.19,0,.192);
            stack.mulPose(new Quaternionf().rotationX(-.096f));
            wood.render(stack,sheet,light,overlay,.33f,.19f,.087f,1);
            bronze.render(stack,sheet,light,overlay,.96f,.67f,.22f,1);
            stack.mulPose(new Quaternionf().rotationY(.13f+.14f*Mth.sin(age*.145f)));
            cloth.render(stack,sheet,light,overlay,grain?.24f:.92f,grain?.46f:.35f,grain?.12f:.06f,1);
            rim.render(stack,sheet,light,overlay,.98f,.81f,.41f,1);
            if(grain)wheat.render(stack,sheet,light,overlay,1,.87f,.41f,1);
            else copper.render(stack,sheet,light,overlay,.21f,.12f,.085f,1);
            stack.popPose();
        }
    }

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
            // At the checkpoint the two colours identify kingdoms regardless
            // of the spectator's choice. Red bears a pale edge, bay is teal.
            boolean foe=mob.raider();
            int banner=mob.detailSide()!=0?mob.detailSide():mob.gateSide();
            var wool=source.getBuffer(RenderType.entityCutoutNoCull(WOOL));
            boolean plate=!mob.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty();
            for(int side=-1;side<=1;side+=2){
                stack.pushPose();
                (side<0?getParentModel().rightArm:getParentModel().leftArm).translateAndRotate(stack);
                stack.translate(side/16f,0,0);
                if(plate)stack.scale(1.29f,1,1.29f);
                if(banner==1)cloth.render(stack,wool,light,OverlayTexture.NO_OVERLAY,.85f,.13f,.09f,1);
                else if(banner==2)cloth.render(stack,wool,light,OverlayTexture.NO_OVERLAY,.04f,.71f,.67f,1);
                else if(banner==3)cloth.render(stack,wool,light,OverlayTexture.NO_OVERLAY,.67f,.83f,.23f,1);
                else if(banner==4)cloth.render(stack,wool,light,OverlayTexture.NO_OVERLAY,1f,.44f,.10f,1);
                else if(mob.patrolling())cloth.render(stack,wool,light,OverlayTexture.NO_OVERLAY,.89f,.58f,.08f,1);
                else cloth.render(stack,wool,light,OverlayTexture.NO_OVERLAY,foe?.79f:.06f,foe?.12f:.69f,foe?.07f:.68f,1);
                if(banner==4)edge.render(stack,wool,light,OverlayTexture.NO_OVERLAY,.22f,.12f,.07f,1);
                else if(banner==3||!foe)edge.render(stack,wool,light,OverlayTexture.NO_OVERLAY,1,.91f,.64f,1);
                stack.popPose();
            }
        }
    }

    static final class Body extends PlayerModel<RoadFighter> {
        private final RoadBladePose blade=new RoadBladePose();
        private final Quaternionf rotation=new Quaternionf();
        private final Vector3f plateNormal=new Vector3f();
        private boolean armed,shield,raised;
        Body(ModelPart root){super(root,false);}
        @Override public void setupAnim(RoadFighter mob,float swing,float weight,float age,float headYaw,float pitch){
            // PlayerModel reuses its pivots for every visible actor. In
            // particular a bowman can follow a deeply leaning swordsman.
            body.resetPose();head.resetPose();hat.resetPose();
            rightArm.resetPose();leftArm.resetPose();rightLeg.resetPose();leftLeg.resetPose();
            armed=mob.getMainHandItem().getItem() instanceof SwordItem&&!mob.retreating()&&!mob.isPassenger();
            shield=mob.getOffhandItem().is(Items.SHIELD);
            raised=shield&&mob.isUsingItem()&&mob.getUsedItemHand()==InteractionHand.OFF_HAND;
            boolean drawing=mob.isUsingItem()&&mob.getUseItem().is(Items.BOW)&&mob.getMainHandItem().is(Items.BOW);
            rightArmPose=drawing?ArmPose.BOW_AND_ARROW:mob.getMainHandItem().isEmpty()?ArmPose.EMPTY:ArmPose.ITEM;
            leftArmPose=mob.getOffhandItem().isEmpty()?ArmPose.EMPTY:raised?ArmPose.BLOCK:ArmPose.ITEM;
            super.setupAnim(mob,swing,weight,age,headYaw,pitch);
            if(mob.courier()&&mob.isShiftKeyDown()){
                // Braced on one knee with the dispatch held close. Reset
                // pivots above before drawing the next uninjured soldier.
                body.setPos(0,5,0);body.xRot=.39f;
                head.setPos(0,5,-1);head.xRot+=.32f;
                rightArm.setPos(-5,7,0);rightArm.setRotation(-1.04f,-.55f,.12f);
                leftArm.setPos(5,7,0);leftArm.setRotation(-.43f,.15f,-.15f);
                rightLeg.setPos(-2,16,-.5f);rightLeg.setRotation(-.92f,0,.06f);
                leftLeg.setPos(2,16,.5f);leftLeg.setRotation(.88f,0,-.06f);
            }else if(mob.retreating()){
                body.xRot=.16f;
                rightArm.xRot+=.36f;
                leftArm.xRot+=.16f;
            }else if(armed){
                float partial=Mth.clamp(age-mob.tickCount,0,1);
                blade.sample(mob.pose(),mob.ageInPose(age),mob.windupTicks(),mob.pressing(),
                        mob.swinging?Mth.clamp(attackTime,0,1):0,shield,raised?mob.getTicksUsingItem()+partial:-1,
                        weight,Mth.cos(swing*.6662f),mob.hurtTime>0?10-mob.hurtTime+partial:-1);
                pose(blade);
            }
            hat.copyFrom(head);rightPants.copyFrom(rightLeg);leftPants.copyFrom(leftLeg);
            rightSleeve.copyFrom(rightArm);leftSleeve.copyFrom(leftArm);jacket.copyFrom(body);
        }
        private void pose(RoadBladePose p){
            body.setRotation(p.lean,p.turn,p.roll);
            body.setPos(p.neckX,p.neckY,p.neckZ);
            head.setPos(p.neckX,p.neckY,p.neckZ);
            head.xRot+=p.nod;
            rightArm.setPos(p.shoulderX-p.outX,p.shoulderY-p.outY,p.shoulderZ-p.outZ);
            leftArm.setPos(p.shoulderX+p.outX,p.shoulderY+p.outY,p.shoulderZ+p.outZ);
            // These are absolute arm angles. The vanilla swing clock is
            // sampled above, never added on top of a second animated cut.
            rightArm.setRotation(p.rx,p.ry,p.rz);leftArm.setRotation(p.lx,p.ly,p.lz);
            float hips=.23f*p.turn,dx=1.9f*Mth.cos(hips),dz=1.9f*Mth.sin(hips);
            rightLeg.setPos(p.hipX-dx,p.hipY,p.hipZ+dz);
            leftLeg.setPos(p.hipX+dx,p.hipY,p.hipZ-dz);
            rightLeg.setRotation(rightLeg.xRot*(1-p.plant)+p.right,.11f+.17f*p.turn,p.spread);
            leftLeg.setRotation(leftLeg.xRot*(1-p.plant)+p.left,-.11f+.17f*p.turn,-p.spread);
        }
        @Override public void translateToHand(HumanoidArm arm,PoseStack stack){
            super.translateToHand(arm,stack);
            if(!armed)return;
            if(arm==HumanoidArm.RIGHT){
                // Turn about the hilt, leaving the pommel seated in the palm.
                stack.translate(-1/16f,8.6f/16f,-.65f/16f);
                stack.mulPose(rotation.rotationYXZ(blade.edge,blade.wrist,0));
                stack.translate(1/16f,-8.6f/16f,.65f/16f);
            }else if(shield)brace(stack);
        }

        // Inverse third-person shield bases from BlockCrown's SoldierRenderer.
        // Vanilla switches item models before its five-tick guard is complete.
        private static final Quaternionf FREE=new Quaternionf().rotationXYZ(-Mth.HALF_PI,Mth.HALF_PI,0).conjugate();
        private static final Quaternionf RAISED=new Quaternionf().rotationXYZ(-.75f*Mth.PI,.25f*Mth.PI,0).conjugate();
        private void brace(PoseStack stack){
            float cover=blade.cover,x=1.92f-.54f*cover,y=8+1.05f*cover,z=-.66f;
            // The boss follows the hand but the plate stays upright. Project
            // the sleeve onto its normal to keep the cuff behind the wood.
            rotation.rotationZYX(leftArm.zRot,leftArm.yRot,leftArm.xRot).conjugate()
                    .rotateYXZ(-1.19f+1.03f*cover+.21f*blade.turn,-Mth.PI+.058f-.15f*cover,
                            -.14f+.23f*cover-.35f*blade.roll);
            var n=rotation.transformPositiveZ(plateNormal);
            float reach=(1-x)*n.x+((n.y<0?-2.5f:10.33f)-y)*n.y-z*n.z
                    +2.43f*Math.abs(n.x)+2.53f*Math.abs(n.z);
            float pad=Math.max(.38f,reach-1.67f);
            stack.translate((x+n.x*pad)/16f,(y+n.y*pad)/16f,(z+n.z*pad)/16f);
            stack.mulPose(rotation.mul(raised?RAISED:FREE));
            if(raised)stack.translate(-3.19629f/16f,-10.65685f/16f,-.65685f/16f);
            else stack.translate(-3/16f,-6/16f,0);
        }
    }
}
