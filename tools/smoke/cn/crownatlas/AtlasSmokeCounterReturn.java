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
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;

/** Camera moves between two markets. No access to entity creation, saved
 * ledger mutation or tickets. The last camera stays put across a real quit. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCounterReturn {
    private static final List<String> ROWS=List.of("sky_retail_guard","sky_retail_enter",
            "sky_retail_away","sky_retail_back","sky_retail_resume");
    private static volatile AtlasSmokeCounterReturn current;
    private enum State { OBSERVE, QUIT, LOAD, FINISH }
    private volatile State state=State.OBSERVE;
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final UUID owner;
    private final Thread old;
    private volatile RuntimeException fault;
    private volatile int actor,eligible,visible,work,first;
    private volatile double walked;
    private volatile boolean ready;
    private final Map<String,Integer> bodies=new HashMap<>();
    private final Set<Integer> prior=new HashSet<>();
    private volatile int row=-1;
    private Vec3 origin,saved;
    private int savedPause,age,held,look,shots,loadTicks;
    private boolean clicked;
    private CompletableFuture<Boolean> image;

    static boolean matches(AtlasSmokeViews.View view){return ROWS.contains(view.name());}
    static void begin(ServerPlayer p,AtlasSmokeField.Mark mark,Path save,String name,long seed){
        check(mark!=null&&!mark.flying(),"invalid market camera");
        if(current==null)current=new AtlasSmokeCounterReturn(p,save,name,seed);
        var r=current;
        r.verify(p);
        int n=ROWS.indexOf(mark.view().name());
        check(n==r.row+1,"use counterreturn alone");
        r.origin=mark.position();
        if(n==2||n==3)r.reset();
        r.age=r.held=r.look=r.shots=r.eligible=r.visible=r.work=0;
        r.ready=false;r.image=null;r.walked=0;r.row=n;
    }
    private void reset(){
        prior.addAll(bodies.values());bodies.clear();
        actor=eligible=visible=work=first=0;ready=false;
    }
    private AtlasSmokeCounterReturn(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        marker=save.resolve(".atlas-counter-return");
        owner=p.getUUID();old=Thread.currentThread();
        token=scratch+" "+owner+" "+UUID.randomUUID();
        verify(p);
        check(save.getParent().endsWith("saves")&&save.getParent().getParent().getParent().endsWith(".localbuild")
                &&save.getParent().getParent().getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")
                &&scratch.matches("AtlasQA-[0-9a-f-]{36}")&&save.getFileName().toString().equals(scratch),
                "only fresh QA worlds");
        try{
            check(save.equals(save.toRealPath()),"redirected world");
            Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private void verify(ServerPlayer p){
        var host=p.getServer();
        check(host!=null&&host.isSingleplayerOwner(p.getGameProfile())&&host.getPlayerCount()==1&&
                host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                host.getWorldData().getLevelName().equals(scratch)&&host.overworld().getSeed()==seed&&
                p.serverLevel()==host.overworld()&&owner.equals(p.getUUID())&&p.isAlive(),"wrong market world");
    }
    private void identity(Minecraft mc)throws IOException{
        var root=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(root.equals(root.toRealPath())&&root.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())
                &&root.resolve("saves").resolve(scratch).equals(save)&&save.equals(save.toRealPath())
                &&Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&Files.size(marker)==token.length()&&
                token.equals(Files.readString(marker)),"lost market marker");
    }
    private void disk(Minecraft mc)throws IOException{
        identity(mc);
        check(!DirectoryLock.isLocked(save),"market still saving");
        try(var paths=Files.walk(save)){
            check(paths.noneMatch(Files::isSymbolicLink),"redirect in market world");
        }
        var data=NbtIo.readCompressed(save.resolve("level.dat").toFile()).getCompound("Data");
        check(scratch.equals(data.getString("LevelName"))&&seed==data.getCompound("WorldGenSettings").getLong("seed")
                &&owner.equals(data.getCompound("Player").getUUID("UUID")),"wrong owner on disk");
        var file=save.resolve("data/crownatlas_street_life_v1.dat");
        check(file.equals(file.toRealPath())&&Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS),"no saved market");
        var stalls=NbtIo.readCompressed(file.toFile()).getCompound("data").getCompound("stalls");
        for(int town:new int[]{2,39})for(int i=0;i<3;i++)
            check(stalls.getCompound("stall/"+town+"/"+i).contains("x"),"keeper not persisted "+town+"/"+i);
        var a=stalls.getCompound("stall/2/1");
        saved=new Vec3(a.getDouble("x"),a.getDouble("y"),a.getDouble("z"));
        savedPause=a.getInt("pause");
        check(a.getString("shift").equals("DAY")&&a.getInt("node")==CounterFolk.member("stall/2/1").counter()
                &&savedPause>60&&saved.distanceToSqr(origin)<9,"wrong saved feet or short pause "+a);
        log("COUNTER_DISK feet="+saved+" remaining="+savedPause+" age="+(data.getLong("Time")-a.getLong("lastPresent")));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void observe(TickEvent.ServerTickEvent e){
        var r=current;
        if(r==null||e.phase!=TickEvent.Phase.END||r.fault!=null||r.row<0||r.state==State.QUIT)return;
        try{
            var p=e.getServer().getPlayerList().getPlayer(r.owner);
            if(p!=null)r.measure(p);
        }catch(RuntimeException x){r.fault=x;}
    }
    private void measure(ServerPlayer p){
        var level=p.serverLevel();
        boolean loading=state==State.LOAD||state==State.FINISH;
        int town=row==2?39:2;
        String id="stall/"+town+"/1";
        var seen=new HashSet<String>();
        Wayfarer focus=null;
        for(var e:level.getAllEntities())if(e instanceof Wayfarer a&&a.identity().startsWith("stall/")){
            String key=a.identity();
            check(seen.add(key)&&a.isAlive()&&a.getUUID().equals(Wayfarer.stableId(level,key))&&
                    level.getEntity(a.getUUID())==a,"duplicate or unstable market UUID "+key);
            if(!key.startsWith("stall/"+town+"/"))continue;
            Integer oldId=bodies.putIfAbsent(key,a.getId());
            check(!prior.contains(a.getId())&&(oldId==null||a.getId()==oldId),"reused or replaced keeper "+key);
            if(key.equals(id))focus=a;
        }
        var b=CounterDistrict.budget(level);
        if(row==0){
            check(focus==null,"fresh keeper materialised in view");
            if(level.isPositionEntityTicking(new BlockPos(-43,161,-1528))&&p.getLookAngle().z<-.8&&
                    StreetLifeGround.visible(level,new Vec3(-42.5,161.75,-1530.5)))eligible++;
            ready=eligible>=48;return;
        }
        check(seen.containsAll(bodies.keySet()),"keeper disappeared at close range "+seen);
        if(row==1)walked=p.position().subtract(origin).horizontalDistance();
        boolean ticking=loading&&level.isPositionEntityTicking(BlockPos.containing(saved));
        if(loading){
            loadTicks++;
            if(loadTicks==1||eligible==0&&ticking||loadTicks%20==0&&first==0)
                log("COUNTER_LOAD tick="+loadTicks+" clock="+level.getGameTime()+" playerTick="+p.tickCount+
                        " ticking="+ticking+" loaded="+level.getChunkSource().hasChunk(
                                ((int)Math.floor(saved.x))>>4,((int)Math.floor(saved.z))>>4)+
                        " footing="+(ticking?StreetLifeGround.resume(level,saved):null)+" "+b);
            check(loadTicks<100||first!=0,"street never ready on rejoin "+b);
            check(p.position().distanceToSqr(origin)<.001&&p.getLookAngle().z<-.8,"changed position or gaze on load");
            if(focus!=null&&first==0){
                first=eligible+1;
                check(focus.position().distanceToSqr(saved)<.001,"resume moved merchant "+focus.position());
                var live=new net.minecraft.nbt.CompoundTag();
                StreetLife.counters(level).write(live);
                int left=live.getCompound("stalls").getCompound(id).getInt("pause");
                check(ticking&&left==savedPause,"clock advanced during reload "+left+" / "+savedPause);
                log("COUNTER_RESTORE first="+first+" loadTicks="+loadTicks+" remaining="+left+" playerTick="+p.tickCount+
                        " entity="+focus.getId()+" at="+focus.position());
            }
        }
        if(focus!=null){
            actor=focus.getId();
            if(p.hasLineOfSight(focus)&&p.getLookAngle().dot(focus.getEyePosition().subtract(p.getEyePosition()).normalize())>.83)
                visible++;
            work=focus.activity()==Wayfarer.Activity.WORK?work+1:0;
        }
        if(loading?ticking:level.isPositionEntityTicking(row==2?new BlockPos(-12307,83,11655):new BlockPos(-43,161,-1528)))
            eligible++;
        if(loading&&eligible>12)check(first>0&&first<=10,"keeper missing on load "+b);
        if(b.live()!=3||seen.size()!=3||b.districts()!=1||bodies.size()!=3){
            check(!ready&&eligible<90,"missing or extra market bodies "+seen+" "+b);return;
        }
        int made=loading?3:3*Math.min(row,3);
        check(b.made()==made&&b.retired()==made-3&&b.peak()==3,"market churn "+b);
        if(!ready)log("COUNTER_READY row="+row+" elapsed="+eligible+" load="+loading+" "+b);
        ready=true;
    }
    static boolean drive(Minecraft mc){
        var r=current;
        check(r!=null,"missing return control");
        try{return r.advance(mc);}catch(IOException e){throw new UncheckedIOException(e);}
    }
    private boolean picture(Minecraft mc,String key)throws IOException{
        if(image==null){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=dir.resolve("atlas-"+key+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"existing return image");
            var savedImage=image=new CompletableFuture<Boolean>();
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    msg->savedImage.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        if(!image.isDone())return false;
        check(image.join(),"return image failed");
        shots++;image=null;return true;
    }
    private boolean advance(Minecraft mc)throws IOException{
        if(fault!=null)throw fault;
        check(++age<1850,"counter timeout "+row+" "+state+" visible="+visible+" work="+work+" walked="+walked+" eligible="+eligible);
        if(state==State.QUIT){
            if(old.isAlive()||mc.getSingleplayerServer()!=null||mc.player!=null||mc.level!=null||
                    mc.getOverlay()!=null||age<15)return false;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"not at menu");
            disk(mc);reset();age=look=0;state=State.LOAD;
            mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
            return false;
        }
        if(state==State.LOAD&&!clicked&&mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null&&
                mc.screen instanceof ConfirmScreen prompt&&prompt.getTitle().equals(
                        Component.translatable("selectWorld.backupQuestion.experimental"))){
            identity(mc);
            for(var child:prompt.children())if(child instanceof Button b&&b.active&&b.visible&&
                    b.getMessage().equals(CommonComponents.GUI_PROCEED)){
                clicked=true;b.onPress();return false;
            }
        }
        if(mc.screen!=null||mc.getOverlay()!=null||mc.level==null||mc.player==null||mc.isPaused()||!ready)return false;
        if(row==0)return picture(mc,ROWS.get(row));
        if(!(mc.level.getEntity(actor) instanceof Wayfarer a))return false;
        check(a.identity().equals("stall/"+(row==2?39:2)+"/1"),"wrong client keeper");
        var ids=new HashSet<String>();
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&w.identity().startsWith("stall/"))
            check(ids.add(w.identity()),"duplicate client keeper "+w.identity());
        if(ids.size()!=3)return false;
        if(row==1&&held<16){
            mc.player.setYRot(0);mc.player.setYHeadRot(0);mc.player.setXRot(4);
            mc.options.keyUp.setDown(true);held++;return false;
        }
        mc.options.keyUp.setDown(false);
        if(row==1&&walked<2)return false;
        if(row!=4){
            var d=a.getEyePosition().subtract(mc.player.getEyePosition());
            float yaw=(float)Math.toDegrees(Math.atan2(-d.x,d.z));
            mc.player.setYRot(yaw);mc.player.setYHeadRot(yaw);
            mc.player.setXRot((float)Math.toDegrees(Math.atan2(-d.y+.42,d.horizontalDistance())));
        }else{
            check(mc.player.position().distanceToSqr(origin)<.001&&mc.player.getLookAngle().z<-.8,
                    "client view moved across reload");
            if(a.activity()!=Wayfarer.Activity.WORK||work<6||work>55&&state==State.OBSERVE)return false;
        }
        if(++look<10||visible<5)return false;
        if(!picture(mc,ROWS.get(row)+(state==State.LOAD?"_loaded":"")))return false;
        if(row!=4)return true;
        if(state==State.LOAD){
            check(first>0&&first<=10&&saved.distanceToSqr(a.position())<.002,"client restored different keeper");
            state=State.FINISH;return true;
        }
        identity(mc);
        check(mc.isLocalServer()&&mc.getCurrentServer()==null,"not local");
        log("COUNTER_QUIT id="+actor+" feet="+a.position()+" visible="+visible+" age="+work);
        state=State.QUIT;age=0;
        mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        return false;
    }
    static int arrive(ServerPlayer p){
        var r=current;r.verify(p);
        if(r.fault!=null)throw r.fault;
        check(r.ready&&r.shots==(r.row==4?2:1),"incomplete return stage");
        check(r.row!=1||r.walked>=2&&r.walked<5,"unmeasured player walk");
        log("COUNTER_VISIT view="+ROWS.get(r.row)+" watched="+r.visible+" walked="+r.walked+" entity="+r.actor+
                " ticks="+r.eligible+" "+CounterDistrict.budget(p.serverLevel()));
        if(r.row==4){
            check(r.state==State.FINISH&&r.first>0&&r.first<=10&&r.visible>=5,"unobserved reload");
            log("COUNTER_RETURN_PASS initial="+r.first+" pauseOnDisk="+r.savedPause+" duplicate=0");
            current=null;
        }
        return r.shots;
    }
}
