package cn.crownatlas;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.BitSet;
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
    private record Hit(Box box,BlockPos point){}
    private final ArrayList<Hit> hits=new ArrayList<>();
    record Dock(PacketChart.Stop stop,int x,int y){}
    private final ArrayList<Dock> docks=new ArrayList<>(3);
    private int packetLegs;
    int packetLegs(){return packetLegs;}
    Dock dock(PacketChart.Stop stop,ChartView view){
        if(view.equals(painted))for(var mark:docks)if(mark.stop==stop)return mark;
        return null;
    }
    PacketChart.Stop packetAt(double x,double y,ChartView view){
        if(view.equals(painted))for(var p:docks)
            if(x>=p.x-4&&x<p.x+5&&y>=p.y-4&&y<p.y+5)return p.stop;
        return null;
    }
    private ChartView painted;
    private int crowns;
    private int royalLabels;
    private int realmLabels;
    int crownCount(){return crowns;}
    int crownLabels(){return royalLabels;}
    int realmLabels(){return realmLabels;}
    BlockPos destination(double mx,double my,ChartView view){
        if(!view.equals(painted))return null;
        for(var h:hits){
            var b=h.box();
            if(mx>=b.l&&mx<b.r&&my>=b.t&&my<b.b)return h.point();
        }
        return null;
    }
    private record Flag(int x,int y,int footX,int footY,boolean outside){}
    private final ArrayList<Box> taken=new ArrayList<>();
    private final ArrayList<Name> names=new ArrayList<>();
    private ChartView reserved;
    private final BitSet routes=new BitSet();
    private List<Component> tooltip=List.of();
    private Component focus;
    Component focus(){return focus;}
    List<Component> tooltip(){return tooltip;}
    private DawnBearing.Mark dawn;
    DawnBearing.Mark dawn(ChartView v){return v!=null&&v.equals(painted)?dawn:null;}
    private BattleInk.Mark battle;
    private boolean battleHover;
    BattleInk.Mark battle(ChartView v){return painted!=null&&painted.equals(v)?battle:null;}
    List<Component> hoveredBattle(ChartView v){return battle(v)!=null&&battleHover?tooltip:List.of();}
    private static Component position(int x,int z){return text("position",x,z);}
    private static boolean inside(int x,int y,int l,int t,int r,int b){return x>=l&&x<r&&y>=t&&y<b;}
    private boolean clear(int l,int t,int r,int b){
        for(var bound:taken)if(bound.touches(l,t,r,b))return false;
        return true;
    }
    private static int tier(Kind kind){
        return switch(kind){case CITY,PORT,LANDING,SHIP->0;case NPC,HOSTILE,STOP->2;default->1;};
    }

    @SuppressWarnings("deprecation")
    void paint(GuiGraphics g,Font font,Source source,ChartView v,double px,double pz,double yaw,int mx,int my,boolean routes,boolean water){
        names.clear();taken.clear();hits.clear();tooltip=List.of();focus=null;painted=v;crowns=royalLabels=realmLabels=0;
        docks.clear();packetLegs=0;
        if(water)g.drawManaged(()->ChartWater.draw(g,v));
        if(routes&&v.scale()>=64)g.drawManaged(()->southeast(g,v));
        if(routes)ChartRoutes.draw(g,v,source.roads());
        if(water)g.drawManaged(()->packetLegs=ChartWater.packetLines(g,v));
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
        var mark=pin!=null&&source.canPin(pin.getX(),pin.getZ())?
                flag(g,font,v,pin.getX()+.5,pin.getZ()+.5,px,pz,mx,my,source.trail()):null;
        north(g,font,v);
        var visible=source.symbols();
        battle=BattleInk.place(source.battle(),v,x,y,this::clear);
        battleHover=battle!=null&&battle.over(mx,my);
        if(battle!=null){
            taken.add(new Box(battle.left(),battle.top(),battle.right(),battle.bottom()));
            if(battleHover){tooltip=battle.tip();focus=tooltip.get(0);}
        }
        var aboard=v.contains(x,y)&&v.scale()<=4&&source.sailing()?overlap(source,visible,v,px,pz):null;
        g.drawManaged(()->{
            if(aboard!=null)gunwales(g,x,y,aboard.yaw());
            for(var town:RoadCharts.capitals())publicSite(g,v,town,true,mx,my);
            if(routes&&v.scale()<=32)for(var town:source.roads().stops())
                if(!source.known(town.x(),town.z()))publicSite(g,v,town,false,mx,my);
            for(int t=0;t<(v.scale()<=2?3:2);t++){
                for(int i=0;i<visible.size();i++){
                    var s=visible.get(i);
                    if(s==aboard||s.kind()==Kind.LANDING||t!=tier(s.kind())||water&&s.kind()==Kind.PORT)continue;
                    if(s.kind()==Kind.CITY&&RoadCharts.capital(RoadCharts.centre((int)floor(s.x()),(int)floor(s.z()))))continue;
                    double sx=v.screenX(s.x()),sy=v.screenY(s.z());
                    if(!v.contains(sx,sy))continue;
                    int ix=(int)floor(sx),iy=(int)floor(sy),half=3-t;
                    if(!source.known((int)floor(s.x()),(int)floor(s.z())))continue;
                    if(s.kind()==Kind.OFFICE||s.kind()==Kind.REEVE){
                        civic(g,v,s,ix,iy,mx,my);
                        continue;
                    }
                    if(!clear(ix-half,iy-half,ix+half+1,iy+half+1))continue;
                    taken.add(new Box(ix-half,iy-half,ix+half+1,iy+half+1));
                    glyph(g,s,ix,iy);
                    if(s.label()==null)continue;
                    if(tooltip.isEmpty()&&abs(mx-ix)<=half+1&&abs(my-iy)<=half+1)hover(s);
                    if(s.kind()!=Kind.NPC&&s.kind()!=Kind.HOSTILE&&s.kind()!=Kind.SHIP&&(t==0||v.scale()<=16))
                        names.add(new Name(ix,iy,half,s));
                }
            }
            if(routes)CoachGuide.draw(g,v,source,false);
            if(battle!=null)battle.draw(g);
            if(v.contains(x,y))needle(g,x,y,yaw,false);
            // Even if a shipmate and the pin occupy the very same block, only
            // this one point is drawn over the player's bearing.
            if(mark!=null)g.fill(mark.footX,mark.footY,mark.footX+1,mark.footY+1,FLAG);
        });
        for(var n:names)label(g,font,n,v,mx,my);
        // Country captions and all ordinary destinations get their first
        // choice of space. The passenger symbols never become pin targets.
        if(water||v.scale()<=16)g.drawManaged(()->{
            for(var stop:PacketChart.stops){
                if(!water&&!surveyed(stop,visible))continue;
                landing(g,v,stop,water);
            }
            // South Bay's passenger slip replaces the grey inner-lake dot.
            if(water)for(var port:ChartWater.ports)
                if(port.id()!=3)port(g,v,port,visible,mx,my);
        });
        if(!water)for(var d:docks){
            var p=d.stop;
            label(g,font,new Name(d.x,d.y,4,new Symbol(p.x+.5,p.z+.5,Kind.LANDING,p.title(),0)),v,mx,my);
        }
        var order=source.dawn();
        dawn=order==null?null:order.place(v,px,pz,false,this::clear);
        if(dawn!=null)dispatch(g,font,v);
        var landing=packetAt(mx,my,v);
        if(landing!=null){
            tooltip=PacketChart.tip(landing,source);
            focus=tooltip.get(0);
        }
        if(focus==null&&v.contains(mx,my)){
            int wx=(int)floor(v.worldX(mx)),wz=(int)floor(v.worldZ(my));
            focus=source.known(wx,wz)?position(wx,wz):!SurveySheet.inside(wx,wz)?
                    Component.translatable("journey.crownatlas.roads.edge"):text("unknown");
        }
    }
    // Give all normal labels and gestures first choice of space. The order
    // is not a pin target, even when it points into unsurveyed country.
    private void dispatch(GuiGraphics g,Font font,ChartView v){
        int x=dawn.x(),y=dawn.y();
        dawn.draw(g);
        taken.add(new Box(x-5,y-5,x+6,y+6));
        var title=DawnBearing.caption(dawn.metres());
        int w=font.width(title)+6,h=font.lineHeight+2;
        for(int d:new int[]{8,-w-8,-w/2})for(int e:new int[]{-h/2,8,-h-8}){
            int l=max(v.left()+1,min(v.right()-w-1,x+d)),t=y+e;
            if(l+w>=v.right()||t<=v.top()||t+h>=v.bottom()||!clear(l,t,l+w,t+h))continue;
            taken.add(new Box(l,t,l+w,t+h));
            g.fill(l,t,l+w,t+h,0xeb37291f);
            g.drawString(font,title,l+3,t+1,0xffffdc88,false);
            return;
        }
    }
    private static boolean surveyed(PacketChart.Stop stop,List<Symbol> visible){
        for(var s:visible)if(s.kind()==Kind.LANDING&&s.x()==stop.x+.5&&s.z()==stop.z+.5)return true;
        return false;
    }
    private static final int[] SIDE={1,-1,0,0,1,-1,1,-1},BANK={0,0,-1,1,1,1,-1,-1};
    private void landing(GuiGraphics g,ChartView v,PacketChart.Stop stop,boolean overview){
        int ax=(int)floor(v.screenX(stop.x+.5)),ay=(int)floor(v.screenY(stop.z+.5));
        if(!v.contains(ax,ay))return;
        // Keep the short, westbound first leg visible even at realm scale.
        int side=stop==PacketChart.Stop.BAY?1:-1;
        for(int r=overview?8:0;r<=28;r+=4)for(int i=0;i<(r==0?1:SIDE.length);i++){
            int dx=SIDE[i]*side,dy=BANK[i];
            int x=ax+r*dx,y=ay+r*dy;
            if(!v.contains(x-4,y-4)||!v.contains(x+4,y+4)||!clear(x-4,y-4,x+5,y+5))continue;
            for(int k=0;k<r-4;k++){
                int u=ax+dx*k,w=ay+dy*k;
                if(clear(u,w,u,w))g.fill(u,w,u+1,w+1,ROOF);
            }
            taken.add(new Box(x-4,y-4,x+5,y+5));
            docks.add(new Dock(stop,x,y));
            ChartWater.packet(g,x,y);
            return;
        }
    }
    // A berth and a crown may round to the same pixel. Offset the harbour
    // towards the sea and never take a capital's hit area or a label's space.
    private void port(GuiGraphics g,ChartView v,ChartWater.Port port,List<Symbol> seen,int mx,int my){
        int px=(int)floor(v.screenX(port.x()+.5)),py=(int)floor(v.screenY(port.z()+.5));
        if(!v.contains(px,py))return;
        for(int d=0;d<=(port.sea()?16:5);d++){
            int x=px+d*port.dx(),y=py+d*port.dz();
            if(!v.contains(x-3,y-3)||!v.contains(x+3,y+3)||!clear(x-3,y-3,x+4,y+4))continue;
            taken.add(new Box(x-3,y-3,x+4,y+4));
            ChartWater.harbour(g,x,y,port.sea());
            if(tooltip.isEmpty()&&abs(mx-x)<=3&&abs(my-y)<=3){
                tooltip=ChartWater.tip(port,seen);
                focus=tooltip.get(0);
            }
            return;
        }
    }
    // At the threshold both symbols can coincide with the player arrow.
    // Give the door and the resident separate labels. Only a building
    // label pins a location, always the actual threshold.
    private void civic(GuiGraphics g,ChartView v,Symbol s,int ix,int iy,int mx,int my){
        boolean door=s.kind()==Kind.OFFICE;
        int r=door?3:2;
        for(int trial=0;trial<5;trial++){
            int dx=trial==1?1:trial==2?-1:0,dy=trial==3?-1:trial==4?1:0;
            int x=ix+dx*11,y=iy+dy*11;
            if(!v.contains(x-r,y-r)||!v.contains(x+r,y+r)||!clear(x-r,y-r,x+r+1,y+r+1))continue;
            if(trial!=0)for(int k=0;k<11-r;k++){
                int u=ix+dx*k,w=iy+dy*k;
                if(clear(u,w,u,w))g.fill(u,w,u+1,w+1,ROOF);
            }
            var box=new Box(x-r,y-r,x+r+1,y+r+1);
            taken.add(box);
            if(door)hits.add(new Hit(box,BlockPos.containing(s.x(),0,s.z())));
            glyph(g,s,x,y);
            if(tooltip.isEmpty()&&inside(mx,my,box.l,box.t,box.r,box.b))hover(s);
            names.add(new Name(x,y,r,s));
            return;
        }
    }
    // Follow the surveyed bends even in the public overview. This mark is
    // purely ink. Only a crown, a purchased stop or visited land can be pinned.
    private static void southeast(GuiGraphics g,ChartView v){
        for(var road:RoadCharts.southeast()){
            var points=road.line();
            int x=(int)floor(v.screenX(points.get(0).x()+.5)),y=(int)floor(v.screenY(points.get(0).z()+.5));
            for(int i=1;i<points.size();i++){
                var p=points.get(i);
                int u=(int)floor(v.screenX(p.x()+.5)),w=(int)floor(v.screenY(p.z()+.5));
                int length=max(abs(u-x),abs(w-y));
                for(int k=0;k<length;k++){
                    int a=x+(u-x)*k/length,b=y+(w-y)*k/length;
                    if(!v.contains(a,b))continue;
                    g.fill(a+1,b+1,a+2,b+2,0xff906136);
                    g.fill(a,b,a+1,b+1,0xffffefbb);
                }
                x=u;y=w;
            }
        }
    }
    private void publicSite(GuiGraphics g,ChartView v,Routes.Town town,boolean royal,int mx,int my){
        int ix=(int)floor(v.screenX(town.x()+.5)),iy=(int)floor(v.screenY(town.z()+.5));
        if(!v.contains(ix,iy))return;
        int r=royal?5:3;
        int x=ix,y=iy;
        if(!clear(x-r,y-r,x+r+1,y+r+1)){
            if(!royal)return;
            // A crown, especially Redridge, may touch the player's arrow
            // at realm scale. Keep a leader to the actual city centre.
            int[] dx={0,-1,1,0,-1,1,-1,1},dz={-1,0,0,1,-1,-1,1,1};
            for(int i=0;i<dx.length;i++){
                int a=ix+dx[i]*14,b=iy+dz[i]*14;
                if(!v.contains(a-r,b-r)||!v.contains(a+r,b+r)||!clear(a-r,b-r,a+r+1,b+r+1))continue;
                for(int k=0;k<10;k++){
                    int u=ix+dx[i]*k,w=iy+dz[i]*k;
                    if(clear(u,w,u,w))g.fill(u,w,u+1,w+1,ROOF);
                }
                x=a;y=b;break;
            }
        }
        var symbol=new Symbol(town.x()+.5,town.z()+.5,royal?Kind.CAPITAL:Kind.GUIDE,text("site."+town.id()),0);
        var box=new Box(x-r,y-r,x+r+1,y+r+1);
        taken.add(box);
        hits.add(new Hit(box,new BlockPos(town.x(),0,town.z())));
        if(royal)crowns++;
        glyph(g,symbol,x,y);
        if(tooltip.isEmpty()&&inside(mx,my,box.l,box.t,box.r,box.b))hover(symbol);
        var name=new Name(x,y,r,symbol);
        // This seat is hemmed in by the road junction, river and bay. Fit
        // its caption before the coastal seats with open water behind them.
        if(royal&&town.id()==RealmAtlas.SAND.capital&&v.scale()>=64)names.add(0,name);
        else names.add(name);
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
    private static RealmAtlas realm(Symbol s){
        return RealmAtlas.of(RoadCharts.centre((int)floor(s.x()),(int)floor(s.z())));
    }
    private void hover(Symbol s){
        focus=s.label();
        var at=position((int)floor(s.x()),(int)floor(s.z()));
        if(s.kind()==Kind.CAPITAL||s.kind()==Kind.GUIDE){
            var type=Component.translatable("journey.crownatlas."+(s.kind()==Kind.CAPITAL?"royal.capital":"roads.paper"));
            var p=net.minecraft.client.Minecraft.getInstance().player;
            var range=Waystation.msg("royal.asCrow",(int)round(hypot(p.getX()-s.x(),p.getZ()-s.z())));
            var entry=type.copy().append("  ").append(focus);
            var r=realm(s);
            tooltip=r==null?List.of(entry,at,range):s.kind()==Kind.CAPITAL?
                    List.of(entry,Waystation.msg(r.key),at,range):
                    List.of(entry,Waystation.msg(r.key),Waystation.msg("roads.charted"),at,range);
        }else{
            var r=switch(s.kind()){
                case CITY,TOWN,VILLAGE,CROSSING->realm(s);
                default->null;
            };
            tooltip=r==null?List.of(focus,at):List.of(focus,Waystation.msg(r.key),at);
        }
    }
    private void reserve(ChartView v,double x,double z){
        int u=(int)floor(v.screenX(x)),j=(int)floor(v.screenY(z));
        if(v.contains(u,j))routes.set((j-v.top())*v.width()+u-v.left());
    }
    // Keep the same caption positions when folding the water layer. Cache
    // the public ink once per projection; no terrain or discovery reads.
    private boolean overRoute(ChartView v,int l,int t,int w,int h){
        if(!v.equals(reserved)){
            routes.clear();reserved=v;
            for(var river:ChartWater.rivers)for(var p:river)reserve(v,p.x()+.5,p.z()+.5);
            for(var port:ChartWater.ports)reserve(v,port.x()+.5,port.z()+.5);
            for(var leg:PacketChart.legs())for(var p:leg.track())reserve(v,p.x(),p.z());
            for(var road:RoadCharts.southeast())for(var p:road.line())reserve(v,p.x()+.5,p.z()+.5);
        }
        for(int y=t-2;y<t+h+2;y++){
            int a=(y-v.top())*v.width()+l-v.left()-2;
            int found=routes.nextSetBit(a);
            if(found>=a&&found<a+w+4)return true;
        }
        return false;
    }
    // Each capital's first choice faces the nearest open bank. These are
    // offsets from its rendered crown, never hard-coded screen coordinates.
    private record Bank(int side,int gap,int slide){}
    private static Bank firstBank(RealmAtlas realm,int scale,int width){
        return switch(realm){
            case RED->new Bank(1,13,3);
            case MAPLE->new Bank(1,13,-5);
            case GRAIN->new Bank(0,19,3);
            case IRON->new Bank(1,13,-9);
            case FIR->new Bank(3,12,-5);
            case FROST->new Bank(0,18,-6);
            case RIVER->new Bank(0,15,-9);
            case WHEAT->new Bank(1,25,-7);
            case COPPER->new Bank(0,18,16);
            // On compact maps the river, SAND and RIVER occupy both nearby
            // banks. Step past one caption towards the clear eastern margin.
            case BAY->scale>=288?new Bank(0,width+15,-2):new Bank(0,20,20);
            case SAND->new Bank(0,28,18);
        };
    }
    boolean marginFree(int l,int t,int w,int h){return clear(l,t,l+w,t+h);}
    private void label(GuiGraphics g,Font f,Name n,ChartView v,int mx,int my){
        Component title=ChartFrame.shorten(f,n.symbol.label(),min(v.width()/3,112));
        boolean royal=n.symbol.kind()==Kind.CAPITAL;
        var r=royal?realm(n.symbol):null;
        boolean east=r==RealmAtlas.WHEAT||r==RealmAtlas.COPPER;
        var country=r!=null&&v.scale()>=64&&(east||v.width()>=300&&v.height()>=145)?
                ChartFrame.shorten(f,Waystation.msg(r.key),min(112,max(50,v.width()/7))):null;
        int tw=f.width(title),cw=country==null?0:f.width(country);
        // Prefer a close caption. In the northern cluster, allow an offset
        // label with a fine leader. Fall back to just the seat if crowded.
        for(int attempt=country==null?0:-229;attempt<(royal?100:4);attempt++){
            boolean two=attempt<0;
            int trial=two?attempt+228:attempt;
            if(trial>=128)trial-=128;
            int w=max(tw,two?cw:0)+(royal?6:4),h=f.lineHeight+2+(two?f.lineHeight+1:0);
            int i=trial&3,band=trial>>2;
            int dx=n.half+3+(band==0?0:((band-1)/8)*9+3);
            int slide=band==0?0:(((band-1)%8)/2+1)*7*((band&1)==1?1:-1);
            if(r==RealmAtlas.MAPLE||r==RealmAtlas.IRON||r==RealmAtlas.FIR||r==RealmAtlas.WHEAT)i^=1;
            if(trial<0){
                var bank=firstBank(r,v.scale(),w);
                i=bank.side;dx=bank.gap;slide=bank.slide;band=1;
            }
            int l=i==0?n.x+dx:i==1?n.x-dx-w:n.x-w/2+slide;
            int t=i<2?n.y-h/2+slide:i==2?n.y+dx:n.y-dx-h;
            if(l<v.left()+2||l+w>v.right()-2||t<v.top()+2||t+h>v.bottom()-2||!clear(l,t,l+w,t+h))continue;
            if(attempt< -100&&overRoute(v,l,t,w,h))continue;
            if(band!=0){
                int ax=min(l+w-1,max(l,n.x)),ay=min(t+h-1,max(t,n.y));
                int vx=ax-n.x,vy=ay-n.y,steps=max(abs(vx),abs(vy));
                boolean path=true;
                for(int k=n.half+2;k<steps;k++){
                    int u=n.x+vx*k/steps,j=n.y+vy*k/steps;
                    if(!clear(u,j,u,j)){path=false;break;}
                }
                if(!path&&trial<84)continue;
                for(int k=n.half+2;k<steps;k++){
                    int u=n.x+vx*k/steps,j=n.y+vy*k/steps;
                    if(path||clear(u,j,u,j))g.fill(u,j,u+1,j+1,0xc4573c23);
                }
            }
            taken.add(new Box(l,t,l+w,t+h));
            if(royal||n.symbol.kind()==Kind.GUIDE||n.symbol.kind()==Kind.OFFICE)
                hits.add(new Hit(new Box(l,t,l+w,t+h),BlockPos.containing(n.symbol.x(),0,n.symbol.z())));
            g.fill(l,t,l+w,t+h,royal?0xfa58301d:0xdce4d4ae);
            if(royal){
                royalLabels++;
                if(r!=null)g.fill(l,t,l+2,t+h,0xff000000|r.colour);
                if(two){
                    realmLabels++;
                    g.drawString(f,country,l+4,t+f.lineHeight+2,0xffefd29b,false);
                }
            }
            g.drawString(f,title,l+(royal?4:2),t+1,royal?HIGH:INK,false);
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
    private Flag flag(GuiGraphics g,Font f,ChartView v,double wx,double wz,double px,double pz,int mx,int my,ChartTrail.Step leg){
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
        int direct=(int)round(hypot(wx-px,wz-pz));
        var distance=leg==null?text("distance",direct):Waystation.msg("royal.asCrow",direct);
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
            var at=position((int)floor(wx),(int)floor(wz));
            tooltip=leg==null?List.of(focus,at,distance,text("pinHint")):
                    List.of(focus,at,distance,itinerary(leg),text("pinHint"));
        }
        return p;
    }
    static void glyph(GuiGraphics g,Symbol s,int x,int y){
        switch(s.kind()){
            case CAPITAL -> crown(g,x,y);
            case GUIDE -> {
                g.fill(x-3,y-3,x+4,y+4,ROOF);g.fill(x-2,y-2,x+3,y+3,HIGH);
                g.fill(x-1,y-1,x+2,y+2,ROOF);
            }
            case NPC -> g.fill(x-1,y-1,x+2,y+2,PINE);
            case OFFICE -> {
                // Open ledger with a red seal.
                g.fill(x-3,y-3,x+4,y+3,INK);g.fill(x-1,y+3,x+2,y+4,INK);
                g.fill(x-2,y-2,x,y+2,HIGH);g.fill(x+1,y-2,x+3,y+2,BRASS);
                g.fill(x+1,y,x+3,y+2,FLAG);
            }
            case REEVE -> {
                g.fill(x-1,y-2,x+2,y+2,INK);g.fill(x-2,y,x+3,y+3,INK);
                g.fill(x,y-1,x+1,y,HIGH);g.fill(x-1,y+1,x+2,y+2,0xff65edd2);
            }
            case HOSTILE -> {
                g.fill(x-2,y-1,x+3,y+2,INK);g.fill(x-1,y-2,x+2,y+3,INK);
                g.fill(x-1,y-1,x+2,y+2,0xffed5947);
            }
            case STOP -> {
                g.fill(x-3,y-3,x+4,y+4,INK);g.fill(x-2,y-2,x+3,y+3,BRASS);
                g.fill(x-1,y-1,x+2,y+2,INK);g.fill(x,y,x+1,y+1,HIGH);
            }
            case SHIP -> needle(g,x,y,s.yaw(),true);
            case PORT,LANDING -> {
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
    static void crown(GuiGraphics g,int x,int y){
        g.fill(x-4,y-2,x+5,y+5,INK);
        g.fill(x-5,y-4,x-2,y+1,INK);g.fill(x+3,y-4,x+6,y+1,INK);
        g.fill(x-1,y-5,x+2,y,INK);g.fill(x-3,y,x+4,y+2,BRASS);
        g.fill(x-4,y-3,x-3,y+1,HIGH);g.fill(x+4,y-3,x+5,y+1,HIGH);
        g.fill(x,y-4,x+1,y+1,HIGH);
        g.fill(x-3,y+3,x+4,y+4,HIGH);g.fill(x,y,x+1,y+2,FLAG);
    }
    static void needle(GuiGraphics g,int x,int y,double yaw,boolean ship){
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
