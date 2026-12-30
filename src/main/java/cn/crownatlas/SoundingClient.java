package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.HitResult;
import org.joml.Quaternionf;
import static cn.crownatlas.SoundingWire.Step.*;
import static java.lang.Math.*;

/** Local equipment, never an inventory item. The server decides when a
 * strike is possible. No held key can both cast and take up a line. */
final class SoundingClient {
    private SoundingClient(){}
    private static SoundingWire.Reply reply;
    private static boolean held;
    private static int age,retry,hint;
    private static boolean down(){return reply!=null&&(reply.step()==SINK||reply.step()==READY);}
    static void clear(){reply=null;held=true;age=retry=hint=0;}
    static void accept(SoundingWire.Reply m){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||!(mc.level.getEntity(m.entity()) instanceof Windship ship)||
                !ship.getUUID().equals(m.ship())||!ship.aboard(mc.player))return;
        if(m.step()!=SINK&&m.step()!=ABORT&&(reply==null||reply.stamp()!=m.stamp()))return;
        reply=m;age=retry=0;
    }
    private static boolean available(Minecraft mc,Windship ship,SailState s){
        if(ship==null||!SailClient.current(s)||!s.owner()||s.stage()!=ShipRecord.Stage.SAILING||
                s.job()!=ShipRecord.Job.HAND&&s.job()!=ShipRecord.Job.CAPTAIN||s.drill()||s.guardingCoast()||
                s.pilotage()||s.manual()||ship.alert()!=0||ship.mark!=null||ship.hook()!=0||s.has(SailOrder.RECALL)||
                s.help().ticks()>0||s.job()==ShipRecord.Job.HAND&&(s.anchor()||s.speed()<3.2)||
                s.metres()<=Sounding.MIN||s.metres()>SailingLane.between(s.from(),s.to()).length()-Sounding.MIN)return false;
        var p=mc.player;
        return p!=null&&!p.isSpectator()&&!p.isUsingItem()&&!p.getAbilities().flying&&
                p.getMainHandItem().isEmpty()&&p.getOffhandItem().isEmpty();
    }
    private static boolean aim(Minecraft mc,Windship ship){
        var p=mc.player;
        var f=ship.frame();var view=p.getLookAngle();
        int side=Sounding.station(f,p.getX(),p.getZ());
        return mc.screen==null&&mc.getOverlay()==null&&mc.hitResult!=null&&mc.hitResult.getType()==HitResult.Type.MISS&&
                mc.crosshairPickEntity==null&&Sounding.aimed(f,side,view.x,view.y,view.z);
    }
    static void tick(Minecraft mc,Windship ship,SailState state){
        if(!mc.options.keyUse.isDown())held=false;
        if(retry>0)retry--;
        if(ship==null||state==null||!state.owner()){clear();return;}
        if(reply!=null&&++age>(down()?115:reply.step()==RESULT?86:38))reply=null;
        if(reply==null&&available(mc,ship,state)&&aim(mc,ship))hint=min(120,hint+1);
        else hint=0;
    }
    static boolean use(Minecraft mc,Windship ship,SailState s){
        if(!available(mc,ship,s)||mc.screen!=null||mc.getOverlay()!=null)return false;
        if(!down()&&(!mc.player.isShiftKeyDown()||!aim(mc,ship)))return false;
        if(down()&&mc.crosshairPickEntity!=null)return false;
        if(held)return true;
        held=true;
        if(retry>0||reply!=null&&reply.step()==SINK)return true;
        if(reply!=null&&reply.step()==RESULT&&age<65)return true;
        SoundingWire.request(s,down()?reply.stamp():0);
        retry=8;
        return true;
    }
    private static Component text(String key,Object... args){
        return Component.translatable("journey.crownatlas.sounding."+key,args);
    }
    static boolean hud(GuiGraphics g,Minecraft mc,Windship ship,SailState s){
        if(!available(mc,ship,s)||reply==null&&(hint==0||hint>=96&&!mc.player.isShiftKeyDown()))return false;
        var use=mc.options.keyUse.getTranslatedKeyMessage();
        Component first=reply==null?text("cast",mc.options.keyShift.getTranslatedKeyMessage(),use):
                switch(reply.step()){
                    case ABORT -> text("abort");
                    case SINK -> text("sink");
                    case READY -> text("reel",use);
                    case RESULT -> text("deep",reply.depth());
                };
        var lines=new java.util.ArrayList<>(mc.font.split(first,g.guiWidth()-36));
        if(reply!=null&&reply.step()==RESULT){
            if(reply.advice()!=Sounding.Advice.DEEP)lines.addAll(mc.font.split(text(
                    reply.advice().name().toLowerCase(java.util.Locale.ROOT),reply.ahead()),g.guiWidth()-36));
            else if(Sounding.near(reply.depth(),reply.advice()))lines.addAll(mc.font.split(text("near"),g.guiWidth()-36));
            if(reply.paid())lines.addAll(mc.font.split(text("pay"),g.guiWidth()-36));
        }
        int w=0;for(var line:lines)w=max(w,mc.font.width(line));
        int x=(g.guiWidth()-w)/2,y=min(g.guiHeight()/2+31,g.guiHeight()-51-lines.size()*11);
        g.fill(x-6,y-4,x+w+6,y+lines.size()*11+2,0xd51b211e);
        for(var line:lines){g.drawString(mc.font,line,(g.guiWidth()-mc.font.width(line))/2,y,0xfff5db9a,false);y+=11;}
        return true;
    }
    static void render(Windship ship,PoseStack stack,VertexConsumer out,float partial,int light){
        if(!down()||ship.getId()!=reply.entity()||!ship.getUUID().equals(reply.ship()))return;
        var f=ship.frame();
        double t=reply.step()==READY?1:min(1,(age+partial)/10.0);
        double x0=reply.side()*4.46,y0=1.04,z0=7.25;
        double dx=(f.u(reply.x(),reply.z())-x0)*t,dz=(f.v(reply.x(),reply.z())-z0)*t;
        double dy=(-4.24+4.1*(1-t))*t;
        if(t<=0)return;
        stack.pushPose();stack.translate(x0,y0,z0);
        stack.pushPose();stack.mulPose(new Quaternionf().rotationTo(1,0,0,(float)dx,(float)dy,(float)dz));
        stack.scale((float)sqrt(dx*dx+dy*dy+dz*dz),1,1);
        WindshipRenderer.draw(out,stack,light,WindshipRendererMesh.TRAINING_LINE);
        stack.popPose();
        if(t<1){
            stack.translate(dx,dy,dz);
            WindshipRenderer.draw(out,stack,light,WindshipRendererMesh.LEAD);
        }
        stack.popPose();
    }
}
