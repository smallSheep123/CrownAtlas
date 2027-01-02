package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/** The two existing western standard bearers carry their own colours, even
 * when their captain falls. The pole rides in a leather socket on the back.
 * Only a live standard gets a lantern at night. No change to world light. */
final class WestStandard extends RenderLayer<RoadFighter,RoadFighterRenderer.Body> {
    private final RenderType staff,flags=RenderType.entityCutout(ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/west_standards.png"));
    private final ModelPart wood,rings,socket,pack,yoke;
    private final BlockRenderDispatcher blocks;
    private final Quaternionf turn=new Quaternionf();
    private final Silk silk=new Silk();

    WestStandard(RoadFighterRenderer parent,ResourceLocation wool,BlockRenderDispatcher blocks){
        super(parent);
        this.blocks=blocks;
        staff=RenderType.entityCutoutNoCull(wool);
        var mesh=new MeshDefinition();
        var root=mesh.getRoot();
        // Dimensions in skin pixels. The two ties meet the first and last
        // fixed vertices of the hoist. A stepped ferrule catches the sun.
        root.addOrReplaceChild("wood",CubeListBuilder.create().texOffs(0,0)
                .addBox(-.62f,-48,-.62f,1.24f,50.75f,1.24f),PartPose.ZERO);
        root.addOrReplaceChild("brass",CubeListBuilder.create().texOffs(0,0)
                .addBox(-.45f,-51,-.45f,.9f,1.6f,.9f)
                .addBox(-1.1f,-49.5f,-1.1f,2.2f,2.1f,2.2f)
                .addBox(-.93f,-46.5f,-.93f,1.86f,1,1.86f)
                .addBox(-.93f,-28.5f,-.93f,1.86f,1,1.86f)
                .addBox(-1.1f,-1,-1.1f,2.2f,.95f,2.2f)
                .addBox(-1.1f,2,-1.1f,2.2f,1,2.2f),PartPose.ZERO);
        root.addOrReplaceChild("pack",CubeListBuilder.create().texOffs(0,0)
                .addBox(-3,3,1.75f,6,6,3.95f)
                .addBox(-3.16f,2.75f,2.1f,6.32f,2.6f,3.85f),PartPose.ZERO);
        root.addOrReplaceChild("leather",CubeListBuilder.create().texOffs(0,0)
                .addBox(-1,-2.5f,-1.45f,2,5.25f,2.45f),PartPose.ZERO);
        root.addOrReplaceChild("yoke",CubeListBuilder.create().texOffs(0,0)
                .addBox(-1,-26.65f,-1,2,2,2)
                .addBox(.45f,-26.32f,-.54f,6.6f,1.1f,1.08f)
                .addBox(5.67f,-25.3f,-.5f,1.16f,1.8f,1),PartPose.ZERO);
        var baked=LayerDefinition.create(mesh,64,64).bakeRoot();
        yoke=baked.getChild("yoke");
        wood=baked.getChild("wood");rings=baked.getChild("brass");
        socket=baked.getChild("leather");pack=baked.getChild("pack");
    }
    static boolean bearer(int banner,int slot,Component name){
        // Every file repeats its six slots. The synced role, not the slot
        // alone, singles out the first file. Never consult a localized name.
        return (banner==3&&(slot==0||slot==1)||banner==4&&(slot==3||slot==5))&&name!=null&&
                name.getContents() instanceof TranslatableContents t&&t.getKey().equals("journey.crownatlas.west.banner");
    }
    static void mount(PoseStack stack,Quaternionf rotation,float lean){
        // Brace on the travel pack. Counter the blade's forward lean at the
        // socket, keeping the shaft behind a turning head during a cut.
        stack.translate(0,5.25f/16,6.5f/16);
        stack.mulPose(rotation.rotationX(-Mth.clamp(.123f+lean,.12f,.48f)));
    }
    // The cap is fixed to the actual pole. The bail below it stays upright
    // as the wearer leans into a cut, with a short fore/aft swing on foot.
    static void hang(PoseStack stack,Quaternionf turn,float lean,float roll,float swing,float motion){
        stack.translate(6.25f/16,-24.95f/16,0);
        stack.mulPose(turn.rotationX(Mth.clamp(.123f+lean,.12f,.48f)-lean));
        stack.mulPose(turn.rotationZ(-roll));
        stack.mulPose(turn.rotationX(Mth.PI+.085f*Mth.sin(swing)*Mth.clamp(motion,0,1)));
        stack.scale(.84f,.84f,.84f);
        stack.translate(-.5,-.935,-.5);
    }
    static int raised(int light,int floor){
        return LightTexture.pack(Math.max(floor,LightTexture.block(light)),LightTexture.sky(light));
    }
    static boolean night(long time,int death,boolean alive){
        return alive&&death==0&&LanternRoad.dark(time);
    }
    @Override public void render(PoseStack stack,MultiBufferSource buffers,int light,RoadFighter mob,
                                 float swing,float amount,float partial,float age,float yaw,float pitch){
        int banner=mob.gateSide();
        if(banner<3||mob.isInvisible()||mob.isRemoved()||!bearer(banner,mob.slot(),mob.getCustomName()))return;
        var body=getParentModel().body;
        var material=buffers.getBuffer(staff);
        stack.pushPose();
        body.translateAndRotate(stack);
        pack.render(stack,material,light,OverlayTexture.NO_OVERLAY,.415f,.245f,.132f,1);
        mount(stack,turn,body.xRot);
        wood.render(stack,material,light,OverlayTexture.NO_OVERLAY,.39f,.22f,.095f,1);
        socket.render(stack,material,light,OverlayTexture.NO_OVERLAY,.29f,.135f,.065f,1);
        rings.render(stack,material,light,OverlayTexture.NO_OVERLAY,1,.70f,.26f,1);
        boolean lit=night(mob.level().getDayTime(),mob.deathTime,mob.isAlive());
        if(lit){
            stack.pushPose();
            try{
                yoke.render(stack,material,raised(light,11),OverlayTexture.NO_OVERLAY,.56f,.42f,.28f,1);
                hang(stack,turn,body.xRot,body.zRot,swing,amount);
                RoadLanternLayer.draw(blocks,stack,buffers,light);
            }finally{stack.popPose();}
        }
        stack.mulPose(turn.rotationY(-.75f*body.yRot));
        float fall=mob.deathTime==0?0:Mth.clamp((mob.deathTime+partial)*.1f,0,1);
        silk.set(banner==3,mob.level().getGameTime(),partial,amount,fall);
        silk.draw(stack.last(),buffers.getBuffer(flags),light,lit);
        stack.popPose();
    }

    /** Reusable mesh, evaluated from world time even after unload. Each
     * strand is integrated from its fixed binding with inextensible links.
     * Ripples lag towards the fly and lower hem. No per-entity simulation. */
    static final class Silk {
        static final int COLUMNS=14,ROWS=3,STRIDE=COLUMNS+1,SIZE=STRIDE*(ROWS+1);
        static final float LENGTH=31.5f/16,HEIGHT=18/16f,TOP=-46/16f;
        final float[] x=new float[SIZE],y=new float[SIZE],z=new float[SIZE];
        private final int[] shade=new int[SIZE],glow=new int[SIZE];
        private float tile;

        void set(boolean grain,long tick,float partial,float motion,float fall){
            // Integer harmonics repeat at the wrap. The opposing files
            // trail on opposite shoulders so both catch the same crosswind.
            float time=((tick&4095)+partial)*(Mth.TWO_PI/4096);
            float speed=Mth.clamp(motion,0,1),wind=1-fall;
            float gust=Mth.sin(23*time);
            float phase=116*time+.3f*Mth.sin(45*time)+(grain?0:.75f);
            float sweep=Mth.lerp(fall,(grain?1:-1)*(.52f+.075f*gust-.06f*speed),-.14f);
            tile=grain?0:.5f;
            for(int row=0;row<=ROWS;row++){
                int i=row*STRIDE;
                float v=(float)row/ROWS;
                x[i]=z[i]=0;y[i]=TOP+v*HEIGHT;
                shade[i]=0xffededed;
                for(int col=1;col<=COLUMNS;col++){
                    i++;
                    float u=(col-.5f)/COLUMNS;
                    float wave=8*u+.48f*v-phase;
                    float fold=Mth.sin(wave),flutter=Mth.sin(2*wave+.45f*v+time*12);
                    float yaw=sweep+wind*((.22f+.14f*speed)*fold+.115f*u*flutter);
                    float dip=wind*(.01f+.16f*u*(1-.7f*speed)+.09f*fold+.045f*u*flutter);
                    float horizontal=(LENGTH/COLUMNS)*Mth.cos(dip);
                    x[i]=x[i-1]+horizontal*Mth.sin(yaw);
                    y[i]=y[i-1]+(LENGTH/COLUMNS)*Mth.sin(dip);
                    z[i]=z[i-1]+horizontal*Mth.cos(yaw);
                    shade[i]=0xff000000|0x010101*(234+(int)(wind*(15*fold+5*flutter)));
                }
            }
        }
        private void vertex(PoseStack.Pose pose,VertexConsumer out,int light,int i,float nx,float ny,float nz){
            float u=(.125f+55.75f*(i%STRIDE)/COLUMNS)/64;
            float v=tile+(.125f+31.75f*(i/STRIDE)/ROWS)/64;
            out.vertex(pose.pose(),x[i],y[i],z[i]).color(shade[i]).uv(u,v)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(glow[i]).normal(pose.normal(),nx,ny,nz).endVertex();
        }
        void draw(PoseStack.Pose pose,VertexConsumer out,int light,boolean lit){
            // Brightest by the lower binding. Preserve brighter surroundings,
            // the parent's sky term and the original daytime shading.
            for(int k=0;k<SIZE;k++)glow[k]=lit?raised(light,10-(k%STRIDE)/4-(ROWS-k/STRIDE)/2):light;
            for(int j=0;j<ROWS;j++)for(int i=0;i<COLUMNS;i++){
                int a=j*STRIDE+i,b=a+1,c=b+STRIDE,d=a+STRIDE;
                float ax=x[b]-x[a],ay=y[b]-y[a],az=z[b]-z[a];
                float bx=x[d]-x[a],by=y[d]-y[a],bz=z[d]-z[a];
                float nx=ay*bz-az*by,ny=az*bx-ax*bz,nz=ax*by-ay*bx;
                float scale=Mth.invSqrt(nx*nx+ny*ny+nz*nz);
                nx*=scale;ny*=scale;nz*=scale;
                // Cutout culling keeps just the lit face of each fold.
                vertex(pose,out,light,a,nx,ny,nz);vertex(pose,out,light,b,nx,ny,nz);
                vertex(pose,out,light,c,nx,ny,nz);vertex(pose,out,light,d,nx,ny,nz);
                vertex(pose,out,light,a,-nx,-ny,-nz);vertex(pose,out,light,d,-nx,-ny,-nz);
                vertex(pose,out,light,c,-nx,-ny,-nz);vertex(pose,out,light,b,-nx,-ny,-nz);
            }
        }
    }
}
