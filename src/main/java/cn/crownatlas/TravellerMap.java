package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import java.util.List;
import static java.lang.Math.*;
import static cn.crownatlas.ChartScreen.*;

/** A separate small texture reuses surveyed pages, never probes the world.
 * North stays up, and the arrow rotates with the real camera. */
final class TravellerMap implements AutoCloseable {
    private static final int WOOD=0xff352719,EDGE=0xffb18b53,PALE=0xffffe6ad;
    private final ChartPaper paper=new ChartPaper("local_chart");
    private int mode=0;
    private long stamp=Long.MIN_VALUE;
    private int size;
    private List<Symbol> nearby=List.of();
    private DawnBearing.Mark dawn;
    DawnBearing.Mark dawn(){return dawn;}
    private BattleInk.Mark battle;
    BattleInk.Mark battle(){return battle;}
    void forgetActors(){nearby=List.of();battle=null;stamp=Long.MIN_VALUE;}
    void cycle(){mode=(mode+1)%3;stamp=Long.MIN_VALUE;}
    int mode(){return mode;}
    void changed(int x,int z){paper.changed(x,z);}
    @Override public void close(){paper.close();}
    private static void point(GuiGraphics g,int x,int y,int c){
        g.fill(x-1,y-2,x+2,y+3,WOOD);g.fill(x-2,y-1,x+3,y+2,WOOD);
        g.fill(x-1,y-1,x+2,y+2,c);
    }
    @SuppressWarnings("deprecation")
    void render(GuiGraphics g,Source source,SurveySheet sheet,float partial){
        dawn=null;battle=null;
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(p==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null||mc.isPaused()
                ||mc.options.hideGui||mc.options.renderDebug||p.isSpectator()||p.isScoping()
                ||mc.getCameraEntity()!=p||!p.isAlive()||!source.valid())return;
        if(mode==2){ChartCompass.render(g,source,partial);return;}
        int w=g.guiWidth(),h=g.guiHeight(),t=p.getActiveEffects().isEmpty()?10:58;
        int span=min(min(132,w/4),min(h/3,(h-32-t)/2))&~1;
        if(span<64||source.sailing()&&w<370){ChartCompass.render(g,source,partial);return;}
        int l=w-span-10,r=l+span,b=t+span;
        long now=mc.level.getGameTime();
        int scale=mode==0?1:2;
        if(now<stamp||stamp==Long.MIN_VALUE||now-stamp>=4||span!=size){
            stamp=now;size=span;
            nearby=List.copyOf(source.symbols());
        }
        var pos=p.getPosition(partial);
        int bx=(int)round(pos.x/scale)*scale,bz=(int)round(pos.z/scale)*scale;
        var view=new ChartView(l,t,span,span,bx,bz,scale);
        var pin=source.pin();
        boolean marked=pin!=null&&source.canPin(pin.getX(),pin.getZ());
        var guide=ChartClient.guide();
        var asked=guide==null?ChartClient.asking():null;
        var trail=source.trail();
        var turn=source.cairn();
        int midX=l+span/2;
        var sight=source.battle();
        if(sight!=null)battle=BattleInk.place(sight,view,midX,t+span/2,(x0,y0,x1,y1)->{
            if(y0<=t+9&&x0<=midX+11&&x1>=midX-11)return false;
            if(!marked||trail!=null)return true;
            double x=view.screenX(pin.getX()+.5),y=view.screenY(pin.getZ()+.5);
            return x0>x+5||y0>y+4||x1<x-1||y1<y-5;
        });
        var flag=marked&&trail==null?waypoint(view,pin):null;
        var order=source.dawn();
        if(order!=null&&guide==null&&asked==null&&trail==null&&turn==null){
            dawn=order.place(view,pos.x,pos.z,true,(x0,y0,x1,y1)->{
                if(y0<=t+9&&x0<=midX+11&&x1>=midX-11)return false;
                if(battle!=null&&x0<battle.right()&&x1>battle.left()&&y0<battle.bottom()&&y1>battle.top())return false;
                return flag==null||x0>flag.x+5||x1<flag.x-5||y0>flag.y+5||y1<flag.y-5;
            });
        }
        g.fill(l-4,t-4,r+4,b+4,WOOD);g.renderOutline(l-3,t-3,span+6,span+6,EDGE);
        g.enableScissor(l,t,r,b);
        try{
            paper.draw(g,view,sheet);
            ChartRoutes.draw(g,view,source.roads());
            g.drawManaged(()->{
                for(var c:RoadCharts.capitals()){
                    int x=(int)floor(view.screenX(c.x()+.5)),y=(int)floor(view.screenY(c.z()+.5));
                    if(view.contains(x,y))ChartInk.crown(g,x,y);
                }
                for(var s:nearby){
                    int x=(int)floor(view.screenX(s.x())),y=(int)floor(view.screenY(s.z()));
                    if(!view.contains(x,y)||!source.known((int)floor(s.x()),(int)floor(s.z())))continue;
                    if(s.kind()==Kind.NPC){point(g,x,y,0xff87cf98);continue;}
                    // In the wide mini view even the far end of the granary
                    // aisle is five pixels from its door. Keep the seal small.
                    if(s.kind()==Kind.OFFICE&&scale==2){
                        g.fill(x-2,y-2,x+3,y+3,WOOD);
                        g.fill(x-1,y-1,x+2,y+2,PALE);
                        g.fill(x+1,y,x+2,y+2,0xffa63d2f);
                        continue;
                    }
                    if(s.kind()==Kind.CITY&&RoadCharts.capital(RoadCharts.centre((int)floor(s.x()),(int)floor(s.z()))))continue;
                    ChartInk.glyph(g,s,x,y);
                }
                if(dawn!=null)dawn.draw(g);
                if(turn!=null){
                    var target=turn.pointer();
                    var edge=PostDirections.edge(span,target.getX()+.5-pos.x,target.getZ()+.5-pos.z);
                    if(edge!=null){
                        int x=midX+edge.x(),y=t+span/2+edge.y();
                        // Keep the personal flag on the rim. Pull the teal
                        // needle in along the same ray when the two coincide.
                        if(flag!=null&&abs(flag.x-x)<12&&abs(flag.y-y)<12){
                            double inset=1-12./max(abs(edge.x()),abs(edge.y()));
                            x=midX+(int)round(edge.x()*inset);y=t+span/2+(int)round(edge.y()*inset);
                            // A nearby, in-bounds flag may be just inside
                            // the rim already. Move along the rim instead.
                            if(abs(flag.x-x)<11&&abs(flag.y-y)<11||max(abs(midX-x),abs(t+span/2-y))<13){
                                x=midX+edge.x();y=t+span/2+edge.y();
                                if(abs(edge.x())>=abs(edge.y()))y=flag.y+(flag.y<t+span/2?12:-12);
                                else x=flag.x+(flag.x<midX?12:-12);
                            }
                        }
                        direction(g,x,y,edge,ChartCompass.ASK);
                    }
                }
                if(battle!=null)battle.draw(g);
                if(flag!=null)waypoint(g,flag,pin);
                CoachGuide.draw(g,view,source,true);
                if(asked!=null||trail!=null){
                    var target=asked!=null?asked.pos():trail.pointer();
                    var edge=PostDirections.edge(span,target.getX()+.5-pos.x,target.getZ()+.5-pos.z);
                    if(edge!=null)direction(g,l+span/2+edge.x(),t+span/2+edge.y(),edge,ChartCompass.ASK);
                }
                bearing(g,l+span/2,t+span/2,p.getViewYRot(partial));
            });
        }finally{g.disableScissor();}
        int mid=l+span/2;
        var north=ChartScreen.text("north");
        int nw=mc.font.width(north)/2;
        g.fill(mid-nw-3,t-3,mid+nw+4,t+9,WOOD);
        g.drawCenteredString(mc.font,north,mid,t-1,PALE);
        Component info;
        if(guide!=null){
            var metres=Waystation.msg("coach.stopNumber",CoachGuide.distance(guide));
            var name=Waystation.coachName(guide.to());
            info=mc.font.width(name)+mc.font.width(metres)+8<=span?
                    name.copy().append(" ").append(metres):metres;
        }else if(asked!=null||trail!=null||turn!=null){
            // Use the same narrow strip as the coordinates, expanding left
            // only within the right half. Keep the battle HUD clear.
            int room=w-6-w/2-20;
            info=asked!=null?ChartCompass.caption(mc.font,asked,asked.metres(pos),room):
                    turn!=null?ChartCompass.caption(mc.font,turn,room):ChartCompass.caption(mc.font,trail,room);
            int width=mc.font.width(info)+10;
            int start=min(mid-width/2,w-6-width);
            g.fill(start,b+3,start+width,b+16,0xe52b2118);
            g.drawCenteredString(mc.font,info,start+width/2,b+5,PALE);
            return;
        }else if(marked){
            int dx=pin.getX(),dz=pin.getZ(),id=RoadCharts.centre(dx,dz);
            var range=Waystation.msg("roads.metres",(int)round(hypot(dx+.5-pos.x,dz+.5-pos.z)));
            if(id>=0){
                var name=ChartFrame.shorten(mc.font,ChartScreen.text("site."+id),span-6-mc.font.width(range));
                info=name.copy().append(" ").append(range);
            }else info=range;
        }else if(dawn!=null){
            info=DawnBearing.caption(dawn.metres());
            if(mc.font.width(info)>span+4)info=Waystation.msg("roads.metres",dawn.metres());
        }else info=ChartScreen.text("position",p.getBlockX(),p.getBlockZ());
        int width=min(span+8,mc.font.width(info)+10);
        g.fill(mid-width/2,b+3,mid+(width+1)/2,b+16,0xe52b2118);
        g.drawCenteredString(mc.font,ChartFrame.shorten(mc.font,info,width-4),mid,b+5,PALE);
    }
    static void direction(GuiGraphics g,int x,int y,PostDirections.Offset edge,int tone){
        double r=hypot(edge.x(),edge.y()),nx=edge.x()/r,ny=edge.y()/r;
        for(int j=-5;j<=5;j++)for(int i=-5;i<=5;i++){
            double forward=i*nx+j*ny,side=abs(i*ny-j*nx);
            if(forward< -3||forward>4||side>(4-forward)*.72||forward< -1.2-side)continue;
            int ink=forward<-.15-side||side>(3-forward)*.72?WOOD:forward>1?PALE:tone;
            g.fill(x+i,y+j,x+i+1,y+j+1,ink);
        }
    }
    private static void bearing(GuiGraphics g,int x,int y,double yaw){
        double cs=cos(toRadians(yaw)),sn=sin(toRadians(yaw));
        for(int j=-7;j<=7;j++)for(int i=-7;i<=7;i++){
            double forward=cs*j-sn*i,across=abs(cs*i+sn*j);
            double edge=(7.2-forward)*.47;
            if(forward>7.1||forward< -3-.48*across||across>edge)continue;
            boolean rim=across>edge-1.28||forward< -1.62-.48*across;
            g.fill(x+i,y+j,x+i+1,y+j+1,rim?0xff201611:forward>0?0xfffff9da:0xfff4a232);
        }
    }
    private record Flag(int x,int y,boolean outside){}
    private static Flag waypoint(ChartView v,BlockPos p){
        double dx=(p.getX()+.5-v.centerX())/v.scale(),dy=(p.getZ()+.5-v.centerZ())/v.scale();
        double factor=max(1,max(abs(dx),abs(dy))/(v.width()/2.-6));
        if(dy<0&&abs(dx/factor)<10)factor=max(factor,-dy/(v.width()/2.-15));
        int x=v.left()+v.width()/2+(int)round(dx/factor),y=v.top()+v.height()/2+(int)round(dy/factor);
        return new Flag(x,y,factor>1);
    }
    private static void waypoint(GuiGraphics g,Flag flag,BlockPos p){
        int x=flag.x,y=flag.y;
        if(flag.outside&&RoadCharts.capital(RoadCharts.centre(p.getX(),p.getZ()))){
            ChartInk.crown(g,x,y);
            g.fill(x-3,y+3,x+4,y+4,0xffff6540);
            return;
        }
        g.fill(x-1,y-5,x+1,y+4,WOOD);g.fill(x,y-5,x+5,y,WOOD);
        g.fill(x,y-4,x+4,y-1,0xffbe3624);g.fill(x-1,y-5,x+1,y-4,PALE);
    }
}
