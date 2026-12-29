package cn.crownatlas.combat;

import java.util.Set;
import java.util.UUID;

import static cn.crownatlas.combat.DownedRecovery.*;
import static cn.crownatlas.combat.DownedRecovery.Phase.*;
import static cn.crownatlas.combat.DownedRecovery.Ready.*;

public final class DownedRecoveryCheck {
    private static final UUID PLAYER = new UUID(2, 3);
    private static final Frame HIT = new Frame(PLAYER, 7, 100);
    private static final Set<Ready> SAFE = Set.of(PURSUIT_CLEARED, SAFE_EXIT);
    private static final Set<Ready> BOTH = Set.of(PURSUIT_CLEARED, VALID_RESCUE, SAFE_EXIT);

    public static void main(String[] args) {
        exits();
        replay();
        protection();
        badInputs();
        System.out.println("DownedRecoveryCheck OK 8 exit cases, 128 durations, stale frames and reload");
    }

    private static void exits() {
        // Drowning or falling still needs a verified rescue or a safe footfall.
        checkExit(Set.of(), DOWN);
        checkExit(Set.of(VALID_RESCUE), DOWN);
        checkExit(Set.of(SAFE_EXIT), DOWN);
        checkExit(Set.of(VALID_RESCUE, SAFE_EXIT), DOWN);
        checkExit(Set.of(PURSUIT_CLEARED), DOWN);
        checkExit(Set.of(PURSUIT_CLEARED, VALID_RESCUE), RESCUED);
        checkExit(SAFE, ESCAPED);
        checkExit(BOTH, RESCUED);
    }

    private static void checkExit(Set<Ready> facts, Phase expected) {
        DownedRecovery initial = active(HIT);
        check(!initial.restricted() && initial.recover(HIT, facts, 8, 5).equals(initial));
        DownedRecovery down = reload(initial.lethal(HIT));
        check(down.phase() == DOWN && down.restricted() && down.protectedUntil() == 0);
        check(down.lethal(HIT).equals(down));
        DownedRecovery result = reload(down.recover(HIT, facts, 8, 5));
        check(result.phase() == expected && result.restricted());
        if (expected == DOWN) {
            check(result.equals(down) && result.advance(140).phase() == DOWN);
        } else {
            check(result.frame().equals(new Frame(PLAYER, 8, 100)));
            check(result.protectedUntil() == 105);
            check(result.recover(HIT, BOTH, 9, 100).equals(result));
            check(result.recover(result.frame(), SAFE, 9, 100).equals(result));
            check(result.advance(104).restricted() && !result.advance(105).restricted());
        }
    }

    private static void replay() {
        DownedRecovery initial = active(HIT);
        DownedRecovery down = initial.lethal(HIT);
        for (Frame stale : new Frame[] {new Frame(new UUID(2, 4), 7, 100),
                new Frame(PLAYER, 6, 100), new Frame(PLAYER, 8, 100),
                new Frame(PLAYER, 7, 99), new Frame(PLAYER, 7, 101)}) {
            check(initial.lethal(stale).equals(initial));
            check(down.recover(stale, BOTH, 8, 5).equals(down));
        }
        // Pursuit still active. Reconnect, then verify the new facts together.
        down = reload(down.recover(HIT, Set.of(VALID_RESCUE, SAFE_EXIT), 8, 5)).advance(140);
        check(down.recover(HIT, BOTH, 8, 5).equals(down));
        DownedRecovery protectedPlayer = down.recover(down.frame(), SAFE, 12, 5);
        check(protectedPlayer.phase() == ESCAPED && protectedPlayer.protectedUntil() == 145);
        DownedRecovery next = reload(protectedPlayer.advance(144)).advance(145);
        check(next.phase() == ACTIVE && next.protectedUntil() == 0);
        check(next.lethal(HIT).equals(next));
        check(next.lethal(new Frame(PLAYER, 7, 145)).equals(next));
        check(next.lethal(new Frame(PLAYER, 12, 144)).equals(next));
        DownedRecovery second = next.lethal(next.frame());
        check(second.phase() == DOWN && second.frame().life() == 12);
        check(second.recover(down.frame(), BOTH, 13, 5).equals(second));
    }

    private static void protection() {
        for (int length = 1; length <= 128; length++) {
            DownedRecovery guard = active(HIT).lethal(HIT).recover(HIT, BOTH, 8, length);
            DownedRecovery current = guard;
            for (int elapsed = 0; elapsed < length; elapsed++) {
                current = reload(current.advance(100 + elapsed));
                check(current.equals(guard.advance(100 + elapsed)));
                check(current.restricted() && current.phase() == RESCUED);
                check(current.lethal(current.frame()).equals(current));
                check(current.recover(HIT, BOTH, 9, length).equals(current));
                check(current.advance(current.frame().tick()).equals(current));
            }
            DownedRecovery free = current.advance(100 + length);
            check(!free.restricted() && free.phase() == ACTIVE && free.protectedUntil() == 0);
            check(free.lethal(free.frame()).phase() == DOWN);
            check(free.advance(500).equals(guard.advance(500)));
        }
        Frame end = new Frame(PLAYER, 1, Long.MAX_VALUE - 1);
        DownedRecovery down = active(end).lethal(end);
        check(!down.recover(end, SAFE, 2, 1).advance(Long.MAX_VALUE).restricted());
        expect(ArithmeticException.class, () -> down.recover(end, BOTH, 2, 2));
    }

    private static void badInputs() {
        DownedRecovery down = active(HIT).lethal(HIT);
        expect(NullPointerException.class, () -> new Frame(null, 1, 0));
        expect(NullPointerException.class, () -> new DownedRecovery(null, ACTIVE, 0));
        expect(NullPointerException.class, () -> new DownedRecovery(HIT, null, 0));
        expect(NullPointerException.class, () -> down.recover(HIT, null, 9, 1));
        expect(IllegalArgumentException.class, () -> new Frame(PLAYER, 0, 0));
        expect(IllegalArgumentException.class, () -> new Frame(PLAYER, 1, -1));
        expect(IllegalArgumentException.class, () -> new DownedRecovery(HIT, ACTIVE, 101));
        expect(IllegalArgumentException.class, () -> new DownedRecovery(HIT, DOWN, -1));
        expect(IllegalArgumentException.class, () -> new DownedRecovery(HIT, RESCUED, 100));
        expect(IllegalArgumentException.class, () -> new DownedRecovery(HIT, ESCAPED, 99));
        expect(IllegalArgumentException.class, () ->
                new DownedRecovery(new Frame(PLAYER, 1, 0), RESCUED, 1));
        expect(IllegalArgumentException.class, () -> down.advance(99));
        expect(IllegalArgumentException.class, () -> down.recover(HIT, BOTH, 6, 1));
        expect(IllegalArgumentException.class, () -> down.recover(HIT, SAFE, 7, 1));
        expect(IllegalArgumentException.class, () -> down.recover(HIT, SAFE, 8, 0));
        expect(IllegalArgumentException.class, () -> down.recover(HIT, BOTH, 8, -1));
    }

    private static DownedRecovery reload(DownedRecovery s) {
        Frame f = s.frame();
        return new DownedRecovery(new Frame(f.player(), f.life(), f.tick()), s.phase(), s.protectedUntil());
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void expect(Class<? extends RuntimeException> kind, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException failure) {
            if (kind.isInstance(failure)) return;
            throw failure;
        }
        throw new AssertionError("Expected " + kind);
    }
}
