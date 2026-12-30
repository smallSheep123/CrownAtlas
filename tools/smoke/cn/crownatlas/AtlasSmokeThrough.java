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
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Observe the road ledger, never give it a position or advance its clock.
 * A fresh world allows time to watch the bag approach the smith from the west.
 * Only the standard camera marks move the observer between the three scenes. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeThrough {
    private static volatile AtlasSmokeThrough current;
    private static final String[] SHOTS={"inbound","letters","east","away","return"};
    private final ServerLevel level;
    private final UUID mail,player;
    private volatile int row,body=-1,shots,ticks;
    private volatile String failure;
    private volatile boolean ready;
    private int prior=-1,worked,stuck,under,visible;
    private Vec3 actor,feet,old;
    private double walk,metres,peak,error;
    private CompoundTag forecast;
    private boolean offStreet,departed,unloaded;
    private CompletableFuture<Boolean> photo;
    private int focus;

    static boolean matches(View v){
        return switch(v.name()){
            case "sky_mail_street","sky_mail_away","sky_mail_return" -> true;
            default -> false;
        };
    }
    private AtlasSmokeThrough(ServerPlayer p){
        player=p.getUUID();level=p.serverLevel();mail=Wayfarer.stableId(level,ThroughWay.ID);
    }
    static void begin(ServerPlayer p,Mark at){
        var name=at.view().name();
        int next=name.endsWith("_street")?1:name.endsWith("_away")?2:3;
        var s=next==1?new AtlasSmokeThrough(p):current;
        check(s!=null&&s.player.equals(p.getUUID())&&s.level==p.serverLevel()&&s.row==1-next,"wrong mail sequence");
        s.actor=null;s.feet=at.position();s.ticks=0;s.stuck=0;s.ready=false;s.body=-1;
        s.row=next;current=s;
    }
    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent e){
        var s=current;
        if(s!=null&&s.level.getServer()==e.getServer())current=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void end(TickEvent.ServerTickEvent e){
        var s=current;
        if(s==null||s.row<=0||s.failure!=null||e.phase!=TickEvent.Phase.END||s.level.getServer()!=e.getServer())return;
        try{s.sample(e.getServer().getPlayerList().getPlayer(s.player));}
        catch(RuntimeException err){s.failure=err.toString();}
    }
    private CompoundTag record(){
        RoadFolk g=level.getDataStorage().get(t->{throw new IllegalStateException("missing road ledger");},
                "crownatlas_road_folk_v1");
        return g.save(new CompoundTag()).getCompound(ThroughWay.ID);
    }
    private void sample(ServerPlayer p){
        check(++ticks<(row==1?3300:1150),"mail timeout row="+row+" actor="+actor+" player="+feet+" photos="+shots);
        check(p!=null&&p.isAlive()&&!p.isInWaterOrBubble()&&!p.getAbilities().flying&&
                p.serverLevel()==level&&level.getForcedChunks().isEmpty(),"player or ticket");
        double moved=feet.subtract(p.position()).horizontalDistance();
        check(moved<1.1&&abs(feet.y-p.getY())<.62,"camera jumped "+feet+" -> "+p.position());
        feet=p.position();
        if(row==1)walk+=moved;
        if(ticks%17==1){
            int copies=0;
            for(var e:level.getAllEntities())if(e instanceof Wayfarer a&&a.identity().equals(ThroughWay.ID)){
                check(a.getUUID().equals(mail)&&a==level.getEntity(mail),"duplicate messenger");
                copies++;
            }
            check(copies<=1,"double mail bag");
        }
        var entity=level.getEntity(mail);
        if(row==2){
            if(ticks>3)check(entity==null,"courier never retired");
            if(ticks==10)forecast=record();
            if(ticks%20==0&&level.getChunkSource().getChunkNow(((int)old.x)>>4,((int)old.z)>>4)==null)
                unloaded=true;
            if(unloaded&&ticks>=185){
                check(record().equals(forecast),"walked dormant entity");
                ready=true;
            }
            return;
        }
        if(entity==null){
            check(body<0,"messenger vanished "+actor);
            return;
        }
        var w=(Wayfarer)entity;
        check(w.role()==Wayfarer.Role.COURIER&&w.isAlive()&&w.identity().equals(ThroughWay.ID)&&
                !w.isPassenger()&&!w.noPhysics&&!w.isInWaterOrBubble()&&
                !level.getBlockCollisions(w,w.getBoundingBox().deflate(.02)).iterator().hasNext(),"invalid mail body "+w.position());
        if(body<0){
            body=w.getId();
            if(row==1){
                check(w.getX()<741,"missed start "+w.position());
                prior=body;
            }else{
                long elapsed=level.getGameTime()-forecast.getLong("time");
                var want=ThroughWay.road().locate(forecast.getDouble("phase")+elapsed*ThroughWay.RATE);
                error=hypot(want.x()-w.getX(),want.z()-w.getZ());
                check(unloaded&&elapsed>100&&body!=prior&&error<.2&&w.getX()>old.x+10,"wrong resume "+w.position()+" delta="+error);
                log("POST_RESUME elapsed="+elapsed+" old="+old+" now="+w.position()+" error="+error+" uuid="+mail);
            }
        }
        check(w.getId()==body,"changed courier during a shot");
        var pos=w.position();
        if(actor!=null){
            double d=pos.subtract(actor).horizontalDistance();
            check(d<.22&&abs(pos.y-actor.y)<.62,"messenger jump "+actor+" -> "+pos);
            peak=max(peak,d);metres+=d;
            stuck=d<.004&&w.activity()==Wayfarer.Activity.WALK?stuck+1:0;
            check(stuck<50,"walking in place "+pos);
        }
        actor=pos;
        if(ticks%184==1)log("POST_WALK row="+row+" t="+ticks+" at="+actor+" activity="+w.activity()+
                " viewer="+feet+" seen="+shots+" work="+worked+" metres="+metres);
        if(row==1){
            if(pos.z<34&&abs(pos.x-780.5)<1)offStreet=true;
            if(w.activity()==Wayfarer.Activity.WORK&&w.distanceToSqr(780.5,70,30.5)<.3){
                check(w.getMainHandItem().is(Items.PAPER)&&w.onGround(),"no papers");
                if(!level.canSeeSky(w.blockPosition().above()))under++;
                worked++;
            }
            if(worked>=163&&pos.x>816&&w.getMainHandItem().is(Items.LEATHER))departed=true;
            if(departed&&pos.x>839&&feet.x>=831&&walk>=79&&metres>104&&under>=145)ready=true;
        }else if(abs(pos.x-feet.x)<14&&p.hasLineOfSight(w)&&w.activity()==Wayfarer.Activity.WALK&&++visible>=22)
            ready=true;
    }
    static boolean drive(Minecraft mc){
        var s=current;
        if(s==null||mc.player==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null)return false;
        check(s.failure==null,s.failure);
        return s.client(mc);
    }
    private boolean client(Minecraft mc){
        mc.options.hideGui=true;
        mc.options.keyUp.setDown(false);
        if(photo!=null&&photo.isDone()){
            check(photo.join(),"missing road photo");photo=null;shots++;focus=0;
        }
        if(ready&&photo==null&&shots==(row==1?3:row==2?4:5))return true;
        if(row==2){
            if(ready&&shots==3&&photo==null)take(mc);
            return false;
        }
        if(!(mc.level.getEntity(body) instanceof Wayfarer w)||!w.getUUID().equals(mail))return false;
        var p=mc.player;
        boolean frame=switch(shots){
            case 0 -> w.getX()>738&&w.getX()<747;
            case 1 -> w.getMainHandItem().is(Items.PAPER)&&w.getZ()<31;
            case 2 -> w.getX()>815;
            case 4 -> abs(w.getX()-p.getX())<10&&w.activity()==Wayfarer.Activity.WALK;
            default -> false;
        };
        Vec3 aim=w.position();
        boolean follow=false;
        if(row==1&&!frame&&photo==null){
            if(w.getX()>=778&&w.getX()<=784){
                var stand=new Vec3(777.1,p.getY(),35.0);
                if(stand.distanceToSqr(p.position())>.35){aim=stand;follow=true;}
            }else if(w.getX()-p.getX()>5){
                aim=new Vec3(w.getX(),p.getY(),39.38);follow=true;
            }
        }
        var d=aim.subtract(p.position());
        float yaw=(float)toDegrees(atan2(-d.x,d.z));
        float face=Mth.approachDegrees(p.getYRot(),yaw,16);
        p.setYRot(face);p.setYHeadRot(face);
        p.setXRot((float)toDegrees(atan2(.52+p.getY()-aim.y,max(2,d.horizontalDistance()))));
        if(follow&&abs(Mth.wrapDegrees(face-yaw))<4)mc.options.keyUp.setDown(true);
        boolean framed=frame&&p.onGround()&&p.hasLineOfSight(w)&&abs(Mth.wrapDegrees(face-yaw))<4;
        focus=framed?focus+1:0;
        if(photo==null&&focus==(shots==1?62:6))take(mc);
        return false;
    }
    private void take(Minecraft mc){
        var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
        var file=dir.resolve("atlas-post_"+SHOTS[shots]+".png");
        check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"unsafe road photo");
        var task=new CompletableFuture<Boolean>();
        photo=task;
        Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                result->task.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
    }
    static int arrive(ServerPlayer p){
        var s=current;
        check(s!=null&&s.ready&&s.failure==null&&s.player.equals(p.getUUID()),"mail evidence");
        int row=s.row;
        if(row==1){
            check(s.offStreet&&s.departed&&s.under>=145&&s.worked>=163&&s.walk>=79&&s.metres>104,"missed smith or gate");
            s.old=s.actor;
        }
        log("POST_END scene="+row+" photos="+s.shots+" metres="+s.metres+" player="+s.walk+" peak="+s.peak+
                " papers="+s.worked+" covered="+s.under+" unloaded="+s.unloaded+" error="+s.error+" forced=0");
        s.row=-row;
        if(row==3)current=null;
        return row==1?3:1;
    }
}
