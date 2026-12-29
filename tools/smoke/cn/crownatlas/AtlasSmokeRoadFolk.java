package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import cn.crownatlas.AtlasSmokeViews.View;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** The camera waits on a real road, facing away while the distant road is
 * first populated, and turns to watch the approach. No actor control here. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRoadFolk {
    private AtlasSmokeRoadFolk(){}
    private static volatile Run active;
    private static UUID previousId;
    private static int previousActor;
    private static boolean recycled;

    static View choose(ServerPlayer player,View v){
        if(!v.name().contains("_pilgrim_")){
            active=null;
            return v;
        }
        if(active!=null)check(active.ok,"previous traveller not seen");
        if(v.name().endsWith("_foreman")){
            active=new Run(player,"harbour/4",v.name(),false);
            return v;
        }
        if(v.name().endsWith("_meet")||v.name().endsWith("_rise")){
            active=new Run(player,v.name().endsWith("_rise")?"dispatch/0":"herbs/1",v.name(),true);
            return v;
        }
        if(v.name().endsWith("_cover")||v.name().endsWith("_night")){
            var run=new Run(player,"herbs/3",v.name(),false);
            if(v.name().endsWith("_night")){
                check(active!=null&&active.view.endsWith("_cover"),"observe arrival before night");
                run.body=active.body;
                run.last=active.last;
            }
            active=run;
            return v;
        }
        var now=player.serverLevel().getGameTime();
        var way=PilgrimWay.reed();
        boolean west=v.name().endsWith("_west")||v.name().endsWith("_herb");
        int index=west?5:0;
        var actor=way.locate(way.start(index)+PilgrimWay.pace(index)*now);
        active=new Run(player,west?"herbs/2":"dispatch/0",v.name(),!west);
        var camera=way.locate(way.phase(actor.along(),actor.east())+(active.portrait?28:43));
        check(actor.east()!=west,"changed schedule direction");
        double z=floor(camera.z()+(active.portrait?2.25:0))+.5;
        return new View(v.name(),floor(camera.x())+.5,v.y(),z,v.height(),
                camera.yaw(),v.pitch(),v.time(),v.hide(),v.walk(),v.settle());
    }
    static boolean ready(Minecraft mc,View v){
        var r=active;
        if(r==null||!r.view.equals(v.name()))return true;
        if(r.failure!=null)throw r.failure;
        if(mc.level.getEntity(r.body) instanceof Wayfarer npc&&npc.getUUID().equals(r.id)){
            var target=npc.position();
            if(r.otherId!=null){
                if(!(mc.level.getEntity(r.otherBody) instanceof Wayfarer peer)||!peer.getUUID().equals(r.otherId))
                    return false;
                target=target.lerp(peer.position(),.5);
            }
            var d=target.add(0,1.2,0).subtract(mc.player.getEyePosition());
            mc.player.setYRot((float)toDegrees(atan2(-d.x,d.z)));
            mc.player.setYHeadRot(mc.player.getYRot());
            mc.player.setXRot((float)-toDegrees(atan2(d.y,d.horizontalDistance())));
            if(r.portrait)r.photo(mc,npc);
            return r.ok;
        }
        return false;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent e){
        var r=active;
        if(r==null||r.failure!=null||r.ok||e.phase!=TickEvent.Phase.END||r.player.getServer()!=e.getServer())return;
        try{r.observe();}catch(RuntimeException failure){r.failure=failure;}
    }
    static final class Run {
        final ServerPlayer player;
        final String key,view;
        final UUID id,otherId;
        final boolean east,portrait;
        volatile int photos;
        CompletableFuture<Boolean> writing;
        volatile boolean ok;
        volatile int body=-1,otherBody=-1;
        volatile RuntimeException failure;
        Vec3 last,peerLast;
        int ticks,moving,collisions,dwell;
        double distance,peak,nearest=9999;
        Run(ServerPlayer p,String key,String view,boolean east){
            this.player=p;this.key=key;this.view=view;this.east=east;
            portrait=view.endsWith("_courier")||view.endsWith("_herb")||view.endsWith("_foreman");
            id=Wayfarer.stableId(player.serverLevel(),key);
            otherId=view.endsWith("_meet")?Wayfarer.stableId(p.serverLevel(),"dispatch/2"):
                    view.endsWith("_rise")?Wayfarer.stableId(p.serverLevel(),"dispatch/3"):null;
        }
        // Capture from normal eye height as the person approaches and
        // passes. Neither the camera position nor the actor is moved here.
        void photo(Minecraft mc,Wayfarer npc){
            if(writing!=null){
                if(!writing.isDone())return;
                check(writing.join(),"failed to save "+view);
                photos++;writing=null;
            }
            if(photos==2||npc.activity()!=Wayfarer.Activity.WALK)return;
            var bearing=mc.player.position().subtract(npc.position()).multiply(1,0,1);
            double range=bearing.length();
            double facing=Vec3.directionFromRotation(0,npc.getYHeadRot()).dot(bearing.normalize());
            if(range<1.6||(photos==0?range>4.35||facing<.74:range>3.15||abs(facing)>.21))return;
            if(!mc.player.hasLineOfSight(npc))return;
            var name="atlas-"+view+(photos==0?"-front.png":"-side.png");
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var path=dir.resolve(name);
            check(!Files.isSymbolicLink(dir)&&Files.notExists(path,LinkOption.NOFOLLOW_LINKS),"existing "+path);
            var capture=new CompletableFuture<Boolean>();
            writing=capture;
            Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),
                    msg->capture.complete(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&path.toFile().length()>100));
            log("PILGRIM_PHOTO file="+name+" range="+range+" facing="+facing);
        }
        void observe(){
            var level=player.serverLevel();
            if(!east&&previousId!=null&&level.getEntity(previousId)==null)recycled=true;
            check(++ticks<1650,"road encounter timed out "+key+" last="+last+" nearest="+nearest);
            var entity=level.getEntity(id);
            if(entity==null){check(ticks<350&&body==-1,"traveller missing "+key+" near "+player.position());return;}
            var npc=(Wayfarer)entity;
            if(body==-1)body=npc.getId();
            check(body==npc.getId()&&key.equals(npc.identity()),"duplicate body");
            check(npc.isAlive()&&!npc.isInWaterOrBubble()&&!npc.isPassenger(),"invalid road travel "+key);
            if(last!=null){
                var d=npc.position().subtract(last);
                double stride=d.horizontalDistance();
                if(stride>.025)moving++;
                distance+=stride;
                peak=max(peak,stride);
                check(stride<.4&&abs(d.y)<.72,"jump "+d+" at "+last);
            }
            if(npc.horizontalCollision)collisions++;
            last=npc.position();
            if(portrait){
                if(ticks%120==0)log("PILGRIM_PORTRAIT key="+key+" feet="+last+" photos="+photos);
                if(photos!=2)return;
                var budget=RoadFolk.budget(level);
                // At most one pedestrian query and 2 x (3 + 6) short
                // bypass samples plus one forward sample per walker.
                check(budget.peak()<=PilgrimWay.COUNT&&budget.created()-budget.retired()==budget.live()
                        &&budget.maxScans()<=PilgrimWay.COUNT&&budget.maxProbes()<=19*PilgrimWay.COUNT,
                        "traffic budget "+budget);
                check(distance>12&&moving>100&&collisions<5,"portrait walk "+distance+" collisions="+collisions);
                if(key.startsWith("harbour/"))check(budget.live()==0&&budget.retired()>=2,"road not cleared");
                log("PILGRIM_PASS view="+view+" key="+key+" photos="+photos+" distance="+distance+" "+budget);
                ok=true;
                return;
            }
            if(otherId!=null){
                var other=level.getEntity(otherId);
                if(other==null){check(otherBody==-1&&ticks<350,"missing oncoming courier");return;}
                var peer=(Wayfarer)other;
                if(otherBody==-1)otherBody=peer.getId();
                check(otherBody==peer.getId()&&peer.isAlive()&&!peer.isInWaterOrBubble(),"lost oncoming courier");
                if(peerLast!=null){
                    var step=peer.position().subtract(peerLast);
                    check(step.horizontalDistance()<.4&&abs(step.y)<.72,"courier jump "+step);
                }else check(peer.getX()-npc.getX()>12,"camera too late for meeting");
                peerLast=peer.position();
                nearest=min(nearest,peerLast.subtract(last).horizontalDistance());
                check(nearest>.62,"pedestrians collided at "+last+" and "+peerLast);
                if(ticks%120==0)log("PILGRIM_MEET a="+last+" b="+peerLast+" gap="+nearest);
                if(npc.getX()-peer.getX()<4)return;
                check(nearest<3.4&&moving>90&&collisions<5,"missed road crossing");
                log("PILGRIM_PASS view="+view+" pair="+body+","+otherBody+" nearest="+nearest+" ticks="+ticks);
                ok=true;
                return;
            }
            if(view.endsWith("_cover")||view.endsWith("_night")){
                boolean night=view.endsWith("_night");
                if(ticks%180==0)log("PILGRIM_STOP key="+key+" feet="+last+" state="+npc.activity());
                boolean atStop=hypot(last.x-816.5,last.z-30.5)<.6;
                boolean settled=atStop&&(night?npc.activity()==Wayfarer.Activity.REST:
                        level.isRaining()&&npc.activity()==Wayfarer.Activity.SHELTER);
                dwell=settled?dwell+1:0;
                if(dwell<12)return;
                check(!level.canSeeSky(npc.blockPosition())&&!level.isRainingAt(npc.blockPosition()),"exposed rest");
                check(night?distance<.40:distance>18&&moving>150,"unexpected arrival distance "+distance);
                log("PILGRIM_PASS view="+view+" body="+body+" state="+npc.activity()+" distance="+distance+" at="+last);
                ok=true;
                return;
            }
            double passed=(npc.getX()-player.getX())*(east?1:-1);
            nearest=min(nearest,npc.position().subtract(player.position()).horizontalDistance());
            if(ticks%120==0)log("PILGRIM_TRACE key="+key+" feet="+last+" passed="+passed+" near="+nearest);
            if(passed<4) return;
            int bodies=level.getEntitiesOfClass(Wayfarer.class,npc.getBoundingBox().inflate(128),
                    other->key.equals(other.identity())).size();
            check(distance>=24&&moving>240&&nearest>.54&&nearest<3.2&&bodies==1&&collisions<5,
                    "road encounter failed "+key+" distance="+distance+" near="+nearest+" blocked="+collisions);
            if(view.endsWith("_east")){previousId=id;previousActor=body;}
            if(view.endsWith("_return"))check(recycled&&id.equals(previousId)&&body!=previousActor,"identity not restored");
            log("PILGRIM_PASS view="+view+" uuid="+id+" entity="+body+" at="+last+" distance="+distance+
                    " peak="+peak+" nearest="+nearest+" ticks="+ticks+" collisions="+collisions+" recycled="+recycled);
            ok=true;
        }
    }
}
