package cn.crownatlas.combat;

import cn.crownatlas.combat.GuardRhythm.Attempt;
import cn.crownatlas.combat.GuardRhythm.Contact;
import cn.crownatlas.combat.GuardRhythm.History;
import cn.crownatlas.combat.GuardRhythm.Opponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class GuardRhythmCheck {
    private static final Opponent SWORD = new Opponent(new UUID(0, 1), 1, 0);
    private static final Opponent OTHER = new Opponent(new UUID(0, 2), 1, 0);
    private static final Optional<Opponent> FRONT = Optional.of(SWORD);

    private GuardRhythmCheck() {}

    public static void main(String[] args) {
        // All expected times are independent fixtures, in server ticks.
        expect(List.of(), 0, 15);
        expect(List.of(38L), 0, 15, 30);
        expect(List.of(38L, 83L), 0, 15, 30, 45, 60, 75);
        expect(List.of(38L), 0, 15, 30, 52); // Delayed fourth blow lands outside the request.
        expect(List.of(), 0, 15, 30, 38); // Fourth contact already happened.
        expect(List.of(), 0, 12, 24);
        expect(List.of(32L), 0, 13, 26);
        expect(List.of(35L), 0, 14, 28);
        expect(List.of(110L), 0, 39, 78);
        expect(List.of(113L), 0, 40, 80);
        expect(List.of(), 0, 41, 82);
        expect(List.of(39L), 0, 15, 31);
        expect(List.of(39L), 0, 16, 31);
        expect(List.of(), 0, 16, 30);
        expect(List.of(), 0, 14, 30);
        expect(List.of(54L), 0, 13, 29, 45);
        expect(List.of(420L, 465L), 381, 396, 412, 426, 441, 457);
        unevenGap();
        interruptions();
        replay();
        corrupt();
        clockLimit();
        System.out.println("GuardRhythmCheck OK: cadence, feints, interruptions, replay, reload and limits");
    }

    private static GuardRhythm reload(GuardRhythm state) {
        return new GuardRhythm(state.tick(), state.lastNumber(), state.history().map(
                h -> new History(h.opponent(), new ArrayList<>(h.ticks()))));
    }

    private static void expect(List<Long> expected, long... hits) {
        var starts = new ArrayList<Long>();
        var state = GuardRhythm.empty();
        int i = 0;
        for (long t = hits[0]; t <= hits[hits.length - 1] + 45; t++) {
            var event = i < hits.length && t == hits[i]
                    ? Optional.of(new Contact(++i, t, SWORD)) : Optional.<Contact>empty();
            var decision = state.observe(t, FRONT, event, true);
            check(decision.equals(reload(state).observe(t, FRONT, event, true)));
            state = reload(decision.after());
            if (decision.raise().isPresent()) {
                Attempt attempt = decision.raise().orElseThrow();
                check(attempt.opponent().equals(SWORD) && attempt.number() == i);
                check(attempt.start() == t && (attempt.through() == t + 8 || attempt.through() == t + 9));
                check(state.history().isEmpty());
                starts.add(t);
            }
            var duplicate = state.observe(t, FRONT, event, true);
            check(duplicate.after() == state && duplicate.raise().isEmpty());
        }
        if (!starts.equals(expected)) throw new AssertionError(starts + " expected " + expected);
        check(state.history().isEmpty());
    }

    private static void unevenGap() {
        // In the recorded run, the fourth contact followed at tick 447.
        for (var times : List.of(List.of(387L, 406L, 426L), List.of(387L, 407L, 426L))) {
            var state = new GuardRhythm(437, 3, Optional.of(new History(SWORD, times)));
            var attempt = state.observe(438, FRONT, Optional.empty(), true).raise().orElseThrow();
            check(attempt.start() == 438 && attempt.through() == 447);
        }
    }

    private static GuardRhythm pending() {
        return new GuardRhythm(37, 3, Optional.of(new History(SWORD, List.of(0L, 15L, 30L))));
    }

    private static void interruptions() {
        var original = pending();
        var attempt = original.observe(38, FRONT, Optional.empty(), true).raise().orElseThrow();
        check(attempt.through() == 46 && attempt.start() == 38);
        for (var changed : List.of(Optional.<Opponent>empty(), Optional.of(OTHER),
                Optional.of(new Opponent(SWORD.id(), 2, 0)), Optional.of(new Opponent(SWORD.id(), 1, 1)))) {
            var d = original.observe(38, changed, Optional.empty(), true);
            check(d.raise().isEmpty() && d.after().history().isEmpty());
            check(d.after().observe(39, FRONT, Optional.empty(), true).raise().isEmpty());
        }
        var busy = original.observe(38, FRONT, Optional.empty(), false);
        check(busy.raise().isEmpty() && busy.after().history().isEmpty());
        check(reload(busy.after()).observe(39, FRONT, Optional.empty(), true).raise().isEmpty());
        var gap = original.observe(39, FRONT, Optional.empty(), true);
        check(gap.raise().isEmpty() && gap.after().history().isEmpty());
        var different = original.observe(38, FRONT, Optional.of(new Contact(4, 38, OTHER)), true);
        check(different.raise().isEmpty() && different.after().lastNumber() == 4);
        check(different.after().history().isEmpty());
        var unseen = original.observe(38, Optional.empty(), Optional.of(new Contact(4, 38, SWORD)), true);
        check(unseen.after().lastNumber() == 4 && unseen.after().history().isEmpty());
        var before = new GuardRhythm(30, 3, original.history());
        var lost = before.observe(31, Optional.empty(), Optional.empty(), true).after();
        for (int tick = 32; tick < 80; tick++) {
            var step = lost.observe(tick, FRONT, Optional.empty(), true);
            check(step.raise().isEmpty());
            lost = step.after();
        }
    }

    private static void replay() {
        var ready = pending();
        var late = ready.observe(36, Optional.empty(), Optional.empty(), false);
        check(late.raise().isEmpty() && late.after() == ready);
        var old = Optional.of(new Contact(3, 30, SWORD));
        var started = ready.observe(38, FRONT, old, true);
        check(started.raise().isPresent());
        check(started.equals(ready.observe(38, FRONT, Optional.of(new Contact(1, 38, OTHER)), true)));
        check(started.equals(ready.observe(38, FRONT, Optional.of(new Contact(4, 37, SWORD)), true)));
        var replayed = reload(started.after()).observe(39, FRONT, old, true);
        check(replayed.raise().isEmpty() && replayed.after().history().isEmpty());
        check(replayed.after().lastNumber() == 3);
    }

    private static void corrupt() {
        var input = new ArrayList<>(List.of(15L, 30L));
        var h = new History(SWORD, input);
        input.clear();
        check(h.ticks().size() == 2);
        try {
            h.ticks().add(45L);
            throw new AssertionError("history escaped");
        } catch (UnsupportedOperationException expected) {
            // Defensive copy is also read-only.
        }
        reject(() -> new Opponent(SWORD.id(), 0, -1));
        reject(() -> new Contact(0, 0, SWORD));
        reject(() -> new Contact(1, -1, SWORD));
        reject(() -> new History(SWORD, List.of()));
        reject(() -> new History(SWORD, List.of(0L, 0L)));
        reject(() -> new History(SWORD, List.of(0L, 20L, 38L)));
        reject(() -> new History(SWORD, List.of(0L, 15L, 30L, 45L)));
        reject(() -> new History(SWORD, List.of(Long.MAX_VALUE, Long.MIN_VALUE + 14)));
        reject(() -> new GuardRhythm(-1, 1, Optional.empty()));
        reject(() -> new GuardRhythm(30, 1, Optional.of(h)));
        reject(() -> new GuardRhythm(29, 2, Optional.of(h)));
        reject(() -> new GuardRhythm(70, 2, Optional.of(h)));
        reject(() -> new GuardRhythm(38, 3, pending().history()));
        reject(() -> pending().observe(-1, FRONT, Optional.empty(), true));
        reject(() -> pending().observe(38, FRONT, Optional.of(new Contact(4, 39, SWORD)), true));
    }

    private static void clockLimit() {
        long end = Long.MAX_VALUE;
        var h = new History(SWORD, List.of(end - 46, end - 31, end - 16));
        var state = new GuardRhythm(end - 9, 3, Optional.of(h));
        check(state.observe(end - 8, FRONT, Optional.empty(), true).raise().orElseThrow().through() == end);
        var later = new History(SWORD, List.of(end - 45, end - 30, end - 15));
        var expired = new GuardRhythm(end - 8, 3, Optional.of(later))
                .observe(end - 7, FRONT, Optional.empty(), true);
        check(expired.raise().isEmpty() && expired.after().history().isEmpty());
        var uneven = new History(SWORD, List.of(end - 47, end - 31, end - 16));
        var noRoom = new GuardRhythm(end - 9, 3, Optional.of(uneven));
        check(noRoom.observe(end - 8, FRONT, Optional.empty(), true).raise().isEmpty());
        reject(() -> new Attempt(SWORD, 3, end - 7, end));
        reject(() -> new Attempt(SWORD, 3, end - 8, Long.MIN_VALUE));
        reject(() -> new Attempt(SWORD, 3, 38, 48));
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static void reject(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("accepted invalid state");
    }
}
