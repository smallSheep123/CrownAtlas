package cn.crownatlas.recall;

/** Initial recall allowance, measured in server runtime ticks. No day-time arithmetic. */
public final class RecallBudget {
    private static final long MIN_GRACE = 12_000L;

    private RecallBudget() {}

    /** R excludes the union of all already paused portions of necessary waits and rest. */
    public static long netWait(long requiredTicks, long pausedWithinRequiredTicks) {
        if (pausedWithinRequiredTicks < 0 || pausedWithinRequiredTicks > requiredTicks) {
            throw new IllegalArgumentException("Invalid wait overlap");
        }
        return requiredTicks - pausedWithinRequiredTicks;
    }

    /** Throws ArithmeticException if the budget is not representable as a signed long. */
    public static long ticks(long routeTicks, long netWaitTicks) {
        if (routeTicks < 0 || netWaitTicks < 0) {
            throw new IllegalArgumentException("Negative duration");
        }
        long halfUp = routeTicks / 2 + routeTicks % 2;
        long withGrace = Math.addExact(routeTicks, Math.max(MIN_GRACE, halfUp));
        return Math.addExact(withGrace, netWaitTicks);
    }
}
