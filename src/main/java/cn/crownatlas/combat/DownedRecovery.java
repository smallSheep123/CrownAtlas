package cn.crownatlas.combat;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** One player's P1/P2a state. The server owns the world, safe sites and all effects. */
public record DownedRecovery(Frame frame, Phase phase, long protectedUntil) {
    /** Online server ticks are cumulative across sessions, independent of time of day. */
    public record Frame(UUID player, long life, long tick) {
        public Frame {
            Objects.requireNonNull(player);
            if (life < 1 || tick < 0) throw new IllegalArgumentException("Invalid life or clock");
        }
    }

    /** The two successful exits remain distinct only during protection. */
    public enum Phase { ACTIVE, DOWN, RESCUED, ESCAPED }
    public enum Ready { PURSUIT_CLEARED, VALID_RESCUE, SAFE_EXIT }

    public DownedRecovery {
        Objects.requireNonNull(frame);
        Objects.requireNonNull(phase);
        boolean protectedNow = phase == Phase.RESCUED || phase == Phase.ESCAPED;
        if (protectedNow ? frame.life == 1 || protectedUntil <= frame.tick : protectedUntil != 0) {
            throw new IllegalArgumentException("Inconsistent recovery snapshot");
        }
    }

    public static DownedRecovery active(Frame frame) {
        return new DownedRecovery(frame, Phase.ACTIVE, 0);
    }

    /** Blocks incoming damage, attacking, claiming rewards and crossing defensive lines.
     * Only DOWN also disables ordinary movement and pauses recall for incapacity. */
    public boolean restricted() {
        return phase != Phase.ACTIVE;
    }

    /** Advance before sampling events. The first unrestricted tick is protectedUntil. */
    public DownedRecovery advance(long tick) {
        if (tick < frame.tick) throw new IllegalArgumentException("Clock went backwards");
        if (tick == frame.tick) return this;
        Frame next = new Frame(frame.player, frame.life, tick);
        if (protectedUntil != 0 && tick >= protectedUntil) return active(next);
        return new DownedRecovery(next, phase, protectedUntil);
    }

    /** Only the ACTIVE to DOWN edge proposes a defeat for (player, life). */
    public DownedRecovery lethal(Frame hit) {
        if (!frame.equals(Objects.requireNonNull(hit)) || restricted()) return this;
        return new DownedRecovery(frame, Phase.DOWN, 0);
    }

    /** Use one authoritative sample. A valid rescue takes priority over a safe exit. */
    public DownedRecovery recover(Frame sample, Set<Ready> ready, long nextLife, long protectionTicks) {
        if (!frame.equals(Objects.requireNonNull(sample)) || phase != Phase.DOWN) return this;
        Set<Ready> facts = Set.copyOf(ready);
        if (!facts.contains(Ready.PURSUIT_CLEARED)) return this;
        Phase exit;
        if (facts.contains(Ready.VALID_RESCUE)) exit = Phase.RESCUED;
        else if (facts.contains(Ready.SAFE_EXIT)) exit = Phase.ESCAPED;
        else return this;
        if (nextLife <= frame.life || protectionTicks <= 0) {
            throw new IllegalArgumentException("Expected a new life and positive protection");
        }
        return new DownedRecovery(new Frame(frame.player, nextLife, frame.tick), exit,
                Math.addExact(frame.tick, protectionTicks));
    }
}
