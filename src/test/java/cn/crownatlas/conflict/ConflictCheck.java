package cn.crownatlas.conflict;

import cn.crownatlas.conflict.Conflict.*;
import java.util.List;

import static cn.crownatlas.conflict.Conflict.Phase.*;
import static cn.crownatlas.conflict.Conflict.Signal.*;

public final class ConflictCheck {
    private static final Key KEY = new Key("qa/world", "river/1", "west", "east", "gate");
    private static final Conflict START = Conflict.peace(KEY, 0, 20, 8, 9);
    private static final Declare GO = new Declare(true, true, true);
    private static final Agreement BOTH = new Agreement(true, true);

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void invalid(Runnable body) {
        try {
            body.run();
            throw new AssertionError("Invalid conflict accepted");
        } catch (IllegalArgumentException expected) {
            // Rejected.
        }
    }

    private static Conflict load(Conflict c) {
        return new Conflict(c.key(), c.phase(), c.version(), c.lastEvent(), c.tick(), c.restTicks(),
                c.truceUntil(), c.leftStock(), c.rightStock());
    }

    private static Event event(Conflict c, long at, Action action) {
        return new Event(c.key(), c.lastEvent() + 1, c.version(), at, at + 5, action);
    }

    private static Conflict step(Conflict c, long at, Action a) {
        var e = event(c, at, a);
        var p = c.propose(e, at).orElseThrow();
        check(p.matches(load(c), e, at) && !p.matches(p.after(), e, at));
        check(p.after().propose(e, at).isEmpty());
        return p.after();
    }

    /** Same events delivered live, after a delay with rehydration, or across one handoff. */
    private static Conflict trace(int mode) {
        var events = List.of(new Event(KEY, 4, 0, 10, 15, DISPUTE),
                new Event(KEY, 5, 1, 12, 17, GO),
                new Event(KEY, 9, 2, 14, 19, new Clash(2, 3, false)),
                new Event(KEY, 12, 3, 20, 25, new Clash(0, 0, true)),
                new Event(KEY, 13, 4, 40, 45, REST_FINISHED));
        Phase[] phases = {STANDOFF, WAR, WAR, TRUCE, PEACE};
        Conflict c = START;
        int revoke = 0;
        for (int i = 0; i < events.size(); i++) {
            if (mode == 1 || mode == 2 && i == 3) c = load(c);
            Event e = events.get(i);
            long now = e.tick() + (mode == 1 || mode == 2 && i >= 3 ? 2 : 0);
            Proposal p = c.propose(e, now).orElseThrow();
            check(p.before().equals(c) && p.event().equals(e) && p.after().phase() == phases[i]);
            check(p.matches(c, e, now) && p.after().version() == i + 1);
            check(p.leftDelta() == (i == 2 ? -2 : 0) && p.rightDelta() == (i == 2 ? -3 : 0));
            check(p.after().leftStock() == (i < 2 ? 8 : 6) && p.after().rightStock() == (i < 2 ? 9 : 6));
            check(p.revokeOutstanding() == (i == 3));
            if (p.revokeOutstanding()) revoke++;
            c = p.after();
            check(!p.matches(load(c), e, now) && c.propose(e, now).isEmpty());
        }
        check(c.phase() == PEACE && c.leftStock() == 6 && c.rightStock() == 6 && revoke == 1);
        return c;
    }

    private static void snapshotReachability() {
        invalid(() -> new Conflict(KEY, STANDOFF, 2, 2, 80, 20, 0, 8, 9));
        invalid(() -> new Conflict(KEY, PEACE, 3, 3, 80, 20, 0, 8, 9));
        invalid(() -> new Conflict(KEY, STANDOFF, 4, 4, 80, 20, 0, 8, 9));
        invalid(() -> new Conflict(KEY, PEACE, 5, 5, 19, 20, 0, 6, 6));
        invalid(() -> new Conflict(KEY, STANDOFF, 6, 6, 19, 20, 0, 6, 6));
        long max = Long.MAX_VALUE;
        invalid(() -> new Conflict(KEY, WAR, 3, 3, 0, 20, 0, max, max));
        invalid(() -> new Conflict(KEY, TRUCE, 4, 4, 0, 20, 20, max, max));
        invalid(() -> new Conflict(KEY, STANDOFF, 1, 1, max, 20, 0, 8, 9));
        var dispute = step(START, 0, DISPUTE);
        var peace = step(dispute, 0, BOTH);
        check(step(peace, 0, DISPUTE).version() == 3);
        var war = step(dispute, 0, GO);
        var shortWar = step(step(war, 0, BOTH), 20, REST_FINISHED);
        check(load(shortWar).version() == 4 && shortWar.phase() == PEACE);
        var longWar = step(step(war, 0, new Clash(2, 3, false)), 0, BOTH);
        var rested = step(longWar, 20, REST_FINISHED);
        check(load(rested).version() == 5 && rested.phase() == PEACE);
        var again = step(rested, 20, DISPUTE);
        check(load(again).version() == 6 && again.phase() == STANDOFF);
        var full = step(step(Conflict.peace(KEY, 0, 20, max, max), 0, DISPUTE), 0, GO);
        check(load(step(full, 0, new Clash(1, 0, false))).leftStock() == max - 1);
    }

