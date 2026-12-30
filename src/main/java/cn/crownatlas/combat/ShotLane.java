package cn.crownatlas.combat;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Ephemeral, world-local screening of an NPC's proposed flight. Coordinates are in blocks. */
public record ShotLane(Frame frame, Point launch, List<Leg> path) {
    public enum Verdict { CLEAR, HOLD, RECHECK }

    /** The authority changes revision on any change to the shot or its surroundings, including reload. */
    public record Frame(UUID archer, long tick, long revision) {
        public Frame {
            Objects.requireNonNull(archer);
            if (tick < 0 || revision < 0) throw new IllegalArgumentException("Invalid observation");
        }
    }

    public record Point(double x, double y, double z) {
        public Point {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("Invalid coordinate");
            }
        }
    }

    /** A protected volume for the whole leg, including movement and projectile clearance. */
    public record Box(Point min, Point max) {
        public Box {
            if (min.x >= max.x || min.y >= max.y || min.z >= max.z) {
                throw new IllegalArgumentException("Invalid protected volume");
            }
        }
    }

    /** Starts at launch or the preceding end. Missing observations must never be marked complete. */
    public record Leg(Point end, boolean complete, List<Box> protectedVolumes) {
        public Leg {
            Objects.requireNonNull(end);
            protectedVolumes = List.copyOf(protectedVolumes);
        }
    }

    public ShotLane {
        Objects.requireNonNull(frame);
        Objects.requireNonNull(launch);
        path = List.copyOf(path);
        if (path.isEmpty()) throw new IllegalArgumentException("Missing flight");
        Point from = launch;
        for (Leg leg : path) {
            Point to = leg.end;
            if (from.x == to.x && from.y == to.y && from.z == to.z) {
                throw new IllegalArgumentException("Empty leg");
            }
            from = to;
        }
    }

    /** Only CLEAR passes this check. This is not a release, ammunition debit or hit event. */
    public Verdict assess(Frame current) {
        if (!frame.equals(current)) return Verdict.RECHECK;
        boolean complete = true;
        Point from = launch;
        var interval = new Interval();
        for (Leg leg : path) {
            complete &= leg.complete;
            for (Box box : leg.protectedVolumes) {
                if (interval.intersects(from, leg.end, box)) return Verdict.HOLD;
            }
            from = leg.end;
        }
        return complete ? Verdict.CLEAR : Verdict.RECHECK;
    }

    /** Clip the same closed interval of segment parameters against the three axis slabs. */
    private static final class Interval {
        private double first;
        private double last;

        boolean intersects(Point from, Point to, Box box) {
            first = 0;
            last = 1;
            return clip(from.x, to.x, box.min.x, box.max.x)
                    && clip(from.y, to.y, box.min.y, box.max.y)
                    && clip(from.z, to.z, box.min.z, box.max.z);
        }

        private boolean clip(double a, double b, double low, double high) {
            if (b < a) return clip(-a, -b, -high, -low);
            if (a > high || b < low) return false;
            if (a == b) return true;
            double span = b - a;
            // Round subtractions and ratios outward. For a grazing path uncertainty means wait.
            if (a < low) {
                double entry = Math.nextDown(low - a) / Math.nextUp(span);
                first = Math.max(first, Math.nextDown(entry));
            }
            if (b > high) {
                double exit = Math.nextUp(high - a) / Math.nextDown(span);
                last = Math.min(last, Math.nextUp(exit));
            }
            return first <= last;
        }
    }
}
