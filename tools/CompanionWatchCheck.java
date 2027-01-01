package cn.crownatlas;

import cn.crownatlas.combat.Duelist.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.EnumSet;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.CompanionPact.Choice.INVITE;
import static cn.crownatlas.CompanionPact.Choice.PART;

/** Exercise the actual approach clock, local geometry and an unchanged pact on JDK 17. */
public final class CompanionWatchCheck {
    private static final UUID OWNER = new UUID(9, 1), FOREIGN = new UUID(9, 2);
    private static final Vec3 HERE = new Vec3(-83.5, 113, -786.5);
    private static int checked, cycles, openings;

    private static void check(boolean yes, String what) {
        checked++;
        if (!yes) throw new AssertionError(what);
    }

    private static Companion reload(CompoundTag tag) throws Exception {
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, out);
        cycles++;
        return Companion.load(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
    }

    private static void order() throws Exception {
        var data = new Companion();
        check(!data.onWatch(null) && !data.onWatch(OWNER), "unbound");
        check(data.confirm(OWNER, 0, INVITE, INVITE) && !data.onWatch(OWNER), "ordinary walk");
        check(data.order(OWNER, true, true, false, HERE) == Companion.Order.HOLD, "hold");
        var held = data.save(new CompoundTag());
        check(held.getInt("version") == 2, "no new schema");
        data = reload(held);
        for (int i = 0; i < 100; i++)
            check(data.onWatch(OWNER) && !data.onWatch(null) && !data.onWatch(FOREIGN), "witness identity");
        check(data.save(new CompoundTag()).equals(held), "observation changed pact");
        check(data.order(OWNER, true, true, false, HERE) == Companion.Order.FOLLOW, "walk");
        check(!data.onWatch(OWNER) && !reload(data.save(new CompoundTag())).onWatch(OWNER), "walked away");
        data = reload(held);
        check(data.confirm(OWNER, 1, PART, PART) && !data.onWatch(OWNER), "released in place");
        check(data.confirm(FOREIGN, 2, INVITE, INVITE) && !data.onWatch(FOREIGN), "new owner inherits no watch");
        for (String key : held.getAllKeys()) {
            var broken = held.copy();
            broken.remove(key);
            check(!reload(broken).onWatch(OWNER), "missing " + key);
        }
        var unknown = held.copy();
        unknown.putInt("version", 3);
        var locked = reload(unknown);
        check(locked.locked() && !locked.onWatch(OWNER) && locked.save(new CompoundTag()).equals(unknown),
                "future data must survive");
    }

    private static void hidden(Vec3 p, Vec3 w, Vec3 f) {
        check(CompanionWatch.direction(p, w, f, () -> { throw new AssertionError("queried visibility"); }) == null,
                "bad position");
    }

