package cn.crownatlas.combat;

import java.util.Optional;
import static cn.crownatlas.combat.AttackWindow.*;
import static cn.crownatlas.combat.AttackWindow.Kind.*;
import static cn.crownatlas.combat.AttackWindow.Result.*;

public final class AttackWindowCheck {
    private static final Profile CUT = new Profile(MELEE, 8, 2.78, .15);
    private static final Profile DRAW = new Profile(BOW, 20, 24, .9);
    private static final Contact OPEN = contact(2, 1, true);

    public static void main(String[] args) {
        timing();
        shield();
        shieldReadiness();
        movement();
        bow();
        invalid();
        System.out.println("AttackWindowCheck OK: visibility, contact, guard readiness, retreat, arrows, replay");
    }

    private static AttackWindow begin(Profile profile) {
        return new AttackWindow(11, 100, profile, PREPARING);
    }

    private static AttackWindow reload(AttackWindow state) {
        return new AttackWindow(state.eventId(), state.start(), state.profile(), state.result());
    }

    private static Contact contact(double blocks, double aim, boolean clear) {
        return new Contact(blocks, aim, clear, Optional.empty());
    }

    private static Result guarded(long held, double facing) {
        var sample = new Contact(2, 1, true, Optional.of(new Guard(108 - held, facing)));
        return begin(CUT).sample(11, 108, sample).result();
    }

    private static void timing() {
        var cut = begin(CUT);
        check(!cut.mayReact(100, 90, 1));
        check(!cut.mayReact(105, 104, 2));
        check(cut.mayReact(106, 104, 2));
        check(!cut.mayReact(108, 100, 2));
        check(cut.sample(11, 107, OPEN).result() == PREPARING);
        check(cut.sample(12, 108, OPEN).equals(cut));
        var hit = reload(cut).sample(11, 108, contact(2.78, .15, true));
        check(hit.result() == HIT);
        var loaded = reload(hit);
        check(loaded.sample(11, 108, OPEN) == loaded && loaded.interrupt(11, 108) == loaded);
        check(reload(cut).sample(11, 109, OPEN).result() == EXPIRED);
        check(cut.sample(11, 108, contact(Math.nextUp(2.78), 1, true)).result() == MISS);
        check(cut.sample(11, 108, contact(2, Math.nextDown(.15), true)).result() == MISS);
        check(cut.sample(11, 108, contact(.5, -1, true)).result() == MISS);
        check(cut.sample(11, 108, contact(1, 1, false)).result() == MISS);
    }

    private static void shield() {
        check(guarded(1, 1) == HIT);
        check(guarded(2, 1) == PARRY && guarded(10, 1) == PARRY);
        check(guarded(11, 1) == BLOCK);
        check(guarded(5, .48) == HIT && guarded(5, Math.nextUp(.48)) == PARRY);
        check(guarded(5, -1) == HIT);
    }

    private static void shieldReadiness() {
        // Server observations from a shield user, alongside the two-tick historical fixture.
        for (int held = 0; held <= 12; held++) {
            var guard = new Guard(108 - held, 1, held >= 5);
            var sample = new Contact(2, 1, true, Optional.of(guard));
            Result expected = held < 5 ? HIT : held <= 10 ? PARRY : BLOCK;
            var result = reload(begin(CUT)).sample(11, 108, sample);
            check(result.result() == expected);
            var unavailable = new Contact(2, 1, true, Optional.of(new Guard(108 - held, 1, false)));
            check(begin(CUT).sample(11, 108, unavailable).result() == HIT);
            var alreadyReady = new Contact(2, 1, true, Optional.of(new Guard(108 - held, 1, true)));
            check(reload(result).sample(11, 108, alreadyReady).result() == expected);
        }
        check(begin(CUT).sample(11, 108,
                new Contact(2, 1, true, Optional.of(new Guard(83, -1, true)))).result() == HIT);
        reject(() -> begin(CUT).sample(11, 108,
                new Contact(2, 1, true, Optional.of(new Guard(109, 1, false)))));
    }

    private static void movement() {
        // Retreating fighter moves 0.12 blocks/tick. The pursuer advances 0.10 and uses a longer weapon.
        var thrust = new Profile(MELEE, 7, 3.65, .55);
        for (int i = 0; i < 3; i++) {
            long t = 100 + 20L * i;
            double gap = 2.75 + .16 * i;
            var back = new AttackWindow(1 + 2L * i, t, CUT, PREPARING);
            var pursuit = new AttackWindow(2 + 2L * i, t, thrust, PREPARING);
            check(back.sample(back.eventId(), t + 8, contact(gap + .02 * 8, 1, true)).result() == MISS);
            check(pursuit.sample(pursuit.eventId(), t + 7, contact(gap + .02 * 7, 1, true)).result() == HIT);
        }
        check(begin(thrust).sample(11, 107, contact(3.3 + .1 * 7, 1, true)).result() == MISS);
        check(begin(CUT).sample(11, 108, contact(2.4 + .02 * 8, 1, true)).result() == HIT);
    }

    private static void bow() {
        var bow = begin(DRAW);
        check(bow.sample(11, 119, OPEN).result() == PREPARING);
        check(bow.interrupt(11, 119).sample(11, 120, OPEN).result() == INTERRUPTED);
        var release = reload(bow).sample(11, 120, contact(24, .9, true));
        check(release.result() == RELEASE && release.sample(11, 120, OPEN) == release);
        check(bow.sample(11, 120, contact(12, 1, false)).result() == MISS);
        check(bow.sample(11, 120, contact(24.01, 1, true)).result() == MISS);
        check(reload(bow).sample(11, 121, OPEN).result() == EXPIRED);
    }

    private static void invalid() {
        reject(() -> new Profile(MELEE, 0, 2, 1));
        reject(() -> new Profile(BOW, 1, Double.NaN, 1));
        reject(() -> new AttackWindow(1, Long.MAX_VALUE, CUT, PREPARING));
        reject(() -> new AttackWindow(1, 0, DRAW, HIT));
        reject(() -> contact(-1, 1, true));
        reject(() -> contact(1, Double.NaN, true));
        reject(() -> new Guard(0, 1.01));
        reject(() -> guarded(-1, 1));
        reject(() -> begin(CUT).sample(11, 99, OPEN));
    }

    private static void reject(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Invalid input accepted");
        } catch (IllegalArgumentException expected) {
            // Validation runs before the immutable result is published.
        }
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
