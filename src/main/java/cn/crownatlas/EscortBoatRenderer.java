package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import static cn.crownatlas.WindshipRenderer.draw;
import static cn.crownatlas.EscortBoatMesh.*;

final class EscortBoatRenderer extends EntityRenderer<EscortBoat> {
    private static final ResourceLocation SKIN=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/windship/trader.png");
    EscortBoatRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(EscortBoat entity){return SKIN;}
    @Override public void render(EscortBoat boat,float yaw,float partial,PoseStack stack,
                                  MultiBufferSource buffers,int light){
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial,boat.yRotO,boat.getYRot())));
        var out=buffers.getBuffer(WindshipRenderer.SHEET);
        boolean raid=boat.company()!=0,near=entityRenderDispatcher.distanceToSqr(boat)<40*40;
        boolean lighter=boat.lighter();
        draw(out,stack,light,lighter?LIGHTER:raid?(near?BlacktideMesh.CLOSE:BlacktideMesh.FAR):WOODWORK);
        float phase=boat.tickCount+partial,spread=boat.trim(partial);
        stack.pushPose();
        stack.translate(0,4.51,0);
        stack.scale(1+.047f*Mth.sin(phase*.119f),.41f+.59f*spread,1);
        stack.translate(0,-4.51,0);
        draw(out,stack,light,lighter?REEFED:raid?(near?BlacktideMesh.RAKED:BlacktideMesh.DISTANT):LATEEN);
        stack.popPose();
        if(!raid&&!lighter){
            stack.pushPose();
            stack.translate(0,EscortLines.FLAG,EscortLines.MAST);
            stack.mulPose(Axis.YP.rotationDegrees(12+6*Mth.sin(phase*.17f)));
            draw(out,stack,light,COLOURS);
            stack.popPose();
        }
        stack.popPose();
        super.render(boat,yaw,partial,stack,buffers,light);
    }
}
