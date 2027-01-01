package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The empty packet's starting bank is the only fixture. Fresh QA worlds
 * get a one-use invitation before level creation. Reopening never arms it.
 * All subsequent state changes must come from ordinary player controls. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePacketCall implements AtlasSmokeRegional {
    private static final int TRAVEL=17085;
    private static final double X=SouthLanding.X+.5,Z=SouthLanding.Z+.5;
    private static final BlockPos PLANK=new BlockPos(SouthLanding.X,65,SouthLanding.Z);
    private static final String PREFIX="journey.crownatlas.call.";
    private static final List<String> SHOTS=List.of("empty","busy","quote","cancel","wait","here","login","board")
            .stream().map(k->"regional_packet_call_"+k).toList();
    private static final List<String> CHAT=List.of("away","busy","info","confirm","tie","stop","info","confirm","tie","here");
    private record Fresh(Path save,String name,long seed){}
    private static volatile Fresh armed;
    private static volatile UUID original;
    private static volatile AtlasSmokePacketCall active;

    static void arm(Path save,String scratch,long seed){
        var home=save.getParent().getParent();
        check(Boolean.getBoolean("atlas.smoke")&&armed==null&&original==null&&active==null&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getParent().endsWith(".localbuild")&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                save.equals(home.resolve("saves").resolve(scratch))&&Files.notExists(save,LinkOption.NOFOLLOW_LINKS),
                "wrong or reused packet survey directory");
        armed=new Fresh(save,scratch,seed);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeLogin(ServerStartedEvent event){
        var a=armed;
        if(a==null)return;
        armed=null;
        var s=event.getServer();var l=s.overworld();
        if(!s.isSingleplayer()||s.isPublished()||l==null||!l.players().isEmpty()||s.getPlayerCount()!=0||
                !s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(a.save)||
                !s.getWorldData().getLevelName().equals(a.name)||l.getSeed()!=a.seed||
                !(l.getChunkSource().getGenerator() instanceof MapGenerator g)||g.start!=FirstStop.VINEYARD||
                !Files.isDirectory(a.save,LinkOption.NOFOLLOW_LINKS)||
                !Files.notExists(a.save.resolve("data/"+LakeLaunch.SOUTH_KEY+".dat"),LinkOption.NOFOLLOW_LINKS)||
                LakeLaunch.savedSouth(l)!=null)return;
        var t=LakeLaunch.freshSouth(5370.5,8528.5);
        check(t.atSpindle()&&t.tick()==0&&!t.hasFoot()&&t.visitor()==null,"wrong packet fixture");
        l.getDataStorage().set(LakeLaunch.SOUTH_KEY,t);
        original=t.ship();
        log("PACKET_CALL_FIXTURE world="+a.name+" ship="+original+" bank=spindle players=0");
    }

    private enum Step { APPROACH,EMPTY,BLIND,BUSY,ASK,QUOTE,CONFIRM,LEAVE,CANCEL,RETURN,
        AGAIN,ORDER,WAIT,HERE,SAVE,LOGIN,BOARD,DECK }
    private final UUID owner,hull;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.APPROACH;
    private volatile String fault;
    private volatile int messages,uses,clicks,crouch;
    private volatile boolean empty,retreated,landed,back,aboard;
    private Vec3 last,shore;
    private long previous=-1,tied=-1,asked=-1;
    private double distance;
    private boolean jumped;
    private int age,shot;
    private boolean writing;

    AtlasSmokePacketCall(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();hull=original;original=null;
        var l=p.serverLevel();var t=LakeLaunch.savedSouth(l);last=p.position();
        check(hull!=null&&armed==null&&t!=null&&hull.equals(t.ship())&&t.atSpindle()&&t.tick()==0&&
                SpindleCourse.last(true)==TRAVEL&&p.blockPosition().equals(FirstStop.VINEYARD.feet())&&
                p.getPersistentData().getBoolean(FirstStop.VINEYARD.seen())&&last.distanceToSqr(X-19,66,Z)<.01&&
                VoyageBook.get(l).elapsed==0,"no remote vessel or wrong traveller");
        active=this;
    }
    @Override public List<String> frames(){return SHOTS;}

    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var r=active;
        if(r==null||e.isOverlay()||!(e.getMessage().getContents() instanceof TranslatableContents tc)||
                !tc.getKey().startsWith(PREFIX))return;
        String key=tc.getKey().substring(PREFIX.length());
        int n=r.messages;
        if(n>=CHAT.size()||!CHAT.get(n).equals(key))r.fault="unexpected ferry notice "+key+" after "+n;
        else r.messages=n+1;
    }
    // Observe the server's actual right-click, including rejected clicks.
    // Never cancel the event, mutate the launch or invoke the service here.
    @SubscribeEvent(priority=EventPriority.HIGHEST,receiveCanceled=true)
    public static void click(PlayerInteractEvent.RightClickBlock e){
        var r=active;
        if(r==null||e.getHand()!=InteractionHand.MAIN_HAND||!(e.getEntity() instanceof ServerPlayer p)||
                !p.getUUID().equals(r.owner))return;
        int n=++r.uses;var l=p.serverLevel();long now=l.getGameTime();
        if(n>5||n!=r.clicks||p.isShiftKeyDown()!=(n%2==1)||!p.onGround()||!p.getMainHandItem().isEmpty()||
                !e.getPos().equals(PLANK)||e.getFace()!=Direction.UP||!l.getBlockState(PLANK).is(OAK_PLANKS)||
                p.position().distanceToSqr(X,66,Z)>.4)r.fault="wrong ferry input "+n+" "+e.getPos();
        if(n==2||n==4)r.asked=now;
        if(n==3||n==5){
            if(now-r.asked<4)r.fault="confirmed before quote was ready";
            r.tied=now;
            if(n==5)r.shore=p.position();
        }
        log("PACKET_CALL_USE n="+n+" shift="+p.isShiftKeyDown()+" time="+now+" feet="+p.position());
    }
    static void receipt(LakeLaunch t,VoyageBook b,UUID owner,UUID hull,Vec3 feet,long game,long day){
        check(t!=null&&!t.locked()&&hull.equals(t.ship())&&t.atVineyard()&&t.spindle()&&t.upstream()&&
                t.tick()==TRAVEL&&t.visitor()==null&&!t.hasFoot()&&!t.convoy()&&
                feet.distanceToSqr(X,66,Z)<.4&&!b.locked()&&b.coins(owner)==6&&b.elapsed==TRAVEL&&
                day==game+TRAVEL&&b.contract(owner)==null&&b.find(hull)==null,"changed wait, purse, shore or hull");
    }

    @Override public void sample(ServerPlayer p){
        var s=step;
        if(s==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var t=LakeLaunch.savedSouth(l);
        var pos=p.position();long now=l.getGameTime();
        boolean boarding=s==Step.BOARD||s==Step.DECK;
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.getInventory().isEmpty()&&!b.locked()&&b.coins(owner)==6&&b.contract(owner)==null&&
                b.find(hull)==null&&b.onFoot(owner)==0&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                l.getDayTime()==b.travelTime(now)&&l.getDayTime()==now+b.elapsed,
                "invalid passenger, purse or calendar "+pos);
        check(t!=null&&!t.locked()&&hull.equals(t.ship())&&t.spindle()&&t.upstream()&&t.visitor()==null&&
                t.docked()&&!t.convoy(),"wrong hull, shore or passenger");
        double stride=pos.subtract(last).horizontalDistance();
        check(stride<1.1&&abs(pos.y-last.y)<1.2&&(previous<0||now>=previous&&now<=previous+1),
                "skipped a step or game tick "+last+" -> "+pos);
        distance+=stride;last=pos;previous=now;
        crouch=p.isShiftKeyDown()?crouch+1:0;
        if(!boarding){
            var state=l.getBlockState(p.blockPosition().below());
            check(abs(pos.y-66)<.001&&abs(pos.z-Z)<.55&&(state.is(OAK_PLANKS)||state.is(SPRUCE_PLANKS))&&
                    !t.hasFoot(),"left the jetty while waiting "+pos);
        }
        int count=0;
        for(var e:l.getAllEntities())if(e instanceof Windship boat&&boat.river()&&!boat.isRemoved()){
            check(hull.equals(e.getUUID())&&!boat.wing()&&!boat.shouldBeSaved(),"extra river hull");
            count++;
        }
        if(uses==5&&!boarding)check(pos.distanceToSqr(shore)<.0001,"moved the waiting traveller "+pos);
        var actor=l.getEntity(hull);
        if(b.elapsed==0){
            check(!jumped&&count==0&&actor==null&&t.atSpindle()&&t.tick()==0,"ship returned before confirmation");
            if(!empty&&s==Step.EMPTY&&pos.distanceToSqr(X,66,Z)<.4&&p.onGround()){
                check(distance>18&&SouthLanding.ready(l),"no natural approach to the empty slip");
                log("PACKET_CALL_EMPTY ship="+hull+" walked="+distance+" silver=6 feet="+pos);
                empty=true;
            }
            if(!retreated&&uses==3&&pos.distanceToSqr(X,66,Z)>16){
                check(now-tied>0&&now-tied<60,"missed cancellation window");
                log("PACKET_CALL_RETREAT ship="+hull+" held="+(now-tied)+" elapsed=0 feet="+pos);
                retreated=true;
            }
            return;
        }
        check(uses==5&&retreated&&b.elapsed==TRAVEL&&t.atVineyard()&&t.tick()==TRAVEL&&
                count==1&&actor instanceof Windship w&&w.mooring()&&!w.lakeUnderWay()&&
                w.position().distanceToSqr(t.pose().x(),67,t.pose().z())<.01,"wrong answer or clock");
        var ship=(Windship)actor;
        if(!jumped){
            check(now-tied>=60&&now-tied<=61&&shore!=null&&!ship.aboard(p)&&SouthLanding.ready(l)&&
                    PassageClearance.physical(l,ship.frame())==PassageClearance.Status.CLEAR,
                    "early or unsafe return "+(now-tied));
            jumped=true;
            log("PACKET_CALL_HERE ship="+hull+" held="+(now-tied)+" elapsed="+b.elapsed+" moved=false feet="+pos);
            landed=true;
        }
        if(!back&&s==Step.LOGIN){
            check(reload.done()&&!ship.aboard(p),"not back on the saved shore");
            log("PACKET_CALL_BACK ship="+hull+" elapsed="+b.elapsed+" solo=true feet="+pos);
            back=true;
        }
        if(s==Step.DECK&&p.onGround()&&ship.aboard(p)&&t.hasFoot())aboard=true;
    }
    private void go(Step s){age=0;step=s;}
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean ready){
        if(!writing&&!ready)return false;
        writing=!photo.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean move(Minecraft mc,double x){
        boolean arrived=walk.go(mc,x,Z,.26);
        var p=mc.player;
        if(step==Step.BOARD&&mc.options.keyUp.isDown()&&p.onGround()&&(p.horizontalCollision||p.getY()<66.5))
            mc.options.keyJump.setDown(true);
        return arrived&&p.onGround();
    }
    private void use(Minecraft mc,boolean shift,Step next){
        var p=mc.player;
        if(!walk.face(mc,X,66,Z)||age<9||p.isShiftKeyDown()!=shift||!p.onGround()||
                (shift?crouch<4:crouch!=0)||!p.getMainHandItem().isEmpty()||
                p.getDeltaMovement().horizontalDistance()>.003||!(mc.hitResult instanceof BlockHitResult h)||
                h.getType()!=HitResult.Type.BLOCK||h.getDirection()!=Direction.UP||!PLANK.equals(h.getBlockPos()))return;
        clicks++;
        KeyMapping.click(mc.options.keyUse.getKey());
        go(next);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.SAVE){
            if(reload.rejoin(mc)){previous=-1;go(Step.LOGIN);}
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null||mc.screen!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(switch(step){
            case BLIND,CONFIRM,ORDER->true;
            case BUSY,LEAVE,WAIT->clicks>uses;
            default->false;
        });
        if(fault!=null)throw new IllegalStateException(fault);
        check(++age<560,"packet call timeout "+step+" clicks="+clicks+" uses="+uses+" chat="+messages+
                " feet="+p.position()+" hit="+mc.hitResult);
        Windship boat=null;
        for(var w:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(20)))
            if(hull.equals(w.getUUID())&&w.river())boat=w;
        switch(step){
            case APPROACH->{if(move(mc,X))go(Step.EMPTY);}
            case EMPTY->{
                boolean view=walk.face(mc,X+9,66.7,Z);
                if(snap(mc,photo,age>=12&&view&&empty&&boat==null&&messages==1))go(Step.BLIND);
            }
            case BLIND->use(mc,true,Step.BUSY);
            case BUSY->{if(snap(mc,photo,age>=8&&uses==1&&messages==2&&boat==null))go(Step.ASK);}
            case ASK->use(mc,false,Step.QUOTE);
            case QUOTE->{if(snap(mc,photo,age>=8&&uses==2&&messages==4&&boat==null))go(Step.CONFIRM);}
            case CONFIRM->use(mc,true,Step.LEAVE);
            case LEAVE->{if(uses==3&&messages>=5&&move(mc,X-5.7))go(Step.CANCEL);}
            case CANCEL->{
                boolean view=walk.face(mc,X+8,67,Z);
                if(snap(mc,photo,age>=48&&retreated&&view&&uses==3&&messages==6&&boat==null))go(Step.RETURN);
            }
            case RETURN->{if(move(mc,X))go(Step.AGAIN);}
            case AGAIN->use(mc,false,Step.ORDER);
            case ORDER->{if(uses==4&&messages==8)use(mc,true,Step.WAIT);}
            case WAIT->{
                boolean view=walk.face(mc,X+9,67,Z);
                if(snap(mc,photo,age>=12&&view&&uses==5&&messages==9&&boat==null))go(Step.HERE);
            }
            case HERE->{
                boolean view=walk.face(mc,X+8,69,Z);
                if(snap(mc,photo,landed&&messages==10&&view&&boat!=null&&boat.mooring()&&!boat.aboard(p))){
                    reload=AtlasSmokeFreeMarchSave.atPacketCall(mc,save,scratch,seed,hull);go(Step.SAVE);
                }
            }
            case LOGIN->{
                boolean view=walk.face(mc,X+8,69,Z);
                if(snap(mc,photo,age>=18&&back&&view&&boat!=null&&boat.mooring()&&!boat.aboard(p)))go(Step.BOARD);
            }
            case BOARD->{if(move(mc,X+3.3))go(Step.DECK);}
            case DECK->{
                boolean view=walk.face(mc,X+5,69,Z-12);
                return snap(mc,photo,age>=16&&view&&aboard&&boat!=null&&boat.aboard(p)&&
                        boat.lakeToken()>0&&SailClient.lakeAction(boat,p)==SailOrder.CAST);
            }
            default->throw new IllegalStateException("unhandled packet call step "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();var t=LakeLaunch.savedSouth(l);var b=VoyageBook.get(l);
        check(step==Step.DECK&&active==this&&armed==null&&original==null&&fault==null&&empty&&
                retreated&&landed&&back&&aboard&&reload.done()&&shot==SHOTS.size()&&clicks==5&&uses==5&&
                messages==CHAT.size()&&distance>32&&t!=null&&hull.equals(t.ship())&&t.atVineyard()&&
                t.hasFoot()&&t.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null&&p.onGround()&&
                l.getEntity(hull) instanceof Windship w&&w.mooring()&&w.aboard(p)&&
                b.elapsed==TRAVEL&&b.coins(owner)==6&&l.getDayTime()==l.getGameTime()+TRAVEL,"incomplete empty packet call");
        active=null;
        log("REGIONAL_PACKET_CALL_OK ship="+hull+" uses=5 chat="+String.join(",",CHAT)+
                " saved=true aboard=true tick="+t.tick()+" elapsed="+b.elapsed+" silver=6 feet="+p.position());
    }
}
