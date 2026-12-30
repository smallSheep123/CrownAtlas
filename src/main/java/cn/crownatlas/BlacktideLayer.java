package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EquipmentSlot;
import static cn.crownatlas.RaidKit.*;
import static cn.crownatlas.RaidSeats.*;
import static cn.crownatlas.WindshipRendererMesh.Face;
import static java.lang.Math.*;

/** The moving oar belongs to the actual rower. No actor, no drifting oar.
 * Clothing follows the head, shoulder and waist through every boarding pose. */
final class BlacktideLayer extends RenderLayer<Wayfarer,WayfarerModel> {
    static final float SEATED=.22f;
    BlacktideLayer(WayfarerRenderer parent){super(parent);}
    static int company(Wayfarer npc){
        return npc.role()==Wayfarer.Role.RAIDER?RaidSeats.company(npc.identity()):0;
    }
    static int rower(Wayfarer npc){
        return company(npc)==0||npc.onWindship()?0:row(npc.identity());
    }
    static boolean move(WayfarerModel m,Wayfarer npc,float age,float breath){
        int side=rower(npc);
        if(side!=0){
            double phase=phase(npc.level().getGameTime(),age-npc.tickCount);
            float stroke=(float)sin(phase),lift=(float)cos(phase);
            m.head.xRot=.06f+.08f*stroke;
            m.body.xRot=.11f+.13f*stroke;
            m.body.yRot=.13f*side*stroke;
            m.rightLeg.setRotation(-.90f,.13f,.04f);
            m.leftLeg.setRotation(-.90f,-.13f,-.04f);
            float reach=-1.24f+.23f*stroke-.06f*lift;
            m.rightArm.setRotation(reach+.12f*side,-.47f-.12f*side,.12f);
            m.leftArm.setRotation(reach-.12f*side,.47f-.12f*side,-.12f);
            return true;
        }
        if(npc.activity()!=Wayfarer.Activity.WALK)return false;
        float step=(float)sin(npc.actingFor(age)*.65);
        m.body.xRot=.21f;
        m.head.xRot=-.28f+breath*.035f;
        m.rightArm.setRotation(-2.05f+.56f*step,.14f,.14f);
        m.leftArm.setRotation(-2.05f-.56f*step,-.14f,-.14f);
        m.rightLeg.setRotation(-.42f-.38f*step,.14f,.06f);
        m.leftLeg.setRotation(-.42f+.38f*step,-.14f,-.06f);
        return true;
    }
    private static void garment(PoseStack stack,ModelPart bone,Face[] faces,VertexConsumer out,int light){
        stack.pushPose();
        bone.translateAndRotate(stack);
        stack.scale(.0625f,.0625f,.0625f);
        WindshipRenderer.draw(out,stack,light,faces);
        stack.popPose();
    }
    private static void stroke(PoseStack stack,VertexConsumer out,int light,int side,double phase){
        stack.pushPose();
        // Inverse of the seated RAIDER scale and vanilla model origin.
        // The crew face aft, so positive u is their right hand.
        stack.translate(0,1.501-SEATED,0);
        float scale=1/.931f;
        stack.scale(-scale,-scale,scale);
        stack.translate(side*(PIN-SEAT),HIGH,LOCK-BENCH);
        stack.mulPose(Axis.YP.rotation((float)(side*sweep(phase))));
        stack.mulPose(Axis.ZP.rotation((float)(-side*dip(phase))));
        if(side<0)stack.mulPose(Axis.YP.rotationDegrees(180));
        WindshipRenderer.draw(out,stack,light,OAR);
        stack.popPose();
    }
    @Override public void render(PoseStack stack,MultiBufferSource buffers,int light,Wayfarer actor,
            float stride,float speed,float partial,float age,float yaw,float pitch){
        int n=company(actor);
        if(n==0||actor.isInvisible()||!actor.isAlive()||actor.isSwimming())return;
        double d=Minecraft.getInstance().getEntityRenderDispatcher().distanceToSqr(actor);
        if(d>=40*40)return;
        var m=getParentModel();
        var out=buffers.getBuffer(WindshipRenderer.SHEET);
        int side=rower(actor),dye=(n+side+2)%3;
        if(actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty())garment(stack,m.head,HEAD[dye],out,light);
        if(d<18*18&&actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty()){
            garment(stack,m.body,BELT[n-1],out,light);
            garment(stack,m.rightArm,SHOULDER[dye],out,light);
        }
        if(side!=0)stroke(stack,out,light,side,phase(actor.level().getGameTime(),partial));
        else if(!actor.onWindship()&&actor.activity()==Wayfarer.Activity.WINDUP&&actor.getMainHandItem().isEmpty()){
            stack.pushPose();
            m.rightArm.translateAndRotate(stack);
            stack.translate(-.057,.57,-.084);
            stack.mulPose(Axis.ZP.rotationDegrees(90));
            WindshipRenderer.draw(out,stack,light,HOOK);
            stack.popPose();
        }
    }
}
