package cn.crownatlas;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Isolated real-input east road check. Nothing spawns, arms or orders the
 * sentries here. A single, explicitly labelled skill fixture is allowed only
 * after an actual untrained client has received a detail-free observation. */
final class AtlasSmokeTracksEast implements AtlasSmokeRegional {
    private enum Leg { LANE, FORK, WATCH, EXPOSE, BACK, QUIET, MOVE, SPOT, UP, LOOK, SEEN, LESSON, READ, DONE }
    private static final List<String> SHOTS=List.of("regional_tracks_watch","regional_tracks_ground",
            "regional_tracks_seen","regional_tracks_read");
    static final List<String> RETURN_SHOTS=List.of(SHOTS.get(0),SHOTS.get(1),"regional_tracks_first",SHOTS.get(3));
    private static final AABB CAMP=new AABB(41,60,-32,138,107,44);
    private static final String PREFIX="journey.crownatlas.tracks.";
    // Fixed search walk. The camera may aim only at a locally visible sample.
    // Do not use the hidden position of a fighter to route the traveller.
    private static final double[][] SEARCH={{65.1,2.1},{68,2.1},{71,2.1},{74,2.1},{77,2.1},
            {80,2.1},{82.9,2.3},{83.24,3.75},{83.25,5.2},{81,5.25},{78,4.8},{75,4.4}};
    private final ServerLevel level;
    private final UUID owner;
    private final boolean taught;
    private boolean capturedFirst;
    private volatile boolean finished;
    private final Consumer<TickEvent.LevelTickEvent> end=this::after;
    private final Consumer<ClientChatReceivedEvent.System> notice=this::overlay;
    private final ConcurrentLinkedQueue<Receipt> inbox=new ConcurrentLinkedQueue<>();
    private final Trace[] traces={new Trace(3),new Trace(4),new Trace(5)};
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Leg leg=Leg.LANE;
    private volatile String failure;
    private volatile long time=-1,fixture=-1;
    private volatile int posts,still,sky,plain,seen,reads;
    private volatile boolean triggered;
    private volatile Sample choice;
    private volatile Vec3 stand;
    private FieldSigns.Report report;
    private volatile long retreat=-1;
    private long firstSight=-1,readableAt=-1;
    private int age,moving,supported,occluded,oldTicks;
    private volatile int stop;
    private double distance;
    private Vec3 previous;
    private float low=20;

