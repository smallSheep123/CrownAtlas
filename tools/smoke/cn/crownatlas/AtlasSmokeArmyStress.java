package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.StressFormation.WAR;

/** Unshipped, opt-in size experiment on the normal Sandford view. The
 * observer walks from the real spawn. A synthetic prior truce suppresses
 * the normal roster, then two QA formations fight without a campaign. */
public final class AtlasSmokeArmyStress implements AtlasSmokeRegional {
    private static final Vec3 WATCH=SandField.watch();
    private static final int LEAD=1320;
    private final StressWindow[] windows={new StressWindow("quiet",-600,400),
            new StressWindow("march",StressFormation.STEP,70),new StressWindow("ranks",260,285),
            new StressWindow("fight",WAR+5,400)};
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch,name;
    private final long seed;
    private final ServerLevel level;
    private final ServerPlayer witness;
    private final int size;
    private final StressFormation army;
    private volatile Map<UUID,Integer> ids=Map.of();
    private volatile StressWindow measuring;
    private volatile int age=-LEAD-1,photo;
    private volatile boolean settled;
    private long zero,day,orderNanos;
    private int tick,commandAge;
    private Throwable fault;
    private boolean listening,finished;
    // Render-thread only. Count unique members actually submitted by the
    // living renderer. This is not a pixel-visibility or GPU timer.
    private StressWindow rendering;
    private final int[] stamp;
    private int frame,drawn,down,view;
    private boolean writing;

