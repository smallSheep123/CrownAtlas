package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import cn.crownatlas.PostDirections.Place;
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
        else if(id==107)guidance=msg(desk!=null&&desk.board.here()!=null?"coach.spindleWalk":"coach.spindleRoad");
        else if(id==115||id==123||id==134||id==135)guidance=msg("coach.marchChain");
        else if(id==0&&desk!=null&&desk.offer.to()>0){
            int via=desk.offer.to(),end=via==5?78:2;
            // The second driver quotes the gate crossing on arrival.
            guidance=via==3?msg("coach.eastChange"):msg("coach.via",fare(0,via)+fare(via,end),town(via),town(end));
        }else if(id==0)guidance=msg("roads.first");
        else if(id==1)guidance=msg("roads.transfer");
        else if(id==3)guidance=msg("coach.eastChange");
        else if(id==158)guidance=msg("coach.eastBack");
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
            var cargo=desk.offer.parcel();
            if(id==158&&cargo!=null&&cargo.ticket().kind()==MarchDelivery.Kind.CANVAS&&cargo.action().enabled()){
                for(var part:f.split(cargo.note(),width)){
                    if(y+f.lineHeight+1>bottom)break;
                    g.drawString(f,part,x,y+1,GREEN,false);
                    y+=f.lineHeight+1;
                }
            }
            if(y+10<=bottom){
                var tip=desk.onward!=null?desk.onward:desk.offer.sandFare()?msg("sand.fare"):
                        desk.offer.gateFare()?msg("coach.gateFare"):!lines.isEmpty()?msg("coach.locate"):
                        ChartClient.roads().bought(id)?msg("roads.pick"):msg("roads.learn");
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
            var name=coachName(route.to());
            line(g,f,gap<8?msg("roads.stand",name):msg("roads.station",d,name,gap),x,y+1,width,GREEN);
            y+=step;
        }
        if(y+10<=bottom)line(g,f,ChartClient.roads().bought(id)?msg("roads.pick"):msg("roads.atPost"),x,y+1,width,INK);
    }
    static final class Desk extends Screen {
        final Wayfarer actor;
        final Offer offer;
        final Board board;
        final Component transfer,onward;
        final Component budget,grain;
        final InnPanel locker;
        private Button ticket,chart,places,parcel,news,wool,baggage,lead,arrows;
        Button arrowButton(){return arrows;}
        private int arrowConfirm=-1;
        Button leadButton(){return lead;}
        Button baggageButton(){return baggage;}
        Button parcelButton(){return parcel;}
        Button newsButton(){return news;}
        Button woolButton(){return wool;}
        private int left,top,w,h,age;
        private boolean sent,browsing;
        private final java.util.EnumMap<Place,Button> nearby=new java.util.EnumMap<>(Place.class);
        Button places(){return places;}
        Button place(Place destination){return nearby.get(destination);}
        private Place[] suggestions(){
            // Both gates at Copperbell know the local felt maker.
            if(offer.from()==115)return new Place[]{Place.SEED};
            if(offer.from()==135)return new Place[]{Place.PAD};
            if(offer.to()>=0)return new Place[0];
            return switch(offer.from()){
                case 0->new Place[]{Place.STABLE,Place.POST,Place.SMITH,Place.ALLEY,Place.HOME};
                case 1->new Place[]{Place.SMITH,Place.STABLE};
                case 3->new Place[]{Place.ALLEY,Place.POST,Place.REEDINN};
                default->new Place[0];
            };
        }
        private void browse(boolean value){
            if(sent)return;
            browsing=value;
            clearWidgets();
            setFocused(null);
            init();
        }
        private void ask(Place place){
            if(sent||!browsing||!nearby.containsKey(place)||actor.isRemoved()||!actor.isAlive())return;
            ChartClient.ask(place);
            onClose();
        }
        private final class PlaceRow extends Button {
            final Place place;
            final ItemStack icon;
            final Component note;
            PlaceRow(int x,int y,int w,int h,Place target){
                super(x,y,w,h,msg("find."+target.key()),b->Desk.this.ask(target),DEFAULT_NARRATION);
                place=target;
                icon=new ItemStack(switch(place){
                    case STABLE->Items.SADDLE;
                    case POST,SEED->Items.WHEAT;
                    case PAD->Items.WHITE_WOOL;
                    case SMITH->Items.ANVIL;
                    case ALLEY->Items.LANTERN;
                    case HOME->Items.OAK_DOOR;
                    case GRAIN->Items.BREAD;
                    case INN,REEDINN->Items.CHEST;
                });
                note=msg("find."+place.key()+"Note");
                setTooltip(Tooltip.create(msg("find."+place.key()+"Way")));
            }
            @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt){
                int x=getX(),y=getY(),w=getWidth(),h=getHeight();
                boolean hot=isHoveredOrFocused()||ChartClient.asking()==place;
                g.fill(x,y,x+w,y+h,hot?0xff345747:0x22244f3e);
                g.fill(x,y,x+2,y+h,hot?0xffffd17b:0xff45755a);
                if(h>=16)g.renderItem(icon,x+5,y+(h-16)/2);
                int start=h>=16?26:6,divide=min(118,w/3);
                int baseline=y+(h-8)/2;
                line(g,Desk.this.font,getMessage(),x+start,baseline,divide-start-4,hot?0xffffe3a3:GREEN);
                line(g,Desk.this.font,note,x+divide,baseline,w-divide-4,hot?0xfff7eddb:INK);
            }
        }
        private final java.util.Map<Integer,Button> guides=new java.util.HashMap<>();
        Button guideRow(int to){return guides.get(to);}
        private void point(CoachMotion.Service route){
            if(sent||actor.isRemoved()||!actor.isAlive())return;
            if(route==board.here()){
                var p=minecraft.player;
                if(!CairnGuide.serves(route)||p==null||p.distanceToSqr(actor)>25||!p.hasLineOfSight(actor)||
                        !actor.identity().equals(Waystation.id(route.from(),route.to())))return;
                ChartClient.askWest(route);
            }else ChartClient.guide(route);
            onClose();
        }
        private final class StopRow extends Button {
            final CoachMotion.Service route;
            StopRow(int x,int y,int w,int h,CoachMotion.Service s,boolean here){
                super(x,y,w,h,stopName(s,here),b->Desk.this.point(s),DEFAULT_NARRATION);
                route=s;
                boolean outbound=here&&CairnGuide.serves(s);
                active=!here||outbound;
                setTooltip(Tooltip.create(outbound?msg("cairn.tip",ChartClient.Keys.MAP.getTranslatedKeyMessage()):
                        msg(here?"coach.here":ChartClient.guide()==s?"coach.remove":"coach.advice")));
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
            if(route.from()==107)return coachName(107);
            return msg("coach.uiStop",msg("roads."+RegionalRoads.direction(route.dir())));
        }
        private static Component stopName(CoachMotion.Service route,boolean here){
            var label=gate(route).copy().append("   ");
            if(here&&CairnGuide.serves(route))return label.append(msg(ChartClient.cairn()==null?"cairn.ask":"cairn.stop"));
            int gap=CoachGuide.distance(route);
            if(here||gap<7)return label.append(msg("roads.stand",coachName(route.to())));
            if(gateLine(route.from(),route.to())||sandLine(route.from(),route.to()))return label.append(msg("coach.routeTo",coachName(route.to())))
                    .append("   ").append(msg("coach.stopNumber",gap));
            return label.append(msg("coach.setRow",coachName(route.to()),fare(route.from(),route.to()),gap));
        }
        Desk(Wayfarer actor,Offer offer){
            this(actor,offer,Board.at(offer.from(),offer.to()));
        }
        private Desk(Wayfarer actor,Offer offer,Board board){
            super(board.here()==null?msg("roads.where",town(offer.from())):
                    offer.from()==107?coachName(107):
                    town(offer.from()).copy().append("   ").append(gate(board.here())));
            this.actor=actor;this.offer=offer;this.board=board;
            locker=new InnPanel(actor,offer.session(),this::rebuildWidgets);
            // The other gate can cost less by the time we get there.
            // Only our own ticket quotes an immediately payable fare.
            var next=board.advice();var total=board.onward();
            if(offer.from()==115&&offer.to()==107){
                int via=RallyRoad.fare();
                var seed=MarchDelivery.Kind.SEED;
                budget=offer.cash()<via?msg("rally.budget",via,via-offer.cash()):
                        msg("coach.via",via,town(123),town(134));
                grain=msg("rally.grain",seed.pay,seed.grams/1000);
            }else budget=grain=null;
            transfer=budget!=null?budget:next;
            onward=grain!=null?grain:total;
        }
        Button ride(){return ticket;}
        Button map(){return chart;}
        private void buy(boolean coach){
            if(sent)return;
            sent=true;
            Waystation.choose(offer,coach);onClose();
        }
        // Only the same-build integrated server understands the appended
        // request. Remote peers retain their existing five choices.
        private boolean localArrows(){
            return GoldArrows.serves(offer)&&minecraft.hasSingleplayerServer()&&
                    !minecraft.getSingleplayerServer().isPublished()&&minecraft.player!=null&&
                    GoldArrows.onFoot(minecraft.player);
        }
        private void bundle(Button b){
            if(sent||!b.active||!localArrows())return;
            if(arrowConfirm<0){
                b.setMessage(msg("goldArrows.confirm",GoldArrows.PRICE));
                arrowConfirm=age+6;
                b.active=false;
                return;
            }
            if(age<arrowConfirm)return;
            sent=true;
            Waystation.buyArrows(offer);
            onClose();
        }
        @Override protected void init(){
            w=min(386,width-10);h=min(212,height-10);left=(width-w)/2;top=(height-h)/2;
            guides.clear();nearby.clear();
            ticket=chart=places=parcel=news=wool=baggage=lead=arrows=null;
            arrowConfirm=-1;
            if(locker.page()!=null)return;
            var options=suggestions();
            if(browsing&&options.length>0){
                int gap=min(26,(h-79)/options.length);
                for(int i=0;i<options.length;i++){
                    var entry=options[i];
                    nearby.put(entry,addRenderableWidget(new PlaceRow(left+12,top+27+i*gap,w-24,gap-1,entry)));
                }
                places=addRenderableWidget(new TravellerClient.Reply(left+8,top+h-24,w/2-11,msg("find.back"),b->browse(false)));
                addRenderableWidget(new TravellerClient.Reply(left+w/2+3,top+h-24,w/2-11,EscortWire.msg("close"),b->onClose()));
                return;
            }
            var store=InnLocker.station(offer.from());
            if(store!=null){
                for(var route:board.rows())if(route.to()==store.to){
                    boolean here=route==board.here()&&store.actor.equals(actor.identity());
                    var label=msg(here?"inn.keep":"inn.find");
                    var note=here?msg("inn.stationHint"):msg("inn.way",coachName(store.to));
                    int room=min(w/3,max(60,font.width(label)+14));
                    int right=left+w-20-font.width(msg("roads.balance",offer.cash()));
                    baggage=addRenderableWidget(new TravellerClient.Reply(right-room,top+3,room,label,b->{
                        if(sent||actor.isRemoved()||!actor.isAlive())return;
                        if(here){b.active=false;locker.open();return;}
                        minecraft.player.displayClientMessage(note,false);
                        if(ChartClient.guide()!=route)ChartClient.guide(route);
                        onClose();
                    }));
                    baggage.active=!locker.waiting();
                    baggage.setTooltip(Tooltip.create(note));
                    break;
                }
            }
            int step=spacing(offer.from(),top+29,top+h-52);
            int row=stationY(offer.from(),top+29,step);
            for(var service:board.rows()){
                if(row+10>top+h-52)break;
                var button=new StopRow(left+13,row-1,w-26,step-1,service,service==board.here());
                guides.put(service.to(),addRenderableWidget(button));
                row+=step;
            }
            boolean bundles=options.length==0&&localArrows();
            int columns=2+(offer.to()>=0?1:0)+(options.length>0||offer.parcel()!=null||bundles?1:0);
            if(SandDispatch.serves(offer.from(),offer.to())){
                var ask=msg("sand.news.ask");
                int width=min(w/3,max(72,font.width(ask)+16));
                news=addRenderableWidget(new TravellerClient.Reply(left+w-width-11,top+h-45,width,ask,b->{
                    if(sent)return;
                    sent=true;
                    Waystation.ask(offer);onClose();
                }));
                if(offer.wool()>0){
                    var label=msg("sand.wagon.sell",offer.wool());
                    int span=min(w/2,max(82,font.width(label)+16));
                    wool=addRenderableWidget(new TravellerClient.Reply(news.getX()-span-4,top+h-45,span,label,b->{
                        if(sent)return;
                        sent=true;
                        Waystation.sellWool(offer);onClose();
                    }));
                    wool.setTooltip(Tooltip.create(label.copy().append("\n").append(msg("sand.supply.tip"))));
                }
            }
            if(offer.horse()!=CoachLead.Offer.NONE){
                int fare=CoachLead.total(offer.fare(),true);
                var label=msg("coach.withHorse",fare);
                int span=min(w/2,max(92,font.width(label)+14));
                lead=addRenderableWidget(new TravellerClient.Reply(left+w-span-11,top+h-45,span,label,b->{
                    if(sent)return;
                    sent=true;
                    Waystation.withHorse(offer);onClose();
                }));
                lead.active=!offer.busy()&&offer.cash()>=fare&&offer.horse()==CoachLead.Offer.READY;
                var terms=msg("coach.horseTerms",CoachLead.EXTRA);
                if(!lead.active)terms=msg(offer.busy()?"coach.busy":offer.cash()<fare?"coach.funds":
                        "coach.horseHint").copy().append("\n").append(terms);
                lead.setTooltip(Tooltip.create(terms));
            }
            int y=top+h-24,unit=(w-14)/columns;
            chart=addRenderableWidget(new TravellerClient.Reply(left+8,y,unit-3,msg(offer.owned()?"roads.owned":
                    offer.cash()<RoadCharts.PRICE?"roads.broke":"roads.map"),b->buy(false)));
            chart.active=!offer.owned()&&offer.cash()>=RoadCharts.PRICE;
            chart.setTooltip(Tooltip.create(msg("coach.availableHint")));
            if(offer.to()>=0){
                var label=msg("coach.board",coachName(offer.to()),offer.fare());
                ticket=addRenderableWidget(new TravellerClient.Reply(left+8+unit,y,unit-3,label,b->buy(true)));
                ticket.active=!offer.busy()&&offer.cash()>=offer.fare();
                var terms=msg(offer.busy()?"coach.busy":offer.cash()<offer.fare()?"coach.funds":"coach.terms");
                if(onward!=null)terms=onward.copy().append("\n").append(terms);
                ticket.setTooltip(Tooltip.create(offer.sandFare()?msg("sand.fare").copy().append("\n").append(terms):
                        offer.gateFare()?msg("coach.gateFare").copy().append("\n").append(terms):terms));
            }
            int extra=left+8+unit*(columns-2);
            if(offer.parcel()!=null){
                var parcelOffer=offer.parcel();
                parcel=addRenderableWidget(new TravellerClient.Reply(extra,y,unit-3,parcelOffer.button(),b->{
                    if(sent)return;
                    sent=true;
                    MarchWire.choose(parcelOffer);onClose();
                }));
                parcel.active=parcelOffer.action().enabled();
                parcel.setTooltip(Tooltip.create(parcelOffer.note()));
            }else if(options.length>0){
                places=addRenderableWidget(new TravellerClient.Reply(extra,y,unit-3,msg("find.ask"),b->browse(true)));
                if(grain!=null)places.setTooltip(Tooltip.create(budget.copy().append("\n").append(grain)));
            }else if(bundles){
                arrows=addRenderableWidget(new TravellerClient.Reply(extra,y,unit-3,
                        msg("goldArrows.ask",GoldArrows.COUNT),this::bundle));
                arrows.active=!offer.busy()&&offer.cash()>=GoldArrows.PRICE;
                var terms=msg("goldArrows.tip",GoldArrows.COUNT,GoldArrows.PRICE);
                if(!arrows.active)terms=msg(offer.busy()?"coach.busy":"sand.low").copy().append("\n").append(terms);
                arrows.setTooltip(Tooltip.create(terms));
            }
            addRenderableWidget(new TravellerClient.Reply(left+w-6-unit,y,unit-3,EscortWire.msg("close"),b->onClose()));
        }
        @Override public boolean mouseClicked(double mx,double my,int button){
            return locker.click(width,height,mx,my,button)||locker.waiting()||super.mouseClicked(mx,my,button);
        }
        @Override public boolean keyPressed(int key,int scan,int mods){
            if(locker.page()!=null&&key==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE){
                locker.back();return true;
            }
            return super.keyPressed(key,scan,mods);
        }
        @Override public void tick(){
            locker.tick(minecraft);
            var p=minecraft.player;
            if(p==null||!actor.isAlive()||actor.level()!=p.level()||actor.isRemoved()||!p.isAlive()||
                    p.distanceToSqr(actor)>25||++age>840){onClose();return;}
            if(arrows!=null&&arrowConfirm>=0)arrows.active=age>=arrowConfirm&&localArrows();
        }
        @Override public void removed(){
            if(!sent&&minecraft.getConnection()!=null)Travellers.close(actor,offer.session());
        }
        @Override public boolean isPauseScreen(){return false;}
        @Override public void render(GuiGraphics g,int mx,int my,float dt){
            renderBackground(g);
            if(locker.page()!=null){
                locker.render(g,font,width,height,mx,my);
                return;
            }
            g.fill(left-1,top-1,left+w+1,top+h+1,0xff22180f);
            g.fill(left,top,left+w,top+h,0xffbd995f);
            g.fill(left+2,top+2,left+w-2,top+h-2,0xff342519);
            g.fill(left+4,top+22,left+w-4,top+h-28,0xffead5a7);
            var balance=msg("roads.balance",offer.cash());
            int right=left+w-11-font.width(balance);
            int edge=baggage==null?right:baggage.getX();
            line(g,font,browsing?msg("find.title"):getTitle(),left+11,top+8,edge-left-16,GOLD);
            g.drawString(font,balance,right,top+8,GOLD,false);
            if(!browsing)directions(g,font,offer.from(),left+13,top+29,w-26,top+h-52,this);
            var detail=browsing?msg("find.hint"):offer.to()<0?msg("roads.learn"):offer.busy()?msg("coach.busy"):
                    offer.cash()<offer.fare()?msg("coach.funds"):msg("coach.destination",coachName(offer.to())).copy().append("    ")
                            .append(msg("coach.section",CoachMotion.metres(offer.from(),offer.to()),offer.fare()));
            g.fill(left+13,top+h-48,left+w-13,top+h-47,0x624f3519);
            int used=(news==null?0:news.getWidth()+4)+(wool==null?0:wool.getWidth()+4)+(lead==null?0:lead.getWidth()+4);
            if(lead!=null&&offer.horse()==CoachLead.Offer.PARK&&!offer.busy())detail=msg("coach.horseHint");
            if(arrows!=null&&arrowConfirm>=0)detail=msg("goldArrows.tip",GoldArrows.COUNT,GoldArrows.PRICE);
            line(g,font,detail,left+13,top+h-42,w-26-used,GREEN);
            super.render(g,mx,my,dt);
        }
    }
    @SubscribeEvent public static void rideHud(RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();
        if(mc.screen!=null||mc.player==null||mc.options.hideGui||mc.options.renderDebug||
                !(mc.player.getVehicle() instanceof CoachEntity coach)||!RoadCharts.valid(coach.to()))return;
        var g=e.getGuiGraphics();var f=mc.font;
        var travel=coach.waiting()?msg("coach.load"):msg("coach.ride",coachName(coach.to()),coach.remaining());
        var control=msg("coach.getOff",mc.options.keyShift.getTranslatedKeyMessage());
        int w=min(g.guiWidth()/2,max(f.width(travel),f.width(control))+12);
        g.fill(6,6,6+w,33,0xd51d1a16);g.fill(6,6,8,33,0xffc8974a);
        line(g,f,travel,12,10,w-10,GOLD);line(g,f,control,12,21,w-10,0xffeaddc2);
    }
}
