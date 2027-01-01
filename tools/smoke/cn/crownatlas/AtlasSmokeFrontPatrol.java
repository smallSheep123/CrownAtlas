package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.ReedPatrol.State.*;

/** Continue the earned commission, walking the outbound and return routes.
 * Only physical weapons in the live scene can supply the encounter evidence. */
final class AtlasSmokeFrontPatrol implements AtlasSmokeRegional {
    private enum Step { TERM,POST,OPEN,ASK,CANCEL,AGAIN,YES,OUT,NORTH,FORK,FILE,ROAD,CONTACT,
        WARNING,RETREAT,WATCH,CLEAR,REACH,AID,RETRY,FILE_OUT,SAVE,RESTORE,EAST,HOME,RETURN,TURN,ARCH,FINAL,READ,CHECK,DONE }
    private AtlasSmokeFrontCaptain career;
    private final List<String> frames;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line road=CoachMotion.route(3,158);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID who;
    private final boolean rescue;
    private Vec3 runnerFeet;
    private double escorted;
    private volatile boolean warned,helped,back;
    private volatile Step step=Step.TERM;
    private volatile AtlasSmokeFreeMarchSave reload;
    private final UUID[] actors=new UUID[4];
    private volatile UUID batch,run;
    private Vec3 previous;
    private final Vec3[] last=new Vec3[2];
    private final double[] travel=new double[2];
    private final float[] health={20,20};
    private double distance;
    private volatile boolean ordered,formed,posted,engaged,cleared,returned,resumed;
    private volatile ReedPatrol.View result;
    private int age,pauses,metres;
    private boolean writing;
    private float raider=20;
    private int hits;
    AtlasSmokeFrontPatrol(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,false);
    }
    AtlasSmokeFrontPatrol(ServerPlayer p,Path save,String scratch,long seed,boolean rescue){
        this.rescue=rescue;
        this.save=save;this.seed=seed;this.scratch=scratch;who=p.getUUID();
        career=new AtlasSmokeFrontCaptain(p,save,scratch,seed);
        var initial=career.frames();
        var names=new ArrayList<>(initial.subList(0,initial.indexOf("regional_captain_rank")+1));
        for(var id:List.of("terms","out","file","contact","fight","clear","resumed","home","closed")){
            if(rescue&&id.equals("contact"))names.add("regional_detail_warning");
            if(rescue&&id.equals("resumed")){names.add("regional_detail_aid");names.add("regional_detail_escort");}
            names.add("regional_detail_"+id);
        }
        frames=List.copyOf(names);
    }
    @Override public List<String> frames(){return frames;}
    private void runner(ServerPlayer p,ReedPatrol r){
        var e=p.serverLevel().getEntity(actors[2]);
        if(e==null)return;
        check(e instanceof RoadFighter f&&f.courier()&&f.isAlive()&&f.owner().equals(who)&&f.run().equals(run)&&
                f.getHealth()==6&&f.getMainHandItem().is(net.minecraft.world.item.Items.PAPER)&&
                f.isShiftKeyDown()!=r.helping(),"wrong runner or a third armed soldier");
        if(!warned&&r.rescue()==ReedPatrol.Rescue.SEEN){
            check(!engaged&&posted&&r.hp(3)==20&&p.hasLineOfSight(e)&&p.distanceTo(e)>16,
                    "no time to choose a detour");
            log("RESCUE_SEEN run="+run+" body="+actors[2]+" gap="+p.distanceTo(e));
            warned=true;
        }
        if(runnerFeet!=null){
            double d=e.position().subtract(runnerFeet).horizontalDistance();
            check(d<1.6,"jumping courier "+d);
            if(helped)escorted+=d;
        }
        runnerFeet=e.position();
        if(!r.helping()){check(!helped,"abandoned runner");return;}
        if(!helped){
            check(cleared&&warned&&p.getMainHandItem().isEmpty()&&p.distanceTo(e)<=3.25&&p.hasLineOfSight(e),
                    "assisted without real contact");
            log("RESCUE_HELP run="+run+" body="+actors[2]+" gap="+p.distanceTo(e)+" empty=true");
            helped=true;
        }
        if(resumed&&!back){
            check(r.feet(2).distanceToSqr(e.position())<.64,"runner not at saved feet");
            log("RESCUE_BACK run="+run+" body="+actors[2]+" walked="+escorted);
            back=true;
        }
    }
    private void observe(ServerPlayer p,ReedPatrol r){
        var level=p.serverLevel();
        var v=r.view(batch,who,1);
        if(v.state()==NONE){check(run==null,"patrol disappeared");return;}
        check(ordered&&r.run()!=null&&!r.run().equals(batch)&&r.run().equals(ReedPatrol.identity(batch,who,1)),
                "borrowed public or private roster");
        if(run==null){
            for(int slot=0;slot<actors.length;slot++)actors[slot]=RoadFighter.id(level,r.run(),slot);
            run=r.run();
            check(r.active()&&r.hp(0)==20&&r.hp(1)==20,"short issue");
            log("DETAIL_ISSUE batch="+batch+" run="+run+" men=2 silver=6");
        }
        check(run.equals(r.run())&&r.hp(3)<=raider&&r.hp(0)<=health[0]&&r.hp(1)<=health[1],
                "changed officer, wounded guard or sentry");
        if(v.state()==HOME){
            check(resumed&&cleared&&v.living()>0,"premature handover");
            if(!returned){
                var station=road.stop(3);
                check(p.position().distanceToSqr(station.x(),station.y(),station.z())<32&&distance>175,
                        "handed over away from the stand");
                for(int i=0;i<2;i++)if(r.hp(i)>0)check(travel[i]>158&&r.feet(i).distanceToSqr(p.position())<15*15,
                        "missing soldier at the stand "+i+" walked="+travel[i]);
                if(rescue){
                    check(back&&r.rescue()==ReedPatrol.Rescue.SAFE&&escorted>50&&
                            ReedPatrolMarch.arrived(r.feet(2))&&runnerFeet.distanceToSqr(r.feet(2))<2.56,"runner left behind");
                    log("RESCUE_HOME run="+run+" body="+actors[2]+" walked="+escorted+" silver=6");
                }else check(r.rescue()==ReedPatrol.Rescue.PASSED,"forced aid on the ordinary patrol");
                log("DETAIL_HOME run="+run+" living="+v.living()+" wounded="+v.wounded()+" dead="+v.dead()+
                        " walked="+distance+" first="+travel[0]+" second="+travel[1]);
                result=v;returned=true;
            }
            for(var id:actors)if(id!=null)check(level.getEntity(id)==null,"ghost after return");
            return;
        }
        check(v.state()==OUT&&!returned,"lost regulars "+v);
        if(rescue)runner(p,r);
        int gathered=0;
        for(int i=0;i<2;i++){
            var f=level.getEntity(actors[i]);
            if(r.hp(i)==0||f==null)continue;
            check(f instanceof RoadFighter g&&g.isAlive()&&g.run().equals(run)&&g.slot()==i&&g.detailSide()==1&&
                    g.owner().equals(who)&&g.gateSide()==0&&!g.raider()&&!g.freelance()&&!g.patrolling()&&g.gear()==1&&
                    g.getHealth()==r.hp(i),"changed soldier or equipment");
            if(last[i]!=null){
                var dx=f.position().subtract(last[i]).horizontalDistance();
                check(dx<1.6,"teleported guard "+i+" by "+dx);
                travel[i]+=dx;
            }
            last[i]=f.position();
            if(f.distanceToSqr(p)<15*15)gathered++;
        }
        formed=gathered==v.living();
        var enemy=level.getEntity(actors[3]);
        if(!posted&&enemy instanceof RoadFighter other){
            check(other.isAlive()&&other.raider()&&other.getHealth()==20&&p.distanceToSqr(other)>32*32,
                    "bandit appeared at contact");
            log("DETAIL_WATCH run="+run+" gap="+p.distanceTo(other)+" hp=20");
            posted=true;
        }
        if(!engaged&&enemy!=null&&p.distanceToSqr(enemy)<9.25*9.25)engaged=true;
        if(r.hp(3)<raider){
            check(posted&&engaged,"unseen hit");
            log("DETAIL_HIT run="+run+" n="+(++hits)+" before="+raider+" after="+r.hp(3));
            raider=r.hp(3);
        }
        if(raider==0&&!cleared){
            log("DETAIL_CLEAR run="+run+" hits="+hits+" hp="+r.hp(0)+","+r.hp(1));
            cleared=true;
        }
        health[0]=r.hp(0);health[1]=r.hp(1);
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.TERM){career.sample(p);return;}
        if(p.isRemoved())return;
        // The walker is idle during a save, but its two guards are not.
        // Sample them on both sides of logout while the UI waits for the
        // host body. Keep the same single-tick stride limit throughout.
        if(reload!=null&&!reload.done()){
            observe(p,ReedPatrol.get(p.serverLevel()));return;
        }
        var level=p.serverLevel();
        if(batch==null){
            // The two-victory run holds old bodies and a prior server level.
            // Keep only the accepted rank before the second world reload.
            career=null;batch=ReedFront.get(level).batch();previous=p.position();
        }
        if(reload!=null&&!resumed){
            check(p.position().distanceToSqr(previous)<.04&&cleared,"wrong patrol reload");
            var r=ReedPatrol.get(level);
            check(run.equals(r.run())&&r.hp(3)==0&&r.hp(0)==health[0]&&r.hp(1)==health[1],"changed saved wounds");
            if(rescue)check(helped&&r.helping()&&runnerFeet.distanceToSqr(r.feet(2))<.64,"lost runner on disk");
            resumed=true;
        }
        var f=ReedFront.get(level);var b=VoyageBook.get(level);var r=ReedPatrol.get(level);
        var s=f.service(who,1);
        var stride=p.position().subtract(previous).horizontalDistance();
        check(p.serverLevel()==level&&p.getUUID().equals(who)&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&
                !p.isInWaterOrBubble()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&stride<1.35&&
                !r.locked()&&!b.locked()&&!f.locked()&&b.coins(who)==6&&b.escorts.live(who)==null&&
                b.contract(who)==null&&s.rank()==ReedService.Rank.CAPTAIN&&s.merit()==2&&s.won()&&
                f.orderSide()==0&&f.phase()==Phase.TRUCE&&f.allegiance(who)==0&&batch.equals(f.batch()),
                "rank, cash, escort, movement or gate changed at "+step);
        distance+=stride;previous=p.position();
        observe(p,r);
    }
    private void move(Step to){age=0;step=to;}
    private static boolean ready(Button b){return b!=null&&b.active&&b.visible;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String suffix,boolean condition){
        if(!condition&&!writing)return false;
        writing=!shot.test(mc,"regional_detail_"+suffix);
        return !writing;
    }
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.30)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean road(Minecraft mc,int distance){
        var at=road.at(3,distance);return go(mc,at.x(),at.z());
    }
    private boolean look(Minecraft mc,int slot){
        if(run==null)return false;
        for(var e:mc.level.entitiesForRendering())if(e instanceof RoadFighter g&&
                g.getUUID().equals(actors[slot])&&g.isAlive())
            return walk.face(mc,g.getX(),g.getY()+1.35,g.getZ());
        return false;
    }
    private void assist(Minecraft mc,BiPredicate<Minecraft,String> shot){
        var p=mc.player;
        if(!p.getMainHandItem().isEmpty()){
            for(int k=0;k<9;k++)if(p.getInventory().getItem(k).isEmpty()){
                if(age%8==1)KeyMapping.click(mc.options.keyHotbarSlots[k].getKey());
                return;
            }
            throw new IllegalStateException("no empty hotbar slot");
        }
        if(age<10||step==Step.RETRY&&!helped)return;
        for(var e:mc.level.entitiesForRendering())if(e instanceof RoadFighter f&&f.getUUID().equals(actors[2])){
            if(!walk.face(mc,f.getX(),f.getY()+1,f.getZ())||!(mc.hitResult instanceof EntityHitResult hit)||
                    hit.getEntity()!=f||!p.hasLineOfSight(f)||f.isShiftKeyDown()!=(step==Step.AID))return;
            if(!photo(mc,shot,step==Step.AID?"aid":"escort",true))return;
            check(mc.gameMode.interact(p,f,InteractionHand.MAIN_HAND).consumesAction(),"runner refused");
            if(step==Step.AID)move(Step.RETRY);
            else{log("RESCUE_RETRY run="+run+" body="+actors[2]);move(Step.FILE_OUT);}
            return;
        }
    }
    private void desk(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(age<7)return;
        if(step==Step.POST||step==Step.FINAL){
            var pos=ReedGate.post(1);
            if(mc.screen!=null||!walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)||
                    !(mc.hitResult instanceof BlockHitResult hit)||!hit.getBlockPos().equals(pos))return;
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
            move(step==Step.POST?Step.OPEN:Step.READ);return;
        }
        if(!(mc.screen instanceof ReedGateClient ui))return;
        check(ui.side()==1&&ui.truce()&&ui.rank()==ReedService.Rank.CAPTAIN&&ui.merit()==2,"wrong desk");
        switch(step){
            case OPEN,READ->{if(ready(ui.fileButton())){move(step==Step.OPEN?Step.ASK:Step.CHECK);press(ui,ui.fileButton());}}
            case ASK,AGAIN->{
                check(run==null&&ui.patrol().state()==NONE&&ready(ui.patrolButton()),"cancelled or unavailable commission");
                move(step==Step.ASK?Step.CANCEL:Step.YES);press(ui,ui.patrolButton());
            }
            case CANCEL->{
                if(photo(mc,shot,"terms",ready(ui.confirmButton())&&ready(ui.backButton()))){
                    move(Step.AGAIN);press(ui,ui.backButton());
                }
            }
            case YES->{if(ready(ui.confirmButton())){ordered=true;move(Step.OUT);press(ui,ui.confirmButton());}}
            case OUT->{
                if(photo(mc,shot,"out",formed&&ready(ui.patrolButton())&&ui.patrol().state()==OUT)){
                    ui.onClose();move(Step.NORTH);
                }
            }
            case CHECK->{
                check(ui.patrol().equals(result)&&!ready(ui.patrolButton())&&!ready(ui.captainButton()),"second pair available");
                if(photo(mc,shot,"closed",true)){ui.onClose();move(Step.DONE);}
            }
            default->throw new IllegalStateException("patrol menu "+step);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.TERM){
            career.drive(mc,shot);
            if(career.handOverPatrol())move(Step.POST);
            return false;
        }
        if(step==Step.SAVE){
            // Finish braking while the server sampler is still tracking
            // every stride. The save controller freezes that reference.
            if(reload==null){
                walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
                if(++age<24)return false;
            }
            if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.DETAIL);
            if(reload.rejoin(mc))move(Step.RESTORE);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        if(++age%250==0)log("DETAIL_WAIT step="+step+" feet="+mc.player.position()+" formed="+formed+" target="+raider);
        check(age<1400,"patrol timeout "+step+" feet="+mc.player.position());
        switch(step){
            case NORTH->{if(go(mc,1109.5,65.5))move(Step.FORK);}
            case FORK->{if(road(mc,160))move(Step.FILE);}
            case FILE->{
                if(photo(mc,shot,"file",formed&&look(mc,0)&&age>15)){metres=140;move(Step.ROAD);}
            }
            case ROAD->{if(road(mc,metres)&&(metres-=20)==80)move(rescue?Step.WARNING:Step.CONTACT);}
            case WARNING->{
                if(!warned&&age>30)road(mc,93);
                if(photo(mc,shot,"warning",warned&&look(mc,3)))move(Step.CONTACT);
            }
            case CONTACT->{
                if(!engaged)road(mc,85);
                if(engaged&&photo(mc,shot,"contact",look(mc,3)||age>120))move(Step.RETREAT);
            }
            case RETREAT->{if(road(mc,96))move(Step.WATCH);}
            case WATCH->{
                if(photo(mc,shot,"fight",look(mc,cleared?0:3)||age>60))move(Step.CLEAR);
            }
            case CLEAR->{
                if(!cleared)look(mc,3);
                if(cleared&&photo(mc,shot,"clear",formed&&(look(mc,0)||age>110))){
                    metres=80;move(rescue?Step.REACH:Step.RESTORE);
                }
            }
            case REACH->{if(road(mc,metres)){if(metres==70)move(Step.AID);else metres=70;}}
            case AID,RETRY->assist(mc,shot);
            case FILE_OUT->{if(road(mc,60)&&age>95&&formed)move(Step.SAVE);}
            case RESTORE->{
                if(reload==null){
                    if(road(mc,metres)&&(metres-=20)==40)move(Step.SAVE);
                }else if(resumed&&photo(mc,shot,"resumed",formed&&(rescue?back&&look(mc,2):look(mc,0)||age>100))){
                    metres=40;move(Step.EAST);
                }
            }
            case EAST->{if(road(mc,metres)){if(metres==0)move(Step.HOME);else metres-=20;}}
            case HOME->{
                if(photo(mc,shot,"home",returned&&age>12)){metres=20;move(Step.RETURN);}
            }
            case RETURN->{if(road(mc,metres)&&(metres+=20)>160)move(Step.TURN);}
            case TURN->{if(go(mc,1109.5,65.5))move(Step.ARCH);}
            case ARCH->{if(go(mc,1109.5,76.5))move(Step.FINAL);}
            case DONE->{return mc.screen==null;}
            default->desk(mc,shot);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(step==Step.DONE&&run!=null&&posted&&engaged&&hits>0&&cleared&&resumed&&reload.done()&&
                returned&&distance>370&&p.onGround()&&who.equals(p.getUUID())&&
                ReedPatrol.get(p.serverLevel()).view(batch,who,1).equals(result),"unfinished patrol");
        log("REGIONAL_FRONT_PATROL_OK batch="+batch+" run="+run+" grade=CAPTAIN earned=2 silver=6 "+
                "saved=true clear=true returned=true repeat=false walked="+distance);
        if(rescue)log("REGIONAL_FRONT_RESCUE_OK batch="+batch+" run="+run+" body="+actors[2]+
                " saved=true safe=true repeat=false silver=6");
    }
}
