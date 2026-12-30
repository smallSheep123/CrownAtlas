package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.LandLedger.Action.*;
import static cn.crownatlas.LandLedger.Stop.*;
import static java.lang.Math.*;

/** No credit or cargo fixture. Start the station job immediately after the
 * ordinary purchase. Ride with the parcel through a real save and reload,
 * then earn enough at the bridge to buy the first piece of return freight. */
final class AtlasSmokeLandTrade {
    private static final String TAKE="regional_land_accept",ROAD_SHOT="regional_land_road",
            PAID="regional_land_deliver",PURCHASE="regional_land_iron";
    private static final String FEED_PAGE="regional_iron_goal_feed",IRON_PAGE="regional_iron_goal_iron";
    private enum Step { NORTH_DESK,ORDER,LOADED,REMOUNT,CROSS,FORK,GROVE,VIEW,GUIDE,RESUME,MERGE,STOP,DOWN,
        BRIDGE_DESK,HANDOFF,RECEIPT,BUY,IRON,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(true);
    private final EscortTrail.Path trail=EscortTrail.route(true);
    private final boolean roundTrip;
    private volatile Step step=Step.NORTH_DESK;
    private volatile int clicks,revision;
    private volatile boolean back,woods,parked,returnWoods,north;
    private UUID deed;
    private Vec3 previous;
    private double carried,travel,returnTravel;
    private int rideTicks,returnTicks;
    private int age,settled;
    private long token;
    private double along;
    private CameraType camera;
    private boolean returning;
    private record Halt(Vec3 rider,Vec3 horse,int revision){}
    private volatile Halt halt;
    private int pages;
    private boolean requested;
    private long metres;
    private String lastClient="",lastServer="";

