package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Isolated survey, new scratch world only. Ordinary play uses the unmodified
 * schedules. Count contiguous server motion, never a camera cut or virtual
 * catch-up, as distance walked. No global event timing is charged to NPCs. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRoadBudget {
    private static final String ROAD="crownatlas_road_folk_v1",STREET="crownatlas_street_life_v1";
    private static final String EAST="herbs/1",WEST="dispatch/2",BAY="herbs/3";
    private static final String QUAY=StreetLifeRoutes.QUAY.id(),RIDGE=StreetLifeRoutes.RIDGE.id();
    private static final String[] STOPS={"meet","quay","ridge","cover","night","green",
            "cart","reed","road","pass","east","dock"};
    private static volatile Survey run;
    private static boolean requested(){
        return Path.of(System.getProperty("atlas.views","")).endsWith("roadbudget.tsv");
    }
    private static boolean scratch(ServerLevel world){
        var server=world.getServer();
        var save=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=save.getParent().getParent();
        return server.isSingleplayer()&&world==server.overworld()&&
                world.getChunkSource().getGenerator() instanceof MapGenerator&&
                save.getFileName().toString().matches("AtlasQA-[0-9a-f-]{36}")&&
                server.getWorldData().getLevelName().equals(save.getFileName().toString())&&
                save.getParent().endsWith("saves")&&home.getParent().endsWith(".localbuild")&&
                home.getFileName().toString().matches("atlas-qa-[A-Za-z0-9]+");
    }
    @SubscribeEvent
    public static void beforeLogin(ServerStartedEvent event){
        if(!requested())return;
        ServerLevel level=event.getServer().overworld();
        if(level==null||!scratch(level)||!level.players().isEmpty())return;
        run=new Survey(level);
        try{run.emptyProbe();}catch(RuntimeException e){run.failure=e;}
    }
    static void visit(ServerPlayer p,View v){
        if(!v.name().contains("_budget_"))return;
        var s=run;
        check(s!=null&&s.level==p.serverLevel()&&scratch(s.level),"missing isolated pre-login probe");
        if(s.failure!=null)throw s.failure;
        check(s.stop==null||s.stop.ok,"preceding road budget stop incomplete");
        check(s.row<STOPS.length&&v.name().endsWith("_"+STOPS[s.row]),"unexpected budget route "+v.name());
        s.stop=new Stop(p,v,STOPS[s.row++]);
        if(s.stop.type.equals("east"))s.forecast=s.data().save(new CompoundTag()).getCompound(EAST);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent e){
        var s=run;
        if(e.phase!=TickEvent.Phase.END||s==null||s.failure!=null||s.stop==null||s.finished||
                e.getServer()!=s.level.getServer())return;
        try{s.watch();}catch(RuntimeException failure){s.failure=failure;}
    }
    static boolean ready(Minecraft mc,View v){
        if(!v.name().contains("_budget_"))return true;
        var s=run;
        if(s==null||s.stop==null||!s.stop.name.equals(v.name()))return false;
        if(s.failure!=null)throw s.failure;
        var at=s.stop;
        if(v.walk()==0&&at.look>=0){
            if(!(mc.level.getEntity(at.look) instanceof Wayfarer mob))return false;
            var aim=mob.position().add(0,1.1,0).subtract(mc.player.getEyePosition());
            mc.player.setYRot((float)toDegrees(atan2(-aim.x,aim.z)));
            mc.player.setYHeadRot(mc.player.getYRot());
            mc.player.setXRot((float)-toDegrees(atan2(aim.y,aim.horizontalDistance())));
        }
        return at.ok;
    }

    private static final class Stop {
        final ServerPlayer player;
        final String name,type;
        final boolean walk;
        Vec3 last;
        int age,dwell,peak;
        double metres;
        volatile boolean ok;
        volatile int look=-1;
        Stop(ServerPlayer p,View view,String type){
            player=p;name=view.name();this.type=type;walk=view.walk()>0;
            last=p.position();
        }
    }
    private static final class Track {
        final UUID uuid;
        final boolean through;
        Vec3 last;
        int body=-1,seen=-1,joins,blocked,moving,collisions;
        double metres;
        Track(ServerLevel level,String id){
            uuid=Wayfarer.stableId(level,id);
            through=id.startsWith("dispatch/")||id.startsWith("herbs/")||id.startsWith("greenroad/");
        }
    }
    private static final class Survey {
        final ServerLevel level;
        final Map<String,Track> records=new HashMap<>();
        volatile Stop stop;
        volatile RuntimeException failure;
        CompoundTag forecast;
        int row,ticks,peak,deckPeak,guestPeak,roadPeak,nearPeak,localPeak,joins,exits,returns,activeTicks,walkRows;
        int bayBody=-1;
        boolean met,unloaded,returned,finished;
        double playerMetres,roadMetres,localMetres,nearest=Double.POSITIVE_INFINITY,side,maxStep;
        Survey(ServerLevel world){level=world;}
        RoadFolk data(){
            return level.getDataStorage().get(t->{throw new IllegalStateException("inactive road ledger");},ROAD);
        }
        void emptyProbe(){
            var chunks=level.getChunkSource();
            int before=chunks.getLoadedChunksCount();
            check(level.players().isEmpty()&&level.getForcedChunks().isEmpty(),"nonempty test world");
            for(int i=0;i<200;i++){
                Travellers.population(level);
            }
            check(before==chunks.getLoadedChunksCount()&&level.getForcedChunks().isEmpty(),"idle chunk load");
            check(data()==null&&level.getDataStorage().get(t->{throw new IllegalStateException("inactive street ledger");},
                    STREET)==null,"idle roster allocation");
            for(var entity:level.getAllEntities())check(!(entity instanceof Wayfarer),"idle spawn");
            log("BUDGET_EMPTY players=0 pairs=200 chunks="+before+" delta=0 forced=0 roster=0 bodies=0");
        }
        Wayfarer find(String id){
            Track r=records.get(id);
            return r!=null&&r.seen==ticks&&(level.getEntity(r.body) instanceof Wayfarer mob)?mob:null;
        }
        boolean resumed(String key){
            var r=records.get(key);
            return r!=null&&r.joins>=2&&r.seen==ticks;
        }
        void observe(Wayfarer mob,Track t){
            String id=mob.identity();
            check(t.seen!=ticks&&t.uuid.equals(mob.getUUID())&&level.getEntity(t.uuid)==mob,"duplicate "+id);
            check(mob.isAlive()&&!mob.isPassenger()&&!mob.isInWaterOrBubble(),"bad actor "+id);
            if(t.seen!=ticks-1){
                check(t.body!=mob.getId(),"same body restored "+id);
                if(t.joins++>0)returns++;
                joins++;t.body=mob.getId();t.blocked=0;
                if(id.equals(EAST)&&stop.type.equals("east"))reappearance(mob,t);
            }else{
                check(t.body==mob.getId(),"instant replacement "+id);
                var delta=mob.position().subtract(t.last);
                double step=delta.horizontalDistance();
                check(step<.50&&abs(delta.y)<.75,"jump "+id+" at "+t.last+" delta="+delta);
                maxStep=max(maxStep,step);
                t.metres+=step;
                if(t.through)roadMetres+=step;else localMetres+=step;
                if(mob.horizontalCollision)t.collisions++;
                if(step>.025)t.moving++;
                t.blocked=mob.activity()==WALK&&step<.01?t.blocked+1:0;
                check(t.blocked<80,"walking in place "+id+" at "+t.last);
            }
            t.seen=ticks;t.last=mob.position();
        }
        void reappearance(Wayfarer mob,Track t){
            long elapsed=level.getGameTime()-forecast.getLong("time");
            double pace=PilgrimWay.pace(3);
            var actual=mob.position();
            var expected=PilgrimWay.reed().locate(forecast.getDouble("phase")+elapsed*pace);
            var error=hypot(actual.x-expected.x(),actual.z-expected.z());
            check(unloaded&&elapsed>100&&t.joins>=2&&error<.20,"missed route resume error="+error);
            returned=true;
            log("BUDGET_RESUME id="+EAST+" uuid="+t.uuid+" body="+t.body+" elapsed="+elapsed+
                    " pos="+actual+" phaseError="+error+" unloaded=true");
        }
        void watch(){
            Stop at=stop;
            ticks++;at.age++;
            check(at.age<=1900,"budget timeout "+at.name+" actors="+records.keySet());
            check(level.players().size()==1&&at.player.isAlive()&&!at.player.getAbilities().flying,"not on foot");
            if(at.walk){
                double movement=at.player.position().subtract(at.last).horizontalDistance();
                check(movement<2.5,"unexpected player displacement "+movement);
                at.metres+=movement;playerMetres+=movement;
                if(at.metres>=5&&at.metres-movement<5)walkRows++;
                at.last=at.player.position();
            }
            int local=0,road=0,near=0,deck=0,guests=0;
            for(var entity:level.getAllEntities())if(entity instanceof Wayfarer mob){
                String id=mob.identity();
                if(GuestProbe.guest(mob)){guests++;continue;}
                if(id.startsWith("deck/")){deck++;continue;}
                Track t=records.computeIfAbsent(id,key->new Track(level,key));
                observe(mob,t);
                if(t.through)road++;else local++;
                double range=at.player.position().subtract(mob.position()).horizontalDistance();
                if(range<=12)near++;
                if(at.age>3)check(range<=101,"out-of-range "+id+" d="+range);
            }
            for(var t:records.values())if(t.seen==ticks-1)exits++;
            var b=RoadFolk.budget(level);
            check(road==b.live()&&b.live()==b.created()-b.retired()&&b.peak()<=5&&
                    b.maxScans()<=5&&b.maxProbes()<=95,"road budget live="+road+" "+b);
            check(local<=4&&road+local<=8&&level.getForcedChunks().isEmpty(),"local or chunk budget");
            if(!unloaded&&row>=3&&row<=9&&ticks%20==0)
                unloaded=level.getChunkSource().getChunkNow(2119>>4,38>>4)==null;
            roadPeak=max(roadPeak,road);localPeak=max(localPeak,local);deckPeak=max(deckPeak,deck);
            guestPeak=max(guestPeak,guests);
            nearPeak=max(nearPeak,near);at.peak=max(at.peak,road+local);peak=max(peak,at.peak);
            if(road+local>0)activeTicks++;
            if(at.ok)return;
            if(at.age%250==0)log("BUDGET_TRACE view="+at.name+" ticks="+at.age+" live="+(local+road)+" "+b);
            if(!settled(at))return;
            log("BUDGET_STOP view="+at.name+" t="+ticks+" wait="+at.age+" peak="+at.peak+
                    " through="+road+" local="+local+" within12="+near+" unload="+unloaded);
            if(row==STOPS.length)finish(b);
            at.ok=true;
        }
        boolean settled(Stop at){
            switch(at.type){
                case "meet" -> {
                    var a=find(EAST);var b=find(WEST);
                    if(a==null||b==null)return false;
                    if(!met)check(b.getX()-a.getX()>12,"arrived too late at meeting");
                    met=true;at.look=a.getId();
                    nearest=min(nearest,a.position().subtract(b.position()).horizontalDistance());
                    side=max(side,abs(a.getZ()-b.getZ()));
                    check(nearest>.62,"pedestrian contact");
                    if(a.getX()-b.getX()<4)return false;
                    check(nearest<3.4&&side>.9&&records.get(EAST).moving>90&&
                            records.get(WEST).moving>90,"missed avoidance");
                    return true;
                }
                case "cover","night" -> {
                    var a=find(BAY);
                    if(a==null)return false;
                    boolean night=at.type.equals("night");
                    at.look=a.getId();
                    if(night)check(a.getId()==bayBody,"replaced under cover");
                    boolean dry=level.isRaining()&&a.activity()==(night?REST:SHELTER)&&
                            hypot(a.getX()-816.5,a.getZ()-30.5)<.6&&
                            !level.canSeeSky(a.blockPosition())&&!level.isRainingAt(a.blockPosition());
                    at.dwell=dry?at.dwell+1:0;
                    if(at.dwell<20||at.age<60)return false;
                    bayBody=a.getId();
                    return true;
                }
                case "cart","road" -> {return at.age>=66;}
                default -> {
                    String id=switch(at.type){
                        case "quay","dock" -> QUAY;
                        case "ridge","pass" -> RIDGE;
                        case "green" -> GreenWay.GREEN;
                        case "reed" -> BAY;
                        case "east" -> EAST;
                        default -> throw new IllegalArgumentException(at.type);
                    };
                    var mob=find(id);
                    if(mob==null)return false;
                    at.look=mob.getId();
                    if(at.type.equals("reed")||at.type.equals("pass")||at.type.equals("east")||at.type.equals("dock"))
                        check(resumed(id),"not restored "+id);
                    if(at.type.equals("green")&&(!mob.hauling()||mob.activity()!=WALK))return false;
                    return at.age>=124;
                }
            }
        }
        void finish(RoadFolk.Budget b){
            check(met&&unloaded&&returned&&returns>=4&&joins-exits==b.live()+countLocals(),"missing recycle");
            check(walkRows==3&&playerMetres>35&&roadMetres>68&&localMetres>20&&nearPeak>=1,
                    "short walk "+playerMetres+"/"+roadMetres+"/"+localMetres);
            check(!level.getForcedChunks().iterator().hasNext(),"forced chunks");
            for(var r:records.entrySet()){
                var t=r.getValue();
                log("BUDGET_ACTOR id="+r.getKey()+" uuid="+t.uuid+" bodies="+t.joins+" m="+t.metres+
                        " moving="+t.moving+" collisions="+t.collisions);
            }
            log("BUDGET_PASS view="+level.getServer().getPlayerList().getViewDistance()+
                    " sim="+level.getServer().getPlayerList().getSimulationDistance()+" ticks="+ticks+
                    " occupied="+activeTicks+" ids="+records.size()+" peak="+peak+" roadPeak="+roadPeak+
                    " localPeak="+localPeak+" within12Peak="+nearPeak+" deckPeak="+deckPeak+" guestPeak="+guestPeak+
                    " created="+joins+" retired="+exits+" returned="+returns+" playerM="+playerMetres+
                    " roadM="+roadMetres+" localM="+localMetres+" maxStep="+maxStep+
                    " meetGap="+nearest+" lateral="+side+" forced=0 "+b);
            finished=true;
        }
        int countLocals(){
            int n=0;
            for(var t:records.values())if(!t.through&&t.seen==ticks)n++;
            return n;
        }
    }
}
