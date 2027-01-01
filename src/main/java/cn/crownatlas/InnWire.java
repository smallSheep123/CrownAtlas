package cn.crownatlas;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** The player asks for a slot of a specific offer. No client-supplied item,
 * quantity, weight or position is accepted. The host drops the snapshot on goodbye. */
final class InnWire {
    private InnWire(){}
    private static SimpleChannel wire;
    private static long serial;
    private static final int OPEN=-1,BACK=-2;
    private record Click(int actor,UUID npc,int session,int request,long token,int slot,boolean single){
        void write(FriendlyByteBuf b){
            b.writeVarInt(actor).writeUUID(npc).writeVarInt(session).writeVarInt(request)
                    .writeVarLong(token).writeByte(slot).writeBoolean(single);
        }
        static Click read(FriendlyByteBuf b){
            return new Click(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarInt(),b.readVarLong(),b.readByte(),b.readBoolean());
        }
    }
    record View(int actor,UUID npc,int session,int request,long token,List<ItemStack> slots,
                List<ItemStack> pack,int grams,String status){
        void write(FriendlyByteBuf b){
            b.writeVarInt(actor).writeUUID(npc).writeVarInt(session).writeVarInt(request).writeVarLong(token)
                    .writeVarInt(grams).writeUtf(status,16);
            slots.forEach(b::writeItem);
            pack.forEach(b::writeItem);
        }
        private static List<ItemStack> items(FriendlyByteBuf b,int count){
            var out=new ArrayList<ItemStack>(count);
            for(int i=0;i<count;i++)out.add(b.readItem());
            return out;
        }
        static View read(FriendlyByteBuf b){
            int actor=b.readVarInt();UUID npc=b.readUUID();
            int session=b.readVarInt(),request=b.readVarInt();long token=b.readVarLong();
            int grams=b.readVarInt();String status=b.readUtf(16);
            return new View(actor,npc,session,request,token,items(b,InnLocker.SLOTS),items(b,36),grams,status);
        }
    }
    static void register(SimpleChannel channel){
        wire=channel;
        channel.registerMessage(29,Click.class,Click::write,Click::read,(m,source)->{
            var ctx=source.get();var p=ctx.getSender();
            if(p!=null)ctx.enqueueWork(()->answer(p,m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(30,View.class,View::write,View::read,(m,source)->{
            var ctx=source.get();ctx.enqueueWork(()->TravellerClient.inn(m));ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void send(Wayfarer w,int session,int request,View previous,int slot,boolean single){
        wire.sendToServer(new Click(w.getId(),w.getUUID(),session,request,
                previous==null?0:previous.token(),slot,single));
    }
    private static boolean same(List<ItemStack> live,List<ItemStack> prior){
        if(live==null||live.size()!=prior.size())return false;
        for(int i=0;i<prior.size();i++)if(!ItemStack.matches(live.get(i),prior.get(i)))return false;
        return true;
    }
    private static void answer(ServerPlayer p,Click c){
        if(c.slot<BACK||c.slot>=36+InnLocker.SLOTS||!p.isAlive()||p.isSpectator()||p.isRemoved()||
                !(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator)||
                !(p.level().getEntity(c.actor) instanceof Wayfarer w)||!w.getUUID().equals(c.npc)||
                !w.isAlive()||w.isSleeping()||
                !w.speakingTo(p)||w.conversation()!=c.session||p.distanceToSqr(w)>36||!w.hasLineOfSight(p))return;
        var site=InnLocker.site(w.identity());
        if(site==null||!HouseholdLife.atInn(p.serverLevel(),w))return;
        var previous=w.innOffer;
        if(c.slot==BACK){w.innOffer=null;return;}
        // Let an already open transaction finish if dusk falls mid-conversation.
        if(c.slot==OPEN&&!InnLocker.open(w))return;
        String status="";
        if(c.slot!=OPEN){
            if(previous==null||previous.token()!=c.token||previous.session()!=c.session||
                    previous.actor()!=c.actor||!previous.npc().equals(c.npc))return;
            w.innOffer=null;
            if(!same(p.getInventory().items,previous.pack())||!same(InnLocker.read(p,site),previous.slots()))
                status="stale";
            else status=InnLocker.move(p,w,c.slot<36,c.slot<36?c.slot:c.slot-36,c.single);
        }
        var box=InnLocker.read(p,site);
        if(box==null){status="locked";box=Collections.nCopies(InnLocker.SLOTS,ItemStack.EMPTY);}
        var bag=new ArrayList<ItemStack>(36);
        for(int i=0;i<36;i++)bag.add(p.getInventory().getItem(i).copy());
        int grams=RoadLoad.read(p,VoyageBook.get(p.serverLevel())).grams();
        var next=new View(w.getId(),w.getUUID(),c.session,c.request,++serial,box,bag,grams,status);
        w.innOffer=next;
        wire.send(PacketDistributor.PLAYER.with(()->p),next);
    }
}
