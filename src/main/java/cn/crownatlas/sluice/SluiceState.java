package cn.crownatlas.sluice;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** One server world. The mechanism is shared, learning requires a personal observation. */
public record SluiceState(int version, Map<Gate, Position> gates, Set<Knowledge> knowledge) {
    public record Gate(String dimension, String id) {
        public Gate {
            if (dimension.isBlank() || id.isBlank()) throw new IllegalArgumentException("Invalid gate");
        }
    }

    public record Position(String lesson, boolean open, long revision) {
        public Position {
            if (lesson.isBlank() || revision < 0) throw new IllegalArgumentException("Invalid position");
        }
    }

    public record Knowledge(UUID player, String dimension, String lesson) {
        public Knowledge {
            Objects.requireNonNull(player);
            if (dimension.isBlank() || lesson.isBlank()) throw new IllegalArgumentException("Invalid lesson");
        }
    }

    public enum Evidence { REMOTE, OBSCURED, MEASURED, MANUAL_TRIAL }

    public SluiceState {
        if (version != 1) throw new IllegalArgumentException("Unsupported sluice state");
        gates = Map.copyOf(gates);
        knowledge = Set.copyOf(knowledge);
    }

    private Position require(Gate gate) {
        Position position = gates.get(gate);
        if (position == null) throw new IllegalArgumentException("Unknown gate");
        return position;
    }

    public boolean knows(UUID player, Gate gate) {
        return knowledge.contains(new Knowledge(player, gate.dimension, require(gate).lesson));
    }

    /** Target position rather than a toggle. Two simultaneous operators cannot double-flip. */
    public SluiceState set(Gate gate, long expectedRevision, boolean open) {
        if (expectedRevision < 0) throw new IllegalArgumentException("Negative revision");
        Position before = require(gate);
        if (before.revision != expectedRevision || before.open == open) return this;
        var changed = new HashMap<>(gates);
        changed.put(gate, new Position(before.lesson, open, Math.incrementExact(before.revision)));
        return new SluiceState(version, changed, knowledge);
    }

    /** A late visitor can measure the current position without resetting the mechanism. */
    public SluiceState observe(UUID player, Gate gate, long observedRevision, Evidence evidence) {
        Objects.requireNonNull(evidence);
        if (observedRevision < 0) throw new IllegalArgumentException("Negative observation");
        Position current = require(gate);
        var key = new Knowledge(player, gate.dimension, current.lesson);
        if (current.revision != observedRevision || knowledge.contains(key)
                || (evidence != Evidence.MEASURED && evidence != Evidence.MANUAL_TRIAL)) return this;
        var changed = new HashSet<>(knowledge);
        changed.add(key);
        return new SluiceState(version, gates, changed);
    }
}
