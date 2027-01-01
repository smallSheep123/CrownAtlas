package cn.crownatlas;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.LandLedger.*;

/** The server exchanges a nearby horse's open manifest for one road quote.
 * Only the order and the identity of that quote travel back to the server. */
final class LandTradeWire {
    private LandTradeWire(){}
    static final int RANGE=12;
    private static final Vec3 NORTH=new Vec3(3.5,79,-115.5);
    private static final Vec3 BRIDGE=new Vec3(133.5,84,-2.5);
    private static final Map<ServerPlayer,Pending> pending=new WeakHashMap<>();
    private static SimpleChannel wire;
    static Component msg(String key,Object...args){return Component.translatable("journey.crownatlas.land."+key,args);}
    enum Result { OPEN, MOVED, STALE, AWAY }
    private record Open(long token){}
    record Page(long token,long previous,Result result,int actor,long cash,View view,boolean duty){
        void write(FriendlyByteBuf b){
            b.writeLong(token);b.writeLong(previous);b.writeEnum(result);
            if(token==0)return;
            b.writeVarInt(actor).writeVarLong(cash).writeVarLong(view.revision()).writeByte(view.feed()).writeByte(view.iron());
            b.writeVarInt(view.wage()).writeVarInt(view.buy()).writeVarInt(view.sell()).writeUUID(view.owner()).writeUUID(view.horse())
                    .writeEnum(view.stop()).writeVarLong(view.day()).writeByte(view.portSlots()).writeByte(view.grainPrice())
                    .writeBoolean(duty);
        }
        static Page read(FriendlyByteBuf b){
            long token=b.readLong(),previous=b.readLong();
            var result=b.readEnum(Result.class);
            if(token<0||previous<=0||token==previous||
                    (token==0)!=(result==Result.STALE||result==Result.AWAY))
                throw new IllegalArgumentException("invalid road quote");
            if(token==0)return new Page(0,previous,result,0,0,null,false);
            int actor=b.readVarInt();long cash=b.readVarLong();
            var v=new View(b.readVarLong(),b.readUnsignedByte(),b.readUnsignedByte(),b.readVarInt(),
                    b.readVarInt(),b.readVarInt(),b.readUUID(),b.readUUID(),b.readEnum(Stop.class),
                    b.readVarLong(),b.readUnsignedByte(),b.readUnsignedByte());
            if(cash<0||v.revision()<0||v.day()<0||!Freight.carrier(v.owner())||!Freight.carrier(v.horse())||
                    v.owner().equals(v.horse())||v.feed()>1||
                    v.feed()+v.iron()+v.portSlots()>2||v.wage()<1||v.buy()<1||v.sell()<1||
                    v.grainPrice()<1||v.grainPrice()>3)throw new IllegalArgumentException("invalid road load");
            return new Page(token,previous,result,actor,cash,v,b.readBoolean());
        }
    }
    record Choice(long token,int actor,UUID horse,long revision,Action action){
        void write(FriendlyByteBuf b){
            b.writeLong(token);b.writeVarInt(actor).writeUUID(horse).writeVarLong(revision).writeBoolean(action!=null);
            if(action!=null)b.writeEnum(action);
        }
        static Choice read(FriendlyByteBuf b){
            return new Choice(b.readLong(),b.readVarInt(),b.readUUID(),b.readVarLong(),b.readBoolean()?b.readEnum(Action.class):null);
        }
    }
    record Pending(Page page,long until,long freight){
        boolean permits(UUID owner,Choice c,long now){
            var v=page.view;
            return !page.duty&&c.token==page.token&&c.action!=null&&now<until&&owner.equals(v.owner())&&
                    c.actor==page.actor&&v.horse().equals(c.horse)&&v.revision()==c.revision&&
                    allowed(v,page.cash,c.action);
        }
        boolean unchanged(View live,long cash,long revision){
            return cash==page.cash&&revision==freight&&page.view.equals(live);
        }
    }
    static boolean allowed(View v,long cash,Action a){
        boolean space=v.portSlots()+v.feed()+v.iron()<2;
        return switch(a){
            case ACCEPT->v.stop()==Stop.NORTH&&v.feed()==0&&space;
            case DELIVER->v.stop()==Stop.BRIDGE&&v.feed()>0&&cash<=Long.MAX_VALUE-v.wage();
            case RETURN->v.stop()==Stop.NORTH&&v.feed()>0;
            case BUY_IRON->v.stop()==Stop.BRIDGE&&space&&cash>=v.buy();
            case SELL_IRON->v.stop()==Stop.NORTH&&v.iron()>0&&cash<=Long.MAX_VALUE-v.sell();
        };
    }
    static Stop station(Vec3 owner,Vec3 horse){
        if(owner.distanceToSqr(NORTH)<=RANGE*RANGE&&horse.distanceToSqr(NORTH)<=RANGE*RANGE)return Stop.NORTH;
        if(owner.distanceToSqr(BRIDGE)<=RANGE*RANGE&&horse.distanceToSqr(BRIDGE)<=RANGE*RANGE)return Stop.BRIDGE;
        return Stop.ROAD;
    }
    // K reads the deed and the loaded entity index only. No chunk request,
    // saved horse coordinates, route order or trade token is involved.
    static Component guide(ServerPlayer p,VoyageBook book){
        var l=p.serverLevel();var owner=p.getUUID();
        if(l.dimension()!=Level.OVERWORLD||!l.getServer().isSameThread()||!RoadCamp.single(l)||
                l.getEntity(owner)!=p||!p.isAlive()||p.isRemoved()||p.hasDisconnected()||p.isSleeping()||
                p.isCreative()||p.isSpectator()||book.locked()||book.assigned(p)||book.escorts.active(owner)||
                owner.equals(book.packWork.helper())||book.march.free.fighting(p))return null;
        var id=book.mounts.owned(owner);
        int loads=book.land.count(id);
        if(id==null||loads==0)return null;
        var entity=l.getEntity(id);
        if(p.isPassenger()&&p.getVehicle()!=entity)return null;
        if(entity==null)return msg("ask");
        if(!(entity instanceof Horse h)||h.level()!=l||!h.isAlive()||h.isRemoved()||!SaddleYard.owned(owner,h))return null;
        if(!l.isPositionEntityTicking(h.blockPosition()))return msg("ask");
        int feed=book.land.carryingFeed(id)?1:0;
        return goal(p.position(),h.position(),feed,loads-feed);
    }
    static Component goal(Vec3 rider,Vec3 horse,int feed,int iron){
        if(feed<0||feed>1||iron<0||iron>2||feed+iron==0||feed+iron>2||
                !RoadFooting.finite(rider)||!RoadFooting.finite(horse))return null;
        if(!SaddleFreight.near(rider.distanceToSqr(horse)))return msg("ask");
        // A mixed load can be unloaded at either end. Between stations
        // finish the grain contract first, then point to the iron buyer.
        var here=station(rider,horse);
        if(feed>0&&here==Stop.BRIDGE||iron>0&&here==Stop.NORTH)return msg("here");
        var to=feed>0?BRIDGE:NORTH;
        var bearing=CompanionBearing.octant(to.x-rider.x,to.z-rider.z);
        return msg(feed>0?"goalFeed":"goalIron",CompanionWire.msg(bearing),Math.round(rider.distanceTo(to)));
    }
    static boolean facing(Vec3 eye,Vec3 look,AABB horse){
        // The player may have released sneak since clicking the horse.
        // Allow the change in eye height without accepting a backwards look.
        var delta=horse.getCenter().subtract(eye);
        if(delta.x*look.x+delta.z*look.z<0)return false;
        var body=horse.inflate(.18,.42,.18);
        return body.contains(eye)||body.clip(eye,eye.add(look.scale(5))).isPresent();
    }
    // Both screens follow a real right-click on the same horse. The mouse is
    // captured by the screen, so a sidestep must not break a second order.
    // Require the horse to remain in front and inside a 45 degree half-angle.
    // SaddleFreight.inspect separately enforces sight, ownership and reach.
    static boolean attending(Vec3 eye,Vec3 look,AABB horse){
        if(facing(eye,look,horse))return true;
        var d=horse.getCenter().subtract(eye);
        double dot=d.dot(look);
        return d.x*look.x+d.z*look.z>0&&dot>0&&d.lengthSqr()<=25&&
                2*dot*dot>=d.lengthSqr()*look.lengthSqr();
    }
    static void register(SimpleChannel channel){
        wire=channel;
        channel.registerMessage(4,Open.class,(o,b)->b.writeLong(o.token),b->new Open(b.readLong()),(o,s)->{
            var ctx=s.get();var p=ctx.getSender();
            if(p!=null)ctx.enqueueWork(()->enter(p,o.token));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(5,Page.class,Page::write,Page::read,(m,s)->{
            var ctx=s.get();ctx.enqueueWork(()->LandTradeClient.receive(m));ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(6,Choice.class,Choice::write,Choice::read,(c,s)->{
            var ctx=s.get();var p=ctx.getSender();
            if(p!=null)ctx.enqueueWork(()->answer(p,c));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void clear(ServerPlayer p){pending.remove(p);}
    static void open(long token){wire.sendToServer(new Open(token));}
    static void choose(Page page,Action a){
        wire.sendToServer(new Choice(page.token,page.actor,page.view.horse(),page.view.revision(),a));
    }
    private static void reply(ServerPlayer p,long previous,Result result,Horse horse,View v){
        long token=0;
        if(v!=null)do{token=ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE);}while(token==previous);
        var level=p.serverLevel();
        var b=VoyageBook.get(level);
        var page=new Page(token,previous,result,v==null?0:horse.getId(),v==null?0:b.coins(p.getUUID()),v,
                v!=null&&b.escorts.active(p.getUUID()));
        if(v!=null)pending.put(p,new Pending(page,level.getGameTime()+SaddleFreightWire.LIFETIME,b.market().revision));
        wire.send(PacketDistributor.PLAYER.with(()->p),page);
    }
    private static Horse target(ServerPlayer p,int actor,UUID id){
        if(!SaddleFreightWire.ready(p)||!(p.serverLevel().getEntity(actor) instanceof Horse h)||
                !h.getUUID().equals(id)||!attending(p.getEyePosition(),p.getLookAngle(),h.getBoundingBox()))return null;
        return h;
    }
    private static View preview(ServerPlayer p,Horse h){
        var l=p.serverLevel();var b=VoyageBook.get(l);long clock=l.getDayTime();
        return b.land.preview(p.getUUID(),h.getUUID(),station(p.position(),h.position()),clock,
                b.market().pack(h.getUUID()).size(),b.grainPrice(clock));
    }
    private static void enter(ServerPlayer p,long token){
        var q=SaddleFreightWire.takeForRoad(p,token);
        if(q==null)return;
        var before=q.page().view();
        if(!before.owner().equals(p.getUUID())||p.serverLevel().getGameTime()>=q.until()){
            reply(p,token,Result.STALE,null,null);return;
        }
        var h=target(p,before.actor(),before.horse());
        var live=SaddleFreight.inspect(p,h);
        if(live==null){reply(p,token,Result.AWAY,null,null);return;}
        if(!live.equals(before)){reply(p,token,Result.STALE,null,null);return;}
        reply(p,token,Result.OPEN,h,preview(p,h));
    }
    private static void answer(ServerPlayer p,Choice c){
        var q=pending.get(p);
        if(q==null||q.page.token!=c.token)return;
        pending.remove(p);
        if(c.action==null)return;
        var level=p.serverLevel();
        if(!q.permits(p.getUUID(),c,level.getGameTime())){reply(p,c.token,Result.STALE,null,null);return;}
        var h=target(p,c.actor,c.horse);
        if(SaddleFreight.inspect(p,h)==null){reply(p,c.token,Result.AWAY,null,null);return;}
        var b=VoyageBook.get(level);
        var live=preview(p,h);
        var priorOrder=b.orders.view(p.getUUID());
        if(!q.unchanged(live,b.coins(p.getUUID()),b.market().revision)||
                !LandLedger.transaction(b,p.getUUID(),c.horse,live.stop(),level.getDayTime(),q.page.view,q.page.cash,c.action)){
            reply(p,c.token,Result.STALE,null,null);return;
        }
        FreightWire.sync(p);
        if(c.action==Action.DELIVER)GrainDesk.receipt(p,b,priorOrder);
        if(c.action==Action.SELL_IRON&&b.ironSupply()==1&&b.works.owner()==null)
            p.displayClientMessage(Waystation.msg("works.hint",BirchWorks.PRICE),false);
        reply(p,c.token,Result.MOVED,h,preview(p,h));
    }
}
