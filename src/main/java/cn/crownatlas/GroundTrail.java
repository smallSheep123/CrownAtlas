package cn.crownatlas;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.UUID;

/** A short trail from one actual body. Coordinates are blocks, time is server game ticks. */
final class GroundTrail {
    enum Heading { E, SE, S, SW, W, NW, N, NE }
    record Foot(double x, double y, double z) {
        boolean finite() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
        }
        double distance(Foot other) {
            return Math.hypot(other.x - x, other.z - z);
        }
    }
    record Print(UUID body, long made, Foot foot, Heading heading) {
        long age(long now) {
            return now >= made ? now - made : -1;
        }
    }

    // Same movement bounds as FreeMarchTrail. A direction requires continuous support.
    private static final int LIMIT = 16;
    private final ArrayDeque<Print> history = new ArrayDeque<>(LIMIT);
    private final Iterable<Print> view = Collections.unmodifiableCollection(history);
    private UUID actor;
    private Foot last, start;
    private long tick = -1;

    void clear() {
        history.clear();
        actor = null;
        last = start = null;
        tick = -1;
    }

    int size() { return history.size(); }
    Print latest() { return history.peekFirst(); }
    Iterable<Print> prints() { return view; }

    // A missing sample is a break, never a bridge between two prints.
    Print sample(UUID body, long now, Foot feet) {
        if (body == null || now < 0 || (body.getMostSignificantBits() | body.getLeastSignificantBits()) == 0) {
            clear();
            return null;
        }
        if (!body.equals(actor) || now < tick) clear();
        if (now == tick) return null;
        boolean consecutive = tick >= 0 && now - tick == 1;
        actor = body;
        tick = now;
        if (feet == null || !feet.finite()) {
            last = start = null;
            return null;
        }
        if (!consecutive || last == null || feet.distance(last) > 1.5 || Math.abs(feet.y - last.y) > 1.01) {
            last = start = feet;
            return null;
        }
        last = feet;
        if (feet.distance(start) < .55) return null;
        double bearing = Math.atan2(feet.z - start.z, feet.x - start.x);
        var mark = new Print(body, now, feet, Heading.values()[(int) Math.round(bearing / (Math.PI / 4)) & 7]);
        start = feet;
        if (history.size() == LIMIT) history.removeLast();
        history.addFirst(mark);
        return mark;
    }
}
