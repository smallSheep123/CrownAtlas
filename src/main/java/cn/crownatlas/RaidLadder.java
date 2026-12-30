package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import static cn.crownatlas.RaidLadderPath.*;
import static cn.crownatlas.WindshipRendererMesh.*;
import static cn.crownatlas.BlacktideMesh.*;

/** A hooked rope ladder pays out from the rail. The two eyes remain fixed
 * while the lower end unrolls. Called only during the parallel approach. */
final class RaidLadder {
    private RaidLadder(){}
    private static Face[] ropes(){
        var b=new WindshipRendererMesh();
        for(int s:new int[]{-1,1})b.box(HEMP,0,-.037,.36*s-.036,1,.037,.36*s+.036);
        return b.freeze();
    }
    private static Face[] rung(){
        var b=new WindshipRendererMesh();
        b.box(WOOD,-.051,-.046,-.41,.051,.046,.41);
        for(int s:new int[]{-1,1})b.box(HEMP,-.058,-.057,.36*s-.038,.058,.057,.36*s+.038);
        return b.freeze();
    }
    private static Face[] eyes(){
        var b=new WindshipRendererMesh();
        for(int s:new int[]{-1,1}){
            double z=.36*s;
            b.box(IRON,-.159,.016,z-.056,.18,.14,z+.056);
            b.box(IRON,-.159,-.15,z-.056,-.081,.016,z+.056);
            b.box(IRON,.09,-.057,z-.056,.18,.016,z+.056);
            b.box(LINEN,-.042,.017,z-.061,.049,.146,z+.061);
        }
        return b.freeze();
    }
    private static final Face[] ROPES=ropes(),RUNG=rung(),EYES=eyes();
    static void draw(Windship ship,EscortBoat boat,PoseStack stack,VertexConsumer out,float partial,int light,float progress){
        if(!(progress>0)||boat==null||boat.isRemoved()||boat.company()==0||ship.level()!=boat.level())return;
        int side=boat.side();
        double spread=Math.min(1,progress);
        stack.pushPose();
        stack.translate(side*TOP,HookCast.Y,FORE);
        if(side<0)stack.mulPose(Axis.YP.rotationDegrees(180));
        WindshipRenderer.draw(out,stack,light,EYES);
        stack.mulPose(Axis.ZP.rotation((float)Math.atan2(-HEIGHT,BOTTOM-TOP)));
        stack.pushPose();
        stack.scale((float)(LENGTH*spread),1,1);
        WindshipRenderer.draw(out,stack,light,ROPES);
        stack.popPose();
        for(int i=0;i<RUNGS;i++){
            double at=(i+.5)/RUNGS;
            if(at>spread)break;
            stack.pushPose();
            stack.translate(LENGTH*at,.033,0);
            WindshipRenderer.draw(out,stack,light,RUNG);
            stack.popPose();
        }
        stack.popPose();
    }
}
