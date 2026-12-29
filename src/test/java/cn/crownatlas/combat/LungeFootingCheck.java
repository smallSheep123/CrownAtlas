package cn.crownatlas.combat;

import cn.crownatlas.combat.LungeFooting.Span;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class LungeFootingCheck {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void reject(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Accepted invalid footing");
        } catch (IllegalArgumentException | NullPointerException expected) {
            // Invalid input cannot be treated as a usable route.
        }
    }

    /** Independent check: visit every centre and every unit of the sole on a tiny board. */
    private static boolean walk(int floor, int half, int forward, int back) {
        for (int centre = -back; centre <= forward; centre++) {
            for (int cell = centre - half; cell < centre + half; cell++) {
                if (cell < -5 || cell >= 5 || (floor & (1 << (cell + 5))) == 0) return false;
            }
        }
        return true;
    }

    private static int exhaustive() {
        int cases = 0;
        for (int floor = 0; floor < 1024; floor++) {
            var spans = new ArrayList<Span>();
            for (int cell = -5; cell < 5; cell++) {
                if ((floor & (1 << (cell + 5))) != 0) spans.add(new Span(cell, cell + 1));
            }
            var reverse = new ArrayList<>(spans);
            Collections.reverse(reverse);
            for (int half = 1; half <= 3; half++) {
                for (int front = 0; front <= 5; front++) {
                    for (int back = 0; back <= 5; back++) {
                        boolean expected = walk(floor, half, front, back);
                        var attack = new LungeFooting(half, front, back);
                        check(attack.supported(spans) == expected);
                        var copy = new LungeFooting(attack.halfLength(), attack.advance(), attack.retreat());
                        check(copy.supported(reverse) == expected);
                        cases++;
                    }
                }
            }
        }
        return cases;
    }

    public static void main(String[] args) {
        var swing = new LungeFooting(300, 1874, 200);
        check(!swing.supported(List.of()));
        check(swing.supported(List.of(new Span(-500, 2174))));
        check(swing.supported(List.of(new Span(-501, 2175))));
        check(!swing.supported(List.of(new Span(-499, 2174))));
        check(!swing.supported(List.of(new Span(-500, 2173))));
        check(!swing.supported(List.of(new Span(-500, 700), new Span(701, 2174))));
        check(!swing.supported(List.of(new Span(-500, 700), new Span(1574, 2174))));
        check(swing.supported(List.of(new Span(700, 2174), new Span(-500, 700))));
        var ranges = new ArrayList<>(List.of(new Span(700, 2174), new Span(-900, 800),
                new Span(-400, -2), new Span(-900, 800), new Span(-5000, -3000)));
        var untouched = List.copyOf(ranges);
        check(swing.supported(ranges) && swing.supported(ranges) && untouched.equals(ranges));

        var stationary = new LungeFooting(300, 0, 0);
        check(stationary.supported(List.of(new Span(-300, 300))));
        check(!stationary.supported(List.of(new Span(-300, 0), new Span(1, 300))));
        var longStep = new LungeFooting(1, Long.MAX_VALUE - 1, Long.MAX_VALUE - 1);
        check(longStep.supported(List.of(new Span(Long.MIN_VALUE, 0), new Span(0, Long.MAX_VALUE))));
        check(!longStep.supported(List.of(new Span(Long.MIN_VALUE, Long.MAX_VALUE - 1))));
        check(!longStep.supported(List.of(new Span(Long.MIN_VALUE + 2, Long.MAX_VALUE))));
        reject(() -> new Span(0, 0));
        reject(() -> new Span(2, -1));
        reject(() -> new LungeFooting(0, 1, 1));
        reject(() -> new LungeFooting(-1, 0, 0));
        reject(() -> new LungeFooting(1, -1, 0));
        reject(() -> new LungeFooting(1, 0, -1));
        reject(() -> new LungeFooting(1, Long.MAX_VALUE, 0));
        reject(() -> new LungeFooting(1, 0, Long.MAX_VALUE));
        reject(() -> swing.supported(null));
        reject(() -> swing.supported(Arrays.asList(new Span(-9999, 9999), null)));

        int cases = exhaustive();
        check(cases == 110592);
        System.out.println("LungeFooting OK: " + cases + " surfaces and moves, seams, limits and replay");
    }
}
