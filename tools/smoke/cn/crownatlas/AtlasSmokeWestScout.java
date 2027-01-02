package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestRoute.*;

/** The wing route's new-world clock fixture and one ordinary spyglass.
 * Neither the prior detour nor the approaching armies are placed by QA.
 * Ask the officer just once, walk behind the first bow, leave at the fork. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestScout implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeWestScout> active=new WeakReference<>(null);
    private static final int DETOUR=14400,CALL=16400,OPEN=17400;
    private static final List<String> FRAMES=List.of("detour","ask","warn","scope","out")
            .stream().map(s->"regional_west_scout_"+s).toList();
    private enum Step { NORTH,WEST,BEND,HILL,ROAD,PERCH,WATCHING,WAIT,VERGE,MEET,ASK,ANSWER,ACROSS,FOLLOW,
        FORK,NORTH_PATH,SHELF,SEARCH,BRIEF,LOWER,GLASS,EAST,REJOIN,OUT,LOOK,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeWestJoin road;
    private final ServerLevel level;
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private Vec3 feet;
    private double metres;
    private boolean turn,station,granted;
    private int firstUse,lastUse,uses;
    private long contact,warned,viewed;
    private volatile UUID prior,batch;
    private volatile boolean neutral,offered,receipt,fork,shelf,rejoined,opened;
    private volatile int captain,scout,aimed,officer,invite,unknown,warn,read,wrong,reach;
    private volatile long tick;
    private int eta,headcount,distance,shots,clicks,frames;
    private long since;
    private boolean writing;
    private Step step=Step.NORTH;

    AtlasSmokeWestScout(ServerPlayer p,Path save,String scratch,long seed){
        road=new AtlasSmokeWestJoin(p,save,scratch,seed);
        level=p.serverLevel();owner=p.getUUID();feet=p.position();
        this.save=save;this.scratch=scratch;this.seed=seed;
    }
    @Override public List<String> frames(){return FRAMES;}

    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        var args=t.getArgs();
        switch(t.getKey()){
            case "journey.crownatlas.west.deploy" -> a.officer++;
            case "journey.crownatlas.west.invite" -> a.invite++;
            case "journey.crownatlas.west.scout.uncertain" -> {
                if(a.valid(args,2,1))a.unknown++;else a.wrong++;
            }
            case "journey.crownatlas.west.scout.warn" -> {
                if(a.valid(args,2,1)){a.eta=Integer.parseInt(args[1].toString());a.warn++;}else a.wrong++;
            }
            case "journey.crownatlas.west.scout.sight" -> {
                if(a.valid(args,4,2)&&args[1].toString().matches("[1-9]|1[0-2]")&&
                        args[2].toString().matches("[89]|[1-5][0-9]|6[0-4]")){
                    a.headcount=Integer.parseInt(args[1].toString());
                    a.distance=Integer.parseInt(args[2].toString());a.read++;
                }else a.wrong++;
            }
            case "journey.crownatlas.west.scout.opposite","journey.crownatlas.west.count",
                 "journey.crownatlas.west.sworn","journey.crownatlas.west.quit" -> a.wrong++;
        }
    }
    private boolean valid(Object[] args,int size,int side){
        return args.length==size&&args[0] instanceof Component face&&face.getString().equals(SandColors.name(side).getString())&&
                args[size-1].toString().matches("[1-9]|[1-4][0-9]|50")&&
                Math.abs(Integer.parseInt(args[size-1].toString())-WestScout.seconds(OPEN,tick))<=1;
    }
    @Override public void sample(ServerPlayer p){
        var c=WestCampaign.get(level);var b=VoyageBook.get(level);
        double stride=p.position().subtract(feet).horizontalDistance();
        check(p.serverLevel()==level&&p.getUUID().equals(owner)&&p.isAlive()&&p.getHealth()==20&&
                !p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&stride<1.3&&p.getArmorValue()==0&&
                !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&b.contract(owner)==null&&
                !c.locked()&&SurveyMap.pin(p)==null&&SurveyMap.get(p).intel()==null&&
                SandFront.get(level).pledgedSide(owner)==0,"invalid scout observer "+p.position());
        if(tick==0){
            long first=AtlasSmokeWestJoin.skipWait(p,c,save,scratch,seed,12000);
            var bag=p.getInventory();bag.setItem(1,new ItemStack(Items.SPYGLASS));bag.setChanged();p.inventoryMenu.broadcastChanges();
            log("WEST_SCOUT_FIXTURE world="+scratch+" skip=12000 sun="+first+" spyglass=1 silver=6");
            active=new WeakReference<>(this);tick=level.getGameTime();return;
        }
        long now=level.getGameTime();
        check(now==tick+1&&now-level.getDayTime()==12000&&p.getInventory().countItem(Items.SPYGLASS)==1&&
                !p.isShiftKeyDown()&&wrong==0&&warn<=1&&read<=1,"scout clock, kit or messages changed "+now);
        metres+=stride;feet=p.position();
        if(p.distanceToSqr(11721.5,p.getY(),7996.5)<1)turn=true;
        if(turn&&p.distanceToSqr(11601.5,71.5,7996.5)<1.45)station=true;
        if(now>=DETOUR&&now<CALL){
            check(station&&metres>396&&(now>=CALL-180||p.distanceToSqr(WATCH)<1)&&c.started()==DETOUR&&
                    c.plan()==Plan.DETOUR&&c.batch()!=null&&!c.met(owner)&&warn==0&&!WestScout.heard(p.getPersistentData(),c.batch()),
                    "wrong earlier detour or premature warning");
            prior=c.batch();
            if(now>=15100&&!neutral){
                int seen=0;
                for(int i=0;i<24;i++){
                    var f=c.scene.fighter(i);
                    if(f!=null&&!f.visibleEnemy()&&!f.gateHostile(p)&&f.getHealth()==20)seen++;
                }
                if(seen==24){
                    log("WEST_SCOUT_NEUTRAL prior="+prior+" at="+now+" seen=24 warnings=0");neutral=true;
                }
            }
        }
        if(now>=CALL)observe(p,c,now);
        tick=now;
    }
    private void observe(ServerPlayer p,WestCampaign c,long now){
        var w=c.fight();
        check(neutral&&c.plan()==Plan.BATTLE&&c.started()==CALL&&w!=null&&w.opened()==OPEN&&
                c.batch()!=null&&!prior.equals(c.batch())&&(batch==null||batch.equals(c.batch()))&&
                w.pledgedSide(owner)==0&&!w.withdrawn(owner)&&!w.wing(),"unintended pledge or new column");
        batch=c.batch();
        var head=c.scene.fighter(0);var bow=c.scene.fighter(2);
        if(head!=null)captain=head.getId();
        if(bow!=null)scout=bow.getId();
        if(!offered&&c.met(owner)){
            check(head!=null&&p.distanceTo(head)<4.5&&p.hasLineOfSight(head)&&p.getMainHandItem().isEmpty()&&
                    now<CALL+420&&!receipt,"not the real marching captain");
            contact=now;offered=true;
        }
        if(!receipt&&WestScout.heard(p.getPersistentData(),batch)){
            check(offered&&now>=contact+20&&bow!=null&&p.distanceTo(bow)<=8.4&&p.hasLineOfSight(bow)&&
                    bow.getMainHandItem().is(Items.BOW)&&bow.getX()>p.getX()&&p.getX()<11426.5&&
                    p.getX()>11406&&now<CALL+480,"late warning or wrong real scout "+now+" "+p.position());
            warned=now;receipt=true;
        }
        if(receipt&&p.distanceToSqr(11426.5,p.getY(),7992.5)<1)fork=true;
        if(fork&&WestRelay.shelf(feet)&&p.getX()>=11460)shelf=true;
        if(p.isScoping()){
            check(shelf&&now<OPEN&&p.getUseItem().is(Items.SPYGLASS),"unexpected use of glass");
            if(lastUse==0)uses++;
            lastUse=p.getTicksUsingItem();
            if(uses==1)firstUse=Math.max(firstUse,lastUse);
            if(lastUse>=20&&now%4==0){
                var view=WestScout.sight(p,p.getEyePosition(),SurveyWalk.actorRadius(p),now);
                if(view!=null&&view.body().getId()==aimed&&view.body().gateSide()==4){
                    check(p.hasLineOfSight(view.body())&&c.scene.belongs(view.body()),"unseen formation");
                    reach=(int)Math.round(p.getEyePosition().distanceTo(view.body().getBoundingBox().getCenter()));viewed=now;
                }
            }
        }else lastUse=0;
        if(viewed!=0&&p.distanceToSqr(11480.5,p.getY(),7997.65)<1)rejoined=true;
        if(now>=OPEN&&c.phase()==WestCampaign.Phase.WAR)opened=true;
    }

    private void next(Step next){step=next;since=tick;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,FRAMES.get(frames));if(!writing)frames++;return !writing;
    }
    private RoadFighter body(Minecraft mc,int id){
        return mc.level.getEntity(id) instanceof RoadFighter f&&f.isAlive()?f:null;
    }
    // Pick a physically visible, loaded eastern soldier. Do not aim using
    // a strategic slot, a predicted target, or a position behind the rise.
    private RoadFighter exposed(Minecraft mc){
        var p=mc.player;var eye=p.getEyePosition();RoadFighter near=null;
        for(var entity:mc.level.entitiesForRendering()){
            if(!(entity instanceof RoadFighter f)||!f.isAlive()||f.gateSide()!=4||f.isInvisibleTo(p)||
                    f.getZ()<8015||p.distanceTo(f)>45||!p.hasLineOfSight(f)||near!=null&&p.distanceTo(f)>=p.distanceTo(near))continue;
            var at=f.getBoundingBox().getCenter();
            if(mc.level.clip(new ClipContext(eye,at,ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,p)).getType()==HitResult.Type.MISS&&
                    mc.level.getEntities(p,p.getBoundingBox().expandTowards(at.subtract(eye)).inflate(.5),
                            e->e!=f&&e.isAlive()&&e.isPickable()&&e.getBoundingBox().clip(eye,at).isPresent()).isEmpty())near=f;
        }
        return near;
    }
    private void raise(Minecraft mc,Step to){
        check(!mc.player.isUsingItem()&&mc.player.getMainHandItem().is(Items.SPYGLASS),"no usable spyglass");
        shots++;mc.options.keyUse.setDown(true);mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);next(to);
    }
    private void release(Minecraft mc,Step to){
        mc.options.keyUse.setDown(false);mc.gameMode.releaseUsingItem(mc.player);next(to);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(tick==0||mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;walk.stop(mc);
        mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        check(mc.screen==null&&mc.options.renderDistance().get()>=8&&tick<OPEN+450&&wrong==0&&
                (receipt||tick<CALL+480)&&(read==1||tick<OPEN),"scout stalled "+step+" "+tick+" "+p.position()+" reports="+warn+","+read+","+wrong);
        if(tick%300==0)log("WEST_SCOUT_WALK step="+step+" at="+tick+" feet="+p.position());
        switch(step){
            case NORTH->{if(road.go(mc,11721.5,7996.5))next(Step.WEST);}
            case WEST->{if(road.go(mc,11601.5,7996.5))next(Step.BEND);}
            case BEND->{if(road.go(mc,11521.5,7996.5))next(Step.HILL);}
            case HILL->{if(road.go(mc,11481.5,7997.65))next(Step.ROAD);}
            case ROAD->{if(road.go(mc,WATCH.x,7998.78))next(Step.PERCH);}
            case PERCH->{if(road.go(mc,WATCH.x,WATCH.z))next(Step.WATCHING);}
            case WATCHING->{if(photo(mc,shot,walk.face(mc,11450,79,7992.5)&&neutral))next(Step.WAIT);}
            case WAIT->{if(tick>=CALL-180&&road.go(mc,11445.5,7999.55))next(Step.VERGE);}
            case VERGE->{if(tick>=CALL)next(Step.MEET);}
            case MEET->{if(road.go(mc,11404.5,7999.22))next(Step.ASK);}
            case ASK->{
                var captainBody=body(mc,captain);
                if(road.face(mc,captainBody)&&p.distanceTo(captainBody)<2.95&&p.hasLineOfSight(captainBody)){
                    check(p.getMainHandItem().isEmpty()&&mc.gameMode.interact(p,captainBody,InteractionHand.MAIN_HAND)
                            .consumesAction(),"missed officer");
                    clicks++;next(Step.ANSWER);
                }
            }
            case ANSWER->{
                road.face(mc,body(mc,captain));
                if(photo(mc,shot,offered&&officer==1&&unknown==1&&invite==1)){
                    log("WEST_SCOUT_ASK batch="+batch+" at="+contact+" officer=0 invite=1 enemy=unknown");next(Step.ACROSS);
                }
            }
            case ACROSS->{
                var f=body(mc,scout);
                if(f!=null){
                    walk.face(mc,f.getX(),f.getY()+1.1,f.getZ());
                    if(f.getX()>p.getX()+3.6)next(Step.FOLLOW);
                }
            }
            case FOLLOW->{
                boolean forkReached=road.go(mc,11426.5,7997.65);
                if(forkReached)check(receipt,"missed warning at the fork");
                if(photo(mc,shot,warn==1&&receipt)){
                    log("WEST_SCOUT_WARN batch="+batch+" at="+warned+" scout=2 eta="+eta+" automatic=true");next(Step.FORK);
                }
            }
            case FORK->{if(road.go(mc,11426.5,7997.65))next(Step.NORTH_PATH);}
            case NORTH_PATH->{if(road.go(mc,11426.5,7992.5))next(Step.SHELF);}
            case SHELF->{if(road.go(mc,11461.5,7992.5))next(Step.SEARCH);}
            case SEARCH->{
                if(p.getInventory().selected!=1){KeyMapping.click(mc.options.keyHotbarSlots[1].getKey());break;}
                if(tick<CALL+835){walk.face(mc,11472.5,79.1,8018.5);break;}
                var f=exposed(mc);
                if(f==null){road.go(mc,11476.5,7992.5);break;}
                var pos=f.getBoundingBox().getCenter();
                if(walk.face(mc,pos.x,pos.y,pos.z)&&p.onGround()){
                    aimed=f.getId();raise(mc,Step.BRIEF);
                }
            }
            case BRIEF->{if(tick>=since+8){check(read==0,"instant lens reading");release(mc,Step.LOWER);}}
            case LOWER->{if(tick>=since+7&&!p.isUsingItem()){check(read==0,"brief look reported");raise(mc,Step.GLASS);}}
            case GLASS->{
                if(photo(mc,shot,p.isScoping()&&read==1&&reach>0)){
                    check(Math.abs(distance-reach)<=1,"bad observed distance");
                    log("WEST_SCOUT_GLASS batch="+batch+" at="+tick+" side=2 seen="+headcount+" metres="+distance+" shelf=true");
                    release(mc,Step.EAST);
                }
            }
            case EAST->{if(road.go(mc,11480.5,7992.5))next(Step.REJOIN);}
            case REJOIN->{if(road.go(mc,11480.5,7997.65))next(Step.OUT);}
            case OUT->{if(road.go(mc,11497.5,7997.65))next(Step.LOOK);}
            case LOOK->{if(photo(mc,shot,walk.face(mc,11460.5,79,8024.5)&&opened&&rejoined))next(Step.DONE);}
            case DONE->{return true;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var c=WestCampaign.get(level);
        check(step==Step.DONE&&frames==FRAMES.size()&&neutral&&station&&fork&&shelf&&rejoined&&opened&&
                clicks==1&&offered&&officer==1&&invite==1&&unknown==1&&warn==1&&eta>=25&&receipt&&wrong==0&&
                read==1&&uses==2&&shots==2&&firstUse>=4&&firstUse<20&&viewed>0&&viewed<OPEN&&
                c.met(owner)&&WestScout.heard(p.getPersistentData(),batch)&&!p.isScoping()&&metres>530&&
                p.distanceToSqr(11497.5,p.getY(),7997.65)<1&&p.getHealth()==20&&VoyageBook.get(level).coins(owner)==6,
                "incomplete scout escape "+p.position()+" uses="+uses+" first="+firstUse+" walk="+metres);
        log("REGIONAL_WEST_SCOUT_OK batch="+batch+" at="+tick+" brief="+firstUse+" warning=1 readings=1"+
                " clicks=1 pledge=0 fork=true rejoined=true war=true hp=20 silver=6 metres="+(int)metres);
        active.clear();
    }
}
