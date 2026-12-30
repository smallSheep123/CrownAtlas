package cn.crownatlas;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** A controlled head-on meeting, one per walker. The only fixture is
 * the time of a not-yet-visible walker, never a body or its direction.
 * All motion within both observations uses the actual game controls. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeNorthGate {
    private static volatile AtlasSmokeNorthGate current;
    private final ServerLevel level;
    private final UUID observer,uuid;
    private final String id,label;
    private final int lane,heading;
    private final Vec3 start;
    private final PilgrimWay.Point end;
    private volatile RuntimeException failure;
    private volatile int body=-1;
    private volatile boolean passed,ready;
    private Vec3 previous,last,held,visitor;
    private int ticks,idle,air,maxAir,talk,walk,rain,cross,rest,steps,opening;
    private double metres,gap=100,peak,approach,following;

    private AtlasSmokeNorthGate(ServerPlayer p,Mark mark){
        level=p.serverLevel();observer=p.getUUID();
        lane=mark.view().name().endsWith("_red")?0:1;
        heading=lane==0?-1:1;
        label=lane==0?"red":"green";
        id=NorthWay.id(lane);uuid=Wayfarer.stableId(level,id);start=mark.position();
        var road=NorthWay.road(lane);
        end=road.point(lane==0?road.last():0);
        check(level.getServer().getWorldData().getLevelName().startsWith("AtlasQA-")&&level.players().size()==1,
                "fresh solo QA world required");
        try{
            var ledger=level.getDataStorage().get(t->{throw new IllegalStateException("road timetable missing");},"crownatlas_road_folk_v1");
            check(ledger instanceof RoadFolk,"road service not present");
            var old=ledger.save(new CompoundTag()).getCompound(id);
            check(level.getEntity(uuid)==null&&!old.contains("x")&&old.getLong("time")==0,"occupied gate clock "+id);
            var field=RoadFolk.class.getDeclaredField("people");field.setAccessible(true);
            var walker=((Object[])field.get(ledger))[NorthWay.FIRST+lane];
            var load=walker.getClass().getDeclaredMethod("load",CompoundTag.class);load.setAccessible(true);
            var clock=new CompoundTag();
            clock.putLong("time",level.getGameTime());
            clock.putDouble("phase",road.phase(lane==0?road.length()-44:43,lane==0));
            load.invoke(walker,clock);
            log("GATE_CLOCK "+id+" from="+road.locate(clock.getDouble("phase"))+" to="+end+" visitor="+start);
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    static boolean matches(View v){return v.name().equals("rain_gate_red")||v.name().equals("rain_gate_green");}
    static void begin(ServerPlayer p,Mark mark){
        check(current==null,"overlapping gate checks");
        current=new AtlasSmokeNorthGate(p,mark);
    }
    @SubscribeEvent public static void reset(net.minecraftforge.event.server.ServerStoppedEvent e){
        if(current!=null&&current.level.getServer()==e.getServer())current=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent e){
        var s=current;
        if(s==null||s.failure!=null||e.phase!=TickEvent.Phase.END||e.getServer()!=s.level.getServer())return;
        try{s.watch(e.getServer().getPlayerList().getPlayer(s.observer));}
        catch(RuntimeException problem){s.failure=problem;}
    }
    private void watch(ServerPlayer p){
        check(++ticks<1350&&p!=null&&p.isAlive()&&!p.isInWaterOrBubble()&&!p.getAbilities().flying&&
                !p.isPassenger()&&level.getForcedChunks().isEmpty()&&LanternRoad.dark(level.getDayTime()),
                "gate time or footing "+id+" actor="+last+" player="+previous+" at "+stage);
        if(previous!=null){
            var d=p.position().subtract(previous);
            check(d.horizontalDistance()<.45&&abs(d.y)<.63,"jumping visitor "+d);
            if(talk==0)approach+=d.horizontalDistance();
            else if(!passed)check(visitor.distanceToSqr(p.position())<.025,"visitor moved for walker");
            else following+=d.horizontalDistance();
        }
        previous=p.position();
        var e=level.getEntity(uuid);
        if(e==null){check(body<0&&ticks<220,"gate actor missing "+id);return;}
        check(e instanceof Wayfarer&&e.isAlive()&&!e.noPhysics&&!e.isPassenger()&&!e.isInWaterOrBubble(),
                "unsafe gate traveller "+id);
        var a=(Wayfarer)e;
        check(a.identity().equals(id)&&a.role()==(lane==0?Wayfarer.Role.COURIER:Wayfarer.Role.TRAVELLER),
                "wrong gate traveller");
        var pos=a.position();
        if(body<0){
            check((start.z-pos.z)*heading>12,"late entrance "+pos);
            body=a.getId();
        }
        var hit=a.getBoundingBox().deflate(.018);
        check(body==a.getId()&&!a.getBoundingBox().intersects(p.getBoundingBox())&&
                !level.getBlockCollisions(a,hit).iterator().hasNext(),"collision / copy "+id+" "+pos+" player="+p.position());
        boolean floor=level.getBlockCollisions(a,hit.move(0,-.06,0)).iterator().hasNext();
        air=floor?0:air+1;maxAir=max(maxAir,air);
        check(air<=7,"floating "+id+" "+pos+" off="+air);
        double step=last==null?0:pos.subtract(last).horizontalDistance();
        if(last!=null){
            peak=max(peak,step);metres+=step;
            check(step<=.25&&abs(last.y-pos.y)<.62,"jumping "+last+" to "+pos);
        }
        last=pos;
        if(a.activity()==WALK){
            check(a.getMainHandItem().is(lane==0?Items.LEATHER:Items.STICK)&&a.getOffhandItem().isEmpty(),"lost grip "+id);
            walk++;
            if(level.isRainingAt(a.blockPosition().above()))rain++;
        }
        if(a.busy()){
            check(a.activity()==TALK&&a.speakingTo(p)&&a.getMainHandItem().isEmpty(),"wrong speaker");
            if(++talk==1){
                visitor=p.position();held=pos;
                check(approach>=3.5&&abs(start.x-visitor.x)<.17&&abs(visitor.x-held.x)<.4,"missed head-on approach "+visitor+" walker="+held);
                log("GATE_ASK "+id+" at="+held+" player="+visitor+" walked="+approach);
            }
            if(talk>6)check(held.distanceToSqr(pos)<.05&&step<.004&&floor,"drifting conversation "+pos);
        }else if(talk>0){
            check(talk>=24,"dialog aborted");
            if(!passed){
                double axis=(pos.z-visitor.z)*heading;
                if(abs(axis)<.60){gap=min(gap,abs(pos.x-visitor.x));cross++;}
                if(axis>3.5){
                    check(cross>=5&&gap>=.60&&gap<=1.90,"not yielding "+id+" lateral="+gap);
                    log("GATE_PASS "+id+" side="+gap+" ticks="+cross+" at="+pos);
                    passed=true;
                }
                if(a.activity()==WALK)steps++;
                else check(++opening<70,"failed to resume");
            }
            if(a.activity()==REST&&hypot(pos.x-end.x(),pos.z-end.z())<.65){
                check(passed&&floor&&a.onGround()&&a.getMainHandItem().isEmpty(),"bad gate stop "+pos);
                if(step<.003)rest++;
                if(rest>=22&&following>=8&&metres>=38&&rain>60&&steps>=32&&walk>300)ready=true;
            }
        }
        idle=!a.busy()&&a.activity()!=REST&&a.activity()!=SHELTER&&step<.004?idle+1:0;
        check(idle<60,"stuck "+id+" "+pos);
        if(ticks%125==0)log("GATE_PROGRESS "+id+" t="+ticks+" "+stage+" a="+pos+" p="+p.position()+" "+a.activity()+
                " m="+metres+" talk="+talk+" rain="+rain+" follow="+following+" rest="+rest);
    }

    private final AtlasSmokeGlow glow=new AtlasSmokeGlow();
    @SubscribeEvent(priority=EventPriority.NORMAL)
    public static void street(RenderLevelStageEvent e){
        var s=current;
        if(s==null||s.failure!=null||e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        try{s.glow.pixels.before(e,s.stage);}
        catch(RuntimeException problem){s.failure=problem;}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void light(RenderLevelStageEvent e){
        var s=current;
        if(s==null||s.failure!=null||e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        try{s.glow.observe(e,s.stage,s.body,s.uuid);}
        catch(RuntimeException problem){s.failure=problem;}
    }

    enum Step { FACE, WALK_UP, WAIT, GREET, ANSWER, CLOSE, WATCH, FOLLOW, END }
    private volatile Step stage=Step.FACE;
    private int age,photos,lamplit,lanternTalk;
    private CompletableFuture<Boolean> photo;
    private void shoot(Minecraft mc,String key){
        check(photo==null,"pending gate photo");
        photo=AtlasSmokePackTurn.capture(mc,"gate_"+label+"_"+key);
    }
    private void next(Step value){stage=value;age=0;}
    static boolean drive(Minecraft mc){
        var s=current;
        if(s==null)return false;
        if(s.failure!=null)throw s.failure;
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null||mc.gameMode==null||mc.isPaused())return false;
        return s.client(mc);
    }
    private boolean client(Minecraft mc){
        var p=mc.player;
        mc.options.keyUp.setDown(false);
        if(photo!=null&&photo.isDone()){check(photo.join(),"missing gate photo");photos++;photo=null;}
        if(!(mc.level.getEntity(body) instanceof Wayfarer a))return false;
        check(a.getUUID().equals(uuid)&&!a.getBoundingBox().intersects(p.getBoundingBox()),"gate render gap "+id+" "+a.position());
        if(a.activity()==WALK&&a.getMainHandItem().is(lane==0?Items.LEATHER:Items.STICK)&&RoadLanternLayer.carried(a))lamplit++;
        if(a.activity()==TALK&&a.getMainHandItem().isEmpty()&&RoadLanternLayer.carried(a))lanternTalk++;
        var d=a.getEyePosition().subtract(p.getEyePosition());
        double distance=d.horizontalDistance();
        float yaw=(float)toDegrees(atan2(-d.x,d.z));
        if(stage==Step.WALK_UP)yaw=heading<0?0:180;
        if(stage==Step.FOLLOW)yaw=heading<0?180:0;
        if(mc.screen==null){
            p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,15));p.setYHeadRot(p.getYRot());
            p.setXRot((float)toDegrees(atan2((stage==Step.WAIT?.25:.5)-d.y,distance)));
        }
        boolean facing=abs(Mth.wrapDegrees(yaw-p.getYRot()))<.35;
        age++;
        switch(stage){
            case FACE -> {
                if(facing&&distance<=18&&mc.screen==null&&p.onGround())next(Step.WALK_UP);
            }
            case WALK_UP -> {
                check(facing&&mc.screen==null,"off heading");
                if(p.position().subtract(start).horizontalDistance()<4.2)mc.options.keyUp.setDown(true);
                else next(Step.WAIT);
            }
            case WAIT -> {
                if(photos==0&&photo==null&&distance<8.5&&distance>5&&facing&&p.hasLineOfSight(a)&&
                        a.activity()==WALK&&mc.level.getRainLevel(1)>.99f&&RoadLanternLayer.carried(a))shoot(mc,"walk");
                if(photos!=1||distance>2.92||!facing||!p.onGround()||mc.screen!=null||!p.hasLineOfSight(a)||
                        !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=a)break;
                check(mc.gameMode.interact(p,a,InteractionHand.MAIN_HAND).consumesAction(),"request refused "+id);
                p.swing(InteractionHand.MAIN_HAND);
                next(Step.GREET);
            }
            case GREET -> {
                if(age<16||!(mc.screen instanceof TravellerClient.Conversation ui))break;
                check(!ui.isPauseScreen()&&ui.talkingTo(a)&&a.activity()==TALK&&
                        a.line("name").getString().equals(ui.getTitle().getString()),"wrong conversation "+id);
                AtlasSmokeTalk.click(ui,"askNorthWay");
                next(Step.ANSWER);
            }
            case ANSWER -> {
                check(mc.screen instanceof TravellerClient.Conversation ui&&ui.talkingTo(a),"lost dialog");
                if(age<15)break;
                var ui=(TravellerClient.Conversation)mc.screen;
                for(var w:ui.children())if(w instanceof TravellerClient.Reply b)
                    check(!b.getMessage().getString().equals(TravellerClient.text("askNorthWay").getString()),"repeat question");
                if(photos==1&&photo==null)shoot(mc,"ask");
                if(photos==2&&age>=24){
                    AtlasSmokeTalk.click(ui,"stop");
                    next(Step.CLOSE);
                }
            }
            case CLOSE -> {
                if(mc.screen==null&&a.activity()==WALK)next(Step.WATCH);
            }
            case WATCH -> {
                if(passed&&facing&&a.activity()==WALK&&p.hasLineOfSight(a)){
                    if(photos==2&&photo==null)shoot(mc,"pass");
                    if(photos==3&&distance>7)next(Step.FOLLOW);
                }
            }
            case FOLLOW -> {
                if((lane==0?p.getZ()>-1382.25:p.getZ()< -33.4)){
                    if(facing&&distance>5.3)mc.options.keyUp.setDown(true);
                }else next(Step.END);
            }
            case END -> {
                if(ready&&photos==3&&photo==null&&facing&&a.activity()==REST&&a.getMainHandItem().isEmpty()&&
                        RoadLanternLayer.carried(a)&&distance<10&&p.hasLineOfSight(a))shoot(mc,"stop");
                if(ready&&photos==4)return true;
            }
        }
        return false;
    }
    static int arrive(ServerPlayer p){
        var s=current;
        check(s!=null&&s.ready&&s.failure==null&&s.observer.equals(p.getUUID())&&s.photos==4&&
                s.lamplit>85&&s.lanternTalk>=12,"missing night gear or evidence");
        s.glow.verify(s.id);
        log("GATE_OK "+s.id+" at="+s.last+" walking="+s.walk+" metres="+s.metres+" approach="+s.approach+
                " following="+s.following+" rain="+s.rain+" lit="+s.lamplit+" talk="+s.talk+" litTalk="+s.lanternTalk+
                " lateral="+s.gap+" peak="+s.peak+" unsupported="+s.maxAir+" rest="+s.rest+" photos="+s.photos);
        current=null;
        return s.photos;
    }
}
