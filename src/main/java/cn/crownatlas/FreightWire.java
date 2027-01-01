package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.Freight.*;

/** Offers exist only during a live face-to-face exchange. The client can
 * choose a row and the binding cord. All prices and balances stay server-side. */
final class FreightWire {
    private FreightWire(){}
    private static SimpleChannel wire;
    static int port(Wayfarer w){
        if(w.role()==Wayfarer.Role.TRAVELLER&&w.identity().equals(SaltStreet.FACTOR))return 6;
        if(w.role()==Wayfarer.Role.FOREMAN){
            int id=4+w.variant();
            if(Freight.port(id)&&w.identity().equals("harbour/"+id))return id;
        }
        return 0;
    }
    record Choice(int id,UUID actor,int session,long token,int row,Cord cord,CarrierDesk.Action action){}
    record Line(Good good,long serial,Cord cord,int unit,int left,int rumour){
        boolean buying(){return serial==0;}
        void write(FriendlyByteBuf b){
            b.writeEnum(good).writeVarLong(serial).writeEnum(cord).writeVarInt(unit).writeVarInt(left).writeVarInt(rumour);
        }
        static Line read(FriendlyByteBuf b){
            return new Line(b.readEnum(Good.class),b.readVarLong(),b.readEnum(Cord.class),b.readVarInt(),b.readVarInt(),b.readVarInt());
        }
    }
    record View(int id,UUID actor,int session,long token,int port,long cash,Result result,List<Line> rows,
                CarrierDesk.Page page){
        View(int id,UUID actor,int session,long token,int port,long cash,Result result,List<Line> rows){
            this(id,actor,session,token,port,cash,result,rows,CarrierDesk.EMPTY);
        }
        void write(FriendlyByteBuf b){
            b.writeVarInt(id).writeUUID(actor).writeVarInt(session).writeVarLong(token)
                    .writeVarInt(port).writeVarLong(cash).writeEnum(result).writeVarInt(rows.size());
            for(var line:rows)line.write(b);
            page.write(b);
        }
        static View read(FriendlyByteBuf b){
            int id=b.readVarInt();UUID uuid=b.readUUID();int session=b.readVarInt();long token=b.readVarLong();
            int port=b.readVarInt();long cash=b.readVarLong();var result=b.readEnum(Result.class);
            int n=b.readVarInt();
            if(n<0||n>4)throw new IllegalArgumentException("cargo rows");
            var items=new ArrayList<Line>(n);
            for(int i=0;i<n;i++)items.add(Line.read(b));
            return new View(id,uuid,session,token,port,cash,result,List.copyOf(items),CarrierDesk.Page.read(b));
        }
    }
    private record Quote(View view,long revision,long dispatch,long expires){}
    record Pack(int id,UUID player,int stamp,MarchDelivery.Kind shape,MarchDelivery.Ticket parcel){
        Pack(int id,UUID player,int stamp,MarchDelivery.Ticket ticket){
            this(id,player,stamp,ticket==null?null:ticket.kind(),ticket);
        }
        Pack publicView(){return new Pack(id,player,Rations.visible(stamp),shape,null);}
        void write(FriendlyByteBuf b){
            b.writeVarInt(id).writeUUID(player).writeVarInt(stamp);
            b.writeNullable(shape,(out,kind)->out.writeEnum(kind));
            if(shape!=null)b.writeVarInt(parcel==null?0:parcel.pay());
        }
        static Pack read(FriendlyByteBuf b){
            int id=b.readVarInt();var player=b.readUUID();int stamp=b.readVarInt();
            var shape=b.readNullable(in->in.readEnum(MarchDelivery.Kind.class));
            int pay=shape==null?0:b.readVarInt();
            return new Pack(id,player,stamp,shape,pay==0?null:new MarchDelivery.Ticket(shape,pay));
        }
    }
    private static long next;
    private static final Map<ServerPlayer,Quote> quotes=new WeakHashMap<>();
    private static final Map<ServerPlayer,Pack> sent=new WeakHashMap<>();
    static List<Line> lines(Freight market,UUID who,int port){
        var lines=new ArrayList<Line>(4);
        for(var g:GOODS)if(g.home==port){
            var ask=market.ask(g,port,true);
            lines.add(new Line(g,0,Cord.RED,ask.unit(),ask.available(),ask.rumour()));
        }
        for(var b:market.pack(who)){
            var bid=market.ask(b.good(),port,false);
            lines.add(new Line(b.good(),b.serial(),b.cord(),bid.unit(),bid.available(),0));
        }
        return List.copyOf(lines);
    }
    static void release(ServerPlayer p){quotes.remove(p);RationWire.release(p);MarchWire.release(p);}
    private static void answer(ServerPlayer p,Choice request){
        var level=p.serverLevel();
        if(!p.isAlive()||p.isSpectator()||!(level.getChunkSource().getGenerator() instanceof MapGenerator)||
                !(level.getEntity(request.id) instanceof Wayfarer w)||!w.isAlive()||!w.speakingTo(p)||
                w.conversation()!=request.session||!w.getUUID().equals(request.actor)||
                w.distanceToSqr(p)>25||!w.hasLineOfSight(p)||!p.hasLineOfSight(w)||
                !w.getUUID().equals(Wayfarer.stableId(level,w.identity())))return;
        int port=port(w);
        if(port==0)return;
        // Entering the freight panel retires the earlier personal handover.
        RationWire.release(p);
        var book=VoyageBook.get(level);
        long now=level.getGameTime();
        var who=p.getUUID();
        var receipt=quotes.remove(p);
        if(book.locked()||book.contract(who)!=null){
            respond(p,new View(request.id,request.actor,request.session,0,port,book.coins(who),Result.AWAY,List.of()));
            return;
        }
        var market=book.atMarket(now);
        Result result=Result.OPEN;
        var response=CarrierDesk.Reply.NONE;
        if(request.action!=CarrierDesk.Action.REFRESH&&(request.action!=CarrierDesk.Action.TRADE||
                request.token!=0||request.row!=-1)){
            boolean direct=request.action==CarrierDesk.Action.TRADE;
            if(direct)result=Result.STALE;
            else response=CarrierDesk.Reply.CHANGED;
            if(receipt!=null&&now<receipt.expires&&market.revision==receipt.revision){
                var view=receipt.view;
                if(request.id==view.id&&request.actor.equals(view.actor)&&request.session==view.session&&
                        view.port==port&&view.token==request.token&&view.cash==book.coins(who)){
                    if(direct&&request.row>=0&&request.row<view.rows.size()){
                        var row=view.rows.get(request.row);
                        result=book.trade(who,receipt.revision,port,row.good,row.serial,request.cord);
                    }else if(!direct){
                        response=CarrierDesk.issue(book,who,view,receipt.dispatch,request.action,request.row,now);
                    }
                    market=book.market();
                    sync(p);
                }
            }
        }
        if(++next<=0)next=1;
        var page=CarrierDesk.Page.of(book,who,book.travelTime(now),response);
        var view=new View(request.id,request.actor,request.session,next,port,book.coins(who),result,lines(market,who,port),page);
        quotes.put(p,new Quote(view,market.revision,book.consignment.revision(),now+1200));
        respond(p,view);
    }
    private static void respond(ServerPlayer p,View view){
        wire.send(PacketDistributor.PLAYER.with(()->p),view);
    }
    static void ask(Wayfarer w,int session){
        wire.sendToServer(new Choice(w.getId(),w.getUUID(),session,0,-1,Cord.RED,CarrierDesk.Action.TRADE));
    }
    static void choose(View v,int row,Cord cord){
        wire.sendToServer(new Choice(v.id,v.actor,v.session,v.token,row,cord,CarrierDesk.Action.TRADE));
    }
    static void dispatch(View v,CarrierDesk.Action op,int row){
        wire.sendToServer(new Choice(v.id,v.actor,v.session,v.token,row,Cord.RED,op));
    }
    private static Pack stamp(ServerPlayer p){
        var level=p.serverLevel();
        if(!(level.getChunkSource().getGenerator() instanceof MapGenerator))return new Pack(p.getId(),p.getUUID(),0,null);
        var book=VoyageBook.get(level);
        int code=book.onFoot(p.getUUID())|book.rations.emblem(p.getUUID());
        return new Pack(p.getId(),p.getUUID(),code,book.parcels.ticket(p.getUUID())).publicView();
    }
    static void sync(ServerPlayer p){
        var level=p.serverLevel();
        int code=0;
        MarchDelivery.Ticket parcel=null;
        if(level.getChunkSource().getGenerator() instanceof MapGenerator){
            var book=VoyageBook.get(level);
            code=book.market().receipt(p.getUUID(),book.contract(p.getUUID())!=null)|book.rations.emblem(p.getUUID());
            if(!book.locked())parcel=book.parcels.ticket(p.getUUID());
        }
        var previous=sent.get(p);
        if(previous!=null&&previous.stamp==code&&previous.parcel==parcel)return;
        // A nearby observer can see the cargo, never the private quote.
        var packet=new Pack(p.getId(),p.getUUID(),code,parcel);
        sent.put(p,packet);
        wire.send(PacketDistributor.PLAYER.with(()->p),packet);
        if(previous==null?Rations.visible(code)!=0||parcel!=null:
                previous.shape!=packet.shape||Rations.visible(previous.stamp)!=Rations.visible(code))
            wire.send(PacketDistributor.TRACKING_ENTITY.with(()->p),packet.publicView());
    }
    private static void tracking(PlayerEvent.StartTracking event){
        if(event.getTarget() instanceof ServerPlayer other&&event.getEntity() instanceof ServerPlayer viewer)
            wire.send(PacketDistributor.PLAYER.with(()->viewer),stamp(other));
    }
    static void register(SimpleChannel c){
        wire=c;
        c.registerMessage(5,Choice.class,(m,b)->b.writeVarInt(m.id).writeUUID(m.actor).writeVarInt(m.session)
                        .writeVarLong(m.token).writeVarInt(m.row).writeEnum(m.cord).writeEnum(m.action),
                b->new Choice(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarLong(),b.readVarInt(),b.readEnum(Cord.class),b.readEnum(CarrierDesk.Action.class)),
                (m,s)->{
                    var ctx=s.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->answer(p,m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        c.registerMessage(6,View.class,View::write,View::read,(m,s)->{
            var ctx=s.get();ctx.enqueueWork(()->FreightClient.receive(m));ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        c.registerMessage(7,Pack.class,Pack::write,Pack::read,(m,s)->{
                    var ctx=s.get();ctx.enqueueWork(()->FreightClient.wear(m));ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(FreightWire::tracking);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p){sent.remove(p);release(p);}
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p){sent.remove(p);release(p);sync(p);}
        });
        // Covers cancellation after walking ashore, death and restored trips.
        // No per-frame inventory packets or queries against remote districts.
        bus.addListener((TickEvent.PlayerTickEvent e)->{
            if(e.phase==TickEvent.Phase.END&&e.player instanceof ServerPlayer p&&(p.tickCount==3||p.tickCount%20==0)){
                if(p.tickCount==3)sent.remove(p);
                sync(p);
            }
        });
    }
}
