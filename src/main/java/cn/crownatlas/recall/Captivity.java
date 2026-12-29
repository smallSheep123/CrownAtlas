package cn.crownatlas.recall;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** One character's latest custody in this world. The server owns the clock and all effects. */
public record Captivity(Defeat defeat, long enteredAt, long observedAt, Status status) {
    public static final long LIMIT = 2_400;
    public enum Status { HELD, RELEASED_FREE, TIME_LIMIT }
    public enum Fact { ENABLED, DOWN, CAPTOR_CONFIRMED, RESCUE_AVAILABLE, PROTECTED }

    private static final Set<Fact> ELIGIBLE = Set.of(Fact.ENABLED, Fact.DOWN, Fact.CAPTOR_CONFIRMED);

    /** The life in which the character went down. Never allocate a second defeat on capture. */
    public record Defeat(UUID player, long life) {
        public Defeat {
            Objects.requireNonNull(player);
            if (life < 1) throw new IllegalArgumentException("Invalid life");
        }
    }

    /** observedAt freezes at the effective release tick, including when observation was late. */
    public Captivity {
        Objects.requireNonNull(defeat);
        Objects.requireNonNull(status);
        if (enteredAt < 0 || enteredAt > Long.MAX_VALUE - LIMIT || observedAt < enteredAt) {
            throw new IllegalArgumentException("Invalid custody clock");
        }
        long elapsed = observedAt - enteredAt;
        if (status == Status.TIME_LIMIT ? elapsed != LIMIT : elapsed >= LIMIT) {
            throw new IllegalArgumentException("Unreachable custody status");
        }
    }

    /** Sample after rescue has been evaluated. Keep a released slot to reject old deliveries. */
    public static Optional<Captivity> capture(Optional<Captivity> slot, Defeat defeat, long now,
                                              Set<Fact> facts) {
        Objects.requireNonNull(slot);
        Objects.requireNonNull(defeat);
        if (now < 0) throw new IllegalArgumentException("Negative online time");
        if (!Set.copyOf(facts).equals(ELIGIBLE)) return slot;
        if (slot.isPresent()) {
            Captivity last = slot.get();
            if (!last.defeat.player.equals(defeat.player) || last.status == Status.HELD
                    || defeat.life <= last.defeat.life || now <= last.observedAt) return slot;
        }
        return Optional.of(new Captivity(defeat, now, now, Status.HELD));
    }

    /** Run even without input. The clock counts online server ticks, including incapacity. */
    public Captivity advance(long now, Optional<Defeat> freeRequest) {
        Objects.requireNonNull(freeRequest);
        if (now < observedAt) throw new IllegalArgumentException("Clock went backwards");
        if (status != Status.HELD) return this;
        long deadline = enteredAt + LIMIT;
        if (now >= deadline) return new Captivity(defeat, enteredAt, deadline, Status.TIME_LIMIT);
        if (freeRequest.isPresent() && defeat.equals(freeRequest.get())) {
            return new Captivity(defeat, enteredAt, now, Status.RELEASED_FREE);
        }
        return now == observedAt ? this : new Captivity(defeat, enteredAt, now, Status.HELD);
    }
}
