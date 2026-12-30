package cn.crownatlas;

import cn.crownatlas.SettlementPlan.Use;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;

/** Run with JDK 17 and the main compile path plus main classes and resources. */
public final class HouseholdCheck {
    private static int checks;

    private static void check(boolean valid, String message) {
        checks++;
        if (!valid) throw new AssertionError(message);
    }

    private static CompoundTag cycle(CompoundTag original) throws Exception {
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(original, out);
        var root = NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        var data = HouseholdLife.load(root);
        return data.save(new CompoundTag());
    }

    // Independent footprints of the oven, bakery counter, long bench and anvil.
    // Give each column its full block plus the movement probe's 0.31 m radius.
    private static boolean clear(Use use, double x, double z) {
        return switch (use) {
            case BAKE -> !(x > 12.69 && x < 16.31 && z < -22.69)
                    && !(x > 12.69 && x < 14.31 && z > -21.31 && z < -13.69);
            case FORGE -> !(x > -109.31 && x < -102.69 && z > -779.31 && z < -777.69)
                    && !(x > -106.31 && x < -104.69 && z > -783.31 && z < -781.69);
            default -> throw new AssertionError("not a workshop");
        };
    }

    private static void workshopLeg(HouseholdPlan plan, int n) {
        var from = plan.circuit.get(n).feet();
        int goal = (n + 1) % plan.circuit.size();
        var to = plan.circuit.get(goal).feet();
        var here = new Vec3(from.x(), plan.floor, from.z());
        var delta = new Vec3(to.x() - from.x(), 0, to.z() - from.z());
        var dir = delta.normalize();
        double length = delta.length();
        var visitor = here.add(dir);
        check(StreetLifeGround.crossing(here, dir, length, visitor, false), "yield on narrow leg");
        check(!StreetLifeGround.crossing(here, dir, length, visitor, true), "spectator");
        check(!StreetLifeGround.crossing(here, dir, length, visitor.add(dir.z, 0, -dir.x), false),
                "clear alongside customer");
        check(!StreetLifeGround.crossing(here, dir, length, here.subtract(dir), false), "customer passed");
        for (double d = 0; d <= length; d += 1.0 / 64) {
            var at = here.add(dir.scale(d));
            check(plan.onLeg(at.x, at.z, goal) && clear(plan.lot.use(), at.x, at.z), "clear feet");
            if (length - d > Math.sqrt(.05)) {
                var probe = at.add(dir.scale(.5));
                check(clear(plan.lot.use(), probe.x, probe.z), "clear half-metre probe");
            }
        }
    }

    private static void route(int town, Use use, int y, int[][] expected) throws Exception {
        var plan = new HouseholdPlan(town, use);
        check(plan.floor == y && plan.lot.use() == use, "building");
        check(plan.circuit.size() == expected.length, "stop count");
        check(!plan.inside(plan.lot.doorX() + .5, y, plan.lot.doorZ() + .5), "outside");
        check(!plan.inside(Double.NaN, y, 0) && !plan.inside(0, y, Double.POSITIVE_INFINITY), "finite");
        var root = new HouseholdLife().save(new CompoundTag());
        var slot = root.getCompound(plan.id);
        for (int n = 0; n < expected.length; n++) {
            var stop = plan.circuit.get(n);
            var pos = stop.feet();
            check(pos.x() == expected[n][0] + .5 && pos.z() == expected[n][1] + .5, "stop " + n);
            check(stop.pause() == expected[n][2], "pause " + n);
            check(plan.inside(pos.x(), y, pos.z()), "on floor");
            check(!plan.inside(pos.x(), y + .125, pos.z()), "no furniture");
            var next = plan.circuit.get((n + 1) % expected.length).feet();
            check((pos.x() == next.x()) != (pos.z() == next.z()), "no cut through table");
            if (use != Use.LODGE) workshopLeg(plan, n);
            for (int step = 0; step <= 32; step++) {
                double x = pos.x() + (next.x() - pos.x()) * step / 32;
                double z = pos.z() + (next.z() - pos.z()) * step / 32;
                check(plan.inside(x, y, z), "walk stays in aisle");
                double side = use == Use.BAKE ? x - (plan.lot.x() + .5) : z - (plan.lot.z() + .5);
                check(Math.abs(side) >= 2, "door and runner clear");
            }
            slot.putInt("goal", n);
            slot.putDouble("x", pos.x());
            slot.putDouble("z", pos.z());
            for (int ticks : new int[]{0, stop.pause() / 2, stop.pause()}) {
                slot.putInt("remaining", ticks);
                check(cycle(cycle(root)).equals(root), "unchanged after two loads");
            }
            slot.putInt("remaining", stop.pause() + 1);
            check(!cycle(root).getCompound(plan.id).contains("x"), "invalid pause");
        }
        slot.putInt("remaining", 0);
        for (int n : new int[]{-1, expected.length, Integer.MAX_VALUE}) {
            slot.putInt("goal", n);
            check(!cycle(root).getCompound(plan.id).contains("x"), "bad goal");
        }
        slot.putInt("goal", 0);
        slot.putDouble("x", Double.NaN);
        check(!cycle(root).getCompound(plan.id).contains("x"), "bad saved feet");
        System.out.println("HOUSEHOLD_" + use + " town=" + town + " id=" + plan.id + " y=" + y + " circuit=" + plan.circuit);
    }

