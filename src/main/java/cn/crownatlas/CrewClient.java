package cn.crownatlas;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/** Voluntary deck work stays out of the way of the helm, conversations,
 * drill controls and the ordinary right-click work posts. */
final class CrewClient {
    private CrewClient(){}
    static final KeyMapping ASSIST=new KeyMapping("journey.crownatlas.crew.key",KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_V,"journey.crownatlas.helmGroup");
    private static int cooldown,age;
    static void sync(CrewWork.View h){age=h.ticks();}
    static float progress(CrewWork.View h,float partial){
        return Math.min(CrewWork.DURATION,Math.max(h.ticks(),Math.min(age+partial,h.ticks()+10)));
    }
    private static Component label(String key,Object... args){
        return Component.translatable("journey.crownatlas.crew."+key,args);
    }
    static String notice(SailState previous,SailState now){
        if(previous==null||!previous.owner()||!now.owner()||previous.stage()!=ShipRecord.Stage.SAILING||
                now.stage()!=ShipRecord.Stage.SAILING||!previous.ship().equals(now.ship()))return "";
        if(now.help().pennies()>previous.help().pennies())return "crew.earned";
        if(previous.help().ticks()>0&&now.help().ticks()==0&&!now.drill()&&!now.manual())return "crew.ended";
        return "";
    }
    private static Component doing(CrewWork.View h){
        return label("work."+h.task().name().toLowerCase(Locale.ROOT));
    }
    static Component panel(SailState s,String old,Component normal){
        if(s==null||!s.owner()||s.stage()!=ShipRecord.Stage.SAILING||s.drill()||s.manual()||s.anchor()||
                !old.equals("deck.post")&&!old.equals("pilot.title"))return normal;
        var h=s.help();
        if(h.ticks()>0)return doing(h);
        if(h.task()!=ShipWatch.Task.NONE)
            return label("invite",label(h.task().name().toLowerCase(Locale.ROOT)+"Hint"));
        if(h.pennies()!=0)return label("extra",h.pennies());
        return normal;
    }
    private static boolean separate(KeyMapping key){
        return !ASSIST.getKey().equals(key.getKey())||ASSIST.getKeyModifier()!=key.getKeyModifier();
    }
    private static boolean usable(Minecraft mc){
        return !ASSIST.isUnbound()&&separate(SailClient.Keys.BOARD)
                &&separate(mc.options.keyAttack)&&separate(mc.options.keyUse);
    }
    static void tick(Minecraft mc,SailState s){
        if(cooldown>0)cooldown--;
        if(age>0&&age<CrewWork.DURATION&&!mc.isPaused())age++;
        boolean clicked=false;
        while(ASSIST.consumeClick())clicked=true;
        if(!clicked||cooldown>0||s==null||!usable(mc)||mc.screen!=null||mc.getOverlay()!=null||mc.isPaused()||
                !s.owner()||!SailClient.current(s))return;
        var h=s.help();
        // The latest periodic update may be half a second behind a
        // returning player. Send this offer once and let the server test
        // their current feet, identity and job window when it arrives.
        if(h.ticks()==0&&h.task()!=ShipWatch.Task.NONE){
            cooldown=12;
            CrewPacket.request(s);
        }
    }
    static void hud(GuiGraphics g,SailState s,int x,int y){
        if(s==null||!s.owner()||s.drill()||s.manual()||s.stage()!=ShipRecord.Stage.SAILING)return;
        var h=s.help();
        var mc=Minecraft.getInstance();
        if(h.task()==ShipWatch.Task.NONE||h.ticks()==0&&(mc.player==null||mc.level==null||
                !(mc.level.getEntity(s.entity()) instanceof Windship ship)||
                !CrewWork.inReach(h.task(),s.metres()<=210?s.to():s.from(),ship,mc.player,CrewWork.START)))return;
        boolean working=h.ticks()>0;
        var font=Minecraft.getInstance().font;
        var text=working?doing(h):label(h.task().name().toLowerCase(Locale.ROOT));
        var key=ASSIST.getTranslatedKeyMessage();
        if(!working&&!usable(Minecraft.getInstance()))return;
        int cap=working?0:font.width(key)+8;
        int width=cap+font.width(text)+10;
        if(width>g.guiWidth()-50)return;
        g.fill(x,y-1,x+width,y+13,0xd01e2320);
        if(!working){
            g.fill(x,y-1,x+cap,y+13,0xe24e5744);
            g.drawString(font,key,x+4,y+2,0xfff3d795,false);
        }
        g.drawString(font,text,x+cap+5,y+2,0xfff3e0bf,false);
        if(working)g.fill(x,y+12,x+(int)(width*progress(h,0)/CrewWork.DURATION),y+14,0xffedbc66);
    }
}
