package cn.crownatlas;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.registries.ForgeRegistries;

/** A personal, local deposit. Forge copies PlayerPersisted on respawn.
 * Both halves of a transfer live in the same player save. */
final class InnLocker {
    private InnLocker(){}
    static final String ACTOR="household/green/1";
    static final String REED_ACTOR="household/reed/2";
    static final int SLOTS=9;
    private static final String KEY="crownatlas:inn_locker/green";
    private static final int VERSION=1;

    // Keep the first inn's v1 tag exactly in place. No fallback or migration
    // between towns, including when one inn's tag is missing or unreadable.
    enum Site {
        GREEN(KEY,"title",ACTOR),REED("crownatlas:inn_locker/reed","reedTitle",REED_ACTOR),
        WHEAT("crownatlas:inn_locker/wheat","wheatTitle",115,123),
        COPPER("crownatlas:inn_locker/copper","copperTitle",135,136);
        final String key,title,actor;
        final int town,to;
        Site(String key,String title,String actor){this(key,title,actor,-1,-1);}
        Site(String key,String title,int town,int to){this(key,title,"coach/"+town+"/"+to,town,to);}
        Site(String key,String title,String actor,int town,int to){
            this.key=key;this.title=title;this.actor=actor;this.town=town;this.to=to;
        }
        boolean station(){return to>=0;}
    }
    static Site site(String actor){
        for(var site:Site.values())if(site.actor.equals(actor))return site;
        return null;
    }
    static Site station(int town){
        for(var site:Site.values())if(site.station()&&site.town==town)return site;
        return null;
    }
    static boolean open(Wayfarer keeper){
        var site=site(keeper.identity());
        return site!=null&&(site!=Site.REED||HouseholdPlan.daytime(keeper.level().getDayTime()));
    }
    // Only the exact departure serves this bag. The other gate and the
    // map seller can point there, never transact or select a different site.
    static boolean atDesk(ServerPlayer p,Wayfarer keeper){
        var site=site(keeper.identity());
        if(site==null)return false;
        if(!site.station())return HouseholdLife.atInn(p.serverLevel(),keeper);
        return !p.isPassenger()&&!p.isSleeping()&&keeper.role()==Wayfarer.Role.COURIER&&
                p.serverLevel().getEntity(keeper.getUUID())==keeper&&Waystation.driver(p,keeper);
    }

    /** First release accepts vanilla objects, including marked gear. A
     * portable inventory needs its own weight and ownership rules first. */
    private static boolean allowed(ItemStack stack){
        if(stack.isEmpty()||stack.getCount()>Math.min(64,stack.getMaxStackSize())||
                stack.is(Items.BUNDLE)||!stack.getItem().canFitInsideContainerItems()||
                stack.getCapability(ForgeCapabilities.ITEM_HANDLER).isPresent())return false;
        var key=ForgeRegistries.ITEMS.getKey(stack.getItem());
        if(key==null||!key.getNamespace().equals("minecraft"))return false;
        var tag=stack.getTag();
        if(tag==null)return true;
        // Shields may carry a BlockEntityTag with their banner pattern.
        var block=tag.getCompound("BlockEntityTag");
        return !tag.contains("Items")&&!block.contains("Items")&&!block.contains("LootTable");
    }

    private static CompoundTag encode(UUID owner,List<ItemStack> box){
        var data=new CompoundTag();
        data.putInt("v",VERSION);
        data.putUUID("owner",owner);
        var slots=new CompoundTag();
        for(int i=0;i<SLOTS;i++){
            var stack=box.get(i);
            if(!stack.isEmpty())slots.put(Integer.toString(i),stack.save(new CompoundTag()));
        }
        data.put("slots",slots);
        return data;
    }

