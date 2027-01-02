package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.MarchDelivery.*;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/** A courier's own new world. No fixture, ticket injection, chat command or direct
 * transaction. The courier can walk the same public road or buy the normal ticket. */
final class AtlasSmokeMarchParcel implements AtlasSmokeRegional {
    private enum Step { START, TALK, ASK, GUIDE, IN, FIND, OFFER, SYNC, OUT, RIDE, RECEIPT, DRIVER, PAY, PAID, BACK, CHECK, CLOSE }
    private final UUID owner;
    private final Kind kind;
    private final Ticket receipt;
    private final PostDirections.Place place;
    private final int grams;
    private final List<String> shots;
    private final List<Point> street;
    private final AtlasSmokeRegional ride;
    private final int fare;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.START;
    private volatile int clicks,ack;
    private volatile boolean arrived;
    private Vec3 previous;
    private double walked;
    private int age,at;
    private Wayfarer actor;

    AtlasSmokeMarchParcel(ServerPlayer p,boolean seed){
        this(p,seed,false);
    }
    AtlasSmokeMarchParcel(ServerPlayer p,boolean seed,boolean onFoot){
        check(seed||!onFoot,"no foot survey for this route");
        fare=onFoot?0:3;
        owner=p.getUUID();
        previous=p.position();
        var start=seed?FirstStop.WHEAT:FirstStop.COPPER;
        check(start.feet().equals(p.blockPosition())&&p.getPersistentData().getBoolean(start.seen())&&
                VoyageBook.get(p.serverLevel()).coins(owner)==6,"not a new courier");
        kind=seed?Kind.SEED:Kind.PAD;
        receipt=new Ticket(kind,seed?7:8);
        grams=seed?6000:4000;
        place=seed?PostDirections.Place.SEED:PostDirections.Place.PAD;
        var keeper=CounterFolk.member(kind.stall);
        var counter=CounterRoute.at(keeper).stops()[keeper.counter()];
        check(place.pos().equals(new net.minecraft.core.BlockPos(counter.x(),counter.y(),counter.z())),
                "marker misses public counter "+kind);
        street=path(kind,seed?Routes.E:Routes.S);
        ride=onFoot?new AtlasSmokeSheafMount.Walk():new AtlasSmokeMarchRide(seed);
        shots=onFoot?AtlasSmokeSheafMount.prefix():List.of("ask","take","return","loaded","board","ride","arrive","deliver","receipt").stream()
                .map(key->"regional_"+kind.key+"_"+key).toList();
    }
    @Override public List<String> frames(){return shots;}

    // The actual city street bends between the approach road and the square.
    // Round the southeast corner of the fountain or scales, then use the public
    // aisle on the merchant's side. Retrace the same path to the departure point.
    private static List<Point> path(Kind kind,int gate){
        var stop=CoachMotion.station(kind.city,kind.destination);
        var t=Atlas.graph.towns.get(kind.city);
        var city=CityPlan.of(t);
        int market=CityForum.marketGate(city),side=Integer.signum(CounterFolk.member(kind.stall).side());
        int far=(int)floor((stop.x()-t.x())*DX[gate]+(stop.z()-t.z())*DZ[gate]);
        var points=new ArrayList<Point>();
        points.add(new Point(stop.x(),stop.z()));
        for(int a=far-6;a>10;a-=6){
            int offset=city.streets.offset(gate,min(city.limit,a));
            points.add(new Point(t.x()+.5+a*DX[gate]-offset*DZ[gate],t.z()+.5+a*DZ[gate]+offset*DX[gate]));
        }
        points.add(new Point(t.x()+.5+8*DX[gate],t.z()+.5+8*DZ[gate]));
        points.add(new Point(t.x()+6.5,t.z()+6.5));
        for(int a:new int[]{10,CityForum.standOffset(city,market,0)})
            points.add(new Point(t.x()+.5+a*DX[market]-side*4*DZ[market],t.z()+.5+a*DZ[market]+side*4*DX[market]));
        return List.copyOf(points);
    }

