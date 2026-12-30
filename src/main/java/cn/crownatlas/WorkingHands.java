package cn.crownatlas;

import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

import static cn.crownatlas.ShipWatch.Task.*;
import static java.lang.Math.*;

/** First-person animation for an accepted, short job. Work with the
 * player's actual skin. Item use and both occupied hands stay vanilla. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class WorkingHands {
    private WorkingHands(){}
    private static void grip(RenderHandEvent e,PlayerRenderer skin,LocalPlayer p,int side,
                             double x,double y,double z,float turn){
        var m=e.getPoseStack();
        m.pushPose();
        m.translate(x,y,z);
        float dx=(float)(x-side*.49),dy=(float)(y+.63),dz=(float)(z+.12);
        m.mulPose(new Quaternionf().rotationTo(0,1,0,dx,dy,dz));
        m.mulPose(Axis.YP.rotation(turn*side));
        m.scale(.78f,.93f,.78f);
        // Vanilla arm centre is at (+/-6, 12) in sixteenths.
        m.translate(side*.375,-.692,0);
        if(side>0)skin.renderRightHand(m,e.getMultiBufferSource(),e.getPackedLight(),p);
        else skin.renderLeftHand(m,e.getMultiBufferSource(),e.getPackedLight(),p);
        m.popPose();
    }
    private static void rig(RenderHandEvent e,PlayerRenderer skin,LocalPlayer p,ShipWatch.Task task,float t){
        boolean lens=task==EYES,knot=task==SPLICE;
        double pull=sin(t*PI/10),travel=cos(t*PI/10);
        double ease=min(1,min(t,60-t)*.25);
        double x=lens?.11:knot?.022*pull:.018*pull;
        double y=-.235-(1-ease)*.33+(lens?.018*sin(t*.15):knot?.022*travel:.036*pull);
        double z=(lens?-.68:-.63)+(knot||lens?.015:.048)*travel;
        double roll=lens?-.21+.045*pull:knot?.12*travel:task==LINES?.21:-.32;
        double yaw=lens?-.79+.06*sin(.11*t):knot?.15*pull:task==LINES?-.38:.55;
        double ax=cos(roll)*cos(yaw),ay=sin(roll),az=-cos(roll)*sin(yaw);
        var pose=e.getPoseStack();
        pose.pushPose();
        pose.translate(x,y,z);
        pose.mulPose(Axis.YP.rotation((float)yaw));
        pose.mulPose(Axis.ZP.rotation((float)roll));
        if(!lens&&!knot)pose.translate(.072*pull,0,0);
        if(knot)pose.mulPose(Axis.XP.rotation((float)(.45*pull)));
        var geometry=lens?WindshipRendererMesh.SCOPE:knot?WindshipRendererMesh.SPLICE:WindshipRendererMesh.HAWSER;
        WindshipRenderer.draw(e.getMultiBufferSource().getBuffer(WindshipRenderer.SHEET),pose,e.getPackedLight(),geometry);
        pose.popPose();
        for(int side=-1;side<=1;side+=2){
            double d=side*(lens?.193:knot?.151+.032*pull:.215)+
                    (lens?0:knot?.016*travel:.068*pull);
            double lift=lens||knot?0:max(0,travel*side)*.044;
            grip(e,skin,p,side,x+ax*d,y+ay*d-.036-lift,z+az*d+.019,(float)(.68+.16*pull*side));
        }
    }
    @SubscribeEvent public static void names(RenderNameTagEvent event){
        if(event.getEntity() instanceof Wayfarer actor&&actor.identity().startsWith("deck/")
                &&SailClient.workView()!=null&&Minecraft.getInstance().options.getCameraType().isFirstPerson())
            event.setResult(Event.Result.DENY);
    }
    @SubscribeEvent(priority=EventPriority.LOW)
    public static void render(RenderHandEvent e){
        var state=SailClient.workView();
        var mc=Minecraft.getInstance();
        var player=mc.player;
        boolean job=state!=null&&state.ticks()>0&&state.task()!=NONE;
        float lift=job?0:RaidClient.bareGuard(player,e.getPartialTick());
        if(!job&&lift<=0)return;
        if(player==null||mc.getCameraEntity()!=player||!mc.options.getCameraType().isFirstPerson()
                ||player.isInvisible()||player.isUsingItem()||player.isSleeping()
                ||!player.getMainHandItem().isEmpty()||!player.getOffhandItem().isEmpty()
                ||!e.getItemStack().isEmpty()
                ||!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer))return;
        e.setCanceled(true);
        if(e.getHand()!=InteractionHand.MAIN_HAND)return;
        if(job){
            rig(e,renderer,player,state.task(),CrewClient.progress(state,e.getPartialTick()));
            return;
        }
        // The lead forearm rises higher. Leave a sightline down the centre
        // for the opponent's sword and the player's own counter.
        int lead=player.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT?-1:1;
        for(int side=-1;side<=1;side+=2){
            boolean forward=side==lead;
            grip(e,renderer,player,side,side*(.39-.17*lift),-.37+(forward?.26:.19)*lift,
                    -.46-(forward?.17:.08)*lift,.41f+.36f*lift);
        }
    }
}
