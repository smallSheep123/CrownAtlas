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

    // A valid last mark can be close in a straight line but still on the
    // other side of a solid column. Reaching the old bend comes first.
    private static void heldTurns() {
        var rear = new Vec3(-82.8, 113, -791.7);
        for (boolean twice : new boolean[]{false, true}) {
            var walk = new Companion();
            var turn = rear.add(0, 0, 5.6);
            var east = turn.add(2.3, 0, 0);
            for (int i = 1; i <= 7; i++) walk.nextStep(rear, rear.add(0, 0, .8 * i));
            walk.nextStep(rear, east);
            if (twice) walk.nextStep(rear, east.add(0, 0, 2));
            else for (int i = 1; i <= 4; i++) walk.nextStep(rear, east.add(0, 0, .65 * i));
            for (int i = 0; i <= 25; i++) {
                var feet = rear.add(0, 0, .2 * i);
                var aim = walk.nextStep(feet, null);
                check(aim != null && aim.x == rear.x && aim.z > feet.z && aim.z <= turn.z + 1e-8,
                        "finish the near side of a turn " + i);
            }
            check(east.equals(walk.nextStep(turn, null)), "cross only at the turn");
        }
        var close = new Companion();
        var start = new Vec3(-82.5, 113, -788.5);
        for (double z : new double[]{.75, 1.5, 2.25}) close.nextStep(start, start.add(0, 0, z));
        for (double x : new double[]{.65, 1.35, 2}) close.nextStep(start, start.add(x, 0, 2.25));
        var aim = close.nextStep(start, start.add(2, 0, -.75));
        check(aim != null && aim.x == start.x && aim.z > start.z, "late sample behind brickwork");

        // The new leg folds back close to the bend. Its nearest footprint
        // is on the far side of the turn, not the start of the new leg.
        var wrap = new Companion();
        var bend = new Vec3(0, 0, 4);
        var across = new Vec3(2, 0, 4);
        for (int i = 1; i <= 5; i++) wrap.nextStep(Vec3.ZERO, new Vec3(0, 0, i * .8));
        for (var sample : new Vec3[]{across, new Vec3(2, 0, 5), new Vec3(1, 0, 5),
                new Vec3(0, 0, 5), new Vec3(0, 0, 6), new Vec3(0, 0, 7), new Vec3(0, 0, 8)})
            wrap.nextStep(Vec3.ZERO, sample);
        check(bend.equals(wrap.nextStep(Vec3.ZERO, null)), "finish the straight before the bend");
        check(across.equals(wrap.nextStep(bend, null)), "rejoin at the first mark, not the nearest");
    }

    private static void walking(CompoundTag active) throws Exception {
        heldTurns();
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
        // Doubling back on the lower path does not erase a pending
        // approach to the higher one. A reload must forget both legs.
        check(upper.equals(shortWalk(loaded, here, near)), "keep the pending rise before the return");
        loaded = roundTrip(loaded.save(new CompoundTag()));
        check(loaded.nextStep(here, null) == null, "do not persist a held turn");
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
        var second = new Vec3(-83.499, 113, -784.435);
        var third = new Vec3(-83.499, 113, -783.572);
        check(clump.nextStep(start, first) == null, "no route from one point");
        check(first.equals(clump.nextStep(start, second)), "first burst");
        clump.nextStep(first, third);
        var fourth = new Vec3(-83.499, 113, -781.629);
        check(second.equals(clump.nextStep(first, fourth)), "keep even a slight change of direction");
        check(third.equals(clump.nextStep(second, fourth)), "second burst");
        Vec3 stop = null;
        for (double z : new double[]{-780.766, -780.334, -780.118, -779.902, -779.687, -779.471, -779.039, -778.823})
            stop = clump.nextStep(third, new Vec3(-83.499, 113, z));
        check(fourth.equals(stop), "follow the next recorded footprint");
        check(clump.nextStep(third, fourth.add(0, 0, 40)) == null, "no bridge after boarding");

        // Birch station, northbound. The integrated server saw thirteen
        // small grounded inputs together. Finish the previous real mark.
        var north = new Companion();
        var before = new Vec3(-87.58442256, 114, -801.93905377);
        var after = new Vec3(-87.58307898, 114.25, -804.74522015);
        var behind = new Vec3(-87.58673, 114, -798.33572);
        for (int i = 5; i >= 0; i--)
            north.nextStep(behind, before.add(0, 0, .65 * i));
        check(before.equals(north.nextStep(behind, after)), "finish the step before a late server sample");
        for (int i = 1; i <= 5; i++)
            north.nextStep(behind, after.add(0, 0, -.65 * i));
        check(before.equals(north.nextStep(behind, null)), "do not invent a step inside the gap");
        check(after.equals(north.nextStep(before, null)), "rejoin at the next grounded sample");
        var idle = new Companion();
        idle.nextStep(behind, before);
        check(idle.nextStep(behind, after) == null, "no extra reach from an isolated first sample");
        for (double gap : new double[]{5, Math.nextUp(5d)}) {
            var boundary = new Companion();
            var foot = new Vec3(0, 0, -3.25);
            for (int i = 5; i >= 0; i--)
                boundary.nextStep(foot, new Vec3(0, 0, i == 0 ? 0 : -.65 * i));
            Vec3 next = boundary.nextStep(foot, new Vec3(0, 0, gap));
            check(gap == 5 ? Vec3.ZERO.equals(next) : next == null, "local burst limit " + gap);
        }
        var floor = new Companion();
        shortWalk(floor, Vec3.ZERO, new Vec3(0, 0, .6));
        check(floor.nextStep(Vec3.ZERO, new Vec3(0, 1.011, 6.6)) == null, "no new floor during a burst");

        // A second batch arrived before the traveller reached the first
        // gap. The new leg started too far away to replace the active one.
        var successive = new Companion();
        Vec3 tail = new Vec3(0, 0, -801.454);
        for (double z : new double[]{-804.098, -805.393, -806.256, -807.12, -808.199,
                -808.847, -809.494, -810.358, -811.437})
            successive.nextStep(tail, new Vec3(0, 0, z));
        var actualStep = new Vec3(0, 0, -804.098);
        var nextLeg = new Vec3(0, 0, -812.948);
        check(actualStep.equals(successive.nextStep(tail, nextLeg)), "retain the active leg during another burst");
        check(actualStep.equals(successive.nextStep(tail, nextLeg)), "no progress while blocked");
        for (int i = 1; i <= 5; i++)
            check(actualStep.equals(successive.nextStep(tail, nextLeg.add(0, 0, -.65 * i))), "no skipped corner");
        var late = new Vec3(0, 0, -811.437);
        for (double z = tail.z; z > -806.6; z -= .2) {
            var feet = new Vec3(0, 0, z);
            var aim = successive.nextStep(feet, null);
            check(aim != null && aim.z < z && aim.z >= late.z && aim.distanceToSqr(feet) <= 25,
                    "walk the held northbound leg " + z);
        }
        check(late.equals(successive.nextStep(new Vec3(0, 0, -806.6), null)), "finish before rejoining");
        check(nextLeg.equals(successive.nextStep(late, null)), "resume the queued leg");
        check(successive.nextStep(late, late.add(0, 0, -40)) == null, "discard a nonlocal discontinuity");

        // Continually sampling a stopped leader does not fill the short
        // buffer. It expires on a long detour or a change of floor.
        for (int mode = 0; mode < 3; mode++) {
            var blocked = new Companion();
            for (int i = 0; i <= 10; i++)
                blocked.nextStep(Vec3.ZERO, new Vec3(0, 0, 1 + .75 * i));
            var held = new Vec3(0, 0, 10.25);
            Vec3 mark = null;
            for (int n = 0; n < 90; n++)
                mark = blocked.nextStep(Vec3.ZERO, held);
            check(new Vec3(0, 0, 1).equals(mark), "stationary samples expire no active footstep");
            if (mode == 0) {
                for (int n = 1; n <= 64; n++)
                    mark = blocked.nextStep(Vec3.ZERO, held.add(0, 0, .6 * n));
            } else {
                mark = blocked.nextStep(Vec3.ZERO, mode == 1 ? held.add(0, 4, 0) : held.add(0, 0, 40));
            }
            check(mark == null && blocked.nextStep(Vec3.ZERO, null) == null, "discard invalid backlog " + mode);
        }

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
        System.out.println("Companion checks " + checks + ", compressed reads " + cycles);
    }
}