    private void custody(ServerPlayer p){
        var book=VoyageBook.get(p.serverLevel());
        var held=book.parcels.ticket(owner);
        check(!book.locked()&&!book.charts(owner).any()&&RoadLoad.parcels(book,owner)==(held==null?0:grams)&&
                (held==null||held.equals(receipt)),"wrong contents or charge "+held);
        int n=ack;
        if((held!=null)!=(n%2==1)){
            n++;
            check(clicks==n&&n<=4,"unrequested custody change "+n);
            boolean delivery=n==4;
            check(delivery?arrived&&book.coins(owner)==6-fare+receipt.pay():
                    place.square(p.position())<=100&&book.coins(owner)==6,"wrong location or payment "+n);
            log("PARCEL_CHANGE kind="+kind+" n="+n+" grams="+RoadLoad.parcels(book,owner)+
                    " silver="+book.coins(owner)+" held="+(held!=null));
            ack=n;
        }
        long balance=n==4?6-fare+receipt.pay():(arrived||step==Step.RECEIPT)?6-fare:6;
        if(step!=Step.RIDE)check(book.coins(owner)==balance,"unexpected courier balance "+book.coins(owner));
    }
    @Override public void sample(ServerPlayer p){
        check(owner.equals(p.getUUID())&&p.getInventory().isEmpty()&&p.isAlive()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isInWall()&&!p.isInWaterOrBubble(),
                "invalid courier "+p.position());
        custody(p);
        if(step==Step.RIDE){
            check(ack==3,"parcel missing in transit");
            ride.sample(p);
        }else{
            if(step==Step.RECEIPT&&!arrived){
                ride.verify(p);
                check(ack==3&&VoyageBook.get(p.serverLevel()).coins(owner)==6-fare,"automatic handover");
                log("PARCEL_ARRIVE kind="+kind+" silver="+(6-fare)+" held=true automatic=false");
                arrived=true;
            }
            double stride=p.position().subtract(previous).horizontalDistance();
            check(!p.isPassenger()&&stride<1.2&&abs(previous.y-p.getY())<=1.2,"unsafe street walk "+p.position());
            walked+=stride;
        }
        previous=p.position();
    }
    private void go(Step next){age=0;step=next;}
    private boolean move(Minecraft mc,boolean inward){
        var point=street.get(at);
        if(walk.go(mc,point.x(),point.z(),at==0?.44:.66)&&mc.player.onGround()){
            if(at==(inward?street.size()-1:0))return true;
            at+=inward?1:-1;
        }
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean talk(Minecraft mc,String identity){
        if(age<9||mc.screen!=null)return false;
        actor=AtlasSmokeMarchRide.approach(mc,walk,identity);
        return actor!=null;
    }
    private void desk(WaystationClient.Desk ui,boolean home,int cash){
        var o=ui.offer;
        check(actor==ui.actor&&o.npc().equals(actor.getUUID())&&o.actor()==actor.getId()&&o.cash()==cash&&
                o.from()==(home?kind.city:kind.destination)&&o.to()==(home?kind.destination:kind.city)&&
                o.fare()==3&&!o.owned()&&!o.busy(),"wrong desk "+o);
    }
    private static void action(Button button,String key){
        check(button!=null&&button.visible&&button.active&&
                button.getMessage().getContents() instanceof TranslatableContents tc&&
                tc.getKey().equals("journey.crownatlas.march."+key),"missing parcel action "+key);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(step==Step.RIDE){
            if(ride.drive(mc,(game,label)->photo.test(game,shots.get(4+ride.frames().indexOf(label)))))
                go(Step.RECEIPT);
            return false;
        }
        var p=mc.player;
        check(++age<(step==Step.IN||step==Step.OUT?3000:600),
                "parcel timeout "+kind+" "+step+" at="+at+" feet="+p.position()+" view="+mc.screen+" hit="+mc.hitResult);
        var ui=age>=8&&mc.screen instanceof WaystationClient.Desk d?d:null;
        switch(step){
            case START->{move(mc,true);if(at==1)go(Step.TALK);}
            case TALK->{if(talk(mc,Waystation.id(kind.city,kind.destination)))go(Step.ASK);}
            case ASK->{
                if(ui==null)break;
                desk(ui,true,6);
                check(ui.parcelButton()==null&&ChartClient.asking()==null,"unexpected parcel on arrival");
                press(ui,ui.places());go(Step.GUIDE);
            }
            case GUIDE->{
                if(ui==null||!photo.test(mc,shots.get(0)))break;
                press(ui,ui.place(place));
                check(mc.screen==null&&ChartClient.asking()==place&&!ChartClient.roads().any(),"missing free directions");
                log("PARCEL_ASK kind="+kind+" silver=6 map=false target="+place.pos());
                at=0;go(Step.IN);
            }
            case IN->{
                check(ChartClient.asking()==place||place.square(p.position())<42,"early guide dismissal");
                if(move(mc,true)){
                    check(ChartClient.asking()==null&&place.square(p.position())<=36,"missed counter "+p.position());
                    go(Step.FIND);
                }
            }
            case FIND->{if(talk(mc,kind.stall))go(Step.OFFER);}
            case OFFER->{
                if(age<8||!(mc.screen instanceof TravellerClient.Conversation shop))break;
                var b=shop.parcelButton();
                action(b,clicks==1?"return":"take");
                if(clicks<2&&!photo.test(mc,shots.get(clicks+1)))break;
                clicks++;press(shop,b);go(Step.SYNC);
            }
            case SYNC->{
                if(mc.screen!=null||ack!=clicks||!Objects.equals(FreightClient.parcel(p),ack==2?null:receipt))break;
                if(ack<3)go(Step.FIND);
                else if(age>=10&&photo.test(mc,shots.get(3)))go(Step.OUT);
            }
            case OUT->{
                if(move(mc,false)){
                    check(receipt.equals(FreightClient.parcel(p)),"lost bundle on the walk out");
                    go(Step.RIDE);
                }
            }
            case RECEIPT->{if(arrived)go(Step.DRIVER);}
            case DRIVER->{if(talk(mc,kind.driver))go(Step.PAY);}
            case PAY->{
                if(ui==null)break;
                desk(ui,false,6-fare);
                var offer=ui.offer.parcel();
                check(offer!=null&&offer.action()==Action.DELIVER&&offer.ticket().equals(receipt)&&
                        receipt.equals(FreightClient.parcel(p)),"wrong handover terms");
                action(ui.parcelButton(),"deliver");
                if(!photo.test(mc,shots.get(7)))break;
                clicks++;press(ui,ui.parcelButton());go(Step.PAID);
            }
            case PAID->{if(mc.screen==null&&ack==4&&FreightClient.parcel(p)==null)go(Step.BACK);}
            case BACK->{if(talk(mc,kind.driver))go(Step.CHECK);}
            case CHECK->{
                if(ui==null)break;
                desk(ui,false,6-fare+receipt.pay());
                check(ui.parcelButton()==null&&ui.offer.parcel()==null&&ui.ride()!=null&&ui.ride().active,
                        "repeated handover or missing return ticket");
                if(photo.test(mc,shots.get(8))){
                    if(fare==0)press(ui,ui.guideRow(134));
                    else ui.onClose();
                    go(Step.CLOSE);
                }
            }
            case CLOSE->{return age>=18&&mc.screen==null&&FreightClient.parcel(p)==null;}
            default->throw new IllegalStateException("parcel phase "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        custody(p);
        check(step==Step.CLOSE&&arrived&&ack==4&&clicks==4&&walked>275&&p.onGround()&&!p.isPassenger()&&
                p.getInventory().isEmpty(),"incomplete parcel "+step+" walked="+walked);
        log("PARCEL_OK kind="+kind+" from="+kind.city+" to="+kind.destination+" returned=1 fare="+fare+" paid="+
                receipt.pay()+" silver="+(6-fare+receipt.pay())+" grams=0 duplicate=false fixture=false walked="+walked);
    }
}