    AtlasSmokeArmyStress(ServerPlayer p,Path save,String scratch,long seed,String route){
        this.save=save;this.scratch=scratch;this.seed=seed;name=route;
        size=switch(route){
            case AtlasSmokePreflight.STRESS_48->96;
            case AtlasSmokePreflight.STRESS_96->192;
            default->throw new IllegalArgumentException("not a stress run");
        };
        level=p.serverLevel();witness=p;
        army=new StressFormation(size);stamp=new int[size];
    }
    @Override public List<String> frames(){return List.of(name+"_quiet",name+"_line",name+"_fight");}
    private Path report(String kind){return save.getParent().getParent().resolve(name+"_"+kind+".csv");}
    private void prepare(ServerPlayer p,SandFront front,long first){
        var server=level.getServer();
        var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=root.getParent().getParent();
        check(Boolean.getBoolean("atlas.smoke")&&RoadCamp.single(level)&&server.isSingleplayerOwner(p.getGameProfile())&&
                server.getWorldData().getLevelName().equals(scratch)&&level.getSeed()==seed&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&root.equals(save)&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&home.getParent().endsWith(".localbuild")&&
                home.resolve("saves").resolve(scratch).equals(save)&&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&
                Files.notExists(save.resolve(".atlas-sand"),LinkOption.NOFOLLOW_LINKS)&&
                Files.notExists(report("ticks"),LinkOption.NOFOLLOW_LINKS)&&Files.notExists(report("frames"),LinkOption.NOFOLLOW_LINKS)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD&&
                first==level.getDayTime()&&first<SandFront.FIRST&&front.phase()==Phase.PEACE&&
                !front.scene.active()&&!front.locked()&&front.incumbent()==0&&front.batch()==null&&
                Companion.get(level).pact().equals(CompanionPact.FREE)&&p.onGround()&&
                p.distanceToSqr(11721.5,71,8124.5)<.01,"requires a fresh, isolated Sandford profile with no prior stress CSV");
        long truce=first+SandFront.MUSTER+SandFront.BATTLE;
        check(front.step(first,true,0)&&front.phase()==Phase.STANDOFF&&front.step(truce,true,1)&&
                front.phase()==Phase.TRUCE&&!front.scene.active()&&front.remaining(truce)==SandFront.REST,
                "normal field not empty");
        server.getWorldData().overworldData().setGameTime(truce);
        check(level.getGameTime()==truce&&level.getDayTime()==first,"fixture clock");
        day=first;zero=truce+LEAD;age=-LEAD;tick=server.getTickCount();
        // Register only for these two routes. In particular, ordinary
        // surveys and the 12/24 benches never pay for these render hooks.
        MinecraftForge.EVENT_BUS.register(this);
        listening=true;
        log("STRESS_PREP roster="+size+" perSide="+(size/2)+" localQA=true synthetic=true truceSkip="+
                (truce-first)+" daylight="+day+" opens="+zero+" war="+WAR);
    }
    @SubscribeEvent public void level(TickEvent.LevelTickEvent e){
        // Same position in the tick as Travellers/SandBattle. The normal
        // server interval includes the actual command and entity work.
        if(e.phase!=TickEvent.Phase.END||e.level!=level||fault!=null)return;
        try{
            int n=Math.toIntExact(level.getGameTime()-zero);
            if(n>=0){
                check(settled&&RoadCamp.single(level)&&!witness.hasDisconnected()&&witness.isAlive()&&
                        witness.serverLevel()==level&&witness.distanceToSqr(WATCH)<1,"witness left stress field");
                long t=System.nanoTime();
                army.orders(witness,n);
                orderNanos=System.nanoTime()-t;
                if(n==0)ids=army.roster();
            }
            commandAge=n;
        }catch(RuntimeException|AssertionError ex){fault=ex;}
    }
    @SubscribeEvent public void rendered(RenderLivingEvent.Post<?,?> e){
        if(rendering==null||!(e.getEntity() instanceof RoadFighter f))return;
        Integer i=ids.get(f.getUUID());
        if(i==null||stamp[i]==frame)return;
        stamp[i]=frame;drawn++;
        if(!f.isAlive())down++;
    }
    @SubscribeEvent public void rendered(TickEvent.RenderTickEvent e){
        if(e.phase==TickEvent.Phase.START){
            rendering=measuring;frame++;drawn=down=0;
        }else{
            if(rendering!=null&&measuring==rendering)rendering.frame(System.nanoTime(),drawn,down);
            rendering=null;
        }
    }
    private void close(){
        finished=true;
        measuring=null;
        if(listening){
            listening=false;
            MinecraftForge.EVENT_BUS.unregister(this);
            army.clear();
        }
    }
    @Override public void sample(ServerPlayer p){
        if(finished)return;
        if(p.isRemoved()||p.hasDisconnected()){close();return;}
        try{
            if(fault!=null)throw new IllegalStateException("level orders failed",fault);
            var server=level.getServer();
            long now=level.getGameTime();
            var front=SandFront.get(level);
            if(zero==0){prepare(p,front,now);return;}
            int n=Math.toIntExact(now-zero);
            check(p==witness&&p.serverLevel()==level&&!p.hasDisconnected()&&p.getHealth()==20&&
                    n==age+1&&n==commandAge&&server.getTickCount()==tick+1&&level.getDayTime()==day+LEAD+n&&
                    front.phase()==Phase.TRUCE&&!front.scene.active()&&front.allegiance(p.getUUID())==0,
                    "interrupted stress run "+n+"/"+commandAge);
            tick=server.getTickCount();
            if(n>=-610)check(settled&&p.distanceToSqr(WATCH)<1,"different stress camera");
            for(var w:windows){
                int k=n-w.start;
                if(k>0&&k<=w.duration){
                    // tickTimes holds the completed tick. Pair the preceding
                    // observation with that index, never the in-progress tick.
                    w.interval(n-1,server.tickTimes[(tick-1)%server.tickTimes.length]);
                    if(k==w.duration){measuring=null;w.close();}
                }
                if(k>=0&&k<w.duration){
                    long begin=System.nanoTime();
                    var count=n<0?StressFormation.Count.EMPTY:army.count(level);
                    int entities=com.google.common.collect.Iterables.size(level.getAllEntities());
                    int chunks=level.getChunkSource().getLoadedChunksCount();
                    var rt=Runtime.getRuntime();
                    long used=(rt.totalMemory()-rt.freeMemory())>>20;
                    w.observe(n,new StressWindow.Tick(count,entities,chunks,used,orderNanos,System.nanoTime()-begin));
                    if(k==0){check(measuring==null,"overlapping windows");measuring=w;}
                }
            }
            age=n;
            check(n<WAR+650,"stress camera did not finish");
        }catch(RuntimeException|AssertionError ex){close();throw ex;}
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
            mc.options.enableVsync().set(false);mc.options.framerateLimit().set(120);
            mc.getWindow().setFramerateLimit(120);
            if(walkTo(mc,11721.5,WATCH.z))view++;
            return false;
        }
        if(view==1){if(walkTo(mc,WATCH.x,WATCH.z))view++;return false;}
        if(!settled&&walk.face(mc,SandField.center().x,69.6,SandField.center().z)){
            var t=mc.getMainRenderTarget();
            log("STRESS_CAMERA width="+t.width+" height="+t.height+" cap="+mc.getWindow().getFramerateLimit()+
                    " vsync="+mc.options.enableVsync().get()+" distance="+mc.options.renderDistance().get()+
                    " simulation="+mc.options.simulationDistance().get()+" fov="+mc.options.fov().get()+
                    " gpu="+org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER));
            settled=true;
        }
        int n=age;
        if(!settled||n< -190)return false;
        if(writing||photo==0||photo==1&&n>550||photo==2&&n>WAR+415){
            check(measuring==null,"screenshot in sample interval");
            writing=!put.test(mc,frames().get(photo));
            if(!writing)photo++;
        }
        return photo==3&&n>WAR+445;
    }
    @Override public void verify(ServerPlayer p){
        try{
            check(measuring==null&&photo==3&&p==witness&&p.distanceToSqr(WATCH)<1,"stress test incomplete");
        }finally{close();}
        try(var ticks=Files.newBufferedWriter(report("ticks"),StandardOpenOption.CREATE_NEW);
            var frames=Files.newBufferedWriter(report("frames"),StandardOpenOption.CREATE_NEW)){
            ticks.write(StressWindow.TICKS);frames.write(StressWindow.FRAMES);
            for(var w:windows){w.write(ticks,frames,zero);log(w.summary(size));}
        }catch(IOException e){throw new UncheckedIOException(e);}
        for(var w:windows)w.validate(size);
        log("REGIONAL_STRESS_OK roster="+size+" battle=QA-only damage=hp-loss draw=unique-post probes=enabled csv=2 windows=4");
    }
}
