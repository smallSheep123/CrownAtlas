package cn.crownatlas.combat;

import java.util.Objects;
import java.util.Optional;

/** Per-actor animation arbitration. No damage, collision, movement or automatic attacks. */
public record ActionFlow(long tick, long consumed, long lockedUntil, Optional<Swing> swing, long queued) {
    public enum Driver {
        BASE, BETTER_COMBAT, EPIC_FIGHT;

        public static Driver select(boolean betterCombat, boolean epicFight) {
            if (betterCombat && epicFight) throw new IllegalArgumentException("Two attack drivers");
            return epicFight ? EPIC_FIGHT : betterCombat ? BETTER_COMBAT : BASE;
        }
    }

    public enum Stance { IDLE, WALK, RUN, READY, GUARD, HURT, DISABLED }
    public enum Phase { FREE, WINDUP, ACTIVE, RECOVERY }

    /** Offsets in server ticks. Buffer belongs to the last part of recovery only. */
    public record Timing(int contact, int recovery, int duration, int buffer) {
        public Timing {
            if (contact < 1 || recovery <= contact || duration <= recovery
                    || buffer < 0 || buffer > duration - recovery) {
                throw new IllegalArgumentException("Invalid motion timing");
            }
        }
    }

    /** An equipment revision changes even if the same item is re-equipped. */
    public record Binding(Driver driver, long equipment, Timing timing) {
        public Binding {
            Objects.requireNonNull(driver);
            Objects.requireNonNull(timing);
            if (equipment < 0) throw new IllegalArgumentException("Invalid equipment revision");
        }
    }

    public record Swing(long request, long start, Binding binding) {
        public Swing {
            Objects.requireNonNull(binding);
            if (request < 1 || start < 0) throw new IllegalArgumentException("Invalid motion");
        }

        long end() {
            return Math.addExact(start, binding.timing.duration);
        }
    }

    /** A new start is a single edge. The renderer may keep locomotion under the current pose. */
    public record Transition(ActionFlow after, boolean started) {}

    public ActionFlow {
        Objects.requireNonNull(swing);
        if (tick < -1 || consumed < 0 || lockedUntil < 0 || queued < 0 || queued > consumed) {
            throw new IllegalArgumentException("Invalid motion clock");
        }
        if (swing.isEmpty()) {
            if (queued != 0) throw new IllegalArgumentException("Queue without a motion");
        } else {
            Swing s = swing.get();
            if (s.request > consumed || s.start > tick || tick >= lockedUntil || s.end() != lockedUntil
                    || queued != 0 && (queued <= s.request || lockedUntil - tick > s.binding.timing.buffer)) {
                throw new IllegalArgumentException("Inconsistent motion");
            }
        }
    }

    public static ActionFlow idle() {
        return new ActionFlow(-1, 0, 0, Optional.empty(), 0);
    }

    /** A disconnect, unload or fresh client never inherits an in-flight animation or buffered press. */
    public ActionFlow detach() {
        return new ActionFlow(tick, consumed, lockedUntil, Optional.empty(), 0);
    }

    public Phase phase() {
        if (swing.isEmpty()) return Phase.FREE;
        Swing s = swing.get();
        long elapsed = tick - s.start;
        if (elapsed < s.binding.timing.contact) return Phase.WINDUP;
        return elapsed < s.binding.timing.recovery ? Phase.ACTIVE : Phase.RECOVERY;
    }

    /** Zero means no new request. Only fresh, server-validated press edges enter here. */
    public Transition step(long now, Binding binding, Stance stance, long request) {
        Objects.requireNonNull(binding);
        Objects.requireNonNull(stance);
        if (now < 0 || request < 0) throw new IllegalArgumentException("Invalid sample");
        if (now <= tick) return new Transition(this, false);

        long latest = Math.max(consumed, request);
        boolean fresh = request > consumed;
        boolean cancel = stance == Stance.HURT || stance == Stance.DISABLED
                || swing.isPresent() && (now - 1 != tick || !swing.get().binding.equals(binding));
        if (cancel) {
            return new Transition(new ActionFlow(now, latest, lockedUntil, Optional.empty(), 0), false);
        }
        if (now < lockedUntil) {
            long pending = stance == Stance.GUARD ? 0 : queued;
            if (fresh && stance != Stance.GUARD && swing.isPresent() && pending == 0
                    && lockedUntil - now <= binding.timing.buffer) pending = request;
            return new Transition(new ActionFlow(now, latest, lockedUntil, swing, pending), false);
        }

        long chosen = queued != 0 ? queued : fresh ? request : 0;
        if (chosen == 0 || stance == Stance.GUARD) {
            return new Transition(new ActionFlow(now, latest, lockedUntil, Optional.empty(), 0), false);
        }
        Swing next = new Swing(chosen, now, binding);
        return new Transition(new ActionFlow(now, latest, next.end(), Optional.of(next), 0), true);
    }
}
