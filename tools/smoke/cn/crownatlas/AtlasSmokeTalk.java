package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;

/** A normal client-side entity interaction, both real dialog buttons, and
 * read-only server observations. Only used by tools/talk.tsv in AtlasSmoke. */
final class AtlasSmokeTalk {
    private static AtlasSmokeTalk run;
    static boolean settle(Minecraft mc,View view){
        if(!view.name().equals("sky_talk_reed"))return false;
        if(run==null)run=new AtlasSmokeTalk();
        return run.tick(mc);
    }

    private enum Phase { APPROACH, GREET, ASK, PHOTO, CLOSE, RESUME, DONE }
    private Phase phase=Phase.APPROACH;
    private UUID uuid;
    private int id,ticks,started;
    private Vec3 feet;
    private Wayfarer actor;
    private record Reading(Vec3 npc,Vec3 player,Wayfarer.Activity activity,boolean speaking){}
    private CompletableFuture<Reading> measurement;
    private Reading halted;
    private CompletableFuture<Boolean> picture;
    private Path path;

    private void next(Phase value){
        started=ticks;phase=value;
    }
    private void measure(Minecraft mc){
        var server=mc.getSingleplayerServer();
        var visitor=mc.player.getUUID();
        measurement=CompletableFuture.supplyAsync(()->{
            var player=server.getPlayerList().getPlayer(visitor);
            check(player!=null&&player.serverLevel()==server.overworld(),"conversation changed world");
            var entity=player.serverLevel().getEntity(uuid);
            check(entity instanceof Wayfarer&&entity.getId()==id&&entity.isAlive(),"server actor replaced");
            var npc=(Wayfarer)entity;
            return new Reading(npc.position(),player.position(),npc.activity(),npc.speakingTo(player));
        },server);
    }
    private Reading reading(boolean talking){
        var r=measurement.join();
        check(feet.distanceToSqr(r.player)<.001,"player moved on server "+feet+" -> "+r.player);
        check(r.speaking==talking&&r.activity==(talking?TALK:WALK),"server conversation state "+r);
        return r;
    }
    private static void click(TravellerClient.Conversation screen,String key){
        String label=TravellerClient.text(key).getString();
        for(var child:screen.children()){
            if(!(child instanceof TravellerClient.Reply button)||!button.getMessage().getString().equals(label))continue;
            int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
            check(button.active&&button.visible&&screen.mouseClicked(x,y,0),"reply not clickable "+label);
            screen.mouseReleased(x,y,0);
            return;
        }
        throw new IllegalStateException("missing reply "+label);
    }
    private void capture(Minecraft mc){
        var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
        path=dir.resolve("atlas-sky_talk_reed-ask.png");
        check(!Files.isSymbolicLink(dir)&&Files.notExists(path,LinkOption.NOFOLLOW_LINKS),"unsafe or existing talk screenshot");
        picture=new CompletableFuture<>();
        Screenshot.grab(mc.gameDirectory,path.getFileName().toString(),mc.getMainRenderTarget(),
                message->picture.complete(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&path.toFile().length()>100));
    }
    private boolean tick(Minecraft mc){
        if(phase==Phase.DONE)return false;
        check(++ticks<550,"talk timeout "+phase+" actor="+(actor==null?"none":actor.position()));
        var visitor=mc.player;
        if(visitor==null||mc.level==null||mc.gameMode==null||mc.getOverlay()!=null)return true;
        if(feet!=null){
            check(feet.distanceToSqr(visitor.position())<.001,"player displaced on client");
            check(mc.level.getEntity(id)==actor&&actor.getUUID().equals(uuid),"client actor replaced");
        }
        int age=ticks-started;
        switch(phase){
            case APPROACH -> {
                if(mc.screen!=null||!visitor.onGround())return true;
                for(var e:mc.level.entitiesForRendering()){
                    if(!(e instanceof Wayfarer m)||!StreetLifeRoutes.NETS.id().equals(m.identity())||m.activity()!=WALK)continue;
                    var d=m.getEyePosition().subtract(visitor.getEyePosition());
                    visitor.setYRot(Mth.approachDegrees(visitor.getYRot(),(float)Math.toDegrees(Math.atan2(-d.x,d.z)),15));
                    visitor.setYHeadRot(visitor.getYRot());
                    visitor.setXRot((float)Math.toDegrees(Math.atan2(-d.y,d.horizontalDistance())));
                    if(visitor.distanceToSqr(m)>2.8*2.8||!(mc.hitResult instanceof EntityHitResult hit)
                            ||hit.getEntity()!=m||!visitor.hasLineOfSight(m))return true;
                    actor=m;uuid=m.getUUID();id=m.getId();feet=visitor.position();
                    check(mc.gameMode.interact(visitor,m,InteractionHand.MAIN_HAND).consumesAction(),"interaction refused");
                    visitor.swing(InteractionHand.MAIN_HAND);
                    log("TALK request actor="+uuid+" body="+id+" npc="+actor.position()+" player="+feet);
                    next(Phase.GREET);
                    break;
                }
            }
            case GREET -> {
                if(!(mc.screen instanceof TravellerClient.Conversation ui)||age<14)return true;
                check(!ui.isPauseScreen()&&actor.activity()==TALK&&ui.getTitle().getString().equals(actor.line("name").getString()),
                        "wrong conversation or paused simulation");
                measure(mc);
                click(ui,"askPort");
                next(Phase.ASK);
            }
            case ASK -> {
                check(mc.screen instanceof TravellerClient.Conversation,"reply closed conversation");
                if(age<25||!measurement.isDone())return true;
                halted=reading(true);
                measure(mc);
                capture(mc);
                next(Phase.PHOTO);
            }
            case PHOTO -> {
                if(!picture.isDone()||!measurement.isDone()||age<8)return true;
                check(picture.join(),"missing dialog photo");
                var now=reading(true);
                check(halted.npc.distanceToSqr(now.npc)<.001,"actor walked through conversation");
                log("TALK held npc="+now.npc+" feet="+now.player+" shot="+path);
                click((TravellerClient.Conversation)mc.screen,"stop");
                next(Phase.CLOSE);
            }
            case CLOSE -> {
                if(mc.screen!=null||actor.activity()!=WALK||actor.distanceToSqr(halted.npc)<4)return true;
                measure(mc);
                next(Phase.RESUME);
            }
            case RESUME -> {
                if(!measurement.isDone())return true;
                var now=reading(false);
                check(now.npc.distanceToSqr(halted.npc)>3&&mc.screen==null,"did not resume walking");
                log("TALK PASS actor="+uuid+" body="+id+" npc="+now.npc+" resumed="+now.npc.distanceTo(halted.npc)
                        +" playerDrift="+feet.distanceTo(now.player)+" ticks="+ticks);
                next(Phase.DONE);
                return false;
            }
            default -> {}
        }
        return true;
    }
}