    /** Missing item IDs, unknown formats and lossy conversions lock the
     * deposit in place. Never replace unreadable gear with an empty slot. */
    private static List<ItemStack> decode(UUID owner,CompoundTag data){
        var box=new ArrayList<>(Collections.nCopies(SLOTS,ItemStack.EMPTY));
        if(data==null)return box;
        if(data.getInt("v")!=VERSION||!data.hasUUID("owner")||!owner.equals(data.getUUID("owner"))||
                !data.contains("slots",Tag.TAG_COMPOUND))return null;
        var slots=data.getCompound("slots");
        for(int i=0;i<SLOTS;i++){
            String key=Integer.toString(i);
            if(!slots.contains(key))continue;
            if(!slots.contains(key,Tag.TAG_COMPOUND))return null;
            var stack=ItemStack.of(slots.getCompound(key).copy());
            if(!allowed(stack))return null;
            box.set(i,stack);
        }
        return data.equals(encode(owner,box))?box:null;
    }

    static List<ItemStack> read(ServerPlayer p,Site site){
        if(site==null)return null;
        var root=p.getPersistentData();
        String base=Player.PERSISTED_NBT_TAG;
        if(root.contains(base)&&!root.contains(base,Tag.TAG_COMPOUND))return null;
        var saved=root.getCompound(base);
        if(saved.contains(site.key)&&!saved.contains(site.key,Tag.TAG_COMPOUND))return null;
        return decode(p.getUUID(),saved.contains(site.key)?saved.getCompound(site.key):null);
    }

    /** Stage replacements only. The pack list still references live stacks. */
    private static int place(List<ItemStack> target,ItemStack source,int count){
        int left=count;
        int empty=-1;
        for(int i=0;i<target.size()&&left>0;i++){
            var have=target.get(i);
            if(have.isEmpty()){
                if(empty<0)empty=i;
                continue;
            }
            if(!have.isStackable()||!ItemStack.isSameItemSameTags(have,source))continue;
            int add=Math.min(left,Math.min(64,have.getMaxStackSize())-have.getCount());
            if(add<=0)continue;
            target.set(i,have.copyWithCount(have.getCount()+add));
            left-=add;
        }
        if(left>0&&empty>=0){
            target.set(empty,source.copyWithCount(left));
            left=0;
        }
        return count-left;
    }

    // The caller authenticates the live conversation and one-use offer.
    // Use the real inventory indexes, never armour, off hand or carried slot.
    static String move(ServerPlayer p,Wayfarer keeper,boolean deposit,int slot,boolean single){
        if(!p.serverLevel().getServer().isSameThread()||!p.isAlive()||p.isRemoved()||p.hasDisconnected()||
                p.isCreative()||p.isSpectator()||p.containerMenu!=p.inventoryMenu||
                !p.inventoryMenu.getCarried().isEmpty()||slot<0||slot>=(deposit?36:SLOTS))return "invalid";
        var site=site(keeper.identity());
        if(site==null||!keeper.speakingTo(p)||!atDesk(p,keeper))return "invalid";
        var box=read(p,site);
        if(box==null)return "locked";
        var inventory=p.getInventory();
        var pack=new ArrayList<>(inventory.items.subList(0,36));
        var from=deposit?pack:box;
        var source=from.get(slot);
        if(source.isEmpty())return "invalid";
        if(!allowed(source))return "blocked";
        int moved=place(deposit?box:pack,source,single?1:source.getCount());
        if(moved==0)return "full";
        from.set(slot,moved==source.getCount()?ItemStack.EMPTY:source.copyWithCount(source.getCount()-moved));
        var data=encode(p.getUUID(),box);
        if(deposit&&decode(p.getUUID(),data)==null)return "blocked";

        var root=p.getPersistentData();
        var saved=root.getCompound(Player.PERSISTED_NBT_TAG);
        saved.put(site.key,data);
        root.put(Player.PERSISTED_NBT_TAG,saved);
        for(int i=0;i<pack.size();i++)if(pack.get(i)!=inventory.items.get(i))inventory.setItem(i,pack.get(i));
        inventory.setChanged();
        p.inventoryMenu.broadcastChanges();
        return "ok";
    }
}
