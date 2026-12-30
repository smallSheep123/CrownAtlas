package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Only observe a real worker. The camera can look at them once they
 * have entered the scene. Never teleport, spawn, lead or steer an actor. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeGreen {
    private static volatile Stop active;
    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){
        var prior=active;
        if(prior!=null&&prior.level.getServer()==event.getServer())active=null;
    }
    static void visit(ServerPlayer player,View view){
        var old=active;
        if(old!=null)check(old.ok&&old.failure==null,"previous cart stop incomplete");
        active=view.name().startsWith("sky_cart_")||view.name().startsWith("rain_cart_")?new Stop(player,view,old):null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent e){
        var s=active;
        if(s==null||s.ok||s.failure!=null||s.level.getServer()!=e.getServer()||e.phase!=TickEvent.Phase.END)return;
        try{s.watch();}catch(RuntimeException failure){s.failure=failure;}
    }
    static boolean ready(Minecraft mc,View view){
        var s=active;
        if(s==null||!s.name.equals(view.name()))return true;
        if(s.failure!=null)throw s.failure;
        if(!(mc.level.getEntity(s.body) instanceof Wayfarer npc)||!s.id.equals(npc.getUUID()))return false;
        var aim=npc.position().add(0,1.06,0).subtract(mc.player.getEyePosition());
        mc.player.setYRot((float)toDegrees(atan2(-aim.x,aim.z)));
        mc.player.setYHeadRot(mc.player.getYRot());
        mc.player.setXRot((float)-toDegrees(atan2(aim.y,aim.horizontalDistance())));
        if(!s.ok)return false;
        check(!npc.line("name").getString().startsWith("journey."),"missing local name "+s.key);
        if(s.name.endsWith("_gate")){
            boolean wet=s.name.startsWith("rain_");
            if(RainWrap.wearing(npc)!=wet)return false;
        }
        return true;
    }
    private static final class Stop {
        final ServerLevel level;
        final String key,name;
        final UUID id,previous;
        volatile RuntimeException failure;
        volatile boolean ok;
        volatile int body=-1;
        int ticks,stuck;
        Vec3 last;
        double distance,maxStep;
        Stop(ServerPlayer player,View v,Stop old){
            level=player.serverLevel();name=v.name();
            key=switch(name){
                case "sky_cart_gate","rain_cart_gate" -> GreenWay.id(1);
                case "rain_cart_board" -> GreenWay.id(0);
                case "sky_cart_reed" -> GreenWay.id(2);
                case "rain_cart_market" -> GreenWay.REED;
                case "sky_cart_store" -> GreenWay.GREEN;
                default -> throw new IllegalArgumentException(name);
            };
            id=Wayfarer.stableId(level,key);
            previous=old==null||name.equals("rain_cart_market")||name.equals("rain_cart_gate")?null:old.id;
        }
        void watch(){
            check(++ticks<3300,"cart timeout "+key+" at "+last);
            if(previous!=null&&ticks==60)check(level.getEntity(previous)==null,"old cart actor not released");
            if(!(level.getEntity(id) instanceof Wayfarer mob)){
                check(body<0,"lost "+key);
                return;
            }
            if(body<0)body=mob.getId();
            check(mob.isAlive()&&!mob.isInWaterOrBubble()&&mob.getId()==body&&mob.identity().equals(key),"wrong worker "+key);
            if(last!=null){
                var delta=mob.position().subtract(last);
                double d=delta.horizontalDistance();
                distance+=d;maxStep=max(maxStep,d);
                check(d<.50&&abs(delta.y)<.75,"jump "+key+" at "+last);
                stuck=mob.activity()==WALK&&d<.01?stuck+1:0;
                check(stuck<80,"blocked "+key+" at "+last);
            }
            last=mob.position();
            if(ticks%200==0)log("GREEN_TRACE key="+key+" pos="+last+" activity="+mob.activity()+" distance="+distance);
            boolean covered=level.isRaining()&&!level.canSeeSky(mob.blockPosition())&&mob.activity()==SHELTER;
            boolean seen=switch(name){
                case "sky_cart_gate","rain_cart_gate" -> distance>8&&mob.activity()==WALK&&abs(last.x-109.5)<.5
                        &&mob.getMainHandItem().is(Items.STICK);
                case "rain_cart_board" -> covered&&distance>6&&mob.distanceToSqr(385.5,79,7.5)<.75;
                case "sky_cart_reed" -> distance>8&&mob.activity()==WORK&&mob.distanceToSqr(783.5,70,30.5)<.75
                        &&mob.getMainHandItem().is(Items.CORNFLOWER);
                case "rain_cart_market" -> covered&&mob.distanceToSqr(779.5,70,49.5)<.75;
                case "sky_cart_store" -> mob.hauling()&&mob.activity()==WALK&&mob.getMainHandItem().isEmpty()
                        &&mob.distanceToSqr(-4.5,82,10.5)<.80;
                default -> false;
            };
            if(!seen)return;
            check(level.getEntitiesOfClass(Wayfarer.class,mob.getBoundingBox().inflate(100),
                    other->other.identity().equals(key)).size()==1,"duplicate "+key);
            var budget=RoadFolk.budget(level);
            check(budget.live()==budget.created()-budget.retired()&&budget.peak()<=5&&budget.maxScans()<=5
                    &&budget.maxProbes()<=95,"road traffic budget "+budget);
            log("GREEN_PASS key="+key+" body="+body+" variant="+mob.variant()+" ticks="+ticks+" at="+last+
                    " activity="+mob.activity()+" distance="+distance+" maxStep="+maxStep+" "+budget);
            ok=true;
        }
    }
}
