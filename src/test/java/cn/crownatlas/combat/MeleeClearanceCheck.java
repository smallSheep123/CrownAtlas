package cn.crownatlas.combat;

import cn.crownatlas.combat.MeleeClearance.Advice;
import cn.crownatlas.combat.MeleeClearance.Box;
import cn.crownatlas.combat.MeleeClearance.Step;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MeleeClearanceCheck {
    private static final String SCENE = "gate";
    private static final MeleeClearance INITIAL = new MeleeClearance(SCENE, -1);
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final UUID C = new UUID(0, 3);

    public static void main(String[] args) {
        crossing();
        edges();
        invalidInputs();
        tinyGrid();
        System.out.println("MeleeClearance OK: 6561 pairs, crossing, cancellation, bounds, replay and reload");
    }

    private static void crossing() {
        var left = new Step(A, 4, box(-2, 80, 0), new Box(-2, 80, 0, 3, 82, 1));
        var near = new Step(B, 4, box(0, 80, -2), new Box(0, 80, -2, 1, 82, 3));
        var input = new ArrayList<>(List.of(near, left));
        var plan = INITIAL.propose(SCENE, 10, input).orElseThrow();
        input.clear();
        check(plan.moves().equals(Map.of(A, Advice.PROCEED, B, Advice.YIELD)));
        check(List.copyOf(plan.moves().keySet()).equals(List.of(A, B)));
        try {
            plan.moves().clear();
            throw new AssertionError("Mutable advice");
        } catch (UnsupportedOperationException expected) {
            // The caller cannot alter the proposal.
        }
        var stored = new MeleeClearance(plan.next().scene(), plan.next().tick());
        check(stored.propose(SCENE, 10, List.of(left, near)).isEmpty());
        check(stored.propose(SCENE, 9, List.of(left)).isEmpty());
        check(stored.propose("bridge", 11, List.of(near)).isEmpty());
        // A cancelled. No stale claim, and B now has the longer wait.
        var resumed = new Step(A, 11, left.body(), left.sweep());
        check(stored.propose(SCENE, 11, List.of(resumed, near)).orElseThrow().moves()
                .equals(Map.of(A, Advice.YIELD, B, Advice.PROCEED)));
        // The obstruction stops A, but its abandoned sweep must not stop B.
        var occupied = box(2, 80, 0);
        var obstacle = new Step(C, 9, occupied, occupied);
        check(advise(left, near, obstacle).equals(Map.of(A, Advice.OCCUPIED, B, Advice.PROCEED)));
        check(advise(left, new Step(B, 4, occupied, left.sweep())).equals(
                Map.of(A, Advice.OCCUPIED, B, Advice.OCCUPIED)));
        check(advise(near).equals(Map.of(B, Advice.PROCEED)));
        check(advise(obstacle).isEmpty());
        check(advise().isEmpty());
    }

    private static void edges() {
        var body = box(-1, -2, 0);
        var wall = box(1, -2, 0);
        var still = new Step(C, 0, wall, wall);
        for (double end : new double[]{Math.nextDown(1.0), 1.0, Math.nextUp(1.0)}) {
            var mover = new Step(A, 0, body, new Box(-1, -2, 0, end, 0, 1));
            check(advise(mover, still).get(A) == (end > 1 ? Advice.OCCUPIED : Advice.PROCEED));
        }
        var above = new Step(B, 0, box(1, 0, 0), new Box(-1, 0, 0, 2, 2, 1));
        var below = new Step(A, 0, body, new Box(-1, -2, 0, 2, 0, 1));
        check(advise(above, below).equals(Map.of(A, Advice.PROCEED, B, Advice.PROCEED)));
        var rising = new Step(A, 0, body, new Box(-1, -2, 0, 2, .01, 1));
        check(advise(above, rising).equals(Map.of(A, Advice.OCCUPIED, B, Advice.PROCEED)));
    }

    private static void invalidInputs() {
        var b = box(-2, 0, 0);
        var idle = new Step(A, 0, b, b);
        invalid(() -> new MeleeClearance(" ", 0));
        invalid(() -> new MeleeClearance(SCENE, -2));
        invalid(() -> INITIAL.propose(SCENE, -1, List.of()));
        invalid(() -> advise(idle, idle));
        invalid(() -> advise(new Step(A, 12, b, b)));
        invalid(() -> new Step(A, -1, b, b));
        invalid(() -> new Step(A, 1, b, box(-1, 0, 0)));
        invalid(() -> new Box(0, 0, 0, 0, 1, 1));
        invalid(() -> new Box(0, 2, 0, 1, 1, 1));
        invalid(() -> new Box(0, 0, Double.NaN, 1, 1, 1));
        invalid(() -> new Box(0, 0, 0, 1, Double.POSITIVE_INFINITY, 1));
    }

    /** Independent oracle: rasterize the swept cells of two unit footprints on a 3 by 3 board. */
    private static void tinyGrid() {
        for (int i = 0; i < 81; i++) {
            for (int j = 0; j < 81; j++) {
                Step a = path(A, i), b = path(B, j);
                int first = cells(i), second = cells(j);
                boolean busyA = (first & (1 << (j / 9))) != 0;
                boolean busyB = (second & (1 << (i / 9))) != 0;
                Advice expectedA = i / 9 == i % 9 ? null : busyA ? Advice.OCCUPIED : Advice.PROCEED;
                Advice expectedB = j / 9 == j % 9 ? null : busyB ? Advice.OCCUPIED
                        : expectedA == Advice.PROCEED && (first & second) != 0 ? Advice.YIELD : Advice.PROCEED;
                var result = advise(a, b);
                if (result.get(A) != expectedA || result.get(B) != expectedB || !result.equals(advise(b, a))) {
                    throw new AssertionError("Paths " + i + " / " + j + " gave " + result);
                }
            }
        }
    }

    private static int cells(int path) {
        int mask = 0;
        int x = path / 9 % 3, z = path / 27;
        int dx = path % 3 - x, dz = path % 9 / 3 - z;
        for (int a = 0; a <= Math.abs(dx); a++) {
            for (int b = 0; b <= Math.abs(dz); b++) {
                mask |= 1 << (3 * (z + b * Integer.signum(dz)) + x + a * Integer.signum(dx));
            }
        }
        return mask;
    }

    private static Step path(UUID who, int route) {
        int x = route / 9 % 3 - 1, z = route / 27 - 1;
        int u = route % 3 - 1, v = route % 9 / 3 - 1;
        return new Step(who, 3, box(x, 0, z), new Box(Math.min(x, u), 0, Math.min(z, v),
                Math.max(x, u) + 1, 2, Math.max(z, v) + 1));
    }

    private static Box box(int x, int y, int z) {
        return new Box(x, y, z, x + 1, y + 2, z + 1);
    }

    private static Map<UUID, Advice> advise(Step... batch) {
        return INITIAL.propose(SCENE, 10, List.of(batch)).orElseThrow().moves();
    }

    private static void invalid(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Invalid input accepted");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