    AtlasSmokeTracksEast(ServerPlayer p){this(p,false);}
    static AtlasSmokeTracksEast afterHunter(ServerPlayer p){
        check(p.onGround()&&hypot(p.getX()-.5,p.getZ()-.5)<1,"expected north road crossing");
        return new AtlasSmokeTracksEast(p,true);
    }
    private AtlasSmokeTracksEast(ServerPlayer p,boolean taught){
        this.taught=taught;
        level=p.serverLevel();owner=p.getUUID();previous=p.position();
        var s=level.getServer();
        var root=s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var game=root.getParent().getParent();
        check(Boolean.getBoolean("atlas.smoke")&&game.getParent().endsWith(".localbuild")&&
                game.getFileName().toString().matches("atlas-qa-[a-zA-Z0-9]+")&&root.getParent().endsWith("saves")&&
                root.getFileName().toString().startsWith("AtlasQA-")&&s.isSingleplayerOwner(p.getGameProfile())&&
                RoadCamp.single(level)&&level.getDifficulty()==Difficulty.NORMAL&&RoadCamp.state(level)==3&&
                FieldSigns.learned(p.getPersistentData(),owner)==taught&&VoyageBook.get(level).march.signs.last(owner)==null,
                "east tracks needs a fresh isolated solo world");
        sample(p);
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST,false,TickEvent.LevelTickEvent.class,end);
        bus.addListener(EventPriority.LOWEST,false,ClientChatReceivedEvent.System.class,notice);
        log("EAST_BEGIN world="+root.getFileName()+" owner="+owner+" untrained="+!taught+" armed=false");
    }

    @Override public List<String> frames(){return taught?RETURN_SHOTS:SHOTS;}
    @Override public void sample(ServerPlayer p){
        var b=VoyageBook.get(level);
        check(p.serverLevel()==level&&owner.equals(p.getUUID())&&p.isAlive()&&p.getInventory().isEmpty()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&!p.isPassenger()&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&!b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null,
                "not the same ordinary unarmed traveller at "+p.position());
        var step=p.position().subtract(previous).horizontalDistance();
        check(step<1,"discontinuous travel "+step);
        distance+=step;previous=p.position();low=min(low,p.getHealth());
    }

    // These are motion measurements, not a view of the production queue.
    // The only production evidence read back is the public last(owner) report.
    private record Sample(UUID body,int slot,long startTick,Vec3 start,long tick,Vec3 feet,String heading){}
    private static final class Trace {
        final int slot;
        final ArrayDeque<Sample> recent=new ArrayDeque<>();
        UUID id;
        int number;
        Vec3 last,base;
        long prior=-1,from;
        int measured;
        Trace(int slot){this.slot=slot;}
        void take(RoadFighter f,long now,boolean solid){
            if(id==null){
                id=f.getUUID();number=f.getId();
                log("EAST_BODY t="+now+" slot="+slot+" uuid="+id+" entity="+number+" at="+f.position());
            }
            check(id.equals(f.getUUID())&&number==f.getId(),"sentry replaced "+slot);
            var at=f.position();
            boolean gap=last==null||prior+1!=now||at.subtract(last).horizontalDistance()>1.5||abs(at.y-last.y)>1.01;
            prior=now;
            if(!solid){last=base=null;return;}
            last=at;
            if(gap){base=at;from=now;return;}
            double dx=at.x-base.x,dz=at.z-base.z,travel=hypot(dx,dz);
            if(travel<.55)return;
            int sector=Math.floorMod((int)floor((toDegrees(atan2(dz,dx))+22.5)/45),8);
            String dir=List.of("e","se","s","sw","w","nw","n","ne").get(sector);
            var observation=new Sample(id,slot,from,base,now,at,dir);
            if(recent.size()>=16)recent.removeFirst();
            recent.addLast(observation);measured++;
            log("EAST_FOOT measured="+observation+" span="+(now-from)+" metres="+travel);
            base=at;from=now;
        }
    }

    private HitResult ray(LivingEntity p,Vec3 from,Vec3 to){
        return level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
    }
    private boolean support(LivingEntity p,Vec3 at){
        var block=BlockPos.containing(at.x,at.y-.025,at.z);
        if(!level.isPositionEntityTicking(block)||!level.getFluidState(block).isEmpty())return false;
        var h=ray(p,at.add(0,.08,0),at.add(0,-.06,0));
        return h.getType()==HitResult.Type.BLOCK&&abs(at.y-h.getLocation().y)<.025;
    }
    private void observe(ServerPlayer p,long now,Leg mode){
        if(p.getX()<16)return;
        int mask=0;
        var bodies=level.getEntitiesOfClass(RoadFighter.class,CAMP,f->f.isAlive()&&f.raider()&&f.onWatch());
        for(var f:bodies){
            int j=f.slot()-3;
            // On the return from the hunter the first patrol has already
            // acted. Keep any actual losses recorded by that encounter.
            check(j>=0&&j<3&&(mask&(1<<j))==0&&owner.equals(f.owner())&&
                    f.getHealth()==(taught?RoadCamp.get(level).hp(f.slot()):20)&&
                    level.getEntity(f.getUUID())==f,"unexpected, hurt or duplicate sentry "+f.getUUID());
            mask|=1<<j;
            boolean dry=f.onGround()&&!f.isPassenger()&&!f.isInLava()&&!f.isInWaterOrBubble()&&!f.isFallFlying()
                    &&level.isPositionEntityTicking(f.blockPosition())&&support(f,f.position());
            if(dry)supported++;
            var trace=traces[j];
            if(trace.last!=null&&!trace.last.equals(f.position()))moving++;
            trace.take(f,now,dry);
            if((mode==Leg.EXPOSE||mode==Leg.BACK||mode==Leg.QUIET)&&now%10==0)
                log("EAST_BODY_STEP t="+now+" slot="+f.slot()+" feet="+f.position()+" ground="+f.onGround()+
                        " supported="+dry+" pose="+f.pose()+" sight="+f.hasLineOfSight(p)+" range="+p.distanceTo(f));
        }
        check(posts!=7||mask==7,"sentry vanished while player remained nearby");
        posts=mask;
        if(p.getX()>=68)check(mask==7,"late or absent posted group");
        if(p.getX()>=84&&p.getZ()>=-1.5&&p.getZ()<=21){
            check(mode==Leg.EXPOSE||mode==Leg.BACK,"returned inside alert zone");
            triggered=true;
        }
        if(triggered&&retreat<0&&p.getX()<63){
            retreat=now;
            log("EAST_RETIRED t="+now+" player="+p.position()+" marks="+sizes());
        }
    }
    private String sizes(){
        return traces[0].measured+"/"+traces[1].measured+"/"+traces[2].measured;
    }
    private void dump(String reason){
        log("EAST_DIAG reason="+reason+" tick="+time+" step="+leg+" player="+previous+" predicted="+sizes()+
                " armed=false candidate="+choice+" last="+report);
        for(var t:traces)log("EAST_DIAG slot="+t.slot+" lastFoot="+t.last+" sampledOnly="+t.recent);
    }

    private static double miss(Vec3 eye,Vec3 direction,Vec3 at){
        var leg=at.subtract(eye);
        double reach=leg.dot(direction);
        return reach<=0?Double.POSITIVE_INFINITY:leg.subtract(direction.scale(reach)).length();
    }
    private Sample local(ServerPlayer p,long now){
        var eye=p.getEyePosition();
        Sample best=null;
        int near=0,blocked=0;
        for(var trace:traces)for(var mark:trace.recent){
            var at=mark.feet;
            if(eye.distanceToSqr(at)>13.2||at.subtract(eye).horizontalDistance()<.65||
                    at.y>=eye.y-.45||!RoadFooting.loaded(level,eye,at,1)||!support(p,at))continue;
            near++;
            if(ray(p,eye,at.add(0,.06,0)).getType()!=HitResult.Type.MISS||
                    ray(p,eye.add(0,-.35,0),at.add(0,.06,0)).getType()!=HitResult.Type.MISS){blocked++;continue;}
            if(!(level.getEntity(mark.body) instanceof RoadFighter source)||source.distanceToSqr(at)<16)continue;
            if(!unique(eye,mark)||!unique(eye.add(0,-.35,0),mark))continue;
            if(best==null||mark.tick>best.tick)best=mark;
        }
        occluded+=blocked;
        log("EAST_SCAN t="+now+" player="+p.position()+" near="+near+" blocked="+blocked+
                " predicted="+sizes()+" candidate="+best);
        return best;
    }
    private boolean unique(Vec3 eye,Sample wanted){
        var aim=wanted.feet.subtract(eye).normalize();
        for(var trace:traces)for(var other:trace.recent){
            if(other==wanted||other.tick<wanted.tick||eye.distanceToSqr(other.feet)>16)continue;
            if(miss(eye,aim,other.feet)<.44)return false;
        }
        return true;
    }

    private record Receipt(String key,String direction,long seconds,int clientTick){}
    private void overlay(ClientChatReceivedEvent.System event){
        if(finished||!event.isOverlay()||!(event.getMessage().getContents() instanceof TranslatableContents t)
                ||!t.getKey().startsWith(PREFIX))return;
        var p=Minecraft.getInstance().player;
        try{
            var args=t.getArgs();
            String key=t.getKey().substring(PREFIX.length());
            check(p!=null&&owner.equals(p.getUUID())&&event.getMessage().getSiblings().isEmpty(),"foreign track hint");
            if(key.equals("seen")){
                check(args.length==0,"direction or age leaked before learning");
                inbox.add(new Receipt(key,"",0,p.tickCount));
            }else{
                check(key.equals("read")&&args.length==2&&args[0] instanceof Component,"unexpected tracks reply "+t);
                var heading=(Component)args[0];
                check(heading.getContents() instanceof TranslatableContents h&&h.getKey().startsWith(PREFIX+"dir."),
                        "missing localised direction "+heading);
                String dir=((TranslatableContents)heading.getContents()).getKey().substring((PREFIX+"dir.").length());
                String seconds=args[1] instanceof Component n?n.getString():args[1].toString();
                inbox.add(new Receipt(key,dir,Long.parseLong(seconds),p.tickCount));
            }
            log("EAST_OVERLAY client="+p.tickCount+" actual="+event.getMessage());
        }catch(RuntimeException|AssertionError ex){failure="bad client hint "+ex;}
    }
    private boolean examine(ServerPlayer p,long now,Leg mode){
        var point=choice.feet;
        var eye=p.getEyePosition();
        var aim=p.getLookAngle();
        var hit=ray(p,eye,point.add(0,.06,0));
        double gap=eye.distanceTo(point),error=miss(eye,aim,point);
        boolean clear=hit.getType()==HitResult.Type.MISS;
        boolean good=aim.y<0&&gap<=4&&error<=.4&&clear&&support(p,point)&&p.onGround()&&
                !p.isUsingItem()&&!p.isPassenger()&&RoadFooting.loaded(level,eye,point,1);
        if(now%4==0){
            if(!clear)occluded++;
            if(mode==Leg.UP&&!p.isShiftKeyDown()&&aim.y>0)sky++;
            if(mode==Leg.LOOK&&good&&!p.isShiftKeyDown())plain++;
            if(good&&p.isShiftKeyDown()&&firstSight<0)firstSight=now;
            if(mode!=Leg.MOVE)log("EAST_LOOK t="+now+" mode="+mode+" feet="+p.position()+" eye="+eye+
                    " aim="+aim+" gap="+gap+" miss="+error+" shifted="+p.isShiftKeyDown()+
                    " ground="+p.onGround()+" clear="+clear+" ready="+good+" skill="+(taught||fixture>=0));
        }
        return good;
    }

    private void arrived(ServerPlayer p,long now,Leg mode,FieldSigns signs){
        var current=signs.last(owner);
        check(signs.last(null)==null&&signs.last(choice.body)==null,"other identity could read this sign");
        check(p.position().distanceToSqr(stand)<1e-8,"player moved while reading "+stand+" -> "+p.position());
        boolean aimed=examine(p,now,mode);
        if(taught)check(fixture<0&&FieldSigns.learned(p.getPersistentData(),owner),"lost hunter lesson");
        else if(fixture<0)check(current==null&&!FieldSigns.learned(p.getPersistentData(),owner),"premature lesson or report");
        if(current!=null&&report==null){
            check(mode==Leg.READ&&(taught?seen==0&&sky>0&&plain>=3:fixture>=0&&seen>0)&&aimed&&now%4==0&&p.isShiftKeyDown()&&
                    owner.equals(current.observer())&&current.examined()==now&&current.made()==choice.tick&&
                    current.body().equals(choice.body)&&current.heading().name().toLowerCase(Locale.ROOT).equals(choice.heading),
                    "report disagrees with actual movement "+choice+" report="+current+" t="+now);
            report=current;
            log("EAST_REPORT t="+now+" report="+report+" gapTicks="+(now-choice.tick)+" foot="+choice.feet+
                    " start="+choice.start+" sourceNow="+level.getEntity(choice.body).position());
        }
        if(report!=null){
            check(report.equals(current),"looking at a stationary print refreshed it "+current);
            if(now%4==0&&now>=report.examined()+20&&p.isShiftKeyDown()&&aimed)oldTicks++;
        }
        for(Receipt receipt;(receipt=inbox.poll())!=null;){
            if(receipt.key.equals("seen")){
                check(!taught&&firstSight>=0&&fixture<0&&report==null&&sky>0&&plain>=3&&firstSight<=now,
                        "unexpected early or late observation "+receipt);
                seen++;
                readableAt=now;
                log("EAST_SEEN receivedAtServer="+now+" eligibleFrom="+firstSight+" noReport=true args=0 "+receipt);
            }else{
                check(report!=null&&(taught||fixture>=0)&&receipt.direction.equals(choice.heading)&&
                        receipt.seconds==(report.examined()-report.made())/20+reads,
                        "wrong direction or age "+receipt+" report="+report+" index="+reads);
                if(reads>0)check(now>=report.examined()+20L*reads,"repeat notice too early "+receipt);
                reads++;
                log("EAST_READ receivedAtServer="+now+" unchanged=true index="+reads+" "+receipt);
            }
        }
        if(mode==Leg.SEEN&&firstSight>=0&&seen==0)check(now-firstSight<100,"no real seen message");
        long start=taught?firstSight:fixture;
        if(mode==Leg.READ&&start>=0&&reads<2)check(now-start<180,"missing repeated read");
        if(!taught&&mode==Leg.LESSON&&fixture<0&&!p.isShiftKeyDown()&&seen>0&&now>=readableAt+6){
            check(aimed&&signs.last(owner)==null&&RoadCamp.single(level)&&p.getInventory().isEmpty(),
                    "fixture must follow a real, local, untrained observation");
            check(FieldSigns.learn(p.getPersistentData(),owner)&&FieldSigns.learned(p.getPersistentData(),owner),
                    "test skill could not be installed");
            fixture=now;
            log("EAST_SKILL_FIXTURE t="+now+" owner="+owner+" via=FieldSigns.learn seen="+seen+
                    " lastBefore=null changes=learnerNBT_only hunterLesson=false");
        }
    }

    private Vec3 previousSample;
    private volatile int scanned=-1;
    private void after(TickEvent.LevelTickEvent e){
        if(finished||e.phase!=TickEvent.Phase.END||e.level!=level||failure!=null)return;
        try{
            var p=level.getServer().getPlayerList().getPlayer(owner);
            check(p!=null&&p.isAlive()&&p.serverLevel()==level&&RoadCamp.single(level),"lost observer");
            long now=level.getGameTime();
            if(time==now)return;
            check(time<0||time+1==now,"missing END sample "+time+" -> "+now);
            time=now;
            var mode=leg;
            still=p.onGround()&&p.position().equals(previousSample)?still+1:0;previousSample=p.position();
            observe(p,now,mode);
            var signs=VoyageBook.get(level).march.signs;
            if(now%20==0)log("EAST_STEP t="+now+" mode="+mode+" player="+p.position()+" ground="+p.onGround()+
                    " hp="+p.getHealth()+" posts="+posts+" movement="+moving+" counts="+sizes());
            if(choice==null){
                check(signs.last(owner)==null&&inbox.isEmpty()&&FieldSigns.learned(p.getPersistentData(),owner)==taught,
                        "unexpected remote observation");
                if(mode==Leg.SPOT&&still>=7&&scanned!=stop){
                    var best=local(p,now);
                    if(best!=null){stand=p.position();choice=best;}
                    if(best==null&&stop==SEARCH.length-1)dump("no valid local sample at last search point");
                    scanned=stop;
                }
            }else arrived(p,now,mode,signs);
        }catch(RuntimeException|AssertionError ex){
            dump(ex.toString());failure=ex.toString();
        }
    }
    private void next(Leg to){
        log("EAST_LEG from="+leg+" to="+to+" server="+time+" clock="+age);
        age=0;leg=to;
    }
    private boolean go(Minecraft mc,double x,double z){
        boolean reached=walk.go(mc,x,z,.32);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return reached&&mc.player.onGround();
    }
    private boolean aim(Minecraft mc){
        var f=choice.feet;
        return walk.face(mc,f.x,f.y,f.z);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(failure!=null)throw new IllegalStateException(failure);
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        check(mc.screen==null&&p.isAlive()&&age++<780,"east timeout "+leg+" player="+p.position()+
                " stop="+stop+" candidate="+choice+" seen="+seen+" read="+reads+" fixture="+fixture);
        walk.stop(mc);
        mc.options.keyDown.setDown(false);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        mc.options.keyShift.setDown(leg==Leg.SEEN||leg==Leg.READ);
        switch(leg){
            case LANE->{if(go(mc,.5,.5))next(Leg.FORK);}
            case FORK->{if(go(mc,69,2.1))next(Leg.WATCH);}
            case WATCH->{
                if(posts!=7||!walk.face(mc,96.5,85.95,8.5)||age<14)break;
                int visible=0;
                for(var e:mc.level.entitiesForRendering())
                    if(e instanceof RoadFighter f&&f.isAlive()&&f.raider()&&p.hasLineOfSight(f))visible++;
                if(visible>0&&RoadCampVisual.burning()&&photo.test(mc,SHOTS.get(0))){
                    log("EAST_WATCH visible="+visible+" priorToLine="+p.position());next(Leg.EXPOSE);
                }
            }
            case EXPOSE->{if(go(mc,84.85,2.25)&&triggered)next(Leg.BACK);}
            case BACK->{
                if(p.getX()<=62.3){next(Leg.QUIET);break;}
                if(walk.face(mc,110,p.getEyeY(),p.getZ()))mc.options.keyDown.setDown(true);
                if(p.horizontalCollision&&p.onGround())mc.options.keyJump.setDown(true);
            }
            case QUIET->{if(retreat>=0&&time-retreat>=220&&still>=6)next(Leg.MOVE);}
            case MOVE->{
                check(stop<SEARCH.length,"no visible retained footsteps on east approach");
                if(go(mc,SEARCH[stop][0],SEARCH[stop][1]))next(Leg.SPOT);
            }
            case SPOT->{
                if(scanned!=stop)break;
                if(choice!=null)next(Leg.UP);
                else{stop++;next(Leg.MOVE);}
            }
            case UP->{
                if(walk.face(mc,p.getX()+3,p.getEyeY()+1,p.getZ())&&sky>=2)next(Leg.LOOK);
            }
            case LOOK->{if(aim(mc)&&plain>=3&&photo.test(mc,SHOTS.get(1)))next(taught?Leg.READ:Leg.SEEN);}
            case SEEN->{if(aim(mc)&&seen>0&&photo.test(mc,SHOTS.get(2)))next(Leg.LESSON);}
            case LESSON->{if(aim(mc)&&fixture>=0&&time-fixture>=24)next(Leg.READ);}
            case READ->{
                if(!aim(mc))break;
                if(taught&&!capturedFirst){
                    if(reads>0)capturedFirst=photo.test(mc,RETURN_SHOTS.get(2));
                }else if(reads>=2&&photo.test(mc,SHOTS.get(3)))next(Leg.DONE);
            }
            case DONE->{return age>=12&&!p.isShiftKeyDown();}
        }
        return false;
    }

    @Override public void verify(ServerPlayer p){
        finished=true;
        var bus=MinecraftForge.EVENT_BUS;
        bus.unregister(end);bus.unregister(notice);
        sample(p);
        var signs=VoyageBook.get(level).march.signs;
        check(failure==null&&leg==Leg.DONE&&(taught?seen==0&&capturedFirst:seen>=1)&&reads>=2&&choice!=null&&report!=null&&
                owner.equals(report.observer())&&report.equals(signs.last(owner))&&
                (taught?fixture<0&&report.examined()==firstSight:report.examined()>fixture&&fixture>firstSight)&&
                firstSight>choice.tick&&oldTicks>0&&
                triggerAndReturn()&&FieldSigns.learned(p.getPersistentData(),owner)&&!p.isShiftKeyDown()&&
                p.position().distanceToSqr(stand)<1e-8&&distance>(taught?110:145)&&inbox.isEmpty(),"incomplete east proof "+failure);
        log("REGIONAL_TRACKS_EAST_OK seen="+seen+" read="+reads+" source="+choice.body+" made="+choice.tick+
                " examined="+report.examined()+" heading="+choice.heading+" slot="+choice.slot+" fixture="+!taught+
                " repeatStable=true silver=6 jobs=0 hpLow="+low+" metres="+distance+" blockedSamples="+occluded);
    }
    private boolean triggerAndReturn(){
        return triggered&&retreat>=0&&time-retreat>=220&&posts==7&&moving>0&&supported>0&&RoadCamp.state(level)==3;
    }
}
