package cn.crownatlas;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Runs inside the normal authenticated Rejoin test. Keep moving through
 * the map, mark the wake, load the same save and check both map copies. */
final class AtlasSmokeMapVoyage {
    private enum Stage { WAIT, SHOW, MARK, CLOSE, READY, CHECK, CLEAR, EXIT, FINISHED }
    private Stage stage=Stage.WAIT;
    private int frames,since;
    private double x,z,u,v,peak,openAt,travel;
    private int observed,masked;
    private void observe(Minecraft mc,Windship ship){
        if(!(mc.screen instanceof ChartScreen ui)||ui.view()==null)return;
        var p=mc.player;
        var list=ui.source.symbols();
        boolean own=false;
        for(var s:list){
            if(s.kind()!=ChartScreen.Kind.SHIP&&s.kind()!=ChartScreen.Kind.NPC)continue;
            check(ChartClient.known((int)floor(s.x()),(int)floor(s.z())),"unknown actor fix");
            check(hypot(s.x()-p.getX(),s.z()-p.getZ())<64.01,"remote actor fix");
            if(s.aboard()){
                check(s.kind()==ChartScreen.Kind.SHIP&&!own&&hypot(s.x()-ship.getX(),s.z()-ship.getZ())<.01,
                        "chart points to wrong ship");
                own=true;
            }
        }
        if(!own)return;
        observed++;
        if(ui.view().scale()!=2)return;
        for(var w:mc.level.getEntitiesOfClass(Wayfarer.class,p.getBoundingBox().inflate(15))){
            if(!w.onWindship()||!w.isAlive()||w.distanceToSqr(p)>=225)continue;
            check(list.stream().noneMatch(s->s.kind()==ChartScreen.Kind.NPC&&
                    hypot(s.x()-w.getX(),s.z()-w.getZ())<.01),"hidden deckhand still marked");
            masked++;
        }
    }
    private long clock;
    private volatile BlockPos mark;
    private final java.util.Map<Integer,Long> feet=new java.util.HashMap<>();
    private int[] savedWake;
    private record Stamp(long time,boolean known,boolean quay,BlockPos pin){}
    private volatile Stamp snapshot;
    private boolean restored;

