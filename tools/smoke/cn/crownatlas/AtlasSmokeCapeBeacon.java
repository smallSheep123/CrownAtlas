package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.CapeBeacon.*;
import static cn.crownatlas.PacketChart.Stop.WEST;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static org.lwjgl.glfw.GLFW.*;

/** Natural Cape departure in a new solo survival world. Walk the original
 * 88 m footpath in both directions, climb under W only, inspect a real
 * sightline and compare the same timetable before and after using the sign. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCapeBeacon implements AtlasSmokeRegional {
    private enum Step { PIER,FOOT,TRAIL,UP,STAIR,VIEW,DESK,MAP,ATLAS,CARD,READ,COPIED,
        LOCAL,SAVE,REJOIN,REPEAT,DOWN,BASE,RETURN,END }
    private static final List<String> SHOTS=List.of("pier","trail","entry","vista","unknown","copy",
            "west","roads","rejoin","home").stream().map(s->"regional_beacon_"+s).toList();
    private static final double[][] PATH={{5506.5,72,15514.5},{5506.5,74,15505.5},{5517.5,78,15505.5},
            {5517.5,80,15510.5},{5506.5,84,15510.5},{5506.5,84,15508.5},{5518.5,84,15508.5}};
    private static volatile AtlasSmokeCapeBeacon active;
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeDeltaWalk out=new AtlasSmokeDeltaWalk(true,false),home=new AtlasSmokeDeltaWalk(true,true);
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.PIER;
    private volatile UUID ship;
    private volatile int clicked;
    private volatile boolean learned;
    private boolean climbed,descended,shown;
    private Vec3 previous;
    private double walked;
    private int index,age;

    AtlasSmokeCapeBeacon(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();previous=p.position();this.save=save;this.scratch=scratch;this.seed=seed;
        check(p.blockPosition().equals(FirstStop.CAPE.feet())&&p.getPersistentData().getBoolean(FirstStop.CAPE.seen())&&
                !VoyageBook.get(p.serverLevel()).charts(owner).any(),"wrong beacon start");
        active=this;
    }
    @Override public List<String> frames(){return SHOTS;}
    static boolean sheets(RoadCharts c){return c.ids().length==1&&c.bought(WEST.town)&&c.lists(WEST.town);}
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void touch(PlayerInteractEvent.RightClickBlock e){
        var a=active;
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||!p.getUUID().equals(a.owner)||
                e.getHand()!=InteractionHand.MAIN_HAND||!target(e.getPos()))return;
        check(e.isCanceled()&&e.getCancellationResult()==InteractionResult.SUCCESS&&
                e.getPos().equals(a.clicked==0?NOTICE:DESK)&&p.getMainHandItem().isEmpty()&&
                p.onGround()&&abs(p.getY()-Y)<.05&&StoneFerry.reachable(p,e.getPos())&&
                sheets(VoyageBook.get(p.serverLevel()).charts(a.owner)),"invalid chart interaction");
        a.clicked++;
    }
    @Override public void sample(ServerPlayer p){
        var s=step;
        if(s==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var pos=p.position();
        var town=RoadCharts.town(WEST.town);
        check(owner.equals(p.getUUID())&&p.getHealth()==p.getMaxHealth()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.getInventory().isEmpty()&&!b.locked()&&b.coins(owner)==6&&b.onFoot(owner)==0&&b.contract(owner)==null&&
                b.elapsed==0&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()&&
                SurveyMap.pin(p)==null&&!SurveyMap.known(p,WEST.x,WEST.z)&&!SurveyMap.known(p,town.x(),town.z()),
                "changed walker, coin, weather clock or remote fog");
        double stride=pos.subtract(previous).horizontalDistance();
        check(stride<1.3&&abs(previous.y-pos.y)<1.25&&p.fallDistance<2,"discontinuous walk "+previous+" -> "+pos);
        previous=pos;walked+=stride;
        if(clicked==0)check(!b.charts(owner).any()&&!learned,"road map before interaction");
        else{
            check(sheets(b.charts(owner))&&clicked<=2,"missing or extra charts");
            if(!learned){
                check(pos.distanceToSqr(5513.5,84,15508.5)<.5&&CapeBeacon.protectedSite(l),"remote copy");
                log("BEACON_COPY chart=116 silver=6 items=0 remoteFog=true feet="+pos);
                learned=true;
            }
        }
        var t=LakeLaunch.savedSouth(l);
        if(ship==null&&s==Step.PIER&&(t==null||l.getEntity(t.ship())==null))return;
        check(t!=null&&!t.locked()&&t.atCape()&&t.visitor()==null&&!t.hasFoot()&&t.tick()==0&&
                !t.convoy()&&(ship==null||ship.equals(t.ship())),"lost the moored packet");
        if(ship==null){
            check(l.getEntity(t.ship()) instanceof Windship boat&&boat.mooring()&&!boat.aboard(p)&&
                    DeltaLanding.ready(l,true),"missing first berth");
            ship=t.ship();
            log("BEACON_PIER ship="+ship+" silver=6 sheets=0");
        }
        if(s==Step.FOOT||s==Step.TRAIL)out.sample(p);
        if(s==Step.RETURN)home.sample(p);
        if(s==Step.UP||s==Step.DOWN||s==Step.STAIR){
            int x=p.getBlockX(),z=p.getBlockZ(),u=x-X,v=z-Z;
            int h=z>=Z+9?DeltaLanding.tread(x,z):gallery(u,v)&&pos.y>83?2*Y:CapeBeacon.step(u,v);
            check(h>0&&abs(pos.y-.5*h)<.81,"walked off a half-step "+pos+" h="+h);
            var a=new BlockPos(x,(h-1)/2,z);
            var g=l.getBlockState(a);
            check(!g.getCollisionShape(l,a).isEmpty()&&l.getBlockState(a.above()).isAir()&&
                    l.getBlockState(a.above(2)).isAir(),"missing tread or blocked stair "+a);
        }
    }
    private void next(Step s){step=s;age=0;}
    private boolean reached(Minecraft mc){
        var a=PATH[index];
        if(!walk.go(mc,a[0],a[2],.28)||!mc.player.onGround())return false;
        check(abs(mc.player.getY()-a[1])<.1,"wrong turn "+index+" at "+mc.player.position());
        return true;
    }
    private static void click(ChartScreen chart,double x,double y){
        check(chart.mouseClicked(x,y,0),"map ignored control");
        chart.mouseReleased(x,y,0);
    }
    private boolean aim(Minecraft mc,BlockPos a){
        if(age<14||!mc.player.onGround())return false;
        var pt=Vec3.atLowerCornerOf(a).add(mc.level.getBlockState(a).getShape(mc.level,a).bounds().getCenter());
        return walk.face(mc,pt.x,pt.y,pt.z)&&mc.hitResult instanceof BlockHitResult hit&&
                hit.getType()==HitResult.Type.BLOCK&&a.equals(hit.getBlockPos());
    }
    private static void use(Minecraft mc){
        check(mc.screen==null&&mc.player.getMainHandItem().isEmpty(),"wrong hand or menu");
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
    }
    private static boolean sight(Minecraft mc,Vec3 target){
        return mc.level.clip(new ClipContext(mc.player.getEyePosition(),target,ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE,mc.player)).getType()==HitResult.Type.MISS;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))next(Step.REJOIN);
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        var p=mc.player;
        if(++age%200==0)log("BEACON_WAIT step="+step+" target="+index+" feet="+p.position()+" use="+clicked+" hit="+mc.hitResult);
        check(age<1100,"beacon timeout "+step+" index="+index+" at "+p.position()+" hit="+mc.hitResult+" ui="+mc.screen);
        switch(step){
            case PIER->{
                if(!walk.go(mc,5588.5,15514.5,.29)||ship==null||!p.onGround())break;
                if(walk.face(mc,5511.5,86,15508.5)&&shot.test(mc,SHOTS.get(0)))next(Step.FOOT);
            }
            case FOOT->{
                if(!shown&&p.getX()<=5530.5){next(Step.TRAIL);break;}
                if(out.drive(mc))next(Step.UP);
            }
            case TRAIL->{
                if(age>12&&walk.face(mc,5511.5,83,15508.5)&&shot.test(mc,SHOTS.get(1))){shown=true;next(Step.FOOT);}
            }
            case UP->{
                if(!reached(mc))break;
                if(index==0)next(Step.STAIR);
                else if(index==PATH.length-1){climbed=true;next(Step.VIEW);}
                else index++;
            }
            case STAIR->{
                if(age>14&&walk.face(mc,5507.5,73.5,15510.5)&&shot.test(mc,SHOTS.get(2))){index=1;next(Step.UP);}
            }
            case VIEW->{
                if(age<22||!walk.face(mc,5593.875,68,15514.5)||mc.level.getChunkSource().getChunkNow(5594>>4,15495>>4)==null)break;
                check(mc.level.getBlockState(new BlockPos(5588,65,15514)).is(OAK_PLANKS)&&
                        mc.level.getFluidState(new BlockPos(5594,63,15495)).isSource()&&
                        sight(mc,new Vec3(5586.5,66.2,15514.5))&&sight(mc,new Vec3(5594.5,64.1,15495.5)),
                        "occluded quay or shore "+p.position());
                if(!shot.test(mc,SHOTS.get(3)))break;
                log("BEACON_VIEW gallery=84 pier=true water=true distance="+mc.options.getEffectiveRenderDistance()+" feet="+p.position());
                next(Step.DESK);
            }
            case DESK->{
                if(!walk.go(mc,5513.5,15508.5,.28)||!p.onGround()||!aim(mc,NOTICE))break;
                AtlasSmokeMap.key(mc,GLFW_KEY_M);next(Step.MAP);
            }
            case MAP->{
                if(!(mc.screen instanceof ChartScreen chart)||chart.view()==null||age<10)break;
                check(WEST.named(chart.source)==learned&&!chart.source.known(WEST.x,WEST.z),"wrong western terminal");
                AtlasSmokeMap.key(mc,GLFW_KEY_END);next(Step.ATLAS);
            }
            case ATLAS->{
                if(!(mc.screen instanceof ChartScreen chart)||age<10||!chart.waterVisible()||chart.dock(WEST)==null)break;
                var d=chart.dock(WEST);
                click(chart,d.x()+.5,d.y()+.5);next(Step.CARD);
            }
            case CARD->{
                if(!(mc.screen instanceof ChartScreen chart)||age<12)break;
                var tip=chart.timetable();
                check(tip.equals(PacketChart.tip(WEST,chart.source))&&tip.size()==(learned?5:4)&&
                        tip.contains(WEST.title())==learned&&chart.source.pin()==null,"terminal label did not change "+tip);
                if(!shot.test(mc,SHOTS.get(learned?6:4)))break;
                if(learned){
                    var v=chart.view();
                    int width=min(86,(v.width()+3)/4-3);
                    click(chart,v.left()+width+3+width*.5,v.top()-16);next(Step.LOCAL);
                }else{AtlasSmokeMap.key(mc,GLFW_KEY_M);next(Step.READ);}
            }
            case READ->{
                if(!aim(mc,NOTICE)||!shot.test(mc,SHOTS.get(5)))break;
                check(!ChartClient.roads().any()&&mc.level.getBlockState(DESK).is(CARTOGRAPHY_TABLE),"early chart");
                use(mc);next(Step.COPIED);
            }
            case COPIED->{
                if(age<15||clicked!=1||!learned||!sheets(ChartClient.roads()))break;
                AtlasSmokeMap.key(mc,GLFW_KEY_M);next(Step.MAP);
            }
            case LOCAL->{
                if(!(mc.screen instanceof ChartScreen chart)||age<12)break;
                var t=RoadCharts.town(WEST.town);var v=chart.view();
                check(v.contains(v.screenX(t.x()),v.screenY(t.z()))&&chart.source.canPin(t.x(),t.z())&&
                        !chart.source.known(t.x(),t.z())&&sheets(chart.source.roads()),"wrong sheet or known terrain");
                if(!shot.test(mc,SHOTS.get(7)))break;
                AtlasSmokeMap.key(mc,GLFW_KEY_M);
                reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.BEACON);
                next(Step.SAVE);
            }
            case REJOIN->{
                if(!sheets(ChartClient.roads())||!aim(mc,DESK)||!shot.test(mc,SHOTS.get(8)))break;
                use(mc);next(Step.REPEAT);
            }
            case REPEAT->{
                if(age>15&&clicked==2&&sheets(ChartClient.roads())){index=5;next(Step.DOWN);}
            }
            case DOWN->{
                if(!reached(mc))break;
                if(index>0)index--;
                else next(Step.BASE);
            }
            case BASE->{
                if(walk.go(mc,5500.5,15514.5,.29)&&p.onGround()){descended=true;next(Step.RETURN);}
            }
            case RETURN->{if(home.drive(mc))next(Step.END);}
            case END->{
                if(age>18&&walk.face(mc,5593.875,68,15514.5)&&shot.test(mc,SHOTS.get(9)))return true;
            }
            default->throw new IllegalStateException("wrong beacon step "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();
        check(step==Step.END&&walked>250&&shown&&climbed&&descended&&clicked==2&&reload.done()&&
                sheets(VoyageBook.get(l).charts(owner))&&l.getEntity(ship) instanceof Windship boat&&boat.mooring()&&
                !boat.aboard(p)&&DeltaLanding.ready(l,true)&&p.position().distanceToSqr(5588.5,66,15514.5)<.5,
                "incomplete beacon return "+walked);
        log("REGIONAL_BEACON_OK flights=4 chart=116 clicks=2 rejoin=true remoteFog=true silver=6 items=0 ship="+ship+" walked="+walked);
        active=null;
    }
}
