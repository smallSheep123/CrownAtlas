package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static cn.crownatlas.EscortLedger.*;
import static net.minecraft.world.entity.EquipmentSlot.*;

/** Each line is a complete purchase from the local grain counter. The server
 * checks the real worn slots and packs every piece before charging silver. */
final class RoadKit {
    private RoadKit(){}
    static final int BUNDLE=12;
    static Component msg(String key,Object...args){
        return Component.translatable("journey.crownatlas.kit."+key,args);
    }
    static ItemStack[] pieces(Act order){
        return switch(order){
            case TAKE_BLADE,TAKE_BOW -> {
                var piece=new ItemStack(order==Act.TAKE_BLADE?Items.STONE_SWORD:Items.BOW);
                piece.setDamageValue(piece.getMaxDamage()-RoadSpoils.remaining(order));
                yield new ItemStack[]{piece};
            }
            case WEAPON -> new ItemStack[]{new ItemStack(Items.IRON_SWORD)};
            case SHIELD -> new ItemStack[]{new ItemStack(Items.SHIELD)};
            case BOW -> new ItemStack[]{new ItemStack(Items.BOW),new ItemStack(Items.ARROW,BUNDLE)};
            case ARROWS -> new ItemStack[]{new ItemStack(Items.ARROW,BUNDLE)};
            case MAIL -> new ItemStack[]{new ItemStack(Items.IRON_HELMET),new ItemStack(Items.IRON_CHESTPLATE),
                    new ItemStack(Items.IRON_LEGGINGS),new ItemStack(Items.IRON_BOOTS)};
            default -> throw new IllegalArgumentException("unknown gear");
        };
    }
    private static final EquipmentSlot[] ARMOUR={HEAD,CHEST,LEGS,FEET};
    record Put(EquipmentSlot worn,int slot,ItemStack stack){}
    record Plan(List<Put> pieces){
        void handOver(ServerPlayer p){
            for(var part:pieces){
                if(part.worn==null)p.getInventory().setItem(part.slot,part.stack);
                else p.setItemSlot(part.worn,part.stack);
            }
            p.getInventory().setChanged();
            p.inventoryMenu.broadcastChanges();
        }
    }
    static Plan assemble(ServerPlayer p,Act item){
        return pack(p,item,pieces(item));
    }
    // Local to the Sandford counter, not a new general escort order.
    static Plan spyglass(ServerPlayer p){
        return pack(p,null,new ItemStack[]{new ItemStack(Items.SPYGLASS)});
    }
    private static Plan pack(ServerPlayer p,Act item,ItemStack[] lots){
        var inv=p.getInventory();
        var order=new ArrayList<Put>();
        int next=0;
        for(int i=0;i<lots.length;i++){
            ItemStack lot=lots[i];
            var worn=item==Act.MAIL?ARMOUR[i]:item==Act.SHIELD?OFFHAND:null;
            if(worn!=null&&p.getItemBySlot(worn).isEmpty()){
                order.add(new Put(worn,-1,lot));continue;
            }
            if(lot.isStackable())for(int j=0;j<inv.items.size()&&!lot.isEmpty();j++){
                var have=inv.items.get(j);
                if(have.isEmpty()||!ItemStack.isSameItemSameTags(have,lot))continue;
                int take=Math.min(lot.getCount(),Math.min(have.getMaxStackSize(),inv.getMaxStackSize())-have.getCount());
                if(take<1)continue;
                var combined=have.copy();combined.grow(take);lot.shrink(take);
                order.add(new Put(null,j,combined));
            }
            if(lot.isEmpty())continue;
            while(next<inv.items.size()&&!inv.items.get(next).isEmpty())next++;
            if(next==inv.items.size())return null;
            order.add(new Put(null,next++,lot));
        }
        return new Plan(List.copyOf(order));
    }
}
