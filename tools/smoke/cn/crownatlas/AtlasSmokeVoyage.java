package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;

/** Real forward input from the quay. The only service calls are ordinary
 * versioned orders, delivered on separate integrated-server ticks. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeVoyage {
    private static volatile AtlasSmokeVoyage active;
    static boolean matches(View view){return switch(view.name()){
        case "voyage_salt","voyage_board","voyage_full","voyage_return","voyage_drift","crew_pay","voyage_haul","voyage_guest",
             "rain_voyage_edge","rain_voyage_wash","sky_voyage_wash","rain_voyage_scope","sky_voyage_scope",
             "voyage_passage","voyage_watch","rain_voyage_salt","storm_voyage_watch","voyage_north",
             "voyage_frost","voyage_amber","voyage_escort","voyage_recall","voyage_hooks","voyage_rails" -> true;
        default -> AtlasSmokeFairway.matches(view.name())||AtlasSmokeSounding.matches(view.name());
    };}

    // On the title screen after a normal disconnect. The session handler
    // must have cleared its own manifest. Never replace it or reset the drill.
    static void fresh(Minecraft mc,String view){
        check(active==null&&mc.player==null&&mc.getConnection()==null&&AtlasSmokeHooks.received()==null&&
                SailClientPosts.aimed()==null&&SailClient.toggleReady()&&SailClient.notice().isEmpty()&&
                !mc.options.keyUse.isDown()&&!mc.options.keyUse.consumeClick()&&
                !SailClient.Keys.BOARD.isDown()&&!SailClient.Keys.BOARD.consumeClick(),"leftover voyage input or state");
        log("VOYAGE_FRESH view="+view+" clear=true");
    }
    static boolean drive(Minecraft mc,Mark mark){
        if(active==null){
            if(!mc.player.onGround()||mc.player.position().distanceToSqr(mark.position())>.04)return false;
            active=new AtlasSmokeVoyage(mc,mark.view().name());
        }
        try{return active.advance(mc);}
        catch(RuntimeException e){
            if(active.sounding!=null)AtlasSmokeSounding.release(mc);
            if(active.frames!=null)active.frames.finish("client");
            active.observed=null;
            if(active.wash)mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.keyShift.setDown(false);active.idle.release();throw e;
        }
    }
    static int arrive(ServerPlayer player){
        var run=active;
        active=null;
        return run.verify(player);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST,receiveCanceled=true)
    public static void input(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event){
        var run=active;
        if(run!=null&&run.escort!=null&&event.isUseItem()&&
                event.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND)run.escort.used();
    }
    @SubscribeEvent public static void fairwayLens(net.minecraftforge.client.event.ViewportEvent.ComputeFov event){
        var run=active;
        if(run!=null&&run.fairway!=null)run.fairway.zoom(event);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent event){
        var run=active;
        if(run==null||event.phase!=TickEvent.Phase.END||run.host!=event.getServer()||run.failure!=null)return;
        try{run.record();}catch(RuntimeException e){
            if(run.frames!=null)run.frames.finish("server");
            run.failure=e;
        }
    }

    private enum Leg { PIER, BOARD, DECK, DESTINATION, SIGN, FREIGHT, LAUNCH, CREW, TO_ESCORT, ESCORT_VIEW,
        AFTER_ESCORT, LEGACY, DRILL_CLEARED, WALK, PILOT, RAIL, FAIRWAY, LEAD, POST, DROP, TAKE, TURN, CENTRE,
        HANDOVER, BRAKE, STOP, CONTINUE, RETAKE, RETURN, TRAVEL, SEA,
        TO_RIG, PATCH, TO_BOW, WATCH, TO_DRILL, EXERCISE, SPAR, CROSSING, STORE, DELIVER,
        CLAIM, AGAIN, DISCHARGE, LAND, REFUND, RESELECT, REBOOK, REFUND_AGAIN, ENLIST, CAST_LIGHT,
        PASSENGER, STROLL, OUTLOOK, START_TRIAL, BREAK_TRIAL, ABORTED, DEFEAT, TO_POST, SENTRY }
    private final MinecraftServer host;
    private final UUID player;
    private final float hp;
    private final boolean boardOnly,full,hand,passenger,guard,rain,drift,storm,north,frost,amber;
    private int strolls;
    private double strollMetres,priorV;
    private int stormTicks;
    private final AtlasSmokeDrift idle=new AtlasSmokeDrift();
    private final AtlasSmokeSpar spar=new AtlasSmokeSpar();
    private final ShipWatchProbe watchProbe=new ShipWatchProbe();
    private final DeckFootProbe bindings=new DeckFootProbe();
    private final GuestProbe passengerProbe;
    private final AtlasSmokeGuestTalk conversation;
    private final AtlasSmokeCrew extra;
    private final AtlasSmokeEscort escort;
    private final boolean wash,scope,edge;
    private final AtlasSmokeLegFrame frames;
    private double edgeU,edgeZ,stillDrift;
    private Windship observed;
    private int rendered;
    private static java.lang.reflect.Method positionCamera;
    private int shotPose,held,still;
    private final AtlasSmokeHaul haul;
    private final ShipRecord.Job job;
    private final int from,to;
    private int landing,quarter=1;
    private boolean offloaded,paidOnce,drillPhoto,defeatPhoto;
    private volatile boolean drilled;
    private double arrivedDistance;
    private long wages;
    private long pocket=-1;
    private int paid,refunds;
    private boolean retired;
    private volatile UUID id;
    private volatile SailOrder request;
    private volatile RuntimeException failure;
    private volatile VesselCourse course;
    private volatile int crew;
    private Vec3 serverLast,clientLast;
    private double peak,serverPeak,nearWheel=99,deckWalk;
    private double deckOrigin;
    private int ticks,captures,started,blocked,aboard,steering,orders,dry,stuck;
    private int firstCargo;
    private boolean gangway,stopped,turned;
    private float bearing;
    private Leg leg=Leg.PIER;
    private CompletableFuture<Boolean> saved;

    private final String photoPrefix;
    private final AtlasSmokeFairway fairway;
    private final AtlasSmokeSounding sounding;
    private AtlasSmokeVoyage(Minecraft mc,String mode){
        // A series shares one screenshot directory. Each voyage owns a
        // distinct prefix even for common frames such as pier and deck.
        photoPrefix=System.getProperty("atlas.nextWorld","").isEmpty()?"":"series_"+mode+"_";
        fairway=AtlasSmokeFairway.matches(mode)?new AtlasSmokeFairway(mode):null;
        sounding=AtlasSmokeSounding.matches(mode)?new AtlasSmokeSounding(mode):null;
        passengerProbe=mode.equals("voyage_guest")?new GuestProbe():null;
        conversation=passengerProbe==null?null:new AtlasSmokeGuestTalk();
        scope=mode.endsWith("_voyage_scope");
        edge=mode.equals("rain_voyage_edge");
        wash=scope||edge||mode.endsWith("_voyage_wash");
        frames=wash?new AtlasSmokeLegFrame():null;
        boardOnly=mode.equals("voyage_board");
        haul=mode.equals("voyage_haul")?new AtlasSmokeHaul():null;
        storm=mode.equals("storm_voyage_watch");
        frost=mode.equals("voyage_frost");
        amber=mode.equals("voyage_amber");
        north=mode.equals("voyage_north")||frost||amber;
        escort=AtlasSmokeEscort.matches(mode)?new AtlasSmokeEscort(mode):null;
        passenger=north||mode.equals("voyage_passage");guard=storm||mode.equals("voyage_watch")||escort!=null;rain=storm||mode.startsWith("rain_");
        drift=mode.equals("voyage_drift");
        extra=mode.equals("crew_pay")||sounding!=null&&sounding.full?new AtlasSmokeCrew():null;
        hand=mode.equals("voyage_return")||drift||extra!=null;
        full=mode.equals("voyage_full")||hand||storm||north;
        job=hand||sounding!=null&&sounding.hand?ShipRecord.Job.HAND:guard?ShipRecord.Job.WATCH:passenger?ShipRecord.Job.PASSAGE:ShipRecord.Job.CAPTAIN;
        from=amber?7:frost?5:north?4:storm||sounding!=null&&sounding.full?8:hand?7:6;
        to=amber?8:frost?4:north?5:hand&&sounding==null?6:7;
        host=mc.getSingleplayerServer();player=mc.player.getUUID();hp=mc.player.getHealth();
        clientLast=mc.player.position();
        log("VOYAGE_START feet="+clientLast+" berth="+SailingLane.berth(from)+" service="+from+"->"+to);
    }

    private void record(){
        var p=host.getPlayerList().getPlayer(player);
        check(p!=null&&p.serverLevel()==host.overworld()&&p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE
                &&!p.isPassenger()&&!p.getAbilities().flying&&p.isAlive()&&p.getHealth()>=hp,"invalid traveller");
        var level=p.serverLevel();
        if(serverLast!=null)serverPeak=max(serverPeak,p.position().subtract(serverLast).horizontalDistance());
        serverLast=p.position();
        check(!p.isInWaterOrBubble()&&p.getY()>=65.95,"fell from pier/deck "+serverLast);
        if(level.getBlockCollisions(p,p.getBoundingBox().deflate(.015)).iterator().hasNext())blocked++;
        if(SeaBerth.gate(from).equals(p.blockPosition())&&p.onGround()&&p.getBlockStateOn().is(Blocks.STRIPPED_SPRUCE_LOG))
            gangway=true;
        if(landing>0&&SeaBerth.gate(landing).equals(p.blockPosition())&&p.onGround()&&p.getBlockStateOn().is(Blocks.STRIPPED_SPRUCE_LOG))
            offloaded=true;
        var shipId=id;
        if(shipId==null)return;
        check(level.getEntity(shipId) instanceof Windship,"server lost ship");
        var ship=(Windship)level.getEntity(shipId);
        var v=VoyageBook.get(level).find(shipId);
        check(v!=null,"missing ship record");
        if(frames!=null&&v.onDuty())frames.end(p,ship,v.course,shotPose);
        var frame=ship.frame();
        double u=frame.u(p.getX(),p.getZ()),z=frame.v(p.getX(),p.getZ());
        boolean deck=ship.aboard(p);
        if(deck){
            aboard++;
            if(v.onDuty())deckWalk=max(deckWalk,deckOrigin-z);
            if(p.onGround()&&abs(p.getY()-SailingLane.DECK_Y)<.04)dry++;
        }
        check(!v.onDuty()||deck,"lost support at "+p.position()+" u="+u+" v="+z+" progress="+v.course.progress());
        if(v.onDuty()){
            check(v.course.from()==from&&v.course.to()==to,"wrong destination "+v.course);
            if(north)check(VoyageBook.get(level).coins(player)==pocket-VoyageBook.FARE,"fare changed at sea");
            if(storm){
                check(level.isRaining()&&level.getThunderLevel(1)>.98f,"storm ended mid-passage");
                stormTicks++;
            }
            check(v.owns(p)&&v.job==job&&((passenger||guard)?v.load==0:v.load>0)
                    &&ship.cargo()==v.load,"lost contract or cargo");
            nearWheel=min(nearWheel,hypot(u,z+8));
            if(v.course.manual())steering++;
            if(v.course.manual()&&v.course.rudder()!=0)turned|=abs(Mth.wrapDegrees(v.course.yaw()-bearing))>1;
            if(v.course.anchor()&&v.course.speed()==0&&v.course.progress()>150)stopped=true;
        }
        if(course!=null&&v.course.from()==course.from()){
            check(hypot(v.course.x()-course.x(),v.course.z()-course.z())<.51,"ship jumped between frames");
            check(abs(v.course.progress()-course.progress())<1.1,"voyage progress jumped");
        }
        var people=level.getEntitiesOfClass(Wayfarer.class,ship.getBoundingBox().inflate(16),
                w->!w.identity().startsWith("deck/escort/")&&!GuestProbe.guest(w)&&ship.aboard(w));
        if(passengerProbe!=null)passengerProbe.sample(p,ship,v,false);
        crew=people.size();
        watchProbe.sample(v,ship,people);
        bindings.server(p,ship,v);
        if(haul!=null)haul.sample(p,ship,v);
        if(extra!=null)extra.sample(p,ship,v,VoyageBook.get(level),false);
        if(escort!=null&&v.onDuty())escort.sample(p,ship,v,pocket,crew);
        if(fairway!=null&&v.onDuty())fairway.sample(p,ship,v);
        if(sounding!=null&&v.onDuty())sounding.sample(p,ship,v,pocket);
        if(crew==4){
            var posts=java.util.EnumSet.noneOf(Wayfarer.Role.class);
            for(var npc:people)if(v.crew.owns(npc))posts.add(npc.role());
            check(posts.equals(java.util.EnumSet.of(Wayfarer.Role.MATE,Wayfarer.Role.PILOT,
                    Wayfarer.Role.HAND,Wayfarer.Role.WATCH)),"missing crew posts "+posts);
        }
        if(level.getGameTime()%100==0)log("VOYAGE_TRACE along="+v.course.progress()+" speed="+v.course.speed()+
                " crew="+crew+" u="+u+" v="+z+" grounded="+p.onGround()+" clearance="+v.clearance+" manual="+v.course.manual());
        var action=request;
        if(action!=null){
            check(deck,"order issued off deck "+action);
            long revision=v.revision;
            if(action==RIGHT)bearing=v.course.yaw();
            if(action==CAST)deckOrigin=z;
            long before=VoyageBook.get(level).coins(player);
            if(pocket<0)pocket=before;
            int wage=v.wage();
            if(extra!=null&&action==SETTLE){
                if(sounding!=null)sounding.beforePayment(v,before,pocket);
                else check(v.assist.pay()==1&&v.work==9&&v.delivered==1&&wage==17,
                        "watch credit missing before settlement");
            }
            if(north&&action==SETTLE){
                check(v.stage==ShipRecord.Stage.ARRIVAL&&v.course.arrived()&&v.port()==to&&
                        v.job==ShipRecord.Job.PASSAGE&&v.load==0&&wage==0&&before==pocket-VoyageBook.FARE,
                        "passenger charged at destination");
                landing=v.port();
                arrivedDistance=v.course.progress();
            }
            if(storm&&action==SETTLE){
                check(v.stage==ShipRecord.Stage.ARRIVAL&&v.course.arrived()&&v.port()==to&&v.stations==1&&
                        v.drillPassed&&v.job==ShipRecord.Job.WATCH&&v.load==0&&wage==23,"unfinished guard duty");
                landing=v.port();
                arrivedDistance=v.course.progress();
            }
            if(action==UNLOAD){
                check(v.stage==ShipRecord.Stage.ARRIVAL&&v.course.arrived()&&v.port()==to&&v.stations==3
                                &&(hand||v.drillPassed&&v.atWheel>20)&&v.load==firstCargo,
                        "not ready to unload "+v.course);
                landing=v.port();
                arrivedDistance=v.course.progress();
            }
            Voyages.order(p,ship,action,revision,false);
            check(v.revision==revision+1,"rejected "+action+" revision="+revision+" u="+u+" v="+z+" state="+v.course);
            if(action==LOAD){firstCargo=v.load;check(firstCargo>0,"no cargo loaded");}
            if(action==PASSAGE||action==CANCEL){
                boolean buy=action==PASSAGE;
                long expected=buy?pocket-VoyageBook.FARE:pocket;
                check(before==(buy?pocket:pocket-VoyageBook.FARE)&&v.free()!=buy,"invalid fare or job");
                if(buy)paid++;else refunds++;
                long signed=v.revision;
                Voyages.order(p,ship,action,revision,false);
                check(v.revision==signed&&VoyageBook.get(level).coins(player)==expected,"fare replay");
                log("VOYAGE_FARE paid="+paid+" refunds="+refunds+" balance="+expected+" replayRejected=true");
            }
            if(action==RETIRE){
                check(!v.training()&&!v.drillPassed,"retired exercise still active or marked won");
                retired=true;
            }
            if(action==UNLOAD)check(v.delivered==firstCargo&&v.load==0,"cargo mismatch");
            if(action==SETTLE){
                if(extra!=null)check(v.assist.pay()==0,"old voyage credit carried forward");
                check(v.free()&&(north?wage==0:wage>0)&&VoyageBook.get(level).coins(player)==before+wage,"wages mismatch");
                wages+=wage;
                // A repeated packet and a fresh second request must both be
                // rejected once the contract has been discharged.
                long settled=v.revision;
                Voyages.order(p,ship,SETTLE,revision,false);
                Voyages.order(p,ship,SETTLE,settled,false);
                check(v.revision==settled&&VoyageBook.get(level).coins(player)==before+wage,"duplicate wage");
                paidOnce=true;
                log("VOYAGE_PAID before="+before+" wage="+wage+" after="+(before+wage)+" duplicateRejected=true");
            }
            orders++;
            log("VOYAGE_ORDER "+action+" rev="+v.revision+" t="+level.getGameTime()+" along="+v.course.progress()+
                    " cargo="+v.load+" crew="+crew+" state="+v.stage);
        }
        if(escort==null&&(guard||full&&!hand&&!north))spar.sample(v,action);
        if(v.drillPassed)drilled=true;
        course=v.course;
        if(action!=null)request=null;
    }

    private void next(Leg stage){leg=stage;started=ticks;stuck=0;}
    private void ask(SailOrder action,Leg next){request=action;next(next);}
    private static void face(Minecraft mc,float yaw,float pitch){
        mc.player.setYRot(yaw);mc.player.setYHeadRot(yaw);mc.player.setXRot(pitch);
    }
    private boolean walk(Minecraft mc,Windship ship,double u,double v){
        var at=mc.player.position();
        var frame=ship.frame();
        double dx=frame.wx(u,v)-at.x,dz=frame.wz(u,v)-at.z;
        if(hypot(dx,dz)<.34)return true;
        face(mc,(float)toDegrees(atan2(-dx,dz)),11);
        mc.options.keyUp.setDown(true);
        stuck=mc.player.horizontalCollision?stuck+1:0;
        check(stuck<35,"walk blocked "+at+" target="+u+","+v);
        return false;
    }
    private boolean photo(Minecraft mc,String name){
        if(fairway!=null)name=fairway.name+"_"+name;
        else if(sounding!=null)name=sounding.name+"_"+name;
        else if(haul!=null)name="haul_"+name;
        else if(escort!=null)name=escort.prefix()+name;
        else if(amber)name="amber_"+name;
        else if(frost)name="frost_"+name;
        else if(north)name="north_"+name;
        else if(storm)name="storm_"+name;
        else if(drift)name="drift_"+name;
        else if(hand)name="return_"+name;
        name=photoPrefix+name;
        if(saved==null){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var path=dir.resolve("atlas-voyage_"+name+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(path,LinkOption.NOFOLLOW_LINKS),"unsafe or existing photo "+path);
            var task=new CompletableFuture<Boolean>();
            saved=task;
            Screenshot.grab(mc.gameDirectory,path.getFileName().toString(),mc.getMainRenderTarget(),
                    message->task.complete(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&path.toFile().length()>100));
        }
        if(!saved.isDone())return false;
        check(saved.join(),"missing "+name);
        captures++;saved=null;
        log("VOYAGE_SHOT "+name+" at="+mc.player.position()+" t="+ticks);
        return true;
    }
    // Inspect the real client history without moving the vessel or writing its state.
    private void checkWake(Windship ship,boolean underWay){
        try{
            var field=StormSail.class.getDeclaredField("vessels");
            field.setAccessible(true);
            var wake=(StormWake)((java.util.Map<?,?>)field.get(null)).get(ship);
            check(wake!=null&&wake.count()>=18,"no ship presentation history");
            check(underWay?wake.power()>.14:wake.power()==0,"speed response "+wake.power());
            check(rain?wake.wet()>.91:wake.wet()==0,"precipitation response "+wake.wet());
            int[] count=new int[6];
            wake.emit((x,y,z,tone,alpha)->{if(alpha>.005)count[tone]++;},
                    StormWake.FULL,1,8,ship.getX(),ship.getZ(),ship.getYRot());
            check(underWay?count[StormWake.CREST]>0&&count[StormWake.FROTH]>0:
                    count[StormWake.FROTH]+count[StormWake.CREST]+count[StormWake.SPRAY]==0,"wake state");
            check((count[StormWake.SHEEN]>0)==rain,"wet deck");
            log("VOYAGE_WASH pose="+shotPose+" moving="+underWay+" drive="+wake.power()+
                    " wet="+wake.wet()+" heading="+ship.getYRot()+" vertices="+java.util.Arrays.toString(count));
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    private boolean angle(Minecraft mc,Windship ship,float yaw,float pitch,boolean over,String name){
        mc.options.setCameraType(over?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
        face(mc,ship.getYRot()+yaw,pitch);
        if(edge){
            // Detect a correction even when the avatar never actually fell in.
            var p=mc.player;
            var f=ship.frame();
            double u=f.u(p.getX(),p.getZ()),z=f.v(p.getX(),p.getZ());
            if(held==6){edgeU=u;edgeZ=z;}
            if(held>6){
                stillDrift=max(stillDrift,hypot(u-edgeU,z-edgeZ));
                check(stillDrift<.081,"stationary slide next to rail "+name+" drift="+stillDrift);
            }
        }
        if(++held<(edge?36:14)||!photo(mc,name))return false;
        if(edge)log("EDGE_HOLD "+name+" u="+edgeU+" v="+edgeZ+" drift="+stillDrift);
        checkWake(ship,true);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        held=0;return true;
    }
    // QA-only free camera, after Camera.setup. Vanilla restores the camera
    // at the beginning of the next frame. No proxy entity or position packet.
    @SubscribeEvent public static void inspect(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles e){
        var run=active;
        if(run==null||!run.scope||run.observed==null||run.leg!=Leg.SEA)return;
        var ship=run.observed;
        float t=(float)e.getPartialTick();
        float yaw=Mth.rotLerp(t,ship.yRotO,ship.getYRot());
        var frame=ShipFrame.of(Mth.lerp(t,ship.xOld,ship.getX()),Mth.lerp(t,ship.zOld,ship.getZ()),yaw);
        double u,v,y,du,dv,dy;
        switch(run.shotPose){
            case 0 -> {u=-19.75;v=-11.8;y=78.35;du=19.75;dv=6.9;dy=4.85;}
            case 2 -> {u=-8.3;v=-19;y=72.1;du=8.3;dv=4;dy=7.5;}
            case 4 -> {u=-8;v=12.9;y=69.6;du=7;dv=-4.1;dy=4.95;}
            case 6 -> {u=-10.4;v=1;y=71.35;du=5.7;dv=-2;dy=6.6;}
            default -> {return;}
        }
        try{
            if(positionCamera==null){
                positionCamera=net.minecraft.client.Camera.class.getDeclaredMethod("setPosition",Vec3.class);
                positionCamera.setAccessible(true);
            }
            Vec3 eye=new Vec3(frame.wx(u,v),y,frame.wz(u,v));
            positionCamera.invoke(e.getCamera(),eye);
            check(e.getCamera().getPosition().distanceToSqr(eye)<.001,"free camera misplaced");
            e.setYaw(yaw+(float)toDegrees(atan2(-du,dv)));
            e.setPitch((float)toDegrees(atan2(dy,hypot(du,dv))));
            run.rendered++;
        }catch(ReflectiveOperationException ex){throw new IllegalStateException("QA camera",ex);}
    }
    private boolean scopeTour(Minecraft mc,Windship ship){
        if(shotPose==8)return true;
        observed=ship;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        String name=switch(shotPose){
            case 0 -> "scope_hull";case 2 -> "scope_tail";
            case 4 -> "scope_bow";case 6 -> "scope_side";
            default -> throw new IllegalStateException("camera sequence");
        };
        if(++held<14||rendered<4||!photo(mc,name))return false;
        checkWake(ship,true);
        log("VOYAGE_SCOPE "+name+" frames="+rendered+" at="+mc.gameRenderer.getMainCamera().getPosition());
        observed=null;shotPose+=2;held=rendered=0;
        if(shotPose==8)mc.options.setCameraType(CameraType.FIRST_PERSON);
        return false;
    }
    // Keep to the same aisle used by the voyage QA. All poses are ordinary
    // first- or third-person views reached by walking the moving deck.
    private boolean washTour(Minecraft mc,Windship ship){
        if(scope)return scopeTour(mc,ship);
        boolean done=switch(shotPose){
            case 0 -> edge?walk(mc,ship,-3.53,-7.2):walk(mc,ship,-1.50,-4.15);
            case 1 -> edge?angle(mc,ship,-132,42,true,"wash_side"):walk(mc,ship,-3.48,-4.15);
            case 2 -> edge?walk(mc,ship,-1.55,-9.84):angle(mc,ship,-112,43,true,"wash_side");
            case 3 -> edge?angle(mc,ship,164,24,false,"wash_tail"):angle(mc,ship,-155,39,true,"wash_tail");
            case 4 -> walk(mc,ship,-1.50,7.16);
            case 5 -> walk(mc,ship,-3.57,7.16);
            case 6 -> angle(mc,ship,-62,44,true,"wash_bow");
            case 7 -> angle(mc,ship,-50,52,false,"wash_deck");
            default -> false;
        };
        if(done){shotPose++;return false;}
        return shotPose==8;
    }
    private boolean advance(Minecraft mc){
        if(failure!=null)throw failure;
        mc.options.hideGui=leg!=Leg.SPAR&&leg!=Leg.DEFEAT&&leg!=Leg.ESCORT_VIEW;
        mc.options.keyShift.setDown(false);
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);
        var p=mc.player;
        peak=max(peak,p.position().subtract(clientLast).horizontalDistance());clientLast=p.position();
        int age=++ticks-started;
        check(age<(leg==Leg.CROSSING?76000:leg==Leg.FAIRWAY?4750:leg==Leg.ESCORT_VIEW?3500:1800),"timeout "+leg+" at "+clientLast+" crew="+crew+" course="+course);
        check(p.getY()>65.94&&!p.isPassenger()&&!p.isInWaterOrBubble(),"client lost deck "+clientLast);
        Windship ship=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship vessel&&vessel.distanceToSqr(p)<40*40){
            check(ship==null,"duplicate vessels");ship=vessel;
        }
        if(ship==null){check(id==null&&age<360,"missing hull");return false;}
        if(id==null)id=ship.getUUID();
        check(id.equals(ship.getUUID()),"vessel changed");
        bindings.client(mc);
        if(request!=null||course==null)return false;
        var c=course;
        switch(leg){
            case PIER -> {
                face(mc,SailingLane.gangway(from).yaw(),-6);
                if(passengerProbe!=null&&age<104)break;
                var gate=mc.level.getBlockState(SeaBerth.gate(from));
                if(crew==4&&age>60&&(!rain||mc.level.getRainLevel(1)>.98f)&&(!storm||mc.level.getThunderLevel(1)>.98f)&&gate.is(Blocks.SPRUCE_FENCE_GATE)
                        &&gate.getValue(BlockStateProperties.OPEN)&&photo(mc,"pier"))next(Leg.BOARD);
            }
            case BOARD -> {if(walk(mc,ship,-1.5,0))next(Leg.DECK);}
            case DECK -> {
                face(mc,passengerProbe==null?0:ship.getYRot()-57,passengerProbe==null?-8:4);
                if(age>=24&&ship.aboard(p)&&p.onGround()&&photo(mc,"deck")){
                    if(boardOnly)return true;
                    next(amber?Leg.DESTINATION:Leg.SIGN);
                }
            }
            case DESTINATION -> {if(age>=8)ask(TO8,Leg.SIGN);}
            case SIGN -> {
                if(amber)check(c.from()==7&&c.to()==8,"Amber not selected");
                if(storm||escort!=null)ask(SailOrder.WATCH,Leg.CAST_LIGHT);
                else if(guard||passenger)ask(PASSAGE,Leg.REFUND);
                else ask(job==ShipRecord.Job.HAND?HAND:CAPTAIN,Leg.FREIGHT);
            }
            case REFUND -> {if(age>=10)ask(CANCEL,amber?Leg.RESELECT:Leg.REBOOK);}
            // Cancelling restores the default Salt Cliff destination at Twin Masts.
            case RESELECT -> {if(age>=10)ask(TO8,Leg.REBOOK);}
            case REBOOK -> {
                if(age>=10){
                    check(c.from()==from&&c.to()==to,"rebooking changed destination");
                    ask(PASSAGE,guard?Leg.REFUND_AGAIN:Leg.CAST_LIGHT);
                }
            }
            case REFUND_AGAIN -> {if(age>=10)ask(CANCEL,Leg.ENLIST);}
            case ENLIST -> {if(age>=10)ask(SailOrder.WATCH,Leg.CAST_LIGHT);}
            case CAST_LIGHT -> {if(age>=10)ask(CAST,escort!=null?Leg.TO_ESCORT:guard?Leg.TO_DRILL:Leg.PASSENGER);}
            case TO_ESCORT -> {if(age>10&&walk(mc,ship,-1.46,8.54))next(Leg.ESCORT_VIEW);}
            case ESCORT_VIEW -> {
                boolean moving=escort.stepBack()&&!walk(mc,ship,-1.55,1);
                var vessel=ship;
                if(escort.drive(mc,ship,c,moving,(u,z)->walk(mc,vessel,u,z),this::photo))next(Leg.AFTER_ESCORT);
            }
            case AFTER_ESCORT -> {
                if(age>10&&walk(mc,ship,-2.8,5.25))ask(DRILL,Leg.LEGACY);
            }
            case LEGACY -> {
                face(mc,ship.getYRot()+18,6);
                if(age>=8&&crew==5&&photo(mc,"old_drill"))ask(RETIRE,Leg.DRILL_CLEARED);
            }
            case DRILL_CLEARED -> {if(age>18&&crew==4&&retired)return true;}
            case PASSENGER -> {
                face(mc,ship.getYRot()+33,4);
                if(north){
                    if(c.progress()>=145&&crew==4){
                        priorV=ship.frame().v(p.getX(),p.getZ());
                        next(Leg.STROLL);
                    }
                }else if(c.progress()>=140&&crew==4&&photo(mc,guard?"watch":"passage"))return true;
            }
            case STROLL -> {
                if(walk(mc,ship,-1.5,strolls==1?-6.2:7.5))next(Leg.OUTLOOK);
            }
            case OUTLOOK -> {
                face(mc,ship.getYRot()+(strolls==1?165:30),4);
                if(age>=20&&p.onGround()&&photo(mc,"stroll"+(strolls+1))){
                    double v=ship.frame().v(p.getX(),p.getZ());
                    check(strolls==1?v<-5.4:v>6.7,"missed deck destination "+v);
                    strollMetres+=abs(v-priorV);
                    priorV=v;
                    log("VOYAGE_STROLL stop="+(++strolls)+" along="+c.progress()+" v="+v+" metres="+strollMetres);
                    next(Leg.CROSSING);
                }
            }
            case FREIGHT -> {if(age>=8)ask(LOAD,Leg.LAUNCH);}
            case LAUNCH -> {
                if(haul!=null)return haul.observe(mc,age,this::photo);
                if(age>=8&&ship.cargo()>0)ask(CAST,extra!=null?Leg.CREW:sounding!=null?Leg.LEAD:hand?Leg.TO_RIG:Leg.WALK);
            }
            case LEAD -> {if(age>=15&&walk(mc,ship,-1.55,6.75))next(Leg.POST);}
            case POST -> {if(age>=12&&walk(mc,ship,-3,7.0))next(Leg.DROP);}
            case DROP -> {
                if(sounding.drive(mc,ship,c,this::photo)){
                    if(!sounding.full)return true;
                    next(Leg.TO_RIG);
                }
            }
            case CREW -> {if(extra.drive(mc,ship,from,this::photo))next(sounding!=null?Leg.LEAD:Leg.TO_RIG);}
            case WALK -> {
                var body=ship;
                if(conversation!=null&&!conversation.meet(mc,ship,c.progress(),(u,z)->walk(mc,body,u,z),this::photo))break;
                if(age>=18&&walk(mc,ship,-1.5,fairway!=null?-6.30:-7.5))next(fairway!=null?Leg.RAIL:Leg.PILOT);
            }
            case RAIL -> {if(age>=12&&walk(mc,ship,-2.35,-6.87))next(Leg.FAIRWAY);}
            case FAIRWAY -> {if(fairway.drive(mc,ship,c,order->request=order,this::photo))return true;}
            case PILOT -> {
                face(mc,ship.getYRot(),-2);
                if(c.progress()>137&&!c.pilotage())next(Leg.TAKE);
            }
            case TAKE -> ask(HELM,Leg.TURN);
            case TURN -> {if(age>=6&&c.manual())ask(RIGHT,Leg.CENTRE);}
            case CENTRE -> {if(age>=18)ask(STRAIGHT,Leg.HANDOVER);}
            case HANDOVER -> {if(age>=23)ask(RELEASE,Leg.BRAKE);}
            case BRAKE -> {if(c.progress()>178&&!c.manual())ask(HOLD,Leg.STOP);}
            case STOP -> {
                face(mc,ship.getYRot()-25,8);
                if(wash){
                    if(c.speed()!=0||!c.anchor()||++still<26)break;
                    if(still==26)checkWake(ship,false);
                }
                if(c.speed()==0&&c.anchor()&&photo(mc,"anchor"))next(Leg.CONTINUE);
            }
            case CONTINUE -> ask(RESUME,Leg.RETAKE);
            case RETAKE -> {if(c.progress()>215&&!c.anchor())ask(HELM,Leg.RETURN);}
            case RETURN -> {if(age>=14&&c.manual())ask(RELEASE,Leg.TRAVEL);}
            case TRAVEL -> {if(c.progress()>265&&!c.manual())next(Leg.SEA);}
            case SEA -> {
                if(wash&&!washTour(mc,ship))break;
                face(mc,ship.getYRot()+(passengerProbe==null?20:-21),passengerProbe==null?-6:3);
                if(age>12&&(!wash||++held>12)&&crew==4&&photo(mc,"sea")){
                    if(!full)return true;
                    next(Leg.TO_RIG);
                }
            }
            case TO_RIG -> {if(age>=16&&walk(mc,ship,-1.5,4.8))next(Leg.PATCH);}
            case PATCH -> {
                face(mc,ship.getYRot()-85,-16);
                if(age>12&&photo(mc,"rig"))ask(REPAIR,Leg.TO_BOW);
            }
            case TO_BOW -> {if(walk(mc,ship,-1.5,7.8))next(Leg.WATCH);}
            case WATCH -> {
                face(mc,ship.getYRot(),7);
                if(age>16&&photo(mc,"lookout"))ask(LOOKOUT,hand?Leg.CROSSING:Leg.TO_DRILL);
            }
            case TO_DRILL -> {if(age>=8&&walk(mc,ship,-2.8,5.25))next(guard&&!storm?Leg.START_TRIAL:Leg.EXERCISE);}
            case START_TRIAL -> {if(age>=12)ask(DRILL,Leg.BREAK_TRIAL);}
            case BREAK_TRIAL -> {
                face(mc,ship.getYRot(),6);
                if(age>=12&&crew==5&&photo(mc,"withdraw"))ask(RETIRE,Leg.ABORTED);
            }
            case ABORTED -> {if(age>=14&&crew==4)ask(DRILL,Leg.DEFEAT);}
            case DEFEAT -> {
                check(age<450&&!drilled,"unopposed drill did not end in defeat");
                spar.controls(mc,ship,ticks,false);
                if(!defeatPhoto&&(spar.charged()||saved!=null))defeatPhoto=photo(mc,"exposed");
                if(spar.lost()&&crew==4){
                    check(defeatPhoto&&saved==null,"missed enemy windup");
                    next(Leg.EXERCISE);
                }
            }
            case EXERCISE -> {
                face(mc,ship.getYRot(),5);
                if(age>=15)ask(DRILL,Leg.SPAR);
            }
            case SPAR -> {
                if(drilled){check(saved==null&&drillPhoto,"missed exercise picture");next(guard?Leg.TO_POST:Leg.CROSSING);break;}
                check(age<450,"failed to defend the deck");
                spar.controls(mc,ship,ticks,true);
                if(!drillPhoto&&(spar.opened()||saved!=null))drillPhoto=photo(mc,"drill");
            }
            case TO_POST -> {if(crew==4&&walk(mc,ship,-1.5,7.8))next(Leg.SENTRY);}
            case SENTRY -> {
                if(storm)face(mc,ship.getYRot(),4);
                if(age>=10&&(!storm||photo(mc,"lookout")))ask(LOOKOUT,storm?Leg.CROSSING:Leg.PASSENGER);
            }
            case CROSSING -> {
                face(mc,ship.getYRot(),4);
                check(!c.anchor()||c.arrived(),"stranded ship "+c);
                idle.observe(mc,ship,c,drift);
                if(north&&strolls<3&&c.progress()>=SailingLane.between(from,to).length()*strolls/3.0){
                    idle.leavePost();
                    next(Leg.STROLL);
                    break;
                }
                if(drift){
                    if(c.progress()>=700&&crew==4&&photo(mc,"sea"))return true;
                    break;
                }
                if(quarter<4&&c.progress()>=SailingLane.between(from,to).length()*quarter*.25){
                    if(photo(mc,"passage"+quarter))quarter++;
                    break;
                }
                if(c.arrived()&&ship.mooring()&&crew==4&&photo(mc,"moored"))next(Leg.STORE);
            }
            case STORE -> {if(walk(mc,ship,-1.5,0))next(storm||north?Leg.CLAIM:Leg.DELIVER);}
            case DELIVER -> {if(age>=16)ask(UNLOAD,Leg.CLAIM);}
            case CLAIM -> {if(age>=8)ask(SETTLE,Leg.AGAIN);}
            case AGAIN -> {
                if(age<12)break;
                next(Leg.DISCHARGE);
            }
            case DISCHARGE -> {
                var gate=mc.level.getBlockState(SeaBerth.gate(landing));
                double side=landing%2==1?1:-1;
                if(gate.is(Blocks.SPRUCE_FENCE_GATE)&&gate.getValue(BlockStateProperties.OPEN)
                        &&walk(mc,ship,side*13,0))next(Leg.LAND);
            }
            case LAND -> {
                face(mc,SailingLane.gangway(landing).yaw(),-5);
                if(age>=28&&!ship.aboard(p)&&p.onGround()&&photo(mc,"ashore"))return true;
            }
        }
        return false;
    }
    private int verify(ServerPlayer p){
        if(frames!=null)frames.finish("complete");
        if(failure!=null)throw failure;
        // The dock porter returns before cast-off. Sailing watch tasks begin at sea.
        watchProbe.verify(boardOnly||haul!=null,full&&!drift,storm);
        bindings.report("END");
        if(passengerProbe!=null)passengerProbe.verify(false);
        if(extra!=null)extra.verify(false);
        var v=VoyageBook.get(p.serverLevel()).find(id);
        boolean pass=p.getUUID().equals(player)&&gangway&&dry>aboard*.95&&blocked==0&&peak<1.55&&crew==4&&v!=null;
        if(rain)pass&=p.serverLevel().isRaining();
        if(boardOnly)pass&=aboard>15&&captures==2&&orders==0&&v!=null&&v.free();
        else if(sounding!=null){
            pass&=sounding.verify(v)&&firstCargo==1;
            if(!sounding.full)pass&=orders==3&&captures==6;
            else pass&=v.free()&&v.port()==to&&offloaded&&paidOnce&&quarter==4&&wages==18&&
                    abs(arrivedDistance-SailingLane.between(from,to).length())<.01&&steering==0&&
                    orders==7&&captures==13+AtlasSmokeCrew.SHOTS&&VoyageBook.get(p.serverLevel()).coins(player)==pocket+18;
        }
        else if(fairway!=null)pass&=fairway.verify(v,orders,captures)&&v.load==1&&v.job==ShipRecord.Job.CAPTAIN&&
                VoyageBook.get(p.serverLevel()).coins(player)==pocket;
        else if(haul!=null)pass&=haul.verify(v)&&orders==2&&captures==4&&firstCargo==1&&
                VoyageBook.get(p.serverLevel()).coins(player)==pocket;
        else if(escort!=null)pass&=escort.verify(p,v)&&orders==4&&retired&&steering==0&&!drilled&&v.onDuty()&&
                v.job==ShipRecord.Job.WATCH&&v.load==0&&VoyageBook.get(p.serverLevel()).coins(player)==pocket;
        else if(north)pass&=v!=null&&v.free()&&v.port()==to&&offloaded&&paidOnce&&quarter==4&&wages==0&&
                VoyageBook.get(p.serverLevel()).coins(player)==pocket-VoyageBook.FARE&&paid==2&&refunds==1&&
                abs(arrivedDistance-SailingLane.between(from,to).length())<.01&&
                orders==(amber?7:5)&&captures==10&&strolls==3&&strollMetres>=32&&steering==0;
        else if(storm)pass&=v!=null&&v.free()&&v.port()==to&&offloaded&&paidOnce&&quarter==4&&wages==23&&
                VoyageBook.get(p.serverLevel()).coins(player)==pocket+wages&&
                abs(arrivedDistance-SailingLane.between(from,to).length())<.01&&
                orders==5&&captures==9&&steering==0&&stormTicks>24000&&drilled;
        else if(passenger||guard){
            long money=VoyageBook.get(p.serverLevel()).coins(player);
            pass&=paid==2&&steering==0&&v!=null&&v.onDuty()&&v.course.progress()>=140&&v.job==job&&
                    (guard?retired&&drilled&&v.drillPassed&&v.stations==1&&refunds==2&&money==pocket&&orders==11&&captures==6&&defeatPhoto
                    :refunds==1&&money==pocket-VoyageBook.FARE&&orders==4&&captures==3);
        }
        else if(drift)pass&=v!=null&&v.onDuty()&&v.job==ShipRecord.Job.HAND&&v.stations==3&&
                v.load==firstCargo&&orders==5&&captures==5&&steering==0&&v.course.progress()>=700&&
                v.course.speed()>0&&!v.course.anchor()&&!v.course.manual();
        else if(full)pass&=v!=null&&v.free()&&v.port()==to&&offloaded&&paidOnce&&quarter==4&&wages>0&&
                abs(arrivedDistance-SailingLane.between(from,to).length())<.01&&
                (hand?orders==7&&captures==9+(extra!=null?AtlasSmokeCrew.SHOTS:0)&&steering==0&&
                        (extra==null||wages==17):orders==16&&captures==12&&steering>=30&&stopped&&turned&&drilled);
        else pass&=aboard>500&&deckWalk>6&&nearWheel<2.5&&steering>=30&&turned&&stopped&&orders==11&&
                (wash?shotPose==8&&captures==8&&still>=26:conversation!=null?captures==6&&conversation.done():captures==4)
                &&v!=null&&v.onDuty()&&v.load==firstCargo&&v.atWheel>20&&v.course.progress()>=265
                &&v.course.progress()<(wash?490:350)&&v.course.speed()>0&&!v.course.anchor()&&!v.course.manual();
        if(full)pass&=idle.verify(drift);
        if(escort==null&&(guard||full&&!hand&&!north))pass&=spar.verify(guard&&!storm);
        log("VOYAGE_END pass="+pass+" along="+course.progress()+" ticks="+ticks+" gate="+gangway+
                " grounded="+dry+"/"+aboard+" blocked="+blocked+" clientStep="+peak+" serverStep="+serverPeak+
                " deckWalk="+deckWalk+" wheel="+nearWheel+" crew="+crew+" cargo="+firstCargo+" orders="+orders+
                " steering="+steering+" turned="+turned+" anchored="+stopped+" shots="+captures+
                " voyageMetres="+arrivedDistance+" wages="+wages+" disembarked="+offloaded+" job="+job+
                " rain="+p.serverLevel().isRaining()+" stormTicks="+stormTicks+" paid="+paid+" refunds="+refunds+" strolls="+strolls+" strollMetres="+strollMetres+" retired="+retired+" drill="+drilled);
        check(pass,"incomplete voyage");
        return captures;
    }
}
