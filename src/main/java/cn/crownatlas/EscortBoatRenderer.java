package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import static cn.crownatlas.WindshipRendererMesh.Face;
import static cn.crownatlas.WindshipRendererMesh.Vertex;
import static cn.crownatlas.EscortBoatMesh.*;

final class EscortBoatRenderer extends EntityRenderer<EscortBoat> {
    private static final ResourceLocation SKIN=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/windship/trader.png");
    private static final RenderType CANVAS=RenderType.entityCutoutNoCull(SKIN);
    EscortBoatRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(EscortBoat entity){return SKIN;}
    private static void emit(VertexConsumer out,PoseStack.Pose pose,Vertex v,Face f,int light){
        out.vertex(pose.pose(),v.x(),v.y(),v.z()).color(f.tone(),f.tone(),f.tone(),255)
                .uv(v.u(),v.v()).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(pose.normal(),f.nx(),f.ny(),f.nz()).endVertex();
    }
    private static void draw(VertexConsumer out,PoseStack stack,Face[] faces,int light){
        var pose=stack.last();
        for(var f:faces){
            int brightness=f.lit()?0xF000F0:light;
            emit(out,pose,f.a(),f,brightness);emit(out,pose,f.b(),f,brightness);
            emit(out,pose,f.c(),f,brightness);emit(out,pose,f.d(),f,brightness);
        }
    }
    @Override public void render(EscortBoat boat,float yaw,float partial,PoseStack stack,
                                  MultiBufferSource buffers,int light){
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial,boat.yRotO,boat.getYRot())));
        var out=buffers.getBuffer(CANVAS);
        draw(out,stack,WOODWORK,light);
        float phase=boat.tickCount+partial,spread=boat.trim(partial);
        stack.pushPose();
        stack.translate(0,4.51,0);
        stack.scale(1+.047f*Mth.sin(phase*.119f),.41f+.59f*spread,1);
        stack.translate(0,-4.51,0);
        draw(out,stack,LATEEN,light);
        stack.popPose();
        stack.pushPose();
        stack.translate(0,EscortLines.FLAG,EscortLines.MAST);
        stack.mulPose(Axis.YP.rotationDegrees(12+6*Mth.sin(phase*.17f)));
        draw(out,stack,COLOURS,light);
        stack.popPose();
        stack.popPose();
        super.render(boat,yaw,partial,stack,buffers,light);
    }
}
