package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Wait for the real westbound apothecary. The test controls only a player
 * at the lookout and, once the flowers have been sorted, server weather. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRidgeHerb {
    private static volatile AtlasSmokeRidgeHerb active;
    private final MinecraftServer host;
    private final UUID player,actor,resident;
    private volatile int body=-1;
    private volatile String fault;
    private volatile boolean complete,settled;
    private volatile long time;
    private Vec3 last;
    private double metres,gap=999,peak;
    private int work,under,stepUp,stepDown,shared;
    private boolean fork,leaving;
    private int photos,focus;
    private CompletableFuture<Boolean> photo;

    static boolean matches(View v){return v.name().equals("rain_ridge_herb");}
    private AtlasSmokeRidgeHerb(Minecraft mc){
        host=mc.getSingleplayerServer();
        player=mc.player.getUUID();
        actor=Wayfarer.stableId(host.overworld(),"herbs/2");
        resident=Wayfarer.stableId(host.overworld(),"ridge_traveller");
    }
    static boolean drive(Minecraft mc,Mark mark){
        if(mc.player==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null||mc.isPaused())return false;
        if(active==null){
            if(!mc.player.onGround()||mc.player.position().distanceToSqr(mark.position())>.04)return false;
            active=new AtlasSmokeRidgeHerb(mc);
        }
        return active.look(mc);
    }
    private boolean look(Minecraft mc){
        check(fault==null,fault);
        mc.options.hideGui=true;
        var p=mc.player;
        if(time<180)return false;
        if(!settled){
            p.setYRot(90);p.setYHeadRot(90);
            boolean west=p.getX()>1592.88;
            mc.options.keyUp.setDown(west);
            settled=!west;
            check(time<550,"blocked bench "+p.position());
            return false;
        }
        if(photo!=null&&photo.isDone()){
            check(photo.join(),"missing hillside picture");
            photos++;
            photo=null;
        }
        if(complete)return true;
        if(!(mc.level.getEntity(body) instanceof Wayfarer w)||!actor.equals(w.getUUID())||w.getZ()<52)return false;
        var d=w.position().add(0,1.24,0).subtract(p.getEyePosition());
        p.setYRot((float)toDegrees(atan2(-d.x,d.z)));
        p.setYHeadRot(p.getYRot());
        p.setXRot((float)-toDegrees(atan2(d.y,d.horizontalDistance())));
        if(photo!=null||photos==3)return false;
        boolean scene=switch(photos){
            case 0 -> w.getZ()>=59.2&&w.getZ()<62.75&&w.getMainHandItem().is(Items.STICK);
            case 1 -> w.activity()==Wayfarer.Activity.WORK&&w.getMainHandItem().is(Items.CORNFLOWER);
            default -> w.activity()==Wayfarer.Activity.SHELTER&&w.getMainHandItem().isEmpty();
        };
        focus=scene?focus+1:0;
        if(focus==(photos==0?4:15)){
            String suffix=switch(photos){case 0 -> "climb";case 1 -> "sort";default -> "rain";};
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=dir.resolve("atlas-ridge_herb_"+suffix+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"unsafe hillside photo");
            var task=new CompletableFuture<Boolean>();
            photo=task;
            focus=0;
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    result->task.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        return false;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent event){
        var a=active;
        if(a==null||event.phase!=TickEvent.Phase.END||event.getServer()!=a.host||a.fault!=null||a.complete)return;
        try{a.observe(a.host.getPlayerList().getPlayer(a.player));}
        catch(RuntimeException failure){a.fault=failure.toString();}
    }
    private void observe(ServerPlayer p){
        check(p!=null&&p.isAlive()&&!p.getAbilities().flying&&!p.isInWaterOrBubble(),"unsafe observer");
        var level=p.serverLevel();
        time=level.getGameTime();
        check(time<6600&&level.getForcedChunks().isEmpty(),"unexpected timeout or chunks "+time);
        if(!(level.getEntity(actor) instanceof Wayfarer w)){
            check(body<0&&time<3500,"lost apothecary t="+time);
            return;
        }
        if(body<0){
            body=w.getId();
            check(w.getX()>1608&&w.getZ()<57,"missed the road "+w.position());
            log("HERB_APPROACH t="+time+" body="+body+" at="+w.position()+" eye="+p.position());
        }
        check(w.getId()==body&&w.isAlive()&&!w.isInWaterOrBubble(),"changed hillside traveller");
        if(last!=null){
            double stride=w.position().subtract(last).horizontalDistance();
            peak=max(peak,stride);
            check(stride<.45&&abs(w.getY()-last.y)<.65,"jumped from "+last+" to "+w.position());
            if(fork)metres+=stride;
        }
        last=w.position();
        if(time%20==0){
            int copies=0;
            for(var e:level.getAllEntities())if(e instanceof Wayfarer f&&f.identity().equals("herbs/2"))copies++;
            check(copies==1,"duplicate herb seller");
        }
        if(level.getEntity(resident) instanceof Wayfarer local){
            gap=min(gap,w.distanceTo(local));
            check(!local.getBoundingBox().intersects(w.getBoundingBox()),"overlapping visitors");
            if(w.getZ()>63)shared++;
        }
        if(!fork&&w.getX()<1596&&w.getZ()<39){
            fork=true;
            check(level.isRaining(),"dry fork");
            log("HERB_FORK t="+time+" pos="+last);
        }
        if(!fork)return;
        if(w.getZ()>44&&w.getZ()<60){
            check(abs(w.getX()-1593.5)<.6&&w.getMainHandItem().is(Items.STICK),"off trail "+last);
            if(leaving)stepDown++;else stepUp++;
        }
        if(w.getZ()>65&&(w.activity()==Wayfarer.Activity.WORK||w.activity()==Wayfarer.Activity.SHELTER)){
            check(level.getBlockState(w.blockPosition()).is(Blocks.RED_CARPET)&&
                    !level.canSeeSky(w.blockPosition().above()),"missed covered runner "+last);
            if(w.activity()==Wayfarer.Activity.WORK){
                check(w.getMainHandItem().is(Items.CORNFLOWER),"missing herbs");
                work++;
            }else{
                check(w.getMainHandItem().isEmpty(),"unexpected prop");
                under++;
                if(under==44){
                    check(level.isRaining()&&work>45,"weather or work missing");
                    level.setWeatherParameters(1_000_000,0,false,false);
                    leaving=true;
                    log("HERB_CLEAR t="+time+" pos="+last+" sorted="+work);
                }
            }
        }
        if(w.getX()<1586){
            check(leaving&&!level.isRaining()&&stepDown>=90&&stepUp>=90&&metres>61,"missed walk "+last);
            complete=true;
        }
    }
    static int arrive(ServerPlayer p){
        var a=active;
        check(a!=null&&a.complete&&a.fault==null&&p.getUUID().equals(a.player),"missing hillside sample");
        check(a.shared>60&&a.photos==3&&a.photo==null,"missing resident or photos "+a.shared+"/"+a.photos);
        log("HERB_END t="+a.time+" body="+a.body+" up="+a.stepUp+" down="+a.stepDown+" work="+a.work+
                " shelter="+a.under+" shared="+a.shared+" gap="+a.gap+" metres="+a.metres+" stride="+a.peak);
        active=null;
        return 3;
    }
}
