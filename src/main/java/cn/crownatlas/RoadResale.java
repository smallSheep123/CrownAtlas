package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static cn.crownatlas.EscortLedger.*;

/** A counter can take one specific item that this traveller recovered. A copy
 * of the stack is worthless once the shared purse has redeemed its receipt. */
record RoadResale(UUID owner,UUID run,int kind,int slot,int damage) {
    private static final String MARK="crownatlas:recovered";
    static final int SILVER=1;
    static void mark(ItemStack item,RoadSpoils grant){
        var stamp=new CompoundTag();
        stamp.putUUID("owner",grant.owner());stamp.putUUID("run",grant.run());
        item.addTagElement(MARK,stamp);
    }
    static RoadResale find(Company c,List<ItemStack> pack){
        if(c==null||c.active()||c.recovered.isEmpty())return null;
        for(int i=0;i<pack.size();i++){
            ItemStack item=pack.get(i);
            if(item.getCount()!=1||item.isEnchanted()||item.hasCustomHoverName())continue;
            int kind=item.is(Items.STONE_SWORD)?1:item.is(Items.BOW)?2:0;
            if(kind==0||item.getDamageValue()>=item.getMaxDamage())continue;
            var tag=item.getTagElement(MARK);
            if(tag==null||tag.size()!=2||!tag.hasUUID("owner")||!tag.hasUUID("run")
                    ||!c.owner.equals(tag.getUUID("owner")))continue;
            UUID run=tag.getUUID("run");
            if(c.recovered.getOrDefault(run,0)==kind)
                return new RoadResale(c.owner,run,kind,i,item.getDamageValue());
        }
        return null;
    }
    // Called only on the level thread after checking this exact live counter and quote.
    boolean sell(VoyageBook book,UUID who,Place place,List<ItemStack> pack,int index,long revision,long cash){
        var c=book.escorts.live(who);
        if(book.locked()||!owner.equals(who)||place==Place.FIELD||index!=0||
                c==null||c.revision!=revision||!EscortCapacity.optional(book.escorts,c)||
                cash!=book.coins(who)||cash>Long.MAX_VALUE-SILVER||!equals(find(c,pack)))return false;
        pack.set(slot,ItemStack.EMPTY);
        c.recovered.remove(run);c.change();book.escorts.revision++;
        book.credit(owner,SILVER);book.setDirty();
        return true;
    }
    static boolean trading(ServerPlayer p){
        return !p.hasDisconnected()&&!p.isCreative()&&p.serverLevel().getEntity(p.getUUID())==p;
    }
}
