package cn.crownatlas;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Extend the same observer through an ordinary road question. The rest
 * of the trip still has to pass the original load and return assertions. */
final class AtlasSmokePackTalk {
    private int held,turn,steps,when;
    private Vec3 first,last;
    private float start;
    private boolean resumed;
    private int age;
    private CompletableFuture<Boolean> shot;
    private enum Stage { APPROACH, GREET, ASK, PHOTO, CLOSE, DONE }
    private Stage stage=Stage.APPROACH;

    void sample(ServerPlayer p,Wayfarer guide,PackMule mule,int offset){
        if(resumed)return;
        if(guide.busy()){
            check(guide.speakingTo(p)&&guide.activity()==TALK&&offset<0&&mule.grain(),"wrong speaker or load");
            if(held++==0){
                first=guide.position();last=mule.position();when=offset;
                start=PackRoad.at(PackRoad.back()+offset,0,0).guide().yaw();
                log("PACK_TALK_WAIT guest="+p.position()+" handler="+first+" mule="+last+" offset="+when);
            }
            check(stopped(guide,mule)&&offset==when,"feet or schedule moved during dialog");
            if(held>=16){
                float face=(float)toDegrees(atan2(guide.getX()-p.getX(),p.getZ()-guide.getZ()));
                check(abs(Mth.wrapDegrees(start-face))>95&&abs(Mth.wrapDegrees(guide.yBodyRot-face))<4,
                        "not facing the visitor "+guide.yBodyRot+" target="+face+" start="+start);
            }
        }else if(held>0){
            if(offset==when){
                check(stopped(guide,mule)&&++turn<=22&&mule.grain(),"failed to turn back");
            }else{
                steps++;
                check(guide.activity()==WALK&&mule.grain()&&offset==when+steps&&
                        abs(Mth.wrapDegrees(guide.getYRot()-start))<10,"handler left backwards");
                resumed=guide.position().distanceTo(first)>1.25&&mule.position().distanceTo(last)>1.25;
            }
        }else check(offset<0,"missed passing handler");
    }
    private boolean stopped(Wayfarer a,PackMule b){
        return a.position().distanceToSqr(first)<.0001&&b.position().distanceToSqr(last)<.0001;
    }

    boolean client(Minecraft mc,Wayfarer a,PackMule b,int photos){
        if(stage==Stage.DONE)return false;
        if(photos==0||a.getX()<764.1)return false;
        var p=mc.player;
        check(++age<210&&a.getX()<767.8&&b.grain(),"question timeout "+stage+" "+a.position());
        switch(stage){
            case APPROACH -> {
                var d=a.getEyePosition().subtract(p.getEyePosition());
                float yaw=(float)toDegrees(atan2(-d.x,d.z));
                p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,16));
                p.setYHeadRot(p.getYRot());
                p.setXRot((float)toDegrees(atan2(-d.y,d.horizontalDistance())));
                if(a.getX()<765.55||mc.gameMode==null||mc.screen!=null||!p.onGround()||
                        p.distanceToSqr(a)>2.8*2.8||!(mc.hitResult instanceof EntityHitResult hit)||
                        hit.getEntity()!=a||!p.hasLineOfSight(a))break;
                check(mc.gameMode.interact(p,a,InteractionHand.MAIN_HAND).consumesAction(),"question refused");
                p.swing(InteractionHand.MAIN_HAND);
                age=0;stage=Stage.GREET;
            }
            case GREET -> {
                if(!(mc.screen instanceof TravellerClient.Conversation ui)||age<20)break;
                check(!ui.isPauseScreen()&&ui.talkingTo(a)&&a.activity()==TALK&&
                        ui.getTitle().getString().equals(TravellerClient.text("muleteer.name").getString()),"wrong dialog");
                AtlasSmokeTalk.click(ui,"askMuleWay");
                age=0;stage=Stage.ASK;
            }
            case ASK -> {
                if(age<12)break;
                float aim=(float)toDegrees(atan2(a.getX()-p.getX(),p.getZ()-a.getZ()));
                check(mc.screen instanceof TravellerClient.Conversation&&abs(Mth.wrapDegrees(aim-a.yBodyRot))<7,"client aim");
                shot=AtlasSmokePackTurn.capture(mc,"talk");
                age=0;stage=Stage.PHOTO;
            }
            case PHOTO -> {
                if(!shot.isDone()||age<12)break;
                check(shot.join(),"no question photo");
                AtlasSmokeTalk.click((TravellerClient.Conversation)mc.screen,"stop");
                age=0;stage=Stage.CLOSE;
            }
            case CLOSE -> {
                if(mc.screen==null&&a.activity()==WALK){stage=Stage.DONE;return false;}
            }
        }
        return true;
    }
    int finish(){
        check(stage==Stage.DONE&&held>=35&&turn>6&&resumed,"incomplete question "+stage+" held="+held+" turn="+turn);
        log("PACK_TALK_END held="+held+" turn="+turn+" steps="+steps+" resumed=true");
        return 1;
    }
}
