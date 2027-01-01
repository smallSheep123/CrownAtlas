package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** One hunter at the surviving woodland shelter. No accept flag and no client claim packet. */
final class GreyHunter {
    static final String ID="woodland/grey/hunter";
    private static final String PAID="crownatlas:grey_arrows";
    private static final Vec3 HERE=new Vec3(70.5,101,-568.5);
    private static final BlockPos FEET=BlockPos.containing(HERE);
    private static final int COUNT=12;
    private Wayfarer hunter;

    void tick(ServerLevel l,ServerPlayer p){
        if(hunter!=null&&(hunter.isRemoved()||hunter.level()!=l))hunter=null;
        if(p==null||p.isRemoved()||p.hasDisconnected()||!p.isAlive()||p.isSpectator()||
                p.distanceToSqr(HERE)>(hunter==null?48*48:76*76)||
                !(l.getChunkSource().getGenerator() instanceof MapGenerator)||!l.isPositionEntityTicking(FEET)||
                !WoodlandWatch.shelter(l)||!l.getBlockState(FEET.below()).isFaceSturdy(l,FEET.below(),net.minecraft.core.Direction.UP)){
            if(hunter!=null){hunter.discard();hunter=null;}
            return;
        }
        if(hunter==null){
            var existing=l.getEntity(Wayfarer.stableId(l,ID));
            if(existing instanceof Wayfarer w&&ID.equals(w.identity()))hunter=w;
            else {
                if(existing!=null)return;
                var w=Wayfarer.create(l,Wayfarer.Role.TRAVELLER,ID);
                w.moveTo(HERE.x,HERE.y,HERE.z,-30f,0);
                w.setYHeadRot(-30);w.setYBodyRot(-30);
                if(!l.noCollision(w)||!l.getEntities(w,w.getBoundingBox(),e->e.isAlive()&&!e.isSpectator()).isEmpty()||
                        !l.addFreshEntity(w))return;
                hunter=w;
            }
        }
        if(!hunter.busy())hunter.noticeCustomer(p);
    }
    static boolean paid(ServerPlayer p){
        // A present, even malformed, receipt can never be turned into another claim.
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains(PAID);
    }
    enum Speech { SCOUT, READY, FULL, DONE }
    record Reply(int id,UUID npc,int session,Speech speech){
        String line(){return speech.name().toLowerCase(Locale.ROOT);}
    }
    static void register(SimpleChannel wire){
        wire.registerMessage(17,Reply.class,(m,b)->{
            b.writeVarInt(m.id);b.writeUUID(m.npc);b.writeVarInt(m.session);b.writeEnum(m.speech);
        },b->new Reply(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readEnum(Speech.class)),(m,source)->{
            var ctx=source.get();ctx.enqueueWork(()->TravellerClient.hunter(m));ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void show(SimpleChannel wire,ServerPlayer p,Wayfarer w){
        var l=p.serverLevel();
        if(!RoadCamp.single(l)||p.isRemoved()||!p.isAlive()||p.isSpectator()||p.hasDisconnected()||
                w.level()!=l||!w.isAlive()||!w.speakingTo(p)||w.distanceToSqr(p)>25||!w.hasLineOfSight(p)||
                !ID.equals(w.identity())||w.distanceToSqr(HERE)>4||!WoodlandWatch.shelter(l)||
                l.getEntity(Wayfarer.stableId(l,ID))!=w){
            if(w.speakingTo(p))w.endConversation();
            return;
        }
        var result=deliver(p);
        var book=VoyageBook.get(l);
        if(!book.locked())book.march.signs.offer(p,w);
        wire.send(PacketDistributor.PLAYER.with(()->p),new Reply(w.getId(),w.getUUID(),w.conversation(),result));
    }
    private static Speech deliver(ServerPlayer p){
        if(paid(p))return Speech.DONE;
        if(!WoodlandWatch.cleared(p)||p.isCreative())return Speech.SCOUT;
        var root=p.getPersistentData();
        if(!root.contains(Player.PERSISTED_NBT_TAG,Tag.TAG_COMPOUND))return Speech.SCOUT;
        var saved=root.getCompound(Player.PERSISTED_NBT_TAG);
        var arrows=new ItemStack(Items.ARROW,COUNT);
        var inv=p.getInventory();
        // One slot, one server-side transaction. A full pack keeps its unclaimed reward.
        for(int i=0;i<inv.items.size();i++){
            var stack=inv.items.get(i);
            if(stack.isEmpty())inv.setItem(i,arrows);
            else if(ItemStack.isSameItemSameTags(stack,arrows)&&stack.getCount()<=stack.getMaxStackSize()-COUNT)
                stack.grow(COUNT);
            else continue;
            saved.putBoolean(PAID,true);
            root.put(Player.PERSISTED_NBT_TAG,saved);
            inv.setChanged();
            p.inventoryMenu.broadcastChanges();
            return Speech.READY;
        }
        return Speech.FULL;
    }
}
