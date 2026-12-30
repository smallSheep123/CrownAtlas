package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** The player walks past, leaves the area, then waits beside the wetland.
 * Neither animal, weather nor timetable is modified by this observer. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePack {
    private static volatile AtlasSmokePack active;
    private static final String[] VIEWS={"pass","behind","away","bank","file"};
    private final ServerLevel level;
    private final UUID person,hand,animal;
    private volatile int row,h=-1,m=-1,shots;
    private volatile boolean ready;
    private volatile String fault;
    private Vec3 lastH,lastM,feet,retire;
    private int ticks,firstH,firstM,crossed,span,paired,still;
    private boolean unloaded,started,passed;
    private double walked,carried,peak,gap=20,error;
    private CompoundTag record;
    private CompletableFuture<Boolean> photo;

    private AtlasSmokePack(ServerPlayer p){
        level=p.serverLevel();person=p.getUUID();
        hand=Wayfarer.stableId(level,PackRoad.GUIDE);animal=Wayfarer.stableId(level,PackRoad.BEAST);
    }
    static boolean matches(View v){return v.name().startsWith("sky_pack_");}
    static void begin(ServerPlayer p,Mark at){
        int row=at.view().name().endsWith("_pass")?1:at.view().name().endsWith("_away")?2:3;
        var s=row==1?new AtlasSmokePack(p):active;
        check(s!=null&&s.level==p.serverLevel()&&s.row==1-row,"invalid pack route");
        s.feet=at.position();s.lastH=s.lastM=null;s.ready=false;
        s.ticks=0;s.still=0;s.h=s.m=-1;s.row=row;active=s;
    }
    @SubscribeEvent
    public static void stop(net.minecraftforge.event.server.ServerStoppedEvent event){
        if(active!=null&&event.getServer()==active.level.getServer())active=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent event){
        var s=active;
        if(s==null||s.row<=0||s.level.getServer()!=event.getServer()||s.fault!=null||event.phase!=TickEvent.Phase.END)return;
        try{s.observe(event.getServer().getPlayerList().getPlayer(s.person));}
        catch(RuntimeException e){s.fault=e.toString();}
    }
    private CompoundTag saved(){
        PackTrain data=level.getDataStorage().get(t->{throw new IllegalStateException("missing pack");},PackTrain.KEY);
        return data.save(new CompoundTag());
    }
    private void observe(ServerPlayer p){
        check(++ticks<2200,"pack timeout "+row+" player="+feet+" hand="+lastH+" animal="+lastM+" shots="+shots);
        check(p!=null&&p.isAlive()&&!p.isInWaterOrBubble()&&!p.getAbilities().flying&&level.getForcedChunks().isEmpty(),"unsafe player");
        double step=feet.subtract(p.position()).horizontalDistance();
        check(step<1.1&&abs(feet.y-p.getY())<.75,"observer jump "+feet+" -> "+p.position());
        walked+=step;feet=p.position();
        var a=(Wayfarer)level.getEntity(hand);var b=(PackMule)level.getEntity(animal);
        if(ticks%20==3){
            int n=0;
            for(var e:level.getAllEntities()){
                if(e instanceof PackMule){check(e==b,"second mule");n++;}
                if(e instanceof Wayfarer w&&PackRoad.GUIDE.equals(w.identity())){check(a==w,"second handler");n++;}
            }
            check(n==0||n==2,"separated pair");
        }
        if(row==2){
            if(ticks>3)check(a==null&&b==null,"late retirement");
            if(ticks==10)record=saved();
            if(ticks%10==0&&level.getChunkSource().getChunkNow(((int)retire.x)>>4,((int)retire.z)>>4)==null)
                unloaded=true;
            if(unloaded&&ticks>=183){
                check(record.equals(saved()),"dormant clock still ticking");
                ready=true;
            }
            return;
        }
        if(a==null||b==null){check(a==null&&b==null&&h<0,"pair disappeared");return;}
        if(h<0){
            h=a.getId();m=b.getId();
            if(row==1){
                firstH=h;firstM=m;check(a.getX()<359,"missed road meeting "+a.position());
            }else{
                long elapsed=level.getGameTime()-record.getLong("time");
                var c=PackRoad.Clock.read(record);c.dormant(elapsed);
                var want=c.now();
                error=max(hypot(a.getX()-want.guide().x(),a.getZ()-want.guide().z()),
                        hypot(b.getX()-want.mule().x(),b.getZ()-want.mule().z()));
                check(h!=firstH&&m!=firstM&&elapsed>100&&error<.18,"bad pack resume "+error);
                log("PACK_BACK elapsed="+elapsed+" hand="+a.position()+" mule="+b.position()+" error="+error);
            }
        }
        check(h==a.getId()&&m==b.getId()&&b.handler()==h&&a.isAlive()&&b.isAlive()&&
                b.grain()&&!b.isVehicle()&&!b.hasChest()&&!b.isLeashed()&&!b.isSaddleable()&&!b.shouldBeSaved()&&
                !a.noPhysics&&!b.noPhysics&&!a.isInWaterOrBubble()&&!b.isInWaterOrBubble(),"invalid pair");
        check(!p.getBoundingBox().intersects(a.getBoundingBox())&&!p.getBoundingBox().intersects(b.getBoundingBox())&&
                !a.getBoundingBox().intersects(b.getBoundingBox()),"player or pack overlap "+feet+" mule="+b.position());
        for(var mob:new net.minecraft.world.entity.Mob[]{a,b})
            check(!level.getBlockCollisions(mob,mob.getBoundingBox().deflate(.012)).iterator().hasNext(),"pack clipped "+mob.position());
        double d=a.position().subtract(b.position()).horizontalDistance();
        gap=min(gap,d);check(d>2.14&&d<3.23,"pulled through turn "+d);
        if(lastH!=null){
            var g=a.position().subtract(lastH);var r=b.position().subtract(lastM);
            peak=max(peak,max(g.horizontalDistance(),r.horizontalDistance()));
            check(peak<.19&&abs(g.y)<.62&&abs(r.y)<.62,"skipped foot "+a.position()+" mule="+b.position());
            carried+=r.horizontalDistance();
        }
        lastH=a.position();lastM=b.position();
        if(row==1){
            if(abs(p.getX()-b.getX())<.6)crossed++;
            if(crossed>0&&b.getX()>p.getX()+5&&walked>14)ready=true;
        }else if(b.getX()>428){
            check(PackRoad.Clock.read(saved()).side()==0,"left wetland file");
            if(a.onGround()&&b.onGround())span++;
            if(b.getX()>449&&span>118&&feet.x>442)ready=true;
        }
        if(ticks%110==1)log("PACK_WALK scene="+row+" t="+ticks+" hand="+lastH+" mule="+lastM+
                " player="+feet+" metres="+carried+" side="+PackRoad.Clock.read(saved()).side()+
                " shots="+shots+" crossed="+crossed+" span="+span+" "+PackTrain.budget(level));
    }
    static boolean drive(Minecraft mc){
        var s=active;
        if(s==null||mc.player==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null)return false;
        check(s.fault==null,s.fault);
        return s.client(mc);
    }
    private boolean client(Minecraft mc){
        mc.options.hideGui=true;mc.options.keyUp.setDown(false);
        if(photo!=null&&photo.isDone()){
            check(photo.join(),"missing pack picture");shots++;still=0;photo=null;
        }
        if(ready&&photo==null&&shots==(row==1?2:row==2?3:5))return true;
        if(row==2){if(ready&&photo==null&&shots==2)take(mc);return false;}
        if(!(mc.level.getEntity(h) instanceof Wayfarer a)||!(mc.level.getEntity(m) instanceof PackMule b)||b.handler()!=h)return false;
        var p=mc.player;paired++;
        check(hand.equals(a.getUUID())&&animal.equals(b.getUUID())&&!p.getBoundingBox().intersects(b.getBoundingBox()),"client pair");
        boolean walk=false;
        if(row==1){
            if(a.getX()>362)started=true;
            if(b.getX()>p.getX()+5.55)passed=true;
            walk=started&&!passed;
        }else if(b.getX()-p.getX()>4.25)walk=true;
        var target=a.position().lerp(b.position(),.54);
        if(walk)target=row==1?p.position().add(-4,0,-.87):b.position();
        var diff=target.subtract(p.position());
        float yaw=(float)toDegrees(atan2(-diff.x,diff.z));
        float face=Mth.approachDegrees(p.getYRot(),yaw,18);
        p.setYRot(face);p.setYHeadRot(face);
        p.setXRot((float)toDegrees(atan2(.56+p.getY()-target.y,max(2,diff.horizontalDistance()))));
        boolean looking=abs(Mth.wrapDegrees(face-yaw))<4;
        if(walk&&looking)mc.options.keyUp.setDown(true);
        boolean frame=switch(shots){
            case 0 -> p.getX()-a.getX()<6.7&&p.getX()>a.getX()+2;
            case 1 -> passed;
            case 3 -> b.getX()>405&&b.getX()<411;
            case 4 -> b.getX()>436;
            default -> false;
        };
        still=frame&&looking&&p.hasLineOfSight(a)&&p.hasLineOfSight(b)?still+1:0;
        if(photo==null&&still==4)take(mc);
        return false;
    }
    private void take(Minecraft mc){
        var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
        var file=dir.resolve("atlas-pack_"+VIEWS[shots]+".png");
        check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"unsafe pack photo");
        var task=new CompletableFuture<Boolean>();photo=task;
        Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                result->task.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
    }
    static int arrive(ServerPlayer p){
        var s=active;check(s!=null&&s.ready&&s.fault==null&&p.getUUID().equals(s.person),"missing pack scene");
        int row=s.row;
        if(row==1)s.retire=s.lastH;
        var budget=PackTrain.budget(s.level);
        if(row==3){
            check(s.paired>=300&&s.unloaded&&s.crossed>0&&s.span>118&&s.carried>74&&s.walked>42&&
                    budget.visits()==2&&budget.retired()==1&&budget.queries()<500,"short pack survey "+budget);
            active=null;
        }
        log("PACK_END row="+row+" metres="+s.carried+" walked="+s.walked+" minLead="+s.gap+
                " peak="+s.peak+" forced=0 unloaded="+s.unloaded+" shots="+s.shots+" "+budget);
        s.row=-row;return row==2?1:2;
    }
}
