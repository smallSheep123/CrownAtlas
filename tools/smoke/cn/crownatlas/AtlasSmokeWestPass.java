package cn.crownatlas;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** The first west-road pass, not a staged battle. Bodies can appear as they
 * enter range. In the crossing itself every man must actually walk past all
 * twelve men of the other column and leave a clear path between the files. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestPass implements AtlasSmokeRegional {
    private enum Step { NORTH, WEST, STATION, BEND, HILL, ROAD, SHOULDER, COPPER, WHEAT,
                        ASK, ANSWER, BACK, CROSS, WAIT, CENTER, THROUGH, CLEAR, DONE }
    private final List<String> frames;
    private final boolean atNight;
    private volatile int paired,lampPeak,litFaces;
    private static List<String> frameNames(String prefix){
        return List.of(prefix+"station",prefix+"copper",prefix+"wheat",prefix+"officer",prefix+"cross",prefix+"clear");
    }
    private static final double X=11460.55,VERGE=8002.25;
    private static final int N=24;
    private static final AABB CUT=new AABB(11320,50,7980,11602,110,8020);
    private static volatile AtlasSmokeWestPass active;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line line=CoachMotion.route(134,123);
    private final UUID who;
    private final ServerLevel level;
    private final RoadFighter[] actors=new RoadFighter[N];
    private final Vec3[] feet=new Vec3[N];
    private final UUID[] id=new UUID[N];
    private final int[] entity=new int[N];
    private final double[] travelled=new double[N];
    private final boolean[][] across=new boolean[N][N];
    private final HashSet<UUID> roster=new HashSet<>();
    private Vec3 last;
    private UUID batch;
    private long now,start,verge=-1;
    private double walked,closest=100,clearance=100,shortest;
    private int together,live,midSteps;
    private boolean turn,station;
    private volatile boolean ready,asked,met,crossed,clear;
    private volatile int passes;
    private volatile long elapsed=-1;
    private volatile Step step=Step.NORTH;
    private int age,answers,view;
    private boolean writing;
    private boolean report;

    AtlasSmokeWestPass(ServerPlayer p,boolean atNight){
        this.atNight=atNight;frames=frameNames(atNight?"regional_west_lamp_":"regional_west_pass_");
        who=p.getUUID();level=p.serverLevel();last=p.position();
        check(level.getDayTime()==(atNight?18000:level.getGameTime()),"wrong starting light");
        check(p.distanceToSqr(11721.5,71,8124.5)<.01&&line!=null&&
                level.getServer().getPlayerCount()==1,"not a fresh Sandford walk");
        active=this;
    }
    @Override public List<String> frames(){return frames;}
    static boolean details(TranslatableContents line,int side,int town){
        var args=line.getArgs();
        return args.length==3&&args[0] instanceof Component faction&&
                faction.getString().equals(SandColors.name(side).getString())&&
                "12".equals(String.valueOf(args[1]))&&args[2] instanceof Component goal&&
                goal.getString().equals(Waystation.town(town).getString());
    }
    @SubscribeEvent public static void conversation(ClientChatReceivedEvent.System event){
        var a=active;
        if(a!=null&&a.asked&&!event.isCanceled()&&event.getMessage().getContents() instanceof TranslatableContents msg&&
                msg.getKey().equals("journey.crownatlas.west.officer")){
            a.answers++;
            a.report=details(msg,2,123);
        }
    }
    private static boolean wheat(int i){return i%6<3;}
    // The surveyed road climbs and bends. Use its local centre rather than
    // a fixed world Z: the line has moved over a metre by the last frame.
    private double offset(Vec3 p){
        var station=line.at(134,11601.5-p.x);
        double yaw=toRadians(station.yaw());
        return (p.x-station.x())*cos(yaw)+(p.z-station.z())*sin(yaw);
    }
    private void checkBody(ServerPlayer p,int i,RoadFighter f){
        Vec3 v=f.position();
        check(f.isAlive()&&f.getHealth()==20&&f.sandIndex()==i&&f.slot()==i%6&&
                f.gateSide()==(wheat(i)?3:4)&&!f.visibleEnemy()&&!f.gateHostile(p)&&
                !f.swinging&&f.arrowsSpent()==0&&level.getEntity(f.getUUID())==f,
                "changed or hostile soldier "+i+" at "+v);
        if(actors[i]==null){
            var group=SandFront.group(batch,i);
            check(who.equals(f.owner())&&group.equals(f.run())&&f.getUUID().equals(RoadFighter.id(level,group,i%6)),
                    "wrong campaign identity "+i);
            if(i==0||i==3)check(f.isCustomNameVisible()&&f.getCustomName()!=null&&
                    f.getCustomName().getContents() instanceof TranslatableContents name&&
                    name.getKey().equals("journey.crownatlas.west.captain"),"missing lead officer "+i);
            check(roster.add(f.getUUID()),"one body counts twice "+i);
            actors[i]=f;id[i]=f.getUUID();entity[i]=f.getId();
        }else{
            check(actors[i]==f&&entity[i]==f.getId()&&id[i].equals(f.getUUID()),"replaced soldier "+i);
            double d=v.subtract(feet[i]).horizontalDistance();
            check(d<.75&&abs(v.y-feet[i].y)<=1,"non-walking step "+i+" "+feet[i]+" -> "+v);
            travelled[i]+=d;
        }
        feet[i]=v;
        check(!f.getBoundingBox().intersects(p.getBoundingBox()),"march through civilian "+i);
        if(abs(v.x-X)<30){
            double room=offset(v)*(wheat(i)?-1:1);
            check(room>.65,"centre occupied by "+i+" at "+v);
            clearance=min(clearance,room);
        }
    }
    private void count(WestCampaign f){
        int inWorld=0;
        for(var a:level.getEntitiesOfClass(RoadFighter.class,CUT,u->u.isAlive()&&u.gateSide()>=3)){
            int i=a.sandIndex();
            check(i>=0&&i<N&&f.scene.fighter(i)==a&&actors[i]==a,"extra body "+i);
            inWorld++;
        }
        check(inWorld==live,"incorrect physical roster "+inWorld+"/"+live);
    }
    private void observe(ServerPlayer p,WestCampaign f,long t){
        live=0;
        double gap=100;
        for(int i=0;i<N;i++){
            var a=f.scene.fighter(i);
            if(a==null){
                check(!ready||crossed&&p.distanceToSqr(feet[i])>55*55,"vanished soldier "+i+" at "+t);
                continue;
            }
            checkBody(p,i,a);live++;
            gap=min(gap,abs(a.getX()-X));
            for(int j=0;j<i;j++){
                var b=f.scene.fighter(j);
                if(b==null)continue;
                check(!a.getBoundingBox().intersects(b.getBoundingBox()),"overlap "+i+" / "+j+" tick="+t);
                closest=min(closest,a.position().subtract(b.position()).horizontalDistance());
            }
        }
        if(t%16==0)count(f);
        if(live<N){
            check(!ready&&t<510||crossed,"not all files entered by "+t+" live="+live);
            return;
        }
        if(!ready){
            check(t<510&&roster.size()==N&&feet[0].x<feet[3].x-12,"late formation");
            count(f);
            log("WEST_FULL batch="+batch+" elapsed="+t+" wheat=12 copper=12 distinct="+roster.size());
            ready=true;
        }
        together++;
        int progress=0;
        for(int i=0;i<N;i++)if(wheat(i)){
            for(int j=0;j<N;j++)if(!wheat(j)){
                double dx=feet[i].x-feet[j].x;
                if(dx>0)across[i][j]=true;
                check(!across[i][j]||dx>-.25,"reversed an observed pass");
                if(across[i][j])progress++;
            }
        }
        passes=progress;
        if(!crossed&&progress==144){
            shortest=Double.MAX_VALUE;
            for(int i=0;i<N;i++)shortest=min(shortest,travelled[i]);
            check(met&&t>650&&t<910&&shortest>38&&closest>.6&&clearance>.65,"incomplete crossing "+t);
            log("WEST_CROSS batch="+batch+" elapsed="+t+" pairs=144 together="+together+
                    " shortest="+shortest+" spacing="+closest+" centre="+clearance);
            crossed=true;
        }
        if(crossed&&gap>=4)clear=true;
    }
    @Override public void sample(ServerPlayer p){
        var b=VoyageBook.get(level);var f=WestCampaign.get(level);
        long clock=level.getGameTime();
        double stride=p.position().subtract(last).horizontalDistance();
        check(p.serverLevel()==level&&p.getUUID().equals(who)&&p.getHealth()==20&&p.isAlive()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&p.getInventory().isEmpty()&&
                !b.locked()&&b.coins(who)==6&&b.escorts.live(who)==null&&b.contract(who)==null&&
                stride<1.3&&(atNight?18000:clock)==level.getDayTime()&&(now==0||clock==now+1),"civilian or clock changed "+clock);
        now=clock;walked+=stride;last=p.position();
        if(!turn&&p.distanceToSqr(11721.5,p.getY(),7996.5)<1)turn=true;
        if(turn&&!station&&p.distanceToSqr(11601.5,71.5,7996.5)<1.45)station=true;
        if(verge<0&&p.distanceToSqr(X,p.getY(),VERGE)<.35){
            check(turn&&station&&walked>387&&clock<2400&&!f.met(who),"late or skipped approach");
            verge=now;
            log("WEST_VERGE at="+now+" north=true station=134 walked="+walked+" silver=6");
        }
        if(f.phase()!=WestCampaign.Phase.MARCH){
            check(batch==null&&clock<2405,"no first march at "+clock);return;
        }
        if(batch==null){
            start=f.started();batch=f.batch();
            check(verge>=0&&batch!=null&&abs(start-2400)<=1&&now-start<=2,"not the opening pass");
            log("WEST_START batch="+batch+" start="+start+" plan="+f.plan());
        }
        check(batch.equals(f.batch())&&f.plan()==WestRoute.Plan.PASS&&f.started()==start,"battle or new order");
        if(f.met(who)&&!met){
            var commander=f.scene.fighter(3);
            check(asked&&commander!=null&&commander==actors[3]&&p.hasLineOfSight(commander)&&
                    p.distanceToSqr(commander)<16,"remote or wrong officer");
            log("WEST_MET batch="+batch+" elapsed="+(now-start)+" index=3 empty=true distance="+p.distanceTo(commander));
            met=true;
        }
        if(met)check(f.met(who),"lost contact history");
        observe(p,f,now-start);
        if(step==Step.THROUGH&&stride>.03){
            check(clear&&abs(offset(last))<.53,"left road centre "+last);
            midSteps++;
        }
        elapsed=now-start;
    }

    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.26)&&mc.player.onGround())return true;
        mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround());
        return false;
    }
    private void next(Step value){step=value;age=0;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,int frame,boolean positioned){
        if(!writing&&!positioned)return false;
        writing=!capture.test(mc,frames.get(frame));
        return !writing;
    }
    private RoadFighter leader(Minecraft mc,int i){
        return ready&&mc.level.getEntity(entity[i]) instanceof RoadFighter f&&f.isAlive()&&id[i].equals(f.getUUID())?f:null;
    }
    private boolean face(Minecraft mc,RoadFighter f){
        return f!=null&&walk.face(mc,f.getX(),f.getEyeY()-.26,f.getZ())&&mc.player.hasLineOfSight(f);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(atNight&&elapsed>=0){
            int n=LanternGlow.sources(),faces=LanternGlow.faces();
            check(n>=0&&n<=2&&faces<=n*Lamplight.CELLS,"unbounded standard lights");
            lampPeak=max(lampPeak,n);litFaces=max(litFaces,faces);
            if(n==2&&faces>0)paired++;
        }
        check(mc.screen==null&&RoadPulse.meter()<0&&p.getInventory().isEmpty(),"unexpected menu, fight or equipment");
        if(++age%320==0)log("WEST_WALK step="+step+" elapsed="+elapsed+" feet="+p.position()+" passed="+passes);
        check(age<1600&&elapsed<1100,"west route stalled "+step+" at "+p.position()+" time="+elapsed);
        switch(step){
            case NORTH->{if(go(mc,11721.5,7996.5))next(Step.WEST);}
            case WEST->{if(go(mc,11601.5,7996.5))next(Step.STATION);}
            case STATION->{
                view=mc.options.renderDistance().get();
                check(view>=8,"use at least eight view chunks");
                if(photo(mc,capture,0,walk.face(mc,11562.5,72.3,7996.5)&&age>=5))next(Step.BEND);
            }
            case BEND->{if(go(mc,11521.5,7996.5))next(Step.HILL);}
            case HILL->{if(go(mc,11481.5,7997.65))next(Step.ROAD);}
            case ROAD->{if(go(mc,X,7998.78))next(Step.SHOULDER);}
            case SHOULDER->{if(go(mc,X,VERGE))next(Step.COPPER);}
            case COPPER,WHEAT->{
                boolean east=step==Step.COPPER;
                var officer=leader(mc,east?3:0);
                if(photo(mc,capture,east?1:2,face(mc,officer)&&p.distanceTo(officer)<(east?31:24)))
                    next(east?Step.WHEAT:Step.ASK);
            }
            case ASK->{
                var officer=leader(mc,3);
                if(face(mc,officer)&&p.distanceTo(officer)<3.05&&p.getMainHandItem().isEmpty()&&
                        mc.hitResult instanceof EntityHitResult h&&h.getEntity()==officer){
                    asked=true;
                    check(mc.gameMode.interact(p,officer,InteractionHand.MAIN_HAND).consumesAction(),"officer refused");
                    next(Step.ANSWER);
                }
            }
            case ANSWER->{
                face(mc,leader(mc,3));
                if(answers>0)check(report&&answers==1,"wrong copper strength or destination");
                if(photo(mc,capture,3,age>=4&&met&&report))next(Step.BACK);
            }
            case BACK->{if(go(mc,X,8006.6))next(Step.CROSS);}
            case CROSS->{
                boolean aim=walk.face(mc,X-2,77.5,7998.8);
                if(!writing&&aim){
                    int sides=0;
                    for(int i=0;i<N;i++){
                        var u=leader(mc,i);
                        if(u!=null&&abs(u.getX()-X)<8&&p.hasLineOfSight(u))sides|=wheat(i)?1:2;
                    }
                    aim=sides==3&&passes>0&&passes<144;
                }
                if(photo(mc,capture,4,aim))next(Step.WAIT);
            }
            case WAIT->{if(clear)next(Step.CENTER);}
            case CENTER->{if(go(mc,X,7998.78))next(Step.THROUGH);}
            case THROUGH->{if(go(mc,11440.58,7999.85))next(Step.CLEAR);}
            case CLEAR->{
                if(photo(mc,capture,5,walk.face(mc,11422,83.5,8001)&&age>=6))next(Step.DONE);
            }
            case DONE->{return age>4;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var f=WestCampaign.get(level);
        check(step==Step.DONE&&crossed&&clear&&answers==1&&report&&f.met(who)&&passes==144&&
                midSteps>=60&&walked>419&&p.distanceToSqr(11440.58,p.getY(),7999.85)<1&&
                f.phase()==WestCampaign.Phase.MARCH&&elapsed<WestRoute.duration(WestRoute.Plan.PASS),"short west walk");
        if(atNight){
            log("WEST_LAMP start=18000 sources="+lampPeak+" paired="+paired+" faces="+litFaces);
            check(lampPeak==2&&paired>=3&&litFaces>0,"never saw two lit standards at night");
        }
        log("REGIONAL_WEST_PASS_OK batch="+batch+" view="+view+" replied="+answers+" copper=12 destination=123 elapsed="+elapsed+
                " centreSteps="+midSteps+" walked="+walked+" hp=20 silver=6 neutral=true natural="+!atNight);
    }
}
