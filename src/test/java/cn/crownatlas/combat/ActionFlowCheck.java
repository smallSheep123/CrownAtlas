package cn.crownatlas.combat;

import cn.crownatlas.combat.ActionFlow.*;
import java.util.Optional;
import static cn.crownatlas.combat.ActionFlow.Stance.*;

public final class ActionFlowCheck {
    private static final Timing TEST = new Timing(5, 7, 12, 3);
    private static final Binding COMBAT = new Binding(Driver.BETTER_COMBAT, 8, TEST);

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void invalid(Runnable test) {
        try {
            test.run();
            throw new AssertionError("Bad snapshot accepted");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    private static ActionFlow replay(ActionFlow a) {
        return new ActionFlow(a.tick(), a.consumed(), a.lockedUntil(), a.swing(), a.queued());
    }

    private static ActionFlow queued() {
        ActionFlow a = ActionFlow.idle();
        for (int i = 0; i <= 10; i++) {
            Transition t = a.step(i, COMBAT, i < 4 ? RUN : READY, i == 0 ? 1 : i >= 8 ? i : 0);
            check(t.started() == (i == 0));
            a = t.after();
            check(a.phase() == (i < 5 ? Phase.WINDUP : i < 7 ? Phase.ACTIVE : Phase.RECOVERY));
            check(a.queued() == (i < 9 ? 0 : 9));
            check(a.swing().orElseThrow().request() == 1);
            check(a.step(i, COMBAT, READY, 99).after() == a);
            check(!a.step(i, COMBAT, READY, 99).started());
            a = replay(a);
        }
        check(a.consumed() == 10);
        return a;
    }

    public static void main(String[] args) {
        check(Driver.select(false, false) == Driver.BASE);
        check(Driver.select(true, false) == Driver.BETTER_COMBAT);
        check(Driver.select(false, true) == Driver.EPIC_FIGHT);
        invalid(() -> Driver.select(true, true));
        invalid(() -> new Timing(0, 7, 12, 3));
        invalid(() -> new Timing(5, 5, 12, 3));
        invalid(() -> new Timing(5, 7, 12, 6));
        invalid(() -> new Binding(Driver.BASE, -1, TEST));
        invalid(() -> ActionFlow.idle().step(0, COMBAT, READY, -1));
        invalid(() -> new ActionFlow(3, 2, 12, Optional.empty(), 2));
        invalid(() -> new ActionFlow(3, 2, 12, Optional.of(new Swing(1, 0, COMBAT)), 2));
        invalid(() -> new ActionFlow(9, 2, 13, Optional.of(new Swing(1, 0, COMBAT)), 2));

        ActionFlow a = queued();
        ActionFlow last = a.step(11, COMBAT, READY, 11).after();
        ActionFlow reconnect = replay(last).detach();
        check(reconnect.phase() == Phase.FREE && reconnect.queued() == 0);
        check(!reconnect.step(12, COMBAT, READY, 9).started());
        check(!replay(a).detach().step(11, COMBAT, READY, 11).started());
        check(reconnect.step(12, COMBAT, READY, 12).started());
        Transition chain = last.step(12, COMBAT, READY, 12);
        check(chain.started() && chain.after().swing().orElseThrow().request() == 9);
        check(chain.after().queued() == 0 && chain.after().consumed() == 12);
        check(!replay(chain.after()).step(12, COMBAT, READY, 12).started());
        ActionFlow rest = chain.after();
        for (int i = 13; i <= 24; i++) {
            Transition hold = rest.step(i, COMBAT, RUN, 12);
            check(!hold.started());
            rest = hold.after();
        }
        check(rest.phase() == Phase.FREE && !rest.step(25, COMBAT, WALK, 10).started());
        check(rest.step(25, COMBAT, WALK, 13).started());
        check(!last.step(12, COMBAT, GUARD, 12).started());
        check(a.step(11, COMBAT, GUARD, 12).after().queued() == 0);
        check(a.step(12, COMBAT, READY, 0).after().phase() == Phase.FREE);
        check(!last.step(13, COMBAT, READY, 0).started());

        for (Stance interruption : new Stance[] {HURT, DISABLED}) {
            ActionFlow stopped = a.step(11, COMBAT, interruption, 11).after();
            check(stopped.phase() == Phase.FREE && stopped.queued() == 0);
            check(!stopped.step(12, COMBAT, READY, 11).started());
        }
        for (Binding different : new Binding[] {new Binding(Driver.BASE, 8, TEST),
                new Binding(Driver.EPIC_FIGHT, 8, TEST), new Binding(COMBAT.driver(), 9, TEST)}) {
            Transition switchAtEnd = last.step(12, different, READY, 12);
            check(!switchAtEnd.started() && switchAtEnd.after().phase() == Phase.FREE);
            check(!switchAtEnd.after().step(13, different, READY, 12).started());
            check(switchAtEnd.after().step(13, different, READY, 13).started());
        }
        ActionFlow early = ActionFlow.idle().step(0, COMBAT, RUN, 1).after().step(1, COMBAT, HURT, 0).after();
        check(!early.step(2, COMBAT, READY, 2).started());
        check(early.step(12, COMBAT, READY, 3).started());
        try {
            ActionFlow.idle().step(Long.MAX_VALUE, COMBAT, RUN, 1);
            throw new AssertionError("Overflow accepted");
        } catch (ArithmeticException expected) {
            // Never wrap the end tick.
        }

        int samples = 0;
        for (Driver driver : Driver.values()) {
            for (int buffer = 0; buffer <= 5; buffer++) {
                Binding b = new Binding(driver, 1, new Timing(5, 7, 12, buffer));
                for (int tap = 1; tap <= 13; tap++) {
                    ActionFlow state = ActionFlow.idle();
                    int starts = 0;
                    for (int i = 0; i < 28; i++) {
                        Transition t = state.step(i, b, READY, i == 0 ? 1 : i == tap ? 2 : 0);
                        if (t.started()) starts++;
                        state = replay(t.after());
                    }
                    check(starts == (tap + buffer >= 12 ? 2 : 1));
                    samples++;
                }
            }
        }
        System.out.println("ActionFlowCheck OK profiles=" + samples + " replay, chain, cancel, fallback");
    }
}
