package cn.crownatlas;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.BirchWorks.*;

/** A smith's current conversation owns one quote. Coins, outputs and stock
 * are sent for display only. A reply can name only one existing offer. */
final class BirchWorksWire {
    private BirchWorksWire(){}
    static final int LIFE=800;
    private static SimpleChannel wire;
    private static final Map<ServerPlayer,Pending> pending=new WeakHashMap<>();
    private static final class Site {
        static final HouseholdPlan SMITHY=new HouseholdPlan(1,SettlementPlan.Use.FORGE);
    }
    static Component msg(String id,Object...args){
        return Component.translatable("journey.crownatlas.works."+id,args);
    }

    record Page(long token,long previous,UUID customer,int actor,UUID smith,int session,long cash,View view,
                int tomorrow,BirchOffice.Status office,BirchOffice.Aid aid){
        Page(long token,long previous,UUID customer,int actor,UUID smith,int session,long cash,View view,
             int tomorrow,BirchOffice.Status office){
            this(token,previous,customer,actor,smith,session,cash,view,tomorrow,office,BirchOffice.Aid.NONE);
        }
        Page(long token,long previous,UUID customer,int actor,UUID smith,int session,long cash,View view,int tomorrow){
            this(token,previous,customer,actor,smith,session,cash,view,tomorrow,BirchOffice.Status.NONE);
        }
        void write(FriendlyByteBuf b){
            b.writeLong(token);b.writeLong(previous);
            b.writeUUID(customer).writeVarInt(actor).writeUUID(smith).writeVarInt(session);
            if(token==0)return;
            b.writeVarLong(cash).writeVarLong(view.revision()).writeBoolean(view.owner()!=null);
            b.writeEnum(view.mode()).writeByte(view.stock());
            b.writeVarLong(view.till()).writeVarLong(view.made()).writeVarLong(view.day()).writeVarLong(view.supplied())
                    .writeVarInt(view.price()).writeByte(view.local());
            b.writeVarInt(view.arms()).writeVarInt(view.tools()).writeByte(tomorrow)
                    .writeByte(office.bits()|(aid.ordinal()<<4));
        }
        static Page read(FriendlyByteBuf b){
            long token=b.readLong(),previous=b.readLong();var customer=b.readUUID();
            int actor=b.readVarInt();var smith=b.readUUID();int session=b.readVarInt();
            if(token<0||previous<0||token==previous||!Freight.carrier(customer)||!Freight.carrier(smith)||
                    customer.equals(smith))throw new IllegalArgumentException("invalid smithy offer");
            if(token==0)return new Page(0,previous,customer,actor,smith,session,0,null,0);
            long cash=b.readVarLong();
            var v=new View(b.readVarLong(),b.readBoolean()?customer:null,b.readEnum(Mode.class),
                    b.readUnsignedByte(),b.readVarLong(),b.readVarLong(),b.readVarLong(),b.readVarLong(),
                    b.readVarInt(),b.readUnsignedByte(),b.readVarInt(),b.readVarInt());
            int tomorrow=b.readUnsignedByte();
            if(cash<0||tomorrow>1||v.revision()<0||v.stock()>6||v.till()<0||v.made()<0||v.day()<0||v.supplied()<0||
                    v.price()!=PRICE||v.local()>1||v.arms()<0||v.tools()<0)
                throw new IllegalArgumentException("invalid smithy account");
            int bits=b.readUnsignedByte(),option=bits>>>4;
            var office=BirchOffice.Status.read(bits&15,v.owner()!=null);
            var options=BirchOffice.Aid.values();
            if(option>=options.length||option!=0&&!office.serving())
                throw new IllegalArgumentException("invalid relief offer");
            return new Page(token,previous,customer,actor,smith,session,cash,v,tomorrow,office,options[option]);
        }
    }
    record Choice(long token,int actor,UUID smith,int session,long revision,Act action){
        void write(FriendlyByteBuf b){
            b.writeLong(token);b.writeVarInt(actor).writeUUID(smith).writeVarInt(session).writeVarLong(revision).writeEnum(action);
        }
        static Choice read(FriendlyByteBuf b){
            return new Choice(b.readLong(),b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarLong(),b.readEnum(Act.class));
        }
    }
    record Pending(Page page,long until,BridgeConsignment returned){
        Pending(Page page,long until){this(page,until,null);}
        boolean permits(UUID customer,Choice c,long now){
            return now<until&&page.customer.equals(customer)&&page.token==c.token&&page.actor==c.actor&&
                    page.smith.equals(c.smith)&&page.session==c.session&&page.view.revision()==c.revision&&
                    allowed(page,c.action);
        }
        boolean current(View view,long cash){return page.cash==cash&&page.view.equals(view);}
        boolean currentAid(VoyageBook book,long clock){
            return returned!=null&&returned==book.bridge.journey.trip()&&page.aid.offered()&&
                    page.aid==book.works.office.aid(book,page.customer,clock);
        }
    }
    static boolean allowed(Page page,Act a){
        var v=page.view;
        if(v==null||v.revision()>=Freight.LIMIT||a==null)return false;
        if(v.owner()==null)return a==Act.BUY&&page.cash>=v.price();
        if(!v.owner().equals(page.customer))return false;
        return switch(a){
            case TOOLS->v.mode()!=Mode.TOOLS;
            case ARMS->v.mode()!=Mode.ARMS;
            case PAUSE->v.mode()!=Mode.PAUSE;
            case COLLECT->v.till()>0&&page.cash<=Long.MAX_VALUE-v.till();
            case SELL->canSell(page.cash,v.till());
            case TAKE,LEAVE,FIT->page.office.permits(a,v.stock());
            case RELIEVE->page.office.serving()&&page.aid.offered()&&page.cash>=BirchOffice.RELIEF_COST;
            case BUY->false;
        };
    }
    static void register(SimpleChannel channel){
        wire=channel;
        channel.registerMessage(26,Page.class,Page::write,Page::read,(m,source)->{
            var ctx=source.get();ctx.enqueueWork(()->BirchWorksClient.receive(m));ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(27,Choice.class,Choice::write,Choice::read,(m,source)->{
            var ctx=source.get();var p=ctx.getSender();
            if(p!=null)ctx.enqueueWork(()->answer(p,m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void choose(Page page,Act a){
        wire.sendToServer(new Choice(page.token,page.actor,page.smith,page.session,page.view.revision(),a));
    }
    static void release(ServerPlayer p){pending.remove(p);}

    // The worker keeps to an aisle. A customer can stand elsewhere on the
    // same floor, but cannot buy through a doorway, a window or the ceiling.
    static boolean inside(Vec3 visitor,Vec3 smith){
        var plan=Site.SMITHY;var lot=plan.lot;
        if(!plan.inside(smith.x,smith.y,smith.z)||Math.abs(visitor.y-plan.floor)>.125||
                visitor.distanceToSqr(smith)>25)return false;
        double x=visitor.x-lot.x()-.5,z=visitor.z-lot.z()-.5;
        int dx=Routes.DX[lot.face()],dz=Routes.DZ[lot.face()];
        return Math.abs(x*dz-z*dx)<lot.a()-.5&&Math.abs(x*dx+z*dz)<lot.b()-.5;
    }
    static boolean facing(Vec3 eye,Vec3 look,AABB smith){
        var delta=smith.getCenter().subtract(eye);
        var box=smith.inflate(.24,.25,.24);
        return delta.x*look.x+delta.z*look.z>=0&&(box.contains(eye)||box.clip(eye,eye.add(look.scale(5))).isPresent());
    }
    private static boolean valid(ServerPlayer p,Wayfarer w){
        var l=p.serverLevel();
        return l.getServer().isSameThread()&&l.dimension()==Level.OVERWORLD&&
                l.getChunkSource().getGenerator() instanceof MapGenerator&&RoadCamp.single(l)&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&
                p.onGround()&&!p.isPassenger()&&!p.isSleeping()&&!p.isUsingItem()&&p.containerMenu==p.inventoryMenu&&
                l.getEntity(p.getUUID())==p&&w!=null&&w.level()==l&&w.isAlive()&&!w.isRemoved()&&!w.isSleeping()&&
                w.speakingTo(p)&&w.activity()==Wayfarer.Activity.TALK&&HouseholdPlan.SMITH.equals(w.identity())&&
                w.getUUID().equals(Wayfarer.stableId(l,HouseholdPlan.SMITH))&&l.getEntity(w.getUUID())==w&&
                l.isPositionEntityTicking(w.blockPosition())&&inside(p.position(),w.position())&&
                facing(p.getEyePosition(),p.getLookAngle(),w.getBoundingBox())&&
                RoadFooting.loaded(l,p.position(),w.position(),1)&&p.hasLineOfSight(w)&&w.hasLineOfSight(p);
    }
    private static View view(ServerPlayer p,VoyageBook b){
        long clock=p.serverLevel().getDayTime();
        return b.works.view(p.getUUID(),clock,b.ironSupply(),b.grainPrice(clock));
    }
    // This forecast may change before dawn. It never replaces the supply
    // used for today's settlement or grants stock on a client's say-so.
    static int forecast(VoyageBook b,long clock){return b.tomorrowGrain(clock)==3?0:1;}
    private static void send(ServerPlayer p,Page page){wire.send(PacketDistributor.PLAYER.with(()->p),page);}
    private static void quote(ServerPlayer p,Wayfarer w,VoyageBook b,long previous){
        long token;
        do{token=ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE);}while(token==previous);
        long clock=p.serverLevel().getDayTime();
        var q=new Page(token,previous,p.getUUID(),w.getId(),w.getUUID(),w.conversation(),b.coins(p.getUUID()),
                view(p,b),forecast(b,clock),b.works.office.status(b,p.getUUID()),b.works.office.aid(b,p.getUUID(),clock));
        pending.put(p,new Pending(q,p.serverLevel().getGameTime()+LIFE,q.aid.offered()?b.bridge.journey.trip():null));
        send(p,q);
    }
    static void show(ServerPlayer p,Wayfarer w){
        release(p);
        var l=p.serverLevel();
        if(!HouseholdPlan.daytime(l.getDayTime())){p.displayClientMessage(msg("hours"),true);return;}
        if(!valid(p,w)){p.displayClientMessage(msg("stale"),true);return;}
        var b=VoyageBook.get(l);
        if(b.locked()){EscortWire.tell(p,"broken");return;}
        var owner=b.works.owner();
        if(owner!=null&&!p.getUUID().equals(owner)){p.displayClientMessage(msg("other"),true);return;}
        quote(p,w,b,0);
    }
    private static void expired(ServerPlayer p,Page old){
        send(p,new Page(0,old.token,old.customer,old.actor,old.smith,old.session,0,null,0));
    }
    private static void answer(ServerPlayer p,Choice c){
        var q=pending.get(p);
        if(q==null||q.page.token!=c.token)return;
        release(p);
        var l=p.serverLevel();long clock=l.getDayTime();
        if(!q.permits(p.getUUID(),c,l.getGameTime())||!HouseholdPlan.daytime(clock)||
                !(l.getEntity(c.actor) instanceof Wayfarer w)||!c.smith.equals(w.getUUID())||
                c.session!=w.conversation()||!valid(p,w)){
            expired(p,q.page);return;
        }
        var b=VoyageBook.get(l);
        // A caravan may use its equipment while the smith is taking a
        // normal production order. Only the appointment depends on that flag.
        boolean office=c.action==Act.TAKE||c.action==Act.LEAVE||c.action==Act.FIT||c.action==Act.RELIEVE;
        if(b.locked()||!q.current(view(p,b),b.coins(p.getUUID()))||
                office&&!q.page.office.equals(b.works.office.status(b,p.getUUID()))||
                c.action==Act.RELIEVE&&!q.currentAid(b,clock)||
                !b.works.act(b,p.getUUID(),clock,q.page.view,q.page.cash,c.action)){
            expired(p,q.page);return;
        }
        if(q.page.cash!=b.coins(p.getUUID()))FreightWire.sync(p);
        quote(p,w,b,c.token);
    }
}
