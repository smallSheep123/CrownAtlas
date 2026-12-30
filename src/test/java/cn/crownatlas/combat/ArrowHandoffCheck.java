package cn.crownatlas.combat;

import java.util.Optional;
import java.util.UUID;

import cn.crownatlas.combat.ArrowHandoff.Equipment;
import cn.crownatlas.combat.ArrowHandoff.Evidence;
import cn.crownatlas.combat.ArrowHandoff.Release;
import cn.crownatlas.combat.ArrowHandoff.Shot;
import cn.crownatlas.combat.ArrowHandoff.State;

public final class ArrowHandoffCheck {
    private static final UUID ARCHER = new UUID(0, 1);
    private static final UUID ARROW = new UUID(0, 2);
    private static final UUID SECOND = new UUID(0, 3);
    private static final Equipment EQUIPPED = new Equipment(7, 3);
    private static final Shot SHOT = new Shot(ARCHER, 2, 11, "local");
    private static final Release CLEAR = new Release(SHOT, EQUIPPED, ARROW, true);
    private static final Release OTHER = new Release(SHOT, EQUIPPED, SECOND, true);

    private ArrowHandoffCheck() {}

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static void reject(Runnable run) {
        try {
            run.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Invalid handoff accepted");
    }

    private static ArrowHandoff restore(ArrowHandoff saved) {
        Shot s = saved.shot();
        var id = new Shot(s.shooter(), s.life(), s.action(), s.source());
        var kit = new Equipment(saved.expected().weapon(), saved.expected().ammunition());
        var result = new ArrowHandoff(id, saved.due(), kit, State.valueOf(saved.state().name()),
                saved.arrow().map(v -> UUID.fromString(v.toString())));
        check(result.equals(saved));
        return result;
    }

    private static void noRetry(ArrowHandoff saved) {
        var copy = restore(saved);
        check(copy.state() != State.ARMED);
        for (var release : new Release[]{CLEAR, OTHER}) {
            var repeat = copy.propose(copy.due(), release);
            check(!repeat.submit() && repeat.after() == copy);
            check(copy.propose(Long.MAX_VALUE, release).after() == copy);
        }
        check(copy.cancel(SHOT) == copy);
        if (copy.state() != State.PENDING) {
            for (var report : Evidence.values()) check(copy.confirm(Long.MAX_VALUE, SHOT, ARROW, report) == copy);
        }
    }

    private static void release(long due) {
        var armed = restore(ArrowHandoff.arm(SHOT, due, EQUIPPED));
        if (due > 0) {
            var early = armed.propose(due - 1, CLEAR);
            check(!early.submit() && early.after() == armed);
        }
        if (due < Long.MAX_VALUE) {
            var late = armed.propose(due + 1, CLEAR);
            check(!late.submit() && late.after().state() == State.CANCELLED);
            noRetry(late.after());
        }
        check(armed.confirm(due, SHOT, ARROW, Evidence.COMMITTED) == armed);
        var launch = armed.propose(due, CLEAR);
        var pending = restore(launch.after());
        check(launch.submit() && pending.state() == State.PENDING && pending.arrow().orElseThrow().equals(ARROW));
        check(!pending.owns(SHOT, ARROW));
        noRetry(pending);
        if (due > 0) check(pending.confirm(due - 1, SHOT, ARROW, Evidence.COMMITTED) == pending);
        check(pending.confirm(due, SHOT, SECOND, Evidence.NOT_COMMITTED) == pending);
        check(pending.confirm(Long.MAX_VALUE, SHOT, ARROW, Evidence.UNKNOWN) == pending);

        var failed = pending.confirm(due, SHOT, ARROW, Evidence.NOT_COMMITTED);
        check(failed.state() == State.FAILED && !failed.owns(SHOT, ARROW));
        noRetry(failed);
        var committed = restore(pending.confirm(Long.MAX_VALUE, SHOT, ARROW, Evidence.COMMITTED));
        check(committed.state() == State.FIRED && committed.owns(SHOT, ARROW) && !committed.owns(SHOT, SECOND));
        noRetry(committed);
    }

    private static void ownership() {
        var armed = ArrowHandoff.arm(SHOT, 20, EQUIPPED);
        var pending = armed.propose(20, CLEAR).after();
        var fired = pending.confirm(20, SHOT, ARROW, Evidence.COMMITTED);
        for (Shot foreign : new Shot[]{new Shot(SECOND, 2, 11, "local"), new Shot(ARCHER, 1, 11, "local"),
                new Shot(ARCHER, 2, 12, "local"), new Shot(ARCHER, 2, 11, "other")}) {
            var wrong = new Release(foreign, EQUIPPED, ARROW, true);
            check(armed.cancel(foreign) == armed);
            check(armed.propose(20, wrong).after() == armed && !armed.propose(21, wrong).submit());
            check(pending.confirm(20, foreign, ARROW, Evidence.COMMITTED) == pending);
            check(!fired.owns(foreign, ARROW));
        }
        for (Release denied : new Release[]{new Release(SHOT, EQUIPPED, ARROW, false),
                new Release(SHOT, new Equipment(8, 3), ARROW, true),
                new Release(SHOT, new Equipment(7, 4), ARROW, true)}) {
            var stopped = armed.propose(20, denied);
            check(!stopped.submit() && stopped.after().state() == State.CANCELLED && stopped.after().arrow().isEmpty());
            noRetry(stopped.after());
        }
        noRetry(armed.cancel(SHOT));
    }

    private static void invalid() {
        reject(() -> new Shot(ARCHER, 0, 1, "local"));
        reject(() -> new Shot(ARCHER, 1, 0, "local"));
        reject(() -> new Shot(ARCHER, 1, 1, " "));
        reject(() -> new Equipment(-1, 0));
        reject(() -> new Equipment(0, -1));
        reject(() -> new Release(SHOT, EQUIPPED, ARCHER, true));
        reject(() -> ArrowHandoff.arm(SHOT, -1, EQUIPPED));
        var armed = ArrowHandoff.arm(SHOT, 0, EQUIPPED);
        reject(() -> armed.propose(-1, CLEAR));
        reject(() -> armed.confirm(-1, SHOT, ARROW, Evidence.COMMITTED));
        for (State state : State.values()) {
            reject(() -> new ArrowHandoff(SHOT, 0, EQUIPPED, state, Optional.of(ARCHER)));
            Optional<UUID> bad = switch (state) {
                case ARMED, CANCELLED -> Optional.of(ARROW);
                case PENDING, FIRED, FAILED -> Optional.empty();
            };
            reject(() -> new ArrowHandoff(SHOT, 0, EQUIPPED, state, bad));
        }
    }

    public static void main(String[] args) {
        release(0);
        release(20);
        release(Long.MAX_VALUE);
        ownership();
        invalid();
        System.out.println("ArrowHandoffCheck OK: release, interruption, uncertain submission, replay and reload");
    }
}
