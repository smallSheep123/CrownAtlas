package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** The only fixture is the starting clock. No post-admission edits to
 * feet, routes, cargo, work or wallets. The clearing case changes rain. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePackBay {
    private static volatile AtlasSmokePackBay active;
    private final ServerLevel level;
    private final UUID player;
    private final Vec3 origin;
    private final String id;
    private final boolean home,dry,blocked,clears;
    private final int sign;
    private volatile RuntimeException failure;
    private volatile int h=-1,m=-1,shots;
    private volatile boolean done;
    private Vec3 hand,hoof;
    private int ticks,held,worked,visits,stuck,aim;
    private boolean outside,entered,wasHeld;
    private double peak,closest=100;
    private CompletableFuture<Boolean> writing;

    static boolean matches(View v){return v.name().contains("_bayroad_");}
    static void begin(ServerPlayer p,Mark at){active=new AtlasSmokePackBay(p,at);}
    static void clock(ServerPlayer p,double x,boolean east){
        var level=p.serverLevel();var budget=PackTrain.budget(level);
        check(level.getServer().getWorldData().getLevelName().startsWith("AtlasQA-")&&level.players().size()==1&&
                (budget==null||!budget.present()&&budget.visits()==0)&&
                level.getEntity(Wayfarer.stableId(level,PackRoad.GUIDE))==null&&
                level.getEntity(Wayfarer.stableId(level,PackRoad.BEAST))==null,"requires fresh QA world");
        var c=new PackRoad.Clock();
        c.phase=east?PackRoad.REST:PackRoad.back()+PackRoad.REST;
        while((c.now().guide().x()-x)*(east?1:-1)<0)check(++c.phase<PackRoad.period(),"missing lane");
        try{
            var ctor=PackTrain.class.getDeclaredConstructor(CompoundTag.class);
            ctor.setAccessible(true);
            level.getDataStorage().set(PackTrain.KEY,ctor.newInstance(c.write(level.getGameTime())));
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
        log("BAY_CLOCK x="+x+" east="+east+" phase="+c.phase);
    }
    private AtlasSmokePackBay(ServerPlayer p,Mark at){
        level=p.serverLevel();player=p.getUUID();origin=at.position();id=at.view().name();
        home=id.endsWith("_home");dry=id.startsWith("sky_");blocked=id.endsWith("_block");clears=id.endsWith("_clear");
        sign=home?-1:1;
        clock(p,home?166:103,!home);
    }
    @SubscribeEvent public static void reset(net.minecraftforge.event.server.ServerStoppedEvent e){
        if(active!=null&&active.level.getServer()==e.getServer())active=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void tick(TickEvent.ServerTickEvent e){
        var s=active;
        if(s==null||s.failure!=null||s.done||s.level.getServer()!=e.getServer()||e.phase!=TickEvent.Phase.END)return;
        try{s.sample(e.getServer().getPlayerList().getPlayer(s.player));}
        catch(RuntimeException bad){s.failure=bad;}
    }
    private void sample(ServerPlayer p){
        check(++ticks<1450&&p!=null&&p.isAlive()&&!p.getAbilities().flying&&!p.isInWaterOrBubble()&&
                p.position().distanceToSqr(origin)<.04&&level.getForcedChunks().isEmpty(),
                "bay timeout or displaced camera "+id+" at "+hand+" / "+hoof+" photos="+shots);
        var train=PackTrain.present(level);
        if(train==null){check(h==-1&&ticks<190,"pair retired");return;}
        var a=train.actor();var b=(PackMule)level.getEntity(Wayfarer.stableId(level,PackRoad.BEAST));
        if(h==-1){h=a.getId();m=b.getId();}
        check(a.getId()==h&&b.getId()==m&&b.handler()==h&&b.grain()!=home&&p.distanceToSqr(b)>1&&
                !a.noPhysics&&!b.noPhysics&&!a.isInWaterOrBubble()&&!b.isInWaterOrBubble()&&
                !a.getBoundingBox().intersects(b.getBoundingBox())&&
                !level.getBlockCollisions(a,a.getBoundingBox().deflate(.015)).iterator().hasNext()&&
                !level.getBlockCollisions(b,b.getBoundingBox().deflate(.015)).iterator().hasNext(),"body or load changed");
        var u=a.position();var v=b.position();
        boolean heldNow=train.atShelter();
        if(hand!=null){
            var da=hand.subtract(u);var db=hoof.subtract(v);
            peak=max(peak,max(da.horizontalDistance(),db.horizontalDistance()));
            closest=min(closest,max(abs(u.x-v.x),abs(u.z-v.z)));
            check(peak<.18&&abs(da.y)<.62&&abs(db.y)<.62&&closest>1.03,"step "+u+" / "+v);
            if(heldNow)check(db.length()<.011,"sliding mule");
            stuck=!heldNow&&db.horizontalDistance()<.002?stuck+1:0;
            check(stuck<55,"stopped outside shelter "+hand+" / "+hoof);
        }
        hand=u;hoof=v;
        double ahead=(u.x-PackHalt.X)*sign;
        if(ticks%100==1)log("BAY_STEP "+id+" at="+u+" hoof="+v+" held="+held+" rain="+level.getRainLevel(1)+" shots="+shots);
        if(ahead< -12&&level.isRainingAt(a.blockPosition().above()))outside=true;
        if(train.offRoad()&&!entered){
            entered=true;
            check(!dry&&!blocked&&outside,"unwanted detour");
            log("BAY_ENTRY at="+hand+" load="+b.grain()+" wet="+outside);
        }
        if(ahead> -2&&!dry&&!blocked)check(entered,"failed to leave cartway "+id+" "+u);
        if(heldNow){
            if(!wasHeld)visits++;
            held++;
            check(!train.moving()&&!level.canSeeSky(a.blockPosition().above())&&
                    !level.canSeeSky(b.blockPosition().above())&&level.getBlockState(new BlockPos(134,86,-3)).is(Blocks.LANTERN),
                    "uncovered halt");
            if(a.activity()==Wayfarer.Activity.WORK){
                check(a.distanceToSqr(b)<2&&b.grain()!=home,"no contact with bag");worked++;
            }
            if(held==65&&clears)level.setWeatherParameters(100000,0,false,false);
        }
        if(wasHeld&&!heldNow&&clears)check(!level.isRaining(),"left before break in rain");
        wasHeld=heldNow;
        if((v.x-PackHalt.X)*sign>17){
            var book=VoyageBook.get(level);
            check(!train.offRoad()&&abs(v.z-.5)<.1&&abs(u.z-.5)<.1&&book.coins(player)==6&&
                    !book.packWork.mayCall(player)&&outside!=dry,"did not rejoin cleanly");
            check(dry||blocked?visits==0&&held==0:visits==1&&worked>70&&held>=140&&held<=(clears?220:280),"halt duration "+held);
            done=true;
        }
    }
    static boolean drive(Minecraft mc){
        var s=active;
        if(s==null)return false;
        if(s.failure!=null)throw s.failure;
        if(mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null)return false;
        return s.look(mc);
    }
    private boolean look(Minecraft mc){
        if(writing!=null&&writing.isDone()){check(writing.join(),"missing photo");shots++;aim=0;writing=null;}
        if(done&&writing==null){check(shots==(dry||blocked?3:4),"missing views "+shots);return true;}
        if(!(mc.level.getEntity(h) instanceof Wayfarer a)||!(mc.level.getEntity(m) instanceof PackMule b))return false;
        mc.options.hideGui=true;
        var p=mc.player;var d=a.position().lerp(b.position(),.5).add(0,.99,0).subtract(p.getEyePosition());
        float yaw=(float)toDegrees(atan2(-d.x,d.z));
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,18));p.setYHeadRot(p.getYRot());
        p.setXRot((float)toDegrees(atan2(-d.y,d.horizontalDistance())));
        double u=(a.getX()-PackHalt.X)*sign,v=(b.getX()-PackHalt.X)*sign;
        boolean frame=switch(shots){
            case 0->u>=-17&&u<=-13;
            case 1->dry||blocked?u>=-.2&&u<=3:u>=-8.6&&u<=-5.7;
            case 2->dry||blocked?v>=10&&v<=16:a.activity()==Wayfarer.Activity.WORK&&b.isEating();
            case 3->!dry&&!blocked&&v>=10&&v<=16;
            default->false;
        };
        aim=frame&&abs(Mth.wrapDegrees(yaw-p.getYRot()))<3&&p.hasLineOfSight(a)&&p.hasLineOfSight(b)?aim+1:0;
        if(writing==null&&aim==5)writing=AtlasSmokePackTurn.capture(mc,id+"_"+(shots+1));
        return false;
    }
    static int arrive(ServerPlayer p){
        var s=active;active=null;
        check(s.failure==null&&s.done&&s.player.equals(p.getUUID())&&PackTrain.budget(s.level).visits()==1,"failed bay verification");
        log("BAY_OK "+s.id+" t="+s.ticks+" work="+s.worked+" held="+s.held+" visits="+s.visits+
                " peak="+s.peak+" gap="+s.closest+" shots="+s.shots+" "+PackTrain.budget(s.level));
        return s.shots;
    }
}
