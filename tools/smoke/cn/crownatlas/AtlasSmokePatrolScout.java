package cn.crownatlas;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.ReedBeacon.CASK;
import static cn.crownatlas.ReedPatrol.BANDIT;

/** Same disposable, prior-service-only start as the watch test. All orders,
 * movement, sightings, inventory clicks and the second login are live. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePatrolScout implements AtlasSmokeRegional {
    private static final String PREFIX="regional_patrol_scout_";
    private static final List<String> FRAMES=List.of("terms","issue","fork","slope","slit","stores","edge","again",
            "empty","west","road","home").stream().map(s->PREFIX+s).toList();
    private enum Step { START, FORK, LAMP, UP, RISE, IN, ASCEND, LOOK, CROSS, DESCEND, TURN, CASK, OPEN, TAKE,
        CLOSE, EXIT, SOUTH, WAIT, SAVE, BACK, RETRACE, AGAIN, EMPTY, WEST, BASE, ROAD, HOME, END, DONE }
    private final AtlasSmokePatrolOrder start;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line road=CoachMotion.route(3,158);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID who;
    private final UUID[] ids=new UUID[4];
    private final Vec3[] feet=new Vec3[2],parked=new Vec3[2];
    private final double[] marched=new double[2],away=new double[2],after=new double[2];
    private UUID batch;
    private volatile UUID run;
    private ServerLevel level;
    private Vec3 previous;
    private int still;
    private double walked;
    private boolean newHost;
    private volatile Step step=Step.START;
    private volatile boolean view,stock,loaded,waited,joined,west,roadside,home;
    private static volatile AtlasSmokePatrolScout active;
    private int age,metres=40,signals;
    private boolean writing;
    private AtlasSmokeFreeMarchSave reload;
    private final boolean toCourier;

    AtlasSmokePatrolScout(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,false);
    }
    AtlasSmokePatrolScout(ServerPlayer p,Path save,String scratch,long seed,boolean toCourier){
        this.toCourier=toCourier;
        this.save=save;this.scratch=scratch;this.seed=seed;who=p.getUUID();
        level=p.serverLevel();start=new AtlasSmokePatrolOrder(p,save,scratch,seed);
        active=this;
    }
    UUID westRoad(){
        if(!toCourier||step!=Step.HOME)return null;
        check(view&&west&&roadside&&!stock&&!loaded&&(signals&23)==23,"skipped the western path");
        active=null;
        return run;
    }
    @Override public List<String> frames(){return FRAMES;}
    @SubscribeEvent public static void receive(ClientChatReceivedEvent.System e){
        var a=active;
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        a.signals|=switch(t.getKey()){
            case "journey.crownatlas.front.patrol.scout.hint" -> 1;
            case "journey.crownatlas.front.patrol.scout.out" -> 2;
            case "journey.crownatlas.front.patrol.scout.view" -> 4;
            case "journey.crownatlas.front.patrol.scout.edge" -> 8;
            case "journey.crownatlas.front.patrol.scout.back" -> 16;
            default -> 0;
        };
    }
    private static boolean cargo(ItemStack bread,ItemStack arrows){
        return bread.is(Items.BREAD)&&bread.getCount()==2&&arrows.is(Items.ARROW)&&arrows.getCount()==4;
    }
    static boolean kit(ServerPlayer p){
        var inv=p.getInventory();
        if(!cargo(inv.getItem(0),inv.getItem(1)))return false;
        for(int i=2;i<inv.getContainerSize();i++)if(!inv.getItem(i).isEmpty())return false;
        return true;
    }
    static void kit(CompoundTag player){
        var inv=player.getList("Inventory",Tag.TAG_COMPOUND);
        check(inv.size()==2&&inv.getCompound(0).getByte("Slot")==0&&inv.getCompound(1).getByte("Slot")==1&&
                cargo(ItemStack.of(inv.getCompound(0)),ItemStack.of(inv.getCompound(1))),"stores changed on disk");
    }
    void checkpoint(ReedFront f,ReedPatrol r){
        check(waited&&!r.locked()&&batch.equals(f.batch())&&r.inService(f)&&who.equals(r.owner())&&
                run.equals(r.run())&&!r.available(batch)&&r.order()==null&&r.hp(BANDIT)==20&&!r.helping()&&
                f.service(who,1).merit()==2,"changed patrol or sentry");
        for(int i=0;i<2;i++)check(r.hp(i)==20&&r.feet(i).distanceToSqr(parked[i])<.04,"guard moved on disk "+i);
    }
    private void count(ServerPlayer p){
        var unique=new HashSet<UUID>();
        for(var g:level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(96),
                g->g.isAlive()&&run.equals(g.run()))){
            int i=g.slot();
            check(i>=0&&i<4&&ids[i].equals(g.getUUID())&&unique.add(g.getUUID()),"duplicate patrol slot");
        }
        check(unique.contains(ids[0])&&unique.contains(ids[1]),"missing pair");
    }
    private void observe(ServerPlayer p,ReedPatrol r){
        boolean present=true,stable=true,bothHill=true,bothRoad=true;
        for(int i=0;i<2;i++){
            var entity=level.getEntity(ids[i]);
            if(entity==null){check(newHost&&!joined,"lost infantry "+i);present=false;continue;}
            check(entity instanceof RoadFighter g&&g.isAlive()&&!g.visibleEnemy()&&g.detailSide()==1&&g.gear()==1&&
                    g.owner().equals(who)&&g.run().equals(run)&&g.slot()==i&&g.getHealth()==20,"changed guard "+i);
            Vec3 at=entity.position();
            boolean off=!ReedPatrolMarch.path(at);
            if(feet[i]!=null){
                double d=at.subtract(feet[i]).horizontalDistance();
                check(d<1.5&&Math.abs(at.y-feet[i].y)<1.5,"guard jumped "+i+" "+feet[i]+" to "+at);
                marched[i]+=d;
                if(off)away[i]+=d;
                if(joined)after[i]+=d;
                stable&=d<.01;
            }
            feet[i]=at;
            bothHill&=off&&at.z>76&&at.y>=93&&at.distanceToSqr(p.position())<13*13;
            bothRoad&=!off&&at.x<1013&&at.distanceToSqr(p.position())<12*12;
            stable&=entity.onGround()&&at.z<=102&&at.z>91&&at.distanceToSqr(r.feet(i))<.0001&&
                    at.distanceToSqr(p.position())>9*9;
        }
        if(!present)return;
        if(step==Step.LOOK&&!view&&bothHill&&p.getY()>=99.95&&p.onGround()&&
                level.getEntity(ids[BANDIT]) instanceof RoadFighter sentry&&sentry.raider()&&
                sentry.isAlive()&&sentry.getHealth()==20&&p.hasLineOfSight(sentry)){
            double gap=p.distanceTo(sentry);
            check(gap>40&&gap<65&&ReedBeacon.present(level),"wrong lookout");
            count(p);view=true;
            log("SCOUT_VIEW run="+run+" y="+p.getY()+" gap="+gap+" sight=true offroad=2 raider=20");
        }
        if(step==Step.WAIT&&!waited){
            still=stable&&p.onGround()&&p.getZ()>110?still+1:0;
            if(still>=22){
                count(p);
                System.arraycopy(feet,0,parked,0,2);
                waited=true;
                log("SCOUT_WAIT run="+run+" ticks="+still+" outside=true waiting=2 z="+p.getZ());
            }
        }
        if(newHost&&!joined){
            for(int i=0;i<2;i++)check(feet[i].distanceToSqr(parked[i])<.04,"guard moved after reload");
            count(p);joined=true;
            log("SCOUT_BACK run="+run+" uuid=2 feet=2 raider=20");
        }
        if(step==Step.AGAIN&&!west&&bothHill){
            check(joined&&Math.min(after[0],after[1])>13,"no actual return from the boundary");
            count(p);west=true;
        }
        if(step==Step.ROAD&&!roadside&&bothRoad){
            check(west&&Math.min(away[0],away[1])>105,"short or fake diversion");
            count(p);roadside=true;
            log("SCOUT_ROAD run="+run+" first="+away[0]+" second="+away[1]+" raider=20");
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.START){start.sample(p);return;}
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();
        if(level!=l){
            check(waited&&loaded&&!newHost&&p.position().distanceToSqr(previous)<.04,"different return");
            level=l;newHost=true;
        }
        var f=ReedFront.get(l);var r=ReedPatrol.get(l);var b=VoyageBook.get(l);
        if(batch==null){
            batch=f.batch();
            check(run.equals(ReedPatrol.identity(batch,who,1))&&p.getInventory().isEmpty()&&p.getX()>1108,
                    "not at the fork with the original patrol");
            for(int i=0;i<ids.length;i++)ids[i]=RoadFighter.id(level,run,i);
        }
        check(!f.locked()&&!r.locked()&&!b.locked()&&batch.equals(f.batch())&&run.equals(r.run())&&
                !r.available(batch)&&r.order()==null&&r.hp(0)==20&&r.hp(1)==20&&r.hp(BANDIT)==20&&!r.helping()&&
                f.service(who,1).rank()==ReedService.Rank.CAPTAIN&&f.service(who,1).merit()==2&&
                p.isAlive()&&p.getUUID().equals(who)&&!p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWall()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&b.coins(who)==6&&b.escorts.live(who)==null&&
                b.contract(who)==null&&l.getGameTime()==l.getDayTime(),"patrol, man or clock changed");
        if(previous!=null){
            var d=p.position().subtract(previous);
            check(d.horizontalDistance()<1.35&&Math.abs(d.y)<1.5,"scout jumped "+previous+" to "+p.position());
            walked+=d.horizontalDistance();
        }
        previous=p.position();
        if(!stock&&step==Step.CASK&&view&&p.onGround()&&p.getInventory().isEmpty()&&
                l.getBlockEntity(CASK) instanceof BarrelBlockEntity box&&cargo(box.getItem(0),box.getItem(1)))stock=true;
        if(!loaded&&stock&&kit(p)&&l.getBlockEntity(CASK) instanceof BarrelBlockEntity box&&box.isEmpty()){
            log("SCOUT_STORES run="+run+" bread=2 arrows=4 empty=true silver=6");loaded=true;
        }
        if(loaded)check(kit(p),"unaccounted inventory");
        if(r.active()){
            check(!home&&r.inService(f),"early withdrawal");
            observe(p,r);
        }else{
            check(roadside&&r.view(batch,who,1).state()==ReedPatrol.State.HOME&&
                    r.rescue()==ReedPatrol.Rescue.PASSED&&ReedPatrolMarch.arrived(p.position())&&
                    Math.min(marched[0],marched[1])>240&&Math.min(after[0],after[1])>125&&
                    p.position().distanceToSqr(r.feet(0))<13*13&&p.position().distanceToSqr(r.feet(1))<13*13,
                    "missing real handover");
            for(var id:ids)check(l.getEntity(id)==null,"soldier still on loan");
            if(!home)log("SCOUT_HOME run="+run+" first="+marched[0]+" second="+marched[1]+
                    " men=2 rescue=PASSED raider=20 silver=6");
            home=true;
        }
    }
    private void go(Step next){step=next;age=0;}
    private boolean walk(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.29)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean face(Minecraft mc,int i){
        for(var e:mc.level.entitiesForRendering())if(e.isAlive()&&e.getUUID().equals(ids[i]))
            return walk.face(mc,e.getX(),e.getY()+1.35,e.getZ());
        return false;
    }
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> shot,String name,boolean aim){
        if(!writing&&!aim)return false;
        writing=!shot.test(mc,PREFIX+name);return !writing;
    }
    private void open(Minecraft mc,Step next){
        if(age>6&&walk.face(mc,CASK.getX()+.5,CASK.getY()+.5,CASK.getZ()+.5)&&
                mc.hitResult instanceof BlockHitResult hit&&hit.getBlockPos().equals(CASK)){
            check(mc.player.onGround()&&mc.player.getMainHandItem().isEmpty(),"cask use without free hand");
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
            go(next);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.START){
            start.drive(mc,(game,key)->shot.test(game,key.replace("regional_patrol_order_",PREFIX)));
            if(start.atFork()!=null){run=start.atFork();go(Step.FORK);}
            return false;
        }
        if(step==Step.SAVE){if(reload.rejoin(mc))go(Step.BACK);return false;}
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        if(++age%250==0)log("SCOUT_WAITING step="+step+" feet="+p.position()+" pair="+feet[0]+"/"+feet[1]+" signals="+signals);
        check(age<1350,"scout stalled at "+step+" "+p.position());
        switch(step){
            case FORK->{var a=road.at(3,130);if(walk(mc,a.x(),a.z()))go(Step.LAMP);}
            case LAMP->{if(snap(mc,shot,"fork",age>12&&walk.face(mc,1082.5,86.7,49.5)))go(Step.UP);}
            case UP->{if(walk(mc,1080.5,84.5))go(Step.RISE);}
            case RISE->{if(snap(mc,shot,"slope",age>12&&walk.face(mc,1064.5,100,85.5)))go(Step.IN);}
            case IN->{if(walk(mc,1066.5,84.5))go(Step.ASCEND);}
            case ASCEND->{if(walk(mc,1066.5,81.5))go(Step.LOOK);}
            case LOOK->{
                if(walk(mc,1059.5,81.5)&&snap(mc,shot,"slit",view&&face(mc,BANDIT)))go(Step.CROSS);
            }
            case CROSS->{if(walk(mc,1059.5,82.5))go(Step.DESCEND);}
            case DESCEND->{if(walk(mc,1066.5,82.5))go(Step.TURN);}
            case TURN->{if(walk(mc,1066.5,84.5)){
                if(toCourier){west=view;go(Step.WEST);}
                else go(Step.CASK);
            }}
            case CASK->{if(walk(mc,1061.5,84.5)&&stock)open(mc,Step.OPEN);}
            case OPEN,EMPTY->{
                if(!(mc.screen instanceof ContainerScreen screen)||age<10)break;
                var m=screen.getMenu();
                boolean empty=step==Step.EMPTY;
                check(m.getRowCount()==3&&m.getCarried().isEmpty(),"wrong barrel");
                for(int i=empty?0:2;i<27;i++)check(!m.getSlot(i).hasItem(),"refilled "+i);
                if(!empty)check(cargo(m.getSlot(0).getItem(),m.getSlot(1).getItem()),"wrong stores");
                if(!snap(mc,shot,empty?"empty":"stores",true))break;
                if(empty){
                    screen.onClose();
                    log("SCOUT_EMPTY run="+run+" second=true bread=2 arrows=4");
                    go(Step.WEST);
                }else{
                    mc.gameMode.handleInventoryMouseClick(m.containerId,0,0,ClickType.SWAP,p);
                    go(Step.TAKE);
                }
            }
            case TAKE->{
                if(age>7&&mc.screen instanceof ContainerScreen screen&&p.getInventory().getItem(0).is(Items.BREAD)){
                    mc.gameMode.handleInventoryMouseClick(screen.getMenu().containerId,1,1,ClickType.SWAP,p);
                    go(Step.CLOSE);
                }
            }
            case CLOSE->{if(age>8&&loaded&&mc.screen instanceof ContainerScreen screen){
                screen.onClose();go(Step.EXIT);
            }}
            case EXIT->{p.getInventory().selected=2;if(walk(mc,1072.5,84.5))go(Step.SOUTH);}
            case SOUTH->{if(walk(mc,1072.5,111.5))go(Step.WAIT);}
            case WAIT->{if(snap(mc,shot,"edge",waited&&face(mc,0))){
                reload=AtlasSmokeFreeMarchSave.scouting(mc,save,scratch,seed,this);go(Step.SAVE);
            }}
            case BACK->{if(snap(mc,shot,"again",joined&&age>12&&face(mc,0)))go(Step.RETRACE);}
            case RETRACE->{if(walk(mc,1072.5,84.5))go(Step.AGAIN);}
            case AGAIN->{p.getInventory().selected=2;if(walk(mc,1061.5,84.5)&&west)open(mc,Step.EMPTY);}
            case WEST->{if(walk(mc,1008.5,84.5))go(Step.BASE);}
            case BASE->{if(snap(mc,shot,"west",age>12&&face(mc,1)))go(Step.ROAD);}
            case ROAD->{
                var a=road.at(3,58);
                if(walk(mc,a.x(),a.z())&&snap(mc,shot,"road",roadside&&face(mc,0)))go(Step.HOME);
            }
            case HOME->{var a=road.at(3,metres);if(walk(mc,a.x(),a.z())){if(metres==0)go(Step.END);else metres-=20;}}
            case END->{if(snap(mc,shot,"home",home&&age>12))go(Step.DONE);}
            case DONE->{return age>8&&mc.screen==null;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(home&&joined&&reload.done()&&kit(p)&&walked>280&&step==Step.DONE&&signals==31,
                "incomplete hillside expedition, signals="+signals+" distance="+walked);
        active=null;
        log("REGIONAL_PATROL_SCOUT_OK batch="+batch+" run="+run+" prior=2 signals=31 silver=6 natural=true forkWalk="+walked);
    }
}
