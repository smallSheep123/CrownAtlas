package cn.crownatlas.combat;

import java.util.Objects;
import java.util.Optional;

/** One attack, one server contact sample. The caller owns motion, resources and settlement. */
public record AttackWindow(long eventId, long start, Profile profile, Result result) {
    public enum Kind { MELEE, BOW }
    public enum Result { PREPARING, INTERRUPTED, EXPIRED, MISS, HIT, BLOCK, PARRY, RELEASE }

    public record Profile(Kind kind, int windup, double reach, double minAim) {
        public Profile {
            Objects.requireNonNull(kind);
            if (windup < 1 || !Double.isFinite(reach) || reach <= 0) {
                throw new IllegalArgumentException("Invalid timing or reach");
            }
            requireCosine(minAim);
        }
    }

    /** Sample readiness at contact. An equipped shield or a recent input alone is insufficient. */
    public record Guard(long raisedAt, double facing, boolean ready) {
        /** For an already confirmed, active guard. */
        public Guard(long raisedAt, double facing) {
            this(raisedAt, facing, true);
        }

        public Guard {
            if (raisedAt < 0) throw new IllegalArgumentException("Negative guard time");
            requireCosine(facing);
        }
    }

    /** Current physical observations. Clear path includes cover and occupants of a firing lane. */
    public record Contact(double distance, double aim, boolean clearPath, Optional<Guard> guard) {
        public Contact {
            if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("Bad range");
            requireCosine(aim);
            Objects.requireNonNull(guard);
        }
    }

    public AttackWindow {
        Objects.requireNonNull(result);
        if (eventId <= 0 || start < 0 || start > Long.MAX_VALUE - profile.windup) {
            throw new IllegalArgumentException("Invalid attack clock or ID");
        }
        if ((result == Result.RELEASE && profile.kind != Kind.BOW)
                || (profile.kind == Kind.BOW && (result == Result.HIT
                || result == Result.BLOCK || result == Result.PARRY))) {
            throw new IllegalArgumentException("Result does not match weapon");
        }
    }

    private static void requireCosine(double value) {
        if (!(value >= -1 && value <= 1)) throw new IllegalArgumentException("Invalid cosine");
    }

    /** Eligibility only. The defender has to observe a continuous, visible preparation first. */
    public boolean mayReact(long now, long visibleSince, int reactionTicks) {
        if (visibleSince < 0 || reactionTicks < 1) throw new IllegalArgumentException("Invalid observation");
        return result == Result.PREPARING && now < start + profile.windup
                && now - Math.max(start, visibleSince) >= reactionTicks && now >= start;
    }

    public AttackWindow interrupt(long id, long now) {
        if (id != eventId || result != Result.PREPARING) return this;
        if (now < start) throw new IllegalArgumentException("Before start");
        return finish(now > start + profile.windup ? Result.EXPIRED : Result.INTERRUPTED);
    }

    public AttackWindow sample(long id, long now, Contact contact) {
        if (id != eventId || result != Result.PREPARING) return this;
        if (now < start) throw new IllegalArgumentException("Before start");
        long due = start + profile.windup;
        if (now < due) return this;
        if (now > due) return finish(Result.EXPIRED);
        if (!contact.clearPath || contact.distance > profile.reach || contact.aim < profile.minAim) {
            return finish(Result.MISS);
        }
        if (profile.kind == Kind.BOW) return finish(Result.RELEASE);
        if (contact.guard.isPresent()) {
            Guard guard = contact.guard.get();
            long held = now - guard.raisedAt;
            if (held < 0) throw new IllegalArgumentException("Future guard");
            if (guard.ready && guard.facing > .48 && held >= 2) {
                return finish(held <= 10 ? Result.PARRY : Result.BLOCK);
            }
        }
        return finish(Result.HIT);
    }

    private AttackWindow finish(Result outcome) {
        return new AttackWindow(eventId, start, profile, outcome);
    }
}
