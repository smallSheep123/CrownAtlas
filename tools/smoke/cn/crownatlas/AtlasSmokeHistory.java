package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHistorySamples.PAGES;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** In-process disconnect and normal disk reload of one marked fresh QA world.
 * No selection from the save list. Read-only probes observe both queues and
 * the actual paint gate. All requests and data frames go through the mod. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeHistory {
    private static volatile AtlasSmokeHistory current;
    static boolean matches(AtlasSmokeViews.View v){return v.name().equals("map_history");}
    static void begin(ServerPlayer p,Path save,String scratch,long seed){
        check(current==null,"history already active");
        current=new AtlasSmokeHistory(p,save,scratch,seed);
    }
    static boolean drive(Minecraft mc){
        check(current!=null,"use map_history alone");
        try{return current.advance(mc);}catch(IOException e){throw new UncheckedIOException(e);}
    }
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final UUID owner;
    private final Vec3 origin;
    private final Thread oldServer;
    private enum Stage { FRESH, MENU, LOAD, OPEN, READING, CLOSED }
    private volatile Stage phase=Stage.FRESH;
    private volatile RuntimeException failed;
    private volatile int remaining=PAGES,paired,sendTicks;
    private volatile long startNanos,serverNanos;
    private SurveyMap snapshot;
    private int age,clientTicks,firstPages=-1,frames,redraws,lastPages,quiet,arrivalPages=-1;
    private long firstNanos,allNanos;
    private boolean accepted,paint;
    private ChartView viewport;
    private ChartPaper paper;
    private SurveySheet sheet;
    private CompletableFuture<Boolean> picture;
    private AtlasSmokeHistory(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        marker=save.resolve(".atlas-history");
        owner=p.getUUID();origin=p.position();
        token=scratch+" "+owner+" "+UUID.randomUUID();
        oldServer=Thread.currentThread();
        verify(p);
        check(save.getParent().endsWith("saves")&&save.getParent().getParent().getParent().endsWith(".localbuild")
                &&save.getParent().getParent().getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")
                &&scratch.matches("AtlasQA-[0-9a-f-]{36}")&&save.getFileName().toString().equals(scratch)
                &&p.blockPosition().equals(FirstStop.SALT.feet()),"only a new salt QA world");
        try{
            check(save.equals(save.toRealPath()),"redirected world");
            Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
        }catch(IOException e){throw new UncheckedIOException(e);}
        var map=SurveyMap.get(p);
        int cells=AtlasSmokeHistorySamples.fill(map);
        log("HISTORY_BEGIN pages="+map.sheet.pages.size()+" cells="+cells+" points="+map.wake.snapshot().length);
    }
    private void verify(ServerPlayer p){
        var host=p.getServer();
        check(host!=null&&host.isSingleplayerOwner(p.getGameProfile())&&host.getPlayerCount()==1&&
                host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                host.getWorldData().getLevelName().equals(scratch)&&host.overworld().getSeed()==seed&&
                p.serverLevel()==host.overworld()&&owner.equals(p.getUUID())&&p.isAlive()&&SurveyMap.available(p)&&
                p.position().distanceToSqr(origin)<.0001,"different world, owner or position");
    }
    private void identity(Minecraft mc)throws IOException{
        var root=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(root.equals(root.toRealPath())&&root.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())
                &&root.resolve("saves").resolve(scratch).equals(save)&&save.equals(save.toRealPath())
                &&Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&Files.size(marker)==token.length()&&
                token.equals(Files.readString(marker)),"lost history marker");
    }
    private void disk(Minecraft mc)throws IOException{
        identity(mc);
        check(!DirectoryLock.isLocked(save),"world still locked");
        try(var paths=Files.walk(save)){
            check(paths.noneMatch(Files::isSymbolicLink),"redirect in QA world");
        }
        var file=save.resolve("data/crownatlas_chart_"+owner+".dat");
        check(file.equals(file.toRealPath())&&Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS),"missing chart");
        var data=NbtIo.readCompressed(save.resolve("level.dat").toFile()).getCompound("Data");
        check(scratch.equals(data.getString("LevelName"))&&seed==data.getCompound("WorldGenSettings").getLong("seed")
                &&owner.equals(data.getCompound("Player").getUUID("UUID")),"wrong world on disk");
        var tag=NbtIo.readCompressed(file.toFile()).getCompound("data");
        snapshot=SurveyMap.read(tag,owner,"minecraft:overworld");
        check(!snapshot.locked()&&snapshot.sheet.pages.size()==PAGES&&snapshot.wake.snapshot().length>=500,"bad saved chart");
    }
    private static Object inspect(Object instance,String key){
        try{
            var type=instance instanceof Class<?> c?c:instance.getClass();
            var field=type.getDeclaredField(key);field.setAccessible(true);
            return field.get(instance instanceof Class<?>?null:instance);
        }catch(ReflectiveOperationException e){throw new IllegalStateException("missing chart probe "+key,e);}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void observe(TickEvent.ServerTickEvent e){
        var h=current;
        if(h==null||h.phase.ordinal()<Stage.LOAD.ordinal()||e.phase!=TickEvent.Phase.END||h.failed!=null||h.remaining==0)return;
        try{
            var p=e.getServer().getPlayerList().getPlayer(h.owner);
            if(p==null)return;
            var survey=((Map<?,?>)inspect(SurveyWalk.class,"active")).get(p);
            if(survey==null)return;
            if(h.startNanos==0){h.verify(p);h.startNanos=System.nanoTime();}
            int left=((Deque<?>)inspect(survey,"oldPages")).size();
            int count=h.remaining-left;
            check(count==1||count==2&&h.sendTicks!=0,"unexpected historical burst "+count);
            if(count==2)h.paired++;
            h.sendTicks++;
            if(left==0)h.serverNanos=System.nanoTime();
            h.remaining=left;
        }catch(RuntimeException error){h.failed=error;}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void before(ScreenEvent.Render.Pre e){
        var h=current;
        if(h==null||h.failed!=null||!(e.getScreen() instanceof ChartScreen ui))return;
        try{
            if(h.viewport==null){
                h.viewport=ui.view();
                h.paper=(ChartPaper)inspect(ui.source,"paper");
                h.sheet=(SurveySheet)inspect(ui.source,"sheet");
                h.firstPages=h.sheet.pages.size();
                h.firstNanos=System.nanoTime();
                check(h.viewport.scale()==1&&h.firstPages>0&&h.firstPages<PAGES-8,"no live history stream at first frame");
            }
            check(h.viewport.equals(ui.view())&&ui.source.valid(),"moving viewport");
            h.paint=(boolean)inspect(h.paper,"dirty");
        }catch(RuntimeException error){h.failed=error;}
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void after(ScreenEvent.Render.Post e){
        var h=current;
        if(h==null||h.failed!=null||!(e.getScreen() instanceof ChartScreen ui))return;
        try{
            check(h.viewport.equals(ui.view())&&!(boolean)inspect(h.paper,"dirty")&&
                    inspect(h.paper,"texture")!=null,"paper did not render");
            h.frames++;
            if(h.paint)h.redraws++;
            int count=h.sheet.pages.size();
            check(count>=h.lastPages&&count<=PAGES,"sheet replaced");
            if(count==PAGES&&h.allNanos==0)h.allNanos=System.nanoTime();
            h.lastPages=count;
        }catch(RuntimeException error){h.failed=error;}
    }
    private int visiblePages(){
        int left=(int)inspect(paper,"lastX"),top=(int)inspect(paper,"lastZ");
        int width=(int)inspect(paper,"width"),height=(int)inspect(paper,"height");
        int unit=(int)inspect(paper,"step"),n=0;
        for(var entry:sheet.pages.entrySet()){
            int k=entry.getKey(),x=SurveySheet.x(k)<<7,z=SurveySheet.z(k)<<7;
            var cells=entry.getValue().cells;
            for(int i=0;i<cells.length;i++)if(cells[i]!=0&&
                    ChartPaper.affected(x+4*(i&31),z+4*(i>>5),left,top,width,height,unit)){
                n++;break;
            }
        }
        return n;
    }
    private void compare(ChartScreen ui){
        var course=(int[])inspect(ui.source,"course");
        check(Arrays.equals(course,snapshot.wake.snapshot()),"sailing trail changed");
        for(var entry:snapshot.sheet.pages.entrySet()){
            var got=sheet.page(entry.getKey());
            check(got!=null&&Arrays.equals(entry.getValue().cells,got.cells),"different swatches "+entry.getKey());
        }
    }
    private void change(Stage next){phase=next;age=0;}
    private boolean advance(Minecraft mc)throws IOException{
        if(failed!=null)throw failed;
        check(++age<1800,"map history timeout "+phase+" left="+remaining+" screen="+mc.screen);
        switch(phase){
            case FRESH -> {
                if(mc.screen!=null||mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
                identity(mc);
                check(mc.isLocalServer()&&mc.getCurrentServer()==null,"not local");
                change(Stage.MENU);
                mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
            }
            case MENU -> {
                if(oldServer.isAlive()||mc.getSingleplayerServer()!=null||mc.player!=null||mc.level!=null||
                        mc.getOverlay()!=null||age<15)return false;
                check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"not at menu");
                disk(mc);change(Stage.LOAD);
                mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
            }
            case LOAD -> {
                if(!accepted&&mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null&&
                        mc.screen instanceof ConfirmScreen prompt&&prompt.getTitle().equals(
                                Component.translatable("selectWorld.backupQuestion.experimental"))){
                    identity(mc);
                    for(var child:prompt.children())if(child instanceof Button b&&b.active&&b.visible&&
                            b.getMessage().equals(CommonComponents.GUI_PROCEED)){
                        accepted=true;b.onPress();return false;
                    }
                }
                if(mc.screen!=null||mc.player==null||mc.level==null||mc.getOverlay()!=null||
                        !ChartClient.known(mc.player.getBlockX(),mc.player.getBlockZ()))return false;
                check(mc.isLocalServer()&&owner.equals(mc.player.getUUID())&&mc.player.position().distanceToSqr(origin)<.0001,
                        "changed player at reload");
                AtlasSmokeMap.key(mc,GLFW_KEY_M);change(Stage.OPEN);
            }
            case OPEN -> {
                if(!(mc.screen instanceof ChartScreen)||frames<1)return false;
                change(Stage.READING);
            }
            case READING -> {
                check(mc.screen instanceof ChartScreen&&!mc.isPaused()&&mc.player.position().distanceToSqr(origin)<.0001,
                        "M paused or moved the player");
                clientTicks++;
                if(lastPages!=PAGES||remaining!=0)return false;
                if(quiet++==0)arrivalPages=redraws;
                if(quiet<24)return false;
                check(redraws==arrivalPages,"idle view is still uploading");
                if(picture==null){
                    compare((ChartScreen)mc.screen);
                    var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
                    var file=dir.resolve("atlas-map_history.png");
                    check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"existing history image");
                    picture=new CompletableFuture<>();
                    Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                            msg->picture.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
                }
                if(picture.isDone()){
                    check(picture.join(),"history image failed");
                    AtlasSmokeMap.key(mc,GLFW_KEY_M);change(Stage.CLOSED);
                }
            }
            case CLOSED -> {
                check(mc.screen==null,"chart reopened");
                if(age<6)return false;
                int visible=visiblePages();
                check(sendTicks+paired==PAGES&&redraws>=1&&redraws<=visible+1&&redraws*5<PAGES-firstPages,
                        "excess stationary updates "+redraws+" visible="+visible);
                log("HISTORY_PASS pages="+PAGES+" startPages="+firstPages+" paired="+paired+" ticks="+sendTicks+
                        " firstFrameMs="+(firstNanos-startNanos)/1_000_000+" sendMs="+(serverNanos-startNanos)/1_000_000+
                        " visibleMs="+(allNanos-startNanos)/1_000_000+" frames="+frames+" clientTicks="+clientTicks+
                        " viewport="+viewport.width()+"x"+viewport.height()+" visiblePages="+visible+" redraws="+redraws+" idle=0");
                return true;
            }
        }
        return false;
    }
    static int arrive(ServerPlayer p){
        var h=current;
        h.verify(p);
        check(h.phase==Stage.CLOSED&&h.failed==null&&h.remaining==0&&h.lastPages==PAGES,"incomplete chart history");
        current=null;return 1;
    }
}
