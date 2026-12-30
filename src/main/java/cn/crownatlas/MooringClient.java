package cn.crownatlas;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;
import static cn.crownatlas.MooringPass.*;

/** Uses a reference supplied by the tracked entity. Rendering never scans ships
 * or blocks, and a client hint neither awards silver nor determines aim. */
final class MooringClient {
    private MooringClient(){}
    static final KeyMapping CAST=new KeyMapping("journey.crownatlas.rope.key",KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_G,"journey.crownatlas.helmGroup");
    private static MooringTarget current(Minecraft mc,Windship ship,SailState s){
        if(mc.level==null||mc.player==null||ship==null||s==null||!s.owner()||s.entity()!=ship.getId()||
                !s.ship().equals(ship.getUUID())||s.stage()!=ShipRecord.Stage.SAILING||
                ship.level()!=mc.level||!ship.aboard(mc.player))return null;
        var t=ship.mark;
        return t!=null&&!s.manual()&&!t.isRemoved()&&t.source()==ship&&!t.safe()&&!t.yielding()&&
                t.side()*ship.frame().u(t.getX(),t.getZ())>=8?t:null;
    }
    static void tick(Minecraft mc,Windship hull,SailState state){
        boolean press=false;
        while(CAST.consumeClick())press=true;
        if(!press||mc.screen!=null||mc.isPaused())return;
        if(hull!=null&&hull.alert()!=0&&state!=null&&SailClient.current(state)&&state.has(SailOrder.UNHOOK)){
            SailClient.choose(state,SailOrder.UNHOOK);return;
        }
        var t=current(mc,hull,state);
        if(t!=null)MooringRun.request(t);
    }
    private static Component say(String key,Object... args){
        return Component.translatable("journey.crownatlas.rope."+key,args);
    }
    static void hud(GuiGraphics g,Minecraft mc,Windship ship,SailState state){
        if(ship==null||ship.mark==null)return;
        var t=current(mc,ship,state);
        if(t==null)return;
        var p=mc.player;
        var f=ship.frame();
        double ahead=f.v(t.getX(),t.getZ());
        if(ahead<-SeaEncounterRoute.WINDOW-.75&&t.step()<0)return;
        var eye=p.getEyePosition();
        var look=p.getLookAngle();
        boolean rail=onRail(f,t.side(),p.getX(),p.getZ());
        var action=cue(ahead,t.getX()-eye.x,66-eye.y,t.getZ()-eye.z,look.x,look.y,look.z,rail);
        var side=say(t.side()==1?"port":"starboard");
        Component first=say("sight",side,say(t.fishing()?"boat":"pack"),(int)Math.ceil(t.distanceTo(p)));
        Component second;
        boolean busy=state.manual()||state.drill();
        if(t.step()>=0)second=say(t.step()<MooringTarget.CAST?"cast":"pull");
        else if(busy)second=say("busy");
        else if(t.armed())second=say("ready");
        else if(action==Cue.RAIL)second=say("move",side);
        else if(action==Cue.AIM_AT_MARK)second=say("aim");
        else if(action==Cue.DISTANT)second=Component.empty();
        else second=say("throw",SailClient.Keys.cap(CAST));
        var font=mc.font;
        int w=Math.min(g.guiWidth()-14,Math.max(font.width(first),font.width(second))+16);
        int x=(g.guiWidth()-w)/2;
        // Keep clear of the board key and the deck work hint on narrow windows.
        int y=x<126?Math.max(65,g.guiHeight()-106):8;
        int h=second.getString().isEmpty()?16:28;
        g.fill(x,y,x+w,y+h,0xd518211f);
        g.fill(x,y,x+w,y+1,0xffc9a66c);
        g.drawString(font,first,x+(w-font.width(first))/2,y+4,0xffffedcd,false);
        boolean ready=!busy&&(action==Cue.CAST_LINE||action==Cue.PREPARE_LINE);
        if(h>16)g.drawString(font,second,x+(w-font.width(second))/2,y+16,ready?0xffb1f1c5:0xffffd693,false);
        if(t.step()>=0||ahead<=SeaEncounterRoute.PREPARE){
            int span=SeaEncounterRoute.PREPARE+SeaEncounterRoute.WINDOW;
            double ratio=t.step()>=0?(double)t.step()/MooringTarget.FINISH:(ahead+SeaEncounterRoute.WINDOW)/span;
            int length=(int)Math.ceil(w*Math.max(0,Math.min(1,ratio)));
            g.fill(x,y+h-1,x+length,y+h+1,ready?0xff90c9aa:0xffc29751);
        }
    }
}
