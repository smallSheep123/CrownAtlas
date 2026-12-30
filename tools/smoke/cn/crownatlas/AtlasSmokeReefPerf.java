package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.GlUtil;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import static cn.crownatlas.AtlasSmoke.*;
import static org.lwjgl.glfw.GLFW.*;

/** Measures the existing hidden Forge client, including the current frame
 * limiter and swap interval. Does not force renderer or simulation progress. */
final class AtlasSmokeReefPerf {
    private static final View REEF=new View("sky_reef_flank",-12258.66,67,16852.97,
            AtlasSmokeViews.Height.EXACT,153,-3.5f,3400,true,0,56);
    static boolean target(View v){return REEF.equals(v);}
    static boolean select(Path home,List<View> plan,int distance,boolean series)throws IOException{
        String raw=System.getProperty("atlas.views","");
        if(raw.isBlank()||!Path.of(raw).getFileName().toString().equalsIgnoreCase("reef_perf.tsv"))return false;
        var file=home.getParent().getParent().resolve("tools/reef_perf.tsv");
        check(!series&&!Boolean.getBoolean("atlas.film")&&!Boolean.getBoolean("atlas.drainUploads")
                &&distance==6&&plan.size()==1&&target(plan.get(0))&&file.equals(Path.of(raw).toAbsolutePath().normalize())
                &&Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toRealPath().equals(file),
                "reef_perf requires the isolated original camera and distance 6");
        return true;
    }
    private final Minecraft mc;
    private final ClientLevel level;
    private final LocalPlayer player;
    private final IntegratedServer server;
    private final long window;
    private final boolean hidden,focused,vsync;
    private final int width,height,limit,fov;
    private final String world;
    private final AtlasSmokeReefClock clock;
    private final JsonObject result=new JsonObject();
    private final JsonObject settings;
    private int serverStart,minimum=Integer.MAX_VALUE,maximum;
    private long worldStart;
    private boolean attr(int key){return glfwGetWindowAttrib(window,key)==GLFW_TRUE;}

