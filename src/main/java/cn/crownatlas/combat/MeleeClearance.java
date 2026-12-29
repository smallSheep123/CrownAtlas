package cn.crownatlas.combat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/** Last evaluated server tick of a local encounter. No reservation survives into the next tick. */
public record MeleeClearance(String scene, long tick) {
    public MeleeClearance {
        if (scene.isBlank() || tick < -1) throw new IllegalArgumentException("Invalid encounter");
    }

    /** World space in blocks. Touching faces do not overlap. */
    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        public Box {
            if (!valid(minX, maxX) || !valid(minY, maxY) || !valid(minZ, maxZ)) {
                throw new IllegalArgumentException("Invalid bounds");
            }
        }

        private static boolean valid(double low, double high) {
            return Double.isFinite(low) && Double.isFinite(high) && low < high;
        }

        private boolean covers(Box b) {
            return minX <= b.minX && minY <= b.minY && minZ <= b.minZ
                    && maxX >= b.maxX && maxY >= b.maxY && maxZ >= b.maxZ;
        }

        private boolean overlaps(Box b) {
            return minX < b.maxX && maxX > b.minX && minY < b.maxY && maxY > b.minY
                    && minZ < b.maxZ && maxZ > b.minZ;
        }
    }

    /** The sweep includes all intermediate positions. Use body as sweep for a stationary obstacle. */
    public record Step(UUID actor, long waitingSince, Box body, Box sweep) {
        public Step {
            Objects.requireNonNull(actor);
            if (waitingSince < 0 || !sweep.covers(body)) {
                throw new IllegalArgumentException("Invalid step");
            }
        }

        private Advice evaluate(List<Step> all, List<Box> reserved) {
            // Never depend on a second actor vacating their starting position this tick.
            for (Step other : all) {
                if (other != this && sweep.overlaps(other.body)) return Advice.OCCUPIED;
            }
            for (Box earlier : reserved) {
                if (sweep.overlaps(earlier)) return Advice.YIELD;
            }
            return Advice.PROCEED;
        }
    }

    public enum Advice { PROCEED, OCCUPIED, YIELD }

    /** Only proposed movers receive advice. Recheck actual bounds before applying any move. */
    public record Plan(MeleeClearance next, Map<UUID, Advice> moves) {
        public Plan {
            Objects.requireNonNull(next);
            moves = Collections.unmodifiableMap(new TreeMap<>(moves));
        }
    }

    /** One complete batch, independent of input order. An earlier move may be cancelled at any time. */
    public Optional<Plan> propose(String key, long now, List<Step> batch) {
        if (now < 0) throw new IllegalArgumentException("Negative tick");
        if (!scene.equals(key) || now <= tick) return Optional.empty();

        var steps = new ArrayList<>(batch);
        steps.sort(Comparator.comparingLong(Step::waitingSince).thenComparing(Step::actor));
        var actors = new HashSet<UUID>();
        for (Step step : steps) {
            if (step.waitingSince > now || !actors.add(step.actor)) {
                throw new IllegalArgumentException("Future or duplicate step");
            }
        }

        var moves = new TreeMap<UUID, Advice>();
        var reserved = new ArrayList<Box>();
        for (Step step : steps) {
            if (step.body.covers(step.sweep)) continue;
            Advice advice = step.evaluate(steps, reserved);
            if (advice == Advice.PROCEED) reserved.add(step.sweep);
            moves.put(step.actor, advice);
        }
        return Optional.of(new Plan(new MeleeClearance(scene, now), moves));
    }
}