    private static double probeZ(double x, double z, PilgrimWay.Point aim) {
        return z + .5 * (aim.z() - z) / Math.hypot(aim.x() - x, aim.z() - z);
    }

    private static void leaveCounter() throws Exception {
        // Actual blocked return at Birch. Direct aim puts the wider probe
        // across the stool edge at z=-782 even though the actor itself fits.
        var birch = new HouseholdPlan(1);
        double x = -64.56468346972554, z = -782.3000000119209;
        check(probeZ(x, z, birch.circuit.get(1).feet()) + .31 > -782, "reproduce clipped stool");
        check(probeZ(x, z, birch.approach(1, x, z)) + .31 < -782, "leave stool after reload");
        for (int town = 0; town <= 1; town++) {
            var plan = new HouseholdPlan(town);
            var start = plan.circuit.get(0).feet();
            var end = plan.circuit.get(1).feet();
            double sign = Math.signum(end.x() - start.x());
            for (double offset : new double[]{-.2, -.19, 0, .19, .2}) {
                double sx = start.x() + sign * .065, sz = start.z() + offset;
                var data = new HouseholdLife().save(new CompoundTag());
                var slot = data.getCompound(plan.id);
                slot.putDouble("x", sx);
                slot.putDouble("z", sz);
                slot.putInt("goal", 1);
                slot.putInt("remaining", 0);
                check(cycle(cycle(data)).equals(data), "keep actual saved feet and destination");
                var aim = plan.approach(1, sx, sz);
                var next = probeZ(sx, sz, aim);
                check(Math.abs(next - start.z()) + .31 < .5, "clear either side on return");
                check((aim.x() - sx) * sign >= 2 && aim.z() == start.z(), "face down the aisle");
                var heading = new Vec3(aim.x() - sx, 0, aim.z() - sz).normalize();
                var feet = new Vec3(sx, plan.floor, sz);
                check(StreetLifeGround.crossing(feet, heading, Math.hypot(aim.x() - sx, aim.z() - sz),
                        feet.add(heading.scale(2.34)), false), "yield to a visitor before turning back");
            }
            for (double left : new double[]{0, 1.99, 2})
                check(plan.approach(1, end.x() - sign * left, end.z()).equals(end), "do not overshoot");
            for (int n = 0; n < plan.circuit.size(); n++) if (n != 1)
                check(plan.approach(n, start.x(), start.z()).equals(plan.circuit.get(n).feet()), "other leg");
        }
    }

