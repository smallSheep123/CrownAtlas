package cn.crownatlas.sluice;

import java.util.Optional;
import java.util.UUID;

import cn.crownatlas.sluice.GaugeLamp.Cover;
import cn.crownatlas.sluice.GaugeLamp.Mark;
import cn.crownatlas.sluice.GaugeLamp.Outcome;
import cn.crownatlas.sluice.GaugeLamp.Use;
import cn.crownatlas.sluice.GaugeLamp.View;

public final class GaugeLampCheck {
    private static final UUID LAMP = new UUID(1, 1);
    private static final UUID READER = new UUID(2, 1);
    private static final UUID VISITOR = new UUID(2, 2);
    private static final Mark EAST = new Mark(READER, "overworld", "east", 1);
    private static final Mark WEST = new Mark(READER, "overworld", "west", 2);

    private GaugeLampCheck() {}

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static void reject(Runnable attempt) {
        try {
            attempt.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Bad input accepted");
    }

    private static Use aim(long sequence, Mark mark) {
        return new Use(LAMP, sequence, 2, 4, Optional.of(new View(mark, mark, 4, Cover.CLEAR_WATER, true)));
    }

    private static GaugeLamp apply(GaugeLamp lamp, Use use, Outcome outcome, long oil, Mark visible) {
        var result = lamp.use(use);
        check(result.outcome() == outcome && result.mark().equals(Optional.ofNullable(visible)));
        var after = result.after();
        check(after.oil() == oil && after.id().equals(lamp.id()));
        if (outcome == Outcome.IGNORED) {
            check(after == lamp);
            return lamp;
        }
        check(after.sequence() == use.sequence());
        var copy = new GaugeLamp(after.id(), after.sequence(), after.oil());
        for (Use retry : new Use[]{use, aim(after.sequence(), WEST)}) {
            var replay = copy.use(retry);
            check(replay.after() == copy && replay.outcome() == Outcome.IGNORED && replay.mark().isEmpty());
        }
        return copy;
    }

    public static void main(String[] args) {
        var lamp = new GaugeLamp(LAMP, 0, 5);
        var first = aim(1, EAST);
        apply(lamp, new Use(VISITOR, 1, 2, 4, first.view()), Outcome.IGNORED, 5, null);
        apply(lamp, aim(2, WEST), Outcome.IGNORED, 5, null);
        lamp = apply(lamp, first, Outcome.READABLE, 3, EAST);
        lamp = apply(lamp, aim(2, WEST), Outcome.READABLE, 1, WEST);
        lamp = apply(lamp, aim(3, WEST), Outcome.INSUFFICIENT, 1, null);
        apply(lamp, first, Outcome.IGNORED, 1, null);
        lamp = apply(lamp, new Use(LAMP, 4, 1, 4, Optional.empty()), Outcome.LIT, 0, null);
        apply(lamp, aim(5, EAST), Outcome.INSUFFICIENT, 0, null);

        int cases = 0;
        for (double distance : new double[]{0, Math.nextDown(4.0), 4, Math.nextUp(4.0)}) {
            for (Cover cover : Cover.values()) {
                for (boolean clear : new boolean[]{true, false}) {
                    for (long oil : new long[]{0, 1, 2, 3}) {
                        var view = new View(EAST, EAST, distance, cover, clear);
                        var use = new Use(LAMP, 1, 2, 4, Optional.of(view));
                        boolean lit = oil >= 2;
                        boolean visible = lit && distance <= 4 && clear && cover == Cover.CLEAR_WATER;
                        var result = visible ? Outcome.READABLE : lit ? Outcome.LIT : Outcome.INSUFFICIENT;
                        apply(new GaugeLamp(LAMP, 0, oil), use, result, lit ? oil - 2 : oil, visible ? EAST : null);
                        cases++;
                    }
                }
            }
        }
        check(cases == 128);
        for (Mark changed : new Mark[]{new Mark(VISITOR, "overworld", "east", 1),
                new Mark(READER, "nether", "east", 1), new Mark(READER, "overworld", "west", 1),
                new Mark(READER, "overworld", "east", 2)}) {
            var view = new View(EAST, changed, 1, Cover.CLEAR_WATER, true);
            apply(new GaugeLamp(LAMP, 0, 2), new Use(LAMP, 1, 2, 4, Optional.of(view)), Outcome.LIT, 0, null);
        }
        long max = Long.MAX_VALUE;
        lamp = apply(new GaugeLamp(LAMP, max - 1, max), new Use(LAMP, max, max, 4, first.view()),
                Outcome.READABLE, 0, EAST);
        apply(lamp, first, Outcome.IGNORED, 0, null);
        badInputs();
        System.out.println("GaugeLampCheck OK: 128 views, fuel, two gates, stale identities, replay and reload");
    }

    private static void badInputs() {
        reject(() -> new GaugeLamp(LAMP, -1, 0));
        reject(() -> new GaugeLamp(LAMP, 0, -1));
        reject(() -> new Use(LAMP, 0, 1, 4, Optional.empty()));
        reject(() -> new Use(LAMP, 1, 0, 4, Optional.empty()));
        reject(() -> new Use(LAMP, 1, 1, 0, Optional.empty()));
        reject(() -> new Mark(READER, "", "east", 0));
        reject(() -> new Mark(READER, "overworld", " ", 0));
        reject(() -> new Mark(READER, "overworld", "east", -1));
        for (double bad : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            reject(() -> new View(EAST, EAST, bad, Cover.CLEAR_WATER, true));
            reject(() -> new Use(LAMP, 1, 1, bad, Optional.empty()));
        }
    }
}
