package cn.crownatlas.combat;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import cn.crownatlas.combat.ArcherSpacing.Frame;
import cn.crownatlas.combat.ArcherSpacing.Hands;
import cn.crownatlas.combat.ArcherSpacing.Intent;
import cn.crownatlas.combat.ArcherSpacing.Profile;
import cn.crownatlas.combat.ArcherSpacing.Range;
import cn.crownatlas.combat.ArcherSpacing.Sight;
import cn.crownatlas.combat.ArcherSpacing.Target;
import cn.crownatlas.combat.ArcherSpacing.Track;
import cn.crownatlas.combat.ArcherSpacing.Way;

public final class ArcherSpacingCheck {
    private static final Target FOE = new Target(new UUID(7, 3), 1);
    private static final Profile TEST = new Profile(2, 4, 6, 14, 16);
    private static final Set<Way> BOTH = Set.of(Way.BACK, Way.FORWARD);

    private ArcherSpacingCheck() {}

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static void reject(Runnable attempt) {
        try {
            attempt.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Invalid spacing accepted");
    }

    private static Frame frame(double distance, Hands hands) {
        return new Frame(Optional.of(new Sight(FOE, distance, true)), hands, true, BOTH);
    }

    private static ArcherSpacing step(ArcherSpacing state, long now, Frame sample, Intent expected) {
        var decision = state.observe(now, TEST, sample);
        if (decision.intent() != expected) throw new AssertionError(now + " expected " + expected + ", got " + decision);
        var after = decision.after();
        var saved = after.track().map(t -> new Track(t.target(), t.range(), t.seenSince(),
                t.aimingSince(), t.drawRequested()));
        var copy = new ArcherSpacing(now, saved);
        check(copy.equals(after));
        var retry = copy.observe(now, TEST, frame(1, Hands.DRAWING));
        check(retry.intent() == Intent.IGNORE && retry.after() == copy);
        return copy;
    }

    private static ArcherSpacing ready(double distance) {
        var first = step(ArcherSpacing.idle(), 0, frame(distance, Hands.FREE), Intent.WAIT);
        return step(first, 1, frame(distance, Hands.FREE), Intent.WAIT);
    }

    public static void main(String[] args) {
        rush();
        retreatingTarget();
        invalidation();
        safety();
        delays();
        badInputs();
        System.out.println("ArcherSpacingCheck OK: 128 delays, spacing thresholds, interrupted draws and reload");
    }

    private static void rush() {
        var bow = step(ready(10), 2, frame(10, Hands.FREE), Intent.DRAW);
        bow = step(bow, 3, frame(Math.nextUp(4.0), Hands.DRAWING), Intent.KEEP_DRAWING);
        bow = step(bow, 4, frame(4, Hands.DRAWING), Intent.LOWER);
        bow = step(bow, 5, frame(3.9, Hands.BUSY), Intent.WAIT);
        bow = step(bow, 6, frame(4.1, Hands.FREE), Intent.RETREAT);
        bow = step(bow, 7, frame(Math.nextDown(6.0), Hands.FREE), Intent.RETREAT);
        bow = step(bow, 8, frame(6, Hands.FREE), Intent.WAIT);
        bow = step(bow, 9, frame(5.9, Hands.FREE), Intent.WAIT);
        bow = step(bow, 10, frame(5.7, Hands.FREE), Intent.DRAW);
        check(bow.track().orElseThrow().seenSince() == 0);
    }

    private static void retreatingTarget() {
        var bow = step(ready(16), 2, frame(16, Hands.FREE), Intent.DRAW);
        bow = step(bow, 3, frame(Math.nextUp(16.0), Hands.DRAWING), Intent.LOWER);
        bow = step(bow, 4, frame(15.9, Hands.FREE), Intent.APPROACH);
        bow = step(bow, 5, frame(Math.nextUp(14.0), Hands.FREE), Intent.APPROACH);
        bow = step(bow, 6, frame(14, Hands.FREE), Intent.WAIT);
        bow = step(bow, 7, frame(14.1, Hands.FREE), Intent.WAIT);
        step(bow, 8, frame(14.2, Hands.FREE), Intent.DRAW);
        step(ready(20), 2, frame(3, Hands.FREE), Intent.RETREAT);
        step(ready(3), 2, frame(20, Hands.FREE), Intent.APPROACH);
    }

    private static void invalidation() {
        var free = frame(9, Hands.FREE);
        var drawn = frame(9, Hands.DRAWING);
        var bow = step(ready(9), 2, free, Intent.DRAW);
        check(bow.observe(1, TEST, drawn).after() == bow);
        var lost = step(bow, 3, new Frame(Optional.empty(), Hands.DRAWING, true, BOTH), Intent.LOWER);
        check(lost.track().isEmpty());
        step(lost, 4, drawn, Intent.LOWER);
        step(bow, 4, drawn, Intent.LOWER);
        step(bow, 3, new Frame(drawn.sight(), Hands.DRAWING, false, BOTH), Intent.LOWER);
        var blocked = new Frame(Optional.of(new Sight(FOE, 9, false)), Hands.DRAWING, true, BOTH);
        step(bow, 3, blocked, Intent.LOWER);
        for (Target target : new Target[]{new Target(FOE.id(), 2), new Target(new UUID(7, 4), 1)}) {
            var switched = new Frame(Optional.of(new Sight(target, 9, true)), Hands.DRAWING, true, BOTH);
            var updated = step(bow, 3, switched, Intent.LOWER);
            check(updated.track().orElseThrow().seenSince() == 3);
        }
        var denied = step(bow, 3, free, Intent.WAIT);
        denied = step(denied, 4, free, Intent.WAIT);
        step(denied, 5, free, Intent.DRAW);
        step(new ArcherSpacing(2, Optional.empty()), 3, drawn, Intent.LOWER);
        step(ready(9), 4, free, Intent.WAIT);
    }

    private static void safety() {
        var mutable = EnumSet.of(Way.FORWARD);
        var edge = new Frame(frame(2, Hands.FREE).sight(), Hands.FREE, true, mutable);
        mutable.add(Way.BACK);
        step(ready(2), 2, edge, Intent.WAIT);
        step(ready(21), 2, new Frame(frame(21, Hands.FREE).sight(), Hands.FREE, true, Set.of()), Intent.WAIT);
        step(ready(21), 2, new Frame(frame(21, Hands.FREE).sight(), Hands.FREE, false, BOTH), Intent.WAIT);
        var obstructed = new Frame(Optional.of(new Sight(FOE, 8, false)), Hands.FREE, true, BOTH);
        var bow = step(ready(8), 2, obstructed, Intent.WAIT);
        bow = step(bow, 3, frame(8, Hands.FREE), Intent.WAIT);
        bow = step(bow, 4, frame(8, Hands.BUSY), Intent.WAIT);
        bow = step(bow, 5, frame(8, Hands.FREE), Intent.WAIT);
        check(bow.track().orElseThrow().aimingSince() == 5);
    }

    private static void delays() {
        for (int delay = 1; delay <= 128; delay++) {
            var profile = new Profile(delay, 4, 6, 14, 16);
            var bow = ArcherSpacing.idle();
            for (int sample = 0; sample <= delay; sample++) {
                var result = bow.observe(Long.MAX_VALUE - delay + sample, profile, frame(10, Hands.FREE));
                check(result.intent() == (sample == delay ? Intent.DRAW : Intent.WAIT));
                bow = result.after();
            }
        }
    }

    private static void badInputs() {
        reject(() -> new Profile(0, 4, 6, 14, 16));
        reject(() -> new Profile(2, 4, 4, 14, 16));
        reject(() -> new Profile(2, 4, 7, 6, 16));
        reject(() -> new Profile(2, 4, 6, 14, Double.POSITIVE_INFINITY));
        reject(() -> new Sight(FOE, Double.NaN, true));
        reject(() -> new Sight(FOE, -1, true));
        reject(() -> new Target(FOE.id(), 0));
        reject(() -> new Track(FOE, Range.TOO_CLOSE, 2, 2, false));
        reject(() -> new Track(FOE, Range.SETTLED, 3, 2, false));
        reject(() -> new Track(FOE, Range.TOO_FAR, 3, -1, true));
        reject(() -> new Track(FOE, Range.SETTLED, 3, 4, true));
        reject(() -> new ArcherSpacing(2, Optional.of(new Track(FOE, Range.SETTLED, 1, 3, false))));
        reject(() -> ArcherSpacing.idle().observe(-1, TEST, frame(4, Hands.FREE)));
    }
}
