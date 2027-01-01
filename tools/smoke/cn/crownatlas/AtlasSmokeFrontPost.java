package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;

/** One real skirmish, one westbound coach, one signed receipt. Never pick
 * the winner or advance the battle clock to manufacture the dispatch. */
final class AtlasSmokeFrontPost implements AtlasSmokeRegional {
    private enum Step { FIRST,ARCH,OTHER,REFUSED,FLAG,OFFER,ASK,BACK,CONFIRM,HELD,
        EXIT,FORK,WEST,CENTRE,STAND,COACH,LAND,MERGE,WOODS,CROSS,SOUTH,EAST,
        LANE,DOOR,TALK,GREET,LETTER,AGAIN,HAND,WAIT,OUT,CORNER,SAVE,
        REENTER,RETURN,HELLO,CHECK,ORDER,DONE }
    private final AtlasSmokeFront first;
    private final UUID owner,bernard;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line east=CoachMotion.route(3,158);
    private final EscortTrail.Path woods=EscortTrail.route(true);
    private double path=woods.merge();
    private volatile Step step=Step.FIRST;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile AtlasSmokeEastCoach coach;
    private volatile ReedPost.Letter letter;
    private volatile boolean held,arrived,delivered,restored;
    private volatile int settled;
    private ServerLevel level;
    private Vec3 previous;
    private double walked;
    private int age,metres=160,posts,visits;

    AtlasSmokeFrontPost(ServerPlayer p,Path save,String scratch,long seed){
        first=new AtlasSmokeFront(p,false);
        owner=p.getUUID();bernard=Wayfarer.stableId(p.serverLevel(),GreenReeve.ID);
        this.save=save;this.scratch=scratch;this.seed=seed;
    }
    @Override public List<String> frames(){
        var names=new ArrayList<>(first.frames());
        names.addAll(List.of("regional_post_other","regional_post_ask","regional_post_cancel","regional_post_sealed"));
        names.addAll(AtlasSmokeEastCoach.postFrames());
        names.addAll(List.of("regional_post_reeve","regional_post_read","regional_post_back",
                "regional_post_paid","regional_post_return","regional_post_order"));
        return names;
    }

