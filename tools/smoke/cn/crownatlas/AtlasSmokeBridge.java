package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Observe traffic from the bank. Only the fresh timetable is synchronised;
 * admission, path finding, reservations, footing and departures are live. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeBridge {
    private static volatile AtlasSmokeBridge active;
    private final ServerLevel level;
    private final UUID player;
    private final Vec3 feet;
    private final int sign;
    private final AtlasSmokeGreeting greeting;
    private final UUID[] who=new UUID[6];
    private final int[] bodies={-1,-1,-1,-1,-1,-1},edge=new int[2],queue=new int[2];
    private final Vec3[] last=new Vec3[6];
    private final double[] moved=new double[6];
    private volatile int ready;
    private int ticks,stopped,held,peakWait,queued,passing,shots;
    private volatile boolean done;
    private volatile RuntimeException failure;
    private double closest=100;
    private CompletableFuture<Boolean> writing;

    private AtlasSmokeBridge(ServerPlayer p,Mark at){
        player=p.getUUID();level=p.serverLevel();feet=at.position();
        sign=at.view().name().endsWith("_east")?1:-1;
        greeting=AtlasSmokeGreeting.observe(at.view().name());
        for(int i=0;i<6;i++)who[i]=Wayfarer.stableId(level,i<4?GreenWay.id(i):i==4?PackRoad.GUIDE:PackRoad.BEAST);
        var budget=PackTrain.budget(level);
        check(level.getServer().getWorldData().getLevelName().startsWith("AtlasQA-")&&level.players().size()==1&&
                (budget==null||!budget.present()&&budget.visits()==0),"requires a fresh world");
        for(var id:who)check(level.getEntity(id)==null,"late fixture");
        // Two pedestrians approach the bridge; two are catching the mule.
        // Reverse the order of entry in the westbound case.
        double x=sign==1?418.2:443;
        double[] starts=sign==1?new double[]{448,455,411.7,406.5}:new double[]{410,403,449,455};
        var c=new PackRoad.Clock();
        c.phase=sign==1?PackRoad.REST:PackRoad.back()+PackRoad.REST;
        while((c.now().guide().x()-x)*sign<0){
            check(++c.phase<PackRoad.period(),"missing span");
        }
        try{
            var ctor=PackTrain.class.getDeclaredConstructor(CompoundTag.class);
            ctor.setAccessible(true);
            level.getDataStorage().set(PackTrain.KEY,ctor.newInstance(c.write(level.getGameTime())));
            var people=RoadFolk.class.getDeclaredField("people");people.setAccessible(true);
            var road=level.getDataStorage().get(t->{throw new IllegalStateException("no timetable");},"crownatlas_road_folk_v1");
            check(road!=null,"no active timetable");
            var group=(Object[])people.get(road);
            for(int i=0;i<4;i++){
                var walker=group[PilgrimWay.COUNT+i];
                var load=walker.getClass().getDeclaredMethod("load",CompoundTag.class);load.setAccessible(true);
                var way=i==3?ThroughWay.road():GreenWay.road(i);
                int n=0;
                while(n<way.last()&&way.point(n+1).x()<starts[i])n++;
                var a=way.point(n);var b=way.point(n+1);
                double d=way.at(n)+(way.at(n+1)-way.at(n))*(starts[i]-a.x())/(b.x()-a.x());
                var clock=new CompoundTag();clock.putLong("time",level.getGameTime());
                clock.putDouble("phase",way.phase(d,(i<2)==(sign<0)));
                load.invoke(walker,clock);
            }
        }catch(ReflectiveOperationException failure){throw new IllegalStateException(failure);}
        log("BRIDGE_BEGIN east="+(sign==1)+" clockOnly=true phase="+c.phase+" starts="+Arrays.toString(starts));
    }
    static boolean matches(View v){return v.name().equals("sky_hurdle_east")||v.name().equals("sky_hurdle_west")||
            AtlasSmokeGreeting.matches(v.name());}
    static void begin(ServerPlayer p,Mark at){active=new AtlasSmokeBridge(p,at);}
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent e){
        if(active!=null&&active.level.getServer()==e.getServer())active=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent e){
        var s=active;
        if(s==null||s.failure!=null||e.getServer()!=s.level.getServer()||e.phase!=TickEvent.Phase.END)return;
        try{s.sample(e.getServer().getPlayerList().getPlayer(s.player));}
        catch(RuntimeException ex){s.failure=ex;}
    }
    private void sample(ServerPlayer p){
        check(++ticks<680&&p!=null&&p.isAlive()&&p.position().distanceToSqr(feet)<.03&&level.getForcedChunks().isEmpty(),
                "bridge timeout or displaced camera "+ticks+" "+Arrays.toString(last));
        var group=new Mob[6];boolean complete=true;
        for(int i=0;i<6;i++){
            var npc=group[i]=(Mob)level.getEntity(who[i]);
            if(npc==null){
                check(bodies[i]<0&&ticks<96,"missing actor "+i+" t="+ticks);
                complete=false;continue;
            }
            if(bodies[i]<0)bodies[i]=npc.getId();
            check(bodies[i]==npc.getId()&&npc.isAlive()&&!npc.isInWaterOrBubble()&&!npc.isPassenger()&&
                    !level.getBlockCollisions(npc,npc.getBoundingBox().deflate(.02)).iterator().hasNext(),
                    "traffic clipped blocks "+i+" "+npc.position());
            if(last[i]!=null){
                double gap=last[i].subtract(npc.position()).horizontalDistance();
                check(gap<.62&&abs(last[i].y-npc.getY())<.76,"unsafe step "+i+" "+last[i]+" -> "+npc.position());
                moved[i]+=gap;
                if(i==4){
                    if(gap<.001){held++;peakWait=max(peakWait,++stopped);}else stopped=0;
                }
            }
            last[i]=npc.position();
            for(int k=0;k<i;k++)if(group[k]!=null){
                check(!npc.getBoundingBox().intersects(group[k].getBoundingBox()),
                        "traffic overlap t="+ticks+" i="+i+"/"+k+" "+Arrays.toString(last));
                closest=min(closest,npc.position().subtract(group[k].position()).horizontalDistance());
            }
        }
        if(!complete)return;
        var b=RoadFolk.budget(level);
        check(b.maxScans()<=5&&b.maxProbes()<=95&&b.peak()<=5&&((PackMule)group[5]).handler()==bodies[4],
                "footprint "+b);
        double a=last[4].x,tail=last[5].x;
        if(ticks%35==0)log("BRIDGE_TICK t="+ticks+" at="+Arrays.toString(last)+" held="+held+
                " parked="+Arrays.toString(edge)+" following="+Arrays.toString(queue));
        for(int i=0;i<2;i++){
            if(abs(last[i].x-a)<8&&group[i].onGround()&&((Wayfarer)group[i]).activity()==Wayfarer.Activity.IDLE)edge[i]++;
            double gap=(tail-last[i+2].x)*sign;
            if(gap>1&&gap<8&&((Wayfarer)group[i+2]).activity()==Wayfarer.Activity.WALK)queue[i]++;
        }
        if(edge[0]>5&&edge[1]>5)passing++;
        if(queue[0]>25&&queue[1]>25)queued++;
        if(ready==0)ready=1;
        if(passing>0&&(a-last[0].x)*sign>=-.8)ready=max(ready,2);
        if(ready>=2&&(tail-last[1].x)*sign>=1.8)ready=3;
        if(ready==3&&min((tail-last[0].x)*sign,(tail-last[1].x)*sign)>12&&moved[2]>20&&moved[3]>20&&
                moved[4]>18&&queued>=55)done=true;
    }
    static boolean drive(Minecraft mc){
        var s=active;
        if(s==null)return false;
        if(s.failure!=null)throw s.failure;
        if(mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||s.ready==0)return false;
        if(s.writing!=null&&s.writing.isDone()){
            check(s.writing.join(),"missing bridge shot");s.shots++;s.writing=null;
        }
        if(s.greeting!=null)s.greeting.tick(mc,s.bodies);
        if(s.shots==3)return s.done;
        if(!(mc.level.getEntity(s.bodies[4]) instanceof Wayfarer guide))return false;
        var p=mc.player;
        var target=guide.position().lerp(new Vec3(431,71,33),.22).add(0,.8,0);
        var d=target.subtract(p.getEyePosition());
        var yaw=(float)toDegrees(atan2(-d.x,d.z));
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,16));p.setYHeadRot(p.getYRot());
        p.setXRot((float)toDegrees(atan2(-d.y,d.horizontalDistance())));
        if(s.writing==null&&s.shots<s.ready&&abs(Mth.wrapDegrees(yaw-p.getYRot()))<3&&p.hasLineOfSight(guide)){
            s.writing=AtlasSmokePackTurn.capture(mc,(s.greeting==null?"":s.greeting.label+"_")+"cross_"+(s.sign>0?"out_":"home_")+(s.shots+1));
        }
        return false;
    }
    static int arrive(ServerPlayer p){
        var s=active;active=null;
        if(s.failure!=null)throw s.failure;
        check(s.done&&s.shots==3&&s.level==p.serverLevel()&&s.player.equals(p.getUUID())&&
                s.peakWait<80&&s.edge[0]>=12&&s.edge[1]>=12&&s.queue[0]>=55&&s.queue[1]>=55&&
                abs(s.moved[4]-s.moved[5])<.15,"incomplete crossing");
        log("BRIDGE_OK t="+s.ticks+" parked="+Arrays.toString(s.edge)+" queue="+Arrays.toString(s.queue)+
                " moved="+Arrays.toString(s.moved)+" closest="+s.closest+" maxWait="+s.peakWait+
                " people="+RoadFolk.budget(s.level)+" pack="+PackTrain.budget(s.level));
        return s.shots+(s.greeting==null?0:s.greeting.finish());
    }
}
