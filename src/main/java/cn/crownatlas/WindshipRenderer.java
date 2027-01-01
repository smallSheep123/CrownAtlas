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
import static cn.crownatlas.WindshipRendererMesh.*;

/** Render-only ship rig. Geometry stays centred on the real horizontal deck.
 * +Z is forward, +X is port. Only the canvas and wheel move in deck space. */
public final class WindshipRenderer extends EntityRenderer<Windship> {
    private static final ResourceLocation SKIN=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/windship/trader.png");
    static final RenderType SHEET=RenderType.entityCutoutNoCull(SKIN);

    public WindshipRenderer(EntityRendererProvider.Context context){
        super(context);
        shadowRadius=0;
    }
    @Override public ResourceLocation getTextureLocation(Windship ship){return SKIN;}

    private static void vert(VertexConsumer out,PoseStack.Pose pose,Vertex v,Face f,int light){
        out.vertex(pose.pose(),v.x(),v.y(),v.z()).color(f.argb())
                .uv(v.u(),v.v()).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(pose.normal(),f.nx(),f.ny(),f.nz()).endVertex();
    }
    static void draw(VertexConsumer out,PoseStack stack,int light,Face[] mesh){
        var pose=stack.last();
        for(var f:mesh){
            int value=f.lit()?0xF000F0:light;
            vert(out,pose,f.a(),f,value);vert(out,pose,f.b(),f,value);
            vert(out,pose,f.c(),f,value);vert(out,pose,f.d(),f,value);
        }
    }
    private static void canvas(VertexConsumer out,PoseStack stack,int light,Face[] cloth,
                               float yard,float mast,float width,float drop,float set,float air){
        stack.pushPose();
        stack.translate(0,yard-.08,mast+.47);
        stack.scale(width,.36f+drop*set,.19f+set*air);
        draw(out,stack,light,cloth);
        stack.popPose();
    }

    @Override public void render(Windship ship,float ignoredYaw,float partial,PoseStack stack,MultiBufferSource buffers,int light){
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial,ship.yRotO,ship.getYRot())));
        double distance=entityRenderDispatcher.distanceToSqr(ship);
        int lod=distance<88*88?0:1;
        var out=buffers.getBuffer(SHEET);
        draw(out,stack,light,lod==0?NEAR:FAR);
        if(lod==0)HookRenderer.render(ship,stack,out,partial,light);
        if(lod==0)SoundingClient.render(ship,stack,out,partial,light);
        if(ship.openSide()!=-1)draw(out,stack,light,LEFT_GATE);
        if(ship.openSide()!=1)draw(out,stack,light,RIGHT_GATE);
        int crates=Mth.clamp(ship.cargo(),0,CARGO.length);
        for(int i=0;i<crates;i++)draw(out,stack,light,CARGO[i]);
        int parcels=ship.parcels();
        if(parcels!=0&&distance<72*72)FreightRenderer.deck(stack,out,light,parcels,distance>=28*28);
        float time=ship.tickCount+partial;
        float spread=Mth.clamp(ship.air.sheet(partial),0,1);
        float gust=(Mth.sin(time*.087f)+.34f*Mth.sin(time*.213f))*ship.air.wind();
        canvas(out,stack,light,LARGE[lod],12,-5,6.82f,6.69f,spread,1.48f+.08f*gust);
        canvas(out,stack,light,SMALL[lod],16.4f,-5,4.32f,2.64f,spread,.71f+.068f*gust);
        canvas(out,stack,light,SMALL[lod],10.4f,5,5.43f,5.65f,spread,1.13f+.107f*gust);
        stack.pushPose();
        stack.translate(0,18.64,-5);
        stack.mulPose(Axis.YP.rotationDegrees(ship.air.flag(partial)+5*gust));
        stack.scale(1,1,.94f+gust*.045f);
        draw(out,stack,light,ship.drill()?DRILL:HOUSE);
        stack.popPose();
        if(lod==0){
            stack.pushPose();
            stack.translate(0,1.32,-8.08);
            stack.mulPose(Axis.ZP.rotationDegrees(ship.air.wheel(partial)));
            draw(out,stack,light,WHEEL);
            stack.popPose();
        }
        if(ship.targetBoard()!=0&&lod==0){
            if(ship.wingLane()>0)CapeTargetRenderer.draw(ship,stack,buffers,light);
            else if(!ship.wing())CapeTargetRenderer.cargo(ship,stack,buffers,light,partial);
        }
        stack.popPose();
        super.render(ship,ignoredYaw,partial,stack,buffers,light);
    }
}
