package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Independent new survey. Watch the actual render pose and real activities.
 * No clock edits beyond the standard TSV, no actor, path or inventory edits. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeLamps {
    private static volatile Stop active;
    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){
        var prior=active;
        if(prior!=null&&prior.level.getServer()==event.getServer())active=null;
    }
    static void visit(ServerPlayer player,View view){
        var old=active;
        if(old!=null)check(old.ok&&old.failure==null,"incomplete lantern stop");
        active=view.name().contains("_lamps_")?new Stop(player.serverLevel(),view,old):null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent e){
        var a=active;
        if(a==null||a.ok||a.failure!=null||e.phase!=TickEvent.Phase.END||a.level.getServer()!=e.getServer())return;
        try{a.sample();}catch(RuntimeException problem){a.failure=problem;}
    }
    @SubscribeEvent
    public static void rendered(RenderLivingEvent.Post<?,?> e){
        var a=active;
        if(a==null||a.drawn||!(e.getEntity() instanceof Wayfarer mob)||mob.getId()!=a.body||
                !(e.getRenderer().getModel() instanceof WayfarerModel model)||!a.uuid.equals(mob.getUUID()))return;
        float elbow=model.leftArm.xRot;
        boolean lit=RoadLanternLayer.carried(mob);
        a.drawn=switch(a.kind){
            case "pass" -> lit&&mob.activity()==WALK&&elbow<-.96;
            case "road" -> lit&&mob.activity()==WALK&&elbow<-.96&&RainWrap.wearing(mob);
            case "stop" -> lit&&mob.activity()==REST&&elbow>-.87&&elbow<-.59;
            case "day" -> !lit&&mob.activity()==WORK&&mob.getMainHandItem().is(Items.CORNFLOWER);
            default -> false;
        };
    }
    static boolean ready(Minecraft mc,View v){
        var a=active;
        if(a==null||!v.name().equals(a.name))return true;
        if(a.failure!=null)throw a.failure;
        if(!a.aim||!(mc.level.getEntity(a.body) instanceof Wayfarer mob)||!a.uuid.equals(mob.getUUID()))return false;
        var target=mob.position().add(0,1,0).subtract(mc.player.getEyePosition());
        mc.player.setYRot((float)toDegrees(atan2(-target.x,target.z)));
        mc.player.setYHeadRot(mc.player.getYRot());
        mc.player.setXRot((float)-toDegrees(atan2(target.y,target.horizontalDistance())));
        return a.ok;
    }

    private static final class Stop {
        final String name,kind;
        final ServerLevel level;
        final UUID uuid,peer;
        volatile boolean ok,aim,drawn;
        volatile RuntimeException failure;
        volatile int body=-1;
        int ticks,glances,rests;
        double nearest=Double.POSITIVE_INFINITY,walk;
        Vec3 last;
        boolean towardLight;
        Stop(ServerLevel l,View view,Stop old){
            level=l;name=view.name();kind=name.substring(name.lastIndexOf('_')+1);
            uuid=Wayfarer.stableId(level,kind.equals("pass")?"herbs/1":GreenWay.id(2));
            peer=Wayfarer.stableId(level,"dispatch/2");
            if(kind.equals("stop")||kind.equals("day")){
                check(old!=null&&old.uuid.equals(uuid)&&old.body>=0,"follow the same herbalist");
                body=old.body;
            }
        }
        boolean looksAt(Wayfarer mob,Wayfarer other){
            float dir=(float)toDegrees(atan2(mob.getX()-other.getX(),other.getZ()-mob.getZ()));
            return Mth.degreesDifferenceAbs(mob.yBodyRot,dir)-Mth.degreesDifferenceAbs(mob.getYHeadRot(),dir)>10;
        }
        void sample(){
            check(++ticks<2500,"lantern wait "+name+" last="+last+" drawn="+drawn+" glance="+glances);
            if(!(level.getEntity(uuid) instanceof Wayfarer actor)){
                check(body<0&&ticks<420,"lost lantern walker "+name);
                return;
            }
            if(body<0)body=actor.getId();
            check(actor.isAlive()&&actor.getId()==body&&!actor.isInWaterOrBubble()&&
                    actor.getOffhandItem().isEmpty(),"worker replaced or real offhand changed");
            if(last!=null){
                var step=actor.position().subtract(last);
                check(step.horizontalDistance()<.4&&abs(step.y)<.75,"jump "+step);
                walk+=step.horizontalDistance();
            }
            last=actor.position();
            if(ticks%250==0)log("LAMP_TRACE name="+name+" pos="+last+" drawn="+drawn+
                    " head="+actor.getYHeadRot()+" yaw="+actor.getYRot()+" action="+actor.activity());
            switch(kind){
                case "pass" -> {
                    if(!(level.getEntity(peer) instanceof Wayfarer b)){check(!aim&&ticks<400,"lost courier");return;}
                    if(!aim)check(b.getX()-actor.getX()>9,"late for the crossing");
                    aim=true;
                    double d=actor.position().subtract(b.position()).horizontalDistance();
                    nearest=min(nearest,d);
                    check(nearest>.62,"contact at road crossing");
                    if(d<3.9&&(looksAt(actor,b)||looksAt(b,actor)))glances++;
                    if(actor.getX()-b.getX()<2)return;
                    check(glances>=2&&nearest<3.4&&walk>9,"no glance during sidestep");
                }
                case "road" -> {
                    aim=true;
                    if(last.x<745.25)return;
                    check(walk>15&&actor.activity()==WALK&&actor.getMainHandItem().is(Items.STICK)&&
                            level.isRainingAt(actor.blockPosition().above()),"no wet night approach");
                }
                case "stop" -> {
                    aim=true;
                    if(actor.activity()!=REST)return;
                    check(LanternRoad.hasLamp(level)&&actor.distanceToSqr(783.5,70,30.5)<.7&&
                            !level.canSeeSky(actor.blockPosition().above())&&level.isRaining(),"outside lit eaves");
                    if(++rests<=44&&Mth.degreesDifferenceAbs(actor.getYRot(),110)<38)towardLight=true;
                    if(rests<102)return;
                    check(walk>22&&towardLight&&Mth.degreesDifferenceAbs(actor.getYRot(),0)<24,"no turn at lamp");
                }
                case "day" -> {
                    aim=true;
                    if(ticks<110||!drawn)return;
                    check(walk<.5&&actor.activity()==WORK&&!level.isRaining(),"dawn shift changed location");
                }
                default -> throw new IllegalArgumentException(name);
            }
            if(!drawn)return;
            var budget=RoadFolk.budget(level);
            check(budget.maxScans()<=5&&budget.maxProbes()<=95&&budget.created()-budget.retired()==budget.live(),
                    "travel budget "+budget);
            log("LAMP_PASS name="+name+" body="+body+" pos="+last+" action="+actor.activity()+
                    " ticks="+ticks+" drawn="+drawn+" walk="+walk+" turns="+glances+
                    " rest="+rests+" fixture="+towardLight+" "+budget);
            ok=true;
        }
    }
}
