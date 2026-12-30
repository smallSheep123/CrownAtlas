package cn.crownatlas;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Observe actual client entity events, wet clothing and the shared pose.
 * Never invoke a gesture, change equipment or move any of the actors. */
final class AtlasSmokeGreeting {
    static boolean matches(String shot){
        return shot.equals("rain_salute_east")||shot.equals("sky_salute_east")||shot.equals("sky_salute_dark_east");
    }
    static AtlasSmokeGreeting observe(String shot){return matches(shot)?new AtlasSmokeGreeting(shot):null;}
    final String label;
    private final boolean night,wet;
    private final int[] first={-1,-1,-1,-1,-1};
    private int hand=-1,shown,answered;
    private CompletableFuture<Boolean> photo;
    private AtlasSmokeGreeting(String label){
        this.label=label;night=label.contains("_dark_");wet=label.startsWith("rain_");
    }
    void tick(Minecraft mc,int[] actors){
        for(int i=0;i<5;i++){
            if(!(mc.level.getEntity(actors[i]) instanceof Wayfarer w))continue;
            byte code=w.greeting();
            if(code==0)continue;
            check(!night&&!RoadLanternLayer.carried(w)&&PassingThanks.eligible(w,i==4),"occupied hands "+i);
            check(i==4?RoadSalute.nod(code):i<2&&code==(wet?RoadSalute.HOOD:RoadSalute.WAVE),"unexpected gesture "+i+"/"+code);
            int begin=w.tickCount-(int)w.greetedFor(w.tickCount);
            if(first[i]==-1){
                first[i]=begin;
                if(i==4){check(hand!=-1,"unanswered signal");answered++;}
                else{hand=i;shown++;}
                log("SALUTE_START "+label+" actor="+i+" code="+code+" tick="+mc.player.tickCount);
            }
            check(first[i]==begin&&shown==1&&answered<=1,"repeated greeting "+i);
        }
        if(photo!=null||!(mc.level.getEntity(actors[4]) instanceof Wayfarer g))return;
        int who=night?0:hand;
        if(who<0||!(mc.level.getEntity(actors[who]) instanceof Wayfarer w))return;
        if(night){
            if(!RoadLanternLayer.carried(w)||w.activity()!=Wayfarer.Activity.IDLE||w.distanceToSqr(g)>10)return;
        }else{
            if(w.greeting()==0||g.greeting()==0)return;
            float t=w.greetedFor(w.tickCount),reply=g.greetedFor(g.tickCount);
            if(t<13||t>19||reply<5||reply>10)return;
            check(abs(t-reply-RoadSalute.REPLY)<=4&&RainWrap.wearing(w)==wet,"wrong timing/clothing "+t+"/"+reply);
        }
        if(!mc.player.hasLineOfSight(g)||!mc.player.hasLineOfSight(w))return;
        // Model baked once for this measurement, never the live renderer.
        var model=new WayfarerModel(WayfarerModel.definition().bakeRoot());
        model.setupAnim(w,0,0,w.tickCount,0,0);
        float lift=model.leftArm.xRot;
        if(night)check(abs(lift-LanternRoad.elbow(0,0,w.tickCount,true))<.001,"lost lantern grip");
        else check(wet?lift< -2.14:lift< -1.75&&lift> -2.14,"missing sleeve movement "+lift);
        model.setupAnim(g,0,0,g.tickCount,0,0);
        check(abs(model.rightArm.xRot+.42)<.001,"dropped line");
        if(!night)check(abs(model.head.yRot)>.31&&model.head.xRot>.025,"missing acknowledgement");
        log("SALUTE_POSE "+label+" arm="+lift+" yaw="+model.head.yRot+" grasp="+model.rightArm.xRot);
        photo=AtlasSmokePackTurn.capture(mc,label);
    }
    int finish(){
        check(photo!=null&&photo.isDone()&&photo.join()&&shown==(night?0:1)&&answered==shown,
                "no visible exchange "+label+" raised="+shown+" answered="+answered);
        log("SALUTE_OK "+label+" raised="+shown+" answered="+answered+" lamp="+night);
        return 1;
    }
}
