package cn.crownatlas;

import cn.crownatlas.combat.LastSight;
import cn.crownatlas.conflict.Conflict.Phase;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.ReedService.Rank.*;

/** Three live engagements. No skip is permitted outside the two earned
 * truces. The third order must move the same footmen, not replace them. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeFrontCaptain implements AtlasSmokeRegional {
    private enum Step { FIRST,CHECK,EXIT,FORK,CLOCK,APPROACH,ARCH,POST,OPEN,ENEMY,BEFORE,JOIN,CONSENT,
        VOLUNTEER,FILE,LINE,FIGHT,APPLY,DECLINE,AGAIN,ACCEPT,RANK,PLAN,HELD,ISSUE,ISSUED,
        BOW,CONFIRM,SIX,OUT,DRESSED,SAVE,RESTORE,WATCH,READY,BATTLE,PEACE,EXPIRED,DONE }
    private static volatile AtlasSmokeFrontCaptain active;
    private final AtlasSmokeFront first;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID player;
    private final int y=ReedGate.center().getY();
    private final RoadFighter[] bodies=new RoadFighter[6];
    private final int[] actors=new int[6];
    private final Vec3[] last=new Vec3[2];
    private final double[] travel=new double[2];
    private final long[] moved={-1,-1};
    private final ArrayList<Blow> hits=new ArrayList<>();
    private record Blow(RoadFighter victim,float hp,int side){}
    private volatile Step step=Step.FIRST;
    private volatile Phase phase=Phase.PEACE;
    private volatile AtlasSmokeFreeMarchSave reload;
    private ServerLevel level;
    private UUID batch,original;
    private Vec3 feet;
    private Field sight;
    private long opening,war,issuedAt;
    private double walked;
    private int age,posts,cooldown,swings,stable,westTarget,retries;
    private boolean struck,checkedEnemy,writing;
    private volatile boolean kept;
    private volatile int wave,red,bay,own,awards,owner;
    private volatile boolean joined,commissioned,ordered,arrived,bows,out,resumed,reformed,focused;

    AtlasSmokeFrontCaptain(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        player=p.getUUID();first=AtlasSmokeFront.firstTerm(p,save,scratch,seed);
    }
    // Departure test ends the tactical survey after the second real win.
    boolean handOverPatrol(){
        if(wave!=2||step!=Step.EXIT)return false;
        check(active==this&&commissioned&&awards==1&&own>0&&phase==Phase.TRUCE&&posts==2,
                "unearned patrol authority");
        active=null;
        return true;
    }
    @Override public List<String> frames(){
        var names=new ArrayList<>(first.frames());
        for(String suffix:List.of("regular","hit","won","apply","cancel","rank","enemy","before","assist",
                "plan","unchanged","issued","bows","neutral","dressed","resumed","line","clash","peace","expired"))
            names.add("regional_captain_"+suffix);
        return names;
    }
    private void skipTruce(ServerPlayer p,ReedFront f,long now){
        var server=level.getServer();
        long remaining=f.remaining(now);
        check(Boolean.getBoolean("atlas.smoke")&&server.isSingleplayerOwner(p.getGameProfile())&&
                RoadCamp.single(level)&&level.getSeed()==seed&&server.getWorldData().getLevelName().equals(scratch)&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                Files.isRegularFile(save.resolve(".atlas-service"),LinkOption.NOFOLLOW_LINKS)&&
                Math.abs(p.getX()-1109.5)<1&&Math.abs(p.getZ()-41.5)<1&&p.onGround()&&
                batch.equals(f.batch())&&f.phase()==Phase.TRUCE&&f.owner()==1&&f.service(player,1).won()&&
                f.service(player,1).merit()==wave&&wave<=2&&commissioned==(wave==2)&&
                remaining>1&&remaining<=ReedFront.REST,"not an earned truce at the isolated fork");
        opening=now+remaining;
        server.getWorldData().overworldData().setGameTime(opening-1);
        check(level.getGameTime()==opening-1,"truce advance");
        log("CAPTAIN_CLOCK world="+scratch+" localQA=true wave="+wave+" batch="+batch+
                " at="+now+" skipped="+(remaining-1)+" opening="+opening);
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System event){
        var test=active;
        if(test!=null&&event.getMessage().getContents() instanceof TranslatableContents msg&&
                msg.getKey().equals("journey.crownatlas.front.won"))test.awards++;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event){
        var test=active;
        if(test==null||test.level!=event.getEntity().level()||event.getAmount()<=0||
                !(event.getEntity() instanceof RoadFighter f)||f.gateSide()==0||!test.batch.equals(f.run()))return;
        var source=event.getSource().getEntity();
        int side=source instanceof RoadFighter g&&test.batch.equals(g.run())?g.gateSide():
                source instanceof ServerPlayer p&&p.getUUID().equals(test.player)&&p.getMainHandItem().isEmpty()?3:0;
        test.hits.add(new Blow(f,f.getHealth(),side));
    }
    private void blows(){
        for(var hit:hits){
            var f=hit.victim();
            if(hit.hp()<=f.getHealth())continue;
            check(hit.side()>0&&hit.side()!=f.gateSide()&&bodies[f.slot()]==f,"unrelated damage");
            if(hit.side()==1)red++;
            else if(hit.side()==2)bay++;
            else{
                check(wave==2&&joined&&f.gateSide()==2,"unexpected player hit");
                log("CAPTAIN_HIT batch="+batch+" n="+(++own)+" slot="+f.slot()+" before="+hit.hp()+" after="+f.getHealth());
            }
        }
        hits.clear();
    }
    private void newBattle(ReedFront f,long now){
        check(step==Step.CLOCK&&now==opening&&wave<3&&f.phase()==Phase.STANDOFF&&
                !original.equals(f.batch())&&f.owner()==1&&f.allegiance(player)==0&&f.orderSide()==0&&
                !f.bows()&&f.red()==2&&f.bay()==2,"wrong campaign");
        UUID previous=batch;batch=f.batch();wave++;
        war=0;joined=false;red=bay=0;
        Arrays.fill(bodies,null);Arrays.fill(actors,0);
        log("CAPTAIN_OPEN wave="+wave+" batch="+batch+" previous="+previous+" at="+now);
    }
    private void roll(ReedFront f){
        var box=new AABB(ReedGate.center()).inflate(24);
        var scene=level.getEntitiesOfClass(RoadFighter.class,box,g->g.isAlive()&&g.gateSide()!=0);
        check(scene.size()==(f.bows()?6:4),"extra or absent guards "+scene.size());
        int mask=0;
        for(var body:scene){
            int slot=body.slot();
            check((mask&(1<<slot))==0&&body.run().equals(batch)&&body.getUUID().equals(RoadFighter.id(level,batch,slot))&&
                    body.gateSide()==ReedFront.formationSide(slot)&&body.getHealth()==20&&f.hp(slot)==20&&
                    (!ReedFront.bowSlot(slot)||f.bows()&&body.getMainHandItem().is(Items.BOW)&&body.arrowsSpent()==0),
                    "wrong guard "+slot);
            mask|=1<<slot;
            if(bodies[slot]!=null)check(bodies[slot]==body&&actors[slot]==body.getId(),"replaced guard "+slot);
            bodies[slot]=body;actors[slot]=body.getId();
        }
        check(mask==(f.bows()?63:43),"wrong roster "+mask);
    }
    private boolean posted(int slot){
        var target=ReedCommand.target(slot,1,1);
        if(slot<2)check(Math.abs(target.x-(slot==0?1107.57:1108.46))<.001&&
                Math.abs(target.z-(slot==0?78.05:79.70))<.001,"wrong west target");
        return bodies[slot].onGround()&&bodies[slot].distanceToSqr(target)<.55*.55;
    }
    private void formation(ReedFront f,long now){
        if(resumed){
            if(!reformed&&posted(0)&&posted(1)&&posted(2)&&posted(3)&&posted(4)&&posted(5)){
                westTarget=bodies[3].getX()<bodies[5].getX()?3:5;
                check(bodies[westTarget].getX()<1109.5&&westTarget==ReedCommand.west(2),"wrong enemy flank");
                log("CAPTAIN_RETURN batch="+batch+" order=1 ranks=6 arrows=8,8 merit=2");
                reformed=true;
            }
            return;
        }
        if(f.orderSide()==1&&!ordered){
            check(step==Step.ISSUED&&kept&&joined&&last[0]!=null&&last[1]!=null&&!f.bows(),"order without consent");
            issuedAt=now;ordered=true;
            log("CAPTAIN_ORDER batch="+batch+" side=1 ranks=4 west="+bodies[0].getUUID()+" east="+bodies[1].getUUID());
        }
        for(int i=0;i<2;i++){
            var pos=bodies[i].position();
            if(step==Step.HELD)check(pos.distanceToSqr(ReedGate.muster(i,1))<.55*.55,"cancelled manoeuvre moved infantry");
            if(ordered&&!arrived){
                double d=pos.distanceTo(last[i]);
                check(d<.75,"guard jumped to his new post");
                travel[i]+=d;
                if(moved[i]<0&&travel[i]>.08){
                    if(i==1)check(posted(0),"rear moved before the point man");
                    moved[i]=now-issuedAt;
                }
            }
            last[i]=pos;
        }
        if(!ordered||arrived)return;
        check(now-issuedAt<240&&posted(3)&&posted(5),"slow or displaced formation");
        if(!posted(0)||!posted(1)){stable=0;return;}
        if(++stable<5)return;
        check(moved[0]>=0&&moved[1]>moved[0]&&travel[0]>1.8&&travel[1]>1.8,"no sequential march");
        log("CAPTAIN_DRESS batch="+batch+" west="+moved[0]+" east="+moved[1]+" travel="+travel[0]+","+travel[1]+
                " feet="+last[0]+" / "+last[1]);
        arrived=true;
    }
    private boolean seesWest(int index,long now){
        try{
            if(sight==null){sight=RoadFighter.class.getDeclaredField("sight");sight.setAccessible(true);}
            var seen=(LastSight)sight.get(bodies[index]);
            return seen!=null&&seen.mark().filter(m->m.seenAt()==now&&
                    m.sighting().target().id().equals(bodies[westTarget].getUUID())).isPresent();
        }catch(ReflectiveOperationException ex){throw new IllegalStateException("missing target observation",ex);}
    }
    private void standoff(ReedFront f,long now){
        if(f.allegiance(player)==1&&!joined){
            check(step==Step.VOLUNTEER,"involuntary service");
            joined=true;log("CAPTAIN_JOIN wave="+wave+" batch="+batch+" side=1");
        }
        if(wave==3&&f.allegiance(player)==-1&&!out){
            check(step==Step.OUT&&bows&&arrived,"missing order or withdrawal");out=true;
        }
        check(f.allegiance(player)==(out?-1:joined?1:0)&&!f.service(player,1).pending(),"wrong allegiance");
        if(!ReedGate.active(level)){
            check(!joined||resumed&&!reformed,"guards vanished");return;
        }
        roll(f);
        if(wave==2){
            check(!f.bows()&&f.orderSide()==0&&!f.mayOrder(player,batch,1,now),"early tactical authority");
            return;
        }
        formation(f,now);
        if(f.bows()&&!bows){
            check(step==Step.SIX&&arrived&&f.arrows(1)==8&&f.arrows(2)==8,"unrequested reinforcements");
            log("CAPTAIN_BOWS batch="+batch+" ranks=6 arrows=8,8 order=1");
            bows=true;
        }
        check(f.orderSide()==(ordered?1:0)&&f.bows()==bows&&(!ordered||!f.mayOrder(player,batch,1,now)),
                "order reset or repeatable");
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.FIRST){first.sample(p);return;}
        if(reload!=null&&(!reload.done()||p.isRemoved()))return;
        if(wave==0){
            first.verify(p);
            level=p.serverLevel();feet=p.position();original=batch=ReedFront.get(level).batch();
            active=this;wave=1;
        }
        if(reload!=null&&!resumed){
            check(p.serverLevel()!=level&&feet.distanceToSqr(p.position())<.04,"wrong returning commander");
            level=p.serverLevel();Arrays.fill(bodies,null);Arrays.fill(actors,0);resumed=true;
        }
        var f=ReedFront.get(level);var b=VoyageBook.get(level);var s=f.service(player,1);
        double stride=p.position().subtract(feet).horizontalDistance();
        check(level==p.serverLevel()&&player.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.getInventory().isEmpty()&&stride<1.3&&!b.locked()&&!f.locked()&&b.coins(player)==6&&
                b.escorts.live(player)==null&&b.contract(player)==null&&f.supplied()==0&&awards<=1,"changed player or purse");
        feet=p.position();walked+=stride;
        long now=level.getGameTime();
        if(!batch.equals(f.batch()))newBattle(f,now);
        blows();
        if(!commissioned&&s.rank()==CAPTAIN){
            check(wave==2&&step==Step.RANK&&f.phase()==Phase.TRUCE&&s.won()&&own>0,"automatic commission");
            commissioned=true;log("CAPTAIN_RANK batch="+batch+" rank=CAPTAIN merit=2");
        }
        boolean won=wave==2&&f.phase()==Phase.TRUCE;
        check(s.rank()==(commissioned?CAPTAIN:REGULAR)&&s.banner()==1&&s.merit()==(won||wave==3?2:1)&&
                s.mayCommission()==(won&&!commissioned)&&s.muster().stage()==ReedMuster.Stage.FREE&&
                s.muster().next()==4-wave&&!s.muster().held()&&s.muster().reports()==0,"unexpected rank or military obligation "+s);
        if(f.phase()==Phase.STANDOFF)standoff(f,now);
        else if(f.phase()==Phase.WAR){
            if(war==0){
                check(now==opening+ReedFront.MUSTER&&joined&&(wave==2?step==Step.FIGHT:out&&resumed&&reformed),
                        "missed actual engagement");
                war=now;log("CAPTAIN_START wave="+wave+" batch="+batch+" wait="+(now-opening)+" neutral="+out);
            }
            check(f.orderSide()==(wave==2?0:1)&&f.allegiance(player)==(wave==2?1:-1)&&
                    s.pending()==(wave==2&&own>0)&&ReedGate.active(level),"lost battle authority or evidence");
            if(wave==3&&!focused&&now-war<ReedCommand.OPENING&&seesWest(0,now)&&seesWest(1,now)){
                log("CAPTAIN_FOCUS batch="+batch+" target="+westTarget+" age="+(now-war));focused=true;
            }
        }else{
            check(f.phase()==Phase.TRUCE&&f.orderSide()==0&&f.allegiance(player)==0&&!s.pending(),"stale tactical authority");
            if(wave>1&&phase!=Phase.TRUCE){
                check(war>0&&now-war<=ReedFront.BATTLE&&red>0&&bay>0&&
                        (wave==2?s.won()&&own>0&&f.owner()==1:focused&&!s.won()&&f.bows()),"unearned victory or absent clash");
                owner=f.owner();
                log("CAPTAIN_END wave="+wave+" batch="+batch+" ticks="+(now-war)+" owner="+owner+
                        " red="+red+" bay="+bay+" order=0 merit=2");
            }
            if(step==Step.CLOCK)skipTruce(p,f,now);
        }
        phase=f.phase();
    }
    private void move(Step to){age=0;step=to;}
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private static boolean ready(Button b){return b!=null&&b.visible&&b.active;}
    private void click(ReedGateClient ui,Button b,Step to){
        if(ready(b)){move(to);press(ui,b);}
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String label,boolean visible){
        if(!writing&&!visible)return false;
        writing=!shot.test(mc,"regional_captain_"+label);
        return !writing;
    }
    private void touch(Minecraft mc){
        int side=wave==3&&!checkedEnemy?2:1;
        var post=ReedGate.post(side);
        if(age<6||mc.screen!=null||!walk.face(mc,post.getX()+.5,post.getY()+.5,post.getZ()+.5)||
                !(mc.hitResult instanceof BlockHitResult hit)||!hit.getBlockPos().equals(post))return;
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
        log("CAPTAIN_POST n="+(++posts)+" batch="+batch+" side="+side+" at="+post);move(Step.OPEN);
    }
    private void menu(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(age<7||!(mc.screen instanceof ReedGateClient ui))return;
        check(ui.side()==(wave==3&&!checkedEnemy?2:1),"wrong military post");
        switch(step){
            case OPEN->{
                check(ui.allegiance()==0&&!ready(ui.bowsButton()),"unrequested participation");
                if(phase==Phase.TRUCE){
                    check(ui.truce()&&!ready(ui.joinButton())&&ui.owner()==owner,"wrong truce");
                    click(ui,ui.fileButton(),wave==2?Step.APPLY:Step.EXPIRED);
                }else click(ui,ui.fileButton(),ui.side()==2?Step.ENEMY:Step.BEFORE);
            }
            case ENEMY->{
                check(!ready(ui.westButton())&&!ready(ui.captainButton())&&ui.orderSide()==0,"enemy gave authority");
                if(photo(mc,shot,"enemy",true)){checkedEnemy=true;ui.onClose();move(Step.POST);}
            }
            case BEFORE->{
                check(ui.rank()==(wave==2?REGULAR:CAPTAIN)&&!ready(ui.captainButton())&&!ready(ui.westButton())&&
                        ui.orderSide()==0,"tactical authority before joining");
                if(wave==2||photo(mc,shot,"before",true))click(ui,ui.backButton(),Step.JOIN);
            }
            case JOIN->click(ui,ui.joinButton(),Step.CONSENT);
            case CONSENT->click(ui,ui.confirmButton(),Step.VOLUNTEER);
            case VOLUNTEER->{
                if(!joined||ui.allegiance()!=1||!ready(ui.bowsButton()))return;
                if(photo(mc,shot,wave==2?"regular":"assist",true))click(ui,ui.fileButton(),Step.FILE);
            }
            case FILE->{
                if(wave==2){
                    check(!ready(ui.westButton())&&!ready(ui.captainButton()),"regular gave the order");
                    ui.onClose();move(Step.LINE);
                }else click(ui,ui.westButton(),Step.PLAN);
            }
            case APPLY->{
                check(ui.rank()==REGULAR&&ui.merit()==2&&!ready(ui.westButton()),"unearned field commission");
                if(photo(mc,shot,"apply",ready(ui.captainButton())))click(ui,ui.captainButton(),Step.DECLINE);
            }
            case DECLINE->click(ui,ui.backButton(),Step.AGAIN);
            case AGAIN->{
                check(!commissioned&&ui.rank()==REGULAR,"cancelled commission became binding");
                if(photo(mc,shot,"cancel",ready(ui.captainButton())))click(ui,ui.captainButton(),Step.ACCEPT);
            }
            case ACCEPT->click(ui,ui.confirmButton(),Step.RANK);
            case RANK->{
                if(!commissioned||ui.rank()!=CAPTAIN)return;
                check(ui.merit()==2&&!ready(ui.captainButton())&&!ready(ui.westButton()),"repeat or premature order");
                if(photo(mc,shot,"rank",true)){ui.onClose();move(Step.EXIT);}
            }
            case PLAN->{
                if(photo(mc,shot,"plan",ready(ui.confirmButton())))click(ui,ui.backButton(),Step.HELD);
            }
            case HELD->{
                check(!ordered&&ui.orderSide()==0,"cancelled order took effect");
                if(photo(mc,shot,"unchanged",ready(ui.westButton()))){
                    kept=true;click(ui,ui.westButton(),Step.ISSUE);
                }
            }
            case ISSUE->click(ui,ui.confirmButton(),Step.ISSUED);
            case ISSUED->{
                if(age>35&&!ordered&&ui.orderSide()==0&&ready(ui.westButton())){
                    check(++retries<=3,"flanking path remains blocked");
                    click(ui,ui.westButton(),Step.ISSUE);return;
                }
                if(!ordered||ui.orderSide()!=1||!arrived)return;
                check(!ready(ui.westButton())&&!ready(ui.captainButton())&&ui.merit()==2,"repeatable command");
                if(photo(mc,shot,"issued",true))click(ui,ui.backButton(),Step.BOW);
            }
            case BOW->click(ui,ui.bowsButton(),Step.CONFIRM);
            case CONFIRM->click(ui,ui.confirmButton(),Step.SIX);
            case SIX->{
                if(!bows||!ui.bows())return;
                check(ui.arrows(1)==8&&ui.arrows(2)==8&&!ready(ui.bowsButton())&&ui.orderSide()==1,"wrong reinforcements");
                if(photo(mc,shot,"bows",true))click(ui,ui.withdrawButton(),Step.OUT);
            }
            case OUT->{
                if(photo(mc,shot,"neutral",out&&ui.allegiance()==-1&&ui.orderSide()==1)){ui.onClose();move(Step.EXIT);}
            }
            case EXPIRED->{
                check(ui.rank()==CAPTAIN&&ui.merit()==2&&ui.orderSide()==0&&!ready(ui.westButton())&&
                        !ready(ui.captainButton())&&ready(ui.retireButton()),"order or promotion outlived battle");
                if(photo(mc,shot,"expired",true)){ui.onClose();move(Step.DONE);}
            }
            default->throw new AssertionError("unexpected captain page "+step);
        }
    }
    private void defend(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(phase==Phase.STANDOFF){
            if(mc.level.getEntity(actors[3]) instanceof RoadFighter enemy)
                walk.face(mc,enemy.getX(),enemy.getY()+1.2,enemy.getZ());
        }else if(!struck&&own>0)struck=photo(mc,shot,"hit",true);
        else if(phase==Phase.TRUCE){
            check(struck&&swings>=own,"unwitnessed second victory");
            if(photo(mc,shot,"won",awards==1&&walk.face(mc,1109.5,y+1.6,75.5)))move(Step.ARCH);
        }else if(first.fightAtArch(mc,actors,struck,age>=cooldown)){swings++;cooldown=age+10;}
    }
    private boolean visible(Minecraft mc){
        for(int slot=0;slot<6;slot++){
            if(!(mc.level.getEntity(actors[slot]) instanceof RoadFighter g)||!g.isAlive()||g.visibleEnemy())return false;
            if(slot<2&&g.distanceToSqr(ReedCommand.target(slot,1,1))>.7*.7)return false;
        }
        return true;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.FIRST){if(first.drive(mc,shot))move(Step.CHECK);return false;}
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyDown.setDown(false);mc.options.keySprint.setDown(false);
        if(step==Step.SAVE){
            if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.CAPTAIN);
            if(reload.rejoin(mc))move(Step.RESTORE);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(++age%400==0)log("CAPTAIN_WAIT wave="+wave+" step="+step+" phase="+phase+" feet="+mc.player.position());
        check(age<(step==Step.FIGHT||step==Step.BATTLE?ReedFront.MUSTER+ReedFront.BATTLE+300:1500),
                "captain journey timeout "+step);
        switch(step){
            case CHECK->{if(wave==1)move(Step.EXIT);}
            case EXIT->{if(go(mc,out?1110.45:1109.5,65.5))move(out?Step.DRESSED:Step.FORK);}
            case DRESSED->{
                if(photo(mc,shot,"dressed",walk.face(mc,1108.3,y+1.4,78.6)&&visible(mc)))move(Step.FORK);
            }
            case FORK->{
                if(go(mc,1109.5,41.5)&&mc.player.getDeltaMovement().horizontalDistance()<.006)
                    move(out?Step.SAVE:Step.CLOCK);
            }
            case CLOCK->{if(phase==Phase.STANDOFF)move(Step.APPROACH);}
            case APPROACH->{if(go(mc,1109.5,65.5))move(Step.ARCH);}
            case ARCH->{if(go(mc,1109.5,76.5))move(Step.POST);}
            case POST->touch(mc);
            case LINE->{if(go(mc,1108.1,72.95))move(Step.FIGHT);}
            case FIGHT->defend(mc,shot);
            case RESTORE->{
                if(photo(mc,shot,"resumed",reformed&&walk.face(mc,1109.5,y+2,75.5)&&visible(mc)))move(Step.WATCH);
            }
            case WATCH->{if(go(mc,1111.3,64.8))move(Step.READY);}
            case READY->{
                if(photo(mc,shot,"line",walk.face(mc,1108.3,y+1.4,78.6)&&visible(mc)))move(Step.BATTLE);
            }
            case BATTLE->{
                if(photo(mc,shot,"clash",walk.face(mc,1108.3,y+1.4,75.5)&&focused&&red+bay>0))move(Step.PEACE);
            }
            case PEACE->{
                if(photo(mc,shot,"peace",walk.face(mc,1109.5,y+1.5,75.5)&&phase==Phase.TRUCE))move(Step.ARCH);
            }
            case DONE->{return mc.screen==null&&age>15;}
            default->menu(mc,shot);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var f=ReedFront.get(p.serverLevel());
        check(step==Step.DONE&&batch.equals(f.batch())&&f.phase()==Phase.TRUCE&&f.orderSide()==0&&
                wave==3&&swings>=own&&own>0&&awards==1&&commissioned&&checkedEnemy&&kept&&ordered&&arrived&&
                bows&&out&&reformed&&focused&&resumed&&reload.done()&&p.onGround()&&walked>200&&posts==5,
                "missing physical or service evidence");
        log("REGIONAL_CAPTAIN_OK first="+original+" last="+batch+" posts=5 hits="+own+
                " awards=2 merit=2 order=0 silver=6 saved=true owner="+owner+" walked="+walked);
    }
}
