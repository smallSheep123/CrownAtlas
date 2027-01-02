package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestCampaign.Phase;
import static cn.crownatlas.WestRoute.*;

/** Remain with the eastern camp through the entire 200-tick dispatch window.
 * Only the existing isolated clock offset is used. No scripted NPC, combat,
 * position, inventory, time of day, conversation or settlement. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestCamp implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeWestCamp> active=new WeakReference<>(null);
    private static final int START=14400,CALL=16400,OPEN=17400;
    private static final List<String> FRAMES=List.of("arrive","rest","dispatch","again","back","battle")
            .stream().map(s->"regional_west_camp_"+s).toList();
    private enum Step {NORTH,WEST,ROAD,WAIT,RAIL,ENTER,AISLE,ASK,REST,TURN,DISPATCH,AGAIN,ANSWER,
        SAVE,BACK,REPLY,LEAVE,GAP,LANE,BEND,EDGE,WATCHING,BATTLE,DONE}
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeWestJoin road;
    private final RoadFighter[] actors=new RoadFighter[24];
    private final Vec3[] posts=new Vec3[24];
    private ServerLevel level;
    private AtlasSmokeFreeMarchSave reload;
    private Vec3 feet,front;
    private double metres;
    private boolean turn,station,priorMet,changed;
    private int peak,window;
    private volatile long tick;
    private volatile UUID prior,batch;
    private volatile int officer,incoming,seen,replies,wrong;
    private volatile boolean both,stationed,back,released,war;
    private volatile Step step=Step.NORTH;
    private boolean writing;
    private int shots,clicks;
    AtlasSmokeWestCamp(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        level=p.serverLevel();owner=p.getUUID();feet=p.position();
        road=new AtlasSmokeWestJoin(p,save,scratch,seed);
    }
    @Override public List<String> frames(){return FRAMES;}
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        if(t.getKey().equals("journey.crownatlas.west.camp")){
            var v=t.getArgs();
            if(v.length==2&&v[0] instanceof Component flag&&v[1] instanceof Component to&&
                    flag.getString().equals(SandColors.name(1).getString())&&to.getString().equals(Waystation.town(134).getString()))
                a.replies++;
            else a.wrong++;
        }else if(t.getKey().matches("journey\\.crownatlas\\.west\\.(invite|sworn|deploy|count|campLine|officer|detour|scout\\..+)"))a.wrong++;
    }
    private void money(VoyageBook b){
        check(!b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&b.contract(owner)==null,"changed civilian");
    }
    CompoundTag snapshot(VoyageBook b,WestCampaign c,long now,long sun){
        money(b);
        var t=c.save(new CompoundTag());
        check(!c.locked()&&c.phase()==Phase.MARCH&&c.started()==CALL&&batch.equals(c.batch())&&
                !c.met(owner)&&c.fight()!=null&&c.fight().pledgedSide(owner)==0&&
                prior.equals(c.scene.camp.batch())&&c.scene.camp.count()==12&&t.getInt("v")==5&&
                now-sun==12000&&now>=CALL+200&&now<OPEN,"bad west camp on disk or login");
        return t;
    }
    private void identity(ServerPlayer p,RoadFighter man,int i,UUID run){
        var group=SandFront.group(run,i);
        check(man.sandIndex()==i&&group.equals(man.run())&&owner.equals(man.owner())&&
                man.getUUID().equals(RoadFighter.id(level,group,i%6))&&level.getEntity(man.getUUID())==man&&
                man.gateSide()==2+SandFront.side(i)&&man.getHealth()==20&&man.arrowsSpent()==0&&
                !man.visibleEnemy()&&!man.gateHostile(p)&&!man.swinging,"foreign or hostile file "+i);
    }
    private void inspectCamp(ServerPlayer p,WestCampaign c,long now){
        int n=0;
        for(int i=0;i<24;i++)if(SandFront.side(i)==1){
            var f=now<CALL?c.scene.fighter(i):c.scene.camp.fighter(i);
            if(f==null)continue;
            n++;identity(p,f,i,prior);
            if(i==0)officer=f.getId();
            if(now>=CALL){
                check(!c.scene.belongs(f)&&posts[i]!=null&&posts[i].distanceToSqr(f.position())<.04&&
                        (changed?f!=actors[i]:f==actors[i]),"camp vanished, changed or moved "+i);
            }else{
                actors[i]=f;posts[i]=f.position();
            }
        }
        if(now<CALL){
            if(now==CALL-1)check(n==12&&priorMet&&replies==1,"no conversation at the old camp");
            if(n==12&&now>=16062&&c.phase()==Phase.REST)stationed=true;
        }else{
            if(!changed||back)check(n==12,"lost old body while watching "+n);
            if(now<CALL+200)window++;
            if(changed&&!back&&n==12){
                back=true;
                log("WEST_CAMP_BACK prior="+prior+" batch="+batch+" at="+now+" restored=12 met=false");
            }
        }
    }
    private void observe(ServerPlayer p,WestCampaign c,long now){
        var camp=c.scene.camp;
        check(c.started()==CALL&&c.plan()==Plan.BATTLE&&c.fight()!=null&&c.fight().opened()==OPEN&&
                !c.met(owner)&&c.fight().pledgedSide(owner)==0&&!c.fight().withdrawn(owner)&&
                !prior.equals(c.batch())&&(batch==null||batch.equals(c.batch())),"missed call or old captain claimed new order "+now);
        if(batch==null){
            check(now==CALL&&priorMet&&stationed&&camp.count()==12&&prior.equals(camp.batch()),"delayed handover");
            batch=c.batch();
            log("WEST_CAMP_CALL prior="+prior+" batch="+batch+" at="+now+" retained=12");
        }
        if(!changed||step==Step.BACK||step==Step.REPLY)inspectCamp(p,c,now);
        if(!changed){
            int n=0;
            for(int i=0;i<24;i++)if(SandFront.side(i)==2){
                var f=c.scene.fighter(i);if(f==null)continue;
                identity(p,f,i,batch);n++;
                if(i==3){incoming=f.getId();if(front==null)front=f.position();}
            }
            var lead=c.scene.fighter(3);
            if(!both&&n==12&&lead!=null&&front.x-lead.getX()>3&&p.hasLineOfSight(lead)){
                both=true;
                log("WEST_CAMP_BOTH prior="+prior+" batch="+batch+" at="+now+" old=12 new=12 stride="+(front.x-lead.getX()));
            }
        }
        if(back&&!released&&camp.count()==0){
            check(p.getX()<11545&&c.save(new CompoundTag()).getInt("v")==2,"early release or stale format");
            for(int i=0;i<24;i++)if(actors[i]!=null)check(level.getEntity(actors[i].getUUID())==null,"ghost soldier "+i);
            released=true;
            log("WEST_CAMP_RELEASE batch="+batch+" at="+now+" old=0 v=2");
        }
        if(released)check(camp.count()==0,"retired roster reappeared");
        if(released&&now>=OPEN&&c.phase()==Phase.WAR&&c.scene.attended(batch)&&p.distanceToSqr(WATCH)<1){
            int sides=0,n=0;
            for(int i=0;i<24;i++){
                var f=c.scene.fighter(i);if(f==null)continue;
                check(c.scene.belongs(f)&&f.run().equals(SandFront.group(batch,i)),"old camp in the fight");
                n++;if(p.hasLineOfSight(f))sides|=SandFront.side(i);
            }
            if(n>=20&&sides==3){seen=n;war=true;}
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        boolean rejoin=level!=p.serverLevel();
        if(rejoin){
            check(!changed&&both&&replies==2&&p.position().distanceToSqr(feet)<.04,"changed camp on login");
            changed=true;level=p.serverLevel();
        }
        var c=WestCampaign.get(level);money(VoyageBook.get(level));
        double stride=p.position().subtract(feet).horizontalDistance();
        check(!c.locked()&&wrong==0&&replies<=3&&owner.equals(p.getUUID())&&p.isAlive()&&p.getHealth()==20&&
                p.getInventory().isEmpty()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWall()&&!p.isInWaterOrBubble()&&stride<1.3,
                "invalid camp visitor "+p.position()+" wrong="+wrong);
        if(tick==0){
            active=new WeakReference<>(this);
            tick=AtlasSmokeWestDetour.departure(p,c,save,scratch,seed,"WEST_CAMP");return;
        }
        long now=level.getGameTime();
        check(now-level.getDayTime()==12000&&(rejoin?now>tick&&now-tick<240:now==tick+1),"bad clock "+tick+" to "+now);
        feet=p.position();metres+=stride;
        if(p.distanceToSqr(11721.5,p.getY(),7996.5)<1)turn=true;
        if(turn&&p.distanceToSqr(11601.5,71.5,7996.5)<1.45)station=true;
        if(now>=START){
            var troop=level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(81),RoadFighter::isAlive);
            peak=Math.max(peak,troop.size());
            var ids=new HashSet<UUID>();
            for(var man:troop)check(ids.add(man.getUUID()),"duplicate body");
            check(peak<=32,"local troop cap exceeded "+peak);
            if(now<CALL){
                check(station&&metres>276&&c.started()==START&&c.plan()==Plan.DETOUR&&c.fight()==null,"wrong earlier order");
                prior=c.batch();if(c.met(owner))priorMet=true;inspectCamp(p,c,now);
            }else observe(p,c,now);
        }
        tick=now;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,FRAMES.get(shots));if(!writing)shots++;return !writing;
    }
    private RoadFighter body(Minecraft mc,int id){
        return mc.level.getEntity(id) instanceof RoadFighter f&&f.isAlive()?f:null;
    }
    private void speak(Minecraft mc,Step to){
        var f=body(mc,officer);var p=mc.player;
        if(!road.face(mc,f)||p.distanceTo(f)>=2.95||!p.hasLineOfSight(f))return;
        check(p.getMainHandItem().isEmpty()&&mc.gameMode.interact(p,f,InteractionHand.MAIN_HAND).consumesAction(),"missed camp captain");
        clicks++;step=to;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){if(reload.rejoin(mc))step=Step.BACK;return false;}
        if(tick==0||mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        check(mc.screen==null&&mc.options.renderDistance().get()>=8&&tick<OPEN+620&&wrong==0,
                "west camp stuck "+step+" at="+tick+" feet="+p.position());
        if(tick%300==0)log("WEST_CAMP_WALK step="+step+" at="+tick+" feet="+p.position()+" replies="+replies);
        switch(step){
            case NORTH->{if(road.go(mc,11721.5,7996.5))step=Step.WEST;}
            case WEST->{if(road.go(mc,11601.5,7996.5))step=Step.ROAD;}
            case ROAD->{if(road.go(mc,11564.5,7991.55))step=Step.WAIT;}
            case WAIT->{
                if(photo(mc,shot,walk.face(mc,11568.5,71,7987.5)&&stationed))step=Step.RAIL;
            }
            case RAIL->{if(road.go(mc,11560.5,7990.5))step=Step.ENTER;}
            case ENTER->{if(road.go(mc,11560.5,7987.5))step=Step.AISLE;}
            case AISLE->{if(road.go(mc,11573.5,7987.5))step=Step.ASK;}
            case ASK->speak(mc,Step.REST);
            case REST->{
                if(photo(mc,shot,road.face(mc,body(mc,officer))&&replies==1)){
                    log("WEST_CAMP_REST prior="+prior+" at="+tick+" answers=1");step=Step.TURN;
                }
            }
            case TURN->{
                var f=body(mc,incoming);
                if(f!=null&&both&&walk.face(mc,f.getX(),f.getY()+1.1,f.getZ()))step=Step.DISPATCH;
            }
            case DISPATCH->{
                var f=body(mc,incoming);
                if(photo(mc,shot,f!=null&&walk.face(mc,f.getX(),f.getY()+1.1,f.getZ())))step=Step.AGAIN;
            }
            case AGAIN->speak(mc,Step.ANSWER);
            case ANSWER->{
                if(photo(mc,shot,road.face(mc,body(mc,officer))&&replies==2&&tick>=CALL+205)){
                    check(window==200&&both,"not present for the entire dispatch");
                    log("WEST_CAMP_WINDOW batch="+batch+" at="+tick+" ticks=200 replies=2 officer=same");
                    reload=AtlasSmokeFreeMarchSave.westCamp(mc,save,scratch,seed,this);step=Step.SAVE;
                }
            }
            case BACK->{if(back)speak(mc,Step.REPLY);}
            case REPLY->{if(photo(mc,shot,road.face(mc,body(mc,officer))&&replies==3))step=Step.LEAVE;}
            case LEAVE->{if(road.go(mc,11560.5,7987.5))step=Step.GAP;}
            case GAP->{if(road.go(mc,11560.5,7990.5))step=Step.LANE;}
            case LANE->{if(road.go(mc,11560.5,7996.5))step=Step.BEND;}
            case BEND->{if(road.go(mc,11521.5,7996.5))step=Step.EDGE;}
            case EDGE->{if(road.go(mc,11481.5,7997.65))step=Step.WATCHING;}
            case WATCHING->{if(road.go(mc,11460.5,7998.78))step=Step.BATTLE;}
            case BATTLE->{if(road.go(mc,WATCH.x,WATCH.z)&&photo(mc,shot,walk.face(mc,CENTER.x,79,CENTER.z)&&war))step=Step.DONE;}
            case DONE->{return true;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var c=WestCampaign.get(p.serverLevel());
        check(war&&seen>=20&&step==Step.DONE&&replies==3&&clicks==3&&wrong==0&&shots==FRAMES.size()&&
                window==200&&back&&both&&peak>=24&&peak<=32&&reload.done()&&released&&p.distanceToSqr(WATCH)<1&&
                !c.met(owner)&&!c.locked()&&c.fight().pledgedSide(owner)==0&&c.scene.camp.count()==0&&
                c.save(new CompoundTag()).getInt("v")==2&&metres>410,"missing camp or field evidence");
        log("REGIONAL_WEST_CAMP_OK prior="+prior+" batch="+batch+" at="+tick+" replies=3 peak="+peak+
                " soldiers="+seen+" camp=0 v=2 neutral=true silver=6 hp=20 walked="+(int)metres);
        active.clear();
    }
}
