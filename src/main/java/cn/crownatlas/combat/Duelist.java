package cn.crownatlas.combat;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** One defender, one server observation per tick. Never moves, hits or consumes stamina. */
public record Duelist(long tick, Optional<Memory> memory, long readyAt) {
    public enum Pose { OPEN, WINDUP, GUARD, RECOVERY }
    public enum Way { FORWARD, LEFT, RIGHT, BACK }
    public enum Intent { WAIT, DISENGAGE, FACE, CLOSE, LEFT, RIGHT, RETREAT, GUARD, ATTACK, COUNTER }

    public record Tactics(int reaction, int commitment, int strikeCost, int guardCost,
                          double reach, double pursuit) {
        public Tactics {
            if (reaction < 1 || commitment < 1 || guardCost < 1 || strikeCost < guardCost
                    || !Double.isFinite(reach) || !Double.isFinite(pursuit) || reach <= 0 || pursuit < reach) {
                throw new IllegalArgumentException("Invalid tactics");
            }
        }
    }

    /** motion changes when a new visible action starts, even if the pose looks the same. */
    public record Cue(UUID opponent, Pose pose, long motion) {
        public Cue {
            Objects.requireNonNull(opponent);
            Objects.requireNonNull(pose);
            if (motion < 0) throw new IllegalArgumentException("Invalid motion");
        }
    }

    private static final long NONE = -1;

    /** Only a front-facing observation can contribute to a later response to a specific move. */
    public record Memory(Cue cue, long since, long visibleSince, long uncertainSince, boolean facing) {
        public Memory {
            Objects.requireNonNull(cue);
            if (visibleSince < 0 || since < visibleSince
                    || (uncertainSince != NONE && (!facing || uncertainSince < visibleSince))) {
                throw new IllegalArgumentException("Invalid observation times");
            }
        }

        private boolean validAt(long tick, long readyAt) {
            return since <= tick && (uncertainSince == NONE || readyAt <= uncertainSince && uncertainSince <= tick);
        }

        /** Short forms describe a confirmed front-facing observation. */
        public Memory(Cue cue, long since, long visibleSince, long uncertainSince) {
            this(cue, since, visibleSince, uncertainSince, true);
        }

        public Memory(Cue cue, long since) {
            this(cue, since, since, NONE);
        }
    }

    /** Only visible hostiles inside the patrol boundary qualify. Ways must be safe and unoccupied. */
    public record Sight(Cue cue, double distance, boolean facing, Set<Way> ways) {
        public Sight {
            Objects.requireNonNull(cue);
            if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("Bad distance");
            ways = Set.copyOf(ways);
        }
    }

    public record Decision(Duelist after, Intent intent) {}

    public Duelist {
        Objects.requireNonNull(memory);
        if (tick < -1 || readyAt < 0 || memory.isPresent() && !memory.get().validAt(tick, readyAt)) {
            throw new IllegalArgumentException("Inconsistent observation");
        }
    }

    public static Duelist idle() {
        return new Duelist(-1, Optional.empty(), 0);
    }

    public Decision observe(long now, Tactics tactics, int stamina, boolean busy, Optional<Sight> visible) {
        Objects.requireNonNull(tactics);
        Objects.requireNonNull(visible);
        if (now < 0 || stamina < 0) throw new IllegalArgumentException("Invalid observation");
        if (now <= tick) return new Decision(this, Intent.WAIT);
        if (visible.isEmpty() || visible.get().distance > tactics.pursuit) {
            return new Decision(new Duelist(now, Optional.empty(), readyAt),
                    memory.isPresent() ? Intent.DISENGAGE : Intent.WAIT);
        }

        Sight opponent = visible.get();
        // Tracking a person, recognizing a move and waiting for an opening use different clocks.
        Memory prior = memory.filter(m -> now - 1 == tick && m.cue.opponent.equals(opponent.cue.opponent))
                .orElse(null);
        long visibleSince = prior == null ? now : prior.visibleSince;
        boolean sameMove = prior != null && prior.facing && opponent.facing && prior.cue.equals(opponent.cue);
        long since = sameMove ? prior.since : now;
        // Following and turning need only a visible opponent. Reading a move needs an uninterrupted view in front.
        boolean tracking = opponent.distance > tactics.reach || !opponent.facing;
        boolean ready = !busy && now >= readyAt;
        long uncertainSince = NONE;
        Intent intent = Intent.WAIT;
        if (ready && now - (tracking ? visibleSince : since) >= tactics.reaction) {
            intent = choose(opponent, tactics, stamina);
        } else if (ready && !tracking && stamina >= tactics.strikeCost) {
            // Repeated feints may delay a reaction, but cannot suppress an ordinary swing forever.
            uncertainSince = prior == null || prior.uncertainSince == NONE ? now : prior.uncertainSince;
            if (now - uncertainSince >= Math.max(tactics.commitment, tactics.reaction)) {
                intent = Intent.ATTACK;
                uncertainSince = NONE;
            }
        }
        Memory seen = new Memory(opponent.cue, since, visibleSince, uncertainSince, opponent.facing);
        long next = switch (intent) {
            case ATTACK, COUNTER -> Math.addExact(now, tactics.commitment);
            default -> readyAt;
        };
        return new Decision(new Duelist(now, Optional.of(seen), next), intent);
    }

    private static Intent choose(Sight enemy, Tactics tactics, int stamina) {
        var paths = enemy.ways;
        Intent rest = paths.contains(Way.BACK) ? Intent.RETREAT : Intent.WAIT;
        if (stamina < tactics.guardCost) return rest;
        if (!enemy.facing) return Intent.FACE;
        if (enemy.distance > tactics.reach) {
            if (stamina < tactics.strikeCost) return rest;
            return paths.contains(Way.FORWARD) ? Intent.CLOSE : Intent.WAIT;
        }
        if (enemy.cue.pose != Pose.WINDUP && stamina < tactics.strikeCost) return rest;
        return switch (enemy.cue.pose) {
            case GUARD -> {
                if (paths.contains(Way.LEFT)) yield Intent.LEFT;
                if (paths.contains(Way.RIGHT)) yield Intent.RIGHT;
                yield Intent.WAIT;
            }
            case RECOVERY -> Intent.COUNTER;
            case OPEN -> Intent.ATTACK;
            case WINDUP -> Intent.GUARD;
        };
    }
}
