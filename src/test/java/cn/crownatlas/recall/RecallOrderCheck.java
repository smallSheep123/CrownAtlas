package cn.crownatlas.recall;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static cn.crownatlas.recall.RecallOrder.*;
import static cn.crownatlas.recall.RecallOrder.Action.*;
import static cn.crownatlas.recall.RecallOrder.Cause.*;
import static cn.crownatlas.recall.RecallOrder.Condition.*;
import static cn.crownatlas.recall.RecallOrder.Kind.*;
import static cn.crownatlas.recall.RecallOrder.Outcome.*;

public final class RecallOrderCheck {
    private static final Optional<String> MEMBER = Optional.of("oak");
    private static final Set<Condition> FREE = Set.of();

    public static void main(String[] args) {
        delivery();
        clock();
        borders();
        routes();
        invalid();
        System.out.println("RecallOrderCheck OK: delivery, clocks, overlapping holds, deadlines, routes, replay");
    }

    private static Optional<RecallOrder> offer(Optional<RecallOrder> slot, long id, Kind kind,
            Optional<String> member, boolean reachable, boolean rested, Set<Condition> state) {
        return deliver(slot, id, kind, "oak", member, "gate", reachable, rested, 100, 36_002, state);
    }

    private static RecallOrder start() {
        return offer(Optional.empty(), 7, MAJOR, MEMBER, true, true, FREE).orElseThrow();
    }

    private static RecallOrder reload(RecallOrder r) {
        return new RecallOrder(r.version(), r.id(), r.legion(), r.rally(), r.budget(),
                r.used(), r.runtime(), r.sequence(), Set.copyOf(r.conditions()), r.outcome());
    }

    private static void delivery() {
        Optional<RecallOrder> none = Optional.empty();
        for (Kind k : new Kind[]{WARNING, ROUTINE}) check(offer(none, 7, k, MEMBER, true, true, FREE).isEmpty());
        check(offer(none, 7, MAJOR, Optional.empty(), true, true, FREE).isEmpty());
        check(offer(none, 7, MAJOR, Optional.of("elm"), true, true, FREE).isEmpty());
        check(offer(none, 7, MAJOR, MEMBER, false, true, FREE).isEmpty());
        check(offer(none, 7, MAJOR, MEMBER, true, false, FREE).isEmpty());
        for (Condition c : Condition.values()) check(offer(none, 7, MAJOR, MEMBER, true, true, Set.of(c)).isEmpty());
        var active = Optional.of(start().advance(7, 1, 101, FREE, UPDATE));
        check(offer(active, 7, MAJOR, MEMBER, true, true, FREE).equals(active));
        check(offer(active, 8, MAJOR, MEMBER, true, true, FREE).equals(active));
        var done = Optional.of(start().advance(7, 1, 100, FREE, CANCEL));
        check(offer(done, 7, MAJOR, MEMBER, true, true, FREE).equals(done));
        check(offer(done, 8, MAJOR, MEMBER, true, false, FREE).equals(done));
        check(offer(done, 8, MAJOR, MEMBER, true, true, FREE).orElseThrow().id() == 8);
    }

    private static void clock() {
        // 12000 day-time ticks skipped during one server tick of sleep. Only runtime is passed.
        var r = start().advance(7, 1, 101, FREE, UPDATE);
        check(r.used() == 1);
        r = r.advance(7, 2, 101, FREE, UPDATE);
        check(r.used() == 1);
        var causes = EnumSet.of(CAPTIVE);
        r = r.advance(7, 3, 110, causes, UPDATE);
        causes.clear();
        check(r.conditions().contains(CAPTIVE));
        r = r.advance(7, 4, 114, Set.of(CAPTIVE, INCAPACITATED), UPDATE);
        r = reload(r).advance(7, 5, 116, Set.of(INCAPACITATED), UPDATE);
        r = r.advance(7, 6, 118, FREE, UPDATE);
        check(r.used() == 10);
        r = r.advance(7, 7, 120, Set.of(OFFLINE), UPDATE);
        r = reload(r).advance(7, 8, 100_120, Set.of(EXEMPT), UPDATE);
        check(r.used() == 12 && r.outcome() == ACTIVE);
        r = r.advance(7, 9, 100_200, Set.of(ABOARD), UPDATE);
        r = r.advance(7, 10, 100_220, Set.of(ABOARD, STRANDED), UPDATE);
        r = r.advance(7, 11, 100_250, FREE, UPDATE);
        check(r.used() == 32 && r.remaining() == 35_970);
        check(r.advance(7, 12, 100_251, FREE, new Report("gate")).outcome() == REPORTED);
    }

