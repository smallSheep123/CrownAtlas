package cn.crownatlas;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Bernard opens the commission only after the player asks. Each reply is
 * bound to this speaker, conversation and server-side price, and consumed once. */
final class GrainDesk {
    private GrainDesk(){}
    private static SimpleChannel wire;
    private static long serial;
    private record Handover(int actor,UUID id,int session,UUID battle){}
    record Pending(long token,GrainOrders.Quote quote){}
    private record Ask(int actor,UUID id,int session,int request,long token,GrainOrders.Act action){
        void write(FriendlyByteBuf b){
            b.writeVarInt(actor).writeUUID(id).writeVarInt(session).writeVarInt(request).writeLong(token);
            b.writeNullable(action,(buf,act)->buf.writeEnum(act));
        }
        static Ask read(FriendlyByteBuf b){
            return new Ask(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarInt(),b.readLong(),
                    b.readNullable(buf->buf.readEnum(GrainOrders.Act.class)));
        }
    }
    enum Reply {QUOTE,SIGNED,CANCELLED,PAID,STALE,FULL,CLOSED}
    record Page(int actor,UUID id,int session,int request,long token,GrainOrders.View view,
                GrainOrders.Demand demand,Reply reply,ReeveReport news){
        void write(FriendlyByteBuf b){
            b.writeVarInt(actor).writeUUID(id).writeVarInt(session).writeVarInt(request).writeLong(token);
            b.writeEnum(view.stage()).writeByte(view.done());
            b.writeVarInt(view.bonus());
            b.writeEnum(demand).writeEnum(reply);
            ReeveReport.write(b,news);
        }
        static Page read(FriendlyByteBuf b){
            return new Page(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarInt(),b.readLong(),
                    new GrainOrders.View(b.readEnum(GrainOrders.Stage.class),b.readUnsignedByte(),b.readVarInt()),
                    b.readEnum(GrainOrders.Demand.class),b.readEnum(Reply.class),ReeveReport.read(b));
        }
    }
    static void register(SimpleChannel channel){
        wire=channel;
        channel.registerMessage(31,Ask.class,Ask::write,Ask::read,(m,source)->{
            var ctx=source.get();var player=ctx.getSender();
            if(player!=null)ctx.enqueueWork(()->answer(player,m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(32,Page.class,Page::write,Page::read,(m,source)->{
            var ctx=source.get();
            ctx.enqueueWork(()->TravellerClient.grain(m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(34,Handover.class,(m,b)->{
            b.writeVarInt(m.actor).writeUUID(m.id).writeVarInt(m.session).writeUUID(m.battle);
        },b->new Handover(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readUUID()),(m,source)->{
            var ctx=source.get();var p=ctx.getSender();
            if(p!=null)ctx.enqueueWork(()->receive(p,m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        GreenBountyDesk.register(channel);
    }
    static void ask(Wayfarer w,int session,int request,Page seen,GrainOrders.Act act){
        wire.sendToServer(new Ask(w.getId(),w.getUUID(),session,request,seen==null?0:seen.token,act));
    }

    static void deliver(Wayfarer w,int session,UUID battle){
        wire.sendToServer(new Handover(w.getId(),w.getUUID(),session,battle));
    }
    static Wayfarer speaker(ServerPlayer p,int actor,UUID id,int session){
        var l=p.serverLevel();
        if(!p.isAlive()||p.isRemoved()||p.isSpectator()||p.hasDisconnected()||
                !(l.getChunkSource().getGenerator() instanceof MapGenerator)||
                !(l.getEntity(actor) instanceof Wayfarer w)||!w.getUUID().equals(id)||
                !GreenReeve.ID.equals(w.identity())||!w.isAlive()||w.isSleeping()||!w.speakingTo(p)||
                w.conversation()!=session||p.distanceToSqr(w)>25||!w.hasLineOfSight(p)||!p.hasLineOfSight(w))return null;
        return w;
    }
    private static void receive(ServerPlayer p,Handover request){
        var l=p.serverLevel();
        if(speaker(p,request.actor,request.id,request.session)==null||p.isCreative()||p.isPassenger()||
                l.dimension()!=net.minecraft.world.level.Level.OVERWORLD||!RoadCamp.single(l))return;
        var book=VoyageBook.get(l);
        var who=p.getUUID();
        var letter=book.post.held(who);
        if(letter==null||!letter.battle().equals(request.battle))return;
        var result=book.post.deliver(book,ReedFront.get(l),who,request.battle);
        if(result==ReedPost.Result.PAID)FreightWire.sync(p);
        p.displayClientMessage(switch(result){
            case PAID->ReedGateDesk.msg("post.paid",letter.view().pay(),book.coins(who));
            case FULL->ReedGateDesk.msg("post.full");
            case STALE->ReedGateDesk.msg("post.stale");
        },false);
    }
    private static void answer(ServerPlayer p,Ask ask){
        var w=speaker(p,ask.actor,ask.id,ask.session);
        if(w==null)return;
        var l=p.serverLevel();
        var book=VoyageBook.get(l);
        var who=p.getUUID();
        var reply=Reply.QUOTE;
        long clock=l.getDayTime();
        if(ask.action!=null){
            var old=w.grainOffer;
            if(old==null||old.token!=ask.token)return;
            w.grainOffer=null;
            reply=switch(book.orders.act(book,who,clock,old.quote,ask.action)){
                case STALE->Reply.STALE;
                case FULL->Reply.FULL;
                case OK->switch(ask.action){
                    case SIGN->Reply.SIGNED;
                    case CANCEL->Reply.CANCELLED;
                    case CLAIM->Reply.PAID;
                };
            };
            if(reply==Reply.PAID)FreightWire.sync(p);
        }
        var current=book.orders.quote(book,who,clock);
        var pending=current==null?null:new Pending(++serial,current);
        w.grainOffer=pending;
        var page=new Page(ask.actor,ask.id,ask.session,ask.request,pending==null?0:pending.token,
                current==null?new GrainOrders.View(GrainOrders.Stage.OPEN,0,0):current.view(),
                current==null?GrainOrders.Demand.NORMAL:current.demand(),current==null?Reply.CLOSED:reply,
                ReeveReport.at(p));
        wire.send(PacketDistributor.PLAYER.with(()->p),page);
    }
    static void receipt(ServerPlayer p,VoyageBook book,GrainOrders.View before){
        if(before.stage()!=GrainOrders.Stage.ACTIVE)return;
        var after=book.orders.view(p.getUUID());
        if(after.done()!=before.done()+1)return;
        p.displayClientMessage(after.stage()==GrainOrders.Stage.READY?
                Waystation.msg("order.return",after.bonus()):Waystation.msg("order.delivered",after.done()),false);
    }
}
