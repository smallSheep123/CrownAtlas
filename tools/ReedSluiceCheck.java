package cn.crownatlas;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import cn.crownatlas.ReedSluice.Action;
import cn.crownatlas.ReedSluice.Result;
import cn.crownatlas.ReedSluice.Snapshot;
import static cn.crownatlas.ReedSluice.Action.*;
import static cn.crownatlas.ReedSluice.Result.*;

/** Standalone JDK 17 check. The reference graph uses integer rooms and explicit edges. */
public final class ReedSluiceCheck {
    private static final UUID A = new UUID(1, 7), B = new UUID(2, 9), NIL = new UUID(0, 0);
    private static int transitions, reloads, replays, rejected;

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static void corrupt(Runnable read) {
        try {
            read.run();
        } catch (IllegalArgumentException expected) {
            rejected++;
            return;
        }
        throw new AssertionError("Accepted a broken chamber record");
    }

    // Layouts 0..3: initial, both closed, both open, drained. Add 4 for an open door.
    private static final int[] IN = {1, 0, 3, 2, 5, 4, 7, 6};
    private static final int[] OUT = {2, 3, 0, 1, 6, 7, 4, 5};
    private record Room(int layout, long revision, UUID owner, long receipt) {
        Snapshot saved() {
            return new Snapshot(1, revision, (layout & 1) == 0, (layout & 2) != 0, layout >= 4, owner, receipt);
        }
        boolean drained() { return layout == 3 || layout == 7; }
    }

    private static ReedSluice reload(Snapshot s) {
        var copy = new Snapshot(s.version(), s.revision(), s.inletOpen(), s.outletOpen(),
                s.doorOpen(), s.claimant(), s.receipt());
        var chamber = new ReedSluice(copy);
        check(chamber.snapshot().equals(s) && copy.dryExit(), "lost state or dry route on return");
        reloads++;
        return chamber;
    }

    private static void refusal(ReedSluice chamber, long expected, long number, Action action,
                                UUID player, boolean inside, Result why) {
        var before = chamber.snapshot();
        check(chamber.use(expected, number, action, player, inside) == why, "unexpected refusal: " + action);
        check(before == chamber.snapshot() && before.dryExit(), "refusal changed the chamber");
    }

    private static Room attempt(Room from, int number, Action action, UUID player, boolean inside,
                                Result outcome, int layout) {
        var before = from.saved();
        var chamber = new ReedSluice(before);
        transitions++;
        if (outcome != CHANGED && outcome != RECEIPT) {
            refusal(chamber, from.revision, number, action, player, inside, outcome);
            return from;
        }
        check(chamber.use(from.revision, number, action, player, inside) == outcome, "wrong effect: " + action);
        Room next = outcome == RECEIPT ? new Room(layout, number, player, number)
                : new Room(layout, number, from.owner, from.receipt);
        var after = chamber.snapshot();
        check(before.equals(from.saved()) && after.equals(next.saved()), "state differs from reference edge");
        check(after.dryExit() && after.lowWater() == next.drained(), "wrong route or water");
        refusal(chamber, from.revision, number, action, player, inside, STALE);
        var back = reload(after);
        refusal(back, from.revision, number, action, player, inside, STALE);
        refusal(back, from.revision, number + 1, action, player, inside, STALE);
        for (var swapped : Action.values())
            refusal(back, number, number, swapped, player.equals(A) ? B : A, true, STALE);
        replays += 7;
        return next;
    }

