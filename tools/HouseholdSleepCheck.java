package cn.crownatlas;

import cn.crownatlas.SettlementPlan.Use;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;

/** Independent bed and stair coordinates from HouseInn, HouseHall and
 * HouseRooms. Actual sleep and block occupancy are checked in the client. */
public final class HouseholdSleepCheck {
    private static int checks, samples;

    private static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    private static CompoundTag reload(CompoundTag data) throws Exception {
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(data, out);
        return HouseholdLife.load(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())))
                .save(new CompoundTag());
    }

    private static CompoundTag at(int edge, Vec3 p) {
        var tag = new CompoundTag();
        tag.putInt("edge", edge);
        tag.putDouble("x", p.x); tag.putDouble("y", p.y); tag.putDouble("z", p.z);
        return tag;
    }

    private static void house(int town, Use use, Direction facing, BlockPos head, int[][] expected) throws Exception {
        var plan = new HouseholdPlan(town, use);
        var route = plan.bedside();
        var way = route.way();
        var home = way.get(0);
        check(route.head().equals(head) && route.facing() == facing, "wrong pillow " + route.head());
        check(route.foot().equals(head.relative(facing.getOpposite())), "wrong foot");
        check(BlockPos.containing(route.aisle()).equals(head.relative(facing.getCounterClockWise())), "wake side");
        check(route.owns(head) && route.owns(route.foot()) && !route.owns(null)
                && !route.owns(head.above()) && !route.owns(BlockPos.containing(route.aisle())), "bed ownership");
        check(plan.onLeg(home.x, home.z, route.branch()), "missing return to circuit");
        check(way.size() == expected.length, "spur length");

        var root = new HouseholdLife().save(new CompoundTag());
        var job = root.getCompound(plan.id);
        job.putInt("goal", route.branch()); job.putInt("remaining", 0);
        job.putDouble("x", home.x); job.putDouble("z", home.z);
        var day = root.copy();
        check(reload(root).equals(day), "legacy save changed");
        var state = new HearthRest(route);
        for (int edge = 0; edge < way.size(); edge++) {
            Vec3 a = way.get(edge), b = way.get(Math.min(way.size() - 1, edge + 1));
            int[] tile = expected[edge];
            check(a.equals(new Vec3(tile[0] + .5, tile[1], tile[2] + .5)), "unexpected tile " + a);
            check(a.x == b.x || a.z == b.z, "diagonal through furniture");
            double length = b.subtract(a).horizontalDistance();
            for (int i = 0; i <= length * 64; i++) {
                double d = i / 64d, f = length == 0 ? 0 : d / length;
                Vec3 p = a.lerp(b, f);
                if (a.y != b.y) {
                    // Centres on the five half-step stairs. The leading
                    // edge of a 60 cm body reaches each tread first.
                    double rise = Math.min(5, Math.max(0, Math.ceil((d - .2) * 2) / 2));
                    p = new Vec3(p.x, a.y + rise, p.z);
                }
                check(route.along(edge, p), "lost feet " + p);
                check(!route.along(edge, p.add(0, 2, 0)), "another storey");
                check(!route.along(edge, p.add(a.x == b.x ? 1 : 0, 0, a.x == b.x ? 0 : 1)), "through a wall");
                job.put("rest", at(edge, p));
                state.read(job, true);
                check(state.active() && state.feet().equals(p) && state.target(true) == edge
                        && state.target(false) == Math.min(edge + 1, way.size() - 1), "time reversal");
                if (i % 64 == 0) check(reload(root).equals(root), "lost night position");
                samples++;
            }
        }
        job.getCompound("rest").putBoolean("sleeping", true);
        check(reload(reload(root)).equals(root), "lost bedside lease");
        job.getCompound("rest").putInt("edge", -1);
        check(reload(root).equals(day), "invalid edge");
        job.put("rest", at(way.size(), route.aisle()));
        check(reload(root).equals(day), "out of range edge");
        job.put("rest", at(0, new Vec3(Double.NaN, home.y, home.z)));
        check(reload(root).equals(day), "non-finite position");
        job.put("rest", at(way.size() - 1, Vec3.atBottomCenterOf(head)));
        check(reload(root).equals(day), "accepted position inside bed");
        job.put("rest", at(0, home));
        job.getCompound("rest").putBoolean("sleeping", true);
        check(!reload(root).getCompound(plan.id).getCompound("rest").getBoolean("sleeping"), "lease away from bed");
        state.read(job, false);
        check(!state.active(), "unrelated day job accepted");
        state.reserve();
        state.reset();
        var claim = new CompoundTag();
        state.write(claim);
        var restored = new HearthRest(route);
        restored.read(claim, false);
        check(restored.privateBed() && !restored.active(), "lost player ownership");
        System.out.println("HEARTH id=" + plan.id + " bed=" + route.head() + " route=" + way);
    }

    public static void main(String[] args) throws Exception {
        house(0, Use.BAKE, Direction.NORTH, new BlockPos(23,82,-23),
                new int[][]{{14,82,-22},{22,82,-22},{22,82,-23}});
        house(1, Use.FORGE, Direction.WEST, new BlockPos(-110,114,-791),
                new int[][]{{-110,114,-780},{-110,114,-790}});
        house(0, Use.LODGE, Direction.WEST, new BlockPos(-25,87,18),
                new int[][]{{-13,82,17},{-15,82,17},{-15,82,14},{-21,87,14},{-21,87,19},{-25,87,19}});
        house(1, Use.LODGE, Direction.EAST, new BlockPos(-62,118,-784),
                new int[][]{{-76,113,-783},{-73,113,-783},{-73,113,-780},{-67,118,-780},
                        {-67,118,-785},{-62,118,-785}});
        house(3, Use.LODGE, Direction.NORTH, new BlockPos(819,74,11),
                new int[][]{{820,69,25},{820,69,22},{823,69,22},{823,74,16},{818,74,16},{818,74,11}});
        check(HouseholdPlan.daytime(12499) && !HouseholdPlan.daytime(12500)
                && !HouseholdPlan.daytime(22999) && HouseholdPlan.daytime(23000)
                && HouseholdPlan.daytime(24000), "wrong sleep window");
        System.out.println("HOUSEHOLD_SLEEP_OK checks=" + checks + " samples=" + samples + " live=false");
    }
}
