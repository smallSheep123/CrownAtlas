package cn.crownatlas;

import cn.crownatlas.SettlementPlan.Use;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.Routes.DX;
import static cn.crownatlas.Routes.DZ;

/** Ground-floor circuits in the local frames of HouseInn and HouseRooms.
 * Keep the central aisle and both door leaves clear. */
final class HouseholdPlan {
    static final String BAKER = "household/green/bake";
    static final String SMITH = "household/birch/forge";
    enum Task { COUNTER, TURN, TABLE, DOOR, OVEN, MIX, BREAD, STOCK, BENCH, ANVIL }
    record Stop(PilgrimWay.Point feet, float yaw, Task task, int pause) {}

    final SettlementPlan.Plot lot;
    final int floor;
    final String id;
    final List<Stop> circuit;

    HouseholdPlan(int town) { this(town, Use.LODGE); }

    HouseholdPlan(int town, Use use) {
        if (town == 0 && use == Use.LODGE) id = InnLocker.ACTOR;
        else if (town == 1 && use == Use.LODGE) id = "household/birch/3";
        else if (town == 3 && use == Use.LODGE) id = InnLocker.REED_ACTOR;
        else if (town == 0 && use == Use.BAKE) id = BAKER;
        else if (town == 1 && use == Use.FORGE) id = SMITH;
        else throw new IllegalArgumentException("no indoor shift");
        lot = SettlementPlan.get(town).plots.stream()
                .filter(p -> p.use() == use).findFirst().orElseThrow();
        floor = Atlas.at(lot.doorX(), lot.doorZ()).y() + 1;
        if (use == Use.BAKE) {
            // Leave a full tile for the forward foot probe in front of the oven.
            int aisle = 2 - lot.a();
            circuit = List.of(stop(aisle, 4 - lot.b(), 0, -1, Task.OVEN, 88),
                    stop(aisle, -1, -1, 0, Task.MIX, 72),
                    stop(aisle, 1, -1, 0, Task.BREAD, 64),
                    stop(aisle, 4, -1, 0, Task.STOCK, 52));
            return;
        }
        if (use == Use.FORGE) {
            // Turn parallel to the long bench before approaching either tool.
            int aisle = 2 - lot.a();
            Stop back = stop(aisle, -4, 0, 0, Task.TURN, 0);
            Stop across = stop(-3, -4, 0, 0, Task.TURN, 0);
            circuit = List.of(stop(aisle, -2, -1, 0, Task.BENCH, 84), back, across,
                    stop(-3, 0, 1, 0, Task.ANVIL, 104), across, back);
            return;
        }
        int table = lot.b() - 3;
        Stop turn = stop(2, table, 0, 0, Task.TURN, 0);
        circuit = List.of(
                stop(2, 4 - lot.b(), 0, -1, Task.COUNTER, 104),
                turn, stop(lot.a() - 3, table, 1, 0, Task.TABLE, 68),
                turn, stop(2, lot.b() - 1, -2, 1, Task.DOOR, 48), turn);
    }

    int x(int u, int v) { return lot.x() + DZ[lot.face()] * u + DX[lot.face()] * v; }
    int z(int u, int v) { return lot.z() - DX[lot.face()] * u + DZ[lot.face()] * v; }

    record Bedside(int branch, List<Vec3> way, BlockPos head, Direction facing, boolean inn) {
        Vec3 aisle() { return way.get(way.size() - 1); }
        BlockPos foot() { return head.relative(facing.getOpposite()); }
        boolean owns(BlockPos pos) { return head.equals(pos) || foot().equals(pos); }

        // The saved point belongs to this edge, not an arbitrary room.
        // The stair rises five metres over the middle five blocks, in
        // half-block treads. Carpets contribute one sixteenth of a block.
        boolean along(int index, Vec3 at) {
            if (index < 0 || index >= way.size()) return false;
            Vec3 a = way.get(index), b = way.get(Math.min(index + 1, way.size() - 1));
            Vec3 axis = b.subtract(a).multiply(1, 0, 1);
            double span = axis.horizontalDistance();
            double d = span == 0 ? 0 : Math.max(0, Math.min(span, at.subtract(a).dot(axis) / span));
            Vec3 nearest = span == 0 ? a : a.add(axis.scale(d / span));
            double height = a.y == b.y ? a.y : a.y + Math.min(5, d);
            return at.subtract(nearest).horizontalDistanceSqr() <= .34 * .34
                    && Math.abs(at.y - height) <= (a.y == b.y ? .125 : .61);
        }
    }