    void sample(ServerPlayer p){
        var pin=mark;
        var home=SeaBerth.start();
        var level=p.serverLevel();
        var job=VoyageBook.get(level).contract(p.getUUID());
        if(job!=null&&job.onDuty()&&level.getEntity(job.id) instanceof Windship ship&&ship.aboard(p)){
            int cell=SurveySheet.key(p.getBlockX(),p.getBlockZ());
            feet.putIfAbsent(cell,level.getGameTime());
        }
        snapshot=new Stamp(p.serverLevel().getGameTime(),pin!=null&&SurveyMap.known(p,pin.getX(),pin.getZ()),
                SurveyMap.known(p,home.getX(),home.getZ()),SurveyMap.pin(p));
    }
    /** Only called after Rejoin authenticates the stopped, current-run
     * scratch world. Reading a mismatched copy must never expose its map. */
    void verifyDisk(Path save,UUID owner) throws IOException{
        var file=save.resolve("data/crownatlas_chart_"+owner+".dat");
        check(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toRealPath().equals(file),
                "missing or redirected survey");
        var tag=NbtIo.readCompressed(file.toFile()).getCompound("data");
        var stored=SurveyMap.read(tag,owner,"minecraft:overworld");
        var home=SeaBerth.start();
        check(!stored.locked()&&mark!=null&&mark.equals(stored.pin())&&
                stored.sheet.known(home.getX(),home.getZ())&&stored.sheet.known(mark.getX(),mark.getZ()),
                "disk chart lost quay or marker");
        savedWake=tag.getIntArray("wake");
        check(savedWake.length>=9&&savedWake.length<=SurveyWake.CAP&&
                java.util.Arrays.equals(savedWake,stored.wake.snapshot()),"lost or truncated sailing trail");
        int first=savedWake[0],prev=first;
        var berth=SailingLane.berth(6);
        check(hypot(SurveySheet.x(first)-berth.x(),SurveySheet.z(first)-berth.z())<12,"trail misses departure");
        long lastTick=-1;
        double maxGap=0;
        for(int dot:savedWake){
            int x=SurveySheet.x(dot),z=SurveySheet.z(dot);
            long at=feet.getOrDefault(dot,-1L);
            check(stored.sheet.known(x,z)&&at>lastTick,"wake not on observed moving deck "+x+","+z);
            if(lastTick>=0){
                double gap=hypot(x-SurveySheet.x(prev),z-SurveySheet.z(prev));
                check(gap>=24&&gap<=32,"unexpected sailing trail spacing "+gap);
                maxGap=max(maxGap,gap);
            }
            lastTick=at;prev=dot;
        }
        double span=hypot(SurveySheet.x(prev)-SurveySheet.x(first),SurveySheet.z(prev)-SurveySheet.z(first));
        check(span>220,"sailing trail did not leave harbour "+span);
        log("MAP_WAKE points="+savedWake.length+" span="+span+" maxGap="+maxGap+" allOnDeck=true");
        var other=SurveyMap.read(tag,UUID.randomUUID(),"minecraft:overworld");
        var nether=SurveyMap.read(tag,owner,"minecraft:the_nether");
        for(var rejected:new SurveyMap[]{other,nether})
            check(rejected.locked()&&rejected.pin()==null&&rejected.wake.empty()&&
                    !rejected.sheet.known(mark.getX(),mark.getZ()),
                    "unrelated owner or dimension obtained chart data");
        log("MAP_DISK pin="+mark+" quayKnown=true ownerMismatchRejected=true dimensionMismatchRejected=true");
    }
    private void next(Stage s){stage=s;since=frames;}
    private void open(Minecraft mc,Windship ship,double progress,Stage target){
        var p=mc.player;
        x=p.getX();z=p.getZ();
        u=ship.frame().u(x,z);v=ship.frame().v(x,z);
        openAt=progress;clock=snapshot.time;
        AtlasSmokeMap.key(mc,GLFW_KEY_M);
        next(target);
    }
    private void track(Minecraft mc,Windship ship){
        var p=mc.player;
        double dx=p.getX(),dz=p.getZ();
        double offset=hypot(ship.frame().u(dx,dz)-u,ship.frame().v(dx,dz)-v);
        peak=max(peak,offset);
        check(p.onGround()&&ship.aboard(p)&&abs(p.getY()-67)<.02&&!p.isPassenger()&&offset<.25&&
                hypot(dx-x,dz-z)<1.55,"chart disrupted deck offset="+offset+" feet="+p.position());
        x=dx;z=dz;
    }
    private ChartScreen chart(Minecraft mc){
        check(mc.screen instanceof ChartScreen,"lost sailing chart "+mc.screen);
        var ui=(ChartScreen)mc.screen;
        var f=ui.view();
        check(!ui.isPauseScreen()&&f!=null&&f.scale()==2,"sailing chart scale or pause "+f);
        // The map follows the interpolated camera, one rendered tick behind.
        check(hypot(f.centerX()-x,f.centerZ()-z)<2.5,"chart lost vessel "+f);
        return ui;
    }

