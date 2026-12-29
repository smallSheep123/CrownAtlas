package cn.crownatlas.recall;

import java.math.BigInteger;

public final class RecallBudgetCheck {
    // Literal pairs and expected ticks from the design examples at f60e9331, no file dependency.
    private static final long[][] CASES = {
        {0, 0, 12_000}, {1, 0, 12_001}, {3_000, 1_000, 16_000},
        {12_000, 0, 24_000}, {16_000, 500, 28_500}, {23_999, 0, 35_999},
        {24_000, 0, 36_000}, {24_001, 0, 36_002}, {24_002, 0, 36_003},
        {40_001, 0, 60_002}, {40_001, 2_000, 62_002},
        {600_000_000, 100_000_000, 1_000_000_000}
    };

    public static void main(String[] args) {
        for (long[] row : CASES) {
            expect(row[2], RecallBudget.ticks(row[0], row[1]));
            // Reconstruct duration inputs as after loading them from a server record.
            long t = Long.parseLong(Long.toString(row[0]));
            long r = Long.parseLong(Long.toString(row[1]));
            expect(row[2], RecallBudget.ticks(t, r));
        }

        expect(0, RecallBudget.netWait(0, 0));
        expect(9, RecallBudget.netWait(10, 1));
        expect(1, RecallBudget.netWait(10, 9));
        expect(0, RecallBudget.netWait(10, 10));
        // [0,6) captured and [4,8) incapacitated. The server supplies the union length 8.
        expect(36_004, RecallBudget.ticks(24_001, RecallBudget.netWait(10, 8)));
        reject(IllegalArgumentException.class, () -> RecallBudget.netWait(-1, 0));
        reject(IllegalArgumentException.class, () -> RecallBudget.netWait(10, -1));
        reject(IllegalArgumentException.class, () -> RecallBudget.netWait(10, 11));
        reject(IllegalArgumentException.class, () -> RecallBudget.ticks(-1, 0));
        reject(IllegalArgumentException.class, () -> RecallBudget.ticks(1, Long.MIN_VALUE));

        // Independent oracle: max(T + 12000, ceil(3T/2)) with arbitrary precision.
        for (long t = 0; t <= 72_000; t++) compare(t, t % 17);
        long lastRoute = 6_148_914_691_236_517_204L;
        for (long t = lastRoute - 2; t <= lastRoute + 2; t++) compare(t, 0);
        expect(Long.MAX_VALUE, RecallBudget.ticks(lastRoute, 1));
        compare(lastRoute, 2);
        compare(Long.MAX_VALUE, 0);
        compare(0, Long.MAX_VALUE - 12_000);
        compare(0, Long.MAX_VALUE - 11_999);
        System.out.println("RecallBudgetCheck OK: 12 fixtures, 72001 routes, net waits and overflow");
    }

    private static void compare(long t, long r) {
        BigInteger route = BigInteger.valueOf(t);
        BigInteger scaled = route.multiply(BigInteger.valueOf(3)).add(BigInteger.ONE).shiftRight(1);
        BigInteger total = scaled.max(route.add(BigInteger.valueOf(12_000))).add(BigInteger.valueOf(r));
        if (total.bitLength() > 63) {
            reject(ArithmeticException.class, () -> RecallBudget.ticks(t, r));
        } else {
            expect(total.longValueExact(), RecallBudget.ticks(t, r));
        }
    }

    private static void expect(long expected, long actual) {
        if (expected != actual) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    private static void reject(Class<? extends RuntimeException> expected, Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected " + expected.getSimpleName());
        } catch (RuntimeException ex) {
            if (!expected.isInstance(ex)) throw ex;
        }
    }
}
