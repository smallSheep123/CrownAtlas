package cn.crownatlas.combat;

import cn.crownatlas.combat.CombatStamina.*;
import java.util.UUID;

import static cn.crownatlas.combat.CombatStamina.Activity.*;
import static cn.crownatlas.combat.CombatStamina.Result.*;
import static cn.crownatlas.combat.CombatStamina.Use.*;

public final class CombatStaminaCheck {
    private static final UUID ACTOR = new UUID(3, 8);
    private static final Policy LOCAL = new Policy(Owner.LOCAL, 100, 20, 8, 4, 2);

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void invalid(Runnable test) {
        try {
            test.run();
            throw new AssertionError("Invalid input accepted");
        } catch (IllegalArgumentException expected) {
            // Rejected.
        }
    }

    private static CombatStamina load(CombatStamina s) {
        return new CombatStamina(s.actor(), s.life(), s.policy(), s.tick(),
                s.processed(), s.points(), s.delayLeft());
    }

    private static CombatStamina use(CombatStamina s, Use action, Result expected) {
        Attempt event = new Attempt(ACTOR, 1, s.processed() + 1, s.tick(), action);
        Decision choice = s.attempt(event);
        check(choice.result() == expected);
        var copy = load(choice.after());
        check(copy.processed() == event.sequence());
        refused(copy, event);
        return copy;
    }

    private static void refused(CombatStamina s, Attempt attempt) {
        var response = s.attempt(attempt);
        check(response.result() == REJECTED && response.after() == s);
    }

    private static void boundaries() {
        int cases = 0;
        for (Use action : Use.values()) {
            int charge = action == SWING ? 20 : 8;
            for (int initial = 0; initial <= 100; initial++) {
                for (int wait = 0; wait <= 6; wait++) {
                    var start = new CombatStamina(ACTOR, 1, LOCAL, 4, 3, initial, 4);
                    var now = start.advance(4 + wait, REST);
                    int available = Math.min(100, initial + new int[] {0, 0, 0, 0, 0, 2, 4}[wait]);
                    check(now.points() == available);
                    boolean enough = available >= charge;
                    var after = use(now, action, enough ? PAID : EXHAUSTED);
                    check(after.points() == (enough ? available - charge : available));
                    check(after.delayLeft() == (enough ? 4 : now.delayLeft()));
                    cases++;
                }
            }
        }
        check(cases == 1414);
    }

    public static void main(String[] args) {
        var fresh = CombatStamina.start(ACTOR, 1, LOCAL, 0);
        var tired = fresh;
        for (int i = 1; i <= 5; i++) {
            tired = use(tired, SWING, PAID).advance(16L * i, BUSY);
            check(tired.points() == 100 - 20 * i);
        }
        check(tired.tick() == 80 && tired.points() == 0);
        var failed = use(tired, SWING, EXHAUSTED);
        check(failed.advance(79, REST) == failed && failed.advance(80, REST) == failed);
        check(failed.advance(83, REST).delayLeft() == 1);
        check(failed.advance(84, REST).points() == 0);
        check(failed.advance(85, REST).points() == 2);
        check(failed.advance(93, REST).points() == 18);
        var ready = failed.advance(94, REST);
        check(ready.points() == 20);
        refused(ready, new Attempt(ACTOR, 1, 6, 94, SWING));
        check(use(ready, SWING, PAID).points() == 0);
        check(load(failed.advance(87, REST)).advance(94, REST).equals(ready));
        check(failed.advance(83, REST).advance(84, BUSY).advance(88, REST).points() == 0);
        check(failed.advance(400, BUSY).points() == 0);
        check(failed.advance(400, REST).points() == 100);

        var shield = fresh;
        for (int i = 0; i < 12; i++) shield = use(shield, SHIELD_IMPACT, PAID);
        check(shield.points() == 4);
        check(use(shield, SHIELD_IMPACT, EXHAUSTED).points() == 4);
        check(use(shield.advance(6, REST), SHIELD_IMPACT, PAID).points() == 0);
        var mixed = use(use(fresh, SWING, PAID), SHIELD_IMPACT, PAID);
        check(mixed.points() == 72 && fresh.points() == 100);
        refused(mixed, new Attempt(ACTOR, 1, 2, 0, SWING));
        refused(mixed, new Attempt(ACTOR, 1, 4, 0, SWING));
        refused(mixed, new Attempt(ACTOR, 1, 3, 1, SWING));
        refused(mixed.advance(3, REST), new Attempt(ACTOR, 1, 3, 2, SWING));
        refused(mixed, new Attempt(ACTOR, 2, 3, 0, SWING));
        refused(mixed, new Attempt(new UUID(3, 9), 1, 3, 0, SWING));

        var driver = new Policy(Owner.DRIVER, 100, 20, 8, 4, 2);
        var other = CombatStamina.start(ACTOR, 1, driver, 10);
        other = use(other, SWING, DELEGATED).advance(20, BUSY).advance(29, REST);
        other = use(other, SHIELD_IMPACT, DELEGATED);
        check(other.processed() == 2 && other.points() == 0 && other.delayLeft() == 0);
        int max = Integer.MAX_VALUE;
        var huge = new Policy(Owner.LOCAL, max, max, 1, 0, max);
        var zero = use(CombatStamina.start(ACTOR, 1, huge, 0), SWING, PAID);
        check(zero.advance(1, REST).points() == max);
        check(zero.advance(Long.MAX_VALUE, REST).points() == max);
        check(use(fresh, SWING, PAID).advance(Long.MAX_VALUE, REST).points() == 100);
        var last = new CombatStamina(ACTOR, 1, LOCAL, Long.MAX_VALUE, Long.MAX_VALUE - 1, 20, 0);
        var end = use(last, SWING, PAID);
        refused(end, new Attempt(ACTOR, 1, 1, Long.MAX_VALUE, SWING));

        invalid(() -> new Policy(Owner.LOCAL, 0, 1, 1, 0, 1));
        invalid(() -> new Policy(Owner.LOCAL, 10, 11, 1, 0, 1));
        invalid(() -> new Policy(Owner.LOCAL, 10, 1, 0, 0, 1));
        invalid(() -> new Policy(Owner.LOCAL, 10, 1, 1, -1, 1));
        invalid(() -> new Policy(Owner.LOCAL, 10, 1, 1, 0, 0));
        invalid(() -> new Attempt(ACTOR, 1, 0, 0, SWING));
        invalid(() -> new Attempt(ACTOR, 1, 1, -1, SWING));
        invalid(() -> new CombatStamina(ACTOR, 0, LOCAL, 0, 0, 0, 0));
        invalid(() -> new CombatStamina(ACTOR, 1, LOCAL, 0, -1, 0, 0));
        invalid(() -> new CombatStamina(ACTOR, 1, LOCAL, 0, 0, -1, 0));
        invalid(() -> new CombatStamina(ACTOR, 1, LOCAL, 0, 0, 101, 0));
        invalid(() -> new CombatStamina(ACTOR, 1, LOCAL, 0, 0, 100, 5));
        invalid(() -> new CombatStamina(ACTOR, 1, driver, 0, 0, 1, 0));
        invalid(() -> fresh.advance(-1, REST));
        boundaries();
        System.out.println("CombatStaminaCheck OK 1414 balance cases, misses, guard, rest, driver and reload");
    }
}
