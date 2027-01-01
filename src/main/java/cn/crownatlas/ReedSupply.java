package cn.crownatlas;

import java.util.UUID;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** A quote holds identities and quantities, never the player's stack,
 * a combatant or a saved promise to deliver on some other patrol. */
final class ReedSupply {
    private ReedSupply(){}
    static boolean plain(ItemStack held){
        return held.is(Items.ARROW)&&!held.hasTag()&&ItemStack.isSameItemSameTags(held,new ItemStack(Items.ARROW));
    }
    static boolean safe(Vec3 player,Vec3 bow,Vec3 danger,boolean contact,boolean visible){
        return !contact&&visible&&RoadFooting.finite(player)&&RoadFooting.finite(bow)&&
                player.distanceToSqr(bow)<=3.25*3.25&&(danger==null||RoadFooting.finite(danger)&&
                danger.distanceToSqr(player)>16*16&&danger.distanceToSqr(bow)>16*16);
    }
    record Offer(ReedScreen.Offer visit,int body,int hotbar,int count,int spent,int supplied,int amount){
        boolean matches(ReedPatrol r,UUID id,int entity,Vec3 at,long now,int slot,int held){
            return r.active()&&entity==body&&slot==hotbar&&count==held&&amount>0&&r.needs(held)==amount&&
                    spent==r.spent()&&supplied==r.supplied()&&visit.matches(r.run(),id,at,now);
        }
    }
}
