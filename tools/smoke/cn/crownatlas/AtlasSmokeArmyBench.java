package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandFront.*;

/** Observe timed samples from one fixed camera. Start the next muster
 * after a quiet interval at the same crossing, not in another dimension.
 * All fixtures here live only inside disposable, single-player QA saves. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeArmyBench implements AtlasSmokeRegional {
    private static final Vec3 WATCH=SandField.watch(),CENTER=SandField.center();
    private static final int LEAD=1320;
    private static volatile Slice measuring;
    private static final class Slice {
        final String name;
        final int start,duration;
        final BattleSamples frames=new BattleSamples(24000),ticks;
        final int[] alive,entities,chunks,paths,memory;
        private long prev;
        Slice(String name,int start,int duration){
            this.name=name;this.start=start;this.duration=duration;
            ticks=new BattleSamples(duration);
            alive=new int[duration];entities=new int[duration];chunks=new int[duration];
            paths=new int[duration];memory=new int[duration];
        }
        synchronized void frame(){
            if(measuring!=this)return;
            long time=System.nanoTime();
            if(prev!=0)frames.put(time-prev);
            prev=time;
        }
        synchronized void close(){
            check(ticks.size()==duration&&frames.size()>=100,"insufficient samples "+name);
            measuring=null;
        }
        void write(BufferedWriter out)throws IOException{
            for(int i=0;i<duration;i++)out.write(name+",tick,"+(start+i)+","+ticks.get(i)+","+
                    alive[i]+","+entities[i]+","+chunks[i]+","+paths[i]+","+memory[i]+"\n");
            for(int i=0;i<frames.size();i++)out.write(name+",frame,"+i+","+frames.get(i)+",,,,,\n");
        }
        void summary(int size){
            var f=frames.stats();var t=ticks.stats();
            var total=Arrays.stream(alive).summaryStatistics();
            log("ARMY_PERF roster="+size+" part="+name+" frames="+f.count()+
                    String.format(Locale.ROOT," fps=%.2f low1=%.2f frame99=%.2f",1000/f.mean(),f.low(),f.p99())+
                    " live="+total.getMin()+"-"+total.getMax()+" chunks="+Arrays.stream(chunks).max().orElse(0)+
                    " entities="+Arrays.stream(entities).max().orElse(0)+" paths="+Arrays.stream(paths).sum()+
                    " heapMiB="+Arrays.stream(memory).max().orElse(0)+" mspt "+t.format());
        }
    }
    private final Slice battle=new Slice("fight",MUSTER+5,400);
    private final Slice[] windows={new Slice("quiet",-600,400),new Slice("march",515,275),
            new Slice("ranks",1070,285),battle};
    private final float[] initialHealth=new float[MAX];
    private int warTicks;
    private final Path save;
    private final String scratch,name;
    private final long seed;
    private final int size,rounds;
    private final ServerLevel level;
    private final UUID id;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final int[] before=new int[MAX];
    private volatile int offset=-LEAD-1,view,photo;
    private volatile boolean settled;
    private boolean writing;
    private long opening,day;
    private int lastServerTick;
    private volatile int dealt;
    AtlasSmokeArmyBench(ServerPlayer p,Path save,String scratch,long seed,String name){
        this.save=save;this.scratch=scratch;this.seed=seed;this.name=name;
        level=p.serverLevel();id=p.getUUID();
        rounds=name.equals(AtlasSmokePreflight.BENCH_LINE)?1:2;
        size=24*rounds;
    }
    @Override public List<String> frames(){
        return List.of("quiet","line","fight").stream().map(s->name+"_"+s).toList();
    }
    private void prepare(ServerPlayer p,SandFront f,long first){
        var server=level.getServer();var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=root.getParent().getParent();
        check(Boolean.getBoolean("atlas.smoke")&&RoadCamp.single(level)&&server.isSingleplayerOwner(p.getGameProfile())&&
                server.getWorldData().getLevelName().equals(scratch)&&level.getSeed()==seed&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&root.equals(save)&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&home.getParent().endsWith(".localbuild")&&
                home.resolve("saves").resolve(scratch).equals(save)&&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&
                Files.notExists(save.resolve(".atlas-sand"),LinkOption.NOFOLLOW_LINKS)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD&&
                first==level.getDayTime()&&first<FIRST&&f.phase()==Phase.PEACE&&!f.scene.active()&&!f.locked()&&
                f.incumbent()==0&&f.batch()==null&&Companion.get(level).pact().equals(CompanionPact.FREE)&&
                p.onGround()&&p.distanceToSqr(11721.5,71,8124.5)<.01,"not a fresh Sandford QA witness");
        long t=first;
        for(int round=1;round<=rounds;round++){
            check(f.step(t,true,0)&&f.phase()==Phase.STANDOFF&&f.count()==24&&!f.relief(),"bad fixture muster");
            t+=MUSTER+BATTLE;
            check(f.step(t,true,1)&&f.phase()==Phase.TRUCE&&f.tick()==t&&f.owner()==1&&
                    !f.scene.active()&&f.alive(1)==12&&f.alive(2)==12&&f.nextRelief()==(round==2),
                    "bad prior Wheat hold "+round);
            var reopened=SandFront.read(f.save(new CompoundTag()));
            check(!reopened.locked()&&reopened.nextRelief()==(round==2),"prior campaigns failed to roundtrip "+round);
            t+=REST;
        }
        opening=t;
        server.getWorldData().overworldData().setGameTime(t-LEAD);
        check(level.getGameTime()==first+rounds*(MUSTER+BATTLE+REST)-LEAD&&level.getDayTime()==first&&f.remaining(t-LEAD)==LEAD,"fixture clock");
        day=first;lastServerTick=server.getTickCount();offset=-LEAD;
        log("ARMY_PREP roster="+size+" localQA=true clock="+(t-LEAD)+" daylight="+day+" opens="+opening);
    }
    @SubscribeEvent public static void rendered(TickEvent.RenderTickEvent event){
        var s=measuring;
        if(s!=null&&event.phase==TickEvent.Phase.END)s.frame();
    }
    @Override public void sample(ServerPlayer p){
        if(p.isRemoved()||p.hasDisconnected())return;
        var server=level.getServer();
        long now=level.getGameTime();
        var front=SandFront.get(level);
        if(opening==0){prepare(p,front,now);return;}
        int n=Math.toIntExact(now-opening);
        check(server.getTickCount()==lastServerTick+1&&p.getUUID().equals(id)&&p.serverLevel()==level&&
                n==offset+1&&level.getDayTime()==day+LEAD+n&&p.getHealth()==20&&front.allegiance(id)==0,"unstable witness");
        lastServerTick=server.getTickCount();
        int alive=0,probes=0;
        for(int i=0;i<MAX;i++){
            var u=front.scene.fighter(i);
            if(u!=null){
                if(u.isAlive())alive++;
                if(u.getMoveControl() instanceof RoadFooting feet){
                    int count=feet.pathRequests();
                    probes+=Math.max(0,count-before[i]);before[i]=count;
                }
            }
        }
        if(n>=-610){
            check(settled&&p.distanceToSqr(WATCH)<1,"moved from benchmark point "+p.position()+" at "+n);
            if(n<0)check(!front.scene.active()&&alive==0&&front.phase()==Phase.TRUCE,"occupied baseline");
            else if(n>510&&n<MUSTER)check(front.scene.active()&&alive==size&&front.count()==size,"incomplete formation "+n+" "+alive);
            if(n>MUSTER){
                check(front.phase()==Phase.WAR&&front.scene.active()&&front.count()==size,"early truce "+n);
            }
        }
        // Server.tickTimes is written after the end event. Read the
        // completed interval on the following tick, before the ring wraps.
        for(var w:windows){
            int k=n-w.start;
            if(k>0&&k<=w.duration){
                long nanos=server.tickTimes[(lastServerTick-1)%server.tickTimes.length];
                w.ticks.put(nanos);
                if(k==w.duration)w.close();
            }
            if(k>=0&&k<w.duration){
                if(w==battle){
                    check(front.phase()==Phase.WAR&&front.scene.active()&&n>MUSTER,"sampling a non-combat tick "+n);
                    if(k==0)for(int i=0;i<size;i++)initialHealth[i]=front.hp(i);
                    if(k==w.duration-1)for(int i=0;i<size;i++)if(front.hp(i)<initialHealth[i])dealt++;
                    warTicks++;
                }
                if(k==0){check(measuring==null,"overlap");measuring=w;}
                var rt=Runtime.getRuntime();
                w.memory[k]=(int)((rt.totalMemory()-rt.freeMemory())>>20);
                w.alive[k]=alive;w.paths[k]=probes;
                w.chunks[k]=level.getChunkSource().getLoadedChunksCount();
                w.entities[k]=com.google.common.collect.Iterables.size(level.getAllEntities());
            }
        }
        offset=n;
        check(n<MUSTER+650,"benchmark camera did not finish");
    }
    private boolean walkTo(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> put){
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(view==0){
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(120);
            mc.getWindow().setFramerateLimit(120);
            if(walkTo(mc,11721.5,WATCH.z))view++;return false;
        }
        if(view==1){if(walkTo(mc,WATCH.x,WATCH.z))view++;return false;}
        if(!settled&&walk.face(mc,CENTER.x,69.6,CENTER.z)){
            settled=true;
            var t=mc.getMainRenderTarget();
            log("ARMY_CAMERA width="+t.width+" height="+t.height+" cap="+mc.getWindow().getFramerateLimit()+
                    " vsync="+mc.options.enableVsync().get()+" distance="+mc.options.renderDistance().get()+
                    " simulation="+mc.options.simulationDistance().get()+" gpu="+org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER));
        }
        int n=offset;
        if(!settled||n< -190)return false;
        if(writing||photo==0||photo==1&&n>980||photo==2&&n>MUSTER+415){
            check(measuring==null,"screenshot in benchmark interval");
            writing=!put.test(mc,frames().get(photo));
            if(!writing)photo++;
        }
        return photo==3&&n>MUSTER+445;
    }
    @Override public void verify(ServerPlayer p){
        check(measuring==null&&photo==3&&dealt>=2&&warTicks==400&&p.distanceToSqr(WATCH)<1,"benchmark incomplete");
        log("ARMY_CONTACT roster="+size+" start="+battle.start+" end="+(battle.start+battle.duration-1)+
                " phase=WAR ticks="+warTicks+" hurt="+dealt);
        Path report=save.getParent().getParent().resolve(name+".csv");
        try(var out=Files.newBufferedWriter(report,StandardOpenOption.CREATE_NEW)){
            out.write("section,kind,index,ns,living,entities,chunks,paths,usedMiB\n");
            for(var slice:windows){
                slice.summary(size);slice.write(out);
            }
        }catch(IOException e){throw new UncheckedIOException(e);}
        log("REGIONAL_ARMY_BENCH_OK roster="+size+" injured="+dealt+" inputs=0 windows=4");
    }
}