    private Vec3 tile(int u, int v, int up) { return new Vec3(x(u, v) + .5, floor + up, z(u, v) + .5); }

    Bedside bedside() {
        boolean inn = lot.use() == Use.LODGE;
        int u = inn ? 1 : lot.a() - 1, v = (inn ? 1 : 3) - lot.b(), up = inn ? 5 : 0;
        int branch = lot.use() == Use.BAKE ? 0 : 1;
        var stop = circuit.get(branch).feet();
        Vec3 start = new Vec3(stop.x(), floor, stop.z()), end = tile(u - 1, v, up);
        var way = switch (lot.use()) {
            // Approach the stairs in front of the bench. Cross behind
            // the upper rail, then go through the open blue-room door.
            case LODGE -> List.of(start, tile(2, 3, 0), tile(lot.a() - 2, 3, 0),
                    tile(lot.a() - 2, -3, 5), tile(0, -3, 5), end);
            case BAKE -> List.of(start, tile(u - 1, v + 1, 0), end);
            case FORGE -> List.of(start, end);
            default -> throw new IllegalArgumentException("no bed");
        };
        var head = new BlockPos(x(u, v), floor + up, z(u, v));
        return new Bedside(branch, way, head, Direction.fromDelta(-DX[lot.face()], 0, -DZ[lot.face()]), inn);
    }

    // A saved courier can be touching a bar stool. The 0.31 m foot probe
    // needs a little more clearance than the body. Aim back into the aisle
    // over the next two metres, retaining the full visitor lookahead.
    PilgrimWay.Point approach(int goal, double x, double z) {
        var end = circuit.get(goal).feet();
        if (goal == 0 || circuit.get(goal - 1).task() != Task.COUNTER) return end;
        var start = circuit.get(goal - 1).feet();
        if (start.z() == end.z() && Math.abs(end.x() - x) > 2)
            return new PilgrimWay.Point(x + Math.copySign(2, end.x() - x), end.z());
        if (start.x() == end.x() && Math.abs(end.z() - z) > 2)
            return new PilgrimWay.Point(end.x(), z + Math.copySign(2, end.z() - z));
        return end;
    }

    private Stop stop(int u, int v, int du, int dv, Task task, int pause) {
        var feet = new PilgrimWay.Point(x(u, v) + .5, z(u, v) + .5);
        float yaw = (float) Math.toDegrees(Math.atan2(lot.x() - x(du, dv), z(du, dv) - lot.z()));
        return new Stop(feet, yaw, task, pause);
    }

    boolean inside(double x, double y, double z) {
        if (!(Math.abs(y - floor) < .125)) return false;
        if (lot.use() == Use.LODGE) return inInn(x, z);
        for (int i = 0; i < circuit.size(); i++) if (onLeg(x, z, i)) return true;
        return false;
    }

    private boolean inInn(double x, double z) {
        double dx = x - lot.x() - .5, dz = z - lot.z() - .5;
        double u = dx * DZ[lot.face()] - dz * DX[lot.face()];
        double v = dx * DX[lot.face()] + dz * DZ[lot.face()];
        return u >= 1.5 && u <= lot.a() - 2.5
                && v >= 3.5 - lot.b() && v <= lot.b() - .5;
    }

    // A restored workshop leg cannot point through the bench from the far aisle.
    // Keep the original two inn records' wider admissible area.
    boolean onLeg(double x, double z, int goal) {
        if (lot.use() == Use.LODGE) return inInn(x, z);
        var a = circuit.get(goal == 0 ? circuit.size() - 1 : goal - 1).feet();
        var b = circuit.get(goal).feet();
        return x >= Math.min(a.x(), b.x()) - .45 && x <= Math.max(a.x(), b.x()) + .45
                && z >= Math.min(a.z(), b.z()) - .45 && z <= Math.max(a.z(), b.z()) + .45;
    }

    static boolean daytime(long clock) {
        long day = Math.floorMod(clock, 24000);
        return day < 12500 || day >= 23000;
    }
}
