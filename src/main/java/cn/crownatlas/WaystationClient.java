package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.Waystation.*;
import static java.lang.Math.*;

@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class WaystationClient {
    private WaystationClient(){}
    private static final int GOLD=0xfff2d299,INK=0xff493422,GREEN=0xff255447;
    static void open(Offer a){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||!(mc.level.getEntity(a.actor()) instanceof Wayfarer w)||
                !w.getUUID().equals(a.npc()))return;
        if(mc.screen!=null){Travellers.close(w,a.session());return;}
        mc.setScreen(new Desk(w,a));
    }
    private static void line(GuiGraphics g,Font f,Component text,int x,int y,int room,int color){
        g.drawString(f,ChartFrame.shorten(f,text,room),x,y,color,false);
    }
    static void directions(GuiGraphics g,Font f,int id,int x,int top,int width,int bottom){
        directions(g,f,id,x,top,width,bottom,null);
    }
    private static int spacing(int id,int top,int bottom){
        return max(11,min(20,(bottom-top)/(6+CoachMotion.services(id).size())));
    }
    private static int stationY(int id,int top,int step){
        int exits=0;
        for(int i=0;i<4;i++)if(RegionalRoads.at(id,i)!=null)exits++;
        return top+step*(1+max(1,exits));
    }
    private static void directions(GuiGraphics g,Font f,int id,int x,int top,int width,int bottom,Desk desk){
        var course=RegionalRoads.city(id);
        var lines=CoachMotion.services(id);
        int step=spacing(id,top,bottom);
        int y=top;
        Component guidance;
        if(desk!=null&&desk.transfer!=null)guidance=desk.transfer;
        else if(id==0&&desk!=null&&desk.offer.to()>0){
            int via=desk.offer.to(),end=via==5?78:2;
            guidance=msg("coach.via",fare(0,via)+fare(via,end),town(via),town(end));
        }else if(id==0)guidance=msg("roads.first");
        else if(id==1)guidance=msg("roads.transfer");
        else if(id==5)guidance=msg("roads.westRoad",town(5),town(78));
        else if(course!=null&&course.city()!=id)
            guidance=msg("roads.nearest",msg("roads."+RegionalRoads.direction(course.dir())),town(course.city()),course.metres());
        else guidance=msg("roads.where",town(id));
        line(g,f,guidance,x,y,width,GREEN);
        y+=step;
        g.fill(x,y-3,x+width,y-2,0x624f3519);
        int count=0;
        for(int i:new int[]{Routes.N,Routes.E,Routes.S,Routes.W}){
            var exit=RegionalRoads.at(id,i);
            if(exit==null)continue;
            var compass=msg("roads."+RegionalRoads.direction(i));
            var distance=msg("roads.center",exit.metres());
            if(f.width(distance)>width/3)distance=msg("roads.metres",exit.metres());
            var name=town(exit.to());
            var kind=msg("roads."+switch(exit.type()){
                case Routes.KING->"king";case Routes.CART->"cart";case Routes.PASS->"pass";
                case Routes.BOARD->"boardwalk";default->"hunt";
            });
            int margin=min(65,width/4),right=x+width-f.width(distance)-3;
            if((count++&1)==0)g.fill(x,y-1,x+width,y+step-2,0x13513312);
            line(g,f,compass,x+3,y+1,margin-4,GREEN);
            line(g,f,name,x+margin,y+1,width/2-margin-4,INK);
            line(g,f,kind,x+width/2,y+1,right-x-width/2-3,INK);
            g.drawString(f,distance,right,y+1,INK,false);
            y+=step;
        }
        if(count==0){line(g,f,msg("roads.noRoad"),x,y,width,INK);y+=step;}
        if(desk!=null){
            y+=step*lines.size();
            if(y+10<=bottom){
                var tip=!lines.isEmpty()?msg("coach.locate"):ChartClient.roads().bought(id)?msg("roads.pick"):msg("roads.learn");
                line(g,f,tip,x,y+1,width,INK);
            }
            return;
        }
        var player=Minecraft.getInstance().player;
        for(var route:lines){
            if(player==null||y+10>bottom)break;
            var s=route.stop();
            var d=msg("roads."+RegionalRoads.direction(route.dir()));
            int gap=(int)round(hypot(player.getX()-s.x(),player.getZ()-s.z()));
            var name=town(route.to());
            line(g,f,gap<8?msg("roads.stand",name):msg("roads.station",d,name,gap),x,y+1,width,GREEN);
            y+=step;
        }
        if(y+10<=bottom)line(g,f,ChartClient.roads().bought(id)?msg("roads.pick"):msg("roads.atPost"),x,y+1,width,INK);
    }
    static final class Desk extends Screen {
        final Wayfarer actor;
        final Offer offer;
        final Board board;
        final Component transfer;
        private Button ticket,chart;
        private int left,top,w,h,age;
        private boolean sent;
        private final java.util.Map<Integer,Button> guides=new java.util.HashMap<>();
        Button guideRow(int to){return guides.get(to);}
        private void point(CoachMotion.Service route){
            if(sent||route==board.here()||actor.isRemoved()||!actor.isAlive())return;
            ChartClient.guide(route);
            onClose();
        }
        private final class StopRow extends Button {
            final CoachMotion.Service route;
            StopRow(int x,int y,int w,int h,CoachMotion.Service s,boolean here){
                super(x,y,w,h,stopName(s,here),b->Desk.this.point(s),DEFAULT_NARRATION);
                route=s;
                active=!here;
                setTooltip(Tooltip.create(msg(here?"coach.here":ChartClient.guide()==s?"coach.remove":"coach.advice")));
            }
            @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt){
                int x=getX(),y=getY(),w=getWidth(),h=getHeight();
                boolean hot=isHoveredOrFocused()||ChartClient.guide()==route;
                g.fill(x,y,x+w,y+h,hot?0xff345747:0x2e244f3e);
                g.fill(x,y,x+2,y+h,hot?0xffffd17b:0xff45755a);
                CoachGuide.carriage(g,x+11,y+h/2,false);
                line(g,Desk.this.font,getMessage(),x+21,y+(h-8)/2,w-25,hot?0xffffe3a3:GREEN);
            }
        }
        private static Component gate(CoachMotion.Service route){
            return msg("coach.uiStop",msg("roads."+RegionalRoads.direction(route.dir())));
        }
        private static Component stopName(CoachMotion.Service route,boolean here){
            var label=gate(route).copy().append("   ");
            int gap=CoachGuide.distance(route);
            return label.append(here||gap<7?msg("roads.stand",town(route.to())):
                    msg("coach.setRow",town(route.to()),fare(route.from(),route.to()),gap));
        }
        Desk(Wayfarer actor,Offer offer){
            this(actor,offer,Board.at(offer.from(),offer.to()));
        }
        private Desk(Wayfarer actor,Offer offer,Board board){
            super(board.here()==null?msg("roads.where",town(offer.from())):
                    town(offer.from()).copy().append("   ").append(gate(board.here())));
            this.actor=actor;this.offer=offer;this.board=board;this.transfer=board.advice();
        }
        Button ride(){return ticket;}
        Button map(){return chart;}
        private void buy(boolean coach){
            if(sent)return;
            sent=true;
            Waystation.choose(offer,coach);onClose();
        }
        @Override protected void init(){
            w=min(386,width-10);h=min(212,height-10);left=(width-w)/2;top=(height-h)/2;
            guides.clear();
            int step=spacing(offer.from(),top+29,top+h-52);
            int row=stationY(offer.from(),top+29,step);
            for(var service:board.rows()){
                if(row+10>top+h-52)break;
                var button=new StopRow(left+13,row-1,w-26,step-1,service,service==board.here());
                guides.put(service.to(),addRenderableWidget(button));
                row+=step;
            }
            int y=top+h-24,unit=(w-14)/(offer.to()<0?2:3);
            chart=addRenderableWidget(new TravellerClient.Reply(left+8,y,unit-3,msg(offer.owned()?"roads.owned":
                    offer.cash()<RoadCharts.PRICE?"roads.broke":"roads.map"),b->buy(false)));
            chart.active=!offer.owned()&&offer.cash()>=RoadCharts.PRICE;
            chart.setTooltip(Tooltip.create(msg("coach.availableHint")));
            if(offer.to()>=0){
                var label=msg("coach.board",town(offer.to()),offer.fare());
                ticket=addRenderableWidget(new TravellerClient.Reply(left+8+unit,y,unit-3,label,b->buy(true)));
                ticket.active=!offer.busy()&&offer.cash()>=offer.fare();
                ticket.setTooltip(Tooltip.create(msg(offer.busy()?"coach.busy":offer.cash()<offer.fare()?"coach.funds":"coach.terms")));
            }
            addRenderableWidget(new TravellerClient.Reply(left+w-6-unit,y,unit-3,EscortWire.msg("close"),b->onClose()));
        }
        @Override public void tick(){
            var p=minecraft.player;
            if(p==null||!actor.isAlive()||actor.level()!=p.level()||actor.isRemoved()||!p.isAlive()||
                    p.distanceToSqr(actor)>25||++age>840)onClose();
        }
        @Override public void removed(){
            if(!sent&&minecraft.getConnection()!=null)Travellers.close(actor,offer.session());
        }
        @Override public boolean isPauseScreen(){return false;}
        @Override public void render(GuiGraphics g,int mx,int my,float dt){
            renderBackground(g);
            g.fill(left-1,top-1,left+w+1,top+h+1,0xff22180f);
            g.fill(left,top,left+w,top+h,0xffbd995f);
            g.fill(left+2,top+2,left+w-2,top+h-2,0xff342519);
            g.fill(left+4,top+22,left+w-4,top+h-28,0xffead5a7);
            var balance=msg("roads.balance",offer.cash());
            int right=left+w-11-font.width(balance);
            line(g,font,getTitle(),left+11,top+8,right-left-16,GOLD);
            g.drawString(font,balance,right,top+8,GOLD,false);
            directions(g,font,offer.from(),left+13,top+29,w-26,top+h-52,this);
            var detail=offer.to()<0?msg("roads.learn"):offer.busy()?msg("coach.busy"):
                    offer.cash()<offer.fare()?msg("coach.funds"):msg("coach.destination",town(offer.to())).copy().append("    ")
                            .append(msg("coach.section",CoachMotion.metres(offer.from(),offer.to()),offer.fare()));
            g.fill(left+13,top+h-48,left+w-13,top+h-47,0x624f3519);
            line(g,font,detail,left+13,top+h-42,w-26,GREEN);
            super.render(g,mx,my,dt);
        }
    }
    @SubscribeEvent public static void rideHud(RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();
        if(mc.screen!=null||mc.player==null||mc.options.hideGui||mc.options.renderDebug||
                !(mc.player.getVehicle() instanceof CoachEntity coach)||!RoadCharts.valid(coach.to()))return;
        var g=e.getGuiGraphics();var f=mc.font;
        var travel=coach.waiting()?msg("coach.load"):msg("coach.ride",town(coach.to()),coach.remaining());
        var control=msg("coach.getOff",mc.options.keyShift.getTranslatedKeyMessage());
        int w=min(g.guiWidth()/2,max(f.width(travel),f.width(control))+12);
        g.fill(6,6,6+w,33,0xd51d1a16);g.fill(6,6,8,33,0xffc8974a);
        line(g,f,travel,12,10,w-10,GOLD);line(g,f,control,12,21,w-10,0xffeaddc2);
    }
}
