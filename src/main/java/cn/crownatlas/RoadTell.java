package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.UseAnim;

/** What a sentry can actually see when an opponent faces them. Held
 * steel is cause for caution, never evidence that a swing has landed.
 * The duelist still needs time to recognise it and warm up the shield. */
final class RoadTell {
    private RoadTell(){}
    static boolean melee(ItemStack hand){
        if(hand.isEmpty())return false;
        var weapon=hand.getItem();
        return weapon instanceof SwordItem||weapon instanceof AxeItem||weapon instanceof TridentItem;
    }
    static Pose read(Player p,boolean trained){
        if(p.isBlocking())return Pose.GUARD;
        if(p.swinging)return Pose.RECOVERY;
        if(!trained)return Pose.OPEN;
        return weapon(p.getMainHandItem(),p.getUseItem());
    }
    static Pose weapon(ItemStack main,ItemStack raised){
        // Eating with the off hand, reading a spyglass, or just carrying a
        // bow must not pay for a shield raise. A visible draw is different.
        if(!raised.isEmpty()){
            var action=raised.getUseAnimation();
            return action==UseAnim.BOW||action==UseAnim.SPEAR?Pose.WINDUP:Pose.OPEN;
        }
        if(melee(main))return Pose.WINDUP;
        if(main.getItem() instanceof CrossbowItem&&CrossbowItem.isCharged(main))return Pose.WINDUP;
        return Pose.OPEN;
    }
}
