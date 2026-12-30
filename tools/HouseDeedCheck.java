package cn.crownatlas;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static cn.crownatlas.HouseDeed.*;

/** Synthetic survey, no Forge, payment, world events or file format. */
public final class HouseDeedCheck {
    private HouseDeedCheck() {}
    private static final UUID BUYER = new UUID(1, 2), OTHER = new UUID(1, 3), NIL = new UUID(0, 0);
    private static final Key HOME = new Key("minecraft:overworld", "house:test");
    private static final Key ELSEWHERE = new Key("minecraft:the_nether", HOME.houseId());
    private static final Key NEXT = new Key(HOME.dimension(), "house:next");
    private static final Cell MIN = new Cell(-19, 60, -2), MAX = new Cell(-13, 64, 2);
    private static final Cell BASE = new Cell(-17, 61, 1), TOP = new Cell(-17, 62, 1);
    private static final Cell UNSURVEYED = new Cell(-14, 63, 1);
    private static int checks;

    private static void check(boolean ok, String label) {
        checks++;
        if (!ok) throw new AssertionError(label);
    }

    private static void reject(Runnable invalid) {
        try {
            invalid.run();
            throw new AssertionError("Accepted invalid plan or save");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static Plan survey() {
        var candidates = new HashSet<Cell>();
        // Deliberately include the entire shell and a layer OUTSIDE it.
        for (int x = -20; x <= -12; x++)
            for (int y = 59; y <= 65; y++)
                for (int z = -3; z <= 3; z++) candidates.add(new Cell(x, y, z));
        candidates.remove(UNSURVEYED);
        var blocked = new HashSet<>(Set.of(
                new Cell(-18, 61, 1), new Cell(-18, 62, 1), new Cell(-18, 63, 1), // shared wall
                new Cell(-16, 61, -1), new Cell(-16, 62, -1), // door
                new Cell(-16, 61, 0), new Cell(-16, 62, 0), // passage
                new Cell(-14, 63, 0))); // beam
        var plan = new Plan(HOME, MIN, MAX, candidates, blocked);
        candidates.clear();
        blocked.clear();
        check(plan.interior().size() == 440 && plan.reserved().size() == 8, "caller changed survey");
        for (var set : List.of(plan.interior(), plan.reserved())) {
            try {
                set.clear();
                throw new AssertionError("Mutable survey");
            } catch (UnsupportedOperationException expected) {
                checks++;
            }
        }
        return plan;
    }

    private static HouseDeed purchase(Plan plan) {
        var first = vacant(plan);
        var before = new Snapshot(1, HOME, null, 0);
        check(first.snapshot().equals(before) && !first.owns(null) && !first.owns(BUYER), "vacant");
        check(plan.editable(BASE) && !first.allows(HOME, BUYER, List.of(BASE)), "preview granted access");
        var old = first.offer(BUYER);
        var deed = restore(plan, first.snapshot());
        var displaced = deed.offer(OTHER);
        var expired = deed.offer(BUYER);
        var live = deed.offer(BUYER);
        check(deed.offer(null) == null && deed.offer(NIL) == null, "invalid buyers");
        check(!deed.claim(displaced, OTHER) && !deed.claim(expired, BUYER), "superseded ticket");
        check(!deed.claim(old, BUYER) && !first.claim(live, BUYER), "ticket across instances");
        check(!deed.claim(null, BUYER) && !deed.claim(new Ticket(BUYER), BUYER), "forged ticket");
        check(!deed.claim(live, null) && !deed.claim(live, OTHER), "substituted buyer");
        check(first.snapshot().equals(before) && deed.snapshot().equals(before), "premature sale");
        check(deed.claim(live, new UUID(1, 2)) && deed.owns(BUYER) && !deed.owns(OTHER), "purchase");
        var sold = new Snapshot(1, HOME, BUYER, 1);
        check(deed.snapshot().equals(sold) && !deed.claim(live, BUYER), "duplicate purchase");
        var loaded = restore(plan, sold);
        check(loaded.offer(BUYER) == null && loaded.offer(OTHER) == null && !loaded.claim(live, BUYER),
                "resold after reload");
        check(loaded.snapshot().equals(sold) && !loaded.owns(null) && loaded.owns(BUYER), "lost owner");
        return loaded;
    }

    private static void bounds(Plan plan, HouseDeed deed) {
        var before = deed.snapshot();
        int permitted = 0;
        for (int x = -20; x <= -12; x++) for (int y = 59; y <= 65; y++) for (int z = -3; z <= 3; z++) {
            var c = new Cell(x, y, z);
            int dx = Math.abs(x + 16), dy = Math.abs(y - 62), dz = Math.abs(z);
            boolean inside = dx <= 3 && dy <= 2 && dz <= 2;
            boolean blocked = x == -18 && z == 1 || x == -16 && (z == -1 || z == 0) && y <= 62
                    || x == -14 && y == 63 && z == 0;
            boolean expected = dx <= 2 && dy <= 1 && dz <= 1 && !blocked && !c.equals(UNSURVEYED);
            if (expected) permitted++;
            check(plan.contains(c) == inside && plan.editable(c) == expected, "preview " + c);
            check(deed.allows(HOME, BUYER, List.of(c)) == expected, "single " + c);
            check(deed.allows(HOME, BUYER, List.of(BASE, c)) == expected, "second target " + c);
            check(deed.allows(HOME, BUYER, List.of(c, BASE)) == expected, "first target " + c);
            check(!deed.allows(HOME, OTHER, List.of(c)), "non-owner " + c);
        }
        check(permitted == 36, "unexpected editable volume");
        var changes = new ArrayList<>(List.of(BASE, TOP));
        check(deed.allows(HOME, BUYER, changes), "two-block furniture");
        check(!deed.allows(ELSEWHERE, BUYER, changes) && !deed.allows(NEXT, BUYER, changes), "wrong key");
        check(!deed.allows(null, BUYER, changes) && !deed.allows(HOME, null, changes), "missing identity");
        changes.add(null);
        check(!deed.allows(HOME, BUYER, changes), "unknown secondary target");
        changes.set(2, MIN);
        check(!deed.allows(HOME, BUYER, changes), "reused collection with wall");
        changes.clear();
        check(!deed.allows(HOME, BUYER, changes) && !deed.allows(HOME, BUYER, null), "empty operation");
        check(deed.snapshot().equals(before), "query changed owner");
        var current = new Plan(HOME, MIN, MAX, Set.of(BASE, TOP), Set.of(TOP));
        check(!restore(current, before).allows(HOME, BUYER, List.of(BASE, TOP)), "ignored current survey");
    }

    private static void damaged(Plan plan) {
        reject(() -> new Key("overworld", "home"));
        reject(() -> new Key(HOME.dimension(), "bad\nkey"));
        reject(() -> new Key(HOME.dimension(), ""));
        reject(() -> new Plan(null, MIN, MAX, Set.of(BASE), Set.of()));
        reject(() -> new Plan(HOME, MAX, MIN, Set.of(BASE), Set.of()));
        reject(() -> new Plan(HOME, MIN, new Cell(-13, 61, 2), Set.of(BASE), Set.of()));
        var missing = new HashSet<Cell>();
        missing.add(null);
        reject(() -> new Plan(HOME, MIN, MAX, missing, Set.of()));
        reject(() -> new Plan(HOME, MIN, MAX, Set.of(BASE), null));
        var low = new Cell(Integer.MIN_VALUE, 60, -2);
        var high = new Cell(Integer.MAX_VALUE, 64, 2);
        reject(() -> new Plan(HOME, high, low, Set.of(BASE), Set.of()));
        check(new Plan(HOME, low, high, Set.of(BASE), Set.of()).editable(BASE), "coordinate wraparound");
        reject(() -> restore(plan, null));
        for (var wrong : new Key[]{null, NEXT, ELSEWHERE})
            reject(() -> restore(plan, new Snapshot(1, wrong, BUYER, 1)));
        for (int version : new int[]{-1, 0, 2, Integer.MAX_VALUE})
            reject(() -> restore(plan, new Snapshot(version, HOME, BUYER, 1)));
        for (long rev : new long[]{Long.MIN_VALUE, -1, 0, 1, 2, Long.MAX_VALUE}) {
            reject(() -> restore(plan, new Snapshot(1, HOME, NIL, rev)));
            if (rev != 0) reject(() -> restore(plan, new Snapshot(1, HOME, null, rev)));
            if (rev != 1) reject(() -> restore(plan, new Snapshot(1, HOME, BUYER, rev)));
        }
    }

    public static void main(String[] args) {
        var plan = survey();
        bounds(plan, purchase(plan));
        damaged(plan);
        System.out.println("HouseDeedCheck passed: " + checks + " assertions, 441 cells, 36 editable");
    }
}