    AtlasSmokeLandTrade(){this(false);}
    AtlasSmokeLandTrade(boolean roundTrip){this.roundTrip=roundTrip;}
    int finalSilver(){return roundTrip?7:1;}
    List<String> frames(List<String> base){
        var frames=new ArrayList<>(List.of(base.get(0),base.get(1),base.get(2),TAKE,base.get(3),base.get(4),
                base.get(5),ROAD_SHOT,PAID,PURCHASE));
        if(roundTrip){
            frames.add(frames.indexOf(ROAD_SHOT)+1,FEED_PAGE);
            frames.addAll(List.of("regional_iron_road",IRON_PAGE,"regional_iron_north","regional_iron_sold"));
        }
        return List.copyOf(frames);
    }
    private static int silver(int rev){return rev<2?0:rev==2?4:rev==3?1:7;}
    private static boolean matches(LandLedger.View v,int rev){
        return v.revision()==rev&&v.feed()==(rev==1?1:0)&&v.iron()==(rev==3?1:0)&&v.portSlots()==0;
    }
    private void record(String event,LandLedger.View v){
        log("LAND_"+event+" silver="+silver(revision)+" feed="+v.feed()+" iron="+v.iron()+
                " revision="+revision+" horse="+deed);
    }
    private static boolean nearBridge(Vec3 feet){
        var end=EscortTrail.RECEIVER;
        return feet.distanceToSqr(end.x(),end.y(),end.z())<=144;
    }
    void sample(ServerPlayer p,VoyageBook b,Horse h,boolean restored){
        var who=p.getUUID();
        if(deed==null)deed=h.getUUID();
        long now=p.serverLevel().getDayTime();
        var station=LandTradeWire.station(p.position(),h.position());
        var v=b.land.preview(who,deed,station,now,b.market().pack(deed).size(),b.grainPrice(now));
        if(deskStep())observeServer(p,h,b,v);
        int rev=(int)v.revision();
        check(deed.equals(h.getUUID())&&who.equals(v.owner())&&deed.equals(v.horse())&&
                rev>=revision&&rev<=revision+1&&rev<=clicks&&matches(v,rev)&&b.coins(who)==silver(rev)&&
                b.land.count(deed)==v.feed()+v.iron()&&b.land.delivered()==(rev>=2?1:0)&&b.land.supplied()==(rev==4?1:0)&&
                b.market().pack(who).isEmpty()&&b.contract(who)==null,
                "wrong land goods or balance "+v+" purse="+b.coins(who)+" clicks="+clicks);
        if(revision!=rev){
            check(!p.isPassenger()&&!h.isVehicle()&&p.distanceToSqr(h)<=25&&p.hasLineOfSight(h)&&
                    (rev==1?!restored&&station==NORTH:rev==4?roundTrip&&north&&station==NORTH:parked&&back&&station==BRIDGE),
                    "trade without nearby dismounted owner");
            revision=rev;
            record(switch(rev){case 1->"ACCEPT";case 2->"DELIVER";case 3->"IRON";case 4->"SELL";
                default->throw new IllegalStateException("unexpected transaction");},v);
        }
        if(restored&&!back){
            check(revision==1&&carried>30&&!p.isPassenger(),"lost grain at reload");
            record("REJOIN",v);back=true;
        }
        var here=h.position();
        double move=previous==null?0:here.subtract(previous).horizontalDistance();
        check(move<1.4,"horse skipped a leg "+previous+" -> "+here);
        previous=here;
        if(step==Step.GUIDE||step==Step.RESUME){
            check(p.getVehicle()==h&&station==ROAD,"lost the pack horse while reading directions");
            var at=halt;
            if(at==null){
                if(move<.001&&h.onGround())halt=new Halt(p.position(),here,rev);
            }else check(at.revision==rev&&here.distanceToSqr(at.horse)<.01&&p.position().distanceToSqr(at.rider)<.01,
                    "K displaced rider or cargo "+at+" -> "+here);
        }
        if(p.isPassenger()){
            check((rev==1||roundTrip&&rev==3)&&p.getVehicle()==h&&h.getControllingPassenger()==p&&h.getPassengers().size()==1&&
                    !p.isInWaterOrBubble()&&!h.isInWaterOrBubble(),"wrong mounted carrier");
            if(!back){carried+=move;return;}
            check(!RoadWatch.exposed(here.x,here.z),"rode through the picket "+here);
            boolean grove=here.x>92&&here.x<102&&here.z< -15.5;
            if(rev==3){returnTicks++;returnTravel+=move;returnWoods|=grove;}
            else{rideTicks++;travel+=move;woods|=grove;}
        }else if(returnTicks>0){
            check(returnWoods&&returnTravel>240&&station==NORTH&&!h.isVehicle(),
                    "dismounted before the north post "+here+" rider="+p.position());
            north=true;
        }else if(back&&rideTicks>0){
            check(woods&&travel>275&&nearBridge(here)&&nearBridge(p.position())&&!h.isVehicle(),
                    "dismounted before the shelter "+here+" rider="+p.position());
            parked=true;
        }
    }
    private void move(Step target){age=settled=0;step=target;}
    private void next(){move(Step.values()[step.ordinal()+1]);}
    // Development client only. Never reissue a failed order or touch a pending quote.
    private boolean deskStep(){return switch(step){
        case ORDER,LOADED,HANDOFF,RECEIPT,BUY,IRON->true;
        default->false;
    };}
    private void observeServer(ServerPlayer p,Horse h,VoyageBook b,LandLedger.View v){
        String offer="none";
        try{
            var field=LandTradeWire.class.getDeclaredField("pending");
            if(field.trySetAccessible()&&field.get(null) instanceof java.util.Map<?,?> all&&
                    all.get(p) instanceof LandTradeWire.Pending q){
                var page=q.page();
                offer="rev"+page.view().revision()+"/live="+q.unchanged(v,b.coins(p.getUUID()),b.market().revision)+
                        "/freight="+q.freight()+"/duty="+page.duty()+"/expired="+(p.serverLevel().getGameTime()>=q.until());
            }
        }catch(ReflectiveOperationException ignored){offer="unknown";}
        String state="step="+step+" rev="+v.revision()+" clicks="+clicks+" cash="+b.coins(p.getUUID())+
                " grain="+v.grainPrice()+" station="+v.stop()+" freight="+b.market().revision+" offer="+offer+
                " ready="+SaddleFreightWire.ready(p)+" face="+LandTradeWire.facing(p.getEyePosition(),p.getLookAngle(),h.getBoundingBox())+
                " inspect="+(SaddleFreight.inspect(p,h)!=null)+" sight="+(p.hasLineOfSight(h)&&h.hasLineOfSight(p));
        if(!state.equals(lastServer)){
            lastServer=state;
            log("LAND_SERVER "+state+" tick="+p.serverLevel().getGameTime()+" rider="+p.position()+
                    " look="+p.getLookAngle()+" horse="+h.position());
        }
    }
    private void observeClient(Minecraft mc){
        String overlay="none";
        try{
            var gui=net.minecraft.client.gui.Gui.class;
            var message=gui.getDeclaredField("overlayMessageString");
            var time=gui.getDeclaredField("overlayMessageTime");
            if(message.trySetAccessible()&&time.trySetAccessible()&&time.getInt(mc.gui)>0&&
                    message.get(mc.gui) instanceof net.minecraft.network.chat.Component c)overlay=c.getString();
        }catch(ReflectiveOperationException ignored){overlay="unknown";}
        String state="step="+step+" clicks="+clicks+" menu="+(mc.screen==null?"none":mc.screen.getClass().getSimpleName())+
                (mc.screen instanceof LandTradeClient ui?" rev="+ui.snapshot().revision()+" cash="+ui.cash()+
                " waiting="+ui.waiting()+" old="+(ui.token()==token):"")+" overlay="+overlay;
        if(!state.equals(lastClient)){lastClient=state;log("LAND_UI "+state+" age="+age);}
    }
    private void tick(Minecraft mc,int actor){
        if(deskStep()&&age<=100)observeClient(mc);
        if(++age%180!=0)return;
        String at="step="+step+" rider="+mc.player.position()+" horse="+mc.level.getEntity(actor)+
                " menu="+mc.screen+" mounted="+mc.player.isPassenger()+" progress="+along+
                " revision="+revision+" clicks="+clicks;
        log("LAND_WAIT "+at);check(age<1080,at);
    }
    private void desk(AtlasSmokeSaddle route,Minecraft mc,UUID horse,int actor){
        if(mc.screen==null){
            mc.options.keyShift.setDown(true);
            if(age%20==8&&mc.player.isShiftKeyDown()&&mc.player.getMainHandItem().isEmpty())route.talk(mc,actor);
            return;
        }
        check(mc.screen instanceof SaddleFreightClient,"wrong pannier screen "+mc.screen);
        var ui=(SaddleFreightClient)mc.screen;
        if(ui.waiting()||++settled<7)return;
        var v=ui.snapshot();
        check(v.horse().equals(horse)&&v.actor()==actor&&v.owner().equals(mc.player.getUUID())&&
                v.hand().isEmpty()&&v.cargo().isEmpty()&&v.feed()==(revision==1?1:0)&&v.iron()==(revision==3?1:0),
                "unexpected goods on the horse manifest");
        route.press(ui,ui.roadButton());next();
    }
    private LandTradeClient page(Minecraft mc,UUID horse,LandLedger.Stop stop,int expected){
        if(!(mc.screen instanceof LandTradeClient ui)||ui.waiting()||ui.token()==token||
                revision!=expected||++settled<8)return null;
        var v=ui.snapshot();
        check(v.stop()==stop&&v.owner().equals(mc.player.getUUID())&&v.horse().equals(horse)&&
                matches(v,expected)&&ui.cash()==silver(expected),"wrong visible quote "+v+" expected="+expected);
        return ui;
    }
    private void trade(AtlasSmokeSaddle route,LandTradeClient ui,LandLedger.Action action){
        token=ui.token();clicks++;
        log("LAND_CLICK action="+action+" rev="+ui.snapshot().revision()+" cash="+ui.cash()+" clicks="+clicks);
        route.press(ui,ui.action(action));next();
    }
    boolean accept(AtlasSmokeSaddle route,Minecraft mc,UUID horse,int actor,BiPredicate<Minecraft,String> shot){
        tick(mc,actor);
        switch(step){
            case NORTH_DESK->desk(route,mc,horse,actor);
            case ORDER->{
                var ui=page(mc,horse,NORTH,0);
                if(ui!=null){
                    check(ui.snapshot().wage()==4&&ui.cash()==0,"expected a zero-advance north job");
                    trade(route,ui,ACCEPT);
                }
            }
            case LOADED->{
                var ui=page(mc,horse,NORTH,1);
                if(ui!=null&&shot.test(mc,TAKE)){
                    check(!ui.action(ACCEPT).active,"duplicate north contract offered");
                    ui.onClose();next();return true;
                }
            }
            default->throw new IllegalStateException("unexpected north leg "+step);
        }
        return false;
    }
    private void directions(Minecraft mc,UUID horse,int actor,BiPredicate<Minecraft,String> shot){
        var at=halt;
        if(at==null)return;
        check(mc.player.getVehicle() instanceof Horse h&&h.getId()==actor&&horse.equals(h.getUUID())&&
                at.revision==(returning?3:1),"changed guide mount");
        if(!requested){
            check(mc.screen==null,"unexpected field menu");
            KeyMapping.click(EscortClient.PARTY.getKey());requested=true;return;
        }
        if(!(mc.screen instanceof EscortClient.Panel ui)||++settled<10)return;
        var note=ui.offer.message();
        String key="journey.crownatlas.land."+(returning?"goalIron":"goalFeed");
        check(ui.actor==null&&ui.offer.place()==EscortLedger.Place.FIELD&&ui.offer.cash()==silver(at.revision)&&
                note!=null&&note.getContents() instanceof TranslatableContents t&&key.equals(t.getKey())&&
                I18n.exists(key)&&t.getArgs().length==2,"wrong road guidance: "+note);
        var args=((TranslatableContents)note.getContents()).getArgs();
        var goal=returning?new Vec3(3.5,79,-115.5):new Vec3(133.5,84,-2.5);
        var d=goal.subtract(at.rider);
        var bearing=CompanionWire.msg(CompanionBearing.octant(d.x,d.z));
        metres=round(d.length());
        String shown=args[1] instanceof Component c?c.getString():String.valueOf(args[1]);
        check(args[0] instanceof Component dir&&dir.getString().equals(bearing.getString())&&
                shown.equals(Long.toString(metres)),"wrong station or distance "+note.getString()+" vs "+metres);
        if(shot.test(mc,returning?IRON_PAGE:FEED_PAGE)){
            check(ui.keyPressed(EscortClient.PARTY.getKey().getValue(),0,0),"K did not close directions");
            next();
        }
    }
    boolean ride(AtlasSmokeSaddle route,Minecraft mc,UUID horse,int actor,BiPredicate<Minecraft,String> shot){
        tick(mc,actor);
        var p=mc.player;
        switch(step){
            case REMOUNT->{
                if(p.isPassenger()){
                    check(back&&p.getVehicle() instanceof Horse h&&h.getUUID().equals(horse),"wrong remount");
                    move(returning?Step.GROVE:Step.CROSS);
                }else if(age%20==1)route.talk(mc,actor);
            }
            case CROSS->{if(walk.go(mc,.5,.5,.62))next();}
            case FORK->{
                if(returning){
                    if(walk.go(mc,.5,-115.5,.62))move(Step.STOP);
                }else if(walk.go(mc,72.5,.5,.62)){
                    along=trail.fork()-1;next();
                }
            }
            case GROVE,MERGE->{
                // Keep the rider on the surveyed 1.44 m sweep. A short
                // look-ahead keeps the return bend outside sentry reach.
                along=trail.project(p.getX(),p.getZ(),along);
                if(step==Step.GROVE&&(returning?returnWoods:woods)){
                    camera=mc.options.getCameraType();mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    next();break;
                }
                if(returning?p.getX()<=72.5:p.getX()>=129){
                    move(returning?Step.CROSS:Step.STOP);break;
                }
                var aim=trail.at(along+(returning?-2.45:2.45));
                walk.go(mc,aim.x(),aim.z(),.38);
            }
            case VIEW->{
                if(age>=16&&shot.test(mc,returning?"regional_iron_road":ROAD_SHOT)){
                    mc.options.setCameraType(camera);halt=null;requested=false;move(roundTrip?Step.GUIDE:Step.MERGE);
                }
            }
            case GUIDE->directions(mc,horse,actor,shot);
            case RESUME->{
                if(age<8||mc.screen!=null)break;
                check(p.getVehicle() instanceof Horse h&&h.getId()==actor&&horse.equals(h.getUUID())&&
                        h.position().distanceToSqr(halt.horse)<.01&&p.position().distanceToSqr(halt.rider)<.01,
                        "guide closed away from the parked horse");
                log("LAND_GUIDE cargo="+(returning?"iron target=north":"feed target=bridge")+
                        " metres="+metres+" mounted=true same=true revision="+halt.revision+" horse="+horse+" feet="+halt.rider);
                pages++;next();
            }
            case STOP->{if(age>22)next();}
            case DOWN->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(p.onGround()&&(returning?north:parked)&&age>=14)next();
            }
            case BRIDGE_DESK->desk(route,mc,horse,actor);
            case HANDOFF->{
                if(returning){
                    var ui=page(mc,horse,NORTH,3);
                    if(ui!=null&&shot.test(mc,"regional_iron_north")){
                        check(ui.snapshot().sell()==6,"wrong iron price before supply");
                        trade(route,ui,SELL_IRON);
                    }
                    break;
                }
                var ui=page(mc,horse,BRIDGE,1);
                if(ui!=null){
                    check(ui.snapshot().wage()==4,"changed delivery fee");
                    trade(route,ui,DELIVER);
                }
            }
            case RECEIPT->{
                if(returning){
                    var ui=page(mc,horse,NORTH,4);
                    if(ui!=null&&shot.test(mc,"regional_iron_sold")){
                        check(ui.snapshot().sell()==5&&!ui.action(SELL_IRON).active&&ui.action(ACCEPT).active,
                                "unchanged iron demand or no next grain job");
                        ui.onClose();move(Step.DONE);
                    }
                    break;
                }
                var ui=page(mc,horse,BRIDGE,2);
                if(ui!=null&&shot.test(mc,PAID)){
                    check(!ui.action(DELIVER).active&&ui.snapshot().buy()==3,"invalid sale after delivery");
                    next();
                }
            }
            case BUY->{
                var ui=page(mc,horse,BRIDGE,2);
                if(ui!=null)trade(route,ui,BUY_IRON);
            }
            case IRON->{
                var ui=page(mc,horse,BRIDGE,3);
                if(ui!=null&&shot.test(mc,PURCHASE)){
                    ui.onClose();returning=roundTrip;move(returning?Step.REMOUNT:Step.DONE);
                }
            }
            case DONE->{return age>10&&mc.screen==null;}
            default->throw new IllegalStateException("unexpected bridge leg "+step);
        }
        return false;
    }
    void verify(ServerPlayer p,VoyageBook b,Horse h){
        check(step==Step.DONE&&revision==(roundTrip?4:3)&&clicks==revision&&deed.equals(h.getUUID())&&
                h.isAlive()&&!h.isVehicle()&&carried>30&&back&&woods&&parked&&travel>275&&rideTicks>350&&
                b.coins(p.getUUID())==finalSilver(),"incomplete pack run");
        if(roundTrip){
            long now=p.serverLevel().getDayTime();
            var quote=b.land.preview(p.getUUID(),deed,NORTH,now,b.market().pack(deed).size(),b.grainPrice(now));
            check(pages==2&&north&&returnWoods&&returnTicks>300&&returnTravel>240&&b.land.count(deed)==0&&
                    b.land.supplied()==1&&matches(quote,4)&&quote.sell()==5&&
                    LandTradeWire.station(p.position(),h.position())==NORTH,"incomplete iron return");
            log("REGIONAL_IRON_OK deliveries=1 cost=12 advance=0 wage=4 sold=1 silver=7 supplied=1 next=5 "+
                    "woods=true same=true rejoin=true out="+travel+" back="+returnTravel+" horse="+deed);
            return;
        }
        check(nearBridge(p.position())&&nearBridge(h.position())&&b.land.count(deed)==1,"missing bridge purchase");
        log("REGIONAL_LAND_OK deliveries=1 cost=12 advance=0 wage=4 iron=1 silver=1 woods=true same=true rejoin=true "+
                "before="+carried+" ridden="+travel+" ticks="+rideTicks+" horse="+deed);
    }
}
