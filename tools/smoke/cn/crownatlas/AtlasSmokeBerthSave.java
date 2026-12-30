package cn.crownatlas;

import java.nio.file.Path;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_B;

/** Observe one interrupted preview and a real title-screen reload while at
 * sea. The bill QA owns the shared, read-only scratch-world lifecycle. */
final class AtlasSmokeBerthSave {
    private enum Load { AT_SEA, OFFLINE, LOGIN, TRACKING, RESUMED }
    private record Snapshot(UUID hull,VesselCourse motion,long sailing,long clock,long offset,Vec3 feet){}
    private final AtlasSmokeBillSave loader;
    private final UUID owner;
    private final long seed;
    private final String scratch;
    private volatile Load load=Load.AT_SEA;
    private volatile Snapshot last;
    private Snapshot disk;
    private VesselCourse frozen;
    private long hold,day,voyage;
    private int clientHeld,recovered,missing;
    private volatile boolean warm,wake,cancelled;
    private boolean retry,photo;
    private volatile long pause=-1;

    AtlasSmokeBerthSave(Minecraft mc,Path save,String scratch,long seed){
        owner=mc.player.getUUID();this.scratch=scratch;this.seed=seed;
        loader=new AtlasSmokeBillSave(mc,save,scratch,seed,this);
    }
    void watch(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book){
        var l=p.serverLevel();
        long now=l.getGameTime();
        if(!cancelled){
            check(book.elapsed==0,"first preview advanced time");
            boolean offered=(book.rest.choices(p,ship,v,book)&WAKE.bit())!=0;
            if(frozen==null){
                if(!offered)return;
                frozen=v.course;hold=now;day=l.getDayTime();voyage=v.sailingTicks;
                log("BERTH_HOLD along="+frozen.progress()+" sailing="+voyage+" at="+hold);
                warm=true;
            }
            long age=now-hold;
            check(l.getDayTime()-day==age&&v.sailingTicks-voyage==age&&book.coins(owner)==3,
                    "clock or fare changed during preview");
            if(offered){check(frozen.equals(v.course),"moving during preview");return;}
            check(wake&&age>3&&age<48&&v.course.equals(frozen.tick()),"cancel did not resume pilot "+age);
            log("BERTH_CANCEL held="+age+" along="+v.course.progress()+" elapsed=0 cash=3");
            cancelled=true;
        }
        if(load==Load.AT_SEA&&book.elapsed>0)
            last=new Snapshot(v.id,v.course,v.sailingTicks,now,book.elapsed,p.position());
    }
    boolean retrying(){return !retry;}
    boolean ready(Minecraft mc,BiPredicate<Minecraft,String> shot){
        var s=AtlasSmokeHooks.received();
        if(s==null||!SailClient.current(s))return false;
        if(mc.screen!=null)return cancelled&&wake&&mc.screen instanceof SailClientPanel&&
                !s.has(WAKE)&&s.has(REST_EVENT)&&recovered>10;
        if(!wake){
            if(!warm||!s.has(WAKE)||++clientHeld<6||!shot.test(mc,"preview"))return false;
            check(!s.has(REST_PORT)&&!s.has(REST_EVENT)&&s.balance()==3,"wrong wake choices");
            wake=true;
            AtlasSmokeMap.key(mc,GLFW_KEY_B);
            log("BERTH_KEY WAKE");
            return false;
        }
        return cancelled&&!s.has(WAKE)&&s.has(REST_EVENT)&&++recovered>10;
    }
    void retried(){retry=true;}

