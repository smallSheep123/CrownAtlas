package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class TravellerClient {
    private TravellerClient(){}
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event){
        event.registerEntityRenderer(Travellers.ACTOR.get(),WayfarerRenderer::new);
        event.registerEntityRenderer(Travellers.PACK.get(),PackMuleRenderer::new);
        event.registerEntityRenderer(StoneFerry.TYPE.get(),ctx -> new net.minecraft.client.renderer.entity.BoatRenderer(ctx,false));
        event.registerEntityRenderer(Voyages.SHIP.get(),WindshipRenderer::new);
        event.registerEntityRenderer(Voyages.MARK.get(),MooringTargetRenderer::new);
        event.registerEntityRenderer(EscortBoat.TYPE.get(),EscortBoatRenderer::new);
    }
    static void hunter(GreyHunter.Reply reply){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||!(mc.level.getEntity(reply.id()) instanceof Wayfarer actor)||
                !actor.getUUID().equals(reply.npc())||!GreyHunter.ID.equals(actor.identity()))return;
        if(mc.screen!=null){Travellers.close(actor,reply.session());return;}
        var dialogue=new Conversation(actor,reply.session(),null,null,null);
        dialogue.saying=reply.line();
        mc.setScreen(dialogue);
    }
    static void open(Travellers.Hello hello){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||!(mc.level.getEntity(hello.id()) instanceof Wayfarer actor)||
                !actor.getUUID().equals(hello.uuid()))return;
        if(mc.screen==null){
            var conversation=new Conversation(actor,hello.session(),hello.offer(),hello.pack(),hello.ration(),null,hello.parcel());
            if(GreenReeve.ID.equals(actor.identity()))conversation.news=hello.news();
            mc.setScreen(conversation);
        }
        else Travellers.close(actor,hello.session());
    }
    static void bridge(BridgeWire.Offer offer){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||!(mc.level.getEntity(offer.actor()) instanceof Wayfarer actor)||
                !actor.getUUID().equals(offer.id())||!BridgeParty.is(actor.identity()))return;
        if(mc.screen==null)mc.setScreen(new Conversation(actor,offer.session(),null,null,null,offer,null));
        else Travellers.close(actor,offer.session());
    }

    static Component text(String key){return Component.translatable("journey.crownatlas."+key);}

    static void inn(InnWire.View view){
        var screen=Minecraft.getInstance().screen;
        if(screen instanceof Conversation ui)ui.locker.receive(view);
        else if(screen instanceof WaystationClient.Desk desk)desk.locker.receive(view);
    }
    static void bounty(GreenBountyDesk.Page page){
        if(Minecraft.getInstance().screen instanceof Conversation ui)ui.receiveBounty(page);
    }
    static void grain(GrainDesk.Page page){
        if(Minecraft.getInstance().screen instanceof Conversation ui)ui.receiveOrder(page);
    }

    @Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
    public static final class DialogueNames {
        private DialogueNames(){}
        // The local listener moves with the hull immediately. The remote
        // actor is interpolated a few ticks behind. Aim at the two positions
        // actually on screen, without sending a rotation or moving either.
        @SubscribeEvent(priority=EventPriority.HIGH)
        public static void face(TickEvent.ClientTickEvent event){
            if(event.phase!=TickEvent.Phase.END)return;
            var mc=Minecraft.getInstance();
            if(!(mc.screen instanceof Conversation ui)||mc.player==null)return;
            Wayfarer actor=ui.actor;
            if(actor.activity()!=Wayfarer.Activity.TALK||!actor.identity().startsWith("deck/"))return;
            double dx=actor.getX()-mc.player.getX(),dz=mc.player.getZ()-actor.getZ();
            if(dx*dx+dz*dz<.04)return;
            float yaw=(float)Math.toDegrees(Math.atan2(dx,dz));
            actor.yBodyRot=Mth.approachDegrees(actor.yBodyRotO,yaw,15);
            actor.setYHeadRot(Mth.approachDegrees(actor.yHeadRotO,yaw,25));
        }
        // The portrait and the background draw the same live entity. Suppress
        // its two labels only while the title of this conversation is visible.
        @SubscribeEvent public static void name(RenderNameTagEvent event){
            var mc=Minecraft.getInstance();
            if(mc.screen instanceof Conversation ui&&ui.actor==event.getEntity()&&ui.actor.level()==mc.level||
                    mc.screen instanceof EscortClient.Panel job&&job.actor==event.getEntity()||
                    mc.screen instanceof BirchWorksClient shop&&shop.talkingTo(event.getEntity()))
                event.setResult(Event.Result.DENY);
        }
    }

    static boolean forWorks(Wayfarer w,int session){
        if(!(Minecraft.getInstance().screen instanceof Conversation c)||c.actor!=w||
                c.session!=session||c.askedWorks<=0||!HouseholdPlan.SMITH.equals(w.identity()))return false;
        c.toWorks=true;
        return true;
    }

    static final class Conversation extends Screen {
        private final Wayfarer actor;
        boolean talkingTo(Wayfarer speaker){return actor==speaker;}
        private String saying="greet";
        private int x,y,w,h,portrait,age;
        private String asked;
        private boolean answered,smallTalk,reflow;
        private int optionTop,scroll,overflow;
        private final int session;
        private final WhiteSailRelay.Offer offer;
        private final Component note,opening;
        private final PackWork.Offer escort;
        private final Rations.Offer ration;
        private final MarchWire.Offer parcel;
        private Button handover;
        Button parcelButton(){return handover;}
        private final BridgeWire.Offer bridge;
        private ReeveReport news;
        private int leaf;
        private Button grain,ledger,back,work,sign,claim,post,deliver;
        private Button bounty,accept,pay;
        private GreenBountyDesk.Page commission;
        Button reeveBounty(){return bounty;}
        Button reeveAccept(){return accept;}
        Button reevePay(){return pay;}
        GreenBounty.Status reeveBountyStatus(){return commission==null?null:commission.status();}
        private GrainDesk.Page order;
        private int orderRequest,orderWait;
        private boolean confirmQuit;
        Button reeveWork(){return work;}
        Button reeveSign(){return sign;}
        Button reeveClaim(){return claim;}
        Button reevePost(){return post;}
        Button reeveDeliver(){return deliver;}
        GrainOrders.Stage reeveOrderStage(){return order==null?null:order.view().stage();}
        Button reeveGrain(){return grain;}
        Button reeveLedger(){return ledger;}
        Button reeveBack(){return back;}
        int reevePage(){return leaf;}
        private void leaf(int page){
            leaf=page;
            confirmQuit=false;order=null;commission=null;orderWait=0;
            asked=switch(page){
                case 1->"reeve.question";
                case 2->"reeve.browse";
                case 3->"reeve.work";
                case 4->"front.post.show";
                case 5->"bounty.ask";
                default->null;
            };
            scroll=0;
            if(page==5&&news.today()>0)requestBounty(GreenBountyDesk.Act.ASK);
            else if(page==3&&news.today()>0)requestOrder(null);
            else rebuildWidgets();
        }
        private void requestBounty(GreenBountyDesk.Act act){
            if(orderWait>0)return;
            GreenBountyDesk.ask(actor,session,++orderRequest,commission,act);
            orderWait=100;
            commission=null;scroll=0;
            rebuildWidgets();
        }
        private void receiveBounty(GreenBountyDesk.Page page){
            if(leaf!=5||news==null||orderWait==0||page.request()!=orderRequest||page.session()!=session||
                    page.actor()!=actor.getId()||!actor.getUUID().equals(page.id()))return;
            orderWait=0;commission=page;scroll=0;
            rebuildWidgets();
        }
        private void requestOrder(GrainOrders.Act action){
            if(orderWait>0)return;
            GrainDesk.ask(actor,session,++orderRequest,order,action);
            orderWait=100;
            order=null;confirmQuit=false;
            scroll=0;
            rebuildWidgets();
        }
        private void receiveOrder(GrainDesk.Page page){
            if(leaf!=3||news==null||orderWait==0||page.request()!=orderRequest||page.session()!=session||
                    page.actor()!=actor.getId()||!actor.getUUID().equals(page.id()))return;
            orderWait=0;
            news=page.news();
            order=page;
            scroll=0;
            rebuildWidgets();
        }
        private void confirmExit(boolean show){
            confirmQuit=show;scroll=0;
            rebuildWidgets();
        }
        private Component terms(){
            if(order==null)return text("order.reading");
            if(confirmQuit)return text("order.confirm");
            if(order.reply()==GrainDesk.Reply.CLOSED)return text("reeve.closed");
            if(order.reply()==GrainDesk.Reply.CANCELLED)return text("order.cancelled");
            var v=order.view();
            var line=switch(v.stage()){
                case OPEN->text("order."+order.demand().name().toLowerCase(java.util.Locale.ROOT)).copy()
                        .append(" ").append(Waystation.msg("order.offer",v.bonus()))
                        .append("\n").append(text("order.terms"));
                case ACTIVE->text(order.reply()==GrainDesk.Reply.SIGNED?"order.signed":"order.active").copy()
                        .append("\n").append(Waystation.msg("order.progress",v.done(),v.bonus()));
                case READY->order.reply()==GrainDesk.Reply.FULL?text("order.paidFull"):Waystation.msg("order.ready",v.bonus());
                case PAID->order.reply()==GrainDesk.Reply.PAID?Waystation.msg("order.paid",v.bonus()):text("order.later");
            };
            return order.reply()==GrainDesk.Reply.STALE?text("order.stale").copy().append("\n").append(line):line;
        }
        private void bearing(PostDirections.Place place){
            ChartClient.ask(place);
            onClose();
        }
        private void reeveOptions(int a,int bottom,int available){
            grain=ledger=back=work=sign=claim=post=deliver=null;
            bounty=accept=pay=null;
            int step=smallPack?19:21;
            optionTop=bottom;
            if(leaf==0){
                optionTop-=step*3;
                grain=addRenderableWidget(new Reply(a,optionTop,available,text("reeve.question"),b->leaf(1)));
                ledger=addRenderableWidget(new Reply(a,optionTop+step,available,text("reeve.browse"),b->leaf(2)));
                work=addRenderableWidget(new Reply(a,bottom-step,available,text("reeve.work"),b->leaf(3)));
                var server=minecraft.getSingleplayerServer();
                boolean local=server!=null&&!server.isPublished()&&news.today()>0&&minecraft.player!=null&&
                        !minecraft.player.isPassenger()&&minecraft.gameMode!=null&&
                        minecraft.gameMode.getPlayerMode()==net.minecraft.world.level.GameType.SURVIVAL;
                int columns=1+(local?1:0)+(news.mail()!=null?1:0);
                int cell=(available+4)/columns,x=a;
                if(local){
                    bounty=addRenderableWidget(new Reply(x,bottom,cell-4,text("bounty.ask"),b->leaf(5)));
                    x+=cell;
                }
                if(news.mail()!=null){
                    post=addRenderableWidget(new Reply(x,bottom,cell-4,text("front.post.show"),b->leaf(4)));
                    x+=cell;
                }
                choice("stop",null,x,bottom,a+available-x);
                return;
            }
            if(leaf==5&&commission!=null&&commission.token()!=0){
                optionTop-=step;
                if(commission.status()==GreenBounty.Status.OPEN)
                    accept=addRenderableWidget(new Reply(a,optionTop,available,text("bounty.accept"),
                            b->requestBounty(GreenBountyDesk.Act.TAKE)));
                if(commission.status()==GreenBounty.Status.READY)
                    pay=addRenderableWidget(new Reply(a,optionTop,available,text("bounty.collect"),
                            b->requestBounty(GreenBountyDesk.Act.COLLECT)));
            }else if(leaf==4&&news.mail()!=null){
                optionTop-=step;
                deliver=addRenderableWidget(new Reply(a,optionTop,available,text("front.post.give"),b->{
                    b.active=false;
                    GrainDesk.deliver(actor,session,news.mail().battle());
                    onClose();
                }));
            }else if(leaf==2&&news.today()>0){
                optionTop-=step*3;
                addRenderableWidget(new Reply(a,optionTop,available,Waystation.msg("reeve.food",news.today()),
                        b->bearing(PostDirections.Place.GRAIN)));
                addRenderableWidget(new Reply(a,optionTop+step,available,Waystation.msg("reeve.saddle",SaddleBook.PRICE),
                        b->bearing(PostDirections.Place.STABLE)));
                addRenderableWidget(new Reply(a,bottom-step,available,text("reeve.inn"),b->bearing(PostDirections.Place.INN)));
            }else if(leaf==3&&order!=null&&order.reply()!=GrainDesk.Reply.CLOSED&&order.reply()!=GrainDesk.Reply.CANCELLED){
                switch(order.view().stage()){
                    case OPEN->{
                        optionTop-=step;
                        sign=addRenderableWidget(new Reply(a,optionTop,available,text("order.sign"),b->requestOrder(GrainOrders.Act.SIGN)));
                        back=addRenderableWidget(new Reply(a,bottom,available,text("order.refuse"),b->leaf(0)));
                        return;
                    }
                    case ACTIVE->{
                        if(confirmQuit){
                            optionTop-=step;
                            addRenderableWidget(new Reply(a,optionTop,available,text("order.keep"),b->confirmExit(false)));
                            addRenderableWidget(new Reply(a,bottom,available,text("order.leave"),b->requestOrder(GrainOrders.Act.CANCEL)));
                            return;
                        }
                        optionTop-=3*step;
                        addRenderableWidget(new Reply(a,optionTop,available,text("reeve.mark"),b->bearing(PostDirections.Place.GRAIN)));
                        addRenderableWidget(new Reply(a,optionTop+step,available,text("order.stable"),b->bearing(PostDirections.Place.STABLE)));
                        addRenderableWidget(new Reply(a,bottom-step,available,text("order.quit"),b->confirmExit(true)));
                    }
                    case READY->{
                        optionTop-=step;
                        claim=addRenderableWidget(new Reply(a,optionTop,available,text("order.claim"),b->requestOrder(GrainOrders.Act.CLAIM)));
                    }
                    case PAID->{}
                }
            }
            back=addRenderableWidget(new Reply(a,bottom,available,text("reeve.back"),b->leaf(0)));
        }
        private boolean smallPack;
        private FreightClient counter;
        FreightWire.View freight(){return counter==null?null:counter.snapshot();}
        private int askedPrices;
        private int askedWorks;
        private boolean toWorks;
        private Button works;
        Button worksButton(){return works;}
        // Keep this conversation alive while the player is looking through
        // the stored items. Only leaving this screen says goodbye.
        private Button inn,directions;
        private final InnPanel locker;
        Button innButton(){return inn;}
        Button innDirections(){return directions;}
        InnWire.View innView(){return locker.page();}
        boolean innWaiting(){return locker.waiting();}
        @Override public boolean mouseClicked(double mx,double my,int button){
            return locker.click(width,height,mx,my,button)||super.mouseClicked(mx,my,button);
        }
        @Override public boolean keyPressed(int key,int scan,int mods){
            if(news!=null&&leaf>0&&key==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE){
                if(confirmQuit)confirmExit(false);
                else leaf(0);
                return true;
            }
            if(innView()!=null&&key==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE){
                locker.back();
                return true;
            }
            return super.keyPressed(key,scan,mods);
        }
        void counter(FreightWire.View view){
            if(actor.getId()!=view.id()||!actor.getUUID().equals(view.actor())||session!=view.session()||
                    FreightWire.port(actor)!=view.port()||askedPrices<=0&&counter==null)return;
            askedPrices=0;
            if(counter==null)counter=new FreightClient();
            // The response may arrive between the screen tick and its first
            // draw. Publish the prices and their widgets on the same thread.
            counter.update(view);reflow=false;
            rebuildWidgets();
        }
        Conversation(Wayfarer actor,int session,WhiteSailRelay.Offer offer,PackWork.Offer escort,Rations.Offer ration){
            this(actor,session,offer,escort,ration,null,null);
        }
        private Conversation(Wayfarer actor,int session,WhiteSailRelay.Offer offer,PackWork.Offer escort,
                             Rations.Offer ration,BridgeWire.Offer bridge,MarchWire.Offer parcel){
            super(actor.line("name"));
            this.bridge=bridge;
            this.actor=actor;
            this.session=session;
            locker=new InnPanel(actor,session,this::rebuildWidgets);
            this.offer=offer;
            this.escort=escort;
            this.ration=ration;
            this.parcel=parcel;
            if(bridge!=null){
                opening=actor.line(bridge.state().line);
                note=bridge.token()==0?null:text("bridge.warning");
            }else if(escort!=null&&escort.choice()==PackWork.Choice.TAKE){
                // TAKE carries the full PackWork range from the server. The
                // spoken price and separate walking instruction stay in sync.
                var parts=PackWorkWire.text("offer",PackWork.PRICE,escort.remaining()).getString().split("\n",2);
                opening=Component.literal(parts[0]);
                note=parts.length==2?Component.literal(parts[1]):null;
            }else if(escort!=null){
                // ready is a roadside prompt, never a line spoken by Walter.
                boolean settling=escort.choice()==PackWork.Choice.CLAIM;
                opening=settling?PackWorkWire.text("settling",PackWork.PRICE):PackWorkWire.text("checking");
                note=settling?null:PackWorkWire.text("progress",escort.remaining());
            }else if(parcel!=null){
                opening=null;
                note=parcel.note();
            }else if(ration!=null){
                opening=null;
                note=RationClient.note(ration);
            }else{
                opening=null;
                note=offer==null?null:WhiteSailClient.line(offer.action()==WhiteSailRelay.Action.RETURN
                        ?"carrying":actor.role()==Wayfarer.Role.PORTER?"porter":"offer",offer.kind());
            }
            // ClientLevel does not refresh the integer skyDarken cache
            // as time advances. Use the same clock as the street lamps.
            var city=MarketLife.job(actor.identity());
            if(city!=null)saying=MarketLife.opening(city,actor);
            if(InnLocker.REED_ACTOR.equals(actor.identity())&&!InnLocker.open(actor))saying="night";
            if(CounterFolk.member(actor.identity())!=null){
                String localWeather=weather();
                if(localWeather!=null)saying=localWeather;
            }
            if(NorthWay.POST.equals(actor.identity())||NorthWay.PACK.equals(actor.identity())||
                    actor.harbour()!=0||FootTraffic.job(actor.identity())!=null||ShipGuest.is(actor.identity())||
                    SaltStreet.job(actor.identity())!=null||PierWatch.port(actor.identity())!=0){
                if(actor.level().isRaining())saying="rain";
                else if(LanternRoad.dark(actor.level().getDayTime()))saying="night";
            }
            if(actor.role()==Wayfarer.Role.PILOT){
                var nearby=actor.level().getEntitiesOfClass(Windship.class,actor.getBoundingBox().inflate(14));
                for(var ship:nearby)if(ship.aboard(actor)){
                    saying=actor.level().isRaining()?"storm":LanternRoad.dark(actor.level().getDayTime())?"dusk":ship.mooring()?"board":"sea";
                    break;
                }
            }
        }
        @Override public boolean isPauseScreen(){return false;}
        @Override public void removed(){
            if(!toWorks&&minecraft.getConnection()!=null)Travellers.close(actor,session);
        }
        @Override public void tick(){
            if(orderWait>0&&--orderWait==0)leaf(0);
            locker.tick(minecraft);
            if(askedPrices>0&&--askedPrices==0||counter!=null&&counter.tick())reflow=true;
            if(askedWorks>0&&--askedWorks==0)reflow=true;
            if(InnLocker.REED_ACTOR.equals(actor.identity())&&innView()==null&&!innWaiting()&&
                    (inn!=null)!=InnLocker.open(actor)){
                if(asked==null)saying=InnLocker.open(actor)?"greet":"night";
                reflow=true;
            }
            if(reflow){
                reflow=false;
                rebuildWidgets();
            }
            var visitor=minecraft.player;
            if(visitor==null||!actor.isAlive()||visitor.distanceToSqr(actor)>37||
                    (++age>8&&actor.activity()!=Wayfarer.Activity.TALK))onClose();
        }
        @Override protected void init(){
            inn=null;directions=null;
            if(innView()!=null)return;
            if(counter!=null){
                w=Math.min(452,width-14);
                portrait=Math.min(131,Math.max(68,w-295));
                h=Math.min(counter.height(),height-12);
                x=(width-w)/2;y=height-h-Math.max(6,(height-h)/7);
                // A button can switch to a different leaf between tick and
                // draw. Install the new font, bounds and controls together.
                counter.init(font,x+portrait+10,y,w-portrait-19,h,b->addRenderableWidget(b),
                        this::rebuildWidgets,this::onClose);
                return;
            }
            smallPack=escort!=null&&height<210||(ration!=null||parcel!=null||news!=null)&&height<230;
            w=Math.min(offer==null&&escort==null&&ration==null&&parcel==null?402:446,width-(smallPack?10:20));
            portrait=smallPack?Math.min(72,w/4):w/3;
            int column=w-portrait-26;
            int extra=note==null?0:font.wordWrapHeight(note,column)+35;
            boolean smith=HouseholdPlan.SMITH.equals(actor.identity());
            boolean host=InnLocker.open(actor);
            h=Math.min(news!=null?204:154+extra+(FreightWire.port(actor)==0&&!smith&&!host?0:22),height-(smallPack?8:16));
            x=(width-w)/2;
            y=height-h-Math.max(smallPack?4:8,(height-h)/7);
            if(GreyHunter.ID.equals(actor.identity())){
                optionTop=y+h-26;
                choice("hunt.quit",null,x+portrait+13,optionTop,column);
                return;
            }
            String local=GreenWay.ask(actor.identity());
            String resident=Wayfarer.resident(actor.identity());
            if(resident!=null)local=resident+".question";
            if(ShipGuest.is(actor.identity()))local=GuestRoute.forActor(actor.identity()).stem+"."+ShipGuest.voice(actor.identity())+"question";
            var city=MarketLife.job(actor.identity());
            if(city!=null)local=city.stem+".question";
            var errand=FootTraffic.job(actor.identity());
            if(errand!=null)local=errand.stem+".question";
            var coast=SaltStreet.job(actor.identity());
            if(coast!=null)local=coast.stem()+".question";
            int lamp=PierWatch.port(actor.identity());
            if(lamp!=0)local="pierlamp."+lamp+".question";
            var keeper=CounterFolk.member(actor.identity());
            if(keeper!=null)local=keeper.stem()+".question";
            if(BridgeParty.is(actor.identity()))local="bridge.trader.question";
            String ask=local!=null?local:actor.harbour()!=0?actor.portJob()+".question":switch(actor.role()){
                case NETTER -> "askPort";
                case PORTER -> "askReed";
                case TRAVELLER -> "askRidge";
                case HERB,COURIER -> "askJourney";
                case FOREMAN -> "askWharf";
                case PILOT,HAND,WATCH,MATE -> actor.role().name().toLowerCase(java.util.Locale.ROOT)+".question";
                default -> "askSea";
            };
            int a=x+portrait+13,available=w-portrait-26;
            String third=weather();
            int gap=4,half=(available-gap)/2;
            int bottom=y+h-(smallPack?22:26),questionY=bottom-(smallPack?20:22);
            if(news!=null){
                reeveOptions(a,bottom,available);
                return;
            }
            if(bridge!=null){
                if(bridge.token()!=0){
                    optionTop=questionY-22;
                    addRenderableWidget(new Reply(a,optionTop,available,text("bridge.aid"),b->{
                        b.active=false;BridgeWire.choose(bridge,false);onClose();
                    }));
                    addRenderableWidget(new Reply(a,questionY,available,text("bridge.take"),b->{
                        b.active=false;BridgeWire.choose(bridge,true);onClose();
                    }));
                    choice("bridge.quiet",null,a,bottom,available);
                    return;
                }
                if(bridge.state()!=BridgeWire.State.ROAD&&bridge.state()!=BridgeWire.State.WOODS){
                    optionTop=bottom;
                    choice("stop",null,a,bottom,available);
                    return;
                }
            }
            optionTop=answered?bottom:questionY;
            boolean market=FreightWire.port(actor)!=0;
            boolean delivering=market&&ration!=null&&ration.action()==Rations.Action.GIVE;
            // Reserve the ordinary quote row below the handover. Opening
            // harbour trade ends the existing delivery offer on the server.
            int quoteRow=optionTop-22;
            if(delivering)optionTop=quoteRow;
            if(parcel!=null&&parcel.action().enabled()){
                optionTop-=smallPack?20:22;
                handover=addRenderableWidget(new Reply(a,optionTop,available,parcel.button(),b->{
                    b.active=false;
                    MarchWire.choose(parcel);onClose();
                }));
            }
            if(ration!=null&&ration.action().enabled()){
                optionTop-=smallPack?20:22;
                addRenderableWidget(new Reply(a,optionTop,available,RationClient.button(ration),b->{
                    b.active=false;
                    RationWire.choose(actor,session,ration);onClose();
                }));
            }
            if(escort!=null){
                optionTop-=smallPack?20:22;
                var label=PackWorkWire.text(escort.choice().name().toLowerCase(java.util.Locale.ROOT));
                addRenderableWidget(new Reply(a,optionTop,available,label,b->{
                    b.active=false;
                    PackWorkWire.choose(actor,session,escort);onClose();
                }));
            }
            if(offer!=null){
                optionTop-=22;
                String verb=offer.action()==WhiteSailRelay.Action.TAKE?"take":"return";
                addRenderableWidget(new Reply(a,optionTop,available,WhiteSailClient.line(verb,offer.kind()),b->{
                    WhiteSailWire.choose(actor,session,offer);
                    onClose();
                }));
            }
            if(market){
                if(!delivering)optionTop-=22;
                var prices=addRenderableWidget(new Reply(a,delivering?quoteRow:optionTop,available,FreightClient.msg("open"),b->{
                    if(askedPrices>0)return;
                    b.active=false;askedPrices=60;
                    FreightWire.ask(actor,session);
                }));
                prices.active=askedPrices==0;
            }
            if(smith){
                optionTop-=22;
                works=addRenderableWidget(new Reply(a,optionTop,available,text("works.title"),b->{
                    if(askedWorks>0)return;
                    b.active=false;askedWorks=80;
                    Travellers.works(actor,session);
                }));
                works.active=askedWorks==0;
            }
            if(host){
                optionTop-=22;
                inn=addRenderableWidget(new Reply(a,optionTop,available,text("inn.ask"),b->{
                    b.active=false;locker.open();
                }));
                inn.active=!innWaiting();
            }
            if(!answered)directions=choice(ask,"talk",a,questionY,available);
            if(third!=null&&!smallTalk){
                if(saying.equals(third)||third.equals("snow"))smallTalk=true;
                else choice(third.equals("rain")?"weatherTalk":"nightTalk",third,a,bottom,half);
            }
            choice("stop",null,a+available-half,bottom,half);
        }
        // The global rain flag also covers snow at altitude. Sample
        // the street, so a sheltered keeper still knows what is outside.
        private String weather(){
            var level=actor.level();
            if(level.isRaining()){
                if(CounterFolk.member(actor.identity())==null&&!BridgeParty.is(actor.identity()))return "rain";
                var at=actor.blockPosition().above();
                var local=level.getBiome(at).value().getPrecipitationAt(at);
                if(local==net.minecraft.world.level.biome.Biome.Precipitation.SNOW)return "snow";
                if(local==net.minecraft.world.level.biome.Biome.Precipitation.RAIN)return "rain";
            }
            return LanternRoad.dark(level.getDayTime())?"night":null;
        }
        private Button choice(String key,String action,int x,int y,int w){
            return addRenderableWidget(new Reply(x,y,w,text(key),b->{
                if(action==null){onClose();return;}
                b.active=false;
                if(action.equals("talk"))answered=true;
                else smallTalk=true;
                asked=key;
                saying=action;
                scroll=0;
                reflow=true;
            }));
        }
        Component spoken(){
            if(news!=null){
                if(leaf==0)return actor.line("greet");
                if(news.today()==0)return text("reeve.closed");
                return switch(leaf){
                    case 1->news.road().copy().append("\n").append(Waystation.msg("reeve.price",news.today(),news.tomorrow()));
                    case 2->text("reeve.talk");
                    case 5->commission==null?text("order.reading"):
                            Waystation.msg("bounty."+commission.status().name().toLowerCase(java.util.Locale.ROOT),GreenBounty.PAY);
                    case 4->ReedGateDesk.summary(news.mail().report()).copy().append("\n")
                            .append(ReedGateDesk.msg("post.offer",news.mail().report().pay()));
                    default->terms();
                };
            }
            if(bridge!=null&&saying.equals("talk")&&bridge.state()==BridgeWire.State.WOODS)
                return actor.line("prior");
            if(saying.equals("talk")&&actor.role()==Wayfarer.Role.FOREMAN&&Wayfarer.resident(actor.identity())==null)
                return Component.translatable("journey.crownatlas.foreman.to"+(4+actor.variant()),
                        SailClient.Keys.BOARD.getTranslatedKeyMessage());
            return opening!=null&&asked==null?opening:actor.line(saying);
        }
        @Override public boolean mouseScrolled(double mx,double my,double d){
            if(overflow==0)return super.mouseScrolled(mx,my,d);
            scroll=Math.max(0,Math.min(overflow,scroll-(int)Math.signum(d)*font.lineHeight*2));
            return true;
        }
        @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta){
            if(innView()!=null){
                locker.render(g,font,width,height,mouseX,mouseY);
                return;
            }
            g.fillGradient(0,0,width,height,0x10090a09,0x8b0e100f);
            g.fill(x-2,y-2,x+w+2,y+h+2,0xeb14110f);
            g.fill(x-1,y-1,x+w+1,y+h+1,0xffab8853);
            g.fillGradient(x,y,x+w,y+h,0xf1252420,0xf6171918);
            g.fillGradient(x+4,y+4,x+portrait,y+h-4,0xff4d534a,0xff222320);
            g.fill(x+portrait,y+4,x+portrait+1,y+h-4,0xff745e3e);
            int center=x+portrait/2,feet=y+h-12;
            int size=Math.min((h-21)/2,(portrait-10)/2);
            if(counter!=null){
                feet=y+h-31;
                size=Math.min((h-43)/2,Math.max(32,(portrait-14)*3/4));
                g.fill(x+5,y+h-24,x+portrait,y+h-4,0xff22231f);
                g.fill(x+5,y+h-24,x+portrait,y+h-23,0xff876944);
                g.drawCenteredString(font,font.substrByWidth(title,portrait-8).getString(),center,y+h-18,0xfff1ce92);
            }
            InventoryScreen.renderEntityInInventoryFollowsMouse(g,center,feet,size,
                    Math.max(-20,Math.min(20,center-mouseX)),Math.max(-11,Math.min(11,feet-size*1.6f-mouseY)),actor);
            if(counter!=null){
                counter.render(g,mouseX,mouseY);
                super.render(g,mouseX,mouseY,delta);
                return;
            }
            int left=x+portrait+13,right=x+w-13;
            int titleY=y+(smallPack?7:14),rule=y+(smallPack?20:30);
            g.drawString(font,title,left,titleY,0xfff4d49a,false);
            var trade=actor.role()==Wayfarer.Role.MATE&&SailClient.commanding(actor)
                    ?text("officerOnDuty"):actor.line("title");
            if(font.width(title)+font.width(trade)<right-left-8)
                g.drawString(font,trade,right-font.width(trade),titleY,0xffb7bbaa,false);
            g.fill(left,rule,right,rule+1,0xff715c40);
            Component line=spoken();
            // The last question becomes a short, quiet header above the answer.
            // Keep the trade and exit controls fixed even at large GUI scales.
            int top=rule+(smallPack?5:9),width=right-left,room=Math.max(1,optionTop-6-top);
            Component question=asked==null?null:text(asked);
            int prompt=question==null?0:font.wordWrapHeight(question,width)+7;
            int lines=font.wordWrapHeight(line,width);
            // Asking for directions does not sign up for the proposed walk.
            Component detail=escort!=null&&escort.choice()==PackWork.Choice.TAKE&&question!=null?null:note;
            int block=prompt+lines+(detail==null?0:font.wordWrapHeight(detail,width)+14);
            overflow=Math.max(0,block-room);
            scroll=Math.min(scroll,overflow);
            g.enableScissor(left,top,right,top+room);
            int at=top-scroll;
            if(question!=null){
                g.drawWordWrap(font,question,left,at,width,0xffcead72);
                at+=prompt;
            }
            g.drawWordWrap(font,line,left,at,width,0xfff0e9d8);
            if(detail!=null){
                at+=lines+7;
                g.fill(left,at,right,at+1,0xff715c40);
                g.drawWordWrap(font,detail,left,at+7,width,0xffefcc8f);
            }
            g.disableScissor();
            if(overflow>0){
                int handle=Math.max(3,room*room/block);
                int p=top+scroll*(room-handle)/overflow;
                g.fill(right+4,top,right+5,top+room,0xff614e33);
                g.fill(right+3,p,right+6,p+handle,0xffdeb879);
            }
            super.render(g,mouseX,mouseY,delta);
        }
    }

    static final class Reply extends Button {
        Reply(int x,int y,int w,Component text,OnPress press){
            super(x,y,w,18,text,press,DEFAULT_NARRATION);
        }
        @Override public void renderWidget(GuiGraphics g,int mouseX,int mouseY,float delta){
            boolean hot=isHoveredOrFocused()&&active;
            int x=getX(),y=getY();
            g.fill(x,y,x+width,y+height,hot?0xffcfab6b:0xff635740);
            g.fill(x+1,y+1,x+width-1,y+height-1,hot?0xff374b44:0xff292c28);
            renderScrollingString(g,Minecraft.getInstance().font,5,active?hot?0xffffe5b1:0xffe1d8c7:0xff969788);
        }
    }
}
