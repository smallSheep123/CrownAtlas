package cn.crownatlas;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** One successful homecoming per sailor. A full pack leaves a named prize
 * on account at the correct pier. The caller checks the berth and position. */
record ConvoyPrize(String key,String field){
    static final int EARNED=1,COLLECTED=2;
    private CompoundTag row(UUID owner,int stage){
        var r=new CompoundTag();r.putInt("v",1);r.putUUID("sailor",owner);r.putInt(field,stage);
        return r;
    }
    int status(CompoundTag root,UUID who){
        if(root==null||!Freight.carrier(who))return -1;
        if(!root.contains(key))return 0;
        var r=root.getCompound(key);int stage=r.getInt(field);
        return (stage==EARNED||stage==COLLECTED)&&r.equals(row(who,stage))?stage:-1;
    }
    boolean transition(CompoundTag root,UUID who,int target){
        if((target!=EARNED&&target!=COLLECTED)||status(root,who)!=target-1)return false;
        root.put(key,row(who,target));return true;
    }
    void landed(ServerPlayer p,Supplier<ItemStack> prize,Component received,Component full){
        var root=CapeRange.record(p);
        if(!transition(root,p.getUUID(),EARNED))return;
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG,root);
        if(!retry(p,prize,received))p.sendSystemMessage(full);
    }
    boolean retry(ServerPlayer p,Supplier<ItemStack> prize,Component received){
        if(!p.isAlive()||p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL)return false;
        var root=CapeRange.record(p);
        if(status(root,p.getUUID())!=EARNED)return false;
        var bag=p.getInventory();int slot=bag.getFreeSlot();
        if(slot<0)return false;
        var stack=prize.get();
        if(stack.isEmpty()||!transition(root,p.getUUID(),COLLECTED))return false;
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG,root);
        bag.setItem(slot,stack);
        bag.setChanged();p.inventoryMenu.broadcastChanges();
        p.sendSystemMessage(received);
        return true;
    }
}
