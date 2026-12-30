package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.CoachMesh.*;
import static cn.crownatlas.WindshipRenderer.draw;
import static java.lang.Math.*;

/** The horse and driver are articulated parts of the coach. They never add
 * an actor, a passenger slot or a second collision target to the world. */
@Mod.EventBusSubscriber(modid="crownatlas",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class CoachRenderer extends EntityRenderer<CoachEntity> {
    private static final ResourceLocation SKIN=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/windship/trader.png");
    private static final RenderType DRIVER=RenderType.entityCutoutNoCull(ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/wayfarer/northpost.png"));
    private static final RenderType BAY=RenderType.entityCutoutNoCull(ResourceLocation.fromNamespaceAndPath(
            "minecraft","textures/entity/horse/horse_brown.png"));
    private static final RenderType CHESTNUT=RenderType.entityCutoutNoCull(ResourceLocation.fromNamespaceAndPath(
            "minecraft","textures/entity/horse/horse_chestnut.png"));
    private static final double TEAM=CoachMotion.TEAM-.12;
    private final ModelPart horse,neck,tail,lf,rf,lh,rh;
    private final ModelPart driver,head,body,left,right;

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(CoachTravel.TYPE.get(),CoachRenderer::new);
    }
    private CoachRenderer(EntityRendererProvider.Context context){
        super(context);
        shadowRadius=.79f;
        horse=context.bakeLayer(ModelLayers.HORSE);
        neck=horse.getChild("head_parts");
        tail=horse.getChild("body").getChild("tail");
        lf=horse.getChild("left_front_leg");rf=horse.getChild("right_front_leg");
        lh=horse.getChild("left_hind_leg");rh=horse.getChild("right_hind_leg");
        for(String side:new String[]{"left","right"}){
            horse.getChild(side+"_front_baby_leg").visible=false;
            horse.getChild(side+"_hind_baby_leg").visible=false;
            neck.getChild(side+"_saddle_line").visible=false;
        }
        horse.getChild("body").getChild("saddle").visible=false;
        // Keep only the postman's cap, travelling coat and boots. The
        // driver's box is lower and to one side of the passenger's view.
        driver=WayfarerModel.definition().bakeRoot();
        driver.getAllParts().forEach(part->part.visible=false);
        driver.visible=true;
        head=dress("head","locks","cap");
        body=dress("body","belt","mantle");
        left=dress("left_arm","cuff");right=dress("right_arm","cuff");
        dress("left_leg","boot").setRotation(-1.26f,-.10f,0);
        dress("right_leg","boot").setRotation(-1.26f,.10f,0);
    }
    private ModelPart dress(String name,String... add){
        var part=driver.getChild(name);
        part.visible=true;
        for(String child:add)part.getChild(child).visible=true;
        return part;
    }
    @Override public ResourceLocation getTextureLocation(CoachEntity coach){return SKIN;}
    private static void wheel(PoseStack stack,VertexConsumer out,int light,float distance,
                              int side,boolean front,boolean close){
        float radius=front?FRONT:REAR;
        stack.pushPose();
        stack.translate(side*.825,radius,front?.74:-.74);
        stack.mulPose(Axis.XP.rotation(distance/radius));
        draw(out,stack,light,front?(close?SMALL:SMALL_FAR):(close?BIG:BIG_FAR));
        stack.popPose();
    }
    private static void rein(PoseStack stack,VertexConsumer out,int light,
                             double x,double y,double z,double x2,double y2,double z2){
        double dx=x2-x,dy=y2-y,dz=z2-z;
        double length=hypot(dx,dz);
        stack.pushPose();
        stack.translate(x,y,z);
        stack.mulPose(Axis.YP.rotation((float)atan2(dx,dz)));
        stack.mulPose(Axis.XP.rotation((float)-atan2(dy,length)));
        stack.scale(1,1,(float)hypot(length,dy));
        draw(out,stack,light,REIN);
        stack.popPose();
    }
    private static void leg(ModelPart limb,float angle,float lift){
        limb.xRot=angle;
        limb.y=14-lift;
    }
    @Override public void render(CoachEntity coach,float yaw,float partial,PoseStack stack,
                                 MultiBufferSource buffers,int light){
        var out=buffers.getBuffer(WindshipRenderer.SHEET);
        boolean close=entityRenderDispatcher.distanceToSqr(coach)<38*38;
        float distance=coach.travelled(partial);
        float rolling=Mth.clamp(coach.rolling(partial),0,1);
        float lift=coach.horseLift(partial);
        float age=coach.tickCount+partial;
        // Wheels and diagonal hoof pairs share the actual distance, including
        // partial steps when the road is temporarily obstructed.
        float stride=distance*1.79f;
        float beat=Mth.sin(stride)*rolling,swing=Mth.cos(stride)*rolling;
        float bounce=.037f*abs(beat),nod=.065f*swing+.013f*Mth.sin(age*.074f);
        float sway=.014f*Mth.sin(stride*2)*rolling;
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(-coach.heading(partial)));
        draw(out,stack,light,close?CAR:FAR);
        for(int s=-1;s<=1;s+=2){
            wheel(stack,out,light,distance,s,false,close);
            wheel(stack,out,light,distance,s,true,close);
        }
        double up=lift+bounce+.14,reach=TEAM+.49-.88;
        stack.pushPose();
        stack.translate(0,.81,.88);
        stack.mulPose(Axis.XP.rotation((float)-atan2(up,reach)));
        stack.scale(1,1,(float)hypot(up,reach));
        draw(out,stack,light,HITCH);
        stack.popPose();
        if(close){
            // Two reins run from the wrists, outside the collar, to the
            // moving bit. Keep their ends attached on steep approaches.
            double bitHeight=lift+bounce+1.25+.276*cos(nod)-.522*sin(nod);
            double bitZ=TEAM+.975*(.75+.522*cos(nod)+.276*sin(nod));
            for(int s=-1;s<=1;s+=2){
                double cheek=s*.437,rise=lift+bounce+1.456;
                rein(stack,out,light,.375+s*.19,1.59+sway,1.512,cheek,rise,TEAM+.43);
                rein(stack,out,light,cheek,rise,TEAM+.43,s*.178,bitHeight,bitZ);
            }
        }
        stack.pushPose();
        stack.translate(0,lift+bounce,TEAM);
        draw(out,stack,light,HARNESS);
        neck.xRot=.523599f+nod;
        tail.yRot=.215f*beat+.108f*Mth.sin(age*.099f);
        leg(lf,-beat*.55f,1.8f*max(0,swing));
        leg(rh,-beat*.48f,1.4f*max(0,swing));
        leg(rf,beat*.55f,1.8f*max(0,-swing));
        leg(lh,beat*.48f,1.4f*max(0,-swing));
        stack.translate(0,1.5,0);
        stack.scale(1.12f,-1,-.975f);
        var coat=min(coach.from(),coach.to())==0?BAY:CHESTNUT;
        horse.render(stack,buffers.getBuffer(coat),light,OverlayTexture.NO_OVERLAY);
        stack.popPose();
        stack.pushPose();
        stack.translate(.375,1.944+sway,1);
        stack.scale(.91f,-.91f,-.91f);
        body.xRot=-.068f+sway;
        head.xRot=.048f*beat;
        head.yRot=.125f*Mth.sin(age*.043f);
        left.setRotation(-1.10f+sway,.20f,.018f);
        right.setRotation(-1.10f-sway,-.20f,-.018f);
        driver.render(stack,buffers.getBuffer(DRIVER),light,OverlayTexture.NO_OVERLAY);
        stack.popPose();
        stack.popPose();
        super.render(coach,yaw,partial,stack,buffers,light);
    }
}
