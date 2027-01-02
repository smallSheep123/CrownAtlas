package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import static java.lang.Math.*;

/** A sighting compass. A public direction temporarily takes the place of
 * the player's saved pin. Noon on the dial is straight ahead. */
final class ChartCompass {
    static final int ASK=0xff80f4f0;
    private static final int BRASS=0xffc29c5c,HIGH=0xffffe3a2,EDGE=0xff39251b,
            FLAG=0xffa63d2f,ROSE=0xfff58060;
    private static final int[] WIDTH={12,12,12,12,11,11,10,10,9,8,7,5,3};
    private ChartCompass(){}
    // Keep the range intact when a translated destination has a long name.
    static Component caption(Font font,PostDirections.Place target,int metres,int room){
        return caption(font,Waystation.msg("find."+target.key()),metres,room);
    }
    static Component caption(Font font,ChartTrail.Step step,int room){
        var station=ChartScreen.waypoint(step);
        var next=Waystation.msg("roads.next",station);
        int used=font.width(next)+font.width(" ")+font.width(Waystation.msg("roads.metres",step.metres()));
        return caption(font,used>room?station:next,step.metres(),room);
    }
    static Component caption(Font font,CairnGuide.Turn turn,int room){
        return caption(font,Waystation.msg(turn.pastPass()?"cairn.gate":"cairn.west"),turn.metres(),room);
    }
    private static Component caption(Font font,Component name,int metres,int room){
        var range=Waystation.msg("roads.metres",metres);
        int space=room-font.width(range)-font.width(" ");
        if(space<font.width("…")+8)return range;
        var label=ChartFrame.shorten(font,name,space);
        return label.copy().append(" ").append(range);
    }

    @SuppressWarnings("deprecation")
    static void render(GuiGraphics g,ChartScreen.Source source,float partialTick){
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(p==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null||mc.isPaused()
                ||mc.options.hideGui||mc.options.renderDebug||p.isSpectator()||p.isScoping()
                ||!p.isAlive()||!source.valid())return;
        int width=g.guiWidth(),height=g.guiHeight();
        boolean sailing=source.sailing();
        int row=p.getActiveEffects().isEmpty()?7:58;
        // On a small deck HUD the left-hand status can wrap to 260 px.
        // Keep it in its own lane. Prefer a clear view to clashing readouts.
        if(sailing&&row==58&&width<321)return;
        if(row+31>height/2)return;
        int x=width-21,y=row+13;
        double yaw=toRadians(p.getViewYRot(partialTick)),sn=sin(yaw),cs=cos(yaw);
        var guide=ChartClient.guide();
        var asked=guide==null?ChartClient.asking():null;
        var trail=source.trail();
        var turn=source.cairn();
        var pin=guide!=null?CoachGuide.location(guide):asked!=null?asked.pos():trail!=null?trail.pointer():
                turn!=null?turn.pointer():source.pin();
        boolean target=guide!=null||asked!=null||trail!=null||turn!=null||pin!=null&&source.canPin(pin.getX(),pin.getZ());
        boolean order=!target&&source.dawn()!=null;
        boolean marked=target||order;
        var pos=marked?p.getPosition(partialTick):null;
        // The caption measures the destination. Only the needle follows the street.
        var bend=RallyRoad.turn(guide,asked,p.getBlockX(),p.getBlockZ());
        var aim=bend==null?pin:bend;
        double dx=order?DawnBearing.X-pos.x:marked?aim.getX()+.5-pos.x:0;
        double dz=order?DawnBearing.Z-pos.z:marked?aim.getZ()+.5-pos.z:0;
        double distance=marked?hypot(dx,dz):0;
        int metres=(int)round(bend==null?distance:hypot(pin.getX()+.5-pos.x,pin.getZ()+.5-pos.z));
        int room=x-21-(sailing?(row==7?width/2:274):width/2);
        Component label=guide!=null?Waystation.msg("coach.stopNumber",metres):
                asked!=null?caption(mc.font,asked,asked.metres(pos),room):
                trail!=null?caption(mc.font,trail,room):
                turn!=null?caption(mc.font,turn,room):
                order?DawnBearing.caption(metres):marked?ChartScreen.text("distance",metres):null;
        int tip=order?DawnBearing.AMBER:asked!=null||trail!=null||turn!=null?ASK:ROSE;
        int w=marked?mc.font.width(label):0;
        boolean showDistance=marked&&w<=room;
        // North uses the inner needle. The waypoint needle rides the rim,
        // so the two remain visible when the pin is due north.
        g.drawManaged(()->{
            if(showDistance){
                g.fill(x-20-w,row,x-9,row+15,0xc1191b19);
                g.fill(x-20-w,row+14,x-9,row+15,BRASS);
            }
            for(int j=-12;j<=12;j++){
                int r=WIDTH[abs(j)];
                g.fill(x-r-1,y+j,x+r+2,y+j+1,EDGE);
                g.fill(x-r,y+j,x+r+1,y+j+1,BRASS);
                if(abs(j)<12)g.fill(x-r+1,y+j,x+r,y+j+1,0xff28332d);
            }
            g.fill(x-2,y-13,x+3,y-11,HIGH);g.fill(x-1,y-11,x+2,y-10,HIGH);
            g.fill(x-11,y,x-9,y+1,BRASS);g.fill(x+10,y,x+12,y+1,BRASS);
            g.fill(x,y+10,x+1,y+12,BRASS);
            pointer(g,x,y,sn,cs,false,HIGH);
            if(marked&&distance>=1)pointer(g,x,y,(-cs*dx-sn*dz)/distance,(sn*dx-cs*dz)/distance,true,tip);
            g.fill(x-1,y-1,x+2,y+2,EDGE);
            g.fill(x,y,x+1,y+1,marked&&distance<1?tip:BRASS);
        });
        if(showDistance)g.drawString(mc.font,label,x-16-w,row+3,0xfff7da9e,false);
    }
    private static void pointer(GuiGraphics g,int x,int y,double rx,double ry,boolean mark,int tip){
        int min=mark?9:-6,max=mark?13:8;
        for(int i=min;i<=max;i++){
            int r=mark?(13-i)/2:i<0?0:(9-i)/3;
            for(int j=-r;j<=r;j++){
                int u=x+(int)round(i*rx+j*ry),v=y+(int)round(i*ry-j*rx);
                int c=mark?(j==0?tip:tip==ASK?0xff256568:FLAG):i<0?0xff9a845b:j>0?BRASS:HIGH;
                g.fill(u,v,u+1,v+1,c);
            }
        }
    }
}
