package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Walk east into the westbound timetable. Do not turn around, edit the
 * schedule or change the game clock. Only the two fresh-world regression cases use this driver. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRoadFace {
    private static volatile AtlasSmokeRoadFace active;
    private final String name;
    private final MinecraftServer host;
    private final UUID walker,actor;
    private final boolean shortRange;
    private volatile String error;
    private volatile long now;
    private int id=-1,firstSeen=-1,visible,unavailable,probes,unseen,bodyTicks,walking;
    private double firstServer=Double.NaN,firstClient=Double.NaN,metres,minClient=Double.POSITIVE_INFINITY;
    private double maxStep;
    private Vec3 prior,person;
    private final Crossing server=new Crossing(),client=new Crossing();

    // The two horizontal axes must not both overlap while their heights
    // overlap. A diagonal centre distance alone cannot prove clearance.
    private static final class Crossing {
        double minGap=Double.POSITIVE_INFINITY,side=Double.POSITIVE_INFINITY,peak;
        double front=Double.NEGATIVE_INFINITY,rear=Double.POSITIVE_INFINITY;
        int passes;
        void sample(Entity player,Entity person){
            double dx=person.getX()-player.getX();
            front=max(front,dx);rear=min(rear,dx);
            var a=player.getBoundingBox();
            var b=person.getBoundingBox();
            if(a.maxY<=b.minY||b.maxY<=a.minY)return;
            double x=max(a.minX-b.maxX,b.minX-a.maxX);
            double z=max(a.minZ-b.maxZ,b.minZ-a.maxZ);
            minGap=min(minGap,max(x,z));
            double lateral=abs(person.getZ()-player.getZ());
            peak=max(peak,lateral);
            if(x<=0){
                side=min(side,lateral);
                passes++;
            }
        }
        void verify(String label){
            log("FRONT_CLEAR "+label+" before="+front+" after="+rear+" axisGap="+minGap+
                    " crossing="+side+" peak="+peak+" overlapXticks="+passes);
            check(front>40&&rear< -6&&passes>0&&minGap>=0&&side>=.60&&peak<1.70,
                    label+" failed clearance "+minGap+" side="+side+" peak="+peak);
        }
    }
    private CompletableFuture<Boolean> shot;
    private static final String ID="greenroad/1";

    private AtlasSmokeRoadFace(Minecraft mc,View v){
        name=v.name();shortRange=shortView(v);
        host=mc.getSingleplayerServer();
        walker=mc.player.getUUID();
        actor=Wayfarer.stableId(host.overworld(),ID);
    }
    static boolean matches(View v){return v.name().equals("sky_roadface")||shortView(v);}
    static boolean shortView(View v){return v.name().equals("sky_roadface_short");}
    static boolean drive(Minecraft mc,Mark m){
        if(mc.player==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null||mc.isPaused())return false;
        var p=mc.player;
        if(active==null){
            if(!p.onGround()||p.position().distanceToSqr(m.position())>.02)return false;
            active=new AtlasSmokeRoadFace(mc,m.view());
        }
        return active.forward(mc,m);
    }
    private boolean forward(Minecraft mc,Mark m){
        check(error==null,error);
        mc.options.hideGui=true;
        var p=mc.player;
        check(abs(p.getYRot()+90)<.3&&abs(p.getXRot()-2)<.3,"unexpected turn "+p.getYRot());
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&w.identity().equals(ID)){
            check(w.getUUID().equals(actor),"wrong client traveller");
            double dx=w.getX()-p.getX();
            if(firstSeen<0){
                firstSeen=w.getId();
                firstClient=dx;
                log("FRONT_CLIENT scene="+name+" t="+now+" body="+firstSeen+" dx="+dx);
            }
            check(w.getId()==firstSeen,"duplicate client body");
            client.sample(p,w);
            if(dx>1&&dx<=40)visible++;
            minClient=min(minClient,p.distanceTo(w));
        }
        if(now<540)return false;
        if(walking==0){
            check(now<560,"missed road window at "+now);
            log("FRONT_WALK scene="+name+" t="+now+" x="+p.getX());
        }
        mc.options.keyUp.setDown(++walking<=m.view().walk());
        if(shot==null&&p.getX()>=95){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=dir.resolve("atlas-"+name+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"unsafe road photo");
            var task=new CompletableFuture<Boolean>();
            shot=task;
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    result->task.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        if(walking<m.view().walk()+15)return false;
        check(shot!=null,"blocked east road "+p.position());
        if(!shot.isDone())return false;
        check(shot.join(),"missing east road photo");
        return true;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void end(TickEvent.ServerTickEvent e){
        var a=active;
        if(a==null||e.phase!=TickEvent.Phase.END||e.getServer()!=a.host||a.error!=null)return;
        try{a.observe(a.host.getPlayerList().getPlayer(a.walker));}
        catch(RuntimeException failure){a.error=failure.toString();}
    }
    private void observe(ServerPlayer p){
        check(p!=null&&p.isAlive()&&!p.isInWaterOrBubble()&&!p.getAbilities().flying,"unsafe test walker");
        var level=p.serverLevel();
        now=level.getGameTime();
        check(level.getForcedChunks().isEmpty(),"forced road chunks");
        if(prior!=null){
            double step=p.position().subtract(prior).horizontalDistance();
            metres+=step;
            maxStep=max(maxStep,step);
            check(step<1.4&&abs(p.getZ()-.5)<.45,"unsteady road walk "+p.position());
        }
        prior=p.position();
        if(now%20==0){
            int copies=0;
            for(var entity:level.getAllEntities())if(entity instanceof Wayfarer w&&w.identity().equals(ID))
                check(++copies==1&&actor.equals(w.getUUID()),"duplicate road traveller");
        }
        if(level.getEntity(actor) instanceof Wayfarer w){
            check(w.isAlive()&&!w.isInWaterOrBubble()&&w.identity().equals(ID),"unsafe traveller");
            if(id==-1){
                firstServer=w.getX()-p.getX();
                id=w.getId();
                log("FRONT_SERVER scene="+name+" t="+now+" dx="+firstServer+" body="+id+" view="+
                        host.getPlayerList().getViewDistance()+" sim="+host.getPlayerList().getSimulationDistance());
            }
            check(w.getId()==id&&w.distanceTo(p)<=100.15,"body changed or outside budget");
            server.sample(p,w);
            if(person!=null)check(w.position().distanceTo(person)<.75,"road actor jumped");
            person=w.position();
            bodyTicks++;
        }else{
            check(id==-1,"actor gone after arrival");
            var at=GreenWay.road(1).locate(GreenWay.start(1)+now*GreenWay.pace(1));
            double gap=at.x()-p.getX();
            if(gap>=3&&gap<=99){
                var pos=BlockPos.containing(at.x(),70,at.z());
                if(!level.isPositionEntityTicking(pos)){unavailable++;return;}
                var feet=StreetLifeGround.footing(level,at.x(),Atlas.at(pos.getX(),pos.getZ()).y()+1,at.z());
                if(feet==null)return;
                probes++;
                if(gap<=88&&StreetLifeGround.visible(level,feet))unseen++;
            }
        }
    }
    static int arrive(ServerPlayer player){
        var a=active;
        check(a!=null&&a.walker.equals(player.getUUID()),"road test actor changed");
        check(a.error==null,a.error);
        int view=a.host.getPlayerList().getViewDistance(),sim=a.host.getPlayerList().getSimulationDistance();
        log("FRONT_RESULT scene="+a.name+" view="+view+" sim="+sim+" serverDx="+a.firstServer+
                " clientDx="+a.firstClient+" inFront="+a.visible+" closest="+a.minClient+" ticks="+a.bodyTicks+
                " probes="+a.probes+" unseen="+a.unseen+" cold="+a.unavailable+" metres="+a.metres+" maxStep="+a.maxStep);
        check(view==(a.shortRange?5:12)&&sim==(a.shortRange?5:6),"wrong render/simulation distance");
        check(a.metres>=90&&a.bodyTicks>10&&a.firstSeen==a.id,"incomplete road walk");
        check(a.firstServer>(a.shortRange?80:96)&&a.firstServer<=99&&a.firstClient>40&&a.visible>75&&
                a.minClient<4,"missed oncoming traveller");
        a.server.verify("server");
        a.client.verify("client");
        active=null;
        return 1;
    }
}
