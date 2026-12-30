package cn.crownatlas;

import net.minecraft.world.entity.HumanoidArm;
import static net.minecraft.util.Mth.*;

/** Only the two walkers on the northern road. Keep the ordinary hand
 * attachment and the vanilla stride, including the lantern override. */
final class NorthLoad {
    private NorthLoad(){}
    static void move(WayfarerModel rig,Wayfarer actor,float stride,float speed,float age){
        boolean post=NorthWay.POST.equals(actor.identity());
        if(!post&&!NorthWay.PACK.equals(actor.identity()))return;
        if(!actor.isAlive()||actor.isSwimming()||actor.isPassenger()||actor.getMainArm()!=HumanoidArm.RIGHT||
                !actor.getOffhandItem().isEmpty()||rig.attackTime>0||actor.isUsingItem())return;
        var action=actor.activity();
        if(action!=Wayfarer.Activity.WALK&&action!=Wayfarer.Activity.WORK)return;
        float t=actor.actingFor(age),blend=clamp(t*.125f,0,1);
        float breath=sin(age*.103f);
        var r=rig.rightArm;
        var l=rig.leftArm;
        if(action==Wayfarer.Activity.WORK){
            float check=clamp(t/17,0,1)*(1-clamp((t-83)*.06f,0,1));
            // Check the dispatch against the packet, or snug a cord twice.
            float pull=sin(t*.26f)*.16f;
            rig.head.xRot=lerp(blend,rig.head.xRot,.21f+.12f*check);
            rig.body.xRot+=blend*(post?.028f:.09f);
            r.setRotation(lerp(blend,r.xRot,post?-1.02f-.35f*check:-.91f-pull),-.23f,.095f);
            l.setRotation(lerp(blend,l.xRot,post?-.72f-.46f*check:-.96f+pull),.264f,-.086f);
            return;
        }
        float step=cos(stride*.6662f)*clamp(speed*2,0,1);
        if(post){
            // Keep the sealed packet under the near edge of the coat.
            // The free arm and both legs keep the original walking cycle.
            r.setRotation(lerp(blend,r.xRot,-.73f-.072f*step),lerp(blend,r.yRot,-.28f),.067f);
            rig.body.yRot+=blend*.05f;
        }else{
            // Lean into a high pack. The right hand plants the walking
            // stick while the left hand takes the weight at the strap.
            rig.poleStep=step*blend;
            rig.poleLift=Math.max(0,sin(stride*.6662f))*clamp(speed*2,0,1)*blend;
            rig.body.xRot+=.084f*blend;
            rig.body.zRot+=blend*(.029f+.017f*step);
            r.setRotation(lerp(blend,r.xRot,-.54f+.31f*step),.048f,.184f);
            l.setRotation(lerp(blend,l.xRot,-.72f+.028f*breath),.36f,-.063f);
        }
    }
}
