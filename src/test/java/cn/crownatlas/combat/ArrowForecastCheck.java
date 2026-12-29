package cn.crownatlas.combat;

import cn.crownatlas.combat.ArrowForecast.Flight;
import cn.crownatlas.combat.ArrowForecast.Point;
import cn.crownatlas.combat.ArrowForecast.Sight;

import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;

public final class ArrowForecastCheck {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    private static final Point ZERO = new Point(0, 0, 0);
    private static final double SPEED = 1.83f;
    private static int flights;

    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
    }

    private static void close(double actual, double expected) {
        check(Math.abs(actual - expected) < 1e-8, actual + " != " + expected);
    }

    private static void invalid(Runnable test) {
        try {
            test.run();
            throw new AssertionError("Invalid input accepted");
        } catch (IllegalArgumentException expected) {
            // Rejected before use.
        }
    }

    private static Optional<Sight> seen(Point aim) {
        return Optional.of(new Sight(A, 1, aim));
    }

    /** Advance an independent projectile, never using the predictor to compute the expected hit. */
    private static Flight verify(Point origin, Point aim, double dx, double dz, double speed) {
        var previous = new Point(aim.x() - dx, aim.y(), aim.z() - dz);
        var before = new ArrowForecast(10, seen(previous));
        var step = before.sample(11, seen(aim), origin, speed);
        Flight f = step.forecast().orElseThrow(() -> new AssertionError("No solution " + aim));
        var v = f.velocity();
        double x = origin.x(), y = origin.y(), z = origin.z();
        double u = v.x(), w = v.y(), s = v.z();
        close(Math.hypot(u, Math.hypot(w, s)), speed);
        check(f.path().get(0).equals(origin), "Launch point");
        for (int i = 0; i < f.ticks(); i++) {
            double dt = Math.min(1, f.ticks() - i);
            x += dt * u;
            y += dt * w;
            z += dt * s;
            Point at = f.path().get(i + 1);
            close(at.x(), x);
            close(at.y(), y);
            close(at.z(), z);
            u *= .99f;
            w = w * .99f - .05f;
            s *= .99f;
        }
        double lead = Math.min(f.ticks(), 7 / Math.hypot(dx, dz));
        close(x, aim.x() + dx * lead);
        close(y, aim.y());
        close(z, aim.z() + dz * lead);
        flights++;
        return f;
    }

    private static void arcs() {
        var origin = new Point(-80, 68, -910);
        for (int x : new int[]{-19, 0, 13}) for (int y : new int[]{-10, 0, 7}) {
            for (int z : new int[]{-22, 12, 28}) for (double vx : new double[]{-.45, 0, .35}) {
                for (double vz : new double[]{-.2, 0, .25}) {
                    verify(origin, new Point(-80 + x, 68 + y, -910 + z), vx, vz, SPEED);
                }
            }
        }
        var capped = verify(ZERO, new Point(0, 0, 38), .6, 0, SPEED);
        close(capped.path().get(capped.path().size() - 1).x(), 7);
        var slow = verify(ZERO, new Point(.2, 0, 0), -.6, 0, .1);
        close(slow.ticks(), 2.0 / 7); // Two crossings in one tick. Choose the first.
        close(verify(ZERO, new Point(.15, 0, 0), -.3, 0, .3).ticks(), .25);
        close(verify(ZERO, new Point(3.0 / 32, 4.0 / 32, 0), -.625, 0, .5).ticks(), 5.0 / 12);
        close(verify(ZERO, new Point(0, 0, 1), 0, 0, 1).ticks(), 1);
        // Furthest horizontal point for a unit arrow, on its actual descending trajectory.
        double x = 0, y = 0, vx = 1, vy = 0;
        for (int t = 0; t < 34; t++) {
            x += vx;
            y += vy;
            vx *= .99f;
            vy = vy * .99f - .05f;
        }
        close(verify(ZERO, new Point(x, y, 0), 0, 0, 1).ticks(), 34);
        // A known 34-tick flight translated far from zero. World subtraction loses low bits.
        close(verify(new Point(-17655.279990244282, 351.97822121708805, 13560.298061226742),
                new Point(-17639.518264109363, 347.60233311459723, 13605.491760708563),
                0, 0, 1.8044005165010855).ticks(), 34);
        verify(ZERO, new Point(x - .001, y, 0), 0, 0, 1);
        check(ArrowForecast.empty().sample(0, seen(new Point(x + 1e-7, y, 0)), ZERO, 1)
                .forecast().isEmpty(), "Past horizon");
    }

    private static void observations() {
        var visible = seen(new Point(0, 0, 18));
        var prior = new ArrowForecast(8, seen(new Point(-.25, 0, 18)));
        var step = prior.sample(9, visible, ZERO, SPEED);
        var shot = step.forecast().orElseThrow();
        check(shot.velocity().x() > 0, "Expected horizontal lead");
        var restored = new ArrowForecast(prior.tick(), prior.last());
        check(restored.sample(9, visible, ZERO, SPEED).equals(step), "Reload changed proposal");
        var after = new ArrowForecast(step.after().tick(), step.after().last());
        for (long tick : new long[]{7, 9}) {
            var replay = after.sample(tick, Optional.empty(), ZERO, SPEED);
            check(replay.after() == after && replay.forecast().isEmpty(), "Repeat or stale");
        }
        var lost = prior.sample(9, Optional.empty(), ZERO, SPEED);
        check(lost.after().last().isEmpty() && lost.forecast().isEmpty(), "Hidden target retained");
        var gap = new ArrowForecast(7, prior.last());
        var changed = new ArrowForecast(8, Optional.of(new Sight(B, 1, prior.last().get().aim())));
        var respawn = new ArrowForecast(8, Optional.of(new Sight(A, 2, prior.last().get().aim())));
        var jump = new ArrowForecast(8, seen(new Point(-Math.nextUp(.65), 0, 18)));
        for (var reset : new ArrowForecast[]{gap, changed, respawn, jump, ArrowForecast.empty()}) {
            close(reset.sample(9, visible, ZERO, SPEED).forecast().orElseThrow().velocity().x(), 0);
        }
        close(lost.after().sample(10, visible, ZERO, SPEED).forecast().orElseThrow().velocity().x(), 0);
        close(after.sample(10, visible, ZERO, SPEED).forecast().orElseThrow().velocity().x(), 0);
        verify(ZERO, visible.get().aim(), .65, 0, SPEED);
        var turn = after.sample(10, prior.last(), ZERO, SPEED).forecast().orElseThrow();
        check(turn.velocity().x() < 0 && shot.velocity().x() > 0, "Turn altered prior flight");
        check(shot.path().get(shot.path().size() - 1).x() > 2, "A sudden stop must allow a miss");
        var points = new ArrayList<>(shot.path());
        var copy = new Flight(shot.velocity(), shot.ticks(), points);
        points.clear();
        check(copy.equals(shot), "Shared mutable path");
        try {
            copy.path().clear();
            throw new AssertionError("Writable path");
        } catch (UnsupportedOperationException expected) {
            // Read-only.
        }
        var last = new ArrowForecast(Long.MAX_VALUE - 1, prior.last());
        check(last.sample(Long.MAX_VALUE, visible, ZERO, SPEED).forecast().orElseThrow().equals(shot),
                "Clock overflow");
    }

    public static void main(String[] args) {
        arcs();
        observations();
        var empty = ArrowForecast.empty();
        check(empty.sample(0, seen(ZERO), ZERO, SPEED).forecast().isEmpty(), "Identical points");
        check(empty.sample(0, seen(new Point(0, 500, 0)), ZERO, SPEED).forecast().isEmpty(), "Too high");
        invalid(() -> new ArrowForecast(-1, seen(ZERO)));
        invalid(() -> new ArrowForecast(-2, Optional.empty()));
        invalid(() -> new Sight(A, 0, ZERO));
        invalid(() -> new Point(0, Double.NaN, 1));
        invalid(() -> new Point(Double.NEGATIVE_INFINITY, 0, 1));
        invalid(() -> empty.sample(-1, seen(ZERO), ZERO, 1));
        for (double speed : new double[]{0, -.1, Double.NaN, Double.POSITIVE_INFINITY, Double.MAX_VALUE}) {
            invalid(() -> empty.sample(1, seen(ZERO), ZERO, speed));
        }
        System.out.println("ArrowForecastCheck OK " + flights + " arcs, sight loss, turn, replay and reload");
    }
}
