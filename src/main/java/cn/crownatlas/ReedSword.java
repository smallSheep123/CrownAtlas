package cn.crownatlas;

import java.util.Collection;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ItemAttributeModifierEvent;

/** One light blade, including the original sword already saved by the vault.
 * The real main-hand modifiers drive cooldown, the tooltip and every ordinary
 * attack. No extra damage event, cooldown timer or stack rewrite is needed. */
final class ReedSword {
    static final String KEY = "crownatlas:relic";
    static final String WARDEN = "reed_warden";
    // Vanilla player base 1 damage / 4 attacks per second. A normal iron sword
    // adds 5 and -2.4. This one exchanges one point for a ten-tick full swing.
    static final double EDGE = 4, SPEED = -2;

    private ReedSword() {}

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(ReedSword::equip);
    }

    static boolean marked(CompoundTag tag) {
        return tag != null && WARDEN.equals(tag.getString(KEY)) && !tag.contains("AttributeModifiers");
    }

    static boolean applies(ItemStack stack) {
        return stack.is(Items.IRON_SWORD) && marked(stack.getTag());
    }

    // Only replace the two vanilla entries we actually received. Keep their
    // UUIDs for the normal equipment tooltip and leave other modifiers alone.
    static AttributeModifier original(Collection<AttributeModifier> initial,
                                      Collection<AttributeModifier> active, double amount) {
        if (initial.size() != 1) return null;
        var base = initial.iterator().next();
        if (base.getOperation() != AttributeModifier.Operation.ADDITION
                || base.getAmount() != amount) return null;
        for (var current : active) if (current == base) return base;
        return null;
    }

    static AttributeModifier withAmount(AttributeModifier from, double amount) {
        return new AttributeModifier(from.getId(), from.getName(), amount, from.getOperation());
    }

    private static AttributeModifier base(ItemAttributeModifierEvent event, Attribute attr, double amount) {
        return original(event.getOriginalModifiers().get(attr), event.getModifiers().get(attr), amount);
    }

    private static void equip(ItemAttributeModifierEvent event) {
        if (event.getSlotType() != EquipmentSlot.MAINHAND || !applies(event.getItemStack())) return;
        var damage = base(event, Attributes.ATTACK_DAMAGE, 5);
        var speed = base(event, Attributes.ATTACK_SPEED, -2.4f);
        if (damage == null || speed == null) return;
        event.removeModifier(Attributes.ATTACK_DAMAGE, damage);
        event.removeModifier(Attributes.ATTACK_SPEED, speed);
        event.addModifier(Attributes.ATTACK_DAMAGE, withAmount(damage, EDGE));
        event.addModifier(Attributes.ATTACK_SPEED, withAmount(speed, SPEED));
    }
}
