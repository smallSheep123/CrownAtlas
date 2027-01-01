package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;

/** Keep the real promotion and both battles. The only accelerated interval
 * is the remainder of the first truce in the previously reopened QA world. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeFrontBows implements AtlasSmokeRegional {
    private enum Step { FIRST, CHECK, EXIT, FORK, CLOCK, APPROACH, ARCH, POST, VISIT, JOIN, REQUEST,
        DECLINE, AGAIN, ACCEPT, REINFORCED, OUT, LEAVE, LOOK, RANKS, DRAW, VOLLEY, SAVE,
        RESUME, VERDICT, RETURN, READ, END, DONE }
    private static volatile AtlasSmokeFrontBows active;
    private final AtlasSmokeFront first;
    private final UUID player;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final double y=ReedGate.center().getY();
    private final HashSet<UUID> missiles=new HashSet<>();
    private record Impact(RoadFighter victim,int side,float hp,UUID arrow){}
    private final ArrayList<Impact> impacts=new ArrayList<>();
    private final int[] fired=new int[3],ids=new int[6];
    private final float[] life=new float[6];
    private volatile Step step=Step.FIRST;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile ServerLevel level;
    private UUID previous,batch;
    private Vec3 feet;
    private double walked;
    private long opening,war;
    private int posts,age,hazards;
    private boolean writing;
    private volatile boolean started,called,declined,joined,out,resumed;
    private volatile int draws,hits,owner,red,bay;
    private volatile Phase phase=Phase.PEACE;

    AtlasSmokeFrontBows(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;player=p.getUUID();
        first=AtlasSmokeFront.firstTerm(p,save,scratch,seed);
    }
    @Override public List<String> frames(){
        var list=new ArrayList<>(first.frames());
        for(String name:List.of("offer","cancel","confirmed","neutral","ranks","draw","hit","resumed","verdict","post"))
            list.add("regional_bows_"+name);
        return list;
    }
    private void skipTruce(ServerPlayer p,ReedFront f){
        var server=level.getServer();
        long now=level.getGameTime(),left=f.remaining(now);
        check(Boolean.getBoolean("atlas.smoke")&&server.isSingleplayerOwner(p.getGameProfile())&&
                RoadCamp.single(level)&&level.getSeed()==seed&&server.getWorldData().getLevelName().equals(scratch)&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                Files.isRegularFile(save.resolve(".atlas-service"),LinkOption.NOFOLLOW_LINKS)&&
                previous.equals(f.batch())&&f.phase()==Phase.TRUCE&&f.service(player,1).won()&&
                !f.bows()&&f.owner()==1&&left>1&&left<=ReedFront.REST&&
                Math.abs(p.getX()-1109.5)<1&&Math.abs(p.getZ()-41.5)<1,"not the isolated promoted soldier at the fork");
        opening=now+left;
        server.getWorldData().overworldData().setGameTime(opening-1);
        check(level.getGameTime()==opening-1,"truce clock did not advance");
        log("BOW_CLOCK localQA=true world="+scratch+" previous="+previous+" skipped="+(left-1)+" opening="+opening);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void launched(EntityJoinLevelEvent event){
        var test=active;
        if(test==null||event.getLevel()!=test.level||!(event.getEntity() instanceof Arrow arrow)||
                !(arrow.getOwner() instanceof RoadFighter f)||f.gateSide()==0)return;
        int side=f.gateSide();
        if(!f.run().equals(test.batch)||!ReedFront.bowSlot(f.slot())||!test.missiles.add(arrow.getUUID())||
                arrow.shouldBeSaved()||arrow.pickup!=Arrow.Pickup.DISALLOWED||!test.out) {test.hazards++;return;}
        test.fired[side]++;
        log("BOW_FLIGHT batch="+f.run()+" side="+side+" slot="+f.slot()+" arrow="+arrow.getUUID());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event){
        var test=active;
        if(test==null||event.getEntity().level()!=test.level||event.getAmount()<=0||
                !(event.getSource().getEntity() instanceof RoadFighter source)||source.gateSide()==0)return;
        if(!(event.getEntity() instanceof RoadFighter victim)||!source.run().equals(test.batch)||
                !victim.run().equals(source.run())||victim.gateSide()==source.gateSide()||!test.out){
            test.hazards++;return;
        }
        if(event.getSource().getDirectEntity() instanceof Arrow arrow){
            if(!test.missiles.contains(arrow.getUUID()))test.hazards++;
            test.impacts.add(new Impact(victim,source.gateSide(),victim.getHealth(),arrow.getUUID()));
        }
    }
    private void troops(ServerPlayer p,ReedFront f){
        boolean six=f.bows();
        if(!called&&six){
            check(step==Step.REINFORCED&&declined&&joined&&f.allegiance(player)==1&&
                    f.red()==3&&f.bay()==3&&f.arrows(1)==8&&f.arrows(2)==8,"automatic reinforcement");
        }
        for(int i=0;i<6;i++){
            if(!six&&ReedFront.bowSlot(i)){check(f.hp(i)==0,"early archer");continue;}
            check(f.hp(i)<=(called?life[i]:20),"restored soldier "+i);
            life[i]=f.hp(i);
            if(life[i]==0)continue;
            var body=(RoadFighter)level.getEntity(RoadFighter.id(level,batch,i));
            check(body!=null&&body.isAlive()&&body.gateSide()==ReedFront.formationSide(i)&&
                    body.getHealth()==life[i]&&!body.gateHostile(p)&&body.arrowsSpent()==f.spent(i),
                    "missing fighter or mismatched quiver "+i);
            if(!resumed&&reload==null&&ids[i]!=0)check(body.getId()==ids[i],"existing rank respawned "+i);
            ids[i]=body.getId();
            if(!ReedFront.bowSlot(i))continue;
            if(f.phase()==Phase.STANDOFF)check(body.getMainHandItem().is(Items.BOW),"unarmed reinforcement");
            if(body.isUsingItem()&&body.getUseItem().is(Items.BOW))draws|=body.gateSide();
        }
        if(!six&&step==Step.AGAIN)declined=true;
        if(six&&!called){
            log("BOW_ADDED batch="+batch+" original=4 red=3 bay=3 arrows=8,8 declined=true");
            called=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.FIRST){first.sample(p);return;}
        if(reload!=null&&(!reload.done()||p.isRemoved()))return;
        if(!started){
            first.verify(p);
            level=p.serverLevel();feet=p.position();previous=ReedFront.get(level).batch();
            active=this;started=true;
        }
        boolean back=reload!=null&&!resumed;
        if(back){
            check(p.serverLevel()!=level&&feet.distanceToSqr(p.position())<.04,"not the same encampment");
            level=p.serverLevel();
        }
        var f=ReedFront.get(level);
        var s=f.service(player,1);
        var b=VoyageBook.get(level);
        double stride=p.position().subtract(feet).horizontalDistance();
        check(player.equals(p.getUUID())&&level==p.serverLevel()&&p.isAlive()&&p.getInventory().isEmpty()&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&!p.isPassenger()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                stride<1.3&&!b.locked()&&!f.locked()&&b.coins(player)==6&&b.escorts.live(player)==null&&
                s.rank()==ReedService.Rank.REGULAR&&s.merit()==1&&!s.pending()&&hazards==0,"unsafe post or merit change");
        walked+=stride;feet=p.position();
        if(opening==0){if(step==Step.CLOCK)skipTruce(p,f);return;}
        long now=level.getGameTime();
        if(batch==null){
            check(now==opening&&f.phase()==Phase.STANDOFF&&!previous.equals(f.batch())&&f.owner()==1&&
                    !f.bows()&&f.allegiance(player)==0&&f.red()==2&&f.bay()==2,"wrong second muster");
            batch=f.batch();
            log("BOW_MUSTER batch="+batch+" previous="+previous+" red=2 bay=2");
        }
        check(batch.equals(f.batch())&&f.supplied()==0&&!s.won(),"changed battle or award");
        if(!joined&&f.allegiance(player)==1){check(step==Step.REQUEST,"forced volunteer");joined=true;}
        if(!out&&f.allegiance(player)==-1){check(step==Step.OUT&&called,"unexpected withdrawal");out=true;}
        check(f.allegiance(player)==(f.phase()==Phase.TRUCE?0:out?-1:joined?1:0),"allegiance changed");
        if(f.phase()==Phase.WAR&&war==0){
            check(now==opening+ReedFront.MUSTER&&out&&called&&step==Step.DRAW,"early engagement");
            war=now;log("BOW_START batch="+batch+" wait="+(war-opening)+" neutral=true");
        }
        for(var hit:impacts){
            float loss=hit.hp-hit.victim.getHealth();
            if(loss>0){
                hits++;
                log("BOW_HIT batch="+batch+" side="+hit.side+" target="+hit.victim.gateSide()+
                        " loss="+loss+" arrow="+hit.arrow);
            }
        }
        impacts.clear();
        if(f.phase()!=Phase.TRUCE){
            if(ReedGate.active(level))troops(p,f);
            else check(!called,"deserted local battle");
        }else if(phase!=Phase.TRUCE){
            check(war!=0&&resumed&&now-war<=ReedFront.BATTLE&&hits>0&&f.bows()&&!ReedGate.active(level),"unfinished skirmish");
            var saved=ReedFront.read(f.save(new CompoundTag()));
            check(!saved.locked()&&saved.owner()==f.owner()&&saved.bows(),"unreadable bow truce");
            owner=f.owner();red=f.arrows(1);bay=f.arrows(2);
            log("BOW_TRUCE batch="+batch+" ticks="+(now-war)+" owner="+owner+" arrows="+red+","+bay);
        }
        if(back){
            check(f.phase()==Phase.WAR&&f.spent(2)>0&&f.spent(4)>0,"no paid shots after reload");
            resumed=true;
        }
        phase=f.phase();
    }
    private void move(Step to){age=0;step=to;}
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private void click(ReedGateClient ui,Button button,Step to){
        if(button!=null&&button.active&&button.visible){move(to);press(ui,button);}
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String label,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,"regional_bows_"+label);
        return !writing;
    }
    private void menu(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(age<6||!(mc.screen instanceof ReedGateClient ui))return;
        check(ui.side()==1&&ui.rank()==ReedService.Rank.REGULAR&&ui.merit()==1,"wrong post or soldier");
        switch(step){
            case VISIT->{
                check(!ui.bows()&&ui.bowsButton()==null&&ui.allegiance()==0,"request before joining");
                click(ui,ui.joinButton(),Step.JOIN);
            }
            case JOIN->click(ui,ui.confirmButton(),Step.REQUEST);
            case REQUEST,AGAIN->{
                if(!joined||ui.allegiance()!=1||ui.bowsButton()==null||!ui.bowsButton().active)return;
                check(!ui.bows(),"order before confirmation");
                boolean again=step==Step.AGAIN;
                if(photo(mc,shot,again?"cancel":"offer",!again||declined))
                    click(ui,ui.bowsButton(),again?Step.ACCEPT:Step.DECLINE);
            }
            case DECLINE->click(ui,ui.backButton(),Step.AGAIN);
            case ACCEPT->click(ui,ui.confirmButton(),Step.REINFORCED);
            case REINFORCED->{
                if(!called||!ui.bows())return;
                check(ui.arrows(1)==8&&ui.arrows(2)==8&&ui.bowsButton()==null,"repeat reinforcement");
                if(photo(mc,shot,"confirmed",true))click(ui,ui.withdrawButton(),Step.OUT);
            }
            case OUT->{
                if(photo(mc,shot,"neutral",out&&ui.bows()&&ui.allegiance()==-1)){ui.onClose();move(Step.LEAVE);}
            }
            case END->{
                check(ui.truce()&&ui.owner()==owner&&ui.bows()&&ui.arrows(1)==red&&ui.arrows(2)==bay&&
                        ui.allegiance()==0&&ui.bowsButton()==null,"wrong ending on the stone post");
                if(photo(mc,shot,"post",true)){ui.onClose();move(Step.DONE);}
            }
            default->throw new AssertionError("unknown archery menu "+step);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.FIRST){if(first.drive(mc,shot))move(Step.CHECK);return false;}
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        if(step==Step.SAVE){
            if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.BOWS);
            if(reload.rejoin(mc))move(Step.RESUME);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(++age%400==0)log("BOW_WAIT step="+step+" phase="+phase+" pos="+mc.player.position()+" draws="+draws+" hits="+hits);
        check(age<(step==Step.DRAW?ReedFront.MUSTER+400:1600),"archer journey timeout "+step);
        switch(step){
            case CHECK->{if(started)move(Step.EXIT);}
            case EXIT->{if(go(mc,1109.5,65.5))move(Step.FORK);}
            case FORK->{if(go(mc,1109.5,41.5))move(Step.CLOCK);}
            case CLOCK->{if(phase==Phase.STANDOFF)move(Step.APPROACH);}
            case APPROACH->{if(go(mc,1109.5,65.5))move(Step.ARCH);}
            case ARCH,RETURN->{if(go(mc,1109.5,76.5))move(step==Step.ARCH?Step.POST:Step.READ);}
            case POST,READ->{
                var pos=ReedGate.post(1);
                if(age>5&&mc.screen==null&&walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)&&
                        mc.hitResult instanceof BlockHitResult hit&&hit.getBlockPos().equals(pos)){
                    mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
                    log("BOW_POST batch="+batch+" n="+(++posts)+" at="+pos);
                    move(step==Step.POST?Step.VISIT:Step.END);
                }
            }
            case LEAVE->{if(go(mc,1110.2,65.5))move(Step.LOOK);}
            case LOOK->{if(go(mc,1111.3,64.8))move(Step.RANKS);}
            case RANKS,DRAW,VOLLEY,RESUME,VERDICT->{
                boolean aim=walk.face(mc,1109.5,y+1.4,75.5);
                switch(step){
                    case RANKS->{
                        boolean seen=true;
                        for(int i=0;i<6;i++)if(!(mc.level.getEntity(ids[i]) instanceof RoadFighter f)||
                                !f.isAlive()||f.visibleEnemy()||ReedFront.bowSlot(i)&&!f.getMainHandItem().is(Items.BOW))seen=false;
                        if(photo(mc,shot,"ranks",aim&&seen))move(Step.DRAW);
                    }
                    case DRAW->{if(photo(mc,shot,"draw",aim&&draws==3))move(Step.VOLLEY);}
                    case VOLLEY->{if(photo(mc,shot,"hit",aim&&hits>0&&fired[1]>0&&fired[2]>0))move(Step.SAVE);}
                    case RESUME->{if(photo(mc,shot,"resumed",aim&&resumed&&phase==Phase.WAR))move(Step.VERDICT);}
                    case VERDICT->{if(photo(mc,shot,"verdict",aim&&phase==Phase.TRUCE))move(Step.RETURN);}
                    default->throw new AssertionError(step);
                }
            }
            case DONE->{return mc.screen==null&&age>14;}
            default->menu(mc,shot);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var f=ReedFront.get(p.serverLevel());
        check(step==Step.DONE&&phase==Phase.TRUCE&&f.bows()&&f.batch().equals(batch)&&
                owner==f.owner()&&resumed&&reload.done()&&walked>77&&posts==2&&fired[1]>0&&fired[2]>0&&
                hits>0&&hazards==0&&p.isAlive()&&p.onGround(),"incomplete two-campaign test");
        log("REGIONAL_BOW_OK batch="+batch+" previous="+previous+" posts=2 fired="+fired[1]+","+fired[2]+
                " hits="+hits+" neutral=true owner="+owner+" merit=1 saved=true silver=6 walked="+walked);
    }
}