    boolean offline(){return load==Load.OFFLINE;}
    boolean resume(Minecraft mc){return loader.rejoin(mc);}
    void depart(Vec3 feet){
        var w=last;
        check(cancelled&&retry&&w!=null&&w.offset>0&&w.motion.speed()==.5&&
                feet.distanceTo(w.feet)<2&&abs(feet.y-67)<.02,"not an underway passenger");
        log("BERTH_QUIT world="+scratch+" hull="+w.hull+" along="+w.motion.progress()+" elapsed="+w.offset);
        load=Load.OFFLINE;
    }
    private ShipRecord ticket(VoyageBook b,UUID id,long offset){
        var v=b.contract(owner);
        check(!b.locked()&&b.elapsed==offset&&b.coins(owner)==3&&b.completed(owner)==0&&
                v!=null&&v==b.find(id)&&v.run==1&&v.job==ShipRecord.Job.PASSAGE&&v.onDuty()&&
                v.course.from()==6&&v.course.to()==7&&!v.course.manual()&&v.raidState==0,"different ticket");
        return v;
    }
    void disk(CompoundTag data,CompoundTag raw,Vec3 feet){
        var w=last;
        check(load==Load.OFFLINE&&raw.getList("vessels",Tag.TAG_COMPOUND).size()==1,"missing or duplicate vessel");
        var v=ticket(VoyageBook.read(raw),w.hull,w.offset);
        long clock=data.getLong("Time"),steps=v.sailingTicks-w.sailing;
        check(steps>=0&&steps<=8&&abs(clock-w.clock-steps)<=2,"unexplained progress on logout");
        var pose=w.motion;
        for(int i=0;i<steps;i++)pose=pose.tick();
        var f=ShipFrame.of(pose.x(),pose.z(),pose.yaw());
        check((v.course.equals(pose)||v.course.equals(pose.halt()))&&abs(feet.y-67)<.02&&
                BerthPassage.berth(f.u(feet.x,feet.z),f.v(feet.x,feet.z))&&
                feet.distanceTo(w.feet)<=steps*.5+.75,"saved feet off the original bunk");
        disk=new Snapshot(v.id,v.course,v.sailingTicks,clock,w.offset,feet);
        log("BERTH_DISK world="+scratch+" hull="+v.id+" along="+v.course.progress()+" elapsed="+w.offset+
                " sailing="+v.sailingTicks+" feet="+feet+" cash=3");
    }
    void login(ServerPlayer p){
        var l=p.serverLevel();
        var h=l.getServer();
        var v=ticket(VoyageBook.get(l),disk.hull,disk.offset);
        check(offline()&&h.getWorldData().getLevelName().equals(scratch)&&h.isSingleplayerOwner(p.getGameProfile())&&
                h.getPlayerCount()==1&&l==h.overworld()&&l.getSeed()==seed&&
                l.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.SALT&&
                owner.equals(p.getUUID())&&p.position().distanceToSqr(disk.feet)<.0004&&
                v.sailingTicks==disk.sailing&&v.course.progress()==disk.motion.progress(),"login shifted deck");
        log("BERTH_LOGIN hull="+v.id+" along="+v.course.progress()+" elapsed="+disk.offset+" feet="+p.position());
        load=Load.LOGIN;
    }
    boolean pending(ServerPlayer p,VoyageBook b,ShipRecord v){
        if(load!=Load.LOGIN)return false;
        var l=p.serverLevel();
        check(ticket(b,disk.hull,disk.offset)==v&&abs(p.getY()-67)<.08&&
                abs(v.course.progress()-disk.motion.progress())<=.501,"displaced before deck loaded");
        if(l.getEntity(v.id)==null){
            check(++missing<Voyages.DECK_WAIT&&v.sailingTicks==disk.sailing&&
                    p.position().distanceToSqr(disk.feet)<.04,"lost support waiting for deck");
            return true;
        }
        long sailed=v.sailingTicks-disk.sailing;
        long gap=l.getGameTime()-disk.clock-sailed;
        check(sailed>=0&&sailed<=1&&gap>=-1&&gap<Voyages.DECK_WAIT+120,"unexplained load time");
        pause=max(0,gap);
        load=Load.TRACKING;
        return false;
    }
    long pause(){return max(0,pause);}
    boolean tracked(Minecraft mc,MinecraftServer s,Vec3 feet){
        if(load!=Load.TRACKING||mc.player==null||!mc.player.onGround())return false;
        check(feet.equals(disk.feet)&&owner.equals(mc.player.getUUID())&&mc.player.isAlive()&&
                abs(mc.player.getY()-67)<.08&&mc.getSingleplayerServer()==s,"lost login identity");
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship w&&w.getUUID().equals(disk.hull)&&w.aboard(mc.player)){
            var f=w.frame();var p=mc.player;
            check(BerthPassage.berth(f.u(p.getX(),p.getZ()),f.v(p.getX(),p.getZ())),"client not at bunk");
            log("BERTH_REJOIN hull="+w.getUUID()+" missing="+missing+" pause="+pause+" elapsed="+disk.offset+" feet="+p.position());
            load=Load.RESUMED;
            return true;
        }
        return false;
    }
    boolean proof(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(photo)return true;
        var s=AtlasSmokeHooks.received();
        if(s==null||!s.ship().equals(disk.hull)||!s.owner()||s.job()!=ShipRecord.Job.PASSAGE||
                s.balance()!=3||s.has(WAKE)||mc.player.tickCount<24)return false;
        photo=shot.test(mc,"rejoined");
        return photo;
    }
    void verify(){
        check(warm&&wake&&cancelled&&retry&&photo&&pause>=0&&load==Load.RESUMED,"missing cancellation or reload");
    }
}
