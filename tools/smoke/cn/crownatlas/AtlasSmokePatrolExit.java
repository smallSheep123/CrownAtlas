package cn.crownatlas;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.ReedPatrol.*;

/** No loadout, grant, AI edits or clock changes. Follow the existing scout
 * over the hill, without looting the cask. Ask the real courier, leave by
 * the same road the footmen walked, and reload partway through the rescue. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePatrolExit implements AtlasSmokeRegional {
    private static final String PREFIX="regional_patrol_exit_";
    private static final List<String> FRAMES=List.of("terms","issue","fork","slope","slit","west","road",
            "approach","offer","moving","pair","again","safe").stream().map(n->PREFIX+n).toList();
    private enum Step { SCOUT, APPROACH, LOOK, EARLY, ASK, CONFIRM, TURN, WEST, WAIT, SAVE, BACK, HOME, END, DONE }
    private static volatile AtlasSmokePatrolExit active;
    private AtlasSmokePatrolScout scout;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line road=CoachMotion.route(3,158);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID who;
    private final UUID[] ids=new UUID[4];
    private final Vec3[] last=new Vec3[4],parked=new Vec3[4];
    private final double[] distance=new double[4];
    private ServerLevel level;
    private UUID batch;
    private Vec3 previous;
    private long clock;
    private volatile long ask;
    private double walked;
    private int still;
    private boolean fresh;
    private volatile UUID run;
    private volatile Step step=Step.SCOUT;
    private volatile int clicks,signals;
    private volatile boolean crouched,met,out,ready,joined,safe;
    private boolean writing;
    private int age,uses,metres=20;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokePatrolExit(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;who=p.getUUID();
        level=p.serverLevel();scout=new AtlasSmokePatrolScout(p,save,scratch,seed,true);
        active=this;
    }
    @Override public List<String> frames(){return FRAMES;}
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active;
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        a.signals|=switch(t.getKey()){
            case "journey.crownatlas.front.patrol.exit.hint"->1;
            case "journey.crownatlas.front.patrol.exit.ask"->2;
            case "journey.crownatlas.front.patrol.exit.offer"->4;
            case "journey.crownatlas.front.patrol.exit.moving"->8;
            case "journey.crownatlas.front.patrol.rescue.safe"->16;
            case "journey.crownatlas.front.patrol.danger","journey.crownatlas.front.patrol.rescue.lost",
                    "journey.crownatlas.front.patrol.exit.unsafe"->32;
            default->0;
        };
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void greet(PlayerInteractEvent.EntityInteract e){
        var a=active;
        if(a==null||a.batch==null||!(e.getEntity() instanceof ServerPlayer p)||p.serverLevel()!=a.level||
                !a.who.equals(p.getUUID()))return;
        var r=ReedPatrol.get(a.level);
        check(e.getHand()==InteractionHand.MAIN_HAND&&e.getTarget()==a.level.getEntity(a.ids[RUNNER])&&
                p.getInventory().isEmpty()&&p.getX()<e.getTarget().getX()&&p.distanceTo(e.getTarget())<=3.25&&
                p.hasLineOfSight(e.getTarget())&&p.isShiftKeyDown()==(a.clicks!=1)&&a.clicks<3&&
                r.hp(BANDIT)==20&&!r.west()&&!r.helping()&&r.active(),"wrong courier or action");
        a.clicks++;
    }
    void checkpoint(ReedFront f,ReedPatrol r){
        check(ready&&!r.locked()&&!f.locked()&&batch.equals(f.batch())&&who.equals(r.owner())&&run.equals(r.run())&&
                r.inService(f)&&r.west()&&r.helping()&&r.order()==null&&f.service(who,1).merit()==2&&
                r.hp(0)==20&&r.hp(1)==20&&r.hp(BANDIT)==20,"history lost in the pass");
        for(int i=0;i<4;i++)check(r.feet(i).distanceToSqr(parked[i])<.04,"changed saved feet "+i);
    }
    private void observe(ServerPlayer p,ReedFront f,ReedPatrol r){
        boolean stable=true;
        for(int i=0;i<4;i++){
            var e=level.getEntity(ids[i]);
            if(e==null){check(fresh&&!joined,"lost escort slot "+i);return;}
            check(e instanceof RoadFighter g&&g.isAlive()&&g.slot()==i&&g.run().equals(run)&&g.owner().equals(who)&&
                    g.raider()==(i==BANDIT)&&g.courier()==(i==RUNNER)&&g.getHealth()==(i==RUNNER?6:20)&&
                    (i!=RUNNER||g.isShiftKeyDown()!=r.helping()),"changed escort slot "+i);
            var pos=e.position();
            if(last[i]!=null){
                var d=pos.subtract(last[i]);
                check(d.horizontalDistance()<1.5&&Math.abs(d.y)<1.5,"moved slot "+i+" "+last[i]+" -> "+pos);
                distance[i]+=d.horizontalDistance();
                stable&=d.length()<.01;
            }
            last[i]=pos;
            stable&=e.onGround()&&pos.distanceToSqr(r.feet(i))<.0001;
        }
        if(fresh&&!joined){
            checkpoint(f,r);unique(p);
            log("EXIT_BACK run="+run+" ids=4 sameFeet=4 courier=6 raider=20");
            joined=true;
        }
        if(!met&&step==Step.LOOK&&stable&&ReedExit.covered(r,who,p.position())){
            unique(p);met=true;
            log("EXIT_REAR run="+run+" west=true men=2 gap="+p.position().distanceTo(last[BANDIT])+" courier=6 raider=20");
        }
        if(!out&&r.helping()){
            check(met&&clicks==3&&ask>0&&clock>=ask+8&&clock<=ask+200&&crouched&&r.west(),"automatic rescue");
            log("EXIT_TAKEN run="+run+" at="+clock+" clicks=3 crouch=true escort=true raider=20");
            out=true;
        }else if(!out&&clicks==2&&ask==0){
            check(met&&!r.west()&&!crouched,"bound by a question");
            ask=clock;
            log("EXIT_ASK run="+run+" at="+ask+" firstRejected=true bound=false");
        }
        if(step==Step.WAIT&&!ready){
            still=stable&&p.onGround()&&p.distanceToSqr(last[RUNNER])<12*12?still+1:0;
            if(still>=20){
                check(out&&distance[RUNNER]>16&&r.helping()&&!ReedPatrolMarch.arrived(last[RUNNER]),
                        "no independent movement before save");
                unique(p);System.arraycopy(last,0,parked,0,4);
                ready=true;
                log("EXIT_WAIT run="+run+" metres="+distance[RUNNER]+" still="+still+" raider=20");
            }
        }
    }
    private void unique(ServerPlayer p){
        var found=new HashSet<UUID>();
        for(var g:level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(96),
                e->e.isAlive()&&run.equals(e.run()))){
            check(g.slot()>=0&&g.slot()<4&&ids[g.slot()].equals(g.getUUID())&&found.add(g.getUUID()),
                    "duplicate escort");
        }
        check(found.size()==4,"incomplete escort");
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SCOUT){scout.sample(p);return;}
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();boolean change=l!=level;
        if(change){
            check(ready&&!fresh&&p.position().distanceToSqr(previous)<.04,"changed world or player position");
            level=l;fresh=true;
        }
        var f=ReedFront.get(l);var r=ReedPatrol.get(l);var b=VoyageBook.get(l);
        if(batch==null){
            batch=f.batch();
            check(run.equals(ReedPatrol.identity(batch,who,1))&&p.getX()<1010,"not at the western turn");
            for(int i=0;i<4;i++)ids[i]=RoadFighter.id(level,run,i);
        }
        long now=l.getGameTime();
        check(!f.locked()&&!r.locked()&&!b.locked()&&batch.equals(f.batch())&&run.equals(r.run())&&
                !r.available(batch)&&r.order()==null&&r.hp(0)==20&&r.hp(1)==20&&r.hp(BANDIT)==20&&
                f.service(who,1).rank()==ReedService.Rank.CAPTAIN&&f.service(who,1).merit()==2&&
                p.isAlive()&&p.getUUID().equals(who)&&p.getHealth()==20&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                p.getInventory().isEmpty()&&!p.isInWall()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                b.coins(who)==6&&b.escorts.live(who)==null&&b.contract(who)==null&&now==l.getDayTime()&&
                (clock==0||change||now==clock+1),"combat, foreign orders or changed clock");
        if(previous!=null){
            var d=p.position().subtract(previous);
            check(d.horizontalDistance()<1.35&&Math.abs(d.y)<1.5,"player jumped");
            walked+=d.horizontalDistance();
        }
        previous=p.position();clock=now;crouched=p.isShiftKeyDown();
        if(r.active()){
            check(r.inService(f)&&!safe&&(!out||r.west()&&r.helping()),"dropped the escort");
            observe(p,f,r);
        }else if(!safe){
            check(joined&&r.view(batch,who,1).state()==State.HOME&&r.west()&&r.rescue()==Rescue.SAFE&&
                    ReedPatrolMarch.arrived(p.position())&&ReedPatrolMarch.arrived(r.feet(RUNNER))&&
                    distance[RUNNER]>54&&distance[0]>52&&distance[1]>52,"premature or failed return");
            for(var id:ids)check(l.getEntity(id)==null,"patrol body after return");
            log("EXIT_SAFE run="+run+" courier="+distance[RUNNER]+" first="+distance[0]+" second="+distance[1]+
                    " men=2 rescue=SAFE raider=20");
            safe=true;
        }
    }
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.26)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean road(Minecraft mc,int d,double dz){
        var a=road.at(3,d);return go(mc,a.x(),a.z()+dz);
    }
    private RoadFighter runner(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())
            if(e instanceof RoadFighter g&&g.isAlive()&&g.getUUID().equals(ids[RUNNER]))return g;
        return null;
    }
    private boolean see(Minecraft mc){
        var f=runner(mc);
        return f!=null&&walk.face(mc,f.getX(),f.getY()+1.15,f.getZ());
    }
    private void click(Minecraft mc,int n,boolean shift){
        var f=runner(mc);var p=mc.player;
        mc.options.keyShift.setDown(shift);
        if(uses!=n||clicks!=n||age<14||f==null||!see(mc)||shift!=crouched||p.isShiftKeyDown()!=shift||
                !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=f||!p.hasLineOfSight(f)||
                !p.onGround()||p.getDeltaMovement().horizontalDistance()>.004||!p.getMainHandItem().isEmpty())return;
        uses++;KeyMapping.click(mc.options.keyUse.getKey());
    }
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> shot,String label,boolean valid){
        if(!writing&&!valid)return false;
        writing=!shot.test(mc,PREFIX+label);return !writing;
    }
    private void next(Step phase){step=phase;age=0;}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SCOUT){
            scout.drive(mc,(g,k)->shot.test(g,k.replace("regional_patrol_scout_",PREFIX)));
            var id=scout.westRoad();
            if(id!=null){run=id;next(Step.APPROACH);}
            return false;
        }
        if(step==Step.SAVE){if(reload.rejoin(mc))next(Step.BACK);return false;}
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);mc.options.keySprint.setDown(false);
        if(++age%180==0)log("EXIT_STALL step="+step+" pos="+p.position()+" pair="+last[0]+"/"+last[1]+
                " courier="+last[2]+" raider="+last[3]+" signals="+signals+" clicks="+clicks+" uses="+uses);
        check(age<900&&signals<32,"exit blocked at "+step+" signals="+signals);
        switch(step){
            case APPROACH->{if(road(mc,68,1.95))next(Step.LOOK);}
            case LOOK->{if(snap(mc,shot,"approach",met&&age>12&&see(mc)))next(Step.EARLY);}
            case EARLY->{click(mc,0,true);if(clicks==1&&(signals&2)!=0)next(Step.ASK);}
            case ASK->{
                click(mc,1,false);
                if(snap(mc,shot,"offer",clicks==2&&(signals&4)!=0&&ask>0&&see(mc)))next(Step.CONFIRM);
            }
            case CONFIRM->{
                click(mc,2,true);
                if(snap(mc,shot,"moving",out&&(signals&8)!=0&&see(mc)))next(Step.TURN);
            }
            case TURN->{if(road(mc,64,-.4))next(Step.WEST);}
            case WEST->{if(road(mc,40,0))next(Step.WAIT);}
            case WAIT->{
                if(snap(mc,shot,"pair",ready&&see(mc))){
                    reload=AtlasSmokeFreeMarchSave.exiting(mc,save,scratch,seed,this);next(Step.SAVE);
                }
            }
            case BACK->{if(snap(mc,shot,"again",joined&&age>=12&&see(mc)))next(Step.HOME);}
            case HOME->{if(road(mc,metres,0)){if(metres==0)next(Step.END);else metres-=20;}}
            case END->{if(snap(mc,shot,"safe",age>10&&safe&&(signals&16)!=0))next(Step.DONE);}
            case DONE->{return age>5;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(step==Step.DONE&&signals==31&&clicks==3&&uses==3&&met&&out&&ready&&reload.done()&&joined&&safe&&
                walked>66,"incomplete courier rescue "+signals+" "+walked);
        active=null;
        log("REGIONAL_PATROL_EXIT_OK batch="+batch+" run="+run+" clicks=3 signals=31 prior=2 silver=6"+
                " natural=true unarmed=true westWalk="+walked);
    }
}
