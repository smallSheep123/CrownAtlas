package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.*;

/** The equipment event and actual combat are checked in regional_vault_watch.
 * No bootstrap, registry or player is needed for this part of the check. */
public final class ReedSwordCheck {
    private static int checks;
    private static void check(boolean pass, String why) {
        checks++;
        if (!pass) throw new AssertionError(why);
    }

    private static void attribute(double initial, double revised) {
        var id = new UUID(8, 12);
        var base = new AttributeModifier(id, "Weapon modifier", initial, ADDITION);
        var other = new AttributeModifier(new UUID(8, 34), "External", 1, ADDITION);
        var source = List.of(base);
        var mixed = List.of(other, base);
        check(ReedSword.original(source, mixed, initial) == base, "wrong original");
        var changed = ReedSword.withAmount(base, revised);
        check(changed.getId().equals(id) && changed.getName().equals(base.getName())
                && changed.getOperation() == ADDITION && changed.getAmount() == revised, "identity");
        check(base.getAmount() == initial && other.getAmount() == 1, "mutated defaults");
        check(ReedSword.original(source, List.of(changed, other), initial) == null, "double application");
        check(ReedSword.original(source, List.of(other), initial) == null, "reinstalled removed modifier");
        check(ReedSword.original(List.of(), mixed, initial) == null, "missing base");
        check(ReedSword.original(mixed, mixed, initial) == null, "unknown weapon");
        for (var op : List.of(MULTIPLY_BASE, MULTIPLY_TOTAL)) {
            var scaled = List.of(new AttributeModifier(id, "Scaled", initial, op));
            check(ReedSword.original(scaled, scaled, initial) == null, "rewrote multiplicative equipment");
        }
        for (double amount : new double[]{Math.nextDown(initial), Math.nextUp(initial), Double.NaN})
            check(ReedSword.original(source, mixed, amount) == null, "unexpected amount");
    }

    public static void main(String[] args) throws Exception {
        var tag = new CompoundTag();
        check(!ReedSword.marked(null) && !ReedSword.marked(tag), "plain iron sword");
        tag.putString("display", "Reedbay Warden's Arming Sword");
        check(!ReedSword.marked(tag), "renaming must not apply");
        tag.putString("crownatlas:relic", "reed_warden");
        var display = new CompoundTag();
        display.putString("Name", "{\"translate\":\"journey.crownatlas.reed.loot\"}");
        tag.put("display", display);
        for (int wear : new int[]{0, 1, 37, 249}) {
            tag.putInt("Damage", wear);
            var copy = tag.copy();
            var bytes = new ByteArrayOutputStream();
            NbtIo.writeCompressed(tag, bytes);
            var loaded = NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
            check(ReedSword.marked(loaded) && ReedSword.marked(loaded), "original or worn relic");
            check(loaded.equals(copy) && tag.equals(copy), "equipping wrote to NBT");
            loaded.put("AttributeModifiers", new ListTag());
            check(!ReedSword.marked(loaded), "custom weapon conflict");
        }
        tag.putString("crownatlas:relic", "reed_warden_2");
        check(!ReedSword.marked(tag), "other relic");
        tag.putInt("crownatlas:relic", 1);
        check(!ReedSword.marked(tag), "malformed relic");
        attribute(5, ReedSword.EDGE);
        attribute(-2.4f, ReedSword.SPEED);
        double damage = 1 + ReedSword.EDGE, speed = 4 + ReedSword.SPEED;
        check(damage == 5 && speed == 2, "main hand totals");
        check(9.5 * speed < 20 && 10 * speed == 20 && 10.5 * speed > 20, "full swing boundary");
        check(10.5 * 1.6 < 20 && damage < 6, "cost compared with iron");
        System.out.println("REED_SWORD_OK checks=" + checks + " compressed=4 damage=5 speed=2.0 fullTicks=10");
    }
}
