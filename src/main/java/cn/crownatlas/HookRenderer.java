package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.joml.Quaternionf;

import static cn.crownatlas.HookCast.*;
import static cn.crownatlas.SailOrder.UNHOOK;
import static cn.crownatlas.WindshipRendererMesh.*;

/** The line belongs to the merchant vessel. Its end is attached to the
 * rail in the same local frame used by the server and the player's feet. */
final class HookRenderer {
    private HookRenderer(){}
    static void render(Windship ship,PoseStack stack,VertexConsumer out,float partial,int light){
        if(ship.ladder()!=0)
            RaidLadder.draw(ship,ship.rival(),stack,out,partial,light,ship.ladder()/24f);
        int image=ship.hook();
        if(image==0)return;
        double t=travel(image,partial),side=Math.signum(image);
        double ax=EscortCourse.NEAR-.52,ay=EscortCourse.DECK-67+1.36,az=1.20;
        double x=ax+(U-ax)*t,y=ay+(Y-ay)*t+6.9*t*(1-t),z=az+(v(target(image))-az)*t;
        if(t>.001){
            double px=ax,py=ay,pz=az;
            for(int i=1;i<=8;i++){
                double q=i/8.0;
                double nx=ax+(x-ax)*q,ny=ay+(y-ay)*q-.95*q*(1-q),nz=az+(z-az)*q;
                double dx=side*(nx-px),dy=ny-py,dz=nz-pz;
                stack.pushPose();
                stack.translate(px*side,py,pz);
                stack.mulPose(new Quaternionf().rotationTo(1,0,0,(float)dx,(float)dy,(float)dz));
                stack.scale((float)Math.sqrt(dx*dx+dy*dy+dz*dz),1,1);
                WindshipRenderer.draw(out,stack,light,TRAINING_LINE);
                stack.popPose();
                px=nx;py=ny;pz=nz;
            }
        }
        stack.pushPose();
        stack.translate(x*side,y,z);
        stack.mulPose(Axis.YP.rotationDegrees(side>0?0:180));
        stack.mulPose(Axis.ZP.rotationDegrees((float)(-240*(1-t))));
        WindshipRenderer.draw(out,stack,light,ship.alert()!=0?RaidKit.HOOK:PADDED_HOOK);
        stack.popPose();
    }
    private static boolean ready(Minecraft mc,Windship ship,SailState s){
        if(ship==null||ship.hook()==0||mc.player==null||s==null||!s.owner()||!s.has(UNHOOK)||
                !SailClient.current(s))return false;
        int image=ship.hook();
        return travel(image,0)>=1&&EscortWork.aim(mc.player,ship,Integer.signum(image),target(image));
    }
    static boolean use(Minecraft mc,Windship ship,SailState s){
        if(!ready(mc,ship,s))return false;
        SailClient.choose(s,UNHOOK);
        return true;
    }
    static void prompt(GuiGraphics g,Minecraft mc,Windship ship,SailState s){
        if(!ready(mc,ship,s)||ship.alert()!=0)return;
        Component tip=mc.player.getMainHandItem().isEmpty()?
                Component.translatable("journey.crownatlas.escort.target",mc.options.keyUse.getTranslatedKeyMessage()):
                SailText.get("escort.occupied");
        var font=mc.font;
        int x=(g.guiWidth()-font.width(tip))/2,y=g.guiHeight()/2+18;
        if(x<6||y+16>=g.guiHeight()-53)return;
        g.fill(x-5,y-3,x+font.width(tip)+5,y+12,0xe2202828);
        g.drawString(font,tip,x,y,0xffffde8b);
    }
}
