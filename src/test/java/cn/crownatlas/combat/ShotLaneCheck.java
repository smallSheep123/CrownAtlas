package cn.crownatlas.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import cn.crownatlas.combat.ShotLane.Box;
import cn.crownatlas.combat.ShotLane.Frame;
import cn.crownatlas.combat.ShotLane.Leg;
import cn.crownatlas.combat.ShotLane.Point;
import cn.crownatlas.combat.ShotLane.Verdict;

public final class ShotLaneCheck {
    private static final UUID ARCHER = new UUID(2, 9);
    private static final Frame NOW = new Frame(ARCHER, 30, 4);
    private static final Point START = new Point(0, 0, 0);
    private static final Point TOP = new Point(5, 5, 0);
    private static final Point END = new Point(10, 0, 0);

    private ShotLaneCheck() {}

    private static void check(boolean passed) {
        if (!passed) throw new AssertionError();
    }

    private static void invalid(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Accepted bad path");
    }

    private static Box cube(int x, int y, int z) {
        return new Box(new Point(x - .5, y - .5, z - .5), new Point(x + .5, y + .5, z + .5));
    }

    private static Leg leg(Point end, Box... boxes) {
        return new Leg(end, true, List.of(boxes));
    }

    private static Verdict checkPath(Point from, Leg... path) {
        return new ShotLane(NOW, from, List.of(path)).assess(NOW);
    }

    public static void main(String[] args) {
        flight();
        freshness();
        invalidInputs();
        lattice();
        System.out.println("ShotLaneCheck OK: 31000 exact segments, arcs, sweeps, stale frames and reload");
    }

    private static void flight() {
        var ground = cube(5, 0, 0);
        var high = cube(5, 5, 0);
        check(checkPath(START, leg(END)) == Verdict.CLEAR);
        check(checkPath(START, leg(END, high, ground)) == Verdict.HOLD);
        check(checkPath(START, leg(TOP, ground), leg(END, ground)) == Verdict.CLEAR);
        check(checkPath(START, leg(TOP), leg(END, high)) == Verdict.HOLD);
        check(checkPath(END, leg(TOP, high), leg(START)) == Verdict.HOLD);
        check(checkPath(START, leg(END, cube(0, 0, 0))) == Verdict.HOLD);
        check(checkPath(START, leg(END, cube(10, 0, 0))) == Verdict.HOLD);
        check(checkPath(START, leg(END, cube(-1, 0, 0), cube(11, 0, 0))) == Verdict.CLEAR);
        // A person crossing the first leg starts and ends outside it.
        var across = new Box(new Point(1.5, 1.5, -3), new Point(2.5, 2.5, 3));
        check(checkPath(START, leg(TOP, cube(2, 2, -2), cube(2, 2, 2))) == Verdict.CLEAR);
        check(checkPath(START, leg(TOP, across), leg(END)) == Verdict.HOLD);
        check(checkPath(START, leg(TOP), leg(END, across)) == Verdict.CLEAR);
        check(checkPath(START, leg(TOP, cube(1, 4, 0))) == Verdict.CLEAR);
        check(checkPath(START, leg(TOP, cube(1, 2, 0))) == Verdict.HOLD);
        for (double y : new double[]{Math.nextDown(.5), .5, Math.nextUp(.5)}) {
            var v = y > .5 ? Verdict.CLEAR : Verdict.HOLD;
            check(checkPath(new Point(10, y, 0), leg(new Point(0, y, 0), ground)) == v);
        }
        var atLimit = cube(-29_999_990, -60, 17);
        check(checkPath(new Point(-29_999_992, -62, 15), leg(new Point(-29_999_988, -58, 19), atLimit))
                == Verdict.HOLD);
        var far = new Point(Double.MAX_VALUE, 0, 0);
        check(checkPath(new Point(-Double.MAX_VALUE, 0, 0), leg(far, ground)) == Verdict.HOLD);
    }

    private static void freshness() {
        var missing = new Leg(TOP, false, List.of());
        check(checkPath(START, missing, leg(END)) == Verdict.RECHECK);
        check(checkPath(START, missing, leg(END, cube(8, 2, 0))) == Verdict.HOLD);
        var boxes = new ArrayList<Box>();
        var legs = new ArrayList<Leg>();
        legs.add(new Leg(END, true, boxes));
        var old = new ShotLane(NOW, START, legs);
        boxes.add(cube(3, 0, 0));
        legs.clear();
        check(old.path().size() == 1 && old.path().get(0).protectedVolumes().isEmpty());
        check(old.assess(NOW) == Verdict.CLEAR && old.assess(NOW) == Verdict.CLEAR);
        for (var other : List.of(new Frame(ARCHER, 31, 4), new Frame(ARCHER, 29, 4),
                new Frame(ARCHER, 30, 5), new Frame(new UUID(2, 10), 30, 4))) {
            check(old.assess(other) == Verdict.RECHECK);
        }
        var reloaded = new Frame(ARCHER, 30, 5);
        var fresh = new ShotLane(reloaded, START, List.of(new Leg(END, true, boxes)));
        check(fresh.assess(reloaded) == Verdict.HOLD);
        check(fresh.assess(NOW) == Verdict.RECHECK);
        var last = new Frame(ARCHER, Long.MAX_VALUE, Long.MAX_VALUE);
        check(new ShotLane(last, START, old.path()).assess(last) == Verdict.CLEAR);
        try {
            fresh.path().get(0).protectedVolumes().clear();
            throw new AssertionError("Mutable observation");
        } catch (UnsupportedOperationException expected) {
            check(fresh.assess(reloaded) == Verdict.HOLD);
        }
    }

    private static void invalidInputs() {
        invalid(() -> new Frame(ARCHER, -1, 1));
        invalid(() -> new Frame(ARCHER, 1, -1));
        invalid(() -> new Point(0, Double.NaN, 0));
        invalid(() -> new Point(Double.NEGATIVE_INFINITY, 0, 0));
        invalid(() -> new Box(START, TOP));
        invalid(() -> new Box(TOP, START));
        invalid(() -> checkPath(START));
        invalid(() -> checkPath(START, leg(TOP), leg(TOP)));
        invalid(() -> checkPath(START, leg(new Point(-0.0, 0, 0))));
    }

    // Axis deltas are integers of magnitude at most 4. Half-integral face crossings all
    // occur at multiples of 1/24. An intersection with a closed cube includes such a point.
    private static void lattice() {
        var grid = new ArrayList<Point>();
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
            grid.add(new Point(x, y, z));
        }
        int checked = 0;
        for (var a : grid) for (var b : grid) if (!a.equals(b)) {
            for (int offset : new int[]{0, 1}) {
                boolean blocked = false;
                for (int i = 0; i <= 24; i++) {
                    double x = (24 - i) * a.x() + i * b.x() + 24 * offset;
                    double y = (24 - i) * a.y() + i * b.y() - 24 * offset;
                    double z = (24 - i) * a.z() + i * b.z();
                    if (Math.abs(x) <= 12 && Math.abs(y) <= 12 && Math.abs(z) <= 12) blocked = true;
                }
                var expected = blocked ? Verdict.HOLD : Verdict.CLEAR;
                check(checkPath(a, leg(b, cube(-offset, offset, 0))) == expected);
                checked++;
            }
        }
        check(checked == 31_000);
    }
}
