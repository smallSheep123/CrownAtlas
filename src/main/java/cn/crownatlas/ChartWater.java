package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import static cn.crownatlas.ChartScreen.*;
import static java.lang.Math.*;

/** Public hydrography only. No survey samples, entity lookup or waypoints. */
final class ChartWater {
    private ChartWater(){}
    private static final int RIVER=0xff347887,INK=0xff25495b,SAIL=0xfffff2cc,
            TIMBER=0xff653820,BRASS=0xffffc250;
    private static final int STRIDE=32;
    record Reach(int x,int z,int width){}
    record Lane(int from,int to,List<Routes.Point> marks){}
    record Port(int id,int x,int z,int dx,int dz){
        boolean sea(){return id>=4;}
    }
    static final List<List<Reach>> rivers=rivers();
    static final List<Lane> lanes=lanes();
    static final List<Port> ports=ports();

    // Join the public lake and coast outlines just inside the water. The
    // collision fairway extends further offshore than the visible river.
    private static List<List<Reach>> rivers(){
        var rivers=new ArrayList<List<Reach>>();
        for(var c:Outflow.channels){
            int start=c.head,end=c.end;
            while(start+STRIDE<end&&Inland.distance(c.x(start),c.z(start))< -96)start+=STRIDE;
            while(end-STRIDE>start&&Relief.coast(c.x(end),c.z(end))< -96)end-=STRIDE;
            var line=new ArrayList<Reach>();
            for(int v=start;v<=end;v+=STRIDE){
                int a=max(c.head,v-6),b=min(c.end,v+6);
                double normal=(b-a)/hypot(c.x(b)-c.x(a),c.z(b)-c.z(a));
                int width=(int)round(2*c.nominalHalfWidth(v)*normal);
                line.add(new Reach(c.x(v),c.z(v),width));
            }
            rivers.add(List.copyOf(line));
        }
        return List.copyOf(rivers);
    }
    // One representative track for each pair of ticketed sailings. Never
    // infer an extra service from two adjacent quays or a navigable river.
    private static List<Lane> lanes(){
        var lanes=new ArrayList<Lane>();
        for(var pair:Tidewater.lanes){
            int a=Tidewater.cities[pair[0]].style(),b=Tidewater.cities[pair[1]].style();
            var service=SailingLane.between(a,b);
            if(service==null||SailingLane.between(b,a)==null)continue;
            var line=new ArrayList<Routes.Point>();
            for(int s=0;s<service.length();s+=STRIDE){
                var p=service.at(s);
                line.add(new Routes.Point(p.x(),p.z()));
            }
            lanes.add(new Lane(a,b,List.copyOf(line)));
        }
        return List.copyOf(lanes);
    }
    private static List<Port> ports(){
        var ports=new ArrayList<Port>();
        for(var h:Inland.ports)
            ports.add(new Port(h.id(),h.east(0,133),h.south(0,133),h.east(0,1)-h.x(),h.south(0,1)-h.z()));
        for(var h:Tidewater.cities){
            var p=SailingLane.gangway(h.style());
            ports.add(new Port(h.style(),(int)floor(p.x()),(int)floor(p.z()),0,h.sign()));
        }
        return List.copyOf(ports);
    }
    static int weight(int width,int scale){
        return min(4,max(width>=230?2:1,(int)round((double)width/scale)));
    }
    static void draw(GuiGraphics g,ChartView v){
        for(var line:rivers){
            int x0=Integer.MIN_VALUE,z0=Integer.MIN_VALUE;
            for(var p:line){
                int x=(int)floor(v.screenX(p.x()+.5)),z=(int)floor(v.screenY(p.z()+.5));
                if(x==x0&&z==z0)continue;
                x0=x;z0=z;
                if(!v.contains(x,z))continue;
                int w=weight(p.width(),v.scale());
                g.fill(x-w/2,z-w/2,x+(w+1)/2,z+(w+1)/2,RIVER);
            }
        }
        int skip=max(1,4*v.scale()/STRIDE);
        for(var lane:lanes)for(int i=0;i<lane.marks().size();i+=skip){
            var p=lane.marks().get(i);
            int x=(int)floor(v.screenX(p.x())),y=(int)floor(v.screenY(p.z()));
            if(v.contains(x,y))dot(g,x,y);
        }
    }
    private static void dot(GuiGraphics g,int x,int y){
        g.fill(x-1,y-1,x+1,y+1,INK);g.fill(x-1,y-1,x,y,SAIL);
    }
    // The dotted offshore lanes and the warm, dashed river service have
    // deliberately different silhouettes even without their colour.
    static int packetLines(GuiGraphics g,ChartView v){
        int count=0;
        for(var leg:PacketChart.legs()){
            int xx=Integer.MIN_VALUE,yy=Integer.MIN_VALUE,run=0;
            boolean seen=false;
            for(var p:leg.track()){
                int x=(int)floor(v.screenX(p.x())),y=(int)floor(v.screenY(p.z()));
                if(x==xx&&y==yy)continue;
                xx=x;yy=y;
                if(run++%5>=3||!v.contains(x,y))continue;
                g.fill(x-1,y,x+1,y+2,TIMBER);
                g.fill(x,y,x+1,y+1,BRASS);
                seen=true;
            }
            if(seen)count++;
        }
        return count;
    }
    static void packet(GuiGraphics g,int x,int y){
        g.fill(x-3,y-4,x+4,y+5,TIMBER);g.fill(x-4,y-3,x+5,y+4,TIMBER);
        g.fill(x-3,y-3,x+4,y+4,INK);
        g.fill(x,y-3,x+1,y+2,BRASS);
        g.fill(x-1,y-2,x,y+1,SAIL);g.fill(x-2,y-1,x-1,y+1,SAIL);
        g.fill(x+1,y-1,x+2,y+1,SAIL);g.fill(x+2,y,x+3,y+1,SAIL);
        g.fill(x-3,y+1,x+4,y+2,BRASS);g.fill(x-2,y+2,x+3,y+3,BRASS);
    }
    static void harbour(GuiGraphics g,int x,int y,boolean sea){
        g.fill(x-2,y-3,x+3,y+4,INK);g.fill(x-3,y-2,x+4,y+3,INK);
        if(sea){
            g.fill(x,y-2,x+1,y+3,SAIL);g.fill(x-1,y-1,x+2,y,SAIL);
            g.fill(x-2,y,x-1,y+2,SAIL);g.fill(x+2,y,x+3,y+2,SAIL);
            g.fill(x-1,y+1,x+2,y+2,SAIL);
        }else g.fill(x-2,y-2,x+3,y+3,0xffa7b5a2);
    }
    private static Component discovered(int id,List<Symbol> seen){
        for(var p:ports)if(id==p.id())for(var s:seen)
            if(s.kind()==Kind.PORT&&floor(s.x())==p.x()&&floor(s.z())==p.z())return s.label();
        return null;
    }
    static List<Component> tip(Port p,List<Symbol> seen){
        var lines=new ArrayList<Component>();
        var name=discovered(p.id(),seen);
        if(name!=null)lines.add(name);
        if(!p.sea())lines.add(Waystation.msg(p.id()==3?"water.packet":"water.lake"));
        else{
            lines.add(Waystation.msg("water.lane"));
            if(name!=null)for(var lane:lanes){
                int to=lane.from()==p.id()?lane.to():lane.to()==p.id()?lane.from():-1;
                var dest=discovered(to,seen);
                if(dest!=null)lines.add(Waystation.msg("water.fares",dest));
            }
        }
        return lines;
    }
    static int legend(GuiGraphics g,Font f,int x,int y,int right){
        var river=Waystation.msg("water.river");
        var lane=Waystation.msg("water.lane");
        var boat=Waystation.msg("water.packet");
        int middle=x+23+f.width(river),outer=middle+21+f.width(boat),end=outer+20+f.width(lane);
        if(outer>right)return x;
        boolean sea=end<=right;
        if(!sea)end=outer;
        g.fill(x,y+1,end,y+17,0xf5e6d3a9);
        g.fill(x+4,y+8,x+14,y+10,RIVER);
        g.drawString(f,river,x+17,y+5,INK,false);
        packet(g,middle+6,y+9);
        g.drawString(f,boat,middle+15,y+5,INK,false);
        if(sea){
            for(int i=0;i<3;i++)dot(g,outer+4+i*4,y+10);
            g.drawString(f,lane,outer+16,y+5,INK,false);
        }
        return end+4;
    }
}
