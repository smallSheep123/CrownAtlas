package cn.crownatlas.combat;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import cn.crownatlas.combat.Duelist.*;
import static cn.crownatlas.combat.Duelist.Intent.*;

public final class DuelistCheck {
    private static final UUID TARGET = new UUID(100, 1);
    private static final Tactics SOLDIER = new Tactics(6, 16, 20, 8, 2.6, 12);
    private static final Tactics OFFICER = new Tactics(3, 16, 20, 8, 2.6, 12);

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void invalid(Runnable test) {
        try {
            test.run();
            throw new AssertionError("Accepted invalid input");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    private static Sight view(Pose pose, double range, Way... ways) {
        return new Sight(new Cue(TARGET, pose, 1), range, true, Set.of(ways));
    }

    private static Decision step(Duelist ai, long now, Sight sight) {
        return ai.observe(now, SOLDIER, 20, false, Optional.ofNullable(sight));
    }

    private static Intent decide(Tactics rules, Sight sight, int stamina, int duration) {
        Duelist ai = Duelist.idle();
        for (int i = 0; i < duration; i++) {
            Decision action = ai.observe(i, rules, stamina, false, Optional.of(sight));
            if (action.intent() != WAIT) return action.intent();
            ai = action.after();
        }
        return WAIT;
    }

    public static void main(String[] args) {
        Sight attack = view(Pose.WINDUP, 2, Way.BACK);
        Sight opening = view(Pose.RECOVERY, 2);
        Sight free = view(Pose.OPEN, 2.6);
        check(decide(SOLDIER, attack, 8, 6) == WAIT);
        check(decide(SOLDIER, attack, 8, 7) == GUARD);
        check(decide(SOLDIER, attack, 7, 7) == RETREAT);
        check(decide(SOLDIER, free, 19, 7) == WAIT);
        check(decide(SOLDIER, free, 20, 7) == ATTACK);
        check(decide(SOLDIER, view(Pose.OPEN, Math.nextUp(2.6), Way.FORWARD), 20, 7) == CLOSE);
        check(decide(SOLDIER, view(Pose.OPEN, 12, Way.FORWARD), 20, 7) == CLOSE);
        check(decide(SOLDIER, view(Pose.OPEN, Math.nextUp(12.0), Way.FORWARD), 20, 7) == WAIT);
        check(decide(SOLDIER, view(Pose.OPEN, 3), 20, 7) == WAIT);
        check(decide(SOLDIER, view(Pose.WINDUP, 9, Way.FORWARD), 20, 7) == CLOSE);
        check(decide(SOLDIER, view(Pose.WINDUP, 9, Way.BACK), 8, 7) == RETREAT);
        check(decide(SOLDIER, view(Pose.GUARD, 2, Way.LEFT), 20, 7) == LEFT);
        check(decide(SOLDIER, view(Pose.GUARD, 2, Way.RIGHT), 20, 7) == RIGHT);
        check(decide(SOLDIER, view(Pose.GUARD, 2), 20, 7) == WAIT);
        check(decide(OFFICER, new Sight(free.cue(), 2, false, Set.of()), 20, 7) == FACE);
        check(decide(OFFICER, opening, 20, 3) == WAIT);
        check(decide(OFFICER, opening, 20, 4) == COUNTER);
        check(decide(SOLDIER, opening, 20, 4) == WAIT);
        check(decide(SOLDIER, opening, 20, 7) == COUNTER);

        Duelist ai = Duelist.idle();
        for (int t = 0; t < 6; t++) ai = step(ai, t, free).after();
        check(step(ai, 6, attack).intent() == WAIT);
        check(step(ai, 7, free).intent() == WAIT);
        check(step(ai, 6, new Sight(new Cue(TARGET, Pose.OPEN, 2), 2, true, Set.of())).intent() == WAIT);
        check(step(ai, 6, new Sight(new Cue(new UUID(1, 2), Pose.OPEN, 1), 2, true, Set.of())).intent() == WAIT);
        check(ai.observe(6, SOLDIER, 20, true, Optional.of(free)).intent() == WAIT);
        Decision lost = step(ai, 6, null);
        check(lost.intent() == DISENGAGE && lost.after().memory().isEmpty());
        check(step(lost.after(), 7, free).intent() == WAIT);
        check(step(ai, 6, view(Pose.OPEN, 13)).intent() == DISENGAGE);

        Decision first = step(ai, 6, free);
        check(first.intent() == ATTACK);
        Duelist saved = first.after();
        Duelist reloaded = new Duelist(saved.tick(), saved.memory(), saved.readyAt());
        check(step(reloaded, 6, free).after() == reloaded && step(reloaded, 6, free).intent() == WAIT);
        check(step(reloaded, 5, null).after() == reloaded);
        for (int t = 7; t <= 22; t++) {
            Decision d = step(reloaded, t, free);
            check(d.intent() == (t == 22 ? ATTACK : WAIT));
            check(d.equals(step(saved, t, free)));
            reloaded = d.after();
            saved = step(saved, t, free).after();
        }

        var allowed = EnumSet.of(Way.FORWARD);
        Sight copy = new Sight(free.cue(), 3, true, allowed);
        allowed.clear();
        check(copy.ways().contains(Way.FORWARD));
        invalid(() -> new Tactics(0, 1, 2, 1, 2, 3));
        invalid(() -> view(Pose.GUARD, Double.NaN));
        invalid(() -> view(Pose.OPEN, -1));
        invalid(() -> new Duelist(5, Optional.of(new Memory(free.cue(), 6)), 0));
        invalid(() -> Duelist.idle().observe(0, SOLDIER, -1, false, Optional.of(free)));
        check(step(Duelist.idle(), Long.MAX_VALUE, free).intent() == WAIT);
        Duelist limit = new Duelist(Long.MAX_VALUE - 1,
                Optional.of(new Memory(free.cue(), Long.MAX_VALUE - 6)), 0);
        try {
            step(limit, Long.MAX_VALUE, free);
            throw new AssertionError("Clock overflow accepted");
        } catch (ArithmeticException expected) {
            // No negative cooldown.
        }
        System.out.println("DuelistCheck OK reaction=6/3 cooldown=16 visibility, paths, stamina, replay");
    }
}
