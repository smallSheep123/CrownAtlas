package cn.crownatlas;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static cn.crownatlas.ChartScreen.*;
import static java.lang.Math.*;

/** These glyphs are sized in GUI pixels, independent of the zoom of the underlying land. */
final class ChartInk {
    private static final int INK=0xff342619,BRASS=0xffe5b358,HIGH=0xffffe4a3,SEA=0xff295355,
            ROOF=0xff845b38,FLAG=0xffa63d2f,PINE=0xff284b38;
    private record Box(int l,int t,int r,int b){
        boolean touches(int x,int y,int end,int base){return x<=r&&y<=b&&end>=l&&base>=t;}
    }
    private record Name(int x,int y,int half,Symbol symbol){}
    private record Flag(int x,int y,int footX,int footY,boolean outside){}
    private final ArrayList<Box> taken=new ArrayList<>();
    private final ArrayList<Name> names=new ArrayList<>();
    private List<Component> tooltip=List.of();
    private Component focus;
    Component focus(){return focus;}
    List<Component> tooltip(){return tooltip;}
    private static Component position(int x,int z){return text("position",x,z);}
    private static boolean inside(int x,int y,int l,int t,int r,int b){return x>=l&&x<r&&y>=t&&y<b;}
    private boolean clear(int l,int t,int r,int b){
        for(var bound:taken)if(bound.touches(l,t,r,b))return false;
        return true;
    }
    private static int tier(Kind kind){
        return switch(kind){case CITY,PORT,SHIP->0;case NPC->2;default->1;};
    }

