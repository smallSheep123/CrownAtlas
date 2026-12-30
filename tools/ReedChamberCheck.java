package cn.crownatlas;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.ReedSluice.Action.*;
import static cn.crownatlas.ReedVault.*;

/** Test the exact block and player-side checks used by the live server.
 * No registry, player or world is constructed here. */
public final class ReedChamberCheck {
    private static int checks;

    private static void check(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("Reed chamber check " + checks);
    }

    public static void main(String[] args) {
        var controls = Map.of(new BlockPos(737, 61, 118), INLET, new BlockPos(744, 61, 122), OUTLET,
                new BlockPos(746, 61, 120), DOOR, new BlockPos(748, 60, 126), CLAIM);
        int found = 0;
        for (int x = 735; x <= 751; x++) for (int z = 104; z <= 131; z++)
            for (int y = 56; y <= 75; y++) {
                var at = new BlockPos(x, y, z);
                var a = ReedChamber.action(at);
                check(a == controls.get(at));
                if (a != null) {
                    check(protectedBlock(at));
                    found++;
                }
            }
        check(found == 4 && ReedChamber.action(SIGNATURE) == null);
        check(ReedChamber.inside(INLET, new Vec3(739.50, 60, 118.63)));
        check(ReedChamber.inside(OUTLET, new Vec3(741.43, 60, 122.51)));
        check(ReedChamber.inside(DOOR, new Vec3(747.51, 60, 120.46)));
        check(ReedChamber.inside(CLAIM, new Vec3(746.63, 60, 126.50)));
        check(!ReedChamber.inside(DOOR, new Vec3(744.5, 60, 120.5)));
        check(!ReedChamber.inside(CLAIM, new Vec3(741.5, 60, 123.5)));
        for (var a : controls.values()) {
            double left = a == DOOR ? 746 : 737, right = a == INLET || a == OUTLET ? 745 : 750;
            double near = a == CLAIM ? 125 : 116, far = a == CLAIM ? 130 : 124;
            check(!ReedChamber.inside(a, null));
            for (double x : new double[]{Math.nextDown(left), left, Math.nextDown(right), right, Double.NaN})
                for (double z : new double[]{Math.nextDown(near), near, Math.nextDown(far), far, Double.NaN})
                    for (double y : new double[]{Math.nextDown(59d), 59, Math.nextDown(64d), 64, Double.NaN}) {
                        boolean valid = (x == left || x == Math.nextDown(right)) && (z == near || z == Math.nextDown(far))
                                && (y == 59 || y == Math.nextDown(64d));
                        check(ReedChamber.inside(a, new Vec3(x, y, z)) == valid);
                    }
        }
        System.out.println("REED_CHAMBER_OK controls=" + found + " checks=" + checks);
    }
}
