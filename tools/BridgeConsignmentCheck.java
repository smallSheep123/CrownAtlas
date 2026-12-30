package cn.crownatlas;

import cn.crownatlas.trade.TradeLedger;
import cn.crownatlas.trade.TradeLedger.Account;
import cn.crownatlas.trade.TradeLedger.Quote;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static cn.crownatlas.BridgeConsignment.*;
import static cn.crownatlas.BridgeConsignment.Decision.*;
import static cn.crownatlas.BridgeConsignment.Side.*;
import static cn.crownatlas.BridgeConsignment.Stage.*;
import static cn.crownatlas.trade.TradeLedger.Side.BUY_AT_SOURCE;

/** Fixed inputs for the Greenfield road. No world, save directory or client is required. */
public final class BridgeConsignmentCheck {
    private static final UUID WORLD = id(1), BATCH = id(2), OWNER = id(3);
    private static final TradeLedger.Key KEY = new TradeLedger.Key("farm", "pack", "warehouse", "grain");
    private static final List<Member> CREW = List.of(member(4, 20), member(5, 18), member(6, 16));
    private static final TradeLedger OPEN = new TradeLedger(KEY, 0, 0,
            new Account(9, 10, 5), new Account(0, 5, 35), new Account(2, 7, 50));
    private static final Quote BUY = new Quote(KEY, 7, 0, BUY_AT_SOURCE, 5, 7);
    private static final Plan TRIP = plan(100, 10, 25, CREW, BUY, 10);
    private static final Outcome SAFE = new Outcome(CREW, 0, CONTINUE);

    private static UUID id(long low) { return new UUID(0, low); }
    private static Member member(int slot, float hp) { return new Member(id(slot), hp); }

