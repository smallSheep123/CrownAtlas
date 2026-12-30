package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.CompanionPact.Choice.*;

/** Standalone check on the main JDK 17 compile path. No running game or world. */
public final class CompanionCheck {
    private static final UUID ONE = new UUID(4, 1), TWO = new UUID(4, 2);
    private static int checks, cycles;

    private static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    private static Companion roundTrip(CompoundTag data) throws Exception {
        var bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(data, bytes);
        cycles++;
        return Companion.load(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
    }

    // DoubleTag compares NaN with ==. Check the stored bits as well as the
    // field type so a preserved non-finite coordinate can be distinguished
    // from replacement with zero or a different tag.
    private static boolean sameFields(CompoundTag a, CompoundTag b) {
        if (!a.getAllKeys().equals(b.getAllKeys())) return false;
        for (var key : a.getAllKeys()) {
            if (a.getTagType(key) != b.getTagType(key)) return false;
            if (a.getTagType(key) == net.minecraft.nbt.Tag.TAG_DOUBLE) {
                if (Double.doubleToRawLongBits(a.getDouble(key)) != Double.doubleToRawLongBits(b.getDouble(key)))
                    return false;
            } else if (!a.get(key).equals(b.get(key))) return false;
        }
        return true;
    }

    private static void reject(CompoundTag good, Consumer<CompoundTag> change) throws Exception {
        var source = good.copy();
        change.accept(source);
        var data = roundTrip(source);
        check(data.locked() && !data.isDirty(), "must stop on " + source);
        var saved = data.save(new CompoundTag());
        check(sameFields(saved, source), "unknown fields or types overwritten");
        saved.remove("id");
        check(sameFields(data.save(new CompoundTag()), source), "leaked save reference");
    }

    private static void choices() {
        var free = CompanionPact.FREE;
        for (long time : new long[]{0, 12499, 23000, 23001, 23999, 24000, -1, -1000})
            check(free.offer(ONE, HouseholdPlan.daytime(time), false, false) == INVITE, "day " + time);
        for (long time : new long[]{12500, 12501, 22999, 36500, -1001})
            check(free.offer(ONE, HouseholdPlan.daytime(time), false, false) == NIGHT, "night " + time);
        check(free.offer(null, true, false, false) == BUSY, "no visitor");
        check(free.confirm(new UUID(0, 0), 0, INVITE, INVITE) == free, "nil visitor");
        check(free.offer(ONE, true, true, false) == DANGER, "attacked without militia");
        check(free.offer(ONE, true, false, true) == BUSY, "working");
        check(free.offer(ONE, false, true, true) == DANGER, "danger takes priority");
        check(free.owner() == null && free.revision() == 0, "just asking must not invite");
        check(free.confirm(ONE, 0, null, INVITE) == free, "cancel");
        for (var before : CompanionPact.Choice.values())
            for (var now : CompanionPact.Choice.values())
                if (before != INVITE || now != INVITE)
                    check(free.confirm(ONE, 0, before, now) == free, "changed conditions " + before + now);
        var together = free.confirm(ONE, 0, INVITE, INVITE);
        check(ONE.equals(together.owner()) && together.revision() == 1, "invite");
        check(together.confirm(ONE, 0, INVITE, INVITE) == together, "double click");
        check(together.offer(TWO, true, false, false) == BUSY, "already travelling");
        check(together.confirm(TWO, 1, PART, PART) == together, "someone else's choice");
        check(together.offer(ONE, false, false, false) == PART, "can part at night");
        var apart = together.confirm(ONE, 1, PART, PART);
        check(apart.owner() == null && apart.revision() == 2, "part");
        check(apart.confirm(ONE, 0, INVITE, INVITE) == apart, "stale invitation after reunion");
        check(apart.confirm(ONE, 1, PART, PART) == apart, "repeat parting");
        var again = apart.confirm(ONE, 2, INVITE, INVITE);
        check(ONE.equals(again.owner()) && again.revision() == 3, "second meeting");
        check(new CompanionPact(null, Long.MAX_VALUE - 1).offer(ONE, true, false, false) == BUSY, "wrap");
    }

    public static void main(String[] args) throws Exception {
        choices();
        check(Companion.meeting().equals(new Vec3(-82.5, 113, -788.5)), "birch inn grounds");
        var fresh = new Companion().save(new CompoundTag());
        check(!fresh.contains("owner") && fresh.getLong("revision") == 0, "new world");
        var active = fresh.copy();
        active.putUUID("owner", ONE);
        active.putLong("revision", 1);
        active.putDouble("x", -88.875);
        active.putDouble("y", 112.5);
        active.putDouble("z", -789.3125);
        var loaded = roundTrip(active);
        check(!loaded.locked() && loaded.pact().equals(new CompanionPact(ONE, 1)), "restore");
        check(loaded.save(new CompoundTag()).equals(active), "footing changed on read");
        check(loaded.pact().confirm(ONE, 0, INVITE, INVITE) == loaded.pact(), "old UI after reload");
        check(roundTrip(fresh).pact().equals(CompanionPact.FREE), "world isolation");
        var ended = active.copy();
        ended.remove("owner");
        ended.putLong("revision", 2);
        check(roundTrip(ended).pact().offer(ONE, true, false, false) == INVITE, "can meet again");
        for (var field : active.getAllKeys()) reject(active, tag -> tag.remove(field));
        reject(active, tag -> tag.putLong("version", 1));
        reject(active, tag -> tag.putInt("version", 2));
        reject(active, tag -> tag.putInt("unknown", 0));
        reject(active, tag -> tag.putString("id", "household/birch/3"));
        reject(active, tag -> tag.putInt("revision", 1));
        reject(active, tag -> tag.putLong("revision", -1));
        reject(active, tag -> tag.putLong("revision", Long.MAX_VALUE));
        reject(active, tag -> tag.putLong("revision", 2));
        reject(active, tag -> tag.putUUID("owner", new UUID(0, 0)));
        reject(active, tag -> tag.putIntArray("owner", new int[]{1, 2, 3}));
        for (String axis : new String[]{"x", "y", "z"}) {
            reject(active, tag -> tag.putDouble(axis, Double.POSITIVE_INFINITY));
            reject(active, tag -> tag.putDouble(axis, Double.NaN));
            reject(active, tag -> tag.putFloat(axis, 0));
        }
        reject(active, tag -> tag.putDouble("x", -30_000_000));
        reject(active, tag -> tag.putDouble("y", 320));
        reject(active, tag -> tag.putDouble("y", -64.01));
        System.out.println("Companion checks " + checks + ", compressed reads " + cycles);
    }
}
