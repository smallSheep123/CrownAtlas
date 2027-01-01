package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.IsleWatch.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Optional detour beyond the first harbour trip. Both legs are real loans.
 * No actor placement, map edits, goods, currency or custom movement packets. */
final class AtlasSmokeSkiffIsland {
    static final List<String> SHOTS=List.of("regional_isle_lip","regional_isle_stairs","regional_isle_tower",
            "regional_isle_top","regional_isle_chart","regional_isle_rejoin","regional_isle_base","regional_isle_post");
    private static final BlockPos COPPER=new BlockPos(LOOK_X,LOOK_Y,LOOK_Z),POST=new BlockPos(2676,66,LIP_Z);
    // Aim slightly into the board edge. The hull stops at -123.3125,
    // leaving margin for the height difference in the dry-step check.
    private static final double[][] IN={{2656.5,-80.5},{2674.5,-123.52}};
    private static final double[][] OUT={{2674.5,-122.5},{2656.5,-80.5}};
    // The south arch turns east before the open steps to the armoury.
    private static final double[][] WALK={{2674.5,64.5,-124.5},{2674.5,66,-132.5},
            {2663.5,74,-132.5},{2663.5,75,-135.5},{2656.5,81,-135.5},{2656.5,84,-141.5},
            {2656.5,89,-168.5},{2660.5,89,-168.5},{2660.5,89,-175.5},{2675.5,89,-175.5}};
    private enum Step { INBOUND,STEP_OFF,LIP,UPHILL,STAIR,TOWER,CLIMB,TOP,READ,REPEAT,MAP,CHART,
        SAVE,RELOAD,RESUME,DESCEND,BASE,DOWNHILL,POST,BOARD,OUTBOUND }
    private volatile Step step=Step.INBOUND;
    private final Path save;
    private final String scratch;
    private final long seed;
    private volatile AtlasSmokeFreeMarchSave reload;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile boolean dry,clear,received,back,aboard;
    private volatile int shore,overlook,copied,again,borrowed,clicks;
    private int age,index,oldId,newId,up,down;
    private BridgeSkiff retired;
    private double walked;

