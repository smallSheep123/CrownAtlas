package cn.crownatlas.recall;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Immutable state for one character. Inputs are ordered, verified server observations. */
public record RecallOrder(int version, long id, String legion, String rally, long budget,
                          long used, long runtime, long sequence, Set<Condition> conditions,
                          Outcome outcome) {
    public enum Kind { WARNING, ROUTINE, MAJOR }
    public enum Condition { OFFLINE, CAPTIVE, INCAPACITATED, EXEMPT, ABOARD, STRANDED }
    public enum Outcome { ACTIVE, REPORTED, CANCELLED, EXCUSED, DESERTED }

    public RecallOrder {
        if (version != 1 || id <= 0 || legion.isBlank() || rally.isBlank() || budget <= 0
                || used < 0 || used > budget || runtime < used || sequence < 0) {
            throw new IllegalArgumentException("Invalid recall state");
        }
        conditions = Set.copyOf(conditions);
        Objects.requireNonNull(outcome);
        if (outcome == Outcome.DESERTED && used != budget) {
            throw new IllegalArgumentException("Unspent budget");
        }
    }

    /** IDs increase per character. A terminal order retains the last ID across reloads. */
    public static Optional<RecallOrder> deliver(Optional<RecallOrder> slot, long id, Kind kind,
            String issuer, Optional<String> membership, String rally, boolean reachable,
            boolean rested, long runtime, long budget, Set<Condition> conditions) {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(membership);
        if (slot.isPresent()) {
            RecallOrder previous = slot.get();
            if (id <= previous.id || previous.outcome == Outcome.ACTIVE
                    || previous.outcome == Outcome.DESERTED) return slot;
            if (runtime < previous.runtime) throw new IllegalArgumentException("Clock reversed");
        }
        if (kind != Kind.MAJOR || !membership.equals(Optional.of(issuer)) || !reachable
                || !rested || !conditions.isEmpty()) return slot;
        return Optional.of(new RecallOrder(1, id, issuer, rally, budget, 0, runtime, 0,
                Set.of(), Outcome.ACTIVE));
    }

    public sealed interface Directive permits Action, Report, Reroute {}
    public enum Action implements Directive { UPDATE, CANCEL, EXCUSE }
    public record Report(String at) implements Directive {
        public Report {
            if (at.isBlank()) throw new IllegalArgumentException("Missing rally");
        }
    }

    public enum Cause { REASSIGNED, FORCED_MOVE, BLOCKED, VOLUNTARY, SELF_BLOCKED }
    /** Remaining legal travel ticks just before and after the same confirmed event. */
    public record Reroute(String target, Cause cause, long before, long after) implements Directive {
        public Reroute {
            Objects.requireNonNull(cause);
            if (target.isBlank() || before < 0 || after < 0) {
                throw new IllegalArgumentException("Invalid route");
            }
        }
    }

    public long remaining() {
        return budget - used;
    }

    /** Charge [runtime, now) under the previous conditions, then apply the new observation. */
    public RecallOrder advance(long orderId, long nextSequence, long now,
                               Set<Condition> next, Directive directive) {
        if (orderId != id || outcome != Outcome.ACTIVE || nextSequence <= sequence) return this;
        if (nextSequence - sequence != 1 || now < runtime) {
            throw new IllegalArgumentException("Missing event or reversed runtime");
        }
        Objects.requireNonNull(directive);
        next = Set.copyOf(next);
        // Voluntary travel aboard counts. STRANDED starts only after the promised arrival.
        boolean running = conditions.isEmpty() || conditions.equals(Set.of(Condition.ABOARD));
        long elapsed = running ? now - runtime : 0;
        long spent = used + Math.min(remaining(), elapsed);
        long allowance = budget;
        String target = rally;
        Outcome result = Outcome.ACTIVE;

        if (elapsed > remaining()) {
            result = Outcome.DESERTED;
        } else if (directive == Action.CANCEL) {
            result = Outcome.CANCELLED;
        } else if (directive == Action.EXCUSE) {
            result = Outcome.EXCUSED;
        } else if (directive instanceof Report report && report.at.equals(rally) && next.isEmpty()) {
            result = Outcome.REPORTED;
        } else if (directive instanceof Reroute route
                && route.cause != Cause.VOLUNTARY && route.cause != Cause.SELF_BLOCKED) {
            if (route.cause != Cause.REASSIGNED && !route.target.equals(rally)) {
                throw new IllegalArgumentException("Only reassignment changes the rally");
            }
            target = route.target;
            allowance = Math.addExact(budget, Math.max(0, route.after - route.before));
        }
        return new RecallOrder(1, id, legion, target, allowance, spent, now, nextSequence, next, result);
    }
}
