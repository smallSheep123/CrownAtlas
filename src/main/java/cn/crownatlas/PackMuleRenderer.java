package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ChestedHorseModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ChestedHorseRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import static java.lang.Math.*;

/** Use the native articulated ears, tail, legs, and grazing pose. The
 * bags are model parts: no chest, leash knot, item or inventory exists. */
public final class PackMuleRenderer extends ChestedHorseRenderer<PackMule> {
    private static final ResourceLocation COAT=ResourceLocation.fromNamespaceAndPath("minecraft","textures/entity/horse/mule.png");
    public PackMuleRenderer(EntityRendererProvider.Context context){
        super(context,.92f,ModelLayers.MULE);
        addLayer(new Bags(this));
    }
    @Override public ResourceLocation getTextureLocation(PackMule mule){return COAT;}
    private static final class Bags extends RenderLayer<PackMule,ChestedHorseModel<PackMule>>{
        private static ResourceLocation cloth(String material){
            return ResourceLocation.fromNamespaceAndPath("minecraft","textures/block/"+material+".png");
        }
        private static final ResourceLocation RED=cloth("red_wool"),BLUE=cloth("cyan_wool"),
                STRAPS=cloth("brown_wool"),ROPE=cloth("yellow_terracotta"),CANVAS=cloth("white_wool"),
                GREEN=cloth("moss_block");
        private final ModelPart flap,band,cargo,brace,folded,ties;
        private static ModelPart bake(CubeListBuilder model){
            var mesh=new MeshDefinition();
            mesh.getRoot().addOrReplaceChild("cloth",model,PartPose.ZERO);
            return LayerDefinition.create(mesh,64,32).bakeRoot();
        }
        Bags(PackMuleRenderer renderer){
            super(renderer);
            var bags=CubeListBuilder.create().texOffs(0,0).addBox(-5.3f,2.4f,-6,10.6f,1.12f,13);
            var seams=CubeListBuilder.create().texOffs(1,1).addBox(-5.47f,2.18f,-3.4f,10.94f,11.3f,1.7f);
            var knots=CubeListBuilder.create().texOffs(0,0);
            var stock=CubeListBuilder.create().texOffs(0,0).addBox(-4,-1.7f,-3,8,4.15f,6);
            var cloth=CubeListBuilder.create().texOffs(0,0).addBox(-5.3f,2.4f,-6,10.6f,1.12f,13);
            var cinch=CubeListBuilder.create().texOffs(0,0);
            for(int sign:new int[]{-1,1}){
                float x=sign<0?-10.6f:4.7f;
                float fold=sign<0?-7.45f:4.75f;
                cloth.addBox(fold,3.29f,-5,2.7f,5.05f,10.83f)
                        .addBox(fold-.08f,2.91f,-5.2f,2.86f,1.72f,11.18f);
                for(float z:new float[]{-3.37f,3.31f})
                    cinch.addBox(fold-.17f,2.58f,z,3.04f,5.93f,.78f);
                bags.addBox(x,4,-5.25f,5.9f,7.1f,12)
                        .addBox(x-.15f,3.35f,-5.48f,6.2f,2.96f,12.49f);
                stock.addBox(x+.32f,1.7f,-4.69f,5.26f,1.92f,10.9f);
                seams.addBox(x-.09f,10.3f,-5.32f,6.08f,1.01f,12.18f);
                for(float z:new float[]{-3.44f,3.48f}){
                    seams.addBox(x-.29f,1.57f,z,6.48f,9.76f,1.05f);
                    knots.addBox(sign<0?-11.14f:10.58f,5.26f,z-.26f,.56f,1.17f,1.58f);
                }
                seams.addBox(sign*2.51f-.4f,-1.88f,-3.12f,.8f,4.4f,6.24f);
            }
            flap=bake(bags);band=bake(seams);brace=bake(knots);cargo=bake(stock);
            folded=bake(cloth);ties=bake(cinch);
        }
        private void draw(ModelPart part,ResourceLocation tex,PoseStack pose,MultiBufferSource out,int light){
            part.render(pose,out.getBuffer(RenderType.entityCutoutNoCull(tex)),light,OverlayTexture.NO_OVERLAY);
        }
        @Override public void render(PoseStack pose,MultiBufferSource out,int light,PackMule mule,
                float stride,float speed,float partial,float age,float yaw,float pitch){
            pose.pushPose();
            pose.translate(0,.012*Mth.sin(stride*.6662f)*Math.min(1,speed*4),0);
            // The older pack train trades a second kind of goods. Only
            // that pair may show the green load on its return journey.
            if(!mule.grain()&&(!(mule.level().getEntity(mule.handler()) instanceof Wayfarer w)||
                    !PackRoad.GUIDE.equals(w.identity()))){
                draw(folded,BLUE,pose,out,light);
                draw(ties,STRAPS,pose,out,light);
            }else{
                draw(flap,mule.grain()?RED:BLUE,pose,out,light);
                draw(cargo,mule.grain()?CANVAS:GREEN,pose,out,light);
                draw(band,STRAPS,pose,out,light);
                draw(brace,ROPE,pose,out,light);
            }
            pose.popPose();
        }
    }