    AtlasSmokeReefPerf(Minecraft mc,String world,long seed,int steady,int drained){
        this.mc=mc;this.world=world;
        level=mc.level;player=mc.player;server=mc.getSingleplayerServer();
        var w=mc.getWindow();window=w.getWindow();width=w.getWidth();height=w.getHeight();
        limit=w.getFramerateLimit();vsync=mc.options.enableVsync().get();fov=mc.options.fov().get();
        hidden=!attr(GLFW_VISIBLE);focused=attr(GLFW_FOCUSED);
        check(steady>=12&&drained>=5&&width>0&&height>0&&server!=null&&mc.isLocalServer()
                &&server.getWorldData().getLevelName().equals(world),"reef setup");
        settings=readSettings();
        result.addProperty("schema",1);
        result.addProperty("world",world);
        result.addProperty("profile",mc.gameDirectory.toPath().toAbsolutePath().normalize().getFileName().toString());
        result.addProperty("seed",seed);
        result.addProperty("view",REEF.name());
        result.addProperty("jvmStartMs",ManagementFactory.getRuntimeMXBean().getStartTime());
        result.addProperty("stable",steady);result.addProperty("idle",drained);
        result.add("settings",settings);
        validate();
        log("REEF_WARM world="+world+" steady="+steady+" idle="+drained+" hidden="+hidden+
                " focused="+focused+" width="+width+" height="+height+" cap="+limit+" vsync="+vsync);
        clock=new AtlasSmokeReefClock(System.nanoTime());
    }
    private JsonObject readSettings(){
        var o=mc.options;var v=new JsonObject();
        v.addProperty("gpu",GlUtil.getRenderer());v.addProperty("vendor",GlUtil.getVendor());
        v.addProperty("gl",GlUtil.getOpenGLVersion());v.addProperty("cpu",GlUtil.getCpuInfo());
        v.addProperty("java",System.getProperty("java.runtime.version"));
        v.addProperty("processors",Runtime.getRuntime().availableProcessors());
        v.addProperty("heapBytes",Runtime.getRuntime().maxMemory());
        v.addProperty("width",width);v.addProperty("height",height);v.addProperty("hidden",hidden);
        v.addProperty("focused",focused);v.addProperty("vsync",vsync);v.addProperty("cap",limit);
        v.addProperty("fov",fov);v.addProperty("distance",o.getEffectiveRenderDistance());
        v.addProperty("simulation",o.simulationDistance().get());v.addProperty("clouds",o.getCloudsType().name());
        v.addProperty("graphics",o.graphicsMode().get().name());v.addProperty("mipmaps",o.mipmapLevels().get());
        v.addProperty("particles",o.particles().get().name());
        v.addProperty("packs",String.join(",",mc.getResourcePackRepository().getSelectedIds()));
        return v;
    }
    private void validate(){
        check(mc.level==level&&mc.player==player&&player.isAlive()&&mc.getSingleplayerServer()==server
                &&mc.getCurrentServer()==null&&mc.getCameraEntity()==player&&mc.screen==null&&mc.getOverlay()==null
                &&mc.isRunning()&&!mc.noRender&&!mc.isPaused()&&server.isRunning(),"paused or changed reef world");
        var w=mc.getWindow();var o=mc.options;
        check(w.getWindow()==window&&w.getWidth()==width&&w.getHeight()==height&&w.getFramerateLimit()==limit
                &&mc.getMainRenderTarget().viewWidth==width&&mc.getMainRenderTarget().viewHeight==height
                &&!attr(GLFW_ICONIFIED)&&attr(GLFW_VISIBLE)!=hidden&&attr(GLFW_FOCUSED)==focused,"reef window changed");
        check(o.hideGui&&o.getCameraType()==CameraType.FIRST_PERSON&&o.fov().get()==fov&&o.enableVsync().get()==vsync
                &&o.renderDistance().get()==6&&o.getEffectiveRenderDistance()==6&&o.simulationDistance().get()==6
                &&o.getCloudsType()==CloudStatus.OFF,"reef settings changed");
        check(player.getAbilities().flying&&player.distanceToSqr(REEF.x(),REEF.y(),REEF.z())<.0001
                &&Math.abs(player.getXRot()-REEF.pitch())<.01&&Math.abs(player.getYRot()-REEF.yaw())<.01
                &&Math.floorMod(level.getDayTime(),24000L)==REEF.time()&&AtlasSmokeWeather.ready(mc,REEF),
                "reef camera or weather changed");
    }
    void tick(){
        validate();
        int n=mc.levelRenderer.countRenderedChunks();
        check(n>0,"blank reef frame");
        minimum=Math.min(minimum,n);maximum=Math.max(maximum,n);
    }
    boolean frame(){
        long now=System.nanoTime();
        validate();
        if(clock.ready(now)){
            result.addProperty("startMs",System.currentTimeMillis());
            serverStart=server.getTickCount();
            worldStart=level.getGameTime();
        }
        if(!clock.stamp(now))return false;
        result.addProperty("endMs",System.currentTimeMillis());
        long worldTicks=level.getGameTime()-worldStart;
        int serverTicks=server.getTickCount()-serverStart;
        check(worldTicks>0&&serverTicks>0&&maximum>=minimum&&settings.equals(readSettings()),"invalid reef settings or clock");
        var s=clock.summary();
        result.addProperty("worldTicks",worldTicks);result.addProperty("serverTicks",serverTicks);
        result.addProperty("minSections",minimum);result.addProperty("maxSections",maximum);
        result.addProperty("durationNs",s.ns());result.addProperty("warmNs",s.warmNs());
        result.addProperty("n",s.n());result.addProperty("meanMs",s.meanMs());
        result.addProperty("p50Ms",s.p50Ms());result.addProperty("p95Ms",s.p95Ms());result.addProperty("p99Ms",s.p99Ms());
        result.addProperty("maxMs",s.maxMs());result.addProperty("averageFps",s.averageFps());
        result.addProperty("slowOnePctFps",s.slowOnePctFps());
        JsonArray frames=new JsonArray(s.n());
        for(long ns:clock.samples())frames.add(ns);
        result.add("framesNs",frames);
        String hash;
        try{
            byte[] output=result.toString().getBytes(StandardCharsets.UTF_8);
            Files.write(mc.gameDirectory.toPath().resolve("reef-frames.json"),output,StandardOpenOption.CREATE_NEW);
            hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(output));
        }catch(Exception e){throw new IllegalStateException("reef sample file",e);}
        log(String.format(Locale.ROOT,"REEF_RESULT world=%s n=%d elapsedNs=%d worldTicks=%d serverTicks=%d "+
                "meanMs=%.5f p50Ms=%.5f p95Ms=%.5f p99Ms=%.5f maxMs=%.5f averageFps=%.3f slowOnePctFps=%.3f sha256=%s",
                world,s.n(),s.ns(),worldTicks,serverTicks,s.meanMs(),s.p50Ms(),s.p95Ms(),s.p99Ms(),s.maxMs(),
                s.averageFps(),s.slowOnePctFps(),hash));
        return true;
    }
}
