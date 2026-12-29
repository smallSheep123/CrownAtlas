package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/** Carry the same tied parcel that was on the customer's pack. Y follows
 * the two hands, with the back edge forward of the foreman's tally board. */
final class ShoreParcelLayer extends RenderLayer<Wayfarer,WayfarerModel> {
    ShoreParcelLayer(WayfarerRenderer parent){super(parent);}
    @Override public void render(PoseStack pose,MultiBufferSource buffers,int light,Wayfarer actor,
            float stride,float speed,float partial,float age,float yaw,float pitch){
        int code=actor.shoreBundle();
        if(code==0||!actor.hauling()||actor.isInvisible()||!actor.isAlive()||actor.isSwimming())return;
        double distance=Minecraft.getInstance().getEntityRenderDispatcher().distanceToSqr(actor);
        if(distance>=48*48)return;
        var faces=FreightMesh.lot(code,0,distance>=17*17);
        if(faces==null)return;
        var model=getParentModel();
        pose.pushPose();
        model.body.translateAndRotate(pose);
        pose.translate(0,(9.12+model.parcelLift())/16,-7.24/16);
        pose.mulPose(Axis.XP.rotationDegrees(180));
        pose.scale(.8f,.8f,.8f);
        WindshipRenderer.draw(buffers.getBuffer(WindshipRenderer.SHEET),pose,light,faces);
        pose.popPose();
    }
}
