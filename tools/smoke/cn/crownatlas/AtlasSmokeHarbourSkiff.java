package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Keep all of the two-ticket journey. Walk from the real coach stop and
 * borrow with an empty hand. The only boat inputs are the vanilla keys. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeHarbourSkiff implements AtlasSmokeRegional {
    private static final BlockPos POST=new BlockPos(2349,66,55);
    private static final BlockPos RED=new BlockPos(2469,66,15),GREEN=new BlockPos(2469,66,61);
    private static final List<String> SHOTS=List.of("regional_harbour_quay","regional_harbour_post",
            "regional_harbour_out","regional_harbour_lights","regional_harbour_fort",
            "regional_harbour_back","regional_harbour_home");
    private static volatile AtlasSmokeHarbourSkiff active;
    private enum Step { COACH,CHANGE,WALK,QUAY,TURN,LIP,USE,BOARD,OUT,FORT,BACK,DOCK,LEAVE,HOME,ISLE }
    private volatile Step step=Step.COACH;
    private final AtlasSmokeEastCoach coach;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private ServerLevel level;
    private final AtlasSmokeSkiffIsland visit;
    private final BlockPos arch;
    private volatile boolean transferred,mounted,landed;
    private volatile int notices,passes;
    private volatile boolean island;
    private long purse;
    private Vec3 previous,hull;
    private BridgeSkiff loan;
    private double walked,metres;
    private int strokes,age,shot;
    private boolean writing;

    AtlasSmokeHarbourSkiff(ServerPlayer p){this(p,null);}
    AtlasSmokeHarbourSkiff(ServerPlayer p,AtlasSmokeSkiffIsland visit){
        this.visit=visit;
        coach=new AtlasSmokeEastCoach(p);
        level=p.serverLevel();owner=p.getUUID();
        // RelicStone.ring places its south lintel seven blocks above the island's centre.
        arch=new BlockPos(2656,Atlas.at(2654,-176).y()+7,-165);
        active=this;
    }
    @Override public List<String> frames(){
        var order=new ArrayList<>(coach.frames());
        order.addAll(SHOTS.subList(0,5));
        if(visit!=null)order.addAll(AtlasSmokeSkiffIsland.SHOTS);
        order.addAll(SHOTS.subList(5,SHOTS.size()));
        return order;
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System event){
        var run=active;
        if(run!=null&&event.getMessage().getContents() instanceof TranslatableContents text){
            if(text.getKey().equals("journey.crownatlas.skiff.whiteport"))run.notices++;
            if(run.visit!=null)run.visit.notice(text.getKey());
        }
    }
    private static boolean mooring(Level level){
        return level.getBlockState(POST).is(STRIPPED_SPRUCE_LOG)&&level.getBlockState(POST.above()).is(STRIPPED_SPRUCE_LOG)&&
                level.getBlockState(POST.above(2)).is(DARK_OAK_FENCE)&&level.getBlockState(POST.above(3)).is(WAXED_CUT_COPPER)&&
                level.getBlockState(POST.above(4)).is(LANTERN)&&level.getBlockState(POST.offset(0,-2,-2)).is(DARK_OAK_SLAB);
    }
    private static boolean lights(Level level){
        return level.getBlockState(RED).is(SHROOMLIGHT)&&level.getBlockState(GREEN).is(VERDANT_FROGLIGHT)&&
                level.getBlockState(RED.below()).is(WAXED_CUT_COPPER)&&level.getBlockState(GREEN.below()).is(WAXED_CUT_COPPER);
    }
    private boolean lintel(Level world){
        return world.getBlockState(arch).is(STONE_BRICKS)&&world.getBlockState(arch.south()).is(CHISELED_STONE_BRICKS);
    }
    private void sailing(ServerPlayer p,BridgeSkiff boat){
        var at=boat.position();
        check(!landed&&boat.getFirstPassenger()==p&&boat.getPassengers().size()==1&&!boat.shouldBeSaved()&&
                boat.getPickResult().isEmpty()&&abs(at.y-64)<1.1,"invalid loan or grounding "+at);
        if(!mounted){
            check(walked>305&&walked<370&&mooring(level)&&at.distanceToSqr(2351.5,64,53.5)<.85&&
                    previous.distanceToSqr(2349.5,64.5,53.5)<.45&&abs(Mth.wrapDegrees(boat.getYRot()+149))<3,
                    "wrong launch, pier or heading "+at+" "+boat.getYRot());
            loan=boat;mounted=true;
            log("HARBOUR_BOARD post="+POST+" empty=true walked="+walked+" silver="+purse+" at="+at+" id="+boat.getId());
        }else if(step==Step.ISLE&&loan==null){
            visit.launch(boat,previous);
            loan=boat;
        }else{
            double advance=at.subtract(hull).horizontalDistance();
            check(loan==boat&&advance<1.6&&p.position().subtract(at).horizontalDistance()<1.6,
                    "skiff changed or jumped "+hull+" -> "+at);
            metres+=advance;
        }
        if(boat.getPaddleState(0)&&boat.getPaddleState(1))strokes++;
        if(hull!=null&&(passes==0&&hull.x<2469.5&&at.x>=2469.5||
                passes==1&&hull.x>2469.5&&at.x<=2469.5)){
            check(abs(at.z-38.5)<4&&lights(level)&&(passes==0||island),"missed harbour lights "+at);
            log("HARBOUR_PASS n="+(++passes)+" red=true green=true at="+at+" metres="+metres);
        }
        if(!island&&passes==1&&hypot(at.x-2656.5,at.z+80.5)<2.5){
            check(metres>340&&metres<385&&strokes>700,"short row to fort");
            island=true;
            log("HARBOUR_ISLAND at="+at+" metres="+metres+" strokes="+strokes);
        }
        hull=at;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.ISLE&&visit.loading(p))return;
        if(step==Step.ISLE&&level!=p.serverLevel()){
            visit.rejoined(p,previous);
            level=p.serverLevel();
        }
        check(owner.equals(p.getUUID())&&level==p.serverLevel(),"unexpected passenger or world");
        if(!transferred){
            coach.sample(p);
            if(step==Step.CHANGE){
                coach.verify(p);
                previous=p.position();purse=VoyageBook.get(level).coins(owner);
                check(previous.distanceToSqr(2046.5,71,38.5)<.1&&purse>=1&&purse<=3,"wrong White Sail arrival "+previous);
                transferred=true;
            }
            return;
        }
        var b=VoyageBook.get(level);
        var at=p.position();
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                p.isAlive()&&!p.isInWall()&&!p.isUnderWater()&&p.getInventory().isEmpty()&&
                !b.locked()&&b.coins(owner)==purse&&(visit==null?!b.charts(owner).any():visit.account(p,b.charts(owner)))&&SurveyMap.pin(p)==null&&
                b.escorts.live(owner)==null&&b.mounts.owned(owner)==null&&b.contract(owner)==null,
                "unsafe harbour trip or changed assets "+at);
        double delta=at.subtract(previous).horizontalDistance();
        if(p.getVehicle() instanceof BridgeSkiff boat){
            check(delta<=3.25,"discontinuous boarding or flight");
            sailing(p,boat);
        }else if(step==Step.ISLE){
            visit.ashore(p,loan,previous);
            loan=null;hull=null;
        }else if(mounted&&!landed){
            check(!p.isPassenger()&&step==Step.LEAVE&&passes==2&&island&&delta<2.1&&
                    p.getBlockX()==2349&&abs(p.getBlockZ()-53)<=1&&abs(at.y-64.5)<.1&&
                    level.getBlockState(p.blockPosition().atY(64)).is(DARK_OAK_SLAB)&&!p.isInWater(),
                    "wet or premature disembarkation "+at);
            landed=true;
            log("HARBOUR_LAND dry=true at="+at+" metres="+metres+" id="+loan.getId());
        }else{
            check(delta<1.4&&!p.isPassenger()&&!p.isInWater(),"unexpected arrival "+previous+" -> "+at);
            walked+=delta;
        }
        previous=at;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        check(step==Step.HOME&&transferred&&mounted&&landed&&passes==2&&island&&notices==1&&
                shot==SHOTS.size()&&(visit==null?metres>680&&metres<780:metres>770&&metres<880)&&
                strokes>1420&&p.onGround()&&!p.isPassenger()&&
                !p.isInWater()&&p.getInventory().isEmpty()&&VoyageBook.get(level).coins(owner)==purse&&
                loan.isRemoved()&&level.getEntity(loan.getUUID())==null&&
                level.getEntitiesOfClass(ItemEntity.class,loan.getBoundingBox().inflate(2)).isEmpty(),
                "missing round trip, loan notice, dry landing or return");
        if(visit!=null)visit.verify(p,loan,purse,metres,strokes);
        else log("REGIONAL_HARBOUR_SKIFF_OK board=1 lights=2 fort=true dry=true returned=true notice=1 silver="+purse+
                " empty=true ghost=false fixture=false walked="+walked+" metres="+metres+" strokes="+strokes);
    }

    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    private boolean go(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.26);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private boolean capture(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean ready){
        if(!writing&&!ready)return false;
        writing=!photo.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.COACH){
            if(coach.drive(mc,photo))next();
            return false;
        }
        if(step==Step.ISLE){
            if(visit.drive(mc,photo,this)){
                start((BridgeSkiff)mc.player.getVehicle());
                step=Step.BACK;age=0;
            }
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);
        mc.options.keyLeft.setDown(false);mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        if(++age%240==0)log("HARBOUR_WAIT step="+step+" feet="+p.position()+" shot="+shot+" hit="+mc.hitResult);
        check(age<(step==Step.WALK?2200:step==Step.OUT||step==Step.BACK?1600:500),
                "harbour timeout "+step+" at="+p.position()+" hit="+mc.hitResult);
        switch(step){
            case CHANGE->{if(transferred)next();}
            case WALK->{if(go(mc,2339.5,38.5))next();}
            case QUAY->{
                boolean face=walk.face(mc,2430.5,68,38.5);
                if(capture(mc,photo,age>24&&face))next();
            }
            case TURN->{if(go(mc,2339.5,53.5))next();}
            case LIP->{if(go(mc,2349.5,53.5))next();}
            case USE->{
                if(!walk.face(mc,2349.5,66.5,55.5)||age<16||
                        !(mc.hitResult instanceof BlockHitResult hit)||!POST.equals(hit.getBlockPos()))break;
                check(p.getMainHandItem().isEmpty()&&p.onGround()&&mooring(mc.level),"incorrect loan post");
                if(!capture(mc,photo,true))break;
                mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
                next();
            }
            case BOARD->{
                if(p.getVehicle() instanceof BridgeSkiff boat&&mounted&&age>=9){
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    start(boat);next();
                }
            }
            case OUT,BACK,DOCK->{
                check(p.getVehicle() instanceof BridgeSkiff,"lost skiff "+step);
                var boat=(BridgeSkiff)p.getVehicle();
                if(step==Step.OUT){
                    if(shot==2)capture(mc,photo,boat.getX()>2388);
                    else if(shot==3)capture(mc,photo,boat.getX()>2435&&lights(mc.level));
                }else if(step==Step.BACK&&shot==5)capture(mc,photo,boat.getX()<2510);
                if(row(mc,boat)){
                    if(step==Step.OUT){
                        check(shot==4,"missed channel");
                        mc.options.setCameraType(CameraType.FIRST_PERSON);
                    }else if(step==Step.BACK){
                        check(shot==6,"missed return");
                        start(boat);
                    }else check(boat.getX()<2350.95&&abs(boat.getZ()-53.5)<1.35,"missed low deck "+boat.position());
                    next();
                }
            }
            case FORT->{
                check(p.getVehicle() instanceof BridgeSkiff,"lost skiff at fort");
                boolean aimed=walk.face(mc,2656.5,arch.getY()+.5,-164.5);
                if(capture(mc,photo,age>58&&island&&aimed&&lintel(mc.level))){
                    log("HARBOUR_VIEW southGate="+arch+" yaw="+p.getYRot()+" pitch="+p.getXRot()+" at="+p.position());
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    start((BridgeSkiff)p.getVehicle());
                    if(visit==null)next();else{step=Step.ISLE;age=0;}
                }
            }
            case LEAVE->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(landed&&p.onGround()){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);next();
                }
            }
            case HOME->{
                boolean face=walk.face(mc,2428.5,69,38.5);
                if(capture(mc,photo,age>30&&face))return true;
            }
        }
        return false;
    }

    // Use the same one-key rudder pulses as the stone bridge crossing.
    // Brake short of the island. On return let the bow settle, turn towards
    // the planks and make the last few metres only after lining up.
    private static final double[][] OUT={{2351.5,53.5},{2360.5,38.5},{2428.5,38.5},
            {2469.5,38.5},{2500.5,38.5},{2656.5,-80.5}};
    private static final double[][] BACK={{2656.5,-80.5},{2500.5,38.5},{2469.5,38.5},
            {2428.5,38.5},{2366.5,38.5},{2356.5,53.5}};
    private static final double[][] DOCK={{2356.5,53.5},{2350.62,53.5}};
    private final Rudder rudder=new Rudder();
    void start(BridgeSkiff boat){rudder.start(boat);}
    private boolean row(Minecraft mc,BridgeSkiff boat){
        return row(mc,boat,step==Step.OUT?OUT:step==Step.BACK?BACK:DOCK);
    }
    boolean row(Minecraft mc,BridgeSkiff boat,double[][] route){
        return rudder.row(mc,boat,route,step==Step.OUT&&age==2,step==Step.DOCK);
    }

    /** W plus the two turning keys. Neither control path writes to the hull. */
    static final class Rudder {
        private int segment,lastTurn,lag;
        private double yaw;
        void start(BridgeSkiff boat){segment=1;lastTurn=0;yaw=boat.getYRot();}
        boolean row(Minecraft mc,BridgeSkiff boat,double[][] route,boolean learn,boolean dock){
            double[] a=route[segment-1],b=route[segment];
            double length=hypot(b[0]-a[0],b[1]-a[1]);
            double tx=(b[0]-a[0])/length,tz=(b[1]-a[1])/length;
            double dx=b[0]-boat.getX(),dz=b[1]-boat.getZ();
            double along=tx*dx+tz*dz,cross=tz*dx-tx*dz;
            check(abs(cross)<9,"left skiff channel segment="+segment+" at "+boat.position());
            var v=boat.getDeltaMovement();
            double speed=v.horizontalDistance(),rate=Mth.wrapDegrees(boat.getYRot()-yaw);
            yaw=boat.getYRot();
            if(learn)lag=speed<.001?1:0;
            boolean end=segment==route.length-1;
            double reach=end?min(8,max(2,along)):max(5,min(9,along));
            double aim=-toDegrees(atan2(tx*reach+tz*cross,tz*reach-tx*cross));
            double err=Mth.wrapDegrees(aim-yaw-9*rate-10*lastTurn*lag);
            int turn=err>5.5?1:err< -5.5?-1:0;
            boolean up=abs(Mth.wrapDegrees(aim-yaw))<(dock?12:55);
            if(!end&&along<3)segment++;
            if(end&&along<8){
                if(along<2.5&&abs(cross)<.7&&!dock)turn=0;
                if(along-9*(v.x*tx+v.z*tz)<.18)up=false;
                if(speed<.009&&along<.25)return true;
            }
            var p=mc.player;
            p.setYRot((float)yaw);p.setYHeadRot((float)yaw);p.setXRot(dock?17:6);
            mc.options.keyLeft.setDown(turn<0);mc.options.keyRight.setDown(turn>0);
            mc.options.keyUp.setDown(up);lastTurn=turn;
            return false;
        }
    }
}
