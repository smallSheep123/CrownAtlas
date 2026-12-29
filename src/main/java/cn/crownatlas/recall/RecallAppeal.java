package cn.crownatlas.recall;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Per-world, per-order appeal. The server verifies the original finding and each event. */
public record RecallAppeal(int version, Charge charge, long application, Phase phase) {
    public record Charge(UUID player, String legion, long orderId) {
        public Charge {
            Objects.requireNonNull(player);
            if (legion.isBlank() || orderId <= 0) throw new IllegalArgumentException("Invalid charge");
        }
    }

    public enum Phase { RECORDED, PENDING, DENIED, CLEARED }
    public enum Verdict { DENY, CLEAR }

    public RecallAppeal {
        Objects.requireNonNull(charge);
        Objects.requireNonNull(phase);
        if (version != 1 || application < 0 || (application == 0) != (phase == Phase.RECORDED)) {
            throw new IllegalArgumentException("Invalid appeal snapshot");
        }
    }

    /** Replaying the initial finding must never reopen a cleared charge or erase an application. */
    public static Optional<RecallAppeal> register(Charge key, boolean confirmedDesertion,
                                                  Optional<RecallAppeal> stored) {
        Objects.requireNonNull(key);
        if (stored.isPresent() && !stored.get().charge.equals(key)) {
            throw new IllegalArgumentException("Wrong charge slot");
        }
        if (stored.isPresent() || !confirmedDesertion) return stored;
        return Optional.of(new RecallAppeal(1, key, 0, Phase.RECORDED));
    }

    /** IDs are assigned by the server to eligible voluntary applications, in increasing order. */
    public RecallAppeal submit(Charge key, long id) {
        if (id <= 0) throw new IllegalArgumentException("Invalid application");
        if (!charge.equals(Objects.requireNonNull(key)) || id <= application
                || phase == Phase.PENDING || phase == Phase.CLEARED) return this;
        return new RecallAppeal(version, charge, id, Phase.PENDING);
    }

    /** Only a new transition can propose a correction. Persist it with the liability change. */
    public Optional<RecallAppeal> decide(Charge key, long id, Verdict verdict) {
        Objects.requireNonNull(verdict);
        if (id <= 0) throw new IllegalArgumentException("Invalid application");
        if (!charge.equals(Objects.requireNonNull(key)) || phase != Phase.PENDING
                || application != id) return Optional.empty();
        return Optional.of(new RecallAppeal(version, charge, id,
                verdict == Verdict.CLEAR ? Phase.CLEARED : Phase.DENIED));
    }

    public boolean liable() {
        return phase != Phase.CLEARED;
    }
}
