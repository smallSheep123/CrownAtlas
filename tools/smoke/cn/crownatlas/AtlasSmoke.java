package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeField.Walk;
import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.DemoIntroScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Development-only singleplayer QA. Only the same run's authenticated scratch
 * save may be reopened. World creation uses the normal preset registry.
 */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmoke {
    private static final boolean ENABLED=Boolean.getBoolean("atlas.smoke");
    private static volatile AtlasSmoke run;
    private static boolean disabled;
    private final ResourceLocation presetKey;
    private final boolean quayStart,ordinaryMap;
    private final boolean reefPerf,ryeStart;
    private volatile AtlasSmokeRyeRun rye;
    private AtlasSmokeReefPerf reef;
    private final FirstStop doorstep;
    private int quayFrames;
    private enum Stage { TITLE, LOAD, PLAN, TREK, ARRIVE, PLACE, LAND, BOARD, RYE, SETTLE, CAPTURE, WRITE, ARM, WALK, BRAKE, CHECK, LEAVE, CLEAR, DRAIN, END }
    static void log(String s){System.out.println("[ATLAS] "+s);}
    static void check(boolean test,String why){if(!test)throw new IllegalStateException(why);}

    private final Minecraft mc;
    private final AtlasSmokeSeries series;
    private final int job;
    private Thread departing;
    private final long seed;
    private final int distance;
    private final String scratch="AtlasQA-"+UUID.randomUUID();
    private final Path save;
    private final ArrayList<View> plan;
    private final boolean auto;
    private Stage stage=Stage.TITLE;
    private int index,age,total,errors,pictures,routes,skipped,frames,settled,ready,ssFrames,stops;
    private int hoverRetries,extraShots;
    private int lastSections=-1,steady,drained,loaded,expected;
    private AtlasSmokeFrame shot;
    private double maxStride;
    private Vec3 previous;
    private Mark mark;
    private Path file;
    private boolean ending;
    private volatile Class<?> generator;
    private volatile Walk walk;
    private volatile AtlasSmokeBoat boat;
    private volatile AtlasSmokeTrek trek;
    private AtlasSmokeLake crossing;
    private AtlasSmokeFilm film;
    private CompletableFuture<?> reply;
    private CompletableFuture<String> image;

    private AtlasSmoke(Minecraft mc,Path folder,AtlasSmokeSeries series,int job) throws IOException {
        this.series=series;
        this.job=job;
        if(series!=null)log("SERIES_BEGIN route="+series.get(job).name()+" world="+scratch);
        this.mc=mc;
        seed=Long.parseLong(System.getProperty("atlas.seed","143748"));
        int configured=AtlasSmokeViews.ticks(System.getProperty("atlas.distance","10"),3,32);
        Path saves=mc.getLevelSource().getBaseDir().toRealPath();
        check(saves.equals(folder.resolve("saves")),"external saves directory");
        save=saves.resolve(scratch);
        check(Files.notExists(save,LinkOption.NOFOLLOW_LINKS),"scratch world already exists");
        var packs=mc.getResourcePackRepository();
        AtlasSmokeRoof.inspect(mc);
        AtlasSmokeGrades.inspect(mc);
        AtlasSmokeCliffs.inspect(mc);
        AtlasSmokeNets.inspect(mc);
        boolean listed=packs.getAvailableIds().contains(CrownAtlas.WEAVE);
        boolean active=packs.getSelectedIds().contains(CrownAtlas.WEAVE);
        var clay=mc.getResourceManager().getResource(ResourceLocation.tryParse("minecraft:textures/block/bricks.png"));
        String source=clay.orElseThrow().sourcePackId();
        log("WEAVE available="+listed+" active="+active+" brickSource="+source);
        check(listed&&active==Boolean.getBoolean("atlas.weave")&&active==source.equals(CrownAtlas.WEAVE),
                "optional resource pack mismatch");
        plan=new ArrayList<>(series==null?AtlasSmokeViews.read(System.getProperty("atlas.views")):series.get(job).views());
        reefPerf=AtlasSmokeReefPerf.select(folder,plan,configured,series!=null);
        boolean shortRoad=plan.size()==1&&AtlasSmokeRoadFace.shortView(plan.get(0));
        distance=shortRoad?5:configured;
        quayStart=plan.size()==1&&switch(plan.get(0).name()){
            case "berth_block","bill_salt","berth_salt","berth_risk","berth_rejoin","coastal_pay","coastal_watch","coastal_resume","offing_helm","offing_hand","offing_passage","offing_parry","offing_cover","offing_defeat","offing_crate","offing_resume",
                    "mooring_drift","mooring_skiff","freight_delivery","freight_pair","freight_salt","helm_posts","voyage_death","rejoin_salt","map_ground","map_history","map_voyage","crew_rejoin","hook_return" -> true;
            default -> false;
        };
        ordinaryMap=plan.size()==1&&plan.get(0).name().equals("map_other");
        doorstep=quayStart?FirstStop.SALT:plan.size()!=1?null:switch(plan.get(0).name()){
            case "sailmaker_market","sailmaker_round" -> FirstStop.FROST;
            case "sky_mail_street" -> FirstStop.REED;
            default -> AtlasSmokeRyeRun.doorstep(plan.get(0).name());
        };
        presetKey=ResourceLocation.tryParse(ordinaryMap?"minecraft:normal":doorstep==null?"crownatlas:main":"crownatlas:"+doorstep.id);
        ryeStart=plan.size()==1&&AtlasSmokePreflight.fromMain(plan.get(0).name());
        auto=!ryeStart&&doorstep==null&&!ordinaryMap&&plan.stream().noneMatch(v->v.walk()>0||v.trek());
        mc.options.onboardAccessibility=false;
        mc.options.pauseOnLostFocus=false;
        mc.options.tutorialStep=TutorialSteps.NONE;
        mc.getTutorial().setStep(TutorialSteps.NONE);
        mc.options.cloudStatus().set(CloudStatus.OFF);
        mc.options.renderDistance().set(distance);
        mc.options.simulationDistance().set(shortRoad?5:6);
        if(ryeStart||plan.stream().anyMatch(View::trek))mc.options.autoJump().set(false);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
        log("BEGIN world="+scratch+" seed="+seed+" preset="+presetKey+" distance="+distance+
                " simulation="+mc.options.simulationDistance().get()+" autoJump="+mc.options.autoJump().get()+
                " table="+plan.size()+" probe="+auto+" game="+folder);
    }
    private static boolean folder(Path p){
        return p.getParent()!=null&&p.getParent().endsWith(".localbuild")&&
                p.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?");
    }
    private boolean ours(){
        var server=mc.getSingleplayerServer();
        return server!=null&&server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save);
    }
    private void world(){
        check(mc.level==null&&mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null,
                "refusing to replace an active game");
        check(Files.notExists(save,LinkOption.NOFOLLOW_LINKS),"fresh directory unavailable");
        if(ryeStart&&AtlasSmokePreflight.PACKET_CALL.equals(plan.get(0).name()))
            AtlasSmokePacketCall.arm(save,scratch,seed);
        if(series!=null&&plan.size()==1&&AtlasSmokeVoyage.matches(plan.get(0)))
            AtlasSmokeVoyage.fresh(mc,plan.get(0).name());
        var mode=ryeStart&&AtlasSmokePreflight.survival(plan.get(0).name())?
                GameType.SURVIVAL:GameType.ADVENTURE;
        var difficulty=ryeStart&&(mode==GameType.SURVIVAL||plan.get(0).name().equals("rye_battle")||
                plan.get(0).name().equals("rye_slain")||plan.get(0).name().equals("rye_bow")||
                plan.get(0).name().equals("rye_rearm")||plan.get(0).name().equals("rye_guard")||
                plan.get(0).name().equals("rye_lane")||plan.get(0).name().equals("regional_wild"))?Difficulty.NORMAL:Difficulty.PEACEFUL;
        var settings=new LevelSettings(scratch,mode,false,difficulty,false,
                new GameRules(),WorldDataConfiguration.DEFAULT);
        next(Stage.LOAD);
        mc.createWorldOpenFlows().createFreshLevel(scratch,settings,new WorldOptions(seed,false,false),access->{
            var preset=access.registryOrThrow(Registries.WORLD_PRESET).get(presetKey);
            check(preset!=null,"missing preset "+presetKey);
            var dimensions=preset.createWorldDimensions();
            Class<?> type=dimensions.overworld().getClass();
            check(type.getSimpleName().equals(ordinaryMap?"NoiseBasedChunkGenerator":"MapGenerator"),
                    "unexpected preset generator "+type.getName());
            generator=type;
            return dimensions;
        });
    }
    private void next(Stage s){stage=s;age=0;}
    private <V> void server(Stage awaiting,Function<ServerPlayer,V> action){
        check(ours()&&mc.player!=null,"lost QA world");
        var id=mc.player.getUUID();
        var host=mc.getSingleplayerServer();
        reply=CompletableFuture.supplyAsync(()->{
            var p=host.getPlayerList().getPlayer(id);
            check(p!=null&&host.isSingleplayerOwner(p.getGameProfile())&&host.getPlayerCount()==1&&
                    host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                    host.getWorldData().getLevelName().equals(scratch)&&p.level()==host.overworld()&&
                    host.overworld().getSeed()==seed&&p.isAlive(),"not the requested singleplayer scratch world");
            var actual=host.overworld().getChunkSource().getGenerator().getClass();
            check(actual==generator,"wrong runtime generator "+actual);
            return action.apply(p);
        },host);
        next(awaiting);
    }
    private void begin(){
        if(doorstep!=null){
            check(quayFrames>0,"spawn never reached the client");
            log(doorstep.name()+"_VIEW initial="+mc.player.getYRot()+" pitch="+mc.player.getXRot()+
                    " unsteeredFrames="+quayFrames);
        }
        String prefix="spawn-probe";
        int k=0;
        for(var v:plan)if(v.name().startsWith(prefix))k++;
        String key=k==0?prefix:prefix+"-"+scratch.substring(8,16);
        server(Stage.PLAN,p->{
            log("PRESET confirmed="+presetKey+" class="+generator.getName());
            if(plan.size()!=1||!AtlasSmokeCoastal.matches(plan.get(0))&&!AtlasSmokeBerth.matches(plan.get(0))&&
                    !plan.get(0).name().equals("bill_salt")&&!plan.get(0).name().equals("berth_block")&&
                    !AtlasSmokePreflight.naturalClock(plan.get(0).name()))AtlasSmokeField.configure(p);
            if(plan.size()==1&&plan.get(0).trek()){
                trek=new AtlasSmokeTrek(p);
                return null;
            }
            return auto?AtlasSmokeField.nearSpawn(p,100,key):null;
        });
    }
    private void place(){
        if(index>=plan.size()){
            check((routes>0||skipped>0)&&pictures==plan.size()-skipped+routes+extraShots,"incomplete walk or photo count");
            finish();return;
        }
        hoverRetries=0;
        View view=plan.get(index);
        mc.options.hideGui=view.hide();
        release();
        server(Stage.LAND,p->{
            if(ryeStart)return AtlasSmokeRyeRun.origin(p,view);
            if(ordinaryMap)return new Mark(view,p.position(),AtlasSmokeField.ground(p.serverLevel(),p.getX(),p.getZ()),false);
            if(doorstep==null){
                var at=AtlasSmokeField.place(p,AtlasSmokeRoadFolk.choose(p,view));
                if(AtlasSmokeRations.matches(view))AtlasSmokeRations.begin(p,at);
                if(AtlasSmokeCounterErrand.matches(view))AtlasSmokeCounterErrand.begin(p,at);
                if(AtlasSmokeThrough.matches(view))AtlasSmokeThrough.begin(p,at);
                if(AtlasSmokeNorth.matches(view))AtlasSmokeNorth.begin(p,at);
                if(AtlasSmokeNorthGate.matches(view))AtlasSmokeNorthGate.begin(p,at);
                if(AtlasSmokePack.matches(view))AtlasSmokePack.begin(p,at);
                if(AtlasSmokePackTurn.matches(view))AtlasSmokePackTurn.begin(p,at);
                if(AtlasSmokePackBay.matches(view))AtlasSmokePackBay.begin(p,at);
                if(AtlasSmokePackWork.matches(view))AtlasSmokePackWork.begin(p,at);
                if(AtlasSmokeSnowTrade.matches(view))AtlasSmokeSnowTrade.begin(p,at);
                if(AtlasSmokeCounterReturn.matches(view))AtlasSmokeCounterReturn.begin(p,at,save,scratch,seed);
                if(AtlasSmokeBridge.matches(view))AtlasSmokeBridge.begin(p,at);
                return at;
            }
            var level=p.serverLevel();
            var expected=doorstep.feet();
            check(Math.abs(p.getYRot()-doorstep.yaw)<.5,"unexpected server yaw="+p.getYRot());
            check(level.getSharedSpawnPos().equals(expected)&&p.blockPosition().equals(expected)&&
                    p.position().distanceToSqr(view.x(),expected.getY(),view.z())<.01&&p.onGround()&&
                    !p.getAbilities().flying&&p.getBlockStateOn().is(doorstep.quay()?
                            net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS:net.minecraft.world.level.block.Blocks.GRASS_BLOCK),
                    "unexpected original start "+p.position()+" expected "+expected);
            if(!AtlasSmokeCoastal.matches(view)&&!AtlasSmokeBerth.matches(view)&&!view.name().equals("bill_salt")&&
                    !view.name().equals("berth_block"))level.setDayTime(view.time());
            log(doorstep.name()+"_START original="+p.position()+" yaw="+p.getYRot()+" ground="+p.getBlockStateOn());
            var at=new Mark(view,p.position(),AtlasSmokeField.ground(level,p.getX(),p.getZ()),false);
            if(AtlasSmokeHistory.matches(view))AtlasSmokeHistory.begin(p,save,scratch,seed);
            if(AtlasSmokeThrough.matches(view))AtlasSmokeThrough.begin(p,at);
            return at;
        });
    }
    private void release(){
        mc.options.keyUp.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
        mc.options.keyShift.setDown(false);
    }
    private void face(){
        var player=mc.player;
        if(mark.view().name().startsWith("boat_glow_")&&player.isPassenger()){
            // Look across the water while the hull holds its straight heading.
            var s=LakeSpot.ALL[Integer.parseInt(mark.view().name().substring(10))-1];
            float look=(float)-Math.toDegrees(Math.atan2(s.x+.5-player.getX(),s.z+.5-player.getZ()));
            player.setYRot(look);player.setYHeadRot(look);
            player.setXRot(mark.view().pitch());return;
        }
        if(ending&&mark.view().crossing()){
            player.setYRot(-180);player.setYHeadRot(-180);
            player.setXRot(9);return;
        }
        player.setYRot(mark.view().yaw());player.setYHeadRot(mark.view().yaw());
        player.setXRot(mark.view().pitch());
    }
    private boolean live(){
        return mc.level!=null&&mc.player!=null&&mc.screen==null&&mc.getOverlay()==null&&
                mc.level.dimension()==Level.OVERWORLD&&mc.player.isAlive()&&!mc.isPaused();
    }
    private void coverage(){
        int radius=distance;
        expected=loaded=0;
        var chunk=mc.player.chunkPosition();
        for(int i=-radius;i<=radius;i++)for(int j=-radius;j<=radius;j++){
            if(i*i+j*j>radius*radius)continue;
            expected++;
            // ClientLevel.hasChunk always answers true in this version.
            // Ask for a real entry without the fallback empty chunk.
            if(mc.level.getChunkSource().getChunk(chunk.x+i,chunk.z+j,ChunkStatus.FULL,false)!=null)loaded++;
        }
    }
    private AtlasSmokeBill bill;
    private void settle(){
        if(mark.view().name().equals("bill_salt")){
            if(bill==null){
                if(!live()||!mc.player.onGround())return;
                bill=new AtlasSmokeBill(mc,save,scratch,seed);
            }
            if(bill.drive(mc)){
                release();
                server(Stage.ARRIVE,bill::verify);
            }
            return;
        }
        // The driver may temporarily have no client world during a real
        // save and rejoin. It owns recovery before any access to mc.player.
        var escort=rye;
        if(escort!=null){
            if(escort.drive(mc)){
                release();
                server(Stage.ARRIVE,escort::verify);
            }
            return;
        }
        if(AtlasSmokeSnowTrade.matches(mark.view())){
            if(AtlasSmokeSnowTrade.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokeSnowTrade::arrive);
            }
            return;
        }
        if(AtlasSmokeCounterReturn.matches(mark.view())){
            if(AtlasSmokeCounterReturn.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokeCounterReturn::arrive);
            }
            return;
        }
        if(AtlasSmokeHistory.matches(mark.view())){
            if(AtlasSmokeHistory.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokeHistory::arrive);
            }
            return;
        }
        if(AtlasSmokeBridge.matches(mark.view())){
            if(AtlasSmokeBridge.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokeBridge::arrive);
            }
            return;
        }
        if(AtlasSmokePackWork.matches(mark.view())){
            if(AtlasSmokePackWork.drive(mc,save,scratch,seed)){
                release();
                server(Stage.ARRIVE,AtlasSmokePackWork::arrive);
            }
            return;
        }
        if(AtlasSmokePackBay.matches(mark.view())){
            if(AtlasSmokePackBay.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokePackBay::arrive);
            }
            return;
        }
        if(AtlasSmokePackTurn.matches(mark.view())){
            if(AtlasSmokePackTurn.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokePackTurn::arrive);
            }
            return;
        }
        if(AtlasSmokePack.matches(mark.view())){
            if(AtlasSmokePack.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokePack::arrive);
            }
            return;
        }
        if(AtlasSmokeRations.matches(mark.view())){
            if(AtlasSmokeRations.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokeRations::arrive);
            }
            return;
        }
        if(AtlasSmokeCounterErrand.matches(mark.view())){
            if(AtlasSmokeCounterErrand.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokeCounterErrand::arrive);
            }
            return;
        }
        if(AtlasSmokeNorthGate.matches(mark.view())){
            if(AtlasSmokeNorthGate.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokeNorthGate::arrive);
            }
            return;
        }
        if(AtlasSmokeNorth.matches(mark.view())){
            if(AtlasSmokeNorth.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokeNorth::arrive);
            }
            return;
        }
        if(AtlasSmokeThrough.matches(mark.view())){
            if(AtlasSmokeThrough.drive(mc)){
                release();
                server(Stage.ARRIVE,AtlasSmokeThrough::arrive);
            }
            return;
        }
        if(AtlasSmokeRidgeHerb.matches(mark.view())){
            if(AtlasSmokeRidgeHerb.drive(mc,mark)){
                release();
                server(Stage.ARRIVE,AtlasSmokeRidgeHerb::arrive);
            }
            return;
        }
        if(AtlasSmokeRoadFace.matches(mark.view())){
            if(AtlasSmokeRoadFace.drive(mc,mark)){
                release();
                server(Stage.ARRIVE,AtlasSmokeRoadFace::arrive);
            }
            return;
        }
        if(AtlasSmokeRoadReturn.waiting(mc,mark,save,scratch,seed))return;
        if(AtlasSmokeRelay.matches(mark.view())){
            if(AtlasSmokeRelay.drive(mc,mark,save,scratch,seed)){
                release();
                server(Stage.ARRIVE,AtlasSmokeRelay::arrive);
            }
            return;
        }
        if(AtlasSmokeMap.matches(mark.view())){
            if(AtlasSmokeMap.drive(mc,mark,save,scratch,seed)){
                release();
                server(Stage.ARRIVE,AtlasSmokeMap::arrive);
            }
            return;
        }
        if(AtlasSmokeSaltStreet.matches(mark.view())){
            if(AtlasSmokeSaltStreet.drive(mc,mark)){
                release();
                server(Stage.ARRIVE,AtlasSmokeSaltStreet::arrive);
            }
            return;
        }
        if(mark.view().name().equals("berth_block")){
            if(AtlasSmokeBerthBlock.drive(mc,save,scratch,seed)){
                release();
                server(Stage.ARRIVE,AtlasSmokeBerthBlock::arrive);
            }
            return;
        }
        if(AtlasSmokeBerth.matches(mark.view())){
            if(AtlasSmokeBerth.drive(mc,mark.view(),save,scratch,seed)){
                release();
                server(Stage.ARRIVE,AtlasSmokeBerth::arrive);
            }
            return;
        }
        if(AtlasSmokeCoastal.matches(mark.view())){
            if(AtlasSmokeCoastal.drive(mc,mark.view(),save,scratch,seed)){
                release();
                server(Stage.ARRIVE,AtlasSmokeCoastal::arrive);
            }
            return;
        }
        if(AtlasSmokeRejoin.matches(mark.view())){
            if(AtlasSmokeRejoin.drive(mc,mark,save,scratch,seed)){
                release();
                server(Stage.ARRIVE,AtlasSmokeRejoin::arrive);
            }
            return;
        }
        if(AtlasSmokeCounters.dialogue(mc,mark.view()))return;
        if(AtlasSmokeSight.viewing(mc,mark.view()))return;
        if(AtlasSmokeMarketLife.dialogue(mc,mark.view()))return;
        if(AtlasSmokePierWatch.dialogue(mc,mark.view()))return;
        if(AtlasSmokeTalk.settle(mc,mark.view()))return;
        if(AtlasSmokeHelm.matches(mark.view())){
            if(AtlasSmokeHelm.drive(mc,mark)){
                release();
                server(Stage.ARRIVE,AtlasSmokeHelm::arrive);
            }
            return;
        }
        // The rescue driver signs on as captain and uses the
        // boarding line through the same non-pausing panel as the helm.
        if(AtlasSmokeRescue.matches(mark.view())){
            if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return;
            if(AtlasSmokeRescue.drive(mc,mark)){
                release();
                server(Stage.ARRIVE,AtlasSmokeRescue::arrive);
            }
            return;
        }
        if(!live()&&!((AtlasSmokeEscort.matches(mark.view().name())&&mc.screen instanceof SailClientPanel||
                mark.view().name().equals("voyage_guest")&&mc.screen instanceof TravellerClient.Conversation)&&
                mc.player!=null&&mc.level!=null&&mc.getOverlay()==null&&!mc.isPaused()))return;
        if(AtlasSmokeVoyage.matches(mark.view())){
            if(AtlasSmokeVoyage.drive(mc,mark)){
                release();
                server(Stage.ARRIVE,AtlasSmokeVoyage::arrive);
            }
            return;
        }
        face();
        int sections=mc.levelRenderer.countRenderedChunks();
        int effective=mc.options.getEffectiveRenderDistance();
        if(age%10==1)coverage();
        var p=mc.player;
        boolean place=ending||(boat==null?p.position().distanceToSqr(mark.position())<.04:
                boat.atLaunch(p));
        boolean flight=boat!=null?boat.aboard(p)&&!p.getAbilities().flying:
                mark.flying()?p.getAbilities().flying:p.onGround()&&!p.getAbilities().flying;
        if(boat!=null)check(age<200||flight,"lost boat before screenshot");
        // On the first FREE CAMERA one late spawn/ground packet can clear
        // creative flight. Re-establish only the unrecorded, static camera.
        // Never recover a walk, rowing run or measured arrival.
        if(age>80&&boat==null&&!ending&&mark.flying()&&mark.view().walk()==0&&(!place||!flight)){
            check(++hoverRetries<=2,"static camera lost flight "+mark.view().name());
            var fixed=mark;
            log("CAMERA_RETRY view="+fixed.view().name()+" retry="+hoverRetries);
            server(Stage.LAND,player->{
                var at=fixed.position();
                player.teleportTo(player.serverLevel(),at.x,at.y,at.z,fixed.view().yaw(),fixed.view().pitch());
                player.setDeltaMovement(Vec3.ZERO);
                player.getAbilities().flying=true;
                player.onUpdateAbilities();
                player.resetFallDistance();
                return fixed;
            });
            return;
        }
        long sun=Math.floorMod(mc.level.getDayTime(),24000L);
        // The frozen-time packet encodes 0 ticks as -1, which becomes 1 on the client.
        boolean sky=AtlasSmokePreflight.naturalClock(mark.view().name())?
                mc.level.getDayTime()==mc.level.getGameTime():sun==mark.view().time()||mark.view().time()==0&&sun==1;
        boolean full=loaded==expected&&expected>0&&effective>=distance;
        if(age%240==0)log("WAIT view="+mark.view().name()+" t="+age+" xyz="+p.position()+" grounded="+p.onGround()+
                " flight="+p.getAbilities().flying+" sky="+mc.level.getDayTime()+" radius="+effective+
                " chunks="+loaded+"/"+expected+" sections="+sections+" stable="+steady+" ready="+ready+
                " idle="+drained+" "+mc.levelRenderer.getChunkStatistics());
        if(!place||!flight||!sky||!full||sections<1||!AtlasSmokeWeather.ready(mc,mark.view())||
                !AtlasSmokeLife.ready(mark.view())||!AtlasSmokePorts.ready(mark.view())||!AtlasSmokePortWorkday.ready(mark.view())||
                !AtlasSmokeRoadBudget.ready(mc,mark.view())||
                !AtlasSmokeFootTraffic.ready(mark.view())||!AtlasSmokeStreetViews.ready(mc,mark.view().name())||
                !AtlasSmokeCounters.ready(mc,mark.view())||
                !AtlasSmokeMarketLife.ready(mc,mark.view())||!AtlasSmokeLamps.ready(mc,mark.view())||!AtlasSmokeGreen.ready(mc,mark.view())||!AtlasSmokeRoadFolk.ready(mc,mark.view())){
            ready=steady=drained=0;ssFrames=frames;return;
        }
        if(mark.view().boat()&&boat==null){
            var at=mark;
            server(Stage.BOARD,player->new AtlasSmokeBoat(player,at));
            return;
        }
        // After a large jump or a climb out of a building the old visibility
        // graph can hide sections until the next camera move. Revisit it once
        // at the final position with all the surrounding chunk data available.
        if(++ready==1)mc.levelRenderer.needsUpdate();
        if(Math.abs(lastSections-sections)<=Math.max(2,sections/500))steady++;else steady=0;
        lastSections=sections;
        if(!reefPerf)shot.sample(mc.levelRenderer,age,frames-ssFrames,ready,settled,steady,
                !ending&&boat==null&&mark.view().walk()==0);
        drained=mc.levelRenderer.hasRenderedAllChunks()?drained+1:0;
        if(ready<settled||frames-ssFrames<10)return;
        if(steady<12||drained<5){
            if(reefPerf&&AtlasSmokeReefPerf.target(mark.view()))return;
            // Animated fluids may keep scheduling small updates. Limit the
            // additional wait to ten seconds and flag this frame for review.
            if(ready<settled+200)return;
            if(reefPerf||shot.review())log("RENDER_REVIEW view="+mark.view().name()+" stable="+steady+" idle="+drained+
                    " "+mc.levelRenderer.getChunkStatistics());
        }
        if(!reefPerf)shot.gate(age,steady<12||drained<5);
        check(mc.options.getCloudsType()==CloudStatus.OFF,"cloud rendering reenabled");
        if(!ending){
            if(!AtlasSmokePortGulls.framed(mark.view().name()))return;
            if(!AtlasSmokeCounters.framed(mc,mark.view()))return;
            if(!AtlasSmokeSight.framed(mc,mark.view()))return;
            if(!AtlasSmokePierWatch.framed(mc,mark.view()))return;
            AtlasSmokeCliffs.exposure(mc,mark.view().name());
            AtlasSmokeRoadNotes.width(mark.view().name());
            AtlasSmokeWeather.inspect(mc,mark.view());
        }
        log("READY view="+mark.view().name()+" xyz="+p.position()+" time="+mc.level.getDayTime()+
                " F1="+mc.options.hideGui+" radius="+effective+" clouds=OFF chunks="+loaded+"/"+expected+
                " rendered="+sections+" waited="+age+" fps="+mc.getFps()+" idle="+drained);
        if(reefPerf&&AtlasSmokeReefPerf.target(mark.view())){
            coverage();
            check(loaded==113&&expected==113,"incomplete initial reef");
            reef=new AtlasSmokeReefPerf(mc,scratch,seed,steady,drained);
        }
        if(!reefPerf)shot.accepted(age,total);
        if(ryeStart){
            server(Stage.RYE,serverPlayer->new AtlasSmokeRyeRun(serverPlayer,mark,save,scratch,seed));
            return;
        }
        next(Stage.CAPTURE);
    }
    private void waitForScene(boolean end){
        if(!reefPerf)shot=new AtlasSmokeFrame();
        ending=end;ready=steady=drained=expected=loaded=0;ssFrames=frames;lastSections=-1;
        settled=end?32:mark.view().settle();
        next(Stage.SETTLE);
    }
    private void render(){
        frames++;
        if(film!=null&&live()&&ours()&&(stage==Stage.TREK||mark!=null&&mark.view().crossing()))
            film.sample(mc,stage.name());
        if(stage==Stage.TREK&&trek!=null&&live()&&ours()){trek.render(mc);return;}
        if(stage==Stage.WALK&&crossing!=null&&live()&&ours()){crossing.render(mc);return;}
        if(stage==Stage.CAPTURE&&reef!=null){
            if(!reef.frame())return;
            reef=null;
        }
        if(stage!=Stage.CAPTURE||!live()||!ours())return;
        String name="atlas-"+mark.view().name()+(ending?"-end":"");
        var folder=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
        check(!Files.isSymbolicLink(folder),"redirected screenshot directory");
        file=folder.resolve(name+".png");
        if(Files.exists(file,LinkOption.NOFOLLOW_LINKS))
            file=folder.resolve(name+"-"+scratch.substring(8,16)+"-"+index+".png");
        check(Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"screenshot already exists "+file);
        image=new CompletableFuture<>();
        if(!reefPerf)shot.snapped(total);
        next(Stage.WRITE);
        Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                message->image.complete(message.getString()));
    }
    private void saved() throws IOException {
        if(!image.isDone())return;
        String message=image.join();
        check(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&Files.size(file)>100,
                "screenshot failed "+message);
        pictures++;
        if(!reefPerf)log(shot.report(mark.view().name(),ending,total));
        log("SHOT view="+mark.view().name()+" end="+ending+" file="+file);
        if(!ending&&mark.view().walk()>0){
            var start=mark;
            server(Stage.ARM,p->{
                if(boat==null)walk=new Walk(p,start);else boat.begin(p);
                return true;
            });
        }else if(boat!=null)next(Stage.LEAVE);
        else{index++;next(Stage.PLACE);}
    }
    private void drive(){
        check(live()&&ours()&&!mc.player.getAbilities().flying&&
                (boat==null?!mc.player.isPassenger():boat.aboard(mc.player)),"travel interrupted");
        face();
        var p=mc.player;
        double shift=p.position().subtract(previous).horizontalDistance();
        maxStride=Math.max(maxStride,shift);previous=p.position();
        if(mark.view().crossing()){
            if(crossing==null)crossing=new AtlasSmokeLake();
            if(crossing.drive(mc)){release();crossing=null;next(Stage.BRAKE);}
            return;
        }
        if(age>mark.view().walk()){
            release();next(Stage.BRAKE);return;
        }
        boolean climb=boat==null&&p.onGround()&&p.horizontalCollision;
        if(climb)stops++;
        mc.options.keyUp.setDown(true);
        mc.options.keyJump.setDown(climb);
    }
    private void tick() throws IOException {
        age++;total++;
        check(age<(mark!=null&&(AtlasSmokeVoyage.matches(mark.view())||AtlasSmokeCoastalPay.matches(mark.view()))?160000:ryeStart&&stage==Stage.SETTLE?(plan.get(0).name().equals("regional_estate")?30000:
                plan.get(0).name().equals(AtlasSmokePreflight.SEED_RELAY)?36000:
                plan.get(0).name().equals(AtlasSmokePreflight.BIRCH_OFFICE)?36000:
                plan.get(0).name().equals(AtlasSmokePreflight.BIRCH_AID)?36000:
                plan.get(0).name().equals(AtlasSmokePreflight.CANVAS_RELAY)?45000:
                plan.get(0).name().equals(AtlasSmokePreflight.RALLY_RELAY)?59000:
                plan.get(0).name().equals(AtlasSmokePreflight.RALLY)?31000:
                plan.get(0).name().equals(AtlasSmokePreflight.SAND_SUPPLY)?30000:
                AtlasSmokePreflight.naturalClock(plan.get(0).name())||plan.get(0).name().equals("regional_skiff_island")||plan.get(0).name().equals("regional_front_captain")||plan.get(0).name().equals("regional_lake_wings")?24000:16400):stage==Stage.TREK||crossing!=null?18000:7200)+(stage==Stage.SETTLE?settled:0),"timeout "+stage+" row="+index+" screen="+mc.screen);
        if(stage==Stage.DRAIN){
            if(departing.isAlive()||mc.getSingleplayerServer()!=null||mc.level!=null||
                    mc.player!=null||mc.getOverlay()!=null)return;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"not at the independent world boundary");
            var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
            check(folder(home)&&home.equals(home.toRealPath())&&save.equals(home.resolve("saves").resolve(scratch))&&
                    save.equals(save.toRealPath())&&Files.isRegularFile(save.resolve("level.dat"),LinkOption.NOFOLLOW_LINKS)&&
                    Files.isRegularFile(save.resolve("session.lock"),LinkOption.NOFOLLOW_LINKS)&&
                    !net.minecraft.util.DirectoryLock.isLocked(save),"previous scratch world is not cleanly closed");
            log("SERIES_CLOSED world="+scratch);
            run=new AtlasSmoke(mc,home,series,job+1);
            return;
        }
        if(stage==Stage.TITLE){
            if(mc.screen instanceof AccessibilityOnboardingScreen)mc.setScreen(new TitleScreen());
            if(age>=35&&mc.screen instanceof TitleScreen&&mc.getOverlay()==null)world();
            return;
        }
        if(mc.getSingleplayerServer()!=null)check(ours(),"unexpected world change");
        if(mc.screen instanceof DemoIntroScreen&&ours()){mc.screen.onClose();return;}
        mc.getToasts().clear();
        if(reply!=null&&!reply.isDone())return;
        switch(stage){
            case LOAD->{
                // Check every frame at the actual pier before any survey walk,
                // camera placement, or controller can rotate the player.
                if(doorstep!=null&&mc.player!=null&&doorstep.feet().equals(mc.player.blockPosition())){
                    check(Math.abs(net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot()-doorstep.yaw))<.5,
                            "unexpected unsteered client yaw="+mc.player.getYRot()+" frame="+quayFrames);
                    quayFrames++;
                }
                if(live()&&mc.player.tickCount>=100)begin();
                else if(age%200==0)log("LOADING age="+age+" screen="+mc.screen);
            }
            case PLAN->{
                var initial=reply.join();
                if(Boolean.getBoolean("atlas.film")){
                    check(trek!=null||plan.size()==1&&plan.get(0).crossing(),"unexpected film route");
                    film=new AtlasSmokeFilm(mc);
                }
                if(trek==null&&auto)plan.add(0,(View)initial);
                next(trek==null?Stage.PLACE:Stage.TREK);
            }
            case TREK->{
                if(trek.drive(mc)){
                    release();
                    server(Stage.ARRIVE,trek::arrive);
                }
            }
            case ARRIVE->{
                // A continuous spawn trek owns its whole world. Individual
                // ship/interaction rows must not swallow later survey rows.
                int count=(Integer)reply.join();
                rye=null;
                check(count>=1,"missing survey evidence");
                pictures+=count;
                extraShots+=count-2;
                routes++;
                if(trek!=null){
                    trek=null;
                    finish();
                }else{
                    log("ROW_DONE row="+(index+1)+" view="+mark.view().name());
                    index++;
                    next(Stage.PLACE);
                }
            }
            case PLACE->place();
            case LAND->{
                mark=(Mark)reply.join();
                if(mark!=null)waitForScene(false);
                else{
                    errors++;skipped++;
                    log("SKIP row="+(index+1)+" view="+plan.get(index).name()+" invalid position");
                    index++;next(Stage.PLACE);
                }
            }
            case BOARD->{boat=(AtlasSmokeBoat)reply.join();waitForScene(false);}
            case RYE->{rye=(AtlasSmokeRyeRun)reply.join();next(Stage.SETTLE);}
            case SETTLE->settle();
            case CAPTURE->{
                if(reef!=null){
                    reef.tick();
                    if(age%20==1){
                        coverage();
                        check(loaded==113&&expected==113,"reef lost a chunk");
                    }
                }
            }
            case WRITE->saved();
            case ARM->{reply.join();previous=mc.player.position();maxStride=0;stops=0;next(Stage.WALK);}
            case WALK->drive();
            case BRAKE->{
                release();
                if(age>=14)server(Stage.CHECK,p->{
                    if(boat!=null)return boat.finish(p);
                    var measured=walk;walk=null;
                    check(measured!=null&&measured.walker==p,"walker changed");
                    return measured.finish();
                });
            }
            case CHECK->{
                routes++;
                boolean pass=(Boolean)reply.join()&&maxStride<1.05;
                if(!pass)errors++;
                log("INPUT view="+mark.view().name()+" pass="+pass+" maxClientStep="+maxStride+" jumps="+stops);
                waitForScene(true);
            }
            case LEAVE->{
                check(live()&&age<80,"cannot leave boat with shift");
                if(mc.player.isPassenger())mc.options.keyShift.setDown(true);
                else{
                    release();
                    if((mark.view().name().startsWith("boat_home_")||mark.view().crossing())&&age<14)return;
                    server(Stage.CLEAR,p->{boat.leave(p);return true;});
                }
            }
            case CLEAR->{reply.join();boat=null;index++;next(Stage.PLACE);}
            default->{}
        }
    }
    private void finish(){
        if(film!=null){film.finish();film=null;}
        next(Stage.END);
        release();
        log("ATLAS_END errors="+errors+" world="+scratch+" views="+plan.size()+" walks="+routes+
                " shots="+pictures+" ticks="+total+" skipped="+skipped);
        if(series!=null&&errors==0&&skipped==0){
            if(job+1<series.size()){
                check(ours()&&live()&&mc.isLocalServer()&&mc.getCurrentServer()==null,"unsafe series disconnect");
                departing=mc.getSingleplayerServer().getRunningThread();
                mc.level.disconnect();
                mc.clearLevel();
                mc.setScreen(new TitleScreen());
                next(Stage.DRAIN);
                return;
            }
            log("SERIES_END worlds="+series.size());
        }
        disabled=true;
        mc.stop();
    }
    private static void fail(Minecraft mc,Throwable error){
        disabled=true;
        log("ATLAS_END errors=1 stage="+(run==null?"INIT":run.stage)+" reason="+error);
        error.printStackTrace();
        if(run!=null&&run.ours())run.release();
        if((mc.level==null&&mc.getSingleplayerServer()==null)||(run!=null&&run.ours()))mc.stop();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void escortDeath(net.minecraftforge.event.entity.living.LivingDeathEvent e){
        var current=run;
        var escort=current==null?null:current.rye;
        if(ENABLED&&!disabled&&escort!=null&&!e.isCanceled()&&e.getEntity() instanceof ServerPlayer p&&
                e.getSource().getEntity() instanceof RoadFighter f&&(e.getSource().getDirectEntity()==f||
                e.getSource().getDirectEntity() instanceof net.minecraft.world.entity.projectile.Arrow arrow&&arrow.getOwner()==f))
            escort.fallen(p,f);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void playerTick(TickEvent.PlayerTickEvent e){
        if(!ENABLED||e.phase!=TickEvent.Phase.END||!(e.player instanceof ServerPlayer))return;
        var current=run;
        var escort=current==null?null:current.rye;
        if(escort!=null&&!disabled&&!escort.atServerEnd())escort.sample((ServerPlayer)e.player);
        var measure=current==null?null:current.walk;
        if(measure!=null&&e.player==measure.walker)measure.step();
        var journey=current==null?null:current.trek;
        if(journey!=null)journey.record((ServerPlayer)e.player);
        var voyage=current==null?null:current.boat;
        if(voyage!=null)voyage.step((ServerPlayer)e.player);
    }
    @SubscribeEvent
    public static void tickCost(TickEvent.ServerTickEvent e){
        if(!ENABLED||disabled||run==null)return;
        // PlayerTickEvent.END fires inside ServerPlayer.doTick, before
        // ServerGamePacketListenerImpl restores the passenger's seat.
        // Sample the actual end-of-tick position with the same tolerances.
        var trip=run.rye;
        if(e.phase==TickEvent.Phase.END&&trip!=null&&trip.atServerEnd())
            for(var p:e.getServer().getPlayerList().getPlayers())trip.sample(p);
        var journey=run.trek;
        if(journey!=null)journey.tick(e.phase==TickEvent.Phase.START);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void renderTick(TickEvent.RenderTickEvent e){
        if(!ENABLED||disabled||run==null||e.phase!=TickEvent.Phase.END)return;
        try{run.render();}catch(RuntimeException|AssertionError ex){fail(Minecraft.getInstance(),ex);}
    }
    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent e){
        if(!ENABLED||disabled||e.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getInstance();
        try{
            if(run==null){
                var location=mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if(!folder(location)||!folder(location.toRealPath())||mc.level!=null||
                        mc.getSingleplayerServer()!=null||mc.getCurrentServer()!=null){
                    disabled=true;log("REFUSED smoke must start in an isolated .localbuild/atlas-qa directory");return;
                }
                var home=location.toRealPath();
                var series=AtlasSmokeSeries.open(home,System.getProperty("atlas.views"),
                        System.getProperty("atlas.nextWorld"),Boolean.getBoolean("atlas.film"));
                run=new AtlasSmoke(mc,home,series,0);
            }
            run.tick();
        }catch(IOException|RuntimeException|AssertionError ex){fail(mc,ex);}
    }
}
