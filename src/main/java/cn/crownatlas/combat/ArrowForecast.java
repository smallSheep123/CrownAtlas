package cn.crownatlas.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** One archer's last visible sample. A prediction never releases, steers or damages anything. */
public record ArrowForecast(long tick, Optional<Sight> last) {
    private static final double DRAG = .99f, GRAVITY = .05f;
    private static final double MAX_STEP = .65, MAX_LEAD = 7;
    private static final int HORIZON = 34;
    private static final Point STILL = new Point(0, 0, 0);

    public record Point(double x, double y, double z) {
        public Point {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("Non-finite coordinate");
            }
        }

        private Point offset(Point v, double scale) {
            return new Point(x + v.x * scale, y + v.y * scale, z + v.z * scale);
        }

        private double dot(Point v) {
            return x * v.x + y * v.y + z * v.z;
        }
    }

    public record Sight(UUID target, long life, Point aim) {
        public Sight {
            Objects.requireNonNull(target);
            Objects.requireNonNull(aim);
            if (life < 1) throw new IllegalArgumentException("Missing target lifetime");
        }
    }

    /** World coordinates at launch, each whole tick and finally the predicted intercept. */
    public record Flight(Point velocity, double ticks, List<Point> path) {
        public Flight {
            Objects.requireNonNull(velocity);
            path = List.copyOf(path);
            if (!(ticks > 0 && ticks <= HORIZON) || path.size() != 1 + Math.ceil(ticks)) {
                throw new IllegalArgumentException("Inconsistent arc");
            }
        }
    }

    public record Step(ArrowForecast after, Optional<Flight> forecast) {}

    public ArrowForecast {
        Objects.requireNonNull(last);
        if (tick < -1 || tick == -1 && last.isPresent()) {
            throw new IllegalArgumentException("Invalid observation clock");
        }
    }

    public static ArrowForecast empty() {
        return new ArrowForecast(-1, Optional.empty());
    }

    /** Server ticks, blocks and blocks per tick. Empty sight discards all target information. */
    public Step sample(long now, Optional<Sight> visible, Point origin, double speed) {
        if (now < 0 || !(speed > 0) || !Double.isFinite(speed * speed * HORIZON * HORIZON)) {
            throw new IllegalArgumentException("Invalid observation or arrow speed");
        }
        Objects.requireNonNull(origin);
        Objects.requireNonNull(visible);
        if (now <= tick) return new Step(this, Optional.empty());
        var next = new ArrowForecast(now, visible);
        if (visible.isEmpty()) return new Step(next, Optional.empty());
        Sight sight = visible.get();
        Point movement = STILL;
        if (tick == now - 1 && last.isPresent()) {
            Sight prior = last.get();
            if (prior.target.equals(sight.target) && prior.life == sight.life) {
                Point delta = sight.aim.offset(prior.aim, -1);
                if (delta.dot(delta) <= MAX_STEP * MAX_STEP) movement = new Point(delta.x, 0, delta.z);
            }
        }
        return new Step(next, predict(origin, sight.aim, movement, speed));
    }

    private static Optional<Flight> predict(Point origin, Point aim, Point movement, double speed) {
        Point offset = aim.offset(origin, -1);
        if (offset.dot(offset) == 0) return Optional.empty();
        double stop = MAX_LEAD / Math.hypot(movement.x, movement.z);
        double travel = 0, scale = 1, drop = 0, down = 0;
        for (int tick = 0; tick < HORIZON; tick++) {
            // Both the target and the arrow move linearly within a tick. Split at the lead cap.
            double start = tick;
            while (start < tick + 1) {
                double end = start < stop ? Math.min(tick + 1, stop) : tick + 1;
                var at = new Point(offset.x, offset.y + drop + down * (start - tick), offset.z)
                        .offset(movement, Math.min(start, stop));
                var slope = new Point(0, down, 0).offset(movement, start < stop ? 1 : 0);
                double length = travel + scale * (start - tick);
                double dt = firstRoot(at, slope, speed * length, speed * scale);
                if (dt > end - start) {
                    // Subtracting world coordinates can shift a boundary hit outside both ticks.
                    double span = end - start;
                    Point edge = at.offset(slope, span);
                    double radius = speed * (length + scale * span);
                    if (Math.abs(Math.sqrt(edge.dot(edge)) - radius) <= Math.min(1e-9, radius * 1e-8)) {
                        dt = span;
                    }
                }
                if (dt >= 0 && dt <= end - start && start + dt > 0) {
                    Point displacement = at.offset(slope, dt);
                    double norm = Math.sqrt(displacement.dot(displacement));
                    if (!(norm > 0)) return Optional.empty();
                    Point velocity = STILL.offset(displacement, speed / norm);
                    return Optional.of(trace(origin, velocity, start + dt));
                }
                start = end;
            }
            travel += scale;
            scale *= DRAG;
            drop += down;
            down = down * DRAG + GRAVITY;
        }
        return Optional.empty();
    }

    /** Earliest nonnegative solution of |p + v*t|² = (r + growth*t)², including tangency. */
    private static double firstRoot(Point p, Point v, double r, double growth) {
        double a = v.dot(v) - growth * growth;
        double b = p.dot(v) - r * growth;
        double c = p.dot(p) - r * r;
        if (c <= 0) return 0;
        if (a >= 0 && b >= 0) return Double.POSITIVE_INFINITY;
        double disc = b * b - a * c;
        if (disc < 0) return Double.POSITIVE_INFINITY;
        double root = Math.sqrt(disc);
        // Rationalize the smaller root to avoid subtracting nearly equal numbers.
        return b < 0 ? c / (root - b) : (-b - root) / a;
    }

    private static Flight trace(Point origin, Point velocity, double ticks) {
        var path = new ArrayList<Point>();
        path.add(origin);
        Point at = origin, v = velocity;
        for (int n = 0; n < ticks; n++) {
            at = at.offset(v, Math.min(1, ticks - n));
            path.add(at);
            v = new Point(v.x * DRAG, v.y * DRAG - GRAVITY, v.z * DRAG);
        }
        return new Flight(velocity, ticks, path);
    }
}
