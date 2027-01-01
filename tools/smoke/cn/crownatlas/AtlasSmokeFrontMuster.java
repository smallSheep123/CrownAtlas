package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.ReedMuster.Stage.*;

/** Real civilian walk, oath, call, change of mind, report and reload.
 * Only the three intervening campaigns are shortened, at the public road fork,
 * never an interval during which this character has a personal order. */
public final class AtlasSmokeFrontMuster implements AtlasSmokeRegional {
    private enum Step { WALK,OPEN,FILE,OATH,FREE,EXIT,FORK,CLOCK,APPROACH,ARCH,POST,READ,
        CHOOSE,CANCEL,AGAIN,DECLINE,REFUSED,REPORT,RECEIPT,SAVE,REOPEN,NEUTRAL,DONE }
    private Field chatLog;
    private GuiMessage order;
    private final AtlasSmokeFront first;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final HashSet<UUID> seen=new HashSet<>();
    private final UUID player;
    private final Path save;
    private final String scratch;
    private final long seed;
    private ServerLevel level;
    private Vec3 feet;
    private double distance;
    private long opening,elapsed;
    private UUID batch;
    private volatile Step step=Step.WALK;
    private volatile int wave,orders;
    private volatile boolean signed,called,refused,reported,resumed;
    private volatile AtlasSmokeFreeMarchSave reload;
    private int age,posts=1;