    private static void geometry() {
        String[] dir = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};
        double[][] axes = {{0, -2}, {2, -2}, {2, 0}, {2, 2}, {0, 2}, {-2, 2}, {-2, 0}, {-2, -2}};
        for (int i = 0; i < dir.length; i++) {
            var foe = HERE.add(axes[i][0], .5, axes[i][1]);
            for (var witness : new Vec3[]{HERE.add(6, 0, 0), HERE.add(-4, 1, -5)}) {
                check(dir[i].equals(CompanionWatch.direction(HERE, witness, foe, () -> true)), "player direction " + i);
                check(CompanionWatch.direction(HERE, witness, foe, () -> false) == null, "wall " + i);
            }
        }
        var origin = Vec3.ZERO;
        var east = new Vec3(2, 0, 0);
        for (double distance : new double[]{Math.nextDown(12.), 12.}) {
            check("e".equals(CompanionWatch.direction(origin, new Vec3(distance, 0, 0), east, () -> true)),
                    "owner edge");
            check("w".equals(CompanionWatch.direction(east, new Vec3(distance, 0, 0), origin, () -> true)),
                    "foe edge");
        }
        double far = Math.nextUp(12.);
        hidden(origin, new Vec3(far, 0, 0), east);
        hidden(east, new Vec3(far, 0, 0), origin);
        hidden(origin, east, new Vec3(far, 0, 0));
        hidden(origin, new Vec3(0, 12, .1), east);
        hidden(origin, east, new Vec3(0, 2, 0));
        for (var bad : new Vec3[]{null, new Vec3(Double.NaN, 0, 0), new Vec3(0, 0, Double.NEGATIVE_INFINITY),
                new Vec3(0, Double.POSITIVE_INFINITY, 0)}) {
            hidden(bad, origin, east);
            hidden(origin, bad, east);
            hidden(origin, east, bad);
        }
    }

    private static RoadMelee blade(int slot) {
        return new RoadMelee(slot, new RoadReserve(FOREIGN, slot));
    }

    private static Sight approach(double range) {
        return new Sight(new Cue(OWNER, Pose.OPEN, 0), range, true, EnumSet.allOf(Way.class));
    }

    private static void timing(int slot, boolean contact, int span, boolean interrupt) {
        var melee = blade(slot);
        int first = -1, calls = 0;
        // Switching away from a bow does not remove RoadFighter's archer field.
        boolean solo = slot != RoadArcher.SLOT;
        var target = approach(3.2);
        for (int t = 1; t < 100; t++) {
            boolean gone = interrupt && first > 0 && t > first;
            var frame = melee.tick(t, gone ? null : target, false, solo, contact && first < 0);
            if (frame.pose() == Pose.WINDUP && first < 0) {
                first = t;
                check(melee.windupTicks() == span, "unexpected visible preparation");
            }
            boolean fresh = CompanionWatch.starting(melee, t);
            check(fresh == (first == t), "repeat or late call " + t);
            if (fresh) calls++;
            if (first >= 0 && t == first + span) {
                check(frame.swing() != interrupt, "recovery or target lost");
                break;
            }
        }
        check(first > 0 && calls == 1, "no first step");
        openings += calls;
    }

    private static void switchedBow(double range, boolean inReach) {
        var melee = blade(RoadArcher.SLOT);
        var target = approach(range);
        boolean prepared = false, swung = false;
        for (int t = 1; t < 100; t++) {
            var act = melee.tick(t, target, false, false, false);
            check(!CompanionWatch.starting(melee, t), "ordinary archer swing was announced");
            if (act.pose() == Pose.WINDUP) {
                check(melee.windupTicks() == 13 && !melee.pressing(), "ordinary switched blade");
                prepared = true;
            }
            if (act.swing()) {
                swung = true;
                break;
            }
        }
        check(prepared == inReach && swung == inReach, "archer blade range " + range);
    }

    private static void firstMotion(double range, boolean expected, boolean closes) {
        var melee = blade(3);
        var target = approach(range);
        for (int t = 1; t < 40; t++) {
            var act = melee.tick(t, target, false, true, false);
            if (act.pose() == Pose.WINDUP) {
                check(expected && CompanionWatch.starting(melee, t), "unannounced preparation " + range);
                check(!act.swing() && (act.intent() == Intent.CLOSE) == closes, "step or hit confused with cue");
                if (!closes) {
                    check(RoadMelee.Plant.plant(0, 0, 0, 0, range) == null, "close blade should stay planted");
                }
                return;
            }
            check(!CompanionWatch.starting(melee, t) && !act.swing(), "early warning or swing");
        }
        check(!expected, "no windup within range " + range);
    }

    public static void main(String[] args) throws Exception {
        order();
        geometry();
        check(RoadArcher.SLOT == 4, "road roster changed");
        for (boolean stop : new boolean[]{false, true}) {
            timing(3, false, 16, stop);
            timing(5, false, 14, stop);
            for (int slot = 3; slot <= 5; slot++) timing(slot, true, 10, stop);
        }
        switchedBow(2, true);
        switchedBow(2.12, true);
        switchedBow(Math.nextUp(2.12), false);
        switchedBow(3.2, false);
        firstMotion(1.2, true, false);
        firstMotion(1.35, true, false);
        firstMotion(Math.nextUp(1.35), true, true);
        firstMotion(Math.nextDown(3.48), true, true);
        firstMotion(3.48, true, true);
        firstMotion(Math.nextUp(3.48), false, false);
        for (var range : new double[]{2, 3.2, 3.481, 12}) {
            var still = blade(3);
            var target = approach(range);
            for (int t = 1; t < 140; t++) {
                still.tick(t, target, false, false, false);
                check(!CompanionWatch.starting(still, t), "ordinary swing or chase");
            }
        }
        System.out.println("COMPANION_WATCH_OK checks=" + checked + " compressed=" + cycles + " firstSteps=" + openings);
    }
}
