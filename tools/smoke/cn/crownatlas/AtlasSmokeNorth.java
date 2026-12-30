package cn.crownatlas;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.client.Minecraft;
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
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** The only clock fixture is applied to two unoccupied timetable slots
 * before either actor appears. The observer never moves within a scene. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeNorth {
    private static volatile AtlasSmokeNorth current;
    private final ServerLevel level;
    private final UUID observer;
    private final Track[] tracks;
    private Vec3 feet;
    private volatile RuntimeException failure;
    private volatile boolean ready;
    private int row,ticks,shots,focus;
    private boolean unloaded;
    private CompletableFuture<Boolean> photo;
    private final class Track {
        final int i;
        final String id;
        final UUID uuid;
        final PilgrimWay route;
        final PilgrimWay.Point stop;
        volatile int body=-1;
        int previous=-1,work,walk,visits,stall;
        Vec3 last;
        CompoundTag clock;
        boolean paused,returned;
        double metres,peak,gap=100,error;
        Track(int index){
            i=index;id=NorthWay.id(i);uuid=Wayfarer.stableId(level,id);
            route=NorthWay.road(i);stop=route.point(route.sign());
        }
        void away(){
            if(ticks<=4)return;
            check(level.getEntity(uuid)==null,"body left running "+id);
            if(clock==null)clock=record(id);
            if(ticks%40==0)check(clock.equals(record(id)),"moving dormant clock "+id);
        }
        void watch(ServerPlayer p){
            var e=level.getEntity(uuid);
            if(e==null){check(body<0&&ticks<220,"vanished "+id+" "+last);return;}
            check(e instanceof Wayfarer&&e.isAlive()&&!e.isPassenger()&&!e.isInWaterOrBubble()&&!e.noPhysics,
                    "not a walking actor "+id);
            var a=(Wayfarer)e;
            check(a.identity().equals(id)&&a.role()==(i==0?Wayfarer.Role.COURIER:Wayfarer.Role.TRAVELLER)
                    &&!a.getBoundingBox().intersects(p.getBoundingBox())&&
                    !level.getBlockCollisions(a,a.getBoundingBox().deflate(.018)).iterator().hasNext(),
                    "identity or collision "+id+" at "+a.position());
            if(body<0){
                body=e.getId();
                if(row==3){
                    long elapsed=level.getGameTime()-clock.getLong("time");
                    var expected=route.locate(clock.getDouble("phase")+elapsed*NorthWay.rate(i));
                    error=hypot(expected.x()-a.getX(),expected.z()-a.getZ());
                    check(elapsed>100&&body!=previous&&error<.21,"wrong clock "+id+" after "+elapsed+" error="+error);
                    returned=true;
                    log("NORTH_RETURN "+id+" at="+a.position()+" uuid="+uuid+" elapsed="+elapsed+" error="+error);
                }else check((i==0?1:-1)*(a.getZ()-stop.z())>15,"late start "+id+" "+a.position());
            }
            check(body==e.getId(),"swapped actor "+id);
            var pos=a.position();
            if(last!=null){
                var d=pos.subtract(last);double step=d.horizontalDistance();
                peak=max(peak,step);metres+=step;
                check(peak<.25&&abs(d.y)<.62,"jump "+id+" "+last+" -> "+pos);
                stall=a.activity()==WALK&&step<.004?stall+1:0;
                check(stall<48,"walking in place "+id+" at "+pos);
            }
            last=pos;
            if(a.activity()==WALK){
                check(a.getMainHandItem().is(i==0?Items.LEATHER:Items.STICK),"missing belongings "+id);
                walk++;
            }
            if(row==3)return;
            boolean here=hypot(pos.x-stop.x(),pos.z-stop.z())<.66&&a.activity()==(i==0?WORK:IDLE);
            if(here){
                if(i==0)check(a.getMainHandItem().is(Items.PAPER),"missing dispatch");
                if(!paused){visits++;log("NORTH_INN "+id+" at="+pos+" t="+ticks+" task="+a.activity());}
                work++;
            }
            paused=here;
            gap=min(gap,hypot(pos.x-feet.x,pos.z-feet.z));
        }
    }
    private AtlasSmokeNorth(ServerPlayer p){
        level=p.serverLevel();observer=p.getUUID();tracks=new Track[]{new Track(0),new Track(1)};
        check(level.getServer().getWorldData().getLevelName().startsWith("AtlasQA-")&&level.players().size()==1,
                "fresh solo QA world required");
        try{
            var data=ledger();
            var group=RoadFolk.class.getDeclaredField("people");group.setAccessible(true);
            var people=(Object[])group.get(data);
            for(var t:tracks){
                var old=record(t.id);
                check(level.getEntity(t.uuid)==null&&!old.contains("x")&&old.getLong("time")==0,"occupied clock "+t.id);
                var actor=people[NorthWay.FIRST+t.i];
                var load=actor.getClass().getDeclaredMethod("load",CompoundTag.class);load.setAccessible(true);
                var start=new CompoundTag();
                start.putLong("time",level.getGameTime());
                double distance=t.route.at(t.route.sign())+(t.i==0?-30:27);
                start.putDouble("phase",t.route.phase(distance,t.i==0));
                load.invoke(actor,start);
                log("NORTH_CLOCK "+t.id+" at="+t.route.locate(start.getDouble("phase")));
            }
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    private RoadFolk ledger(){
        return level.getDataStorage().get(t->{throw new IllegalStateException("missing timetable");},"crownatlas_road_folk_v1");
    }
    private CompoundTag record(String id){return ledger().save(new CompoundTag()).getCompound(id);}
    static boolean matches(View v){
        return switch(v.name()){
            case "sky_birch_cross","sky_birch_away","sky_birch_return" -> true;
            default -> false;
        };
    }
    static void begin(ServerPlayer p,Mark at){
        String name=at.view().name();
        int row=name.endsWith("_cross")?1:name.endsWith("_away")?2:3;
        var s=row==1?new AtlasSmokeNorth(p):current;
        check(s!=null&&s.observer.equals(p.getUUID())&&s.level==p.serverLevel()&&s.row==1-row,"north sequence");
        s.row=row;s.ticks=s.shots=s.focus=0;s.ready=false;s.feet=at.position();current=s;
    }
    @SubscribeEvent public static void reset(net.minecraftforge.event.server.ServerStoppedEvent event){
        if(current!=null&&current.level.getServer()==event.getServer())current=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent event){
        var s=current;
        if(s==null||s.row<=0||s.failure!=null||event.phase!=TickEvent.Phase.END||s.level.getServer()!=event.getServer())return;
        try{s.sample(event.getServer().getPlayerList().getPlayer(s.observer));}
        catch(RuntimeException failure){s.failure=failure;}
    }
    private void sample(ServerPlayer p){
        var post=tracks[0];var pack=tracks[1];
        check(++ticks<(row==1?1300:600)&&p!=null&&p.isAlive()&&!p.getAbilities().flying&&
                p.position().distanceToSqr(feet)<.04&&level.getForcedChunks().isEmpty(),
                "north timeout or camera moved row="+row+" shots="+shots+" actors="+post.last+" "+pack.last);
        if(row==2){
            for(var t:tracks)t.away();
            if(ticks%20==0&&level.getChunkSource().getChunkNow(-88>>4,-766>>4)==null)unloaded=true;
            if(unloaded&&ticks>=170)ready=true;
            return;
        }
        for(var t:tracks)t.watch(p);
        if(ticks%25==1){
            for(var e:level.getAllEntities())if(e instanceof Wayfarer a)
                for(var t:tracks)if(a.identity().equals(t.id))check(level.getEntity(t.uuid)==a,"duplicate "+t.id);
            if(ticks%150==1)log("NORTH_WALK scene="+row+" ticks="+ticks+" at="+post.last+" "+pack.last+
                    " work="+post.work+"/"+pack.work+" photos="+shots);
        }
        if(post.last==null||pack.last==null)return;
        check(post.last.distanceToSqr(pack.last)>.9,"walkers overlapped");
        if(row==1&&post.last.z< -772&&pack.last.z>feet.z+6){
            for(var t:tracks)check(t.visits==1&&t.work>=NorthWay.exchange(t.i)-4&&t.metres>=42,
                    "short stop "+t.id+" ticks="+t.work+" visits="+t.visits+" metres="+t.metres);
            check(pack.gap>.67&&pack.gap<2.4,"did not yield "+pack.gap);
            ready=true;
        }
        if(row==3&&post.returned&&pack.returned&&ticks>=48)ready=true;
    }
    static boolean drive(Minecraft mc){
        var s=current;
        if(s==null)return false;
        if(s.failure!=null)throw s.failure;
        if(mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null)return false;
        return s.look(mc);
    }
    private boolean look(Minecraft mc){
        int total=row==1?4:1;
        if(photo!=null&&photo.isDone()){check(photo.join(),"missing north photo");photo=null;shots++;focus=0;}
        if(shots==total)return ready;
        if(photo!=null)return false;
        if(row==2){
            if(ready)photo=AtlasSmokePackTurn.capture(mc,"birch_away");
            return false;
        }
        var post=tracks[0];var pack=tracks[1];
        if(!(mc.level.getEntity(post.body) instanceof Wayfarer a)||!(mc.level.getEntity(pack.body) instanceof Wayfarer b))return false;
        // Keep the original observer looking away until both have
        // arrived outside the view. Only rotate the camera after that.
        var actor=row==3||shots<2?a:b;
        var p=mc.player;var d=actor.getEyePosition().subtract(p.getEyePosition());
        float yaw=(float)toDegrees(atan2(-d.x,d.z));
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,18));p.setYHeadRot(p.getYRot());
        p.setXRot((float)toDegrees(atan2(.54-d.y,d.horizontalDistance())));
        boolean frame=row==3?ready&&a.activity()==WALK:switch(shots){
            case 0 -> a.getZ()>feet.z+2&&a.getZ()<feet.z+12&&a.activity()==WALK;
            case 1 -> a.activity()==WORK;
            case 2 -> b.getZ()>-774&&b.getZ()< -759&&b.activity()==WALK;
            case 3 -> abs(b.getZ()-feet.z)<4&&b.activity()==WALK;
            default -> false;
        };
        focus=frame&&p.hasLineOfSight(actor)&&abs(Mth.wrapDegrees(p.getYRot()-yaw))<4?focus+1:0;
        if(focus>=5)photo=AtlasSmokePackTurn.capture(mc,"birch_"+(row==3?"return":shots+1));
        return false;
    }
    static int arrive(ServerPlayer p){
        var s=current;
        check(s!=null&&s.observer.equals(p.getUUID())&&s.ready&&s.failure==null,"north verification");
        int row=s.row;
        if(row==1){
            for(var t:s.tracks){t.previous=t.body;t.body=-1;t.last=null;}
        }
        log("NORTH_OK row="+row+" shots="+s.shots+" t="+s.ticks+" unloaded="+s.unloaded+
                " stop="+s.tracks[0].work+"/"+s.tracks[1].work+" gap="+s.tracks[1].gap+" "+RoadFolk.budget(s.level));
        s.row=-row;
        if(row==3)current=null;
        return s.shots;
    }
}
