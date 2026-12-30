package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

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

    private static void route(int town, int y, int[][] expected) throws Exception {
        var plan = new HouseholdPlan(town);
        check(plan.floor == y && plan.lot.use() == SettlementPlan.Use.LODGE, "lodging");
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
            for (int step = 0; step <= 32; step++) {
                double x = pos.x() + (next.x() - pos.x()) * step / 32;
                double z = pos.z() + (next.z() - pos.z()) * step / 32;
                check(plan.inside(x, y, z), "walk stays in aisle");
                check(Math.abs(z - (plan.lot.z() + .5)) >= 2, "door and runner clear");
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
        System.out.println("HOUSEHOLD_INN town=" + town + " id=" + plan.id + " y=" + y + " circuit=" + plan.circuit);
    }

    public static void main(String[] args) throws Exception {
        route(0, 82, new int[][]{{-22,17,104},{-13,17,0},{-13,15,68},{-13,17,0},{-11,17,48},{-13,17,0}});
        route(1, 113, new int[][]{{-65,-783,104},{-76,-783,0},{-76,-781,68},{-76,-783,0},{-78,-783,48},{-76,-783,0}});
        for (long t : new long[]{-1000, 0, 12499, 23000, 23999, 24000})
            check(HouseholdPlan.daytime(t), "day " + t);
        for (long t : new long[]{-1001, 12500, 12501, 22999, 36500})
            check(!HouseholdPlan.daytime(t), "rest " + t);
        var ids = new HashSet<>(List.of(EscortMarch.FARM, EscortMarch.INN, GreenWay.GREEN, GreenWay.REED));
        for (int town = 0; town < 2; town++) check(ids.add(new HouseholdPlan(town).id), "exclusive identity");
        var root = new HouseholdLife().save(new CompoundTag());
        check(root.getAllKeys().size() == 3 && cycle(root).equals(root), "two shifts only");
        root.putInt("version", 72);
        root.putString("future", "keep");
        check(cycle(root).equals(root), "do not rewrite other versions");
        System.out.println("HOUSEHOLD_OK checks=" + checks + " inns=2 reload=compressed live=false");
    }
}
