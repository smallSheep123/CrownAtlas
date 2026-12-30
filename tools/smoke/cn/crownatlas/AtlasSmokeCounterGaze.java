package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Hold still before the first real interaction at each end of rye_safe.
 * Read the production model in its own render event, never after another
 * resident has borrowed the same rig. Only smoke clients load this class. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCounterGaze {
    private static final class Angles {
        private int count;
        private double lowYaw=180,highYaw=-180,lowPitch=180,highPitch=-180;
        void add(Wayfarer actor,Player viewer,double yaw,double pitch){
            double toward=toDegrees(atan2(actor.getX()-viewer.getX(),viewer.getZ()-actor.getZ()));
            double error=Mth.wrapDegrees(yaw-toward);
            lowYaw=min(lowYaw,error);highYaw=max(highYaw,error);
            lowPitch=min(lowPitch,pitch);highPitch=max(highPitch,pitch);
            count++;
        }
        boolean steady(){
            return max(abs(lowYaw),abs(highYaw))<4&&highYaw-lowYaw<3&&highPitch-lowPitch<3;
        }
        @Override public String toString(){
            return count+" yawSpan="+(highYaw-lowYaw)+" pitchSpan="+(highPitch-lowPitch)+
                    " maxYawError="+max(abs(lowYaw),abs(highYaw));
        }
    }
    private static final class Watch {
        final int id;
        final String role;
        final Angles server=new Angles(),frames=new Angles();
        int gaps;
        volatile boolean complete;
        Watch(Wayfarer actor){id=actor.getId();role=actor.identity();}
    }
    private static Watch rendering;
    private volatile Watch observing;
    private int dwell;
    private boolean farm,inn;

    void sample(ServerPlayer p){
        var w=observing;
        if(w==null||w.complete)return;
        var entity=p.serverLevel().getEntity(w.id);
        check(entity instanceof Wayfarer,"lost grain counter during gaze check");
        var actor=(Wayfarer)entity;
        check(actor.identity().equals(w.role)&&!actor.busy()&&p.distanceToSqr(actor)<25&&p.hasLineOfSight(actor),
                "counter moved or speaking too early");
        if(!actor.getLookControl().isLookingAtTarget())w.gaps++;
        w.server.add(actor,p,actor.getYHeadRot(),actor.getXRot());
        if(w.server.count==40)w.complete=true;
    }
    @SubscribeEvent public static void rendered(RenderLivingEvent.Post<?,?> event){
        var w=rendering;
        if(w==null||!(event.getEntity() instanceof Wayfarer actor)||actor.getId()!=w.id||
                !(event.getRenderer().getModel() instanceof HumanoidModel<?> model))return;
        var viewer=Minecraft.getInstance().player;
        if(viewer==null||!actor.identity().equals(w.role))return;
        float body=Mth.rotLerp(event.getPartialTick(),actor.yBodyRotO,actor.yBodyRot);
        w.frames.add(actor,viewer,body+toDegrees(model.head.yRot),toDegrees(model.head.xRot));
    }
    boolean ready(Wayfarer actor){
        boolean first=EscortMarch.FARM.equals(actor.identity());
        check(first||EscortMarch.INN.equals(actor.identity()),"unexpected counter");
        if(first?farm:inn)return true;
        if(++dwell<25)return false;
        if(observing==null)rendering=observing=new Watch(actor);
        var w=observing;
        check(actor.getId()==w.id,"different counter during gaze check");
        if(!w.complete||dwell<65||w.frames.count<12)return false;
        rendering=observing=null;
        dwell=0;
        log("COUNTER_GAZE role="+w.role+" ticks="+w.server+" gaps="+w.gaps+" frames="+w.frames);
        check(w.gaps==0&&w.server.steady()&&w.frames.steady(),"unsteady gaze "+w.role);
        if(first)farm=true;else inn=true;
        return true;
    }
    void verify(){check(farm&&inn,"both counters must be observed");}
}
