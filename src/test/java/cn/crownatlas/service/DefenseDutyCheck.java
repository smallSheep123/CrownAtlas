package cn.crownatlas.service;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import cn.crownatlas.service.DefenseDuty.Assignment;
import cn.crownatlas.service.DefenseDuty.Deed;
import cn.crownatlas.service.DefenseDuty.Dismissal;
import cn.crownatlas.service.DefenseDuty.Event;
import cn.crownatlas.service.DefenseDuty.Order;
import cn.crownatlas.service.DefenseDuty.Phase;
import cn.crownatlas.service.DefenseDuty.Withdrawal;

public final class DefenseDutyCheck {
    private static final UUID PLAYER = new UUID(1, 1);
    private static final UUID TERM = new UUID(2, 1);
    private static final UUID OTHER = new UUID(3, 1);
    private static final Order REPORT = new Order(PLAYER, TERM, "guard", 5);
    private static final Assignment POST = new Assignment(REPORT, "fight/1", "gate");
    private static final Assignment NEXT = new Assignment(new Order(PLAYER, OTHER, "fleet", 6), "fight/2", "dock");
    private static final Dismissal END = new Dismissal(9);
    private static final DefenseDuty START = DefenseDuty.muster(Optional.empty(), POST, Optional.of(REPORT), 10)
            .orElseThrow();

    private DefenseDutyCheck() {}

    private static void check(boolean passed) {
        if (!passed) throw new AssertionError();
    }

    private static void invalid(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected invalid input");
    }

    private static DefenseDuty reload(DefenseDuty d) {
        return new DefenseDuty(d.assignment(), d.sequence(), d.runtime(), d.phase(), d.witnessed(), d.restTicks());
    }

    private static DefenseDuty muster(DefenseDuty previous, Assignment mission, long now) {
        return DefenseDuty.muster(Optional.of(previous), mission, Optional.of(mission.order()), now).orElseThrow();
    }

    public static void main(String[] args) {
        eligibility();
        outcomes();
        withdrawal();
        limits();
        System.out.println("DefenseDutyCheck OK: reports, witnesses, withdrawal, dismissal, rest and reload");
    }

    private static void eligibility() {
        check(DefenseDuty.muster(Optional.empty(), POST, Optional.empty(), 10).isEmpty());
        check(START.onDuty() && !START.rested(Long.MAX_VALUE));
        check(muster(START, NEXT, 30) == START);
        check(muster(START, POST, 10) == START);
        for (Order wrong : List.of(new Order(OTHER, TERM, "guard", 5), new Order(PLAYER, OTHER, "guard", 5),
                new Order(PLAYER, TERM, "fleet", 5), new Order(PLAYER, TERM, "guard", 4))) {
            check(DefenseDuty.muster(Optional.empty(), POST, Optional.of(wrong), 10).isEmpty());
            var other = new Assignment(wrong, POST.battle(), POST.objective());
            check(START.apply(other, 1, 10, END).after() == START);
        }
        check(START.apply(new Assignment(REPORT, "fight/2", "gate"), 1, 10, END).after() == START);
        check(START.apply(new Assignment(REPORT, "fight/1", "dock"), 1, 10, END).after() == START);
    }

    private static void outcomes() {
        for (int mask = 0; mask < 8; mask++) {
            var received = EnumSet.noneOf(Deed.class);
            var active = reload(START);
            for (Deed deed : Deed.values()) {
                if ((mask & (1 << deed.ordinal())) == 0) continue;
                received.add(deed);
                for (int repeat = 0; repeat < 2; repeat++) {
                    var change = active.apply(POST, active.sequence() + 1, 17, deed);
                    check(!change.dismissedNow() && change.recommendation().isEmpty());
                    active = reload(change.after());
                    check(active.witnessed().equals(received) && active.onDuty());
                    check(active.apply(POST, active.sequence(), 17, END).after() == active);
                }
            }
            long closing = active.sequence() + 1;
            var stop = active.apply(POST, closing, 17, END);
            check(stop.dismissedNow() && stop.recommendation().equals(received));
            var done = reload(stop.after());
            check(!done.onDuty() && done.phase() == Phase.DISMISSED);
            for (Event e : List.of(END, Deed.RESCUE, Withdrawal.AUTHORIZED, new Dismissal(100))) {
                for (long n : new long[]{closing, closing + 1}) {
                    var later = done.apply(POST, n, 30, e);
                    check(later.after() == done && !later.dismissedNow() && later.recommendation().isEmpty());
                }
            }
            check(!done.rested(17) && !done.rested(25) && done.rested(26) && done.rested(27));
            check(muster(done, NEXT, 25) == done);
            check(muster(done, POST, 29) == done);
            check(muster(done, new Assignment(NEXT.order(), POST.battle(), "dock"), 26) == done);
            var stranger = new Assignment(new Order(OTHER, TERM, "guard", 6), "fight/2", "gate");
            check(muster(done, stranger, 26) == done);
            var again = muster(done, NEXT, 26);
            check(again.onDuty() && again.sequence() == 0 && again.witnessed().isEmpty());
            check(again.apply(POST, 1, 27, END).after() == again);
        }
    }

