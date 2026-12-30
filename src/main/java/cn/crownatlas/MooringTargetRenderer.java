package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import static cn.crownatlas.MooringMesh.*;
import static cn.crownatlas.WindshipRenderer.draw;

/** The line's anchor and the pickup share the same interpolated frame.
 * The skiff floor stays level with the actual Wayfarer's feet. */
public final class MooringTargetRenderer extends EntityRenderer<MooringTarget> {
    private static final ResourceLocation SKIN=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/windship/trader.png");
    public MooringTargetRenderer(EntityRendererProvider.Context context){
        super(context);
        shadowRadius=0;
    }
    @Override public ResourceLocation getTextureLocation(MooringTarget target){return SKIN;}

    @Override public boolean shouldRender(MooringTarget target,Frustum frustum,double x,double y,double z){
        if(target.distanceToSqr(x,y,z)>112*112)return false;
        // The target can leave the screen while the catch is still in view.
        var box=new AABB(target.getX()-3,target.getY()-.6,target.getZ()-3,
                target.getX()+3,target.getY()+5,target.getZ()+3);
        if(target.tow(0)>=0){
            var ship=target.source();
            if(ship!=null)box=box.minmax(new AABB(ship.getX()-5,ship.getY(),ship.getZ()-5,
                    ship.getX()+5,ship.getY()+7,ship.getZ()+5));
        }
        return frustum.isVisible(box);
    }
    private static ShipFrame frame(Entity e,float partial){
        return ShipFrame.of(Mth.lerp(partial,e.xOld,e.getX()),Mth.lerp(partial,e.zOld,e.getZ()),
                Mth.rotLerp(partial,e.yRotO,e.getYRot()));
    }
    private static void cable(PoseStack stack,VertexConsumer out,int light,MooringRig.Pose rig){
        if(rig.hook()==null||rig.phase()<=0||rig.phase()>=2)return;
        var q=new Quaternionf();
        var a=rig.hand();
        for(int i=1;i<=MooringRig.STEPS;i++){
            var c=rig.line((double)i/MooringRig.STEPS);
            float x=c.x()-a.x(),y=c.y()-a.y(),z=c.z()-a.z();
            float length=Mth.sqrt(x*x+y*y+z*z);
            if(length>.0001f){
                stack.pushPose();
                stack.translate(a.x(),a.y(),a.z());
                stack.mulPose(q.rotationTo(1,0,0,x,y,z));
                float width=rig.width(i);
                stack.scale(length,width,width);
                draw(out,stack,light,LINE);
                stack.popPose();
            }
            a=c;
        }
        stack.pushPose();
        stack.translate(a.x(),a.y(),a.z());
        float unroll=Math.min(1,rig.phase());
        stack.mulPose(Axis.ZP.rotationDegrees(-270*(1-unroll)));
        draw(out,stack,light,HOOK);
        stack.popPose();
    }
    @Override public void render(MooringTarget target,float ignoredYaw,float partial,PoseStack stack,
                                 MultiBufferSource buffers,int light){
        int lod=entityRenderDispatcher.distanceToSqr(target)<32*32?0:1;
        boolean boat=target.fishing();
        float age=target.tickCount+partial,t=target.tow(partial);
        float bob=boat?0:.041f*Mth.sin(age*.128f);
        var ship=target.source();
        var hand=ship==null?null:MooringRig.fairlead(frame(target,partial),frame(ship,partial),target.side());
        var rig=MooringRig.at(boat,target.side(),hand,t,bob);
        var out=buffers.getBuffer(WindshipRenderer.SHEET);
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial,target.yRotO,target.getYRot())));
        stack.pushPose();
        stack.translate(0,bob,0);
        draw(out,stack,light,boat?SKIFF[lod]:WOOD[lod]);
        draw(out,stack,LightTexture.FULL_BRIGHT,boat?BOW:FLARE);
        if(boat){
            // The sail moves around its lashed upper edge, not the hull.
            stack.translate(0,3.81,MooringRig.MAST);
            stack.mulPose(Axis.ZP.rotationDegrees(2.9f*Mth.sin(age*.107f)));
            float filled=Mth.clamp((t-1.6f)*2.5f,0,1);
            stack.scale(1,.61f+filled*.39f,1);
            stack.translate(0,-3.81,-MooringRig.MAST);
            draw(out,stack,light,SAILS[lod]);
        }else{
            stack.translate(.58,MooringRig.FLAG,-.805);
            stack.mulPose(Axis.YP.rotationDegrees(64+9*Mth.sin(age*.168f)));
            draw(out,stack,light,TAIL);
        }
        stack.popPose();
        // Do not leave a second package aboard the skiff once the line takes it.
        if(!target.safe()&&(hand!=null||t<1.2f)){
            var p=rig.base();
            stack.pushPose();
            stack.translate(p.x(),p.y(),p.z());
            draw(out,stack,light,boat?BASKET[lod]:BALE[lod]);
            stack.popPose();
        }
        cable(stack,out,light,rig);
        stack.popPose();
        super.render(target,ignoredYaw,partial,stack,buffers,light);
    }
}
