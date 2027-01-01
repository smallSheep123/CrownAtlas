package cn.crownatlas;

import java.nio.file.Path;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.ShoalTrail.*;
import static java.lang.Math.*;

/** Same new Amberford world, same player and paddles, including the
 * original chart-table reload. Boardwalk and bridge use the W key only. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeShoalBridge implements AtlasSmokeRegional {
    private enum Phase { SKIFF,LOW,TURN,HILL,FORK,CLIMB,DESK,CLICK,REPEAT,WEST,BELOW,OTHER,EAST,
        CLEAR,BACK,ROAD,GATE,INSIDE }
    private static final List<String> EXTRA=List.of("path","fork","signal","hulls","arch","wake",
            "clear","gate","keep").stream().map(s->"regional_shoal_"+s).toList();
    private final AtlasSmokeEastSkiff paddle;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final long seed;
    private int age,shot,z,point;
    private boolean writing;
    private static volatile AtlasSmokeShoalBridge active;
    private volatile Phase phase=Phase.SKIFF;
    private volatile int prompt,sent,repeat,cleared,frame;
    private volatile boolean handoff,high,platform,seen,inside;
    private Vec3 previous;
    private long start;
    private double walked;
    private int crossing,states;
    private final int[] hullIds=new int[4];
    private final List<Routes.Point> lower=road(FORK-1,-2216);
    private final List<Routes.Point> upper=road(-2219,-2620);

    AtlasSmokeShoalBridge(ServerPlayer p,Path save,String scratch,long seed){
        this.seed=seed;owner=p.getUUID();
        paddle=new AtlasSmokeEastSkiff(p,save,scratch,seed);
        active=this;
    }
    @Override public List<String> frames(){
        var list=new ArrayList<>(paddle.frames());
        list.addAll(EXTRA);return List.copyOf(list);
    }
    // Follow each measured bend. The short joins at the ends are on the
    // original crown of the road, never the off-road riverbank below it.
    private static List<Routes.Point> road(int from,int to){
        var points=RegionalRoads.at(EastQuay.KEEP,Routes.S).line();
        var route=new ArrayList<Routes.Point>();
        for(int i=points.size()-1;i>0;i--){
            var a=points.get(i);var b=points.get(i-1);
            if(a.z()<to||b.z()>from||b.z()>=a.z())continue;
            var start=a.at(b,max(0,(from-a.z())/(b.z()-a.z())));
            var end=a.at(b,min(1,(to-a.z())/(b.z()-a.z())));
            if(route.isEmpty())route.add(start);route.add(end);
        }
        return List.copyOf(route);
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var r=active;
        if(r==null||!(e.getMessage().getContents() instanceof TranslatableContents t)||
                !t.getKey().startsWith(TEXT))return;
        switch(t.getKey().substring(TEXT.length())){
            case "open" -> r.prompt++;
            case "sent" -> r.sent++;
            case "later" -> r.repeat++;
            case "cleared" -> r.cleared++;
        }
    }
    private void ships(ServerLevel l,ShoalRun run){
        int next=run.step();
        check(next>=frame&&next<=frame+1,"missed convoy tick "+frame+"/"+next);
        for(int i=0;i<4;i++){
            var e=l.getEntity(ShoalRun.identity(i));
            check(e instanceof Windship,"missing merchant "+i);
            var h=(Windship)e;
            if(hullIds[i]==0)hullIds[i]=h.getId();
            var at=ShoalRun.at(next,i);
            check(hullIds[i]==h.getId()&&h.shoalLane()==i&&h.wing()&&!h.shouldBeSaved()&&
                    !h.isRemoved()&&!h.isPassenger()&&!h.isVehicle()&&h.cargo()==i+2&&
                    h.position().distanceToSqr(at.x(),LakeCourse.DECK_Y,at.z())<1e-6&&
                    abs(h.getYRot()-at.yaw())<.01,"wrong hull "+i+" at "+next);
            if(next>0&&next<ShoalRun.LAST&&Atlas.at(h.getBlockX(),h.getBlockZ()).span()&&(crossing&(1<<i))==0){
                check(LakeFerry.open(l,at),"real hull touched bridge "+i);
                crossing|=1<<i;
            }
        }
        if(!seen){
            check(next==0&&platform,"no waiting formation");seen=true;
            log("SHOAL_WAIT ships=4 cargo=14 physical=true idle=true");
        }
        if(next>frame){
            if(frame==0)log("SHOAL_CAST hand=empty foot=true signal=true silver=6");
            var at=ShoalRun.at(next,0);var last=ShoalRun.at(frame,0);
            check(hypot(at.x()-last.x(),at.z()-last.z())<=.30001,"jump in formation");
            frame=next;states++;
            if(next==ShoalRun.LAST){
                check(crossing==15&&states==500&&!run.moving(),"incomplete passage");
                log("SHOAL_CLEAR ships=4 mask=15 ticks=500 metres=132 duplicate=false");
            }
        }
    }
    @Override public void sample(ServerPlayer p){
        if(phase==Phase.SKIFF){paddle.sample(p);return;}
        var l=p.serverLevel();var b=VoyageBook.get(l);
        if(!handoff){
            paddle.verify(p);
            check(ShoalTrail.sealed(l,LOW)&&EastQuay.table(l),"no connection to hut");
            previous=p.position();start=l.getGameTime();
            log("SHOAL_LINK hut=true dry=true saved=true silver=6 feet="+previous);
            handoff=true;
        }
        check(owner.equals(p.getUUID())&&l.getSeed()==seed&&l.getDayTime()==l.getGameTime()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                p.isAlive()&&!p.isPassenger()&&!p.isVehicle()&&!p.isInWaterOrBubble()&&!p.isInWall()&&
                p.getInventory().isEmpty()&&!b.locked()&&b.coins(owner)==6&&
                AtlasSmokeEastSkiff.sheets(b.charts(owner)),"changed passenger, clock, charts or balance");
        var at=p.position();double delta=at.subtract(previous).horizontalDistance();
        check(delta<3&&abs(at.y-previous.y)<=2.1,"discontinuous hill "+previous+" -> "+at);
        walked+=delta;previous=at;
        if(!high&&at.distanceToSqr(9393.5,88.5,-2140.5)<4){
            check(sealed(l,HIGH)&&walked>132,"short route to fork");
            high=true;log("SHOAL_FORK signed=true climbed=22.5 walked="+walked+" feet="+at);
        }
        if(!platform&&at.distanceToSqr(SIGNAL.getCenter())<34*34&&at.y>91&&ready(l)){
            check(high,"did not use the bridge road");platform=true;
        }
        var run=platform?ShoalSignal.saved(l):null;
        if(run!=null&&frame<ShoalRun.LAST&&(seen||run.moving()||l.getEntity(ShoalRun.identity(0))!=null))
            ships(l,run);
        if(!inside&&at.z< -2638&&abs(at.x-9514.5)<1.5&&abs(at.y-120)<.7){
            check(frame==500&&run!=null&&run.step()==500&&!run.moving(),"lost register at gate");
            for(int i=0;i<4;i++)check(l.getEntity(ShoalRun.identity(i))==null,"ship followed traveller to town");
            inside=true;
        }
    }
    @Override public void verify(ServerPlayer p){
        check(phase==Phase.INSIDE&&shot==EXTRA.size()&&inside&&prompt==1&&sent==1&&repeat==1&&cleared==1&&
                frame==500&&states==500&&walked>738&&walked<804&&p.onGround()&&
                p.position().distanceToSqr(9514.5,120,-2645.5)<2,"short crossing "+walked+
                " messages="+prompt+"/"+sent+"/"+repeat+"/"+cleared+" fleet="+frame);
        active=null;
        log("REGIONAL_SHOAL_BRIDGE_OK port=160 gate=163 ships=4 through=4 clicked=2 launched=1"+
                " dry=true silver=6 charts=2 fixture=false walked="+walked+" ticks="+(p.serverLevel().getGameTime()-start));
    }
    private void next(Phase after){phase=after;age=0;point=0;}
    private boolean go(Minecraft mc,double x,double z){
        return walk.go(mc,x,z,.28)&&mc.player.onGround();
    }
    private boolean road(Minecraft mc,List<Routes.Point> list){
        if(point>=list.size())return true;
        var q=list.get(point);
        if(go(mc,q.x()+.5,q.z()+.5))point++;
        return false;
    }
    private boolean convoy(Minecraft mc,int after){
        int actual=0;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship h&&h.shoalLane()>=0){
            check(h.shoalLane()<4&&h.getUUID().equals(ShoalRun.identity(h.shoalLane())),"unidentified hull");
            actual++;
        }
        if(actual!=4||frame<after)return false;
        var a=ShoalRun.at(frame,0);var b=ShoalRun.at(frame,3);
        return walk.face(mc,(a.x()+b.x())*.5,73.5,(a.z()+b.z())*.5);
    }
    private boolean aim(Minecraft mc){
        var c=SIGNAL.getCenter();
        return walk.face(mc,c.x,c.y,c.z)&&mc.hitResult instanceof BlockHitResult hit&&SIGNAL.equals(hit.getBlockPos());
    }
    private void use(Minecraft mc){
        check(mc.player.onGround()&&mc.player.getMainHandItem().isEmpty()&&aim(mc),"cannot click copper post");
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> write,boolean enough){
        if(!writing&&!enough)return false;
        writing=!write.test(mc,EXTRA.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> write){
        if(phase==Phase.SKIFF){
            if(paddle.drive(mc,write))next(Phase.LOW);
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null||!handoff)return false;
        walk.stop(mc);mc.options.setCameraType(CameraType.FIRST_PERSON);
        if(++age%350==0)log("SHOAL_PROGRESS phase="+phase+" feet="+mc.player.position()+" point="+point+" t="+frame+" z="+z);
        check(age<(phase==Phase.ROAD?3650:phase==Phase.HILL?1480:1010),
                "shoal timeout "+phase+" feet="+mc.player.position()+" t="+frame+" hit="+mc.hitResult);
        switch(phase){
            case LOW -> {
                if(point==0){if(go(mc,9464.5,-2267.5))point++;}
                else if(point==1){if(go(mc,9459.5,-2267.5))point++;}
                else if(photo(mc,write,walk.face(mc,9456.5,67.4,-2268.5)&&age>40))next(Phase.TURN);
            }
            case TURN -> {
                if(go(mc,9456.5,-2267.5)){z=BASE+2;next(Phase.HILL);}
            }
            case HILL -> {
                if(go(mc,centre(z)+.5,z+.5)){
                    if(z==FORK)next(Phase.FORK);
                    else z=min(z+3,FORK);
                }
            }
            case FORK -> {
                if(photo(mc,write,high&&age>18&&walk.face(mc,9365.5,96,-2186.5)))next(Phase.CLIMB);
            }
            case CLIMB -> {if(road(mc,lower))next(Phase.DESK);}
            case DESK -> {if(go(mc,9348.5,-2215.5))next(Phase.CLICK);}
            case CLICK -> {
                if(photo(mc,write,age>16&&seen&&prompt==1&&aim(mc))){
                    use(mc);next(Phase.REPEAT);
                }
            }
            case REPEAT -> {
                if(sent==1&&age>10&&aim(mc)){use(mc);next(Phase.WEST);}
            }
            case WEST -> {
                if(point==0){if(go(mc,9345.5,-2216.5))point++;}
                else if(photo(mc,write,convoy(mc,44)&&repeat==1)){
                    check(frame<142,"missed arrival");next(Phase.BELOW);
                }
            }
            case BELOW -> {
                if(photo(mc,write,convoy(mc,149))){
                    check(frame<240,"missed approach");next(Phase.OTHER);
                }
            }
            case OTHER -> {if(go(mc,9358.5,-2216.5))next(Phase.EAST);}
            case EAST -> {
                if(photo(mc,write,convoy(mc,373))){
                    check(frame<495,"missed departure");next(Phase.CLEAR);
                }
            }
            case CLEAR -> {
                if(photo(mc,write,convoy(mc,ShoalRun.LAST)&&cleared==1))next(Phase.BACK);
            }
            case BACK -> {if(go(mc,9351.5,-2216.5))next(Phase.ROAD);}
            case ROAD -> {if(road(mc,upper))next(Phase.GATE);}
            case GATE -> {
                if(photo(mc,write,age>12&&walk.face(mc,9514.5,129,-2635.5)))next(Phase.INSIDE);
            }
            case INSIDE -> {
                if(point==0){if(go(mc,9514.5,-2645.5))point++;}
                else if(photo(mc,write,inside&&walk.face(mc,9514.5,124,-2682.5)))return true;
            }
        }
        return false;
    }
}
