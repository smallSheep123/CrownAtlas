package cn.crownatlas.combat;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** One ordinary single-arrow action. The server owns spawning, inventory and all settlement. */
public record ArrowHandoff(Shot shot, long due, Equipment expected, State state, Optional<UUID> arrow) {
    public enum State { ARMED, PENDING, FIRED, CANCELLED, FAILED }
    public enum Evidence { UNKNOWN, COMMITTED, NOT_COMMITTED }

    public record Shot(UUID shooter, long life, long action, String source) {
        public Shot {
            Objects.requireNonNull(shooter);
            if (life < 1 || action < 1 || source.isBlank()) {
                throw new IllegalArgumentException("Invalid shot identity");
            }
        }
    }

    /** Revisions change even if the same bow or stack is later put back. */
    public record Equipment(long weapon, long ammunition) {
        public Equipment {
            if (weapon < 0 || ammunition < 0) throw new IllegalArgumentException("Invalid equipment revision");
        }
    }

    /** cleared includes current eligibility, resources and an unobstructed lane. */
    public record Release(Shot shot, Equipment current, UUID candidate, boolean cleared) {
        public Release {
            Objects.requireNonNull(shot);
            Objects.requireNonNull(current);
            Objects.requireNonNull(candidate);
            if (candidate.equals(shot.shooter)) throw new IllegalArgumentException("Shooter cannot be the arrow");
        }
    }

    /** Only the caller that atomically installs after may act on submit. */
    public record Decision(ArrowHandoff after, boolean submit) {}

    public ArrowHandoff {
        Objects.requireNonNull(shot);
        Objects.requireNonNull(expected);
        Objects.requireNonNull(state);
        boolean identified = state == State.PENDING || state == State.FIRED || state == State.FAILED;
        if (due < 0 || arrow.isPresent() != identified || arrow.filter(shot.shooter::equals).isPresent()) {
            throw new IllegalArgumentException("Inconsistent arrow handoff");
        }
    }

    public static ArrowHandoff arm(Shot shot, long due, Equipment equipment) {
        return new ArrowHandoff(shot, due, equipment, State.ARMED, Optional.empty());
    }

    /** Cancel on interruption or detach before release. Never abandon an outstanding submission. */
    public ArrowHandoff cancel(Shot original) {
        if (state != State.ARMED || !shot.equals(original)) return this;
        return new ArrowHandoff(shot, due, expected, State.CANCELLED, Optional.empty());
    }

    public Decision propose(long now, Release release) {
        Objects.requireNonNull(release);
        if (now < 0) throw new IllegalArgumentException("Invalid release tick");
        if (state != State.ARMED || !shot.equals(release.shot) || now < due) {
            return new Decision(this, false);
        }
        if (now != due || !release.cleared || !expected.equals(release.current)) {
            return new Decision(cancel(shot), false);
        }
        return new Decision(new ArrowHandoff(shot, due, expected, State.PENDING,
                Optional.of(release.candidate)), true);
    }

    /** Absence from a loaded chunk is not proof of failure. Use the original server receipt. */
    public ArrowHandoff confirm(long now, Shot original, UUID projectile, Evidence evidence) {
        Objects.requireNonNull(evidence);
        if (now < 0) throw new IllegalArgumentException("Invalid confirmation tick");
        if (state != State.PENDING || now < due || !shot.equals(original)
                || !arrow.orElseThrow().equals(projectile) || evidence == Evidence.UNKNOWN) {
            return this;
        }
        State result = evidence == Evidence.COMMITTED ? State.FIRED : State.FAILED;
        return new ArrowHandoff(shot, due, expected, result, arrow);
    }

    /** Identity for the contact handler only. A match does not imply a hit. */
    public boolean owns(Shot original, UUID projectile) {
        return state == State.FIRED && shot.equals(original) && arrow.orElseThrow().equals(projectile);
    }
}
