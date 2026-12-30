package cn.crownatlas.combat;

import java.util.Optional;
import java.util.UUID;

import cn.crownatlas.combat.LastSight.Feet;
import cn.crownatlas.combat.LastSight.Intent;
import cn.crownatlas.combat.LastSight.Life;
import cn.crownatlas.combat.LastSight.Mark;
import cn.crownatlas.combat.LastSight.Obscured;
import cn.crownatlas.combat.LastSight.Stop;
import cn.crownatlas.combat.LastSight.Visible;

public final class LastSightCheck {
    private static final Life GUARD = new Life(new UUID(8, 1), 1);
    private static final Life PLAYER = new Life(new UUID(8, 2), 1);
    private static final Life OTHER = new Life(new UUID(8, 3), 1);
    private static final Feet CORNER = new Feet(-4.5, 67, -18.875);
    private static final Feet YARD = new Feet(3.5, 65.5, -22);
    private static final Visible SEEN = new Visible(PLAYER, CORNER, 20);
    private static final Obscured LOST = new Obscured(PLAYER);

    private LastSightCheck() {}

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static void invalid(Runnable call) {
        try {
            call.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Bad observation accepted");
    }

    private static LastSight reload(LastSight state) {
        var mark = state.mark().map(m -> {
            var seen = m.sighting();
            var p = seen.feet();
            return new Mark(new Visible(seen.target(), new Feet(p.x(), p.y(), p.z()), seen.keepTicks()), m.seenAt());
        });
        return new LastSight(state.observer(), state.sequence(), state.tick(), mark);
    }

    public static void main(String[] args) {
        LastSight idle = LastSight.idle(GUARD);
        check(idle.sample(GUARD, 1, 0, LOST).intent() == Intent.DISENGAGE);
        var entry = idle.sample(GUARD, 1, 100, SEEN);
        check(entry.intent() == Intent.IN_VIEW);
        var first = entry.after();
        var turn = first.sample(GUARD, 2, 101, LOST);
        check(turn.intent() == Intent.CHECK_POINT);
        check(turn.after().mark().orElseThrow().equals(new Mark(SEEN, 100)));
        var old = reload(turn.after());
        check(old.equals(turn.after()));
        var delayed = old.sample(GUARD, 1, 119, new Visible(PLAYER, YARD, 400));
        check(delayed.intent() == Intent.IGNORE && delayed.after() == old);
        var replay = old.sample(GUARD, 2, 101, SEEN);
        check(replay.intent() == Intent.IGNORE && replay.after() == old);
        check(old.sample(new Life(GUARD.id(), 2), 3, 102, SEEN).intent() == Intent.IGNORE);
        check(old.sample(OTHER, 3, 102, SEEN).after() == old);

        var last = old.sample(GUARD, 3, 119, LOST);
        check(last.intent() == Intent.CHECK_POINT && last.after().mark().equals(first.mark()));
        var expired = reload(last.after()).sample(GUARD, 4, 120, LOST);
        check(expired.intent() == Intent.DISENGAGE && expired.after().mark().isEmpty());
        check(old.sample(GUARD, 3, 121, LOST).intent() == Intent.DISENGAGE);
        var back = expired.after().sample(GUARD, 5, 120, new Visible(PLAYER, YARD, 2));
        check(back.intent() == Intent.IN_VIEW);
        check(back.after().mark().orElseThrow().sighting().feet().equals(YARD));
        check(back.after().sample(GUARD, 6, 122, LOST).intent() == Intent.DISENGAGE);
        invalidation(first);
        invalidData(first);
        retention();
        System.out.println("LastSightCheck OK: 128 durations, interrupted search, reappearance, identity and reload");
    }

    private static void invalidation(LastSight first) {
        for (Stop reason : Stop.values()) {
            var drop = first.sample(GUARD, 2, 100, reason);
            check(drop.intent() == Intent.DISENGAGE && drop.after().mark().isEmpty());
            var safe = reload(drop.after());
            check(safe.sample(GUARD, 1, 100, SEEN).after() == safe);
            check(safe.sample(GUARD, 3, 101, LOST).intent() == Intent.DISENGAGE);
        }
        for (Life stranger : new Life[]{new Life(PLAYER.id(), 2), OTHER}) {
            var switched = first.sample(GUARD, 2, 101, new Obscured(stranger));
            check(switched.intent() == Intent.DISENGAGE && switched.after().mark().isEmpty());
            var next = first.sample(GUARD, 2, 101, new Visible(stranger, YARD, 5));
            check(next.after().mark().orElseThrow().sighting().target().equals(stranger));
            check(next.after().sample(GUARD, 3, 101, LOST).intent() == Intent.DISENGAGE);
        }
    }

    private static void invalidData(LastSight first) {
        invalid(() -> new Life(PLAYER.id(), 0));
        invalid(() -> new Feet(0, Double.NaN, 0));
        invalid(() -> new Feet(Double.POSITIVE_INFINITY, 0, 0));
        invalid(() -> new Visible(PLAYER, CORNER, 0));
        invalid(() -> new Mark(SEEN, -1));
        invalid(() -> new LastSight(GUARD, 0, 100, first.mark()));
        invalid(() -> new LastSight(GUARD, 1, 99, first.mark()));
        invalid(() -> new LastSight(GUARD, 2, 120, first.mark()));
        invalid(() -> new LastSight(PLAYER, 1, 100, first.mark()));
        invalid(() -> first.sample(GUARD, 2, 100, new Visible(GUARD, CORNER, 3)));
        invalid(() -> first.sample(GUARD, 2, 99, LOST));
        invalid(() -> first.sample(GUARD, 3, 100, LOST));
    }

    private static void retention() {
        for (int duration = 1; duration <= 128; duration++) {
            var sighting = new Visible(PLAYER, CORNER, duration);
            var state = LastSight.idle(GUARD).sample(GUARD, 1, 0, sighting).after();
            int remaining = duration;
            for (int tick = 0; tick <= duration + 1; tick++) {
                var step = reload(state).sample(GUARD, tick + 2, tick, LOST);
                check(step.intent() == (remaining > 0 ? Intent.CHECK_POINT : Intent.DISENGAGE));
                state = step.after();
                check(state.mark().isPresent() == (remaining-- > 0));
                check(state.sample(GUARD, tick + 2, tick, sighting).after() == state);
            }
        }
        var latest = LastSight.idle(GUARD).sample(GUARD, 1, Long.MAX_VALUE - 19, SEEN).after();
        check(latest.sample(GUARD, 2, Long.MAX_VALUE, LOST).intent() == Intent.CHECK_POINT);
        check(new LastSight(GUARD, Long.MAX_VALUE, Long.MAX_VALUE, Optional.empty())
                .sample(GUARD, 0, 0, SEEN).intent() == Intent.IGNORE);
    }
}
