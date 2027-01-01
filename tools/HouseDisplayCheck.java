package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.HouseDisplayClient.*;

/** Headless. Exercises geometry, server identity and vanilla chest NBT
 * boundaries. No simulated renderer, world bootstrap or inventory mutation. */
public final class HouseDisplayCheck {
    private HouseDisplayCheck() {}
    private static int checks;

    private static void check(boolean ok, String reason) {
        checks++;
        if (!ok) throw new AssertionError(reason);
    }

    private static CompoundTag stack(int slot, String id) {
        var tag = new CompoundTag();
        tag.putByte("Slot", (byte) slot);
        tag.putByte("Count", (byte) 1);
        tag.putString("id", id);
        return tag;
    }

    private static CompoundTag chest(CompoundTag... stacks) {
        var contents = new CompoundTag();
        var items = new ListTag();
        for (var stack : stacks) items.add(stack);
        contents.put("Items", items);
        return contents;
    }

    private static CompoundTag reload(CompoundTag input) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) { NbtIo.write(input, out); }
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return NbtIo.read(in);
        }
    }

    private static void storage() throws IOException {
        var sword = stack(0, "minecraft:iron_sword");
        var bow = stack(0, "minecraft:bow");
        var tag = new CompoundTag();
        tag.putInt("Damage", 173);
        tag.putUUID("owner", new UUID(88, 5));
        var name = new CompoundTag();
        name.putString("Name", "{\"text\":\"弓\"}");
        tag.put("display", name);
        bow.put("tag", tag);
        var other = stack(1, "minecraft:diamond_sword");
        check(first(chest()) == null && first(chest(other)) == null, "empty or another slot");
        check(first(chest(sword, other)).equals(sword), "plain iron sword");
        var before = chest(other, bow);
        var saved = reload(before);
        var icon = first(saved);
        check(icon.equals(bow) && first(reload(saved)).equals(icon), "tagged bow after reload");
        icon.getCompound("tag").putInt("Damage", 0);
        check(saved.equals(before) && first(saved).equals(bow), "detached rendering data");
        saved.getList("Items", Tag.TAG_COMPOUND).remove(1);
        check(first(saved) == null && first(reload(saved)) == null && saved.equals(chest(other)),
                "withdrawal keeps other items");
        check(first(chest(sword, bow)) == null, "duplicate slot");
        var invalid = sword.copy();
        invalid.remove("Slot");
        check(first(chest(invalid)) == null, "absent slot cannot default to zero");
        check(first(chest(sword, invalid)) == null, "missing and real slot zero");
        invalid.putInt("Slot", 0);
        check(first(chest(invalid, sword)) == null, "integer and real slot zero");
        for (int i = Byte.MIN_VALUE; i <= Byte.MAX_VALUE; ++i) {
            var mixed = chest(sword, stack(i, "minecraft:stone"));
            boolean normal = i > 0 && i < 27;
            check(normal ? sword.equals(first(mixed)) : first(mixed) == null, "single chest slot " + i);
            check(mixed.equals(reload(mixed)), "unchanged after read " + i);
        }
        for (var key : new String[]{"tag", "ForgeCaps"}) {
            var broken = sword.copy();
            broken.putString(key, "not a compound");
            check(first(chest(broken)) == null, "malformed " + key);
        }
        for (var id : new String[]{"", " ", "foo", ":iron_sword", "minecraft:", "Not an id", "a:b:c"}) {
            check(first(chest(stack(0, id))) == null, "invalid id " + id);
        }
        var mod = stack(0, "example:blade/steel");
        check(first(chest(mod)).equals(mod), "qualified id");
        check(first(chest(invalid)) == null, "invalid slot type");
        invalid = sword.copy();
        invalid.remove("id");
        check(first(chest(invalid)) == null, "absent item id");
        for (int count : new int[]{-1, 0, 2}) {
            invalid = bow.copy();
            invalid.putByte("Count", (byte) count);
            check(first(chest(invalid)) == null, "inventory count " + count);
        }
        for (var key : new String[]{"Lock", "LootTable"}) {
            var gate = chest(sword);
            gate.putString(key, "legacy");
            check(first(gate) == null && gate.equals(reload(gate)), key);
        }
        check(weapon(SwordItem.class) && weapon(AxeItem.class) && weapon(BowItem.class), "weapon types");
        check(!weapon(Item.class) && !weapon(PickaxeItem.class), "name alone cannot be a weapon");
    }

    private static void visit() {
        Object here = new Object(), other = new Object();
        var owner = new UUID(10, 20);
        var source = new WeakReference<>(here);
        Object box = new Object();
        var original = new WeakReference<>(box);
        var scene = new Frame(source, owner, 73, 0, stack(0, "minecraft:iron_sword"), original);
        check(scene.sameChest(box) && !scene.sameChest(other) && !scene.sameChest(null), "replacement at the same block");
        check(scene.matches(here, owner, 73, 0), "current world");
        check(!scene.matches(other, owner, 73, 0) && !scene.matches(null, owner, 73, 0),
                "same owner in another world or offline");
        check(!scene.matches(here, new UUID(10, 21), 73, 0), "another player");
        check(!scene.matches(here, owner, 74, 0), "respawn");
        check(!scene.matches(here, owner, 73, 4), "opening hides display");
        var open = new Frame(source, owner, 73, 4, null, original);
        check(open.matches(here, owner, 73, 4) && !open.matches(here, owner, 73, 5)
                && !open.matches(here, owner, 73, 0), "prompt only in matching window");
        var old = new Frame(source, owner, 73, 0, null, new WeakReference<>(box));
        old.source().clear();
        check(!old.sameChest(box) && !old.matches(here, owner, 73, 0), "previous chest gone");
        source.clear();
        check(!scene.matches(here, owner, 73, 0) && !open.matches(here, owner, 73, 4), "stale visit");
    }

    private static void room() {
        check(MOUNT.distanceTo(new Vec3(-19.5, 84.8, 42.16)) < 1e-8 && inside(MOUNT), "north beam");
        var feet = new Vec3(-19.51, 83, 44.49);
        check(inside(feet) && inside(feet.add(0, 1.62, 0)), "old save viewing position");
        for (var point : new Vec3[]{new Vec3(-26.01, 84, 44), new Vec3(-13, 84, 44),
                new Vec3(-20, 82.99, 44), new Vec3(-20, 87, 44), new Vec3(-20, 84, 41.99),
                new Vec3(-20, 84, 53), new Vec3(-20, 84, Double.NaN)}) {
            check(!inside(point), "outside " + point);
        }
        check(inside(new Vec3(-26, 83, 42)) && inside(new Vec3(-13.01, 86.99, 52.99)), "inner boundaries");
    }

    public static void main(String[] args) throws IOException {
        room();
        storage();
        visit();
        System.out.println("HouseDisplayCheck OK " + checks + " checks (no client or game server)");
    }
}
