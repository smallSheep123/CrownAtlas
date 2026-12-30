package cn.crownatlas;

import java.util.UUID;

/**
 * One shared chamber. The server owns the live instance and checks the site,
 * distance and side before use. Leaving or entering never changes its state.
 * Only a new RECEIPT records a find. No inventory or world changes happen here.
 */
final class ReedSluice {
    static final int VERSION = 1;
    private static final UUID NIL = new UUID(0, 0);

    enum Action { INLET, OUTLET, DOOR, CLAIM }
    enum Result { CHANGED, RECEIPT, STALE, OUTSIDE, HIGH_WATER, ALREADY_OPEN, ALREADY_CLAIMED, INVALID }

    record Snapshot(int version, long revision, boolean inletOpen, boolean outletOpen,
                    boolean doorOpen, UUID claimant, long receipt) {
        Snapshot {
            if (version != VERSION || revision < 0 || receipt < 0 || receipt > revision
                    || (claimant == null) != (receipt == 0) || NIL.equals(claimant))
                throw new IllegalArgumentException("Invalid chamber record");

            // Successful interaction numbers may skip values. From the initial
            // position, lowering the water takes both gates and claiming takes
            // a third interaction. A claim pins both gate positions at that time.
            int gateMoves = (inletOpen ? 0 : 1) + (outletOpen ? 1 : 0);
            if (claimant != null) {
                if (receipt < 3) throw new IllegalArgumentException("Premature receipt");
                gateMoves = 2 - gateMoves;
            }
            // If the door was open before claiming, the receipt must be at
            // least 4. Returning to unchanged gates with no door takes two moves.
            long since = revision - receipt;
            int required = gateMoves + (doorOpen && receipt < 4 ? 1 : 0);
            if (since < required || since == 1 && gateMoves == 0 && !doorOpen)
                throw new IllegalArgumentException("Unreachable chamber state");
        }

        boolean lowWater() { return !inletOpen && outletOpen; }
        boolean dryExit() { return true; }
    }

    private Snapshot state;

    ReedSluice() {
        this(new Snapshot(VERSION, 0, true, false, false, null, 0));
    }

    // Cold load only. A stale snapshot cannot replace a live instance.
    ReedSluice(Snapshot saved) {
        if (saved == null) throw new IllegalArgumentException("Missing chamber record");
        state = saved;
    }

    synchronized Snapshot snapshot() { return state; }

    /**
     * Bind the observed revision and a positive, increasing server-issued
     * interaction number to one physical action, including any retries.
     * Persist only CHANGED or RECEIPT. Never increment a saturated revision.
     */
    synchronized Result use(long expected, long interaction, Action action, UUID player, boolean inside) {
        Snapshot s = state;
        if (expected < 0 || interaction <= 0 || action == null || player == null || NIL.equals(player))
            return Result.INVALID;
        if (expected != s.revision || interaction <= s.revision) return Result.STALE;

        if (action == Action.DOOR || action == Action.CLAIM) {
            if (!inside) return Result.OUTSIDE;
            if (action == Action.DOOR && s.doorOpen) return Result.ALREADY_OPEN;
            if (action == Action.CLAIM) {
                if (s.claimant != null) return Result.ALREADY_CLAIMED;
                if (!s.lowWater()) return Result.HIGH_WATER;
            }
        }

        boolean claim = action == Action.CLAIM;
        state = new Snapshot(VERSION, interaction,
                action == Action.INLET ? !s.inletOpen : s.inletOpen,
                action == Action.OUTLET ? !s.outletOpen : s.outletOpen,
                s.doorOpen || action == Action.DOOR,
                claim ? player : s.claimant, claim ? interaction : s.receipt);
        return claim ? Result.RECEIPT : Result.CHANGED;
    }
}
