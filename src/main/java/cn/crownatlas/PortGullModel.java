package cn.crownatlas;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import static java.lang.Math.*;
import static cn.crownatlas.PortGulls.*;

/** One untextured colour batch. The outer wing folds back along the mantle
 * when perched. On a downstroke the wrist lags the upper wing. */
final class PortGullModel extends RenderType {
    private static final int BYTES=49152;
    private PortGullModel(){
        super("crownatlas_port_gulls",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,
                BYTES,false,false,()->{},()->{});
    }
    private static final RenderType LAYER=RenderType.create("crownatlas_port_gulls",
        DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,BYTES,false,false,
        CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
              .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setWriteMaskState(COLOR_DEPTH_WRITE)
              .setDepthTestState(LEQUAL_DEPTH_TEST).createCompositeState(false));
    private static final MultiBufferSource.BufferSource BUFFER=MultiBufferSource.immediate(new BufferBuilder(BYTES));
    private static final int[][] FACES={{0,4,6,2},{1,3,7,5},{0,1,5,4},{2,6,7,3},{0,2,3,1},{4,5,7,6}};
    private static final float[] SHADE={.84f,.84f,.69f,1,.78f,.92f};
    private static final int DOWN=0xF8F6E9,PEARL=0xE2E4DE,SLATE=0xA9B5BB,
            TIP=0x383E49,EYE=0x242023,BEAK=0xF2B843,FOOT=0xD78743;
    private static VertexConsumer out;
    private static float brightness;
    private static int opacity;

    static void flush(){BUFFER.endBatch(LAYER);out=null;}
    private static void box(PoseStack stack,double x0,double y0,double z0,double x1,double y1,double z1,int colour){
        var m=stack.last().pose();
        for(int i=0;i<6;i++){
            float f=brightness*SHADE[i];
            int r=round(f*(colour>>16)),g=round(f*((colour>>8)&255)),b=round(f*(colour&255));
            for(int corner:FACES[i]){
                out.vertex(m,(float)((corner&1)==0?x0:x1),(float)((corner&2)==0?y0:y1),
                        (float)((corner&4)==0?z0:z1)).color(r,g,b,opacity).endVertex();
            }
        }
    }
    static void draw(PoseStack s,double x,double y,double z,double yaw,Pose p,int hand,
                     float light,double alpha,double distance,int id){
        if(out==null)out=BUFFER.getBuffer(LAYER);
        brightness=min(1,light);
        opacity=(int)round(alpha*255);
        boolean close=distance<20,far=distance>=CoastGulls.DETAIL;
        double spread=p.spread;
        int coat=id==FISHER?0xBAB7AB:id==GLIDER?0x8FA1B1:SLATE;
        s.pushPose();
        s.translate(x,y,z);
        s.mulPose(Axis.YP.rotation((float)yaw));
        float size=id==FISHER?.029f:.03125f;
        s.scale(size,size,size);
        s.translate(0,6.8+.33*p.row*sin(p.wing-.6),0);
        s.mulPose(Axis.XP.rotation((float)-p.pitch));
        s.mulPose(Axis.ZP.rotation((float)(hand*p.roll)));
        s.translate(0,-6.8,0);
        // Broad chest, grey saddle, squared tail.
        box(s,-3.25,3.6,-5.3,3.25,9.1,5.1,PEARL);
        if(!far)box(s,-3,8.85,-5.7,3,10.2,2.45,coat);
        box(s,-2.6,6.0,-10.1,2.6,7.6,-5.1,DOWN);
        if(close){
            box(s,-2.65,3.15,-2.3,2.65,4.4,4.4,DOWN);
            box(s,-2.55,6.4,4.8,2.55,9.9,6.4,DOWN);
        }
        if(distance<24&&p.floatOnWater<.42){
            for(int side=-1;side<=1;side+=2){
                double u=side*1.52;
                // The shanks trail under the tail and drop before touchdown.
                s.pushPose();
                s.translate(u,3.85,.3);
                s.mulPose(Axis.XP.rotation((float)(spread*1.44)));
                box(s,-.36,-3.37,-.35,.36,.4,.44,FOOT);
                box(s,-.64,-3.85,-.84,.64,-3.24,1.54,BEAK);
                s.popPose();
            }
        }
        s.pushPose();
        s.translate(0,8.7,4.1);
        s.mulPose(Axis.YP.rotation((float)(hand*p.head)));
        s.mulPose(Axis.XP.rotation((float)(p.peck*1.42)));
        box(s,-2.55,-1.1,-.84,2.55,4.45,4.5,DOWN);
        if(!far)box(s,-.93,.59,4.43,.93,2.01,7.96,BEAK);
        if(close){
            box(s,-.82,.45,7.41,.82,1.5,8.25,0xCC6A34);
            box(s,-.78,.06,4.55,.78,.68,7.44,FOOT);
            box(s,-2.63,1.83,2.24,2.63,3.05,3.38,EYE);
            if(distance<8)box(s,-2.665,2.69,3.01,2.665,2.99,3.31,DOWN);
        }
        s.popPose();
        wing(s,p,1,coat,close,far);
        wing(s,p,-1,coat,close,far);
        s.popPose();
    }
    private static void wing(PoseStack s,Pose p,int side,int coat,boolean close,boolean far){
        double flight=p.spread;
        double beat=p.row*sin(p.wing);
        double shoulder=(.18+.78*beat)*flight;
        double wrist=flight*(-.29-.54*p.row*cos(p.wing));
        s.pushPose();
        s.translate(side*3.28,7.41+flight*.6,3.38-flight*2.1);
        s.mulPose(Axis.YP.rotation((float)(side*(1.49-1.36*flight))));
        s.mulPose(Axis.ZP.rotation((float)(side*shoulder)));
        s.scale((float)(.54+.46*flight),1,(float)(.34+.66*flight));
        if(far){
            // Preserve the wrist and dark tips with a single arm section.
            s.mulPose(Axis.ZP.rotation((float)(side*wrist*.32)));
            box(s,min(0,side*16.6),-1.14,-4.2,max(0,side*16.6),1.25,2.54,coat);
            box(s,min(side*16.4,side*21.4),-.86,-4.35,max(side*16.4,side*21.4),.86,.32,TIP);
            s.popPose();
            return;
        }
        box(s,min(0,side*10),-1.14,-4.2,max(0,side*10),1.25,2.54,coat);
        if(close)box(s,min(0,side*9),-1,-5.27,max(0,side*9),.08,-4,PEARL);
        s.translate(side*9.6,0,0);
        s.mulPose(Axis.ZP.rotation((float)(side*wrist)));
        s.mulPose(Axis.YP.rotation((float)(side*.24*flight)));
        box(s,min(0,side*7),-.95,-3.6,max(0,side*7),.89,2.6,coat);
        box(s,min(side*6.8,side*12),-.8,-2.8,max(side*6.8,side*12),.8,1.2,TIP);
        if(close){
            box(s,min(side*6.8,side*10),-.72,1.08,max(side*6.8,side*10),.71,2.47,TIP);
            box(s,min(side*10.05,side*11.45),-.83,-1.38,max(side*10.05,side*11.45),.83,.15,PEARL);
        }
        s.popPose();
    }
}