    private static int explore() {
        var initial = new Room(0, 0, null, 0);
        var fresh = new ReedSluice().snapshot();
        check(initial.saved().equals(fresh) && !fresh.lowWater() && fresh.dryExit(), "wrong entrance");
        Set<Room> seen = Set.of(initial);
        for (int n = 1; n <= 8; n++) {
            var more = new HashSet<>(seen); // A skipped number must also be legal.
            for (var r : seen) {
                for (var who : new UUID[]{A, B}) {
                    for (boolean inside : new boolean[]{false, true}) {
                        more.add(attempt(r, n, INLET, who, inside, CHANGED, IN[r.layout]));
                        more.add(attempt(r, n, OUTLET, who, inside, CHANGED, OUT[r.layout]));
                        Result door = !inside ? OUTSIDE : r.layout >= 4 ? ALREADY_OPEN : CHANGED;
                        more.add(attempt(r, n, DOOR, who, inside, door, r.layout | 4));
                        Result prize = !inside ? OUTSIDE : r.owner != null ? ALREADY_CLAIMED
                                : r.drained() ? RECEIPT : HIGH_WATER;
                        more.add(attempt(r, n, CLAIM, who, inside, prize, r.layout));
                    }
                }
            }
            seen = more;
        }
        // Compare every possible snapshot through number 8 to the reachable
        // graph, including impossible timestamps on otherwise plausible rooms.
        for (int n = 0; n <= 8; n++) {
            for (int layout = 0; layout < 8; layout++) {
                for (int at = 0; at <= n; at++) {
                    for (var who : at == 0 ? new UUID[]{null} : new UUID[]{A, B}) {
                        var r = new Room(layout, n, who, at);
                        if (seen.contains(r)) reload(r.saved());
                        else corrupt(r::saved);
                    }
                }
            }
        }
        check(seen.contains(new Room(3, 3, B, 3)) && seen.contains(new Room(7, 4, A, 4))
                && seen.contains(new Room(0, 5, A, 3)), "missing return, gate or receipt edge");
        return seen.size();
    }

    private static void limits() {
        long top = Long.MAX_VALUE;
        var chamber = new ReedSluice();
        refusal(chamber, 0, 1, null, A, true, INVALID);
        refusal(chamber, 0, 1, INLET, null, true, INVALID);
        refusal(chamber, 0, 1, DOOR, NIL, true, INVALID);
        refusal(chamber, -1, 1, CLAIM, A, true, INVALID);
        refusal(chamber, 0, 0, OUTLET, A, true, INVALID);
        refusal(chamber, 1, 2, INLET, A, true, STALE);
        check(chamber.use(0, top - 2, OUTLET, A, false) == CHANGED, "outlet first");
        check(chamber.use(top - 2, top - 1, INLET, B, false) == CHANGED, "shared gates");
        refusal(chamber, 0, top, CLAIM, A, true, STALE);
        refusal(chamber, top - 1, 1, DOOR, B, true, STALE);
        check(chamber.use(top - 1, top, CLAIM, B, true) == RECEIPT, "last valid receipt");
        var back = reload(chamber.snapshot());
        check(back.snapshot().equals(new Room(3, top, B, top).saved()), "receipt at upper bound");
        refusal(back, top, top, CLAIM, A, true, STALE);
        refusal(back, top, Long.MIN_VALUE, INLET, A, true, INVALID);
        refusal(back, top, 1, DOOR, B, true, STALE);
        corrupt(() -> new ReedSluice(null));
        corrupt(() -> new Snapshot(0, 0, true, false, false, null, 0));
        corrupt(() -> new Snapshot(2, 0, true, false, false, null, 0));
        corrupt(() -> new Room(0, -1, null, 0).saved());
        corrupt(() -> new Room(3, 5, NIL, 3).saved());
        corrupt(() -> new Room(3, 5, A, 0).saved());
        corrupt(() -> new Room(3, 5, null, 3).saved());
        corrupt(() -> new Room(3, 5, A, -1).saved());
        corrupt(() -> new Room(3, 5, A, 6).saved());
        corrupt(() -> new Room(0, top, A, top - 1).saved());
        reload(new Room(0, top, B, top - 2).saved());
    }

    public static void main(String[] args) {
        int states = explore();
        limits();
        System.out.println("ReedSluiceCheck OK states=" + states + " transitions=" + transitions
                + " reloads=" + reloads + " replays=" + replays + " rejectedSnapshots=" + rejected);
    }
}
