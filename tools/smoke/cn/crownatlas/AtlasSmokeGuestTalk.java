package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Board, follow the real guest to the starboard aisle, ask one question
 * while both people ride the deck, and walk back to the helm. */
final class AtlasSmokeGuestTalk {
    interface Walk { boolean at(double x,double z); }
    interface Camera { boolean take(Minecraft mc,String name); }
    private int phase,held;
    private Wayfarer traveller;
    private double opened,playerU,playerV,max;
    private boolean clicked;
    private double facing;
    private void next(){phase++;held=0;}

    boolean meet(Minecraft mc,Windship ship,double metres,Walk walk,Camera photos){
        if(phase==7)return true;
        check(++held<400,"missed onboard conversation phase "+phase+" player="+mc.player.position());
        if(phase==0){
            if(metres>=7&&walk.at(1.22,1.16))next();
            return false;
        }
        if(phase==6){
            if(walk.at(-1.44,.27))next();
            return false;
        }
        var player=mc.player;
        if(traveller==null){
            for(var e:mc.level.entitiesForRendering())
                if(e instanceof Wayfarer w&&ShipGuest.ID.equals(w.identity()))traveller=w;
        }
        check(traveller!=null&&traveller.isAlive()&&ship.aboard(traveller),"no passenger to talk to");
        var f=ship.frame();
        var aim=traveller.position().add(0,1.11,0).subtract(player.getEyePosition());
        if(phase==1){
            if(!walk.at(1.34,3.18))return false;
            next();
        }
        player.setYRot((float)toDegrees(atan2(-aim.x,aim.z)));
        player.setYHeadRot(player.getYRot());
        player.setXRot((float)-toDegrees(atan2(aim.y,aim.horizontalDistance())));
        if(phase==2){
            if(held<12||!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=traveller||
                    !player.hasLineOfSight(traveller)||player.distanceTo(traveller)>2.94)return false;
            if(!clicked){
                if(!photos.take(mc,"mabel"))return false;
                clicked=true;
            }
            opened=metres;playerU=f.u(player.getX(),player.getZ());playerV=f.v(player.getX(),player.getZ());
            check(mc.gameMode.interact(player,traveller,InteractionHand.MAIN_HAND).consumesAction(),"conversation refused");
            next();return false;
        }
        double drift=hypot(f.u(player.getX(),player.getZ())-playerU,f.v(player.getX(),player.getZ())-playerV);
        max=Math.max(max,drift);
        check(max<.10&&ship.aboard(player),"dialogue shifted feet "+max);
        if(phase==3){
            if(!(mc.screen instanceof TravellerClient.Conversation ui)||held<14)return false;
            check(!ui.isPauseScreen()&&traveller.activity()==Wayfarer.Activity.TALK&&
                    ui.getTitle().getString().equals(traveller.line("name").getString()),"wrong conversation");
            AtlasSmokeTalk.click(ui,"guest.question");
            next();return false;
        }
        if(phase==4){
            check(mc.screen instanceof TravellerClient.Conversation,"interrupted answer");
            if(held<35||metres-opened<5||!photos.take(mc,"mabel_answer"))return false;
            var ui=(TravellerClient.Conversation)mc.screen;
            for(var child:ui.children()){
                if(child instanceof TravellerClient.Reply button&&button.active&&button.visible)
                    check(!button.getMessage().getString().equals(TravellerClient.text("guest.question").getString()),
                            "repeated question after answer");
            }
            double toward=toDegrees(atan2(traveller.getX()-player.getX(),player.getZ()-traveller.getZ()));
            facing=abs(net.minecraft.util.Mth.wrapDegrees(traveller.yBodyRot-toward));
            double gaze=abs(net.minecraft.util.Mth.wrapDegrees(traveller.getYHeadRot()-toward));
            check(facing<8&&gaze<8,"passenger speaking to the rail "+facing+" head="+gaze);
            log("GUEST_GAZE head="+gaze+" torso="+facing);
            AtlasSmokeTalk.click(ui,"stop");
            next();return false;
        }
        if(mc.screen!=null||traveller.activity()==Wayfarer.Activity.TALK||held<9)return false;
        check(traveller.activity()==Wayfarer.Activity.IDLE||traveller.activity()==Wayfarer.Activity.WALK,"no return to day");
        log("GUEST_DIALOGUE travelled="+(metres-opened)+" heldDrift="+max+" facing="+facing+" resumed="+traveller.activity());
        next();return false;
    }
    boolean done(){return phase==7;}
}