    @SuppressWarnings("deprecation")
    void paint(GuiGraphics g,Font font,Source source,ChartView v,double px,double pz,double yaw,int mx,int my){
        names.clear();taken.clear();tooltip=List.of();focus=null;
        int x=(int)floor(v.screenX(px)),y=(int)floor(v.screenY(pz));
        if(v.contains(x,y)){
            taken.add(new Box(x-4,y-4,x+5,y+5));
            if(abs(x-mx)<=5&&abs(y-my)<=5){
                // When the chart opens, MC parks the pointer on this very arrow.
                // Keep the newly explored ground readable instead of covering it.
                focus=text("here").copy().append("  ").append(position((int)floor(px),(int)floor(pz)));
            }
        }
        var pin=source.pin();
        var mark=pin!=null&&source.known(pin.getX(),pin.getZ())?
                flag(g,font,v,pin.getX()+.5,pin.getZ()+.5,px,pz,mx,my):null;
        north(g,font,v);
        var visible=source.symbols();
        var aboard=v.contains(x,y)&&v.scale()<=4&&source.sailing()?overlap(source,visible,v,px,pz):null;
        g.drawManaged(()->{
            if(aboard!=null)gunwales(g,x,y,aboard.yaw());
            for(int t=0;t<(v.scale()<=2?3:2);t++){
                for(int i=0;i<visible.size();i++){
                    var s=visible.get(i);
                    if(s==aboard||t!=tier(s.kind()))continue;
                    double sx=v.screenX(s.x()),sy=v.screenY(s.z());
                    if(!v.contains(sx,sy))continue;
                    int ix=(int)floor(sx),iy=(int)floor(sy),half=3-t;
                    if(!source.known((int)floor(s.x()),(int)floor(s.z())))continue;
                    if(!clear(ix-half,iy-half,ix+half+1,iy+half+1))continue;
                    taken.add(new Box(ix-half,iy-half,ix+half+1,iy+half+1));
                    glyph(g,s,ix,iy);
                    if(s.label()==null)continue;
                    if(tooltip.isEmpty()&&abs(mx-ix)<=half+1&&abs(my-iy)<=half+1)hover(s);
                    if(s.kind()!=Kind.NPC&&s.kind()!=Kind.SHIP&&(t==0||v.scale()<=16))
                        names.add(new Name(ix,iy,half,s));
                }
            }
            if(v.contains(x,y))needle(g,x,y,yaw,false);
            // Even if a shipmate and the pin occupy the very same block, only
            // this one point is drawn over the player's bearing.
            if(mark!=null)g.fill(mark.footX,mark.footY,mark.footX+1,mark.footY+1,FLAG);
        });
        for(var n:names)label(g,font,n,v,mx,my);
        if(focus==null&&v.contains(mx,my)){
            int wx=(int)floor(v.worldX(mx)),wz=(int)floor(v.worldZ(my));
            focus=source.known(wx,wz)?position(wx,wz):text("unknown");
        }
    }
    private static Symbol overlap(Source source,List<Symbol> visible,ChartView v,double x,double z){
        Symbol ship=null;
        double nearest=14*14;
        for(var s:visible){
            if(s.kind()!=Kind.SHIP||!s.aboard()||!source.known((int)floor(s.x()),(int)floor(s.z())))continue;
            double dx=s.x()-x,dz=s.z()-z,d=dx*dx+dz*dz;
            if(d<nearest&&max(abs(dx),abs(dz))<9*v.scale()){ship=s;nearest=d;}
        }
        return ship;
    }
    // The timber outline follows the hull. The brass needle still follows the traveller.
    private void gunwales(GuiGraphics g,int x,int y,double yaw){
        double sn=sin(toRadians(yaw)),cs=cos(toRadians(yaw));
        for(int j=-12;j<=12;j++)for(int i=-12;i<=12;i++){
            double ahead=cs*j-sn*i,beam=abs(cs*i+sn*j);
            boolean side=ahead>=-5&&ahead<10&&abs(beam-(6.5-max(0,ahead-4)*1.1))<.85;
            boolean bow=ahead>=9&&ahead<=12&&beam<=.7;
            if(!(side||bow)||!clear(x+i,y+j,x+i,y+j))continue;
            g.fill(x+i,y+j,x+i+1,y+j+1,bow||beam<6.5-max(0,ahead-4)*1.1?0xffeed8aa:0xff233639);
        }
        taken.add(new Box(x-12,y-12,x+13,y+13));
    }
    private void hover(Symbol s){
        focus=s.label();
        tooltip=List.of(focus,position((int)floor(s.x()),(int)floor(s.z())));
    }
    private void label(GuiGraphics g,Font f,Name n,ChartView v,int mx,int my){
        Component title=ChartFrame.shorten(f,n.symbol.label(),min(v.width()/3,112));
        int w=f.width(title)+4,h=f.lineHeight+2;
        for(int i=0;i<4;i++){
            int dx=n.half+2;
            int l=i==0?n.x+dx:i==1?n.x-dx-w:n.x-w/2;
            int t=i<2?n.y-h/2:i==2?n.y+dx:n.y-dx-h;
            if(l<v.left()+2||l+w>v.right()-2||t<v.top()+2||t+h>v.bottom()-2||!clear(l,t,l+w,t+h))continue;
            taken.add(new Box(l,t,l+w,t+h));
            g.fill(l,t,l+w,t+h,0xdce4d4ae);
            g.drawString(f,title,l+2,t+1,INK,false);
            if(tooltip.isEmpty()&&inside(mx,my,l,t,l+w,t+h))hover(n.symbol);
            return;
        }
    }
    private void north(GuiGraphics g,Font f,ChartView v){
        var north=text("north");
        int x=v.right()-11,y=v.top()+8,w=max(f.width(north),7);
        x=min(x,v.right()-5-w/2);
        int l=x-w/2-2,t=y-6,r=x+(w+1)/2+2,b=y+f.lineHeight+8;
        if(!clear(l,t,r,b))return;
        taken.add(new Box(l,t,r,b));
        g.fill(l,t,r,b,0xb9e0d0aa);
        g.fill(x,y-4,x+1,y+5,INK);
        for(int i=1;i<4;i++){
            g.fill(x-i,y+i-2,x+i+1,y+i-1,INK);
            g.fill(x,y+i-2,x+i,y+i-1,ROOF);
        }
        g.drawString(f,north,x-f.width(north)/2,y+6,INK,false);
    }
    /** Keep an actual on-map pixel fixed, including the last row and column.
     * Only the pennant moves. At this point the only obstacle is the player. */
    private static Flag placeFlag(ChartView v,double sx,double sy,Box player){
        boolean outside=!v.contains(sx,sy);
        if(outside){
            double cx=v.left()+v.width()*.5,cy=v.top()+v.height()*.5,dx=sx-cx,dy=sy-cy;
            double edge=max(abs(dx)/max(1,v.width()*.5-2),abs(dy)/max(1,v.height()*.5-2));
            sx=cx+dx/edge;sy=cy+dy/edge;
        }
        int ax=(int)floor(sx),ay=(int)floor(sy);
        int l=v.left()+2,r=v.right()-8,t=v.top()+9,b=v.bottom()-2;
        int x=max(l,min(r,ax)),y=max(t,min(b,ay));
        if(player==null||!player.touches(x-1,y-8,x+7,y+1))return new Flag(x,y,ax,ay,outside);
        int best=Integer.MAX_VALUE,bx=x,by=y;
        for(int side=0;side<4;side++){
            int u=switch(side){case 0->max(x+4,player.r+3);case 1->min(x-4,player.l-9);default->x;};
            int w=switch(side){case 2->min(y-4,player.t-3);case 3->max(y+4,player.b+10);default->y;};
            if(u<l||u>r||w<t||w>b)continue;
            int cost=(u-ax)*(u-ax)+(w-ay)*(w-ay);
            if(cost<best){best=cost;bx=u;by=w;}
        }
        return new Flag(bx,by,ax,ay,outside);
    }
    @SuppressWarnings("deprecation")
    private Flag flag(GuiGraphics g,Font f,ChartView v,double wx,double wz,double px,double pz,int mx,int my){
        var p=placeFlag(v,v.screenX(wx),v.screenY(wz),taken.isEmpty()?null:taken.get(0));
        int x=p.x,y=p.y;
        int dx=x-p.footX,dy=y-p.footY,n=max(abs(dx),abs(dy));
        if(n!=0){
            taken.add(new Box(min(x,p.footX),min(y,p.footY),max(x,p.footX)+1,max(y,p.footY)+1));
            g.drawManaged(()->{
                for(int i=0;i<n;i++){
                    int a=p.footX+round(dx*i/(float)n),b=p.footY+round(dy*i/(float)n);
                    g.fill(a,b,a+1,b+1,FLAG);
                }
            });
        }
        taken.add(new Box(x-1,y-8,x+7,y+1));
        g.fill(x-1,y-8,x+1,y+1,INK);g.fill(x,y-8,x+6,y-3,INK);
        g.fill(x,y-7,x+7,y-4,INK);g.fill(x,y-7,x+5,y-4,FLAG);
        g.fill(x+5,y-6,x+6,y-5,FLAG);g.fill(x-1,y-8,x,y-7,HIGH);
        boolean hot=inside(mx,my,x-2,y-9,x+8,y+2);
        var distance=text("distance",(int)round(hypot(wx-px,wz-pz)));
        if(p.outside){
            int w=f.width(distance)+4,h=f.lineHeight+2;
            int side=x>v.left()+v.width()/2?x-w-3:x+9;
            for(int i=0;i<3;i++){
                int l=max(v.left()+1,min(v.right()-w-1,side));
                int t=max(v.top()+1,min(v.bottom()-h-1,y+(i==0?-h/2:i==1?4:-h-10)));
                if(!clear(l,t,l+w,t+h))continue;
                taken.add(new Box(l,t,l+w,t+h));
                g.fill(l,t,l+w,t+h,0xeee4d4ae);g.drawString(f,distance,l+2,t+1,INK,false);
                hot|=inside(mx,my,l,t,l+w,t+h);
                break;
            }
        }
        if(hot&&tooltip.isEmpty()){
            focus=text("pin");
            tooltip=List.of(focus,position((int)floor(wx),(int)floor(wz)),distance,text("pinHint"));
        }
        return p;
    }
    private static void glyph(GuiGraphics g,Symbol s,int x,int y){
        switch(s.kind()){
            case NPC -> g.fill(x-1,y-1,x+2,y+2,PINE);
            case SHIP -> needle(g,x,y,s.yaw(),true);
            case PORT -> {
                g.fill(x-1,y-3,x+2,y,SEA);g.fill(x,y-2,x+1,y-1,HIGH);
                g.fill(x-2,y,x+3,y+1,SEA);g.fill(x,y+1,x+1,y+4,SEA);
                g.fill(x-2,y+2,x+3,y+3,SEA);
                g.fill(x-3,y+1,x-1,y+2,SEA);g.fill(x+2,y+1,x+4,y+2,SEA);
            }
            case CITY -> {
                g.fill(x-3,y-1,x+4,y+4,INK);g.fill(x-3,y-3,x-1,y+2,INK);
                g.fill(x+2,y-3,x+4,y+2,INK);g.fill(x,y-3,x+1,y,INK);
                g.fill(x-2,y,x+3,y+3,BRASS);g.fill(x,y+1,x+1,y+4,INK);
            }
            case CROSSING -> {
                g.fill(x-2,y-1,x+3,y,INK);g.fill(x,y-2,x+1,y+3,INK);g.fill(x,y-1,x+1,y,BRASS);
            }
            case LANDMARK -> {
                g.fill(x-1,y-1,x+2,y+2,INK);g.fill(x,y-2,x+1,y+3,INK);
                g.fill(x-2,y,x+3,y+1,INK);g.fill(x,y,x+1,y+1,HIGH);
            }
            case TOWN,VILLAGE -> {
                g.fill(x-2,y,x+3,y+3,INK);g.fill(x-1,y-1,x+2,y+2,s.kind()==Kind.TOWN?ROOF:HIGH);
                g.fill(x,y-2,x+1,y-1,INK);g.fill(x,y+1,x+1,y+3,INK);
            }
        }
    }
    /** MC yaw 0 faces +Z, positive yaw turns toward -X. */
    private static void needle(GuiGraphics g,int x,int y,double yaw,boolean ship){
        int n=ship?3:4;
        double rad=toRadians(yaw),sn=sin(rad),cs=cos(rad);
        for(int j=-n;j<=n;j++)for(int i=-n;i<=n;i++){
            double along=cs*j-sn*i,across=cs*i+sn*j;
            double span=ship?2.25-abs(along+.5)*.49:(4.4-along)*.46;
            if(along>n+.24||along<(ship?-3:-2.1-.47*abs(across))||abs(across)>span)continue;
            boolean rim=abs(across)>span-.94||along<(ship?-2:-1.15-.47*abs(across));
            g.fill(x+i,y+j,x+i+1,y+j+1,rim?INK:ship?SEA:across>0?BRASS:HIGH);
        }
    }
}
