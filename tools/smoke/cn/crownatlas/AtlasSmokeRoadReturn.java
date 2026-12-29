package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static cn.crownatlas.AtlasSmoke.*;

/** Fresh QA world only. Move its one real owner to a checked, dry column in
 * the preset's Nether and back. Never spawn, steer or discard a resident,
 * edit blocks, change spawn, force an overworld chunk or write a save. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRoadReturn {
    private static volatile AtlasSmokeRoadReturn active;
    private static final BlockPos REFUGE=new BlockPos(8,128,8);
    private enum Step { BEFORE, EMPTY, BACK, FINISHED }
    private final MinecraftServer host;
    private final ServerLevel home;
    private final UUID owner;
    private final Vec3 start;
    private final float yaw,pitch;
    private final Person courier,worker;
    private ServerLevel away;
    private volatile boolean sawAway,sawBack;
    private volatile RuntimeException failed;
    private volatile Step phase=Step.BEFORE;
    private int ticks,stable,retained,aliveTicks,emptyLive,retiredBefore;
    private boolean lateBody,loaded=true;

    // Run before the usual camera/coverage checks. Those checks refer to
    // overworld coordinates and must not run during a dimension handshake.
    static boolean waiting(Minecraft mc,Mark mark,Path save,String scratch,long seed){
        if(!mark.view().name().equals("sky_roadreturn"))return false;
        if(active==null){
            if(mc.player==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null||
                    !mc.player.onGround()||mc.player.position().distanceToSqr(mark.position())>.01)return true;
            active=new AtlasSmokeRoadReturn(mc,mark,save,scratch,seed);
        }
        var a=active;
        if(a.failed!=null)throw a.failed;
        if(mc.player!=null&&mc.level!=null&&mc.screen==null&&mc.player.getUUID().equals(a.owner)){
            if(a.phase==Step.EMPTY&&mc.level.dimension()==Level.NETHER&&mc.player.onGround()&&
                    mc.player.position().distanceToSqr(Vec3.atBottomCenterOf(REFUGE))<.04)a.sawAway=true;
            if(a.phase==Step.BACK&&mc.level.dimension()==Level.OVERWORLD&&mc.player.onGround()&&
                    mc.player.position().distanceToSqr(a.start)<.04)a.sawBack=true;
        }
        return a.phase!=Step.FINISHED;
    }
    private AtlasSmokeRoadReturn(Minecraft mc,Mark mark,Path save,String scratch,long seed){
        var views=Path.of(System.getProperty("atlas.views",""));
        host=mc.getSingleplayerServer();
        check(Boolean.getBoolean("atlas.smoke")&&views.endsWith("roadreturn.tsv")&&mc.isLocalServer()&&
                host!=null&&host.isSingleplayer()&&mc.getCurrentServer()==null&&
                host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                save.getParent().endsWith("saves")&&save.getParent().getParent().getParent().endsWith(".localbuild")&&
                save.getParent().getParent().getFileName().toString().matches("atlas-qa-[A-Za-z0-9]+")&&
                scratch.matches("AtlasQA-[a-f0-9-]{36}")&&save.endsWith(scratch)&&
                host.getWorldData().getLevelName().equals(scratch)&&host.overworld().getSeed()==seed,
                "roadreturn requires the requested fresh survey");
        home=host.overworld();
        check(home.getChunkSource().getGenerator() instanceof MapGenerator,"wrong home generator");
        owner=mc.player.getUUID();start=mark.position();yaw=mark.view().yaw();pitch=mark.view().pitch();
        courier=new Person(home,GreenWay.id(1));
        worker=new Person(home,GreenWay.GREEN);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void observe(TickEvent.ServerTickEvent e){
        var a=active;
        if(a==null||a.failed!=null||a.phase==Step.FINISHED||a.host!=e.getServer()||
                e.phase!=TickEvent.Phase.END)return;
        try{a.sample();}
        catch(RuntimeException failure){
            try{
                var p=a.host.getPlayerList().getPlayer(a.owner);
                if(a.away!=null&&p!=null&&p.serverLevel()==a.away&&a.host.getPlayerCount()==1&&
                        a.host.isSingleplayerOwner(p.getGameProfile())&&p.isAlive())a.restore(p);
            }catch(RuntimeException recovery){failure.addSuppressed(recovery);}
            a.failed=failure;
        }
    }
    private static final class Person {
        final String key;
        final UUID uuid;
        int body=-1,age,back=-1;
        Vec3 last;
        Person(ServerLevel level,String key){this.key=key;uuid=Wayfarer.stableId(level,key);}
        Wayfarer find(ServerLevel level){
            Wayfarer result=null;
            for(var e:level.getAllEntities())if(e instanceof Wayfarer w&&
                    (w.getUUID().equals(uuid)||w.identity().equals(key))){
                check(result==null&&w.getUUID().equals(uuid)&&w.identity().equals(key)&&w.isAlive()&&
                        level.getEntity(uuid)==w,"duplicate or inconsistent worker "+key);
                result=w;
            }
            return result;
        }
        void remember(Wayfarer w){body=w.getId();age=w.tickCount;last=w.position();}
        int liveTicks(Wayfarer w){return w!=null&&w.getId()==body?w.tickCount-age:0;}
        void returned(Wayfarer w){
            if(back<0){
                back=w.getId();
                log("RETURN_BODY id="+key+" uuid="+uuid+" old="+body+" new="+back+" gap="+last.distanceTo(w.position()));
            }
            check(w.getId()==back&&!w.isInWaterOrBubble(),"unstable return "+key);
        }
    }
    private void prepare(ServerPlayer p){
        var target=host.getLevel(Level.NETHER);
        check(target!=null&&target!=home&&target.dimension()==Level.NETHER&&target.players().isEmpty()&&
                target.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator&&
                target.dimensionType().hasCeiling()&&target.getWorldBorder().isWithinBounds(REFUGE)&&
                !target.isOutsideBuildHeight(REFUGE.above()),"no existing vanilla Nether");
        // Load only this QA landing, deliberately and before moving. Spawn
        // tickets keep the home observation awake without a test-side ticket.
        check(target.getChunkSource().getChunk(0,0,ChunkStatus.FULL,true)!=null&&
                target.getBlockState(REFUGE.below()).is(Blocks.BEDROCK)&&target.isEmptyBlock(REFUGE)&&
                target.isEmptyBlock(REFUGE.above())&&target.getFluidState(REFUGE).isEmpty(),"unsafe Nether roof");
        away=target;
        log("RETURN_LEAVE player="+owner+" start="+start+" road="+courier.body+" worker="+worker.body+
                " destination="+target.dimension().location()+" feet="+REFUGE);
        p.teleportTo(target,8.5,128,8.5,yaw,pitch);
        phase=Step.EMPTY;ticks=stable=0;
    }
    private void restore(ServerPlayer p){
        var root=BlockPos.containing(start);
        check(home.getChunkSource().getChunkNow(root.getX()>>4,root.getZ()>>4)!=null&&
                home.isPositionEntityTicking(root)&&home.isEmptyBlock(root)&&home.isEmptyBlock(root.above())&&
                !home.getBlockState(root.below()).getCollisionShape(home,root.below()).isEmpty(),
                "home landing no longer available");
        p.teleportTo(home,start.x,start.y,start.z,yaw,pitch);
        phase=Step.BACK;ticks=stable=0;
    }
    private void sample(){
        var p=host.getPlayerList().getPlayer(owner);
        check(p!=null&&host.getPlayerCount()==1&&host.isSingleplayerOwner(p.getGameProfile())&&
                p.isAlive()&&!p.isPassenger()&&!p.getAbilities().flying&&
                p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE,"single player required");
        check(++ticks<600,"roundtrip timeout "+phase+" away="+sawAway+" back="+sawBack);
        var a=courier.find(home);var b=worker.find(home);
        var budget=RoadFolk.budget(home);
        check(home.getForcedChunks().isEmpty(),"unexpected force-load");
        switch(phase){
            case BEFORE -> {
                check(p.serverLevel()==home&&p.position().distanceToSqr(start)<.04,"visitor moved");
                if(a==null||b==null||!p.onGround()){stable=0;return;}
                if(++stable<40)return;
                courier.remember(a);worker.remember(b);
                retiredBefore=budget.retired();
                prepare(p);
            }
            case EMPTY -> {
                check(p.serverLevel()==away&&home.players().isEmpty(),"not a playerless world");
                loaded&=home.isPositionEntityTicking(BlockPos.containing(courier.last))&&
                        home.isPositionEntityTicking(BlockPos.containing(worker.last));
                int n=(a==null?0:1)+(b==null?0:1);
                if(ticks>=3){
                    retained=Math.max(retained,n);emptyLive=Math.max(emptyLive,budget.live());
                    aliveTicks=Math.max(aliveTicks,Math.max(courier.liveTicks(a),worker.liveTicks(b)));
                    if(n>0||budget.live()!=0)lateBody=true;
                }
                if(ticks==3||ticks==60||ticks==120)
                    log("RETURN_EMPTY t="+ticks+" residents="+n+" liveRoad="+budget.live()+
                            " oldEntityTicks="+aliveTicks+" homeTicking="+loaded+" awaySeen="+sawAway);
                if(ticks<120||!sawAway||!p.onGround())return;
                check(p.position().distanceToSqr(Vec3.atBottomCenterOf(REFUGE))<.04,"Nether landing changed");
                restore(p);
            }
            case BACK -> {
                check(p.serverLevel()==home&&p.position().distanceToSqr(start)<.04,"did not return");
                if(a!=null)courier.returned(a);
                if(b!=null)worker.returned(b);
                if(a==null||b==null||!sawBack||!p.onGround()){stable=0;return;}
                if(++stable<45)return;
                boolean clean=loaded&&!lateBody&&courier.back!=courier.body&&worker.back!=worker.body&&
                        budget.retired()>retiredBefore&&budget.created()-budget.retired()==budget.live();
                log("RETURN_RESULT pass="+clean+" oldBodies="+retained+" oldTicks="+aliveTicks+
                        " liveAway="+emptyLive+" ticking="+loaded+" awaySeen="+sawAway+" backSeen="+sawBack+
                        " position="+p.position()+" "+budget);
                check(clean,"empty-world actor retention or wrong resume");
                phase=Step.FINISHED;
            }
            default -> {}
        }
    }
}