    private static void migration() throws Exception {
        var root = new HouseholdLife().save(new CompoundTag());
        check(root.getAllKeys().equals(Set.of("version", "household/green/1", "household/birch/3",
                "household/green/bake", "household/birch/forge")), "four shifts, no spare bodies");
        var green = root.getCompound("household/green/1");
        green.putDouble("x", -19.25);
        green.putDouble("z", 17.5);
        green.putInt("goal", 1);
        green.putInt("remaining", 0);
        root.getCompound("household/birch/3").putLong("awayUntil", 24001);
        var old = root.copy();
        old.remove(HouseholdPlan.BAKER);
        old.remove(HouseholdPlan.SMITH);
        check(old.getAllKeys().size() == 3 && old.getInt("version") == 1, "two-inn v1 fixture");
        check(cycle(cycle(old)).equals(root), "upgrade once, retain inn position and absence");
        var bake = root.getCompound(HouseholdPlan.BAKER);
        bake.putDouble("x", 14.5);
        bake.putInt("goal", 3);
        bake.putInt("remaining", 52);
        var forge = root.getCompound(HouseholdPlan.SMITH);
        forge.putDouble("x", -109.5);
        forge.putDouble("z", -780.625);
        forge.putInt("goal", 2);
        forge.putInt("remaining", 0);
        for (double z : new double[]{-16.01, -16, -15.99}) {
            bake.putDouble("z", z);
            check(cycle(cycle(root)).equals(root), "save on bakery chunk border and forge turn");
        }
        forge.putInt("goal", 3);
        var corrected = cycle(root);
        check(!corrected.getCompound(HouseholdPlan.SMITH).contains("x"), "reject cut across bench");
        check(corrected.getCompound(HouseholdPlan.BAKER).equals(bake), "independent work records");
        check(!clear(Use.BAKE, 14.5, -22.75) && !clear(Use.FORGE, -107.5, -779.25),
                "head-on approach probes would hit oven and bench");
        root.putInt("version", 72);
        root.putString("future", "keep");
        check(cycle(root).equals(root), "do not rewrite other versions");
    }

    private static void greetings() {
        UUID first = new UUID(0, 1), other = new UUID(0, 2);
        var shift = new HouseholdLife.Shift(0, Use.BAKE);
        var before = shift.write();
        check(first.equals(shift.greet(first, 100)), "first visitor");
        check(first.equals(shift.greet(other, 101)), "visitor cannot interrupt another");
        check(first.equals(shift.greet(first, 129)), "held key does not extend pause");
        check(shift.greet(first, 130) == null && shift.greet(other, 189) == null, "resume for 60 ticks");
        check(other.equals(shift.greet(other, 190)), "next visitor");
        check(before.equals(shift.write()), "no transient conversation saved");
        var restored = new HouseholdLife.Shift(0, Use.BAKE);
        restored.read(shift.write());
        check(first.equals(restored.greet(first, 191)), "reload releases visitors");
    }

    public static void main(String[] args) throws Exception {
        route(0, Use.LODGE, 82, new int[][]{{-22,17,104},{-13,17,0},{-13,15,68},{-13,17,0},{-11,17,48},{-13,17,0}});
        route(1, Use.LODGE, 113, new int[][]{{-65,-783,104},{-76,-783,0},{-76,-781,68},{-76,-783,0},{-78,-783,48},{-76,-783,0}});
        route(0, Use.BAKE, 82, new int[][]{{14,-22,88},{14,-20,72},{14,-18,64},{14,-15,52}});
        route(1, Use.FORGE, 114, new int[][]{{-108,-780,84},{-110,-780,0},{-110,-782,0},
                {-106,-782,104},{-110,-782,0},{-110,-780,0}});
        for (long t : new long[]{-1000, 0, 12499, 23000, 23999, 24000})
            check(HouseholdPlan.daytime(t), "day " + t);
        for (long t : new long[]{-1001, 12500, 12501, 22999, 36500})
            check(!HouseholdPlan.daytime(t), "rest " + t);
        var ids = new HashSet<>(List.of(EscortMarch.FARM, EscortMarch.INN, GreenWay.GREEN, GreenWay.REED));
        for (int town = 0; town < 2; town++) check(ids.add(new HouseholdPlan(town).id), "exclusive identity");
        for (String id : List.of(HouseholdPlan.BAKER, HouseholdPlan.SMITH)) {
            check(ids.add(id) && MarketLife.job(id) == null && CounterFolk.member(id) == null,
                    "exclusive workshop identity");
        }
        leaveCounter();
        migration();
        greetings();
        System.out.println("HOUSEHOLD_OK checks=" + checks + " inns=2 workshops=2 reload=compressed live=false");
    }
}
