package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** Single-world geometry regression, NOT the complete multi-day playthrough.
 * Only yesterday's public wagon and the clock are initialized. Today's
 * wagon, private woodland contract, bodies, handover and money run live. */
final class AtlasSmokeEscortPassing implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_passing_yield","regional_passing_cross","regional_passing_paid");
    private static final List<Stage> STAGES=List.of(Stage.ROAD,Stage.FORK,Stage.WOODS,Stage.CLEAR,Stage.ARRIVED);
    private static final EscortTrail.Path PATH=EscortTrail.route(true);
    private final AtlasSmokeSaddle delivery;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(true);
    private final UUID owner;
    private UUID batch,job;
    private Vec3 last,prior;
    private double travel,peak,peakZ=-10;
    private long sold,arrived,first;
    private long progress;
    private int stages,blocked;
    private boolean old;
    private volatile boolean start,hold,verge,crossed,done;
    private volatile int publicId=-1,privateId=-1,keeper=-1;
    private volatile String where="departure";
    private int age,photo,exit;
    private boolean receipt,opened,pending;

    AtlasSmokeEscortPassing(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();
        delivery=new AtlasSmokeSaddle(p,save,scratch,seed);
        var level=p.serverLevel();var server=level.getServer();var home=save.getParent().getParent();
        var b=VoyageBook.get(level);var road=b.bridge;
        long now=level.getGameTime();
        int guards=RoadCamp.get(level).count();
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&RoadCamp.single(level)&&
                server.isSingleplayerOwner(p.getGameProfile())&&level==server.overworld()&&level.getSeed()==seed&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getParent().endsWith(".localbuild")&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.resolve("saves").resolve(scratch).equals(save)&&server.getWorldData().getLevelName().equals(scratch)&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                level.getDayTime()==now&&level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                now<BridgeJourney.BOOT&&road.journey.trip()==null&&road.party.mule()==null&&guards==3&&
                FirstStop.MAIN.feet().equals(p.blockPosition()),"unsafe passing clock "+now);
        // Use the ordinary distant rules to generate a lost first load.
        // No guards, bodies, private stock, cargo or player state are edited.
        long at=BridgeJourney.BOOT;
        check(road.journey.schedule(at,at,guards,false),"first public load");
        while(!road.journey.finished()&&at<6000){
            at+=20;
            road.journey.tick(at,at,guards,false,false);
        }
        var prior=road.journey.trip();
        check(prior.stage()==BridgeConsignment.Stage.RETREATED&&prior.stolen()==2&&prior.sold()==0&&
                b.coins(owner)==6&&b.escorts.live(owner)==null,"no reason for a forest departure");
        server.getWorldData().overworldData().setGameTime(23999);level.setDayTime(23999);
        b.setDirty();
        log("PASS_FIXTURE localQA=true first=RETREATED stolen=2 publicOnly=true until=23999 balance=6 private=0 world="+scratch+
                " from="+now+" distantThrough="+at);
    }
    @Override public List<String> frames(){return SHOTS;}

    // Re-probe the reported B save's feet against the actual wagon, geometry
    // and collision predicates. This reference box never moves any entity.
    private void before(ServerPlayer p,PackMule pack,RoadMule mule){
        var at=new Vec3(134.274,84,-1.351);
        var goal=EscortMarch.lead(Stage.CLEAR,PATH,200.870428);
        var d=new Vec3(goal.x()-at.x,0,goal.z()-at.z);
        var u=d.normalize();
        var north=new Vec3(.28*u.x+.9*u.z,0,.28*u.z-.9*u.x).normalize();
        var south=new Vec3(.28*u.x-.9*u.z,0,.28*u.z+.9*u.x).normalize();
        var h=pack.position().subtract(at);
        double gap=(pack.getBbWidth()+mule.getBbWidth())*.5+.07;
        var turn=new BridgePartyPath(true,true,PATH.length(),0);
        var next=turn.step(0,0).mark(true);
        var bound=BridgeParty.sweep(pack.getBoundingBox(),new Vec3(next.x()-pack.getX(),0,next.z()-pack.getZ()));
        AABB reference=mule.getBoundingBox().move(at.subtract(mule.position()));
        check(BridgePartyPath.onMark(turn.mark(true),pack.getX(),pack.getZ())&&
                RoadFooting.obstructed(u.x,u.z,d.length(),h.x,h.z,gap)&&
                RoadFooting.obstructed(south.x,south.z,hypot(.28,.9),h.x,h.z,gap)&&
                StreetLifeGround.laden(p.serverLevel(),at.x+.83*north.x,84,at.z+.83*north.z)==null&&
                !pack.getBoundingBox().intersects(reference)&&bound.intersects(reference),
                "old stop no longer mutually blocked at "+pack.position());
        log("PASS_OLD referenceOnly=true forward=blocked north=blocked south=blocked reverse=blocked actualPack="+
                pack.position()+" actualEscort="+mule.position()+" owner="+p.position());
        old=true;
    }
    @Override public void sample(ServerPlayer p){
        delivery.sample(p);
        var level=p.serverLevel();var b=VoyageBook.get(level);
        var trip=b.bridge.journey.trip();var c=b.escorts.live(owner);long now=level.getGameTime();
        check(level.getDayTime()==now&&p.isAlive()&&!p.isPassenger()&&p.getInventory().isEmpty()&&
                !b.locked()&&b.mounts.owned(owner)==null&&level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT),
                "clock, bag or owner changed");
        if(now<24000)return;
        if(batch==null)batch=trip.plan().batch();
        check(trip.plan().departure()==24300&&trip.plan().woods()&&batch.equals(trip.plan().batch())&&
                trip.stolen()==0&&!b.bridge.journey.robbed(),"wrong second departure");
        var pack=b.bridge.party.mule();var driver=b.bridge.party.merchant();
        if(!start&&trip.progress()>=781){
            check(trip.progress()==781&&pack!=null&&pack.grain()&&driver!=null&&pack.handler()==driver.getId(),
                    "second load not physically ahead");
            publicId=pack.getId();start=true;
            log("PASS_DISPATCH public="+publicId+" step="+trip.progress()+" batch="+batch+" tick="+now);
        }
        if(!start||done)return;
        check((trip.stage()==BridgeConsignment.Stage.DELIVERED||trip.side()==BridgeConsignment.Side.SCENE)&&
                pack!=null&&pack.isAlive()&&publicId==pack.getId()&&driver!=null&&driver.isAlive()&&
                driver.getId()==pack.handler()&&driver.identity().equals("bridge/"+batch+"/merchant"),
                "lost actual public bodies at "+now);
        if(prior!=null)check(pack.position().subtract(prior).horizontalDistance()<.19,"public jump");
        prior=pack.position();
        if(progress==trip.progress()&&progress>1900&&trip.stage()!=BridgeConsignment.Stage.DELIVERED){
            if(++blocked%80==5){
                var path=new BridgePartyPath(true,false,trip.metres(),0);
                var next=path.step(trip.plan().metres(progress+1),0);
                for(boolean animal:new boolean[]{true,false}){
                    LivingEntity e=animal?pack:driver;
                    var mark=next.mark(animal);
                    Vec3 ground=animal?StreetLifeGround.laden(level,mark.x(),e.getY(),mark.z()):
                            StreetLifeGround.footing(level,mark.x(),e.getY(),mark.z());
                    var check=ground==null?e.getBoundingBox():BridgeParty.sweep(e.getBoundingBox(),ground.subtract(e.position()));
                    var other=level.getEntitiesOfClass(LivingEntity.class,check,
                            o->o!=pack&&o!=driver&&o.isAlive()&&!o.isSpectator());
                    log("PASS_DELAY tick="+now+" held="+blocked+" progress="+progress+" pack="+animal+" here="+
                            e.position()+" ground="+ground+" busy="+driver.busy()+" blockers="+other);
                }
            }
        }else blocked=0;
        progress=trip.progress();
        if(c==null||!c.active())return;
        if(stages==0||STAGES.get(stages-1)!=c.stage){
            check(stages<STAGES.size()&&STAGES.get(stages)==c.stage,"skipped real stage "+c.stage);
            stages++;
            log("PASS_ROUTE stage="+c.stage+" tick="+now+" publicStep="+trip.progress()+" escort="+c.metres);
        }
        if(first==0){job=c.run;first=now;}
        check(c.run.equals(job)&&c.hp[MULE]==20&&!c.paused&&c.absent==0&&c.delivered==0&&c.failed==0&&
                b.coins(owner)==6,"private job changed before handover");
        var mule=(RoadMule)level.getEntity(RoadMule.id(level,job));
        check(mule!=null&&mule.isAlive()&&!mule.isInWall(),"missing real escort");
        if(last==null){
            check(mule.distanceToSqr(.5,83.5,45.5)<1,"not a loading-post start");
            privateId=mule.getId();
        }else{
            double distance=mule.position().subtract(last).horizontalDistance();
            travel+=distance;peak=max(peak,distance);
            check(privateId==mule.getId()&&distance<.45,"private jump "+last+" -> "+mule.position());
        }
        last=mule.position();
        if(c.stage!=Stage.CLEAR&&c.stage!=Stage.ARRIVED)return;
        where="private="+last+" public="+prior+" escort="+c.metres+" stage="+c.stage;
        hold=c.metres>=180&&trip.stage()!=BridgeConsignment.Stage.DELIVERED;
        if(hold)return;
        if(trip.stage()!=BridgeConsignment.Stage.DELIVERED)return;
        if(sold==0){
            sold=trip.time();
            // A closed receipt always returns to DISTANT. Check the final
            // physical mark below, not the retired accounting authority.
            check(trip.sold()==4&&trip.side()==BridgeConsignment.Side.DISTANT,"not an actual four-sack sale");
            before(p,pack,mule);
        }
        check(!mule.getBoundingBox().intersects(pack.getBoundingBox())&&
                !mule.getBoundingBox().intersects(driver.getBoundingBox()),"bodies crossed "+where);
        if(PATH.length()-c.metres<6.6)peakZ=max(peakZ,last.z);
        if(!verge&&peakZ>2&&prior.x>135.6&&c.stage==Stage.CLEAR){
            check(!pack.grain()&&old&&c.metres<PATH.length()-1.45&&
                    !b.march.inReach(p,true)&&p.distanceToSqr(mule)<14*14,"premature payment eligibility");
            log("PASS_YIELD stage=CLEAR silver=6 tick="+now+" sold="+sold+" "+where);
            verge=true;
        }
        if(!crossed&&verge&&prior.x<132.4&&last.x>prior.x){
            check(now>sold+300&&c.stage==Stage.CLEAR&&peakZ>2,"no unloading dwell");
            log("PASS_CROSS stage=CLEAR tick="+now+" "+where);crossed=true;
        }
        if(arrived==0&&c.stage==Stage.ARRIVED){
            check(crossed&&travel>198&&c.metres>=PATH.length()-1.45&&
                    mule.distanceToSqr(136.5,84,-2.5)<=3.65&&b.march.inReach(p,true),"early arrival "+where);
            arrived=now;
            keeper=level.getEntity(Wayfarer.stableId(level,EscortMarch.INN)).getId();
            log("PASS_ARRIVE stage=ARRIVED silver=6 tick="+now+" walked="+travel+" maxStep="+peak+" "+where);
            done=true;
        }
    }

    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        check(++age<4300,"passing timeout "+where+" player="+mc.player.position()+" frame="+photo);
        if(age%350==0)log("PASS_WAIT age="+age+" "+where+" player="+mc.player.position());
        if(!start){
            // Clear the loading lane for the south approach before either hire.
            if(walk.go(mc,2.34,47.35,.33))walk.face(mc,.5,84.6,33);
            return false;
        }
        // If incidental street traffic delays the wagon, stand back at the
        // merge. The real distance rule waits for the owner, then resumes.
        if(hold){walk.face(mc,133.8,85.1,1.05);return false;}
        if(!done&&verge||pending){
            boolean look=walk.face(mc,133.8,85.1,1.05);
            if(pending||look&&(photo==0||photo==1&&crossed)&&
                    mc.level.getEntity(publicId)!=null&&mc.level.getEntity(privateId)!=null){
                pending=!capture.test(mc,SHOTS.get(photo));
                if(!pending)photo++;
            }
            return false;
        }
        if(done&&exit<2){
            // Let the return train pass on our left before approaching the keeper.
            if(walk.go(mc,exit==0?128.9:132.7,3.15,.35))exit++;
            return false;
        }
        if(!receipt){
            delivery.drive(mc,(client,id)->{
                check(id.equals("regional_saddle_paid")&&photo==2,"missing passing shots or wrong receipt");
                if(!capture.test(client,SHOTS.get(2)))return false;
                receipt=true;photo++;return true;
            });
            return false;
        }
        if(!opened){
            if(mc.screen==null&&delivery.talk(mc,keeper))opened=true;
            return false;
        }
        if(!(mc.screen instanceof EscortClient.Panel panel))return false;
        check(panel.offer.place()==Place.SHELTER&&panel.offer.team().last==Result.DELIVERED&&
                panel.offer.team().delivered==1&&panel.offer.cash()==12&&panel.button(Act.GIVE,0)==null,"second payment");
        panel.onClose();return true;
    }
    @Override public void verify(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());var c=b.escorts.live(owner);
        check(done&&old&&photo==3&&opened&&receipt&&job!=null&&arrived>sold&&stages==5&&
                c!=null&&c.run==null&&c.stage==Stage.HOME&&c.last==Result.DELIVERED&&c.delivered==1&&
                c.failed==0&&c.count()==0&&b.coins(owner)==12&&p.getInventory().isEmpty(),"not one delivery");
        log("REGIONAL_ESCORT_PASSING_OK sold=4 deliveries=1 payout=6 silver=12 duplicate=false public="+
                batch+" private="+job+" escortTicks="+(arrived-first)+" publicToArrival="+(arrived-sold));
    }
}
