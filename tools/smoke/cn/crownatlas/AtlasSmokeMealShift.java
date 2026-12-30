package cn.crownatlas;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Separate from ration_walk. Observe the same foreman under two actual
 * roofs, with an uninterrupted walk from the first, then ask a closed stall. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeMealShift {
    private static volatile AtlasSmokeMealShift active;
    private static int craneId=-1;
    private final ServerLevel level;
    private final String view;
    private final AtlasSmokeViews.View markView;
    private final boolean closed,rain;
    private final UUID target,player;
    private final Vec3 stop,anchor;
    private int ticks,still,walk,talk;
    private Vec3 last;
    private double distance;
    private volatile int actor=-1;
    private volatile boolean ready;
    private volatile RuntimeException failure;
    private int aimed;
    private CompletableFuture<Boolean> photo;
    private boolean requested;
    static boolean matches(AtlasSmokeViews.View v){
        return switch(v.name()){
            case "rain_ration_crane","sky_ration_roof","sky_ration_closed"->true;
            default->false;
        };
    }
    private AtlasSmokeMealShift(ServerPlayer owner,AtlasSmokeField.Mark mark){
        level=owner.serverLevel();player=owner.getUUID();markView=mark.view();view=markView.name();anchor=owner.position();
        rain=view.startsWith("rain_");closed=view.endsWith("_closed");
        target=Wayfarer.stableId(level,closed?Rations.Kind.BREAD.seller:Rations.DESTINATION);
        stop=closed?new Vec3(-12306.5,82,11674.5):rain?new Vec3(-12281.5,66,11955.5):new Vec3(-12280.5,67,11915.5);
        if(rain)craneId=-1;
    }
    static void begin(ServerPlayer p,AtlasSmokeField.Mark mark){active=new AtlasSmokeMealShift(p,mark);}
    @SubscribeEvent public static void close(net.minecraftforge.event.server.ServerStoppedEvent e){
        if(active!=null&&active.level.getServer()==e.getServer())active=null;
        craneId=-1;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent e){
        var s=active;
        if(s==null||s.failure!=null||e.phase!=TickEvent.Phase.END||s.level.getServer()!=e.getServer())return;
        try{s.sample(e.getServer().getPlayerList().getPlayer(s.player));}catch(RuntimeException ex){s.failure=ex;}
    }
    private void sample(ServerPlayer p){
        var book=VoyageBook.get(level);
        check(++ticks<2350&&p!=null&&p.level()==level&&p.isAlive()&&!p.getAbilities().flying&&
                p.distanceToSqr(anchor)<(closed?4:.02)&&book.coins(player)==6&&book.rations.revision()==0&&
                level.getForcedChunks().isEmpty(),"meal shift "+view+" t="+ticks+" last="+last+" walked="+distance);
        if(!(level.getEntity(target) instanceof Wayfarer a)){
            check(actor<0&&ticks<320,"absent worker "+view);
            return;
        }
        check(a.isAlive()&&!a.noPhysics&&!a.isPassenger()&&!a.isInWaterOrBubble()&&
                (actor<0||actor==a.getId())&&(rain||closed||craneId==a.getId()),"shift continuity");
        actor=a.getId();
        if(last!=null){
            double step=a.position().subtract(last).horizontalDistance();
            check(step<.24&&abs(a.getY()-last.y)<.62,"shift shortcut "+a.position()+" from "+last);
            distance+=step;if(step>.01&&a.activity()==WALK)walk++;
        }
        last=a.position();
        if(ticks%175==0)log("RATION_SHIFT at="+last+" state="+a.activity()+" m="+distance);
        if(closed&&a.speakingTo(p)){
            check(a.activity()==TALK,"closed worker moved while talking");
            talk++;
        }
        boolean suitable=(a.activity()==(rain?SHELTER:REST))&&
                a.distanceToSqr(stop)<(closed?1.3:.14)&&a.onGround()&&level.isRaining()==rain;
        still=suitable?still+1:0;
        if(!ready&&still>=24){
            if(!closed){
                check(!level.canSeeSky(a.blockPosition().above(2))&&!level.isRainingAt(a.blockPosition()),
                        "uncovered station "+last);
                if(!rain)check(walk>500&&distance>65,"abbreviated evening route "+distance);
            }
            ready=true;
        }
    }
    static boolean drive(Minecraft mc){
        var s=active;
        if(s==null)return false;
        if(s.failure!=null)throw s.failure;
        if(mc.level==null||mc.player==null||mc.gameMode==null||mc.getOverlay()!=null)return false;
        return s.client(mc);
    }
    private boolean client(Minecraft mc){
        mc.options.keyUp.setDown(false);
        if(!ready||!(mc.level.getEntity(actor) instanceof Wayfarer a)||!AtlasSmokeWeather.ready(mc,markView))return false;
        if(photo!=null){
            if(!photo.isDone())return false;
            check(photo.join(),"missing meal shift evidence");
            if(closed&&mc.screen!=null)mc.screen.onClose();
            return true;
        }
        var p=mc.player;
        if(closed&&requested){
            if(!(mc.screen instanceof TravellerClient.Conversation ui)||talk<12)return false;
            var label=RationClient.button(new Rations.Offer(Rations.Kind.BREAD,Rations.Action.BUY,6,4,1));
            check(ui.talkingTo(a)&&!AtlasSmokeFreight.button(ui,label,false),"closed seller still charging");
        }else{
            Vec3 v=a.position().add(0,1.13,0).subtract(p.getEyePosition());
            float yaw=(float)toDegrees(atan2(-v.x,v.z));
            p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,16));p.setYHeadRot(p.getYRot());
            p.setXRot((float)toDegrees(atan2(-v.y,v.horizontalDistance())));
            if(abs(Mth.wrapDegrees(yaw-p.getYRot()))>2||!p.hasLineOfSight(a)||++aimed<8)return false;
            if(closed){
                if(p.distanceToSqr(a)>2.82*2.82){mc.options.keyUp.setDown(true);return false;}
                if(!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=a)return false;
                check(mc.gameMode.interact(p,a,InteractionHand.MAIN_HAND).consumesAction(),"closed shop talk refused");
                p.swing(InteractionHand.MAIN_HAND);requested=true;return false;
            }
        }
        photo=AtlasSmokePackTurn.capture(mc,view);
        return false;
    }
    static int arrive(ServerPlayer p){
        var s=active;
        check(s!=null&&s.failure==null&&s.ready&&s.player.equals(p.getUUID())&&
                (!s.closed||s.talk>=12),"meal shift failed");
        if(s.rain)craneId=s.actor;
        log("RATION_SHIFT_OK "+s.view+" actor="+s.actor+" at="+s.last+" walk="+s.distance+
                " talk="+s.talk+" ticks="+s.ticks);
        active=null;return 1;
    }
}