    AtlasSmokeSkiffIsland(Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
    }
    void notice(String key){
        switch(key){
            case "journey.crownatlas.skiff.shore"->shore++;
            case "journey.crownatlas.skiff.overlook"->overlook++;
            case "journey.crownatlas.skiff.copied"->copied++;
            case "journey.crownatlas.skiff.already"->again++;
            case "journey.crownatlas.skiff.island"->borrowed++;
        }
    }
    static boolean sheets(RoadCharts chart){
        var a=Inland.ports[0];var b=Inland.ports[3];
        return chart.ids().length==2&&chart.bought(RoadCharts.centre(a.x(),a.z()))&&
                chart.bought(RoadCharts.centre(b.x(),b.z()));
    }
    boolean account(ServerPlayer p,RoadCharts chart){
        var bay=Inland.ports[3];
        if(SurveyMap.known(p,bay.x(),bay.z()))return false;
        if(!chart.any())return !received;
        if(clicks==0||!sheets(chart))return false;
        if(!received){
            check(atTable(p.position())&&p.onGround()&&p.serverLevel().getBlockState(COPPER).is(WAXED_CUT_COPPER),
                    "sheets granted away from the lookout");
            log("ISLE_COPY sheets=2 fog=true feet="+p.position());
            received=true;
        }
        return true;
    }
    boolean loading(ServerPlayer p){
        var r=reload;
        return r!=null&&(!r.done()||p.isRemoved());
    }
    void rejoined(ServerPlayer p,Vec3 previous){
        check(!back&&reload!=null&&reload.done()&&received&&atTable(p.position())&&
                p.position().distanceToSqr(previous)<.04&&p.serverLevel().getSeed()==seed&&
                sheets(VoyageBook.get(p.serverLevel()).charts(p.getUUID())),"wrong island restart");
        log("ISLE_REJOIN sheets=2 same=true feet="+p.position());
        back=true;
    }
    private static boolean atTable(Vec3 feet){return feet.distanceToSqr(2675.5,119,-174.5)<.4;}
    private static boolean lip(Vec3 at){
        return abs(at.x-2674.5)<1.25&&abs(at.z+124.5)<.4&&abs(at.y-64.5)<.06;
    }
    void ashore(ServerPlayer p,BridgeSkiff hull,Vec3 last){
        var at=p.position();
        check(!p.isPassenger()&&!p.isInWater()&&p.fallDistance<3,"wet landing or fall "+at);
        if(!dry){
            check(step==Step.STEP_OFF&&hull!=null&&lip(at)&&at.distanceToSqr(last)<5&&
                    p.serverLevel().getBlockState(p.blockPosition().atY(64)).is(DARK_OAK_SLAB),"missed island landing "+at);
            retired=hull;oldId=hull.getId();
            log("ISLE_LAND dry=true id="+oldId+" feet="+at);
            dry=true;
            return;
        }
        check(hull==null&&!aboard&&at.subtract(last).horizontalDistance()<1.25&&abs(at.y-last.y)<1.25,
                "discontinuous island walk "+last+" -> "+at);
        if(!clear&&retired.isRemoved()&&p.serverLevel().getEntity(retired.getUUID())==null){
            check(p.serverLevel().getEntitiesOfClass(ItemEntity.class,retired.getBoundingBox().inflate(2)).isEmpty(),
                    "returned boat dropped loot");
            retired=null;clear=true;
        }
        if(at.y>90&&at.y<118.7){
            check(p.getBlockX()==2675&&p.getBlockZ()==-180&&p.onClimbable(),"left tower ladder "+at);
            if(at.y>last.y)up++;
            if(at.y<last.y)down++;
        }
        walked+=at.subtract(last).horizontalDistance();
    }
    void launch(BridgeSkiff next,Vec3 previous){
        check(step==Step.BOARD&&dry&&clear&&back&&lip(previous)&&!aboard&&oldId!=next.getId()&&
                next.position().distanceToSqr(2674.5,64,-122.5)<.85,"wrong return loan "+previous+" -> "+next.position());
        newId=next.getId();
        log("ISLE_BOARD id="+newId+" first="+oldId+" empty=true feet="+previous);
        aboard=true;
    }
    void verify(ServerPlayer p,BridgeSkiff last,long cash,double metres,int strokes){
        check(step==Step.OUTBOUND&&aboard&&last.getId()==newId&&last.isRemoved()&&dry&&clear&&back&&reload.done()&&
                shore==1&&overlook==1&&copied==1&&again==1&&borrowed==1&&clicks==2&&up>125&&down>110&&walked>148&&
                sheets(VoyageBook.get(p.serverLevel()).charts(p.getUUID())),"incomplete island return "+step+
                " notices="+shore+"/"+overlook+"/"+copied+"/"+again+"/"+borrowed+" ladder="+up+"/"+down+" walked="+walked);
        log("REGIONAL_SKIFF_ISLAND_OK board=2 lights=2 fort=true dry=true returned=true sheets=2 repeated=true"+
                " rejoin=true shore=1 overlook=1 silver="+cash+" empty=true ghost=false fixture=false walked="+walked+
                " metres="+metres+" strokes="+strokes+" up="+up+" down="+down);
    }
    private void go(Step target){step=target;age=0;}
    private boolean path(Minecraft mc){
        var q=WALK[index];
        boolean reached=walk.go(mc,q[0],q[2],.29)&&mc.player.onGround();
        if(reached)check(abs(mc.player.getY()-q[1])<.6,"missed island step "+index+" at "+mc.player.position());
        return reached;
    }
    private boolean focus(Minecraft mc,BlockPos at){
        return age>12&&walk.face(mc,at.getX()+.5,at.getY()+.5,at.getZ()+.5)&&mc.player.onGround()&&
                mc.hitResult instanceof BlockHitResult h&&h.getBlockPos().equals(at);
    }
    private static void use(Minecraft mc){
        check(mc.player.getMainHandItem().isEmpty()&&mc.screen==null,"incorrect hand or screen");
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo,AtlasSmokeHarbourSkiff trip){
        if(step==Step.RELOAD){
            if(reload.rejoin(mc))go(Step.RESUME);
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);
        mc.options.keyDown.setDown(false);mc.options.keyLeft.setDown(false);mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        if(++age%160==0)log("ISLE_WAIT step="+step+" i="+index+" feet="+p.position()+" hit="+mc.hitResult);
        check(age<(step==Step.UPHILL||step==Step.DOWNHILL?1250:680),
                "island timeout "+step+" i="+index+" feet="+p.position()+" hit="+mc.hitResult+" notices="+
                shore+"/"+overlook+"/"+copied+"/"+again+"/"+borrowed+" ui="+mc.screen);
        switch(step){
            case INBOUND,OUTBOUND->{
                check(p.getVehicle() instanceof BridgeSkiff,"lost island loan");
                var boat=(BridgeSkiff)p.getVehicle();
                if(trip.row(mc,boat,step==Step.INBOUND?IN:OUT)){
                    if(step==Step.OUTBOUND){
                        check(boat.position().distanceToSqr(2656.5,64,-80.5)<4,"missed fairway on return");
                        return true;
                    }
                    check(boat.getZ()<-123&&abs(boat.getX()-2674.5)<1.25&&
                            boat.position().distanceToSqr(boat.getBlockX()+.5,64.5,-124.5)<2.9,
                            "missed island lip "+boat.position());
                    go(Step.STEP_OFF);
                }
            }
            case STEP_OFF->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(dry&&clear&&p.onGround()){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    go(Step.LIP);
                }
            }
            case LIP->{
                if(shore==1&&age>12&&walk.face(mc,2670.5,68,-132.5)&&photo.test(mc,SHOTS.get(0)))go(Step.UPHILL);
            }
            case UPHILL->{
                if(!path(mc))break;
                if(index==WALK.length-1)go(Step.TOWER);
                else if(++index==5)go(Step.STAIR);
            }
            case STAIR->{
                if(age>9&&walk.face(mc,2656.5,92,-166.5)&&photo.test(mc,SHOTS.get(1)))go(Step.UPHILL);
            }
            case TOWER->{
                if(age>10&&walk.face(mc,2675.5,94,-179.5)&&photo.test(mc,SHOTS.get(2))){
                    log("ISLE_TOWER walked=true feet="+p.position());
                    go(Step.CLIMB);
                }
            }
            case CLIMB->{
                if(p.getY()>=119.5)go(Step.TOP);
                else walk.go(mc,2675.5,-182,.1);
            }
            case TOP->{
                // Back off the north-facing ladder before turning around.
                if(p.getZ()<-178.6)mc.options.keyDown.setDown(true);
                else if(walk.go(mc,2675.5,-174.5,.24)&&p.onGround()){
                    check(atTable(p.position()),"missed the upper floor "+p.position());
                    go(Step.READ);
                }
            }
            case READ->{
                if(overlook!=1||!focus(mc,COPPER)||!photo.test(mc,SHOTS.get(3)))break;
                check(mc.level.getBlockState(COPPER).is(WAXED_CUT_COPPER)&&!ChartClient.roads().any(),
                        "missing lookout or early map");
                clicks++;use(mc);go(Step.REPEAT);
            }
            case REPEAT->{
                if(received&&copied==1&&sheets(ChartClient.roads())&&focus(mc,COPPER)){
                    clicks++;use(mc);go(Step.MAP);
                }
            }
            case MAP->{
                if(again!=1||age<10)break;
                check(copied==1&&sheets(ChartClient.roads()),"repeat copy changed the survey");
                log("ISLE_REPEAT clicks=2 sheets=2 copied=1 already=1");
                AtlasSmokeMap.key(mc,GLFW_KEY_M);go(Step.CHART);
            }
            case CHART->{
                if(!(mc.screen instanceof ChartScreen chart)||age<8)break;
                var bay=Inland.ports[3];
                check(chart.source.canPin(bay.x(),bay.z())&&!chart.source.known(bay.x(),bay.z())&&
                        sheets(chart.source.roads()),"remote destination missing or fog removed");
                var view=chart.view();
                double x=view.left()+115,y=view.top()-16;
                check(chart.mouseClicked(x,y,0),"cannot unfold regional sheet");
                chart.mouseReleased(x,y,0);go(Step.SAVE);
            }
            case SAVE->{
                if(age<12||!(mc.screen instanceof ChartScreen)||!photo.test(mc,SHOTS.get(4)))break;
                AtlasSmokeMap.key(mc,GLFW_KEY_M);
                reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.ISLAND);
                go(Step.RELOAD);
            }
            case RESUME->{
                if(back&&sheets(ChartClient.roads())&&age>20&&walk.face(mc,2469.5,66,38.5)&&
                        photo.test(mc,SHOTS.get(5)))go(Step.DESCEND);
            }
            case DESCEND->{
                // Once the feet clear the upper planks, release W. Holding W
                // against the wall would immediately start climbing again.
                if(p.getY()<89.1&&p.onGround())go(Step.BASE);
                else if(p.getY()>118.95&&p.getZ()>-179.34)walk.go(mc,2675.5,-182,.1);
            }
            case BASE->{
                if(!path(mc)||age<12||!walk.face(mc,2660.5,90,-175.5)||!photo.test(mc,SHOTS.get(6)))break;
                log("ISLE_DOWN ladder=true feet="+p.position());
                index--;go(Step.DOWNHILL);
            }
            case DOWNHILL->{if(path(mc)){if(index==0)go(Step.POST);else index--;}}
            case POST->{
                if(!focus(mc,POST)||!photo.test(mc,SHOTS.get(7)))break;
                check(lip(p.position())&&mc.level.getBlockState(POST).is(STRIPPED_SPRUCE_LOG),"wrong island post");
                go(Step.BOARD);use(mc);
            }
            case BOARD->{
                if(aboard&&borrowed==1&&p.getVehicle() instanceof BridgeSkiff boat&&age>=10){
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    trip.start(boat);go(Step.OUTBOUND);
                }
            }
            default->throw new IllegalStateException("unexpected island phase "+step);
        }
        return false;
    }
}