    public static void main(String[] args) {
        snapshotReachability();
        check(START.propose(event(START, 1, GO), 1).isEmpty());
        var stand = step(START, 1, DISPUTE);
        var peace = step(stand, 2, BOTH);
        check(peace.phase() == PEACE && peace.leftStock() == 8 && peace.rightStock() == 9);
        for (int mask = 0; mask < 8; mask++) {
            var d = new Declare((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0);
            check(stand.propose(event(stand, 2, d), 2).isPresent() == (mask == 7));
        }
        for (int l = 0; l < 2; l++) for (int r = 0; r < 2; r++) {
            var ready = step(Conflict.peace(KEY, 0, 20, l, r), 1, DISPUTE);
            check(ready.propose(event(ready, 2, GO), 2).isPresent() == (l == 1 && r == 1));
        }
        var war = step(stand, 2, GO);
        for (var c : List.of(stand, war)) {
            for (int mask = 0; mask < 4; mask++) {
                var a = new Agreement((mask & 1) != 0, (mask & 2) != 0);
                check(c.propose(event(c, 3, a), 3).isPresent() == (mask == 3));
            }
        }
        for (Action reason : List.of(BOTH, LEFT_ROUTE_CUT, RIGHT_ROUTE_CUT, new Clash(1, 2, true),
                new Clash(8, 0, false), new Clash(0, 9, false), new Clash(8, 9, true))) {
            var armistice = war.propose(event(war, 3, reason), 3).orElseThrow();
            var truce = load(armistice.after());
            check(truce.phase() == TRUCE && truce.truceUntil() == 23 && armistice.revokeOutstanding());
            check(truce.propose(event(truce, 22, REST_FINISHED), 23).isEmpty());
            check(truce.propose(event(truce, 23, DISPUTE), 23).isEmpty());
            check(step(truce, 23, REST_FINISHED).phase() == PEACE);
            check(step(truce, 24, REST_FINISHED).phase() == PEACE);
        }
        for (int l = 0; l <= 9; l++) for (int r = 0; r <= 10; r++) {
            var proposal = war.propose(event(war, 3, new Clash(l, r, false)), 3);
            boolean payable = l <= 8 && r <= 9 && l + r > 0;
            check(proposal.isPresent() == payable);
            if (!payable) continue;
            var p = proposal.orElseThrow();
            check(p.leftDelta() == -l && p.rightDelta() == -r);
            check(p.after().leftStock() == 8 - l && p.after().rightStock() == 9 - r);
            check(p.revokeOutstanding() == (l == 8 || r == 9));
        }
        var clash = event(war, 4, new Clash(2, 3, false));
        var p = war.propose(clash, 4).orElseThrow();
        check(!p.matches(war, clash, 3) && p.matches(war, clash, 8) && !p.matches(war, clash, 9));
        check(!p.matches(war, event(war, 4, BOTH), 4));
        check(!p.matches(new Conflict(KEY, WAR, 2, 2, 2, 20, 0, 7, 9), clash, 4));
        check(!new Proposal(clash, war, p.after(), 2, -3, false).matches(war, clash, 4));
        check(!new Proposal(clash, war, war, -2, -3, false).matches(war, clash, 4));
        check(!new Proposal(clash, war, p.after(), -2, -3, true).matches(war, clash, 4));
        var elsewhere = new Key("qa/other", "river/1", "west", "east", "gate");
        check(war.propose(new Event(elsewhere, 3, 2, 4, 9, BOTH), 4).isEmpty());
        check(war.propose(new Event(KEY, 3, 1, 4, 9, BOTH), 4).isEmpty());
        check(war.propose(new Event(KEY, 2, 2, 4, 9, BOTH), 4).isEmpty());
        check(war.propose(new Event(KEY, 3, 2, 1, 9, BOTH), 4).isEmpty());
        check(war.propose(new Event(KEY, 3, 2, Long.MAX_VALUE - 20, Long.MAX_VALUE, BOTH),
                Long.MAX_VALUE - 1).isEmpty());
        check(war.propose(new Event(KEY, 3, 2, Long.MAX_VALUE - 1, Long.MAX_VALUE, BOTH),
                Long.MAX_VALUE - 1).isEmpty());

        invalid(() -> new Key("w", "a", "x", "x", "g"));
        invalid(() -> new Key("w", "a", "x", "y", " "));
        invalid(() -> Conflict.peace(KEY, 0, 0, 1, 1));
        invalid(() -> Conflict.peace(KEY, 0, 2, -1, 1));
        invalid(() -> new Conflict(KEY, WAR, 2, 2, 4, 20, 0, 0, 4));
        invalid(() -> new Conflict(KEY, TRUCE, 3, 3, 4, 20, 23, 1, 1));
        invalid(() -> new Conflict(KEY, PEACE, 2, 1, 4, 20, 0, 1, 1));
        invalid(() -> new Clash(-1, 1, false));
        invalid(() -> new Event(KEY, 1, 0, 4, 4, GO));
        invalid(() -> new Event(KEY, 0, 0, 0, 1, GO));
        invalid(() -> war.propose(clash, -1));
        var live = trace(0);
        check(live.equals(trace(1)) && live.equals(trace(2)));
        System.out.println("ConflictCheck OK 3 traces, 110 clash boundaries, reachable snapshots and replay");
    }
}
