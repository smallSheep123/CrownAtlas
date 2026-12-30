package cn.crownatlas;

import java.util.List;

import static cn.crownatlas.Routes.DX;
import static cn.crownatlas.Routes.DZ;

/** A ground-floor circuit in the local frame of HouseInn.taproom.
 * U=0 and both door leaves stay free. Both inns have a second table. */
final class HouseholdPlan {
    enum Task { COUNTER, TURN, TABLE, DOOR }
    record Stop(PilgrimWay.Point feet, float yaw, Task task, int pause) {}

    final SettlementPlan.Plot lot;
    final int floor;
    final String id;
    final List<Stop> circuit;

    HouseholdPlan(int town) {
        id = switch (town) {
            case 0 -> "household/green/1";
            case 1 -> "household/birch/3";
            default -> throw new IllegalArgumentException("no inn shift");
        };
        lot = SettlementPlan.get(town).plots.stream()
                .filter(p -> p.use() == SettlementPlan.Use.LODGE).findFirst().orElseThrow();
        floor = Atlas.at(lot.doorX(), lot.doorZ()).y() + 1;
        int table = lot.b() - 3;
        Stop turn = stop(2, table, 0, 0, Task.TURN, 0);
        circuit = List.of(
                stop(2, 4 - lot.b(), 0, -1, Task.COUNTER, 104),
                turn, stop(lot.a() - 3, table, 1, 0, Task.TABLE, 68),
                turn, stop(2, lot.b() - 1, -2, 1, Task.DOOR, 48), turn);
    }

    int x(int u, int v) { return lot.x() + DZ[lot.face()] * u + DX[lot.face()] * v; }
    int z(int u, int v) { return lot.z() - DX[lot.face()] * u + DZ[lot.face()] * v; }

    private Stop stop(int u, int v, int du, int dv, Task task, int pause) {
        var feet = new PilgrimWay.Point(x(u, v) + .5, z(u, v) + .5);
        float yaw = (float) Math.toDegrees(Math.atan2(lot.x() - x(du, dv), z(du, dv) - lot.z()));
        return new Stop(feet, yaw, task, pause);
    }

    boolean inside(double x, double y, double z) {
        double dx = x - lot.x() - .5, dz = z - lot.z() - .5;
        double u = dx * DZ[lot.face()] - dz * DX[lot.face()];
        double v = dx * DX[lot.face()] + dz * DZ[lot.face()];
        return Math.abs(y - floor) < .125 && u >= 1.5 && u <= lot.a() - 2.5
                && v >= 3.5 - lot.b() && v <= lot.b() - .5;
    }

    static boolean daytime(long clock) {
        long day = Math.floorMod(clock, 24000);
        return day < 12500 || day >= 23000;
    }
}
