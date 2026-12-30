package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.SaddleFreight.Result;
import static cn.crownatlas.SaddleFreight.View;

/** One server offer per click. A page carries existing receipts only. The
 * client can select one receipt in one direction, or relinquish the page. */
final class SaddleFreightWire {
    private SaddleFreightWire(){}
    static final int LIFETIME=800;
    private static SimpleChannel wire;
    private static final Map<ServerPlayer,Pending> pending=new WeakHashMap<>();
    static Component msg(String key,Object...args){
        return Component.translatable("journey.crownatlas.saddle.freight."+key,args);
    }
    // A zero previous token starts a screen. A zero new token closes it.
    record Page(long token,long previous,Result result,View view){
        void write(FriendlyByteBuf b){
            b.writeLong(token).writeLong(previous);
            if(previous!=0)b.writeEnum(result);
            if(token==0)return;
            b.writeUUID(view.owner()).writeUUID(view.horse()).writeVarInt(view.actor())
                    .writeVarLong(view.revision()).writeByte(view.handSlots()).writeByte(view.feed()).writeByte(view.iron());
            lots(b,view.hand());lots(b,view.cargo());
        }
        static Page read(FriendlyByteBuf b){
            long token=b.readLong(),previous=b.readLong();
            if(token==previous)throw new IllegalArgumentException("invalid page");
            Result result=previous==0?null:b.readEnum(Result.class);
            if(token==0)return new Page(0,previous,result,null);
            var owner=b.readUUID();var horse=b.readUUID();int actor=b.readVarInt();
            long revision=b.readVarLong();int slots=b.readUnsignedByte();
            if(owner.equals(horse)||revision<0||revision>Freight.LIMIT||slots<1||slots>2)
                throw new IllegalArgumentException("invalid carrier");
            int feed=b.readUnsignedByte(),iron=b.readUnsignedByte();
            var hand=lots(b,slots,revision);var cargo=lots(b,2-feed-iron,revision);
            for(var lot:hand)if(find(cargo,lot.serial())!=null)throw new IllegalArgumentException("duplicate cargo");
            return new Page(token,previous,result,new View(owner,horse,actor,revision,slots,hand,cargo,feed,iron));
        }
    }
    private static void lots(FriendlyByteBuf b,List<Freight.Bale> lots){
        b.writeByte(lots.size());
        for(var lot:lots)b.writeVarLong(lot.serial()).writeEnum(lot.good()).writeEnum(lot.cord()).writeByte(lot.rumour());
    }
    private static List<Freight.Bale> lots(FriendlyByteBuf b,int capacity,long revision){
        int n=b.readUnsignedByte();
        if(n>capacity)throw new IllegalArgumentException("too many parcels");
        var lots=new ArrayList<Freight.Bale>(n);
        for(int i=0;i<n;i++){
            long serial=b.readVarLong();
            if(serial>revision||find(lots,serial)!=null)throw new IllegalArgumentException("invalid receipt");
            lots.add(new Freight.Bale(serial,b.readEnum(Freight.Good.class),b.readEnum(Freight.Cord.class),b.readUnsignedByte()));
        }
        return lots;
    }
    static Freight.Bale find(List<Freight.Bale> lots,long serial){
        for(var lot:lots)if(lot.serial()==serial)return lot;
        return null;
    }
    record Choice(long token,int actor,UUID horse,long revision,long serial,boolean load){
        void write(FriendlyByteBuf b){
            b.writeLong(token);
            b.writeVarInt(actor).writeUUID(horse).writeVarLong(revision).writeVarLong(serial).writeBoolean(load);
        }
        static Choice read(FriendlyByteBuf b){
            return new Choice(b.readLong(),b.readVarInt(),b.readUUID(),b.readVarLong(),b.readVarLong(),b.readBoolean());
        }
    }
    record Pending(Page page,long until){
        boolean permits(UUID player,Choice c,long now){
            var v=page.view;
            return c.token==page.token&&now<until&&v.owner().equals(player)&&v.actor()==c.actor&&
                    v.horse().equals(c.horse)&&v.revision()==c.revision&&c.serial>0&&
                    find(c.load?v.hand():v.cargo(),c.serial)!=null;
        }
    }
    static void register(SimpleChannel channel){
        wire=channel;
        channel.registerMessage(2,Page.class,Page::write,Page::read,(page,s)->{
            var ctx=s.get();ctx.enqueueWork(()->SaddleFreightClient.receive(page));ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(3,Choice.class,Choice::write,Choice::read,(c,s)->{
            var ctx=s.get();var p=ctx.getSender();
            if(p!=null)ctx.enqueueWork(()->answer(p,c));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(SaddleFreightWire::interact);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p)clear(p);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p)clear(p);
        });
    }
    static void choose(Page page,long serial,boolean load){
        var v=page.view;
        wire.sendToServer(new Choice(page.token,v.actor(),v.horse(),v.revision(),serial,load));
    }
    private static void clear(ServerPlayer p){
        pending.remove(p);
        LandTradeWire.clear(p);
    }
    // Opening a road quote consumes this manifest. Its old port-lot
    // buttons must not remain usable while another screen owns the horse.
    static Pending takeForRoad(ServerPlayer p,long token){
        var q=pending.get(p);
        return q!=null&&q.page.token==token?pending.remove(p):null;
    }
    static boolean ready(ServerPlayer p){
        return p.containerMenu==p.inventoryMenu&&p.getMainHandItem().isEmpty()&&!p.isUsingItem();
    }
    private static void interact(PlayerInteractEvent.EntityInteract e){
        if(e.getHand()!=InteractionHand.MAIN_HAND||!(e.getEntity() instanceof ServerPlayer p)||
                !p.isShiftKeyDown()||!ready(p)||!(e.getTarget() instanceof Horse h)||
                !SaddleYard.owned(p.getUUID(),h))return;
        // Only intercept this server-side gesture on a deeded horse. Riding,
        // held items, other horses and the vanilla saddle menu stay vanilla.
        e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
        clear(p);
        var view=SaddleFreight.inspect(p,h);
        if(view==null){p.displayClientMessage(msg("locked"),true);return;}
        respond(p,0,null,view);
    }
    private static void respond(ServerPlayer p,long previous,Result result,View view){
        long token=0;
        if(view!=null){
            do{token=ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE);}while(token==previous);
        }
        var next=new Page(token,previous,result,view);
        if(view!=null)pending.put(p,new Pending(next,p.serverLevel().getGameTime()+LIFETIME));
        wire.send(PacketDistributor.PLAYER.with(()->p),next);
    }
    private static void answer(ServerPlayer p,Choice c){
        var q=pending.get(p);
        if(q==null||q.page.token!=c.token)return;
        pending.remove(p);
        if(c.serial==0)return;
        var level=p.serverLevel();
        if(!q.permits(p.getUUID(),c,level.getGameTime())){
            respond(p,c.token,Result.STALE,null);return;
        }
        if(!ready(p)||!(level.getEntity(c.actor) instanceof Horse horse)||!horse.getUUID().equals(c.horse)){
            respond(p,c.token,Result.AWAY,null);return;
        }
        var live=SaddleFreight.inspect(p,horse);
        if(live==null){respond(p,c.token,Result.AWAY,null);return;}
        if(!live.equals(q.page.view)){respond(p,c.token,Result.STALE,live);return;}
        var result=SaddleFreight.move(p,c.horse,c.revision,c.serial,c.load);
        respond(p,c.token,result,result==Result.MOVED?SaddleFreight.inspect(p,horse):live);
    }
}
