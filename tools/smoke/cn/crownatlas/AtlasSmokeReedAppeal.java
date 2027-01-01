package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.ReedMuster.Stage.*;

/** Walk and enlist at the original post, then test the actual north desk,
 * reload and return to the post. Only prior history is modelled (see fixture). */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeReedAppeal implements AtlasSmokeRegional {
    private enum Step { WALK,OPEN,FILE,OATH,SIGNED,EXIT,FORK,HISTORY,TABLE,ASK,CONFIRM,RESTORED,
        SAVE,RETURN,APPROACH,ARCH,POST,REOPEN,CHECK,DONE }
    private static volatile AtlasSmokeReedAppeal active;
    private final AtlasSmokeFront first;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID who;
    private final Path save;
    private final String scratch;
    private final long seed;
    private ServerLevel level;
    private Vec3 feet;
    private double distance;
    private volatile Step step=Step.WALK;
    private volatile boolean enlisted,restored,resumed;
    private volatile UUID batch;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile int hints,reviews,results;
    private int age;
    AtlasSmokeReedAppeal(ServerPlayer p,Path save,String scratch,long seed){
        first=new AtlasSmokeFront(p,true);
        level=p.serverLevel();who=p.getUUID();feet=p.position();
        this.save=save;this.scratch=scratch;this.seed=seed;
    }
    @Override public List<String> frames(){
        return List.of("regional_front_flag","regional_front_muster","regional_appeal_oath",
                "regional_appeal_hint","regional_appeal_desk","regional_appeal_review",
                "regional_appeal_restored","regional_appeal_reopen");
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var run=active;
        if(run==null||!(e.getMessage().getContents() instanceof TranslatableContents msg)||
                !msg.getKey().startsWith("journey.crownatlas.front.relief."))return;
        switch(msg.getKey().substring(msg.getKey().lastIndexOf('.')+1)){
            case "hint" -> run.hints++;
            case "review" -> run.reviews++;
            case "restored" -> run.results++;
            default -> throw new AssertionError("unexpected relief action "+msg.getKey());
        }
    }
    // The old muster route already verifies the live notice and reporting.
    // Here model a past campaign in the disposable QA world only. Run the
    // real history, promotion, refusal, observation and penalty rules, do
    // not insert a suspended flag, change the player's purse or move them.
    private void fixture(ServerPlayer p,ReedFront f,long now){
        var server=level.getServer();
        var home=save.getParent().getParent();
        long left=f.remaining(now);
        check(Boolean.getBoolean("atlas.smoke")&&scratch.startsWith("AtlasQA-")&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getParent().endsWith(".localbuild")&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.resolve("saves").resolve(scratch).equals(save)&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                server.getWorldData().getLevelName().equals(scratch)&&level.getSeed()==seed&&
                server.isSingleplayerOwner(p.getGameProfile())&&RoadCamp.single(level)&&enlisted&&
                batch==null&&left>0&&left<=ReedFront.MUSTER&&p.onGround()&&
                Math.abs(p.getX()-1109.5)<1&&Math.abs(p.getZ()-41.5)<1,"not the isolated Reed fork");
        var initial=f.batch();
        long war=now+left,cycle=ReedFront.MUSTER+ReedFront.BATTLE+ReedFront.REST;
        long call=war-ReedFront.MUSTER+3*cycle;
        long deadline=call+ReedFront.MUSTER,end=deadline+ReedFront.BATTLE;
        check(f.join(who,1)&&f.step(war,true,0)&&f.witness(who,initial,3,20,15)&&f.wound(3,15)&&
                f.step(war+ReedFront.BATTLE,true,1)&&f.promote(who,1)&&f.step(call,true,0)&&
                f.summon(who,f.batch(),1,call)&&f.reply(who,f.batch(),1,call,ReedGateDesk.Action.DECLINE),
                "cannot reproduce prior regular service and acknowledged refusal");
        for(long t=call+1;t<=deadline;t++)f.observeDuty(who,t,true);
        check(f.step(deadline,true,0)&&f.step(end,true,1)&&f.muster(who).held()&&
                !initial.equals(f.batch())&&f.phase()==Phase.TRUCE&&f.owner()==1&&
                f.payroll(who,1).isEmpty()&&Waystation.quote(3,158,f,who,end)==2,"missing actual suspension");
        server.getWorldData().overworldData().setGameTime(end);
        check(level.getGameTime()==end,"fixture game clock");
        log("APPEAL_HISTORY localQA=true world="+scratch+" first="+initial+" batch="+f.batch()+
                " at="+now+" end="+end+" modeled=regular,refusal,availability rank=REGULAR merit=1 held=true fare=2");
        batch=f.batch();
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.WALK){first.sample(p);feet=p.position();return;}
        if(reload!=null&&(!reload.done()||p.isRemoved()))return;
        if(reload!=null&&!resumed){
            check(restored&&level!=p.serverLevel()&&p.position().distanceToSqr(feet)<.04,"wrong appeal save");
            level=p.serverLevel();resumed=true;
        }
        var f=ReedFront.get(level);var b=VoyageBook.get(level);long now=level.getGameTime();
        var s=f.service(who,1);var m=s.muster();
        double stride=p.position().subtract(feet).horizontalDistance();distance+=stride;feet=p.position();
        check(p.serverLevel()==level&&who.equals(p.getUUID())&&p.isAlive()&&p.getHealth()==p.getMaxHealth()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                stride<1.3&&!p.isInWall()&&!p.isInWaterOrBubble()&&!p.isPassenger()&&p.getInventory().isEmpty()&&
                !b.locked()&&b.coins(who)==6&&b.contract(who)==null&&b.escorts.live(who)==null&&
                b.mounts.owned(who)==null&&!f.locked()&&f.allegiance(who)==0&&f.supplied()==0&&
                !s.pending()&&!s.won()&&m.reports()==0,"moved player, duplicate reward or unexpected enlistment");
        if(batch==null){
            if(!enlisted&&s.rank()==ReedService.Rank.CIVILIAN)return;
            check(f.phase()==Phase.STANDOFF&&s.rank()==ReedService.Rank.RECRUIT&&s.banner()==1&&
                    m.stage()==FREE&&m.next()==3&&s.merit()==0,"unexpected history before fixture");
            if(!enlisted){
                check(step==Step.SIGNED,"unasked oath");
                log("APPEAL_OATH batch="+f.batch()+" rank=RECRUIT next=3");enlisted=true;
            }
            if(step==Step.HISTORY&&ReedGate.active(level)){
                check(ReedRelief.intact(level),"missing north inspector table or stripe");
                fixture(p,f,now);
            }
            return;
        }
        check(f.batch().equals(batch)&&f.phase()==Phase.TRUCE&&s.banner()==1&&s.rank()==ReedService.Rank.REGULAR&&
                s.merit()==1&&s.mayRetire()&&f.owner()==1,"wrong career after fixture");
        if(!restored&&!m.held()){
            check(step==Step.RESTORED&&p.isShiftKeyDown()&&p.onGround()&&ReedRelief.intact(level)&&
                    ReedGateDesk.clear(p,p.getEyePosition(),ReedRelief.DESK)&&reviews==1,
                    "recovered without real crouched confirmation");
            restored=true;
        }
        check(m.stage()==(restored?EXCUSED:SUSPENDED)&&Waystation.quote(3,158,f,who,now)==(restored?1:2)&&
                f.payroll(who,1).size()==(restored?1:0),"lost fare or previous merit");
    }
    private void move(Step next){age=0;step=next;}
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.34)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean facing(Minecraft mc,BlockPos pos){
        return mc.screen==null&&mc.player.onGround()&&walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)&&
                mc.hitResult instanceof BlockHitResult hit&&hit.getBlockPos().equals(pos);
    }
    private void use(Minecraft mc,Step next){
        var hit=(BlockHitResult)mc.hitResult;
        check(mc.player.getMainHandItem().isEmpty(),"empty-handed review");
        move(next);mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
    }
    private static boolean ready(Button b){return b!=null&&b.active&&b.visible;}
    private void click(ReedGateClient ui,Button button,Step next){
        if(ready(button)){move(next);press(ui,button);}
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.WALK){
            first.drive(mc,shot);
            if(first.handOverPost()){active=this;move(Step.OPEN);}
            return false;
        }
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        mc.options.keyShift.setDown(step==Step.CONFIRM||step==Step.RESTORED);
        if(step==Step.SAVE){
            if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.APPEAL);
            if(reload.rejoin(mc))move(Step.RETURN);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(++age%200==0)log("APPEAL_WAIT step="+step+" pos="+mc.player.position()+" messages="+hints+","+reviews+","+results+
                " hit="+mc.hitResult);
        check(age<1250&&hints<=1&&reviews<=1&&results<=1,"appeal timeout or duplicate "+step);
        switch(step){
            case EXIT->{if(go(mc,1109.5,65.5))move(Step.FORK);}
            case FORK->{if(go(mc,1109.5,41.5)&&mc.player.getDeltaMovement().horizontalDistance()<.006)move(Step.HISTORY);}
            case HISTORY->{
                if(batch!=null&&hints==1&&walk.face(mc,1104.5,94,42.5)&&shot.test(mc,"regional_appeal_hint"))move(Step.TABLE);
            }
            case TABLE->{
                if(go(mc,1104.5,43.5)&&mc.player.getDeltaMovement().horizontalDistance()<.006)move(Step.ASK);
            }
            case ASK->{
                if(facing(mc,ReedRelief.DESK)&&shot.test(mc,"regional_appeal_desk")){
                    log("APPEAL_DESK batch="+batch+" xyz=1104,88,46 crouch=false held=true");
                    use(mc,Step.CONFIRM);
                }
            }
            case CONFIRM->{
                if(age>10&&reviews==1&&mc.player.isShiftKeyDown()&&facing(mc,ReedRelief.DESK)&&shot.test(mc,"regional_appeal_review")){
                    check(!restored,"mere inquiry restored benefits");
                    log("APPEAL_DESK batch="+batch+" xyz=1104,88,46 crouch=true held=true");
                    use(mc,Step.RESTORED);
                }
            }
            case RESTORED->{
                if(restored&&results==1&&shot.test(mc,"regional_appeal_restored")){
                    log("APPEAL_RESTORED batch="+batch+" fare=1 rank=REGULAR merit=1 silver=6");
                    move(Step.SAVE);
                }
            }
            case RETURN->{if(resumed&&go(mc,1109.5,41.5))move(Step.APPROACH);}
            case APPROACH->{if(go(mc,1109.5,65.5))move(Step.ARCH);}
            case ARCH->{if(go(mc,1109.5,76.5))move(Step.POST);}
            case POST->{if(age>6&&facing(mc,ReedGate.post(1)))use(mc,Step.REOPEN);}
            case DONE->{return mc.screen==null&&age>15;}
            default->{
                if(age<7||!(mc.screen instanceof ReedGateClient ui))return false;
                check(ui.side()==1&&ui.allegiance()==0&&!ui.muster().held(),"wrong post");
                switch(step){
                    case OPEN->click(ui,ui.fileButton(),Step.FILE);
                    case FILE->click(ui,ui.enlistButton(),Step.OATH);
                    case OATH->{if(ready(ui.confirmButton())&&shot.test(mc,"regional_appeal_oath"))click(ui,ui.confirmButton(),Step.SIGNED);}
                    case SIGNED->{if(enlisted&&ui.muster().stage()==FREE){ui.onClose();move(Step.EXIT);}}
                    case REOPEN->click(ui,ui.fileButton(),Step.CHECK);
                    case CHECK->{
                        if(!ready(ui.retireButton()))return false;
                        check(ui.truce()&&ui.rank()==ReedService.Rank.REGULAR&&ui.merit()==1&&
                                !ready(ui.reviewButton())&&!ready(ui.reportButton())&&ui.muster().stage()==EXCUSED,
                                "missing retirement option or duplicate review");
                        if(shot.test(mc,"regional_appeal_reopen")){ui.onClose();move(Step.DONE);}
                    }
                    default->throw new AssertionError(step);
                }
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var f=ReedFront.get(p.serverLevel());
        check(step==Step.DONE&&batch.equals(f.batch())&&distance>73&&enlisted&&restored&&resumed&&
                reload.done()&&hints==1&&reviews==1&&results==1&&f.muster(who).stage()==EXCUSED&&
                Waystation.quote(3,158,f,who,level.getGameTime())==1&&f.service(who,1).mayRetire(),"incomplete appeal");
        log("REGIONAL_REED_APPEAL_OK batch="+batch+" hints=1 review=1 restored=1 merit=1 reports=0 silver=6 fare=1 saved=true mayRetire=true");
    }
}