    private static void borders() {
        for (int offset : new int[]{-1, 0, 1}) {
            var r = start().advance(7, 1, 36_102 + offset, FREE, new Report("gate"));
            check(r.outcome() == (offset <= 0 ? REPORTED : DESERTED));
            check(reload(r).advance(7, 2, 40_000, Set.of(INCAPACITATED), CANCEL).equals(r));
        }
        var r = start().advance(7, 1, 36_102, Set.of(CAPTIVE), UPDATE);
        check(r.remaining() == 0 && r.outcome() == ACTIVE);
        r = r.advance(7, 2, 100_000, Set.of(CAPTIVE), new Report("gate"));
        check(r.outcome() == ACTIVE);
        check(r.advance(7, 3, 100_001, FREE, EXCUSE).outcome() == EXCUSED);
        var late = start().advance(7, 1, 36_103, Set.of(CAPTIVE), UPDATE);
        check(late.outcome() == DESERTED);
        check(offer(Optional.of(late), 9, MAJOR, MEMBER, true, true, FREE).orElseThrow().equals(late));
    }

    private static void routes() {
        var change = new Reroute("bridge", REASSIGNED, 100, 117);
        var r = start().advance(7, 1, 120, FREE, change);
        check(r.used() == 20 && r.budget() == 36_019 && r.rally().equals("bridge"));
        check(reload(r).advance(7, 1, 120, FREE, change).equals(r));
        check(r.advance(8, 2, 140, FREE, CANCEL).equals(r));
        r = r.advance(7, 2, 121, FREE, new Report("gate"));
        check(r.outcome() == ACTIVE);
        for (Cause c : new Cause[]{VOLUNTARY, SELF_BLOCKED}) {
            r = r.advance(7, r.sequence() + 1, 121, FREE, new Reroute("elsewhere", c, 1, 999));
            check(r.rally().equals("bridge") && r.budget() == 36_019);
        }
        r = r.advance(7, 5, 122, FREE, new Reroute("bridge", BLOCKED, 51, 50));
        r = r.advance(7, 6, 122, FREE, new Reroute("bridge", FORCED_MOVE, 50, 50));
        check(r.budget() == 36_019);
        r = r.advance(7, 7, 123, FREE, new Reroute("bridge", FORCED_MOVE, 50, 60));
        check(r.remaining() == 36_006);
        check(r.advance(7, 8, 124, FREE, CANCEL).outcome() == CANCELLED);
        check(r.advance(7, 8, 124, FREE, new Report("bridge")).outcome() == REPORTED);
    }

    private static void invalid() {
        reject(() -> start().advance(7, 2, 101, FREE, UPDATE));
        reject(() -> start().advance(7, 1, 99, FREE, UPDATE));
        reject(() -> new RecallOrder(2, 1, "a", "b", 5, 0, 0, 0, FREE, ACTIVE));
        reject(() -> new RecallOrder(1, 1, "a", "b", 5, 6, 9, 0, FREE, ACTIVE));
        reject(() -> new Reroute("gate", BLOCKED, -1, 5));
        reject(() -> start().advance(7, 1, 101, FREE, new Reroute("other", BLOCKED, 0, 5)));
        try {
            start().advance(7, 1, 101, FREE, new Reroute("gate", BLOCKED, 0, Long.MAX_VALUE));
            throw new AssertionError("budget overflow");
        } catch (ArithmeticException expected) {
            check(start().budget() == 36_002);
        }
    }

    private static void reject(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected invalid input");
        } catch (IllegalArgumentException expected) {
            // No partial state.
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