    private static void civilian(VoyageBook b,ReedFront f,UUID who){
        var s=f.service(who,1);var order=b.orders.view(who);
        check(!b.locked()&&!f.locked()&&f.phase()==Phase.TRUCE&&f.allegiance(who)==0&&
                s.rank()==ReedService.Rank.CIVILIAN&&s.banner()==0&&s.merit()==0&&!s.pending()&&!s.won()&&
                f.supplied()==0&&!b.payments.paid(who,f.batch())&&b.escorts.live(who)==null&&
                b.mounts.owned(who)==null&&b.contract(who)==null&&order.stage()==GrainOrders.Stage.OPEN&&
                order.done()==0&&order.bonus()==0,"post changed military service or grain commission");
    }
    static void receipt(VoyageBook b,ReedFront f,UUID who){
        civilian(b,f,who);
        check(b.coins(who)==9&&b.post.delivered(who,f.batch())&&b.post.held(who)==null&&
                b.post.offer(b,f,who,f.owner())==null,"lost or repeated courier fee");
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.FIRST){first.sample(p);return;}
        if(reload!=null&&(!reload.done()||p.isRemoved()))return;
        if(letter==null){
            first.verify(p);
            level=p.serverLevel();previous=p.position();
            var f=ReedFront.get(level);var b=VoyageBook.get(level);
            var sealed=b.post.offer(b,f,owner,f.owner());
            check(sealed!=null&&sealed.battle().equals(f.batch())&&sealed.courier().equals(owner)&&
                    b.post.offer(b,f,owner,3-f.owner())==null,"no decisive result or wrong banner");
            var v=sealed.view();
            check(v.winner()==f.owner()&&v.ranks()==2&&v.redLoss()==2-f.red()&&v.bayLoss()==2-f.bay()&&
                    v.pay()==4,"dispatch disagrees with the actual survivors "+v);
            log("POST_RESULT batch="+f.batch()+" winner="+v.winner()+" ranks=2 losses="+
                    v.redLoss()+","+v.bayLoss()+" fee=4 silver=6");
            letter=sealed;
        }
        if(reload!=null&&!restored){
            check(level!=p.serverLevel()&&previous.distanceToSqr(p.position())<.04,
                    "changed courier at the corner "+previous+" -> "+p.position());
            level=p.serverLevel();restored=true;
        }
        var f=ReedFront.get(level);var b=VoyageBook.get(level);
        civilian(b,f,owner);
        check(p.serverLevel()==level&&p.isAlive()&&owner.equals(p.getUUID())&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.getInventory().isEmpty()&&letter.battle().equals(f.batch())&&f.recognises(letter)&&
                GreenReeve.daytime(level.getDayTime()),"wrong battle, courier or time "+step);
        var mail=b.post.held(owner);
        boolean paid=b.post.delivered(owner,letter.battle());
        if(!held&&mail!=null){
            check(step==Step.HELD&&letter.equals(mail)&&b.coins(owner)==6,"sealed before consent or wrong battle");
            log("POST_HELD batch="+f.batch()+" winner="+f.owner()+" silver=6");
            held=true;
        }
        if(!delivered&&paid){
            check(step==Step.WAIT&&held&&arrived&&b.coins(owner)==9&&
                    level.getEntity(bernard) instanceof Wayfarer w&&GreenReeve.ID.equals(w.identity())&&
                    w.isAlive()&&!w.isSleeping()&&w.distanceToSqr(p)<25&&p.hasLineOfSight(w)&&w.hasLineOfSight(p),
                    "dispatch delivered without Bernard");
            log("POST_SIGNED batch="+f.batch()+" bernard="+bernard+" before=5 fee=4 silver=9");
            delivered=true;
        }
        if(delivered)receipt(b,f,owner);
        else if(held)check(letter.equals(mail)&&b.post.offer(b,f,owner,f.owner())==null,"lost or cloned letter");
        else check(!b.post.delivered(owner,f.batch())&&letter.equals(b.post.offer(b,f,owner,f.owner())),
                "letter changed when the preview closed");

