package cn.crownatlas;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import static cn.crownatlas.WetRoad.*;

/** One colour-only batch. The original pack still supplies the texture,
 * model, lighting and depth. Polygon offset is a depth bias, not a lift. */
final class WetRoadLayer extends RenderType {
    private static final int BYTES=98304;
    private WetRoadLayer(){
        super("crownatlas_wet_road",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES,
                BYTES,false,false,()->{},()->{});
    }
    private static final RenderType LAYER=RenderType.create("crownatlas_wet_road",
            DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES,BYTES,false,false,
            CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setWriteMaskState(COLOR_WRITE)
                .setDepthTestState(LEQUAL_DEPTH_TEST).setLayeringState(POLYGON_OFFSET_LAYERING)
                .createCompositeState(false));
    private static final MultiBufferSource.BufferSource BATCH=MultiBufferSource.immediate(new BufferBuilder(BYTES));
    private static final float[] X={0,1,1,0,.5f},Z={0,0,1,1,.5f};

    static void draw(RenderLevelStageEvent e,ClientLevel level,WetRoadClient.Patch[] patches,int count,
                     double limit,double poolLimit){
        var eye=e.getCamera().getPosition();
        var m=e.getPoseStack().last().pose();
        float partial=e.getPartialTick();
        float sky=Mth.clamp(level.getSkyDarken(partial),.14f,1);
        float rain=level.getRainLevel(partial);
        int pools=0,drops=0;
        VertexConsumer out=null;
        for(int i=0;i<count;i++){
            var patch=patches[i];
            var pos=patch.pos;
            float x=(float)(pos.getX()-eye.x),y=(float)(pos.getY()-eye.y),z=(float)(pos.getZ()-eye.z);
            float dx=x+.5f,dy=y+patch.top.y(4),dz=z+.5f;
            float d2=dx*dx+dy*dy+dz*dz;
            if(d2>=limit||!WetRoadClient.intact(WetRoadClient.loaded(level,pos.getX(),pos.getZ()),patch))continue;
            float damp=Mth.lerp(partial,patch.previous,patch.damp);
            float weight=damp*attenuation(d2,limit);
            if(weight<.009f)continue;
            if(out==null)out=BATCH.getBuffer(LAYER);
            for(int j=0;j<4;j++){
                corner(out,m,patch,x,y,z,j,weight);
                corner(out,m,patch,x,y,z,4,weight);
                corner(out,m,patch,x,y,z,(j+1)&3,weight);
            }
            if(patch.pool==null||pools>=MAX_POOLS)continue;
            float sheen=poolStrength(damp)*attenuation(d2,poolLimit);
            if(sheen<.01f)continue;
            pools++;
            float surface=y+patch.top.nw();
            pool(out,m,patch.pool,x,surface,z,sky,sheen);
            if(drops<MAX_DROPS&&d2<25&&rain>.20f){
                drops++;
                ripple(out,m,patch.pool,x,surface,z,sky,sheen*rain*attenuation(d2,25),
                        level.getGameTime(),partial);
            }
        }
        if(out!=null)BATCH.endBatch(LAYER);
    }
    private static void corner(VertexConsumer v,Matrix4f m,WetRoadClient.Patch patch,
                               float x,float y,float z,int i,float weight){
        v.vertex(m,x+X[i],y+patch.top.y(i),z+Z[i]).color(4,6,8,Math.round(weight*patch.shades[i])).endVertex();
    }
    // Three bands of reflected sky and a small glint, all on the block
    // texture's 16x16 grid. No permanently black rim, even at grazing angles.
    private static final int[] R={129,139,157,197},G={151,170,187,216},
            B={164,196,208,224},A={74,132,140,115};
    private static void pool(VertexConsumer v,Matrix4f m,Pool p,float x,float y,float z,float sky,float wet){
        for(int i=0;i<p.rows().size();i++){
            Run row=p.rows().get(i);
            int k=row.shade();
            float light=.04f+.96f*sky;
            float opacity=k==0?wet*wet:wet;
            rect(v,m,x+row.x()/16f,y,z+row.z()/16f,x+row.end()/16f,z+(row.z()+1)/16f,
                    Math.round(R[k]*light),Math.round(G[k]*light),Math.round(B[k]*light),Math.round(A[k]*opacity));
        }
    }
    // A drop moves once from a speck through two broken pixel rings. The
    // two possible landing spots are safely inside the cached water mask.
    private static final int[] RX={0, -1,0,1,0, -2,-1,1,2,2,1,-1,-2};
    private static final int[] RZ={0, 0,-1,0,1, -1,-2,-2,-1,1,2,2,1};
    private static void ripple(VertexConsumer v,Matrix4f m,Pool p,float x,float y,float z,float sky,float wet,
                               long ticks,float partial){
        int period=21+((p.seed()>>>19)&15);
        long offset=ticks+p.seed()%period;
        float t=(offset%period)+partial;
        if(t>=9)return;
        int at=((offset/period)&1)==0?p.first():p.second();
        if(at<0)return;
        float u=x+((at&15)+.5f)/16f,w=z+((at>>4)+.5f)/16f;
        for(int ring=0;ring<3;ring++){
            float glow=switch(ring){
                case 0 -> 85*pulse(t,1.25f,1.25f);
                case 1 -> 70*pulse(t,3,2);
                default -> 49*pulse(t,5.75f,3);
            };
            int alpha=Math.round(glow*wet);
            if(alpha<2)continue;
            int start=ring==0?0:ring==1?1:5,end=ring==0?1:ring==1?5:13;
            for(int j=start;j<end;j++){
                float x0=u+(RX[j]-.5f)/32f,z0=w+(RZ[j]-.5f)/32f;
                rect(v,m,x0,y,z0,x0+1/32f,z0+1/32f,Math.round(215*sky),Math.round(234*sky),
                        Math.round(242*sky),alpha);
            }
        }
    }
    private static void rect(VertexConsumer v,Matrix4f m,float x,float y,float z,float ex,float ez,
                             int r,int g,int b,int a){
        v.vertex(m,x,y,z).color(r,g,b,a).endVertex();
        v.vertex(m,x,y,ez).color(r,g,b,a).endVertex();
        v.vertex(m,ex,y,ez).color(r,g,b,a).endVertex();
        v.vertex(m,x,y,z).color(r,g,b,a).endVertex();
        v.vertex(m,ex,y,ez).color(r,g,b,a).endVertex();
        v.vertex(m,ex,y,z).color(r,g,b,a).endVertex();
    }
}
