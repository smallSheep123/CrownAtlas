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

    private static void injuryClock() {
        var window = new Companion.RecentHit<Object>();
        var old = new Object();
        var joined = new Object();
        check(!window.active(old, 10, 0, false), "no attacker");
        check(!window.active(old, 99, 100, true), "future timestamp");
        check(window.active(old, 100, 100, true), "actual hit");
        check(window.active(old, 101, 100, true), "same hit");
        check(window.active(old, 179, 172, false), "attacker gone, original clock");
        check(!window.active(old, 180, 172, false), "cleared attacker did not refresh hit");
        check(window.active(old, 200, 200, true), "next hit");
        check(window.active(old, 231, 231, true), "later hit");
        check(window.active(old, 310, 200, true), "old event cannot shorten last hit");
        check(!window.active(old, 311, 231, true), "exact 80 tick cutoff");
        check(window.active(old, 3650, 3650, true), "actual forest encounter");
        check(!window.active(joined, 3651, 3650, false), "different live body");
        // Reproduced at tick 315 with HurtByTimestamp 3650 in both player
        // files. Reject the old mark even when the new clock catches up.
        window = new Companion.RecentHit<>();
        for (int tick : new int[]{1, 37, 315, 3649, 3650, 3651, 3729, 3730})
            check(!window.active(joined, tick, 3650, false), "replayed injury at " + tick);
        check(window.active(joined, 3801, 3800, true), "real hit after reload");
        check(!window.active(null, 3801, 3800, true), "missing body");
        check(window.active(joined, 3879, 0, false) && !window.active(joined, 3880, 0, false),
                "death of attacker kept 80 ticks");
        // A later, stronger hit kept the first hit's animation, then
        // Thorns killed the attacker. START still sees the actual source.
        for (int gap = 1; gap < 10; gap++) {
            var victim = new Object();
            int second = 280 + gap;
            check(!window.active(victim, 280, 280, false), "environmental injury");
            check(window.active(victim, second, second, true), "attributed before base tick");
            for (int t = second + 1; t < second + 80; t++)
                check(window.active(victim, t, t, false), "source cleared after hit " + second);
            check(!window.active(victim, second + 80, second, false), "actual second hit deadline");
            check(!window.active(new Object(), second + 5, second, false), "no attribution on a new body");
        }
    }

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
        check(free.partOnly(ONE) == BUSY, "no invitation with an unreadable voyage ledger");
        check(together.partOnly(ONE) == PART, "owner may still part");
        check(together.partOnly(TWO) == BUSY && together.partOnly(null) == BUSY, "owner alone may part");
        check(together.confirm(TWO, 1, PART, together.partOnly(TWO)) == together, "no part by a stranger");
        check(together.confirm(ONE, 0, PART, together.partOnly(ONE)) == together, "revision still checked");
        var apart = together.confirm(ONE, 1, PART, PART);
        check(apart.owner() == null && apart.revision() == 2, "part");
        check(apart.confirm(ONE, 0, INVITE, INVITE) == apart, "stale invitation after reunion");
        check(apart.confirm(ONE, 1, PART, PART) == apart, "repeat parting");
        var again = apart.confirm(ONE, 2, INVITE, INVITE);
        check(ONE.equals(again.owner()) && again.revision() == 3, "second meeting");
        check(new CompanionPact(null, Long.MAX_VALUE - 1).offer(ONE, true, false, false) == BUSY, "wrap");
    }

    private static Vec3 shortWalk(Companion data, Vec3 here, Vec3 start) {
        Vec3 target = null;
        for (int i = 0; i <= 5; i++)
            target = data.nextStep(here, start.add(0, 0, .6 * i));
        return target;
    }

    private static void walking(CompoundTag active) throws Exception {
        var traveller = roundTrip(active);
        var here = new Vec3(-88.875, 112.5, -789.3125);
        check(traveller.nextStep(here, null) == null, "no dry ground yet");
        int stationaryTargets = 0;
        for (int i = 0; i < 70; i++)
            if (traveller.nextStep(here, here) != null) stationaryTargets++;
        check(stationaryTargets == 0, "standing still cannot earn a step");
        var near = here.add(1.2, 0, 0);
        check(near.equals(shortWalk(traveller, here, near)), "join from nearby");
        check(near.equals(traveller.nextStep(here, null)), "retain a supported step while the player jumps");
        check(!traveller.isDirty() && traveller.save(new CompoundTag()).equals(active), "positions are observations");
        var loaded = roundTrip(traveller.save(new CompoundTag()));
        check(loaded.nextStep(here, null) == null, "do not persist a path");
        check(shortWalk(loaded, here, here.add(40, 0, 0)) == null, "coach trip is not a walking leg");
        check(shortWalk(loaded, here, here.add(2, 3, 0)) == null, "different floors");
        check(shortWalk(loaded, here, here.add(5.001, 0, 0)) == null, "outside meeting range");
        check(here.add(5, 0, 0).equals(shortWalk(loaded, here, here.add(5, 0, 0))), "at meeting range");
        check(shortWalk(loaded, here, here.add(2, 1.011, 0)) == null, "above step limit");
        check(shortWalk(loaded, here, here.add(2, -1.011, 0)) == null, "below step limit");
        var lower = here.add(2, -1, 0);
        check(lower.equals(shortWalk(loaded, here, lower)), "can reconnect one step below");
        var upper = here.add(2, 1, 0);
        check(upper.equals(shortWalk(loaded, here, upper)), "can reconnect one step above");
        check(near.equals(shortWalk(loaded, here, near)), "can reconnect locally");
        Vec3 expired = null;
        for (int i = 6; i <= 100; i++)
            expired = loaded.nextStep(here, near.add(0, 0, i * .6));
        check(expired == null, "do not cut across expired steps");
        check(near.equals(shortWalk(loaded, here, near)), "backtrack to the original traveller");
        check(loaded.pact().equals(new CompanionPact(ONE, 1)), "separation by distance is not dismissal");

        // Recorded southbound stop outside the inn. Consecutive server
        // observations contained 1.90 m and 1.94 m bursts on flat grass.
        var clump = new Companion();
        var start = new Vec3(-82.5, 113, -788.5);
        var first = new Vec3(-83.496, 113, -786.334);
        var third = new Vec3(-83.499, 113, -783.572);
        check(clump.nextStep(start, first) == null, "no route from one point");
        check(first.equals(clump.nextStep(start, new Vec3(-83.499, 113, -784.435))), "first burst");
        clump.nextStep(first, third);
        var fourth = new Vec3(-83.499, 113, -781.629);
        check(third.equals(clump.nextStep(first, fourth)), "second burst");
        Vec3 stop = null;
        for (double z : new double[]{-780.766, -780.334, -780.118, -779.902, -779.687, -779.471, -779.039, -778.823})
            stop = clump.nextStep(third, new Vec3(-83.499, 113, z));
        check(fourth.equals(stop), "follow the next recorded footprint");
        check(clump.nextStep(third, fourth.add(0, 0, 40)) == null, "no bridge after boarding");

        var stairs = new Companion();
        var tread = new Vec3(0, .5, .41);
        Vec3 step = null;
        for (int i = 0; i <= 18; i++)
            step = stairs.nextStep(Vec3.ZERO, new Vec3(0, i == 0 ? .5 : i < 3 ? 1 : 1.5, .41 + .2 * i));
        check(tread.equals(step), "finish first riser after waiting");
        check(new Vec3(0, 1.5, 1.01).distanceToSqr(stairs.nextStep(tread, null)) < 1e-8, "resume stairs");

        // The sparse ascent skips two eligible marks after a pause.
        var sparse = new Companion();
        var lowerTread = new Vec3(0, .5, .1);
        var upperTread = new Vec3(0, 1.5, 1.1);
        var last = new Vec3(0, 1.5, 3.62);
        for (Vec3 point : new Vec3[]{new Vec3(0, 0, -.55), lowerTread, upperTread, new Vec3(0, 1.5, 2.15), last})
            step = sparse.nextStep(Vec3.ZERO, point);
        check(lowerTread.equals(step), "take the intermediate landing");
        check(lowerTread.equals(sparse.nextStep(Vec3.ZERO, last)), "still waiting on stairs");
        check(upperTread.equals(sparse.nextStep(lowerTread, last)), "proceed after stepping up");
        check(sparse.nextStep(lowerTread, last.add(0, 4, 0)) == null, "do not bridge different floors");

        var approach = new Companion();
        Vec3 stopPoint = new Vec3(0, 0, 3.43);
        Vec3 finalStep = new Vec3(0, 0, .18);
        for (int tick = 0; tick < 6; tick++)
            check(approach.arrival(Vec3.ZERO, finalStep, stopPoint, true) == finalStep, "still walking");
        check(approach.arrival(Vec3.ZERO, finalStep, stopPoint, true) == stopPoint, "finish when player stops");
        check(approach.arrival(Vec3.ZERO, null, stopPoint, true) == null, "no trail on a stationary login");
        check(approach.arrival(new Vec3(0, 0, .69), finalStep, stopPoint, true) == null, "leave room to speak");
        check(approach.arrival(new Vec3(0, 0, .67), finalStep, stopPoint, true) == stopPoint, "one more step");
        check(approach.arrival(new Vec3(0, 0, -.58), finalStep, stopPoint, true) == finalStep, "keep distance bound");
        check(approach.arrival(Vec3.ZERO, new Vec3(0, 0, 1.51), stopPoint, true).z == 1.51, "do not cut a corner");
        check(approach.arrival(new Vec3(0, .61, 0), finalStep, stopPoint, true) == finalStep, "no floor shortcut");
        check(approach.arrival(Vec3.ZERO, finalStep, stopPoint, false) == finalStep, "no approach through walls");
        check(approach.arrival(Vec3.ZERO, finalStep, stopPoint.add(0, 0, .2), true) == finalStep, "walking again");
        check(approach.arrival(Vec3.ZERO, finalStep, null, true) == finalStep, "no closure on wet ground");

        // A wall separates two close endpoints. The traveller must still
        // take the visible path around it, even after a prolonged wait.
        var corner = new Companion();
        Vec3 side = new Vec3(0, 0, 1.2);
        Vec3 behindWall = new Vec3(2.4, 0, 0);
        for (Vec3 point : new Vec3[]{side, new Vec3(.6, 0, 1.2), new Vec3(1.2, 0, 1.2),
                new Vec3(1.8, 0, 1.2), new Vec3(2.4, 0, 1.2), new Vec3(2.4, 0, .6), behindWall})
            corner.nextStep(Vec3.ZERO, point);
        boolean keptSide = true;
        for (int tick = 0; tick < 80; tick++) {
            step = corner.nextStep(Vec3.ZERO, behindWall);
            keptSide &= side.equals(corner.arrival(Vec3.ZERO, step, behindWall, false));
        }
        check(keptSide, "keep walking around a wall");
        check(corner.arrival(Vec3.ZERO, step, behindWall, true) == null, "within speaking distance in sight");

        check(Companion.pace(3, 1.5) < Companion.pace(4, 1.5), "make up a small lag");
        check(Companion.pace(9, 1.5) == Companion.pace(60, 1.5), "cap catch-up speed");
        check(Companion.pace(5, .4) < Companion.pace(5, .9), "brake before a short turn");
        check(Companion.pace(9, 0) == 0, "no movement at the target");
        check(Companion.pace(Double.NaN, 1) == 0 && Companion.pace(3, -1) == 0, "invalid stride");
        check(Companion.pace(8, 2) < 1.42 && Companion.pace(3.5, 2) > 1.2, "bounded walking input");
    }

    private static void holding(CompoundTag active) throws Exception {
        check(CompanionWire.canSpeak(Math.nextDown(25.0), () -> true, () -> true), "near side");
        check(CompanionWire.canSpeak(25, () -> true, () -> true), "at five metres");
        check(!CompanionWire.canSpeak(Math.nextUp(25.0), () -> { throw new AssertionError(); }, () -> true),
                "distant ray must not run");
        check(!CompanionWire.canSpeak(4, () -> false, () -> { throw new AssertionError(); }), "hidden behind wall");
        check(!CompanionWire.canSpeak(4, () -> true, () -> false), "one-way visibility");
        check(!CompanionWire.canSpeak(Double.NaN, () -> true, () -> true), "invalid range");
        var here = new Vec3(-88.875, 112.5, -789.3125);
        var later = here.add(.125, 0, .25);
        var next = later.add(0, 0, 2);
        var data = roundTrip(active);
        check(data.order(null, true, true, false, here) == Companion.Order.IGNORE, "missing visitor");
        check(data.order(TWO, true, true, false, here) == Companion.Order.IGNORE, "no stranger order");
        check(!data.isDirty(), "unauthorised order is read only");
        check(shortWalk(data, here, next) != null, "walking before signal");
        check(data.order(ONE, true, true, false, later) == Companion.Order.HOLD, "hold real feet");
        check(data.isDirty() && data.pact().equals(new CompanionPact(ONE, 1)), "hold keeps agreement");
        check(later.equals(data.lastFootprint(ONE)) && data.lastFootprint(TWO) == null, "K owner only");
        var held = data.save(new CompoundTag());
        check(held.getInt("version") == 2 && held.getByte("holding") == 1, "explicit order format");
        check(held.getDouble("x") == later.x && held.getDouble("z") == later.z, "actual footprint");
        data.setDirty(false);
        for (int tick = 0; tick < 80; tick++) {
            data.observeSneak(true, false);
            if (tick % 4 == 0) check(data.order(ONE, true, true, false, next) == Companion.Order.IGNORE,
                    "held use cannot toggle at " + tick);
            check(data.nextStep(later, next.add(.1 * tick, 0, 0)) == null, "no steps during hold " + tick);
        }
        check(!data.isDirty() && data.save(new CompoundTag()).equals(held), "holding ignores extra input");
        data.observeSneak(false, false);
        check(data.order(ONE, true, true, false, later) == Companion.Order.FOLLOW, "resume after release");
        check(data.save(held.copy()).getInt("version") == 1 && !data.save(held.copy()).contains("holding"),
                "follow readable by v1");
        check(data.nextStep(later, null) == null, "no old cursor after releasing");
        for (int tick = 0; tick < 12; tick++) check(data.nextStep(later, next) == null, "wait for movement");
        check(shortWalk(data, later, next) != null, "new local footprints can lead again");

        var rejoined = roundTrip(held);
        check(!rejoined.locked() && !rejoined.isDirty() && later.equals(rejoined.lastFootprint(ONE)),
                "same foot after login");
        check(shortWalk(rejoined, later, next) == null, "stay survives logout");
        check(shortWalk(rejoined, later, next.add(0, 0, 48)) == null, "no distant movement");
        check(roundTrip(rejoined.save(new CompoundTag())).save(new CompoundTag()).equals(held), "repeat load");
        var resumed = roundTrip(held);
        check(resumed.order(ONE, true, true, false, later) == Companion.Order.FOLLOW, "new meeting after login");
        check(resumed.order(ONE, true, true, false, later) == Companion.Order.IGNORE, "no repeat after login");
        check(shortWalk(resumed, later, next) != null && resumed.lastFootprint(ONE).equals(later), "resume in place");
        check(rejoined.order(TWO, true, true, false, here) == Companion.Order.IGNORE, "other player after login");
        check(!rejoined.confirm(ONE, 0, PART, PART), "stale farewell");
        check(rejoined.save(new CompoundTag()).equals(held), "stale request keeps hold");
        check(rejoined.confirm(ONE, 1, PART, PART), "ordinary farewell still works");
        check(!rejoined.confirm(ONE, 1, PART, PART), "no repeated farewell");
        var free = rejoined.save(held.copy());
        check(free.getInt("version") == 1 && !free.contains("owner") && !free.contains("holding")
                && free.getLong("revision") == 2 && rejoined.lastFootprint(ONE) == null, "release clears order");
        check(rejoined.order(ONE, true, true, false, here) == Companion.Order.IGNORE, "retired owner");
        check(rejoined.confirm(TWO, 2, INVITE, INVITE) && rejoined.pact().revision() == 3, "later invitation");
        check(rejoined.lastFootprint(ONE) == null && shortWalk(rejoined, later, next) != null, "new owner follows");

        for (int mask = 0; mask < 7; mask++) {
            var unavailable = roundTrip(active);
            check(unavailable.order(ONE, (mask & 1) != 0, (mask & 2) != 0, (mask & 4) == 0, here)
                    == Companion.Order.BLOCKED, "main, offhand or active use " + mask);
            check(unavailable.order(ONE, true, true, false, here) == Companion.Order.IGNORE,
                    "finishing item cannot issue order");
            check(!unavailable.isDirty() && unavailable.save(new CompoundTag()).equals(active), "blocked order");
            unavailable.observeSneak(false, false);
            check(unavailable.order(ONE, true, true, false, here) == Companion.Order.HOLD, "fresh input");
        }
        var meal = roundTrip(active);
        meal.observeSneak(true, true); // no entity use is sent while eating
        meal.observeSneak(true, false);
        check(meal.order(ONE, true, true, false, here) == Companion.Order.IGNORE, "last bite held use");
        check(!meal.isDirty() && meal.save(new CompoundTag()).equals(active), "no command after eating");
        meal.observeSneak(false, false);
        for (int i = 0; i < 40; i++) meal.observeSneak(true, false);
        check(meal.order(ONE, true, true, false, here) == Companion.Order.HOLD, "plain sneak remains usable");
        meal.observeSneak(false, true);
        meal.observeSneak(true, false);
        check(meal.order(ONE, true, true, false, here) == Companion.Order.FOLLOW, "earlier unrelated use");
        for (var invalid : new Vec3[]{null, new Vec3(0, Double.NaN, 0), new Vec3(0, 512, 0)}) {
            var stopped = roundTrip(active);
            check(stopped.order(ONE, true, true, false, invalid) == Companion.Order.BLOCKED, "invalid grounding");
            check(!stopped.isDirty() && stopped.save(new CompoundTag()).equals(active), "unchanged invalid feet");
        }
        reject(active, tag -> tag.putBoolean("holding", true));
        reject(held, tag -> tag.remove("holding"));
        reject(held, tag -> tag.putInt("holding", 1));
        reject(held, tag -> tag.putByte("holding", (byte) 2));
        reject(held, tag -> tag.putBoolean("holding", false));
        reject(held, tag -> tag.putInt("version", 3));
        reject(held, tag -> tag.putLong("revision", 2));
        reject(held, tag -> { tag.remove("owner"); tag.putLong("revision", 2); });
        reject(held, tag -> tag.putString("future", "preserve"));
        var future = held.copy();
        future.putLongArray("future", new long[]{-5, 11});
        var locked = roundTrip(future);
        check(!locked.confirm(ONE, 0, INVITE, INVITE), "cannot invite over opaque record");
        check(locked.order(ONE, true, true, false, here) == Companion.Order.IGNORE && locked.locked()
                && locked.lastFootprint(ONE) == null && !locked.isDirty()
                && locked.save(new CompoundTag()).equals(future), "unknown v2 retained");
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
        walking(active);
        holding(active);
        var loaded = roundTrip(active);
        check(!loaded.locked() && loaded.pact().equals(new CompanionPact(ONE, 1)), "restore");
        check(loaded.save(new CompoundTag()).equals(active), "footing changed on read");
        var pact = loaded.pact();
        var endedOnce = pact.confirm(ONE, 1, PART, pact.partOnly(ONE));
        check(endedOnce.owner() == null && endedOnce.revision() == 2, "owner can part after reload");
        check(endedOnce.partOnly(ONE) == BUSY, "lock still prevents a new invitation");
        check(endedOnce.confirm(ONE, 1, PART, endedOnce.partOnly(ONE)) == endedOnce, "part exactly once");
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
        for (double y : new double[]{-64, Math.nextUp(-64.0), 319.5, Math.nextDown(320.0), 320,
                Math.nextUp(320.0), 400, 511.5, Math.nextDown(512.0)}) {
            var high = active.copy();
            high.putDouble("y", y);
            var restored = roundTrip(high);
            check(!restored.locked() && !restored.isDirty(), "valid highlands height " + y);
            check(restored.pact().equals(new CompanionPact(ONE, 1)), "agreement at " + y);
            var saved = restored.save(new CompoundTag());
            check(sameFields(saved, high), "unchanged feet at " + y);
            check(sameFields(roundTrip(saved).save(new CompoundTag()), high), "second load at " + y);
        }
        for (double y : new double[]{-64.01, Math.nextDown(-64.0), 512, Math.nextUp(512.0)})
            reject(active, tag -> tag.putDouble("y", y));
        reject(active, tag -> {
            tag.putDouble("y", 400);
            tag.putInt("version", 2);
            tag.putString("future", "retain");
        });
        injuryClock();
        System.out.println("Companion checks " + checks + ", compressed reads " + cycles);
    }
}