    boolean advance(Minecraft mc,UUID id,double progress,boolean reloaded,BiPredicate<Minecraft,String> photo){
        if((!reloaded&&stage==Stage.READY)||stage==Stage.FINISHED)return true;
        int age=++frames-since;
        check(age<620,"chart passage timeout "+stage+" data="+snapshot+" screen="+mc.screen);
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null||snapshot==null)return false;
        Windship ship=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship w&&w.getUUID().equals(id))ship=w;
        check(ship!=null,"missing ship with chart open");
        observe(mc,ship);
        var r=snapshot;
        if(stage!=Stage.WAIT&&stage!=Stage.READY)track(mc,ship);
        switch(stage){
            case WAIT -> {
                if(progress<35||mc.screen!=null)return false;
                check(ChartClient.pin()==null&&r.pin==null&&r.quay,"unexpected initial survey "+r);
                open(mc,ship,progress,Stage.SHOW);
            }
            case SHOW -> {
                if(age<15||mc.screen==null)return false;
                var ui=chart(mc);
                var pin=new BlockPos(mc.player.getBlockX()-24,0,mc.player.getBlockZ()-28);
                if(!ChartClient.known(pin.getX(),pin.getZ()))return false;
                mark=pin;
                AtlasSmokeMap.click(ui,mark,0);
                next(Stage.MARK);
            }
            case MARK -> {
                chart(mc);
                if(age<40||!r.known||!mark.equals(r.pin)||!mark.equals(ChartClient.pin()))return false;
                if(!photo.test(mc,"map_at_sea"))return false;
                travel=progress-openAt;
                check(travel>6&&r.time-clock>36,"chart stopped voyage");
                log("MAP_SEA pin="+mark+" distanceWhileOpen="+travel+" serverTicks="+(r.time-clock));
                AtlasSmokeMap.key(mc,GLFW_KEY_M);
                next(Stage.CLOSE);
            }
            case CLOSE -> {
                if(age<14)return false;
                check(mc.screen==null&&mark.equals(ChartClient.pin())&&mark.equals(r.pin),"chart survived M");
                next(Stage.READY);
                return true;
            }
            case READY -> {
                if(mc.screen!=null||!mark.equals(ChartClient.pin())||!r.known||!r.quay||!mark.equals(r.pin))return false;
                open(mc,ship,progress,Stage.CHECK);
            }
            case CHECK -> {
                if(age<16||mc.screen==null)return false;
                var ui=chart(mc);
                check(mark.equals(r.pin)&&mark.equals(ChartClient.pin())&&r.known&&
                        ChartClient.known(mark.getX(),mark.getZ()),"lost original chart discoveries");
                for(int dot:savedWake)
                    if(!ChartClient.known(SurveySheet.x(dot),SurveySheet.z(dot)))return false;
                if(!photo.test(mc,"map_reloaded"))return false;
                log("MAP_RESTORE clientKnown="+savedWake.length+" framesAfterReopen="+age);
                restored=true;
                AtlasSmokeMap.click(ui,mc.player.blockPosition(),1);
                next(Stage.CLEAR);
            }
            case CLEAR -> {
                chart(mc);
                if(age<10||r.pin!=null||ChartClient.pin()!=null)return false;
                AtlasSmokeMap.key(mc,GLFW_KEY_M);
                next(Stage.EXIT);
            }
            case EXIT -> {
                if(age<12)return false;
                check(mc.screen==null&&progress>openAt+5,"travel did not resume");
                next(Stage.FINISHED);
                return true;
            }
            default -> {}
        }
        return false;
    }
    void verify(ServerPlayer p){
        var resumed=SurveyMap.get(p).wake.snapshot();
        check(savedWake!=null&&resumed.length>savedWake.length&&
                java.util.Arrays.equals(savedWake,java.util.Arrays.copyOf(resumed,savedWake.length)),
                "sailing history changed or stopped after rejoining");
        check(stage==Stage.FINISHED&&restored&&mark!=null&&SurveyMap.pin(p)==null&&
                SurveyMap.known(p,mark.getX(),mark.getZ()),"incomplete chart rejoin");
        check(observed>8&&masked>0,"lack of charted ship/crew observations");
        log("MAP_SIGHT own="+observed+" hiddenCrewSamples="+masked);
        log("MAP_SEA_END pass=true restored="+mark+" wake="+savedWake.length+"->"+resumed.length+
                " cleared=true distanceWhileOpen="+travel+
                " maxDeckOffset="+peak);
    }
}