    private static Plan plan(long start, long gate, long end, List<Member> crew, Quote buy, long sell) {
        return new Plan(WORLD, BATCH, OWNER, false, start, gate, end, crew, buy, sell);
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private static void refused(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("invalid shipment accepted");
    }

    private static BridgeConsignment reopen(BridgeConsignment old) {
        var saved = old.snapshot();
        var live = restore(WORLD, saved);
        check(live.snapshot().equals(saved), "read changed snapshot");
        check(live.advance(old.ticket(), 999, SAFE) == live && live.release(old.ticket(), 999) == live,
                "pre-reload authority remained valid");
        return live;
    }

    private static void verify(BridgeConsignment trip, Stage stage, long tick, long progress, long stolen, long sold) {
        check(trip.stage() == stage && trip.time() == tick && trip.progress() == progress, "wrong itinerary");
        check(trip.stolen() == stolen && trip.sold() == sold, "wrong quantities");
        var ledger = trip.ledger();
        check(ledger.source().equals(new Account(4, 10, 40)), "source debited twice");
        check(ledger.cart().equals(new Account(5 - stolen - sold, 5, 10 * sold)), "cart mismatch");
        check(ledger.destination().equals(new Account(2 + sold, 7, 50 - 10 * sold)), "warehouse mismatch");
        check(ledger.revision() == (sold > 0 ? 2 : 1) && ledger.lastEvent() == (sold > 0 ? 8 : 7),
                "duplicate transaction");
        check(trip.plan().equals(TRIP) && trip.ticket().world().equals(WORLD) && trip.ticket().batch().equals(BATCH),
                "changed identity");
    }

    private static void thresholds() {
        var start = load(TRIP, OPEN);
        verify(start, ROAD, 100, 0, 0, 0);
        check(start.advance(start.ticket(), 99, SAFE) == start && start.advance(start.ticket(), 100, null) == start,
                "clock rewind");
        check(start.report(start.ticket(), 110, SAFE) == start && start.move(start.ticket(), 110, 10) == start,
                "distant party acted as a scene");
        verify(start.takeOver(start.ticket(), 109, null), ROAD, 109, 9, 0, 0);
        verify(start.takeOver(start.ticket(), 110, null), INTERCEPTED, 110, 10, 0, 0);
        verify(reopen(start.takeOver(start.ticket(), 111, SAFE)), CLEAR, 111, 11, 0, 0);
        verify(start.advance(start.ticket(), 110, SAFE), CLEAR, 110, 10, 0, 0);
        verify(start.advance(start.ticket(), 124, SAFE), CLEAR, 124, 24, 0, 0);
        var delivered = start.advance(start.ticket(), 125, SAFE);
        verify(delivered, DELIVERED, 125, 25, 0, 5);
        verify(start.takeOver(start.ticket(), 126, SAFE), DELIVERED, 125, 25, 0, 5);
        check(delivered.takeOver(delivered.ticket(), 126, null) == delivered, "materialised after delivery");
        refused(() -> load(TRIP, delivered.ledger()));
        check(start.ledger().cart().units() == 5 && OPEN.cart().units() == 0, "mutated prior accounts");
    }

    private static void handoff() {
        var original = load(TRIP, OPEN);
        var seen = original.takeOver(original.ticket(), 100, null);
        var away = seen.release(seen.ticket(), 100);
        var scene = away.takeOver(away.ticket(), 100, null);
        check(scene.side() == SCENE && scene.revision() == 3 && scene.progress() == 0, "same-tick transfer");
        check(scene.move(seen.ticket(), 110, 10) == scene && scene.advance(scene.ticket(), 900, SAFE) == scene
                && away.advance(original.ticket(), 900, SAFE) == away, "stale authority");
        var other = new Plan(WORLD, id(7), OWNER, false, 100, 10, 25, CREW, BUY, 10);
        check(original.advance(load(other, OPEN).ticket(), 125, SAFE) == original, "cross-batch advance");
        var stopped = scene.move(scene.ticket(), 160, 0);
        check(stopped.move(stopped.ticket(), 169, 10) == stopped
                && stopped.move(stopped.ticket(), 172, 12) == stopped, "passed the interception");
        var gate = stopped.move(stopped.ticket(), 170, 10);
        check(gate.side() == SCENE && gate.move(gate.ticket(), 180, 20) == gate, "walked through encounter");
        var hit = new Outcome(List.of(member(4, 0), member(5, 9.5f), member(6, 16)), 2, HOLD);
        var hurt = gate.report(gate.ticket(), 172, hit);
        verify(hurt, INTERCEPTED, 172, 10, 2, 0);
        check(hurt.report(gate.ticket(), 173, hit) == hurt && hurt.report(hurt.ticket(), 173, hit) == hurt,
                "replayed hit");
        refused(() -> hurt.report(hurt.ticket(), 173, new Outcome(CREW, 2, CONTINUE)));
        refused(() -> hurt.report(hurt.ticket(), 173, new Outcome(hit.crew(), 1, CONTINUE)));
        var restored = reopen(hurt);
        check(restored.report(hurt.ticket(), 173, SAFE) == restored, "old scene survived reload");
        var left = restored.release(restored.ticket(), 200);
        verify(reopen(left), INTERCEPTED, 200, 10, 2, 0);
        verify(left.advance(left.ticket(), 201, new Outcome(CREW, 0, RETREAT)), RETURNING, 201, 9, 2, 0);
        check(left.side() == DISTANT && left.advance(left.ticket(), 200, SAFE) == left, "time on handoff");
        var more = new Outcome(List.of(member(4, 20), member(5, 18), member(6, 10)), 1, CONTINUE);
        var done = left.advance(left.ticket(), 999, more);
        verify(done, DELIVERED, 215, 25, 2, 3);
        check(done.crew().equals(List.of(member(4, 0), member(5, 9.5f), member(6, 10))), "revival or lost wounds");
        var retreat = restored.report(restored.ticket(), 175, new Outcome(hit.crew(), 2, RETREAT));
        verify(reopen(retreat), RETURNING, 175, 10, 2, 0);
        check(retreat.advance(retreat.ticket(), 900, SAFE) == retreat, "auto-walked through live obstacles");
        var blocked = retreat.move(retreat.ticket(), 220, 10);
        check(blocked.move(blocked.ticket(), 221, 11) == blocked && blocked.move(blocked.ticket(), 221, 8) == blocked,
                "wrong direction or caught up after stop");
        var partial = reopen(blocked.move(blocked.ticket(), 223, 7));
        var returning = partial.release(partial.ticket(), 223);
        verify(returning.advance(returning.ticket(), 229, SAFE), RETURNING, 229, 1, 2, 0);
        verify(returning.advance(returning.ticket(), 230, null), RETREATED, 230, 0, 2, 0);
        var last = returning.takeOver(returning.ticket(), 229, null);
        verify(reopen(last.move(last.ticket(), 230, 0)), RETREATED, 230, 0, 2, 0);
        var clear = restored.report(restored.ticket(), 175, new Outcome(hit.crew(), 2, CONTINUE));
        check(clear.report(clear.ticket(), 176, hit) == clear, "new attack after clearance");
        var late = clear.move(clear.ticket(), 195, 24);
        verify(late, CLEAR, 195, 24, 2, 0);
        check(late.move(late.ticket(), 195, 25) == late && late.move(late.ticket(), 196, 23) == late,
                "jumped forward or backward");
        verify(late.move(late.ticket(), 196, 25), DELIVERED, 196, 25, 2, 3);
    }

    private static int matrix() {
        int cases = 0;
        for (int deaths = 0; deaths < 8; deaths++) {
            var crew = List.of(member(4, (deaths & 1) == 0 ? 20 : 0), member(5, (deaths & 2) == 0 ? 18 : 0),
                    member(6, (deaths & 4) == 0 ? 16 : 0));
            for (int loot = 0; loot <= 5; loot++) for (var decision : List.of(CONTINUE, RETREAT)) {
                var outcome = new Outcome(crew, loot, decision);
                Stage end = deaths == 7 || loot == 5 ? LOST : decision == RETREAT ? RETREATED : DELIVERED;
                long sold = end == DELIVERED ? 5 - loot : 0;
                for (int cut = 0; cut <= 26; cut++) {
                    var initial = load(TRIP, OPEN);
                    var resumed = reopen(initial.advance(initial.ticket(), 100 + cut, outcome));
                    var done = reopen(resumed.advance(resumed.ticket(), Long.MAX_VALUE, outcome));
                    long tick = end == LOST ? 110 : end == RETREATED ? 120 : 125;
                    long mark = end == LOST ? 10 : end == RETREATED ? 0 : 25;
                    verify(done, end, tick, mark, loot, sold);
                    check(done.crew().equals(crew) && done.side() == DISTANT, "wrong survivors");
                    check(done.advance(done.ticket(), Long.MAX_VALUE, outcome) == done
                            && done.takeOver(done.ticket(), Long.MAX_VALUE, SAFE) == done, "reopened settlement");
                    cases++;
                }
            }
        }
        return cases;
    }

    private static void invalid() {
        refused(() -> new Plan(id(0), BATCH, OWNER, false, 100, 10, 25, CREW, BUY, 10));
        refused(() -> new Plan(WORLD, id(0), OWNER, false, 100, 10, 25, CREW, BUY, 10));
        refused(() -> new Plan(WORLD, BATCH, id(0), false, 100, 10, 25, CREW, BUY, 10));
        refused(() -> member(0, 20));
        refused(() -> plan(100, 10, 25, null, BUY, 10));
        refused(() -> new Outcome(java.util.Arrays.asList(member(4, 20), null), 0, HOLD));
        refused(() -> plan(-1, 10, 25, CREW, BUY, 10));
        refused(() -> plan(100, 0, 25, CREW, BUY, 10));
        refused(() -> plan(100, 25, 25, CREW, BUY, 10));
        refused(() -> plan(100, 10, 25, List.of(member(4, 12), member(4, 20)), BUY, 10));
        refused(() -> plan(100, 10, 25, List.of(member(4, 0)), BUY, 10));
        refused(() -> member(4, Float.NaN));
        refused(() -> member(4, Float.POSITIVE_INFINITY));
        refused(() -> member(4, -1));
        var cart = OPEN.cart();
        var market = OPEN.destination();
        refused(() -> load(TRIP, new TradeLedger(KEY, 0, 0, OPEN.source(), new Account(1, 6, 35), market)));
        refused(() -> load(TRIP, new TradeLedger(KEY, 0, 0, OPEN.source(), new Account(0, 5, 34), market)));
        refused(() -> load(TRIP, new TradeLedger(KEY, 0, 0, new Account(4, 10, 5), cart, market)));
        refused(() -> load(TRIP, new TradeLedger(KEY, 0, 0, OPEN.source(), cart, new Account(2, 6, 50))));
        refused(() -> load(TRIP, new TradeLedger(KEY, 0, 0, OPEN.source(), cart, new Account(2, 7, 49))));
        refused(() -> load(TRIP, new TradeLedger(KEY, 0, 7, OPEN.source(), cart, market)));
        var start = load(TRIP, OPEN);
        refused(() -> start.advance(start.ticket(), 110, null));
        refused(() -> start.advance(start.ticket(), 110, new Outcome(CREW, 0, HOLD)));
        refused(() -> start.advance(start.ticket(), 110, new Outcome(CREW, 6, CONTINUE)));
        refused(() -> start.advance(start.ticket(), 110, new Outcome(List.of(member(9, 1)), 2, RETREAT)));
        var gate = start.takeOver(start.ticket(), 110, null);
        var swapped = List.of(member(6, 16), member(5, 18), member(4, 16));
        refused(() -> gate.report(gate.ticket(), 110, new Outcome(swapped, 0, HOLD)));
        refused(() -> gate.report(gate.ticket(), 110, new Outcome(CREW, 6, HOLD)));
        check(gate.report(gate.ticket(), 109, SAFE) == gate && gate.release(gate.ticket(), 109) == gate,
                "backwards scene time");
    }

    private static void corrupt() {
        var input = new ArrayList<>(CREW);
        var start = load(plan(100, 10, 25, input, BUY, 10), OPEN);
        var result = new Outcome(input, 2, CONTINUE);
        input.clear();
        var trip = start.advance(start.ticket(), 112, result);
        var s = trip.snapshot();
        verify(reopen(trip), CLEAR, 112, 12, 2, 0);
        try {
            s.crew().clear();
            throw new AssertionError("mutable crew");
        } catch (UnsupportedOperationException expected) {
            check(s.crew().equals(CREW), "lost crew");
        }
        var held = s.ledger();
        refused(() -> restore(id(77), s));
        refused(() -> restore(WORLD, null));
        refused(() -> new Snapshot(1, TRIP, OPEN, held, DISTANT, CLEAR, 1, 112, 12, null, 2));
        refused(() -> restore(WORLD, new Snapshot(2, TRIP, OPEN, held, DISTANT, CLEAR, 1, 112, 12, CREW, 2)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, held, DISTANT, CLEAR, 0, 112, 12, CREW, 2)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, held, DISTANT, CLEAR, 1, 111, 12, CREW, 2)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, held, DISTANT, ROAD, 1, 109, 9, CREW, 2)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, held, DISTANT, LOST, 1, 110, 10, CREW, 2)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, held, SCENE, RETREATED, 1, 110, 10, CREW, 2)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, held, DISTANT, CLEAR, 1, 112, 12, CREW, 3)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, held, DISTANT, DELIVERED, 1, 125, 25, CREW, 2)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, held, SCENE, CLEAR, Long.MAX_VALUE-1, 112, 12, CREW, 2)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, held, DISTANT, CLEAR, 2, Long.MAX_VALUE, 12, CREW, 2)));
    }

    private static void revisions() {
        var start = load(TRIP, OPEN);
        var loaded = start.ledger();
        var delivered = start.advance(start.ticket(), 125, SAFE).ledger();
        var wounded = List.of(member(4, 0), member(5, 18), member(6, 16));
        var damaged = start.advance(start.ticket(), 110, new Outcome(wounded, 2, CONTINUE)).ledger();
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, loaded, DISTANT, ROAD, 1, 110, 0, CREW, 0)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, loaded, SCENE, CLEAR, 1, 110, 10, CREW, 0)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, loaded, DISTANT, INTERCEPTED, 1, 110, 10, CREW, 0)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, delivered, DISTANT, DELIVERED, 1, 126, 25, CREW, 0)));
        refused(() -> restore(WORLD, new Snapshot(1, TRIP, OPEN, damaged, DISTANT, INTERCEPTED, 2, 110, 10, wounded, 2)));
        var gate = reopen(start.takeOver(start.ticket(), 110, null));
        var away = reopen(gate.release(gate.ticket(), 110));
        check(away.revision() == 2 && away.stage() == INTERCEPTED, "rejected exact handoff");
        var decided = reopen(gate.report(gate.ticket(), 110, SAFE));
        check(decided.revision() == 2 && decided.stage() == CLEAR, "rejected immediate decision");
        var delayed = reopen(decided.release(decided.ticket(), 111));
        verify(delayed, CLEAR, 111, 10, 0, 0);
        var rejoined = reopen(start.takeOver(start.ticket(), 111, new Outcome(wounded, 2, CONTINUE)));
        check(rejoined.revision() == 1 && rejoined.side() == SCENE && rejoined.crew().equals(wounded),
                "rejected first takeover beyond the gate");
    }

    private static Snapshot revisionTwo(BridgeConsignment trip) {
        var s = trip.snapshot();
        return new Snapshot(s.version(), s.plan(), s.opening(), s.ledger(), s.side(), s.stage(),
                2, s.time(), s.progress(), s.crew(), s.stolen());
    }

    private static void singleStepLegs() {
        for (var decision : List.of(CONTINUE, RETREAT)) {
            var outcome = new Outcome(CREW, 1, decision);
            var start = load(plan(100, 1, 2, CREW, BUY, 10), OPEN);
            var gate = reopen(start.advance(start.ticket(), 101, outcome));
            check(gate.revision() == 1 && gate.stage() == (decision == RETREAT ? RETURNING : CLEAR),
                    "first remote decision");
            refused(() -> restore(WORLD, revisionTwo(gate)));
            var viewed = start.takeOver(start.ticket(), 101, null);
            var decided = viewed.report(viewed.ticket(), 101, outcome);
            var away = reopen(decided.release(decided.ticket(), 101));
            check(away.revision() == 3 && away.stage() == gate.stage(), "lost local gate decision");
            var onTime = reopen(gate.advance(gate.ticket(), 102, null));
            check(onTime.revision() == 2 && onTime.time() == 102, "rejected prompt finish");
            long end = decision == RETREAT ? 0 : 2;
            var delayed = reopen(decided.move(decided.ticket(), 103, end));
            check(delayed.revision() == 3 && delayed.time() == 103 && delayed.stage() == onTime.stage(),
                    "rejected scene wait");
            refused(() -> restore(WORLD, revisionTwo(delayed)));

            // A longer last leg allows the first takeover strictly beyond
            // the gate, followed by one delayed arrival report.
            var longer = load(plan(100, 2, 4, CREW, BUY, 10), OPEN);
            var entered = longer.takeOver(longer.ticket(), 103, outcome);
            var stopped = reopen(entered.move(entered.ticket(), 105, decision == RETREAT ? 0 : 4));
            check(stopped.revision() == 2 && stopped.stage() == delayed.stage() && stopped.time() == 105,
                    "rejected valid late finish");
        }
    }

    private static void paths(boolean woods) {
        var path = EscortTrail.route(woods);
        var plan = new Plan(WORLD, BATCH, OWNER, woods, 100, 1500, 2400, CREW, BUY, 10);
        check(plan.metres(0) == 0 && plan.metres(2400) == path.length(), "wrong path");
        check(path.at(plan.metres(0)).equals(EscortTrail.START)
                && path.at(plan.metres(2400)).equals(EscortTrail.END), "wrong endpoints");
        for (int step = 1; step < 2400; step++) {
            double mark = plan.metres(step);
            check(plan.progress(mark, false) == step && plan.progress(mark, true) == step, "quantised twice");
            check(plan.progress(Math.nextDown(mark), false) == step - 1
                    && plan.progress(Math.nextUp(mark), true) == step + 1, "skipped a partial step");
        }
        refused(() -> plan.progress(Double.NaN, false));
        refused(() -> plan.progress(Math.nextUp(path.length()), true));
        refused(() -> plan.progress(-.001, false));
        var start = load(plan, OPEN);
        var seen = start.takeOver(start.ticket(), 100, null);
        var gate = seen.moveMetres(seen.ticket(), 1600, plan.metres(1500));
        var back = gate.report(gate.ticket(), 1600, new Outcome(CREW, 1, RETREAT));
        var wait = back.moveMetres(back.ticket(), 4900, back.metres());
        check(wait.stage() == RETURNING && wait.progress() == 1500 && wait.time() == 4900, "waiting made progress");
        var almost = reopen(wait.moveMetres(wait.ticket(), 6400, Math.nextUp(0.0)));
        check(almost.stage() == RETURNING && almost.progress() == 1, "retreated early");
        var home = reopen(almost.moveMetres(almost.ticket(), 6401, 0));
        check(home.stage() == RETREATED && home.metres() == 0 && home.ledger().cart().units() == 4
                && home.sold() == 0 && home.plan().woods() == woods, "sold while returning");
        var clear = gate.report(gate.ticket(), 1600, SAFE);
        var near = clear.moveMetres(clear.ticket(), 2500, Math.nextDown(path.length()));
        check(near.stage() == CLEAR && near.progress() == 2399, "delivered early");
        var at = near.moveMetres(near.ticket(), 2501, path.length());
        check(at.stage() == DELIVERED && at.sold() == 5, "not delivered at warehouse");
    }

    // Use the real path geometry and a fixed blocked interval. The driver
    // confirms marks here. Actual feet and collisions belong to the live scene.
    private static void verifiedSteps(boolean woods, Decision decision) {
        var path = EscortTrail.route(woods);
        int duration = woods ? 2044 : 1810;
        var plan = new Plan(WORLD, BATCH, OWNER, woods, 100, 1500, duration, CREW, BUY, 10);
        var initial = load(plan, OPEN);
        var trip = initial.takeOver(initial.ticket(), 100, null);
        long now = 100;
        for (int n = 0; n < (decision == RETREAT ? 3000 : duration); n++) {
            boolean back = trip.stage() == RETURNING;
            long next = trip.progress() + (back ? -1 : 1);
            double mark = plan.metres(next);
            var point = path.at(mark);
            if (next == 2) {
                // At step 2 on both paths, project(at(mark)) can land one
                // rounding unit below the intended step. It is a measurement,
                // not evidence that the physical target has been reached.
                double projected = path.project(point.x(), point.z(), trip.metres());
                if (!back && projected < mark) check(plan.progress(projected, false) == 1, "rounded up");
                var stopped = trip.move(trip.ticket(), now += 7, trip.progress());
                check(stopped.progress() == trip.progress() && stopped.time() == now, "ignored obstacle");
                trip = reopen(stopped);
            }
            trip = trip.move(trip.ticket(), ++now, next);
            check(trip.progress() == next && trip.metres() == mark && path.at(trip.metres()).equals(point),
                    "lost verified step");
            if (trip.stage() == INTERCEPTED) {
                trip = reopen(trip.report(trip.ticket(), now, new Outcome(CREW, 1, decision)));
                check(trip.metres() == mark && trip.plan().batch().equals(BATCH), "moved or replaced at gate");
            }
        }
        check(trip.stage() == (decision == RETREAT ? RETREATED : DELIVERED)
                && trip.sold() == (decision == RETREAT ? 0 : 4) && trip.time() == now, "wrong terminus");
    }

    private static void limits() {
        long max = Long.MAX_VALUE;
        long steps = 1L << 51;
        refused(() -> plan(0, 1, steps + 1, CREW, BUY, 10));
        for (boolean woods : new boolean[]{false, true}) {
            var edge = new Plan(WORLD, BATCH, OWNER, woods, 0, 1, steps, CREW, BUY, 10);
            for (long i : new long[]{1, steps / 2, steps - 2, steps - 1}) {
                double mark = edge.metres(i);
                check(mark < edge.metres(i + 1) && edge.progress(mark, false) == i
                        && edge.progress(mark, true) == i, "ambiguous adjacent positions");
            }
        }
        refused(() -> plan(max - 24, 10, 25, CREW, BUY, 10));
        refused(() -> plan(max - 25, 13, 25, CREW, BUY, 10));
        refused(() -> plan(100, 10, 25, CREW, new Quote(KEY, max, 0, BUY_AT_SOURCE, 5, 7), 10));
        refused(() -> plan(100, 10, 25, CREW, new Quote(KEY, 7, max-1, BUY_AT_SOURCE, 5, 7), 10));
        refused(() -> load(plan(100, 10, 25, CREW, BUY, max), OPEN));
        refused(() -> load(TRIP, new TradeLedger(KEY, 0, 0, new Account(9, 10, max), OPEN.cart(), OPEN.destination())));
        refused(() -> load(TRIP, new TradeLedger(KEY, 0, 0, OPEN.source(), new Account(0, 5, max), OPEN.destination())));
        var finalBuy = new Quote(KEY, max - 1, max - 2, BUY_AT_SOURCE, 5, 7);
        var opening = new TradeLedger(KEY, max - 2, max - 2, OPEN.source(), OPEN.cart(), OPEN.destination());
        var last = load(plan(max - 25, 10, 25, CREW, finalBuy, 10), opening);
        var scene = last.takeOver(last.ticket(), max - 25, null);
        check(scene.move(scene.ticket(), max - 24, 0) == scene, "stop left no time to finish");
        var back = scene.release(scene.ticket(), max - 25);
        var end = reopen(back.advance(back.ticket(), max, SAFE));
        check(end.time() == max && end.ledger().lastEvent() == max && end.ledger().revision() == max
                && end.sold() == 5 && end.stage() == DELIVERED, "last legal delivery");
    }

    public static void main(String[] args) {
        thresholds();
        handoff();
        invalid();
        corrupt();
        revisions();
        singleStepLegs();
        for (boolean woods : new boolean[]{false, true}) {
            paths(woods);
            verifiedSteps(woods, CONTINUE);
            verifiedSteps(woods, RETREAT);
        }
        limits();
        System.out.println("BridgeConsignmentCheck OK: " + matrix()
                + " reload cuts, two real routes both ways, handoff, losses, stale and corrupt inputs, overflow");
    }
}