    AtlasSmokeFrontMuster(ServerPlayer p,Path save,String scratch,long seed){
        first=new AtlasSmokeFront(p,true);
        this.save=save;this.scratch=scratch;this.seed=seed;
        level=p.serverLevel();player=p.getUUID();feet=p.position();
    }
    @Override public List<String> frames(){
        return List.of("regional_front_flag","regional_front_muster","regional_muster_oath",
                "regional_muster_free","regional_muster_road","regional_muster_call","regional_muster_choice",
                "regional_muster_cancel","regional_muster_refused","regional_muster_report",
                "regional_muster_once","regional_muster_reopen","regional_muster_neutral");
    }
    // The letter is displayed directly in the local chat component, without
    // a chat packet. Check the actual HUD entry independently of its receipt.
    private void observeNotice(Minecraft mc){
        try{
            if(chatLog==null){
                chatLog=ChatComponent.class.getDeclaredField("allMessages");
                chatLog.setAccessible(true);
            }
            for(Object row:(List<?>)chatLog.get(mc.gui.getChat())){
                if(!(row instanceof GuiMessage line)||line==order||
                        !(line.content().getContents() instanceof TranslatableContents msg)||
                        !msg.getKey().equals("journey.crownatlas.front.call.order"))continue;
                var args=msg.getArgs();var at=ReedGate.post(1);
                check(order==null&&step==Step.CLOCK&&!mc.options.hideGui&&mc.screen==null&&
                        args.length==4&&args[0] instanceof Component who&&who.getString().equals(ReedGateDesk.name(1).getString())&&
                        args[1].equals(at.getX())&&args[2].equals(at.getZ())&&args[3] instanceof Integer seconds&&
                        seconds>=90&&seconds<=150,"unexpected or duplicate personal order");
                order=line;orders++;
                log("MUSTER_NOTICE n="+orders+" step="+step);
            }
        }catch(ReflectiveOperationException e){throw new IllegalStateException("cannot verify the local call",e);}
    }
    private void nextCampaign(ServerPlayer p,ReedFront f,long now){
        var server=level.getServer();
        var home=save.getParent().getParent();
        long left=f.remaining(now);
        check(Boolean.getBoolean("atlas.smoke")&&scratch.startsWith("AtlasQA-")&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getParent().endsWith(".localbuild")&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.resolve("saves").resolve(scratch).equals(save)&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                server.getWorldData().getLevelName().equals(scratch)&&level.getSeed()==seed&&
                server.isSingleplayerOwner(p.getGameProfile())&&RoadCamp.single(level)&&
                signed&&wave>=1&&wave<=3&&orders==0&&f.muster(player).stage()==FREE&&
                f.muster(player).next()==4-wave&&left>0&&left<=ReedFront.MUSTER&&
                p.onGround()&&Math.abs(p.getX()-1109.5)<1&&Math.abs(p.getZ()-41.5)<1,
                "not an uncalled recruit at the isolated QA fork");
        opening=now+left+ReedFront.BATTLE+ReedFront.REST;
        server.getWorldData().overworldData().setGameTime(opening-1);
        check(level.getGameTime()==opening-1,"QA campaign clock");
        log("MUSTER_CLOCK localQA=true world="+scratch+" from="+wave+" batch="+batch+
                " at="+now+" skipped="+(opening-1-now)+" opening="+opening);
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.WALK){first.sample(p);feet=p.position();return;}
        if(reload!=null&&(!reload.done()||p.isRemoved()))return;
        if(reload!=null&&!resumed){
            check(reported&&level!=p.serverLevel()&&feet.distanceToSqr(p.position())<.04,"moved on reload");
            level=p.serverLevel();resumed=true;
        }
        var f=ReedFront.get(level);
        var s=f.service(player,1);
        var m=f.muster(player);
        var b=VoyageBook.get(level);
        double stride=p.position().subtract(feet).horizontalDistance();
        check(level==p.serverLevel()&&player.equals(p.getUUID())&&p.isAlive()&&p.getHealth()==p.getMaxHealth()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&!p.isPassenger()&&p.getInventory().isEmpty()&&stride<1.3&&
                !b.locked()&&b.coins(player)==6&&b.contract(player)==null&&b.escorts.live(player)==null&&
                b.mounts.owned(player)==null&&!f.locked()&&f.allegiance(player)==0&&f.supplied()==0&&
                !f.bows()&&f.phase()==Phase.STANDOFF&&s.merit()==0&&!s.won()&&!s.pending()&&!m.held(),
                "wrong traveller, changed purse, forced enlistment or penalty");
        distance+=stride;feet=p.position();
        long now=level.getGameTime();
        if(batch==null||!batch.equals(f.batch())){
            check(seen.add(f.batch())&&(wave==0||step==Step.CLOCK&&wave<4&&now==opening),
                    "unexpected or repeated campaign");
            batch=f.batch();wave++;
            if(wave>1)log("MUSTER_OPEN wave="+wave+" batch="+batch+" at="+now+" next="+m.next());
        }
        if(!signed&&s.rank()==ReedService.Rank.CIVILIAN){
            check(wave==1&&m.stage()==NONE&&m.reports()==0&&orders==0,"order before oath");return;
        }
        check(s.rank()==ReedService.Rank.RECRUIT&&s.banner()==1,"changed rank or banner");
        if(!signed){
            check(step==Step.FREE&&wave==1,"automatic oath");
            signed=true;
            log("MUSTER_SIGN batch="+batch+" rank=RECRUIT side=1 next="+m.next());
        }
        if(wave<4){
            check(orders==0&&m.stage()==FREE&&m.next()==4-wave&&m.reports()==0,"ordinary campaign was compulsory");
            if(step==Step.CLOCK&&now>=opening+25&&ReedGate.active(level))nextCampaign(p,f,now);
            return;
        }
        check(orders<=1&&m.reports()==(m.stage()==REPORTED?1:0),"duplicate order or receipt");
        if(!called){
            check(step==Step.CLOCK&&m.next()==0&&now-opening<1200,"late summons or wrong campaign");
            if(m.stage()==MAJOR)return;
            check(m.stage()==CALLED&&ReedGate.active(level),"missing acknowledgement");
            elapsed=now-opening;
            called=true;
        }
        if(!refused&&m.stage()==REFUSED){
            check(step==Step.REFUSED,"cancelled refusal was binding");
            refused=true;log("MUSTER_REFUSED batch="+batch+" reports=0 held=false");
        }
        if(!reported&&m.stage()==REPORTED){
            check(refused&&step==Step.RECEIPT,"report before confirmation");
            reported=true;log("MUSTER_REPORT batch="+batch+" reports=1 neutral=true");
        }
        check(m.stage()==(reported?REPORTED:refused?REFUSED:CALLED),"lost decision or penalty after report");
    }
    private void move(Step to){age=0;step=to;}
    private boolean go(Minecraft mc,double z){
        if(walk.go(mc,1109.5,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private static boolean ready(Button b){return b!=null&&b.active&&b.visible;}
    private void click(ReedGateClient ui,Button b,Step to){
        if(!ready(b))return;
        move(to);press(ui,b);
    }
    private void menu(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(age<7||!(mc.screen instanceof ReedGateClient ui))return;
        check(ui.side()==1&&!ui.truce()&&ui.allegiance()==0&&ui.merit()==0&&!ui.muster().held(),"wrong post");
        switch(step){
            case OPEN->click(ui,ui.fileButton(),Step.FILE);
            case FILE->click(ui,ui.enlistButton(),Step.OATH);
            case OATH->{
                if(ready(ui.confirmButton())&&shot.test(mc,"regional_muster_oath"))click(ui,ui.confirmButton(),Step.FREE);
            }
            case FREE->{
                if(!signed||ui.muster().stage()!=FREE)return;
                check(ui.muster().next()==3&&!ready(ui.reportButton())&&!ready(ui.declineButton()),"mandatory first fight");
                if(shot.test(mc,"regional_muster_free")){ui.onClose();move(Step.EXIT);}
            }
            case READ->click(ui,ui.fileButton(),resumed?Step.REOPEN:Step.CHOOSE);
            case CHOOSE->{
                check(ui.muster().stage()==CALLED&&ready(ui.reportButton()),"no call at the issuing post");
                if(ready(ui.declineButton())&&shot.test(mc,"regional_muster_choice"))click(ui,ui.declineButton(),Step.CANCEL);
            }
            case CANCEL->click(ui,ui.backButton(),Step.AGAIN);
            case AGAIN->{
                check(ui.muster().stage()==CALLED&&!refused,"cancellation committed refusal");
                if(ready(ui.declineButton())&&shot.test(mc,"regional_muster_cancel"))click(ui,ui.declineButton(),Step.DECLINE);
            }
            case DECLINE->click(ui,ui.confirmButton(),Step.REFUSED);
            case REFUSED->{
                if(!refused||ui.muster().stage()!=REFUSED)return;
                if(ready(ui.reportButton())&&shot.test(mc,"regional_muster_refused"))click(ui,ui.reportButton(),Step.REPORT);
            }
            case REPORT->{
                if(ready(ui.confirmButton())&&shot.test(mc,"regional_muster_report"))click(ui,ui.confirmButton(),Step.RECEIPT);
            }
            case RECEIPT,REOPEN->{
                if(!reported||ui.muster().stage()!=REPORTED)return;
                check(ui.rank()==ReedService.Rank.RECRUIT&&ui.muster().reports()==1&&!ready(ui.reportButton())&&
                        !ready(ui.declineButton())&&!ready(ui.reviewButton()),"duplicate report or suspended service");
                if(shot.test(mc,resumed?"regional_muster_reopen":"regional_muster_once")){
                    if(resumed)click(ui,ui.backButton(),Step.NEUTRAL);
                    else{ui.onClose();move(Step.EXIT);}
                }
            }
            case NEUTRAL->{
                if(ready(ui.joinButton())&&shot.test(mc,"regional_muster_neutral")){ui.onClose();move(Step.DONE);}
            }
            default->throw new AssertionError("unexpected muster page "+step);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.WALK){
            first.drive(mc,shot);
            if(first.handOverPost())move(Step.OPEN);
            return false;
        }
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        if(step==Step.SAVE){
            if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.MUSTER);
            if(reload.rejoin(mc))move(Step.APPROACH);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        observeNotice(mc);
        if(++age%300==0)log("MUSTER_WAIT step="+step+" wave="+wave+" at="+mc.player.position()+" orders="+orders);
        check(age<1500,"muster timeout "+step);
        switch(step){
            case EXIT->{if(go(mc,65.5))move(Step.FORK);}
            case FORK->{
                if(!go(mc,41.5)||mc.player.getDeltaMovement().horizontalDistance()>.006)return false;
                if(reported)move(Step.SAVE);
                else if(shot.test(mc,"regional_muster_road"))move(Step.CLOCK);
            }
            case CLOCK->{
                check(mc.screen==null&&!mc.options.hideGui,"summons hidden by UI");
                if(called&&orders==1&&shot.test(mc,"regional_muster_call")){
                    log("MUSTER_CALL batch="+batch+" elapsed="+elapsed+" reports=0");
                    move(Step.APPROACH);
                }
            }
            case APPROACH->{if(go(mc,65.5))move(Step.ARCH);}
            case ARCH->{if(go(mc,76.5))move(Step.POST);}
            case POST->{
                var at=ReedGate.post(1);
                if(age>5&&mc.screen==null&&walk.face(mc,at.getX()+.5,at.getY()+.5,at.getZ()+.5)&&
                        mc.hitResult instanceof BlockHitResult hit&&hit.getBlockPos().equals(at)){
                    mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
                    log("MUSTER_POST n="+(++posts)+" side=1 at="+at);
                    move(Step.READ);
                }
            }
            case DONE->{return mc.screen==null&&age>16;}
            default->menu(mc,shot);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var f=ReedFront.get(p.serverLevel());
        check(step==Step.DONE&&wave==4&&seen.size()==4&&orders==1&&called&&refused&&reported&&resumed&&
                reload.done()&&p.onGround()&&posts==3&&distance>120&&f.batch().equals(batch)&&
                f.muster(player).stage()==REPORTED&&f.muster(player).reports()==1&&f.allegiance(player)==0,
                "incomplete military call");
        log("REGIONAL_MUSTER_OK batch="+batch+" waves=4 orders=1 posts=3 reports=1 held=false neutral=true"+
                " merit=0 silver=6 saved=true walkedAfterOath="+distance);
    }
}
