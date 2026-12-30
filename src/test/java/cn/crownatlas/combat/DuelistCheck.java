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

    private static void pursuit() {
        // The same distant opponent remains visible even when its shield keeps changing.
        for (Tactics rules : new Tactics[] { SOLDIER, OFFICER }) {
            Duelist guard = Duelist.idle();
            for (int now = 0; now < 200; now++) {
                long motion = now / 3;
                Pose pose = motion % 2 == 0 ? Pose.GUARD : Pose.OPEN;
                Sight far = new Sight(new Cue(TARGET, pose, motion), 5.5, true, Set.of(Way.FORWARD));
                Decision action = guard.observe(now, rules, 20, false, Optional.of(far));
                check(action.intent() == (now < rules.reaction() ? WAIT : CLOSE));
                guard = action.after();
                check(guard.observe(now, rules, 20, false, Optional.of(far)).intent() == WAIT);
                var saved = guard.memory().orElseThrow();
                check(saved.visibleSince() == 0 && saved.since() == motion * 3);
                var copy = new Memory(saved.cue(), saved.since(), saved.visibleSince(), saved.uncertainSince());
                guard = new Duelist(guard.tick(), Optional.of(copy), guard.readyAt());
            }
            // A new close-range cue cannot borrow the time spent tracking the person.
            var near = new Sight(new Cue(TARGET, Pose.WINDUP, 90), 2.6, true, Set.of(Way.FORWARD));
            for (int dt = 0; dt <= rules.reaction(); dt++) {
                var action = guard.observe(200 + dt, rules, 20, false, Optional.of(near));
                check(action.intent() == (dt == rules.reaction() ? GUARD : WAIT));
                guard = action.after();
            }
        }
        var approach = view(Pose.WINDUP, 4, Way.FORWARD);
        Duelist tracking = Duelist.idle();
        for (int i = 0; i < 6; i++) tracking = step(tracking, i, approach).after();
        var changed = view(Pose.GUARD, Math.nextUp(2.6), Way.FORWARD);
        check(step(tracking, 6, changed).intent() == CLOSE);
        check(step(tracking, 6, view(Pose.OPEN, 2.6, Way.FORWARD)).intent() == WAIT);
        check(step(tracking, 6, view(Pose.GUARD, 4)).intent() == WAIT);
        check(step(tracking, 7, changed).intent() == WAIT);
        check(step(tracking, 6, new Sight(new Cue(new UUID(2, 8), Pose.OPEN, 2),
                5.5, true, Set.of(Way.FORWARD))).intent() == WAIT);
        check(step(step(tracking, 6, null).after(), 7, changed).intent() == WAIT);
        check(step(step(tracking, 6, view(Pose.OPEN, 13)).after(), 7, changed).intent() == WAIT);
        check(tracking.observe(6, SOLDIER, 20, true, Optional.of(changed)).intent() == WAIT);
        check(tracking.observe(6, SOLDIER, 19, false, Optional.of(changed)).intent() == WAIT);
        var committed = new Duelist(5, tracking.memory(), 8);
        check(step(committed, 6, changed).intent() == WAIT);
    }

    private static Sight feint(int tick) {
        long motion = tick / 3;
        Pose pose = motion % 2 == 0 ? Pose.GUARD : Pose.OPEN;
        return new Sight(new Cue(TARGET, pose, motion), 2.6, true, Set.of());
    }

    private static void pressure() {
        for (Tactics rules : new Tactics[] { SOLDIER, OFFICER }) {
            Duelist ai = Duelist.idle();
            for (int now = 0; now <= 64; now++) {
                var sight = Optional.of(feint(now));
                Decision action = ai.observe(now, rules, 20, false, sight);
                check(action.intent() == (now == 16 || now == 48 ? ATTACK : WAIT));
                ai = action.after();
                check(ai.observe(now, rules, 20, false, sight).intent() == WAIT);
                ai = new Duelist(ai.tick(), ai.memory(), ai.readyAt());
            }
            check(ai.readyAt() == 64);
        }
    }

    private static void pressureLimits() {
        Duelist ai = Duelist.idle();
        for (int i = 0; i < 16; i++) ai = step(ai, i, feint(i)).after();
        var saved = ai.memory().orElseThrow();
        check(saved.uncertainSince() == 0);
        var reconstructed = new Memory(saved.cue(), saved.since(), saved.visibleSince(), saved.uncertainSince());
        var copy = new Duelist(ai.tick(), Optional.of(reconstructed), ai.readyAt());
        for (Pose pose : Pose.values()) {
            var latest = new Cue(TARGET, pose, 99);
            check(step(copy, 16, new Sight(latest, 2, true, Set.of())).intent() == ATTACK);
        }
        var near = feint(16);
        check(step(ai, 17, near).intent() == WAIT);
        check(step(ai, 16, new Sight(new Cue(new UUID(7, 9), Pose.OPEN, 9), 2, true, Set.of())).intent() == WAIT);
        var behind = new Sight(near.cue(), 2, false, Set.of());
        Duelist[] interrupted = {
            step(ai, 16, null).after(),
            step(ai, 16, behind).after(),
            step(ai, 16, view(Pose.OPEN, 2.7, Way.FORWARD)).after(),
            ai.observe(16, SOLDIER, 20, true, Optional.of(near)).after(),
            ai.observe(16, SOLDIER, 19, false, Optional.of(near)).after()
        };
        for (Duelist broken : interrupted) {
            check(broken.readyAt() == 0);
            check(step(broken, 17, feint(17)).intent() == WAIT);
        }
        // A readable pose ends the uncertainty. Do not keep a delayed strike in reserve.
        var stable = Duelist.idle();
        for (int i = 0; i < 40; i++) {
            var d = step(stable, i, i < 9 ? feint(i) : view(Pose.GUARD, 2));
            check(d.intent() == WAIT);
            stable = d.after();
        }
        check(step(stable, 40, feint(40)).intent() == WAIT);
        var slow = new Tactics(6, 2, 20, 8, 2.6, 12);
        var waiting = Duelist.idle();
        for (int i = 0; i <= 6; i++) {
            var d = waiting.observe(i, slow, 20, false, Optional.of(feint(i)));
            check(d.intent() == (i == 6 ? ATTACK : WAIT));
            waiting = d.after();
        }
    }

    private static void turn() {
        for (Tactics rules : new Tactics[] { SOLDIER, OFFICER }) {
            for (double distance : new double[] { Math.nextDown(2.6), 2.6, Math.nextUp(2.6), 12 }) {
                Duelist ai = Duelist.idle();
                for (int t = 0; t < 200; t++) {
                    var cue = new Cue(TARGET, Pose.GUARD, t);
                    var side = new Sight(cue, distance, false, Set.of(Way.FORWARD));
                    Decision action = ai.observe(t, rules, 20, false, Optional.of(side));
                    check(action.intent() == (t < rules.reaction() ? WAIT : FACE));
                    ai = action.after();
                    check(ai.observe(t, rules, 20, false, Optional.of(side)).intent() == WAIT);
                }
                var cue = new Cue(TARGET, Pose.RECOVERY, 200);
                var side = new Sight(cue, distance, false, Set.of());
                for (int t = 200; t < 210; t++) {
                    var d = ai.observe(t, rules, 20, false, Optional.of(side));
                    check(d.intent() == FACE);
                    ai = d.after();
                }
                var m = ai.memory().orElseThrow();
                check(!m.facing() && m.visibleSince() == 0 && m.uncertainSince() == -1);
                var copy = new Memory(m.cue(), m.since(), m.visibleSince(), m.uncertainSince(), m.facing());
                ai = new Duelist(ai.tick(), Optional.of(copy), ai.readyAt());
                // Turning towards the very same recovery is not an instant counter.
                var front = new Sight(cue, 2.6, true, Set.of());
                for (int t = 0; t <= rules.reaction(); t++) {
                    var d = ai.observe(210 + t, rules, 20, false, Optional.of(front));
                    check(d.intent() == (t < rules.reaction() ? WAIT : COUNTER));
                    ai = d.after();
                }
            }
        }
    }

    private static void turnLimits() {
        Duelist ai = Duelist.idle();
        for (int i = 0; i < 16; i++) ai = step(ai, i, feint(i)).after();
        var side = new Sight(feint(16).cue(), 2.6, false, Set.of());
        var view = Optional.of(side);
        check(step(ai, 16, side).intent() == FACE);
        check(step(ai, 17, side).intent() == WAIT);
        check(step(step(ai, 16, null).after(), 17, side).intent() == WAIT);
        check(step(ai, 16, new Sight(new Cue(new UUID(7, 1), Pose.GUARD, 2), 2, false, Set.of())).intent() == WAIT);
        check(ai.observe(16, SOLDIER, 20, true, view).intent() == WAIT);
        check(ai.observe(16, SOLDIER, 7, false, view).intent() == WAIT);
        check(ai.observe(16, SOLDIER, 8, false, view).intent() == FACE);
        var cooldown = new Duelist(15, Optional.of(new Memory(side.cue(), 15, 0, -1, false)), 17);
        check(step(cooldown, 16, side).intent() == WAIT);
        check(step(step(cooldown, 16, side).after(), 17, side).intent() == FACE);
        // The first 15 ticks of uncertainty cannot be banked across a turn.
        ai = step(ai, 16, side).after();
        for (int t = 17; t <= 33; t++) {
            var d = step(ai, t, feint(t));
            check(d.intent() == (t == 33 ? ATTACK : WAIT));
            ai = d.after();
        }
        invalid(() -> new Memory(side.cue(), 15, 0, 10, false));
    }

    public static void main(String[] args) {
        turn();
        turnLimits();
        pursuit();
        pressure();
        pressureLimits();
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
        invalid(() -> new Memory(free.cue(), 1, -1, -1));
        invalid(() -> new Memory(free.cue(), 2, 3, -1));
        invalid(() -> new Memory(free.cue(), 3, 2, 1));
        invalid(() -> new Memory(free.cue(), 3, 0, -2));
        invalid(() -> new Duelist(3, Optional.of(new Memory(free.cue(), 3, 2, 4)), 0));
        invalid(() -> new Duelist(5, Optional.of(new Memory(free.cue(), 3, 2, 4)), 5));
        check(new Memory(free.cue(), 4).visibleSince() == 4);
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
        System.out.println("DuelistCheck OK reaction=6/3 cooldown=16 pursuit, turning, repeated feints, visibility, paths, stamina, replay");
    }
}
