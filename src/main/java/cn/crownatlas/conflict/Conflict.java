package cn.crownatlas.conflict;

import java.util.Objects;
import java.util.Optional;

/** Immutable, local history of one objective. The caller owns time, authority and all writes. */
public record Conflict(Key key, Phase phase, long version, long lastEvent, long tick,
                       long restTicks, long truceUntil, long leftStock, long rightStock) {
    public enum Phase { PEACE, STANDOFF, WAR, TRUCE }

    public record Key(String world, String dispute, String left, String right, String objective) {
        public Key {
            if (world.isBlank() || dispute.isBlank() || left.isBlank() || right.isBlank()
                    || left.equals(right) || objective.isBlank()) {
                throw new IllegalArgumentException("Invalid conflict identity");
            }
        }
    }

    public sealed interface Action permits Signal, Agreement, Declare, Clash {}
    public enum Signal implements Action { DISPUTE, LEFT_ROUTE_CUT, RIGHT_ROUTE_CUT, REST_FINISHED }
    public record Agreement(boolean leftAccepts, boolean rightAccepts) implements Action {}
    public record Declare(boolean leftAuthorized, boolean rightAuthorized, boolean objectiveLive) implements Action {}
    public record Clash(long leftUsed, long rightUsed, boolean objectiveMet) implements Action {
        public Clash {
            if (leftUsed < 0 || rightUsed < 0) throw new IllegalArgumentException("Negative consumption");
        }
    }

    /** An authoritative event valid for delivery in [tick, expires), on the server's running clock. */
    public record Event(Key key, long id, long expectedVersion, long tick, long expires, Action action) {
        public Event {
            Objects.requireNonNull(key);
            Objects.requireNonNull(action);
            if (id <= 0 || expectedVersion < 0 || tick < 0 || expires <= tick) {
                throw new IllegalArgumentException("Invalid event");
            }
        }
    }

    public record Proposal(Event event, Conflict before, Conflict after,
                           long leftDelta, long rightDelta, boolean revokeOutstanding) {
        /** Pure validation against an independently supplied event and current state. Never commits. */
        public boolean matches(Conflict current, Event confirmed, long now) {
            return current.equals(before) && confirmed.equals(event)
                    && current.propose(confirmed, now).filter(this::equals).isPresent();
        }
    }

    public Conflict {
        Objects.requireNonNull(key);
        Objects.requireNonNull(phase);
        if (version < 0 || lastEvent < version || tick < 0 || restTicks <= 0 || leftStock < 0 || rightStock < 0
                || (version == 0 ? lastEvent != 0 : tick == Long.MAX_VALUE)
                || !reachable(phase, version, tick, restTicks, leftStock, rightStock)
                || (phase == Phase.TRUCE ? truceUntil <= tick || truceUntil == Long.MAX_VALUE
                        || truceUntil - tick != restTicks : truceUntil != 0)) {
            throw new IllegalArgumentException("Invalid conflict snapshot");
        }
    }

    /** Peaceful settlements take two changes. Only a paid, continuing clash changes that parity. */
    private static boolean reachable(Phase phase, long version, long tick, long rest, long left, long right) {
        boolean even = (version & 1) == 0;
        // This experiment has no resupply. Two full long counters cannot follow a paid clash.
        boolean couldHaveSpent = left < Long.MAX_VALUE || right < Long.MAX_VALUE;
        boolean couldHaveRested = tick >= rest && couldHaveSpent;
        return switch (phase) {
            case PEACE -> even || version >= 5 && couldHaveRested;
            case STANDOFF -> !even || version >= 6 && couldHaveRested;
            case WAR -> version >= 2 && left > 0 && right > 0 && (even || couldHaveSpent);
            case TRUCE -> version >= 3 && (!even || couldHaveSpent);
        };
    }

    public static Conflict peace(Key key, long tick, long restTicks, long left, long right) {
        return new Conflict(key, Phase.PEACE, 0, 0, tick, restTicks, 0, left, right);
    }

    /** Each proposal advances exactly one version. No replacement for an expired event is inferred. */
    public Optional<Proposal> propose(Event event, long now) {
        if (now < 0) throw new IllegalArgumentException("Negative clock");
        if (!key.equals(event.key) || event.expectedVersion != version || event.id <= lastEvent
                || event.tick < tick || now < event.tick || now >= event.expires) {
            return Optional.empty();
        }

        Action action = event.action;
        Phase next;
        long left = leftStock;
        long right = rightStock;
        if (phase == Phase.PEACE && action == Signal.DISPUTE) {
            next = Phase.STANDOFF;
        } else if (phase == Phase.STANDOFF && action instanceof Declare d
                && d.leftAuthorized && d.rightAuthorized && d.objectiveLive && left > 0 && right > 0) {
            next = Phase.WAR;
        } else if ((phase == Phase.STANDOFF || phase == Phase.WAR)
                && action instanceof Agreement a && a.leftAccepts && a.rightAccepts) {
            next = phase == Phase.STANDOFF ? Phase.PEACE : Phase.TRUCE;
        } else if (phase == Phase.WAR && action instanceof Clash c) {
            if (c.leftUsed > left || c.rightUsed > right
                    || c.leftUsed == 0 && c.rightUsed == 0 && !c.objectiveMet) {
                return Optional.empty();
            }
            left -= c.leftUsed;
            right -= c.rightUsed;
            next = c.objectiveMet || left == 0 || right == 0 ? Phase.TRUCE : Phase.WAR;
        } else if (phase == Phase.WAR && (action == Signal.LEFT_ROUTE_CUT || action == Signal.RIGHT_ROUTE_CUT)) {
            next = Phase.TRUCE;
        } else if (phase == Phase.TRUCE && action == Signal.REST_FINISHED && event.tick >= truceUntil) {
            next = Phase.PEACE;
        } else {
            return Optional.empty();
        }

        boolean truce = next == Phase.TRUCE;
        if (truce && event.tick >= Long.MAX_VALUE - restTicks) return Optional.empty();
        long until = truce ? event.tick + restTicks : 0;
        var after = new Conflict(key, next, version + 1, event.id, event.tick, restTicks, until, left, right);
        return Optional.of(new Proposal(event, this, after, left - leftStock, right - rightStock, truce));
    }
}