    @Override public void render(PackMule mule,float yaw,float partial,PoseStack pose,MultiBufferSource out,int light){
        super.render(mule,yaw,partial,pose,out,light);
        if(!(mule.level().getEntity(mule.handler()) instanceof Wayfarer handler)||!handler.isAlive()||
                !mule.isAlive()||handler.isInvisible()||mule.isInvisible()||handler.distanceToSqr(mule)>16)return;
        boolean trader=BridgeParty.is(handler.identity())&&handler.hauling();
        if(!trader&&!PackRoad.GUIDE.equals(handler.identity()))return;
        var offset=handler.getPosition(partial).subtract(mule.getPosition(partial));
        double a=toRadians(Mth.rotLerp(partial,mule.yBodyRotO,mule.yBodyRot));
        double b=toRadians(Mth.rotLerp(partial,handler.yBodyRotO,handler.yBodyRot));
        double lower=mule.getEatAnim(partial);
        double along=.88+.24*lower,side=0,y=1.32-1.02*lower;
        if(trader){
            // He follows behind after unloading. Take the line from the
            // rear cinch then, passing around the flank during the turn.
            double front=-sin(a)*offset.x+cos(a)*offset.z;
            double across=-cos(a)*offset.x-sin(a)*offset.z;
            double back=Mth.clamp((.86-front)/1.45,0,1);
            along=Mth.lerp(back,along,-.39);
            side=back*Mth.clamp(across+.42,-.48,.48)+copySign(1.8*back*(1-back),across);
            y=Mth.lerp(back,y,1.055);
        }
        double x=-sin(a)*along-cos(a)*side,z=cos(a)*along-sin(a)*side;
        boolean checking=handler.activity()==Wayfarer.Activity.WORK;
        double hand=checking?.42:.18;
        double dx=offset.x-.34*cos(b)-hand*sin(b)-x;
        double dz=offset.z-.34*sin(b)+hand*cos(b)-z;
        double dy=offset.y+(checking?1.03:.87)-y;
        var line=out.getBuffer(RenderType.leash());var at=pose.last().pose();
        // Return along the cord with a crossed strip, joined by a fold at
        // the hand. The dark twist remains legible against bright bedding.
        for(int pass=0;pass<2;pass++)for(int j=0;j<=16;j++){
            int i=pass==0?j:16-j;
            double f=i/16.0;
            float px=(float)(x+f*dx),pz=(float)(z+f*dz),py=(float)(y+f*dy-.84*f*(1-f));
            int shade=(i&1)==0?0:25;
            for(int k=-1;k<=1;k+=2){
                float h=k*.019f;
                line.vertex(at,px+(pass==0?h:0),py+h,pz+(pass==0?0:h))
                        .color(178-shade,136-shade,75-shade,255).uv2(light).endVertex();
            }
        }
    }
}