    private static void withdrawal() {
        var saved = START.apply(POST, 1, 12, Deed.COVER_RETREAT).after();
        var free = saved.apply(POST, 2, 12, Withdrawal.AUTHORIZED);
        check(!free.dismissedNow() && free.recommendation().isEmpty());
        var out = reload(free.after());
        check(!out.onDuty() && !out.rested(99) && out.phase() == Phase.WITHDRAWN);
        check(muster(out, NEXT, 99) == out);
        out = out.apply(POST, 3, 12, Deed.HOLD_OBJECTIVE).after();
        out = out.apply(POST, 4, 14, Withdrawal.AUTHORIZED).after();
        check(!out.onDuty());
        var done = out.apply(POST, 5, 20, END);
        check(done.dismissedNow() && done.recommendation().equals(Set.of(Deed.COVER_RETREAT)));
        check(!done.after().rested(28) && done.after().rested(29));
        var first = START.apply(POST, 1, 12, Withdrawal.AUTHORIZED).after();
        check(first.apply(POST, 2, 14, END).recommendation().isEmpty());
    }

    private static void limits() {
        invalid(() -> new Order(PLAYER, TERM, "", 1));
        invalid(() -> new Order(PLAYER, TERM, "guard", 0));
        invalid(() -> new Assignment(REPORT, " ", "gate"));
        invalid(() -> new Assignment(REPORT, "fight/1", ""));
        invalid(() -> new Dismissal(0));
        invalid(() -> DefenseDuty.muster(Optional.empty(), POST, Optional.of(REPORT), -1));
        invalid(() -> new DefenseDuty(POST, 0, 10, Phase.WITHDRAWN, Set.of(), 0));
        invalid(() -> new DefenseDuty(POST, 1, 10, Phase.DISMISSED, Set.of(), 0));
        invalid(() -> new DefenseDuty(POST, 1, 10, Phase.DISMISSED, Set.of(Deed.RESCUE), 9));
        invalid(() -> new DefenseDuty(POST, 1, 10, Phase.ON_DUTY, Set.of(), 0));
        invalid(() -> new DefenseDuty(POST, 1, 10, Phase.ON_DUTY, Set.of(Deed.RESCUE), 1));
        invalid(() -> START.apply(POST, 2, 11, END));
        invalid(() -> START.apply(POST, 1, 9, END));
        invalid(() -> START.rested(9));
        var evidence = EnumSet.of(Deed.RESCUE);
        var high = new DefenseDuty(POST, Long.MAX_VALUE - 1, 10, Phase.ON_DUTY, evidence, 0);
        evidence.clear();
        var last = high.apply(POST, Long.MAX_VALUE, Long.MAX_VALUE - 1, new Dismissal(1));
        check(last.recommendation().equals(Set.of(Deed.RESCUE)) && last.after().rested(Long.MAX_VALUE));
        try {
            last.recommendation().clear();
            throw new AssertionError("Mutable evidence");
        } catch (UnsupportedOperationException expected) {
            check(!last.after().witnessed().isEmpty());
        }
        var late = START.apply(POST, 1, Long.MAX_VALUE - 1, END).after();
        check(!late.rested(Long.MAX_VALUE));
    }
}