        double stride=previous.subtract(p.position()).horizontalDistance();
        previous=p.position();
        if(step==Step.SAVE&&reload==null){
            // Wait for the server to process the final movement packets as
            // the sprint ends. Compare the actual stop, not a mid-step sample.
            settled=stride<.005&&p.onGround()&&p.position().distanceToSqr(33.5,84,33.5)<.36?settled+1:0;
        }
        if(step==Step.COACH||step==Step.LAND&&!arrived){
            if(coach==null){
                check(step==Step.COACH&&stride<1.3&&walked>425&&held,"skipped the walk to the west stand");
                coach=AtlasSmokeEastCoach.westbound(p);
            }
            coach.sample(p);
            if(step==Step.LAND){coach.verify(p);arrived=true;}
        }else{
            check(stride<1.3&&!p.isPassenger()&&b.coins(owner)==(delivered?9:arrived?5:6),
                    "unexplained travel or purse "+step+" at "+p.position());
            walked+=stride;
        }
    }

    private void move(Step next){age=0;step=next;}
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return false;
    }
    private void touch(Minecraft mc,int side,Step after){
        var post=ReedGate.post(side);
        if(age<6||mc.screen!=null||!walk.face(mc,post.getX()+.5,post.getY()+.5,post.getZ()+.5)||
                !(mc.hitResult instanceof BlockHitResult h)||!post.equals(h.getBlockPos()))return;
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,h);
        log("POST_FLAG n="+(++posts)+" side="+side+" at="+post);
        move(after);
    }
    private static boolean ready(Button b){return b!=null&&b.visible&&b.active;}
    private void choose(ReedGateClient ui,Button b,Step after){
        if(ready(b)){move(after);press(ui,b);}
    }
    private void post(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(age<8||!(mc.screen instanceof ReedGateClient ui))return;
        var v=letter.view();
        check(ui.truce()&&ui.owner()==v.winner()&&ui.allegiance()==0&&ui.merit()==0&&
                ui.rank()==ReedService.Rank.CIVILIAN&&ui.silver()==6&&!ready(ui.payButton()),
                "changed civilian after battle");
        if(step==Step.REFUSED){
            check(ui.side()==3-v.winner()&&ui.postButton()==null&&!ui.postHeld()&&ui.postView()==null,
                    "losing post offered a dispatch");
            if(photo.test(mc,"regional_post_other")){ui.onClose();move(Step.FLAG);}
            return;
        }
        check(ui.side()==v.winner()&&v.equals(ui.postView()),"wrong casualty report at winner");
        switch(step){
            case OFFER->choose(ui,ui.postButton(),Step.ASK);
            case ASK->{
                if(ready(ui.confirmButton())&&ready(ui.backButton())&&photo.test(mc,"regional_post_ask"))
                    choose(ui,ui.backButton(),Step.BACK);
            }
            case BACK->{
                if(!ready(ui.postButton())||!photo.test(mc,"regional_post_cancel"))return;
                check(!ui.postHeld()&&ui.confirmButton()==null&&!held,"cancel kept a letter");
                log("POST_CANCEL side="+v.winner()+" held=false silver=6");
                choose(ui,ui.postButton(),Step.CONFIRM);
            }
            case CONFIRM->choose(ui,ui.confirmButton(),Step.HELD);
            case HELD->{
                if(!held||!ui.postHeld()||ui.confirmButton()!=null)return;
                check(ui.postButton()==null&&ui.fileButton()!=null,"second dispatch offered");
                if(photo.test(mc,"regional_post_sealed")){ui.onClose();move(Step.EXIT);}
            }
            default->throw new AssertionError("unexpected dispatch panel "+step);
        }
    }

    private Wayfarer find(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())
            if(e instanceof Wayfarer w&&bernard.equals(w.getUUID())&&GreenReeve.ID.equals(w.identity()))return w;
        return null;
    }
    private void speak(Minecraft mc,BiPredicate<Minecraft,String> photo){
        var w=find(mc);
        if(step==Step.TALK||step==Step.HELLO){
            if(w==null||!walk.face(mc,w.getX(),w.getY()+1.3,w.getZ())||!mc.player.hasLineOfSight(w)||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return;
            check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"no response from Bernard");
            log("POST_VISIT n="+(++visits)+" bernard="+bernard+" feet="+mc.player.position());
            move(step==Step.TALK?Step.GREET:Step.CHECK);return;
        }
        if(age<9||!(mc.screen instanceof TravellerClient.Conversation ui))return;
        check(w!=null&&ui.talkingTo(w),"wrong recipient");
        switch(step){
            case GREET,AGAIN->{
                check(ui.reevePage()==0&&ready(ui.reeveWork())&&ready(ui.reevePost())&&!delivered,
                        "letter displaced the original commission or paid without consent");
                if(!photo.test(mc,step==Step.GREET?"regional_post_reeve":"regional_post_back"))return;
                press(ui,ui.reevePost());move(step==Step.GREET?Step.LETTER:Step.HAND);
            }
            case LETTER,HAND->{
                check(ui.reevePage()==4&&ready(ui.reeveBack())&&ready(ui.reeveDeliver())&&!delivered,"no letter preview");
                if(step==Step.LETTER){
                    if(photo.test(mc,"regional_post_read")){press(ui,ui.reeveBack());move(Step.AGAIN);}
                }else{
                    move(Step.WAIT);press(ui,ui.reeveDeliver());
                }
            }
            case CHECK->{
                check(ui.reevePage()==0&&ready(ui.reeveWork())&&ui.reevePost()==null&&ui.reeveDeliver()==null,
                        "paid dispatch still offered after returning");
                if(photo.test(mc,"regional_post_return")){press(ui,ui.reeveWork());move(Step.ORDER);}
            }
            case ORDER->{
                if(ui.reeveOrderStage()==null)return;
                check(ui.reevePage()==3&&ui.reeveOrderStage()==GrainOrders.Stage.OPEN&&ready(ui.reeveSign()),
                        "old grain order no longer available");
                if(photo.test(mc,"regional_post_order")){ui.onClose();move(Step.DONE);}
            }
            default->throw new AssertionError("unexpected recipient page "+step);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.FIRST){if(first.drive(mc,photo))move(Step.ARCH);return false;}
        if(step==Step.COACH){if(coach!=null&&coach.drive(mc,photo))move(Step.LAND);return false;}
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(step==Step.SAVE){
            if(reload==null&&settled<8){
                check(++age<250,"courier did not come to rest at the corner "+previous);
                return false;
            }
            if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.POST);
            if(reload.rejoin(mc))move(Step.REENTER);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null||letter==null)return false;
        var p=mc.player;
        int winner=letter.view().winner();
        if(++age%300==0)log("POST_WAIT step="+step+" feet="+p.position()+" menu="+mc.screen+" hit="+mc.hitResult);
        check(age<1800,"courier stalled "+step+" at "+p.position());
        switch(step){
            case ARCH->{if(go(mc,1109.5,76.5))move(Step.OTHER);}
            case OTHER->touch(mc,3-winner,Step.REFUSED);
            case FLAG->touch(mc,winner,Step.OFFER);
            case REFUSED,OFFER,ASK,BACK,CONFIRM,HELD->post(mc,photo);
            case EXIT->{if(go(mc,1109.5,65.5))move(Step.FORK);}
            case FORK->{var at=east.at(3,metres);if(go(mc,at.x(),at.z()))move(Step.WEST);}
            case WEST->{
                var at=east.at(3,metres-20);
                if(go(mc,at.x(),at.z())&&(metres-=20)==0)move(Step.CENTRE);
            }
            case CENTRE->{if(go(mc,800.5,38.5))move(Step.STAND);}
            case STAND->{
                var west=CoachMotion.station(3,0);
                if(go(mc,west.x(),west.z()))move(Step.COACH);
            }
            case LAND->{if(arrived)move(Step.MERGE);}
            case MERGE->{var at=woods.at(woods.merge());if(go(mc,at.x(),at.z()))move(Step.WOODS);}
            case WOODS->{
                path=woods.project(p.getX(),p.getZ(),path);
                var aim=woods.at(Math.max(woods.fork(),path-2.4));
                if(go(mc,aim.x(),aim.z())&&path<=woods.fork()+.5)move(Step.CROSS);
            }
            case CROSS->{if(go(mc,.5,.5))move(Step.SOUTH);}
            case SOUTH->{if(go(mc,.5,33.5))move(Step.EAST);}
            case EAST->{if(go(mc,33.5,33.5))move(Step.LANE);}
            case LANE->{if(go(mc,33.5,48.5))move(Step.DOOR);}
            case DOOR->{if(go(mc,15.5,48.5))move(Step.TALK);}
            case WAIT->{
                if(delivered&&mc.screen==null&&age>8&&photo.test(mc,"regional_post_paid"))move(Step.OUT);
            }
            case OUT->{if(go(mc,33.5,48.5))move(Step.CORNER);}
            // The reeve clocks in behind the store wall. Give him his usual
            // hidden entry instead of reloading while looking at his desk.
            case CORNER->{if(go(mc,33.5,33.5))move(Step.SAVE);}
            case REENTER->{if(restored&&find(mc)!=null&&go(mc,33.5,48.5))move(Step.RETURN);}
            case RETURN->{if(go(mc,15.5,48.5))move(Step.HELLO);}
            case DONE->{return age>=20&&mc.screen==null;}
            default->speak(mc,photo);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());var f=ReedFront.get(p.serverLevel());
        receipt(b,f,owner);
        check(step==Step.DONE&&posts==2&&visits==2&&held&&arrived&&delivered&&restored&&reload.done()&&
                walked>780&&p.onGround()&&p.getInventory().isEmpty()&&level.getEntity(bernard) instanceof Wayfarer w&&
                !w.speakingTo(p)&&letter.equals(f.dispatch(owner,f.owner())),"unfinished post route");
        log("REGIONAL_POST_OK batch="+f.batch()+" winner="+f.owner()+" joined=false posts=2 fee=4 fare=1 silver=9"+
                " visits=2 repeated=false order=OPEN rejoin=true walked="+walked);
    }
}
