package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import static java.lang.Math.*;
import static cn.crownatlas.Waystation.*;

/** Local directions on foot. A desk can point to the public stand it serves
 * without changing the traveller's flag, fog, purchases, position or time. */
final class CoachGuide {
    private CoachMotion.Service target;
    private int until;
    CoachMotion.Service current(){return target;}
    void clear(){target=null;until=0;}

    static int distance(CoachMotion.Service route){
        var p=Minecraft.getInstance().player;
        if(p==null)return Integer.MAX_VALUE;
        var stop=route.stop();
        return (int)round(hypot(p.getX()-stop.x(),p.getZ()-stop.z()));
    }
    void choose(CoachMotion.Service route){
        var p=Minecraft.getInstance().player;
        if(p==null||route==null)return;
        if(route.equals(target)){clear();return;}
        int left=distance(route);
        if(left>range(route))return;
        if(left<7){
            p.displayClientMessage(msg("coach.byGate"),false);clear();return;
        }
        target=route;until=p.tickCount+12000;
        p.displayClientMessage(msg("coach.stationReady",coachName(route.to()),left),false);
    }
    // Allow a traveller at Spindle's map desk to follow the highway to
    // the landing turn. Elsewhere the local guide still ends at 512 m.
    private static int range(CoachMotion.Service route){return route.from()==107?960:512;}
    void tick(boolean sailing){
        if(target==null)return;
        var p=Minecraft.getInstance().player;
        if(p==null||!p.isAlive()||p.isSpectator()||p.getVehicle() instanceof CoachEntity||
                sailing||p.tickCount>until||distance(target)>range(target)){clear();return;}
        var s=target.stop();
        if(p.distanceToSqr(s.x(),s.y(),s.z())<6.5*6.5){
            p.displayClientMessage(msg("coach.byGate"),false);clear();
        }
    }
    static BlockPos location(CoachMotion.Service s){
        return BlockPos.containing(s.stop().x(),0,s.stop().z());
    }
    // Small dark carriage with brass wheels and a turquoise canopy.
    static void carriage(GuiGraphics g,int x,int y,boolean focus){
        int dark=0xff281f15,canvas=focus?0xff80f4f0:0xffd4aa63;
        if(focus){
            g.fill(x-1,y-9,x+2,y-5,dark);
            g.fill(x,y-8,x+1,y-5,canvas);
        }
        g.fill(x-5,y-3,x+6,y+3,dark);
        g.fill(x-4,y-4,x+5,y-1,dark);
        g.fill(x-3,y-3,x+4,y,canvas);
        g.fill(x-4,y-2,x+5,y-1,canvas);
        g.fill(x-4,y+1,x+5,y+2,0xffc4924b);
        for(int a=x-3;a<=x+3;a+=6){
            g.fill(a-1,y+2,a+2,y+5,dark);
            g.fill(a,y+3,a+1,y+4,0xffffdc8c);
        }
    }
    static void draw(GuiGraphics g,ChartView view,ChartScreen.Source source,boolean mini){
        if(view.scale()>4||source.sailing())return;
        var goal=ChartClient.guide();
        for(var line:CoachMotion.services()){
            if(line==goal)continue;
            var s=line.stop();
            double x=view.screenX(s.x()),y=view.screenY(s.z());
            if(!view.contains(x,y))continue;
            if(source.known((int)floor(s.x()),(int)floor(s.z()))||
                    source.roads().bought(line.from()))carriage(g,(int)floor(x),(int)floor(y),false);
        }
        if(goal==null)return;
        double dx=(goal.stop().x()-view.centerX())/view.scale(),dy=(goal.stop().z()-view.centerZ())/view.scale();
        double f=mini?max(1,max(abs(dx),abs(dy))/(view.width()/2.-7)):1;
        if(mini&&dy<0)f=max(f,-dy/(view.width()/2.-(abs(dx/f)<12?20:11)));
        int x=view.left()+view.width()/2+(int)round(dx/f),y=view.top()+view.height()/2+(int)round(dy/f);
        if(view.contains(x,y))carriage(g,x,y,true);
    }
}
