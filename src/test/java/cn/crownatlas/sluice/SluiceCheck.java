package cn.crownatlas.sluice;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import static cn.crownatlas.sluice.SluiceState.*;
import static cn.crownatlas.sluice.SluiceState.Evidence.*;

public final class SluiceCheck {
    private static final Gate SOUTH = new Gate("test:valley", "south");
    private static final Gate MILL = new Gate("test:valley", "mill");
    private static final Gate OTHER = new Gate("test:other", "south");
    private static final Gate LOCK = new Gate("test:valley", "lock");
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);

    public static void main(String[] args) {
        var original = fresh();
        var opened = original.set(SOUTH, 0, true);
        check(!original.gates().get(SOUTH).open());
        check(opened.gates().get(SOUTH).open() && opened.gates().get(SOUTH).revision() == 1);
        check(opened.set(SOUTH, 0, false) == opened);
        check(opened.set(SOUTH, 1, true) == opened);
        check(opened.set(SOUTH, 2, false) == opened);
        check(!opened.knows(A, SOUTH) && !opened.knows(B, SOUTH));
        check(opened.observe(A, SOUTH, 0, MEASURED) == opened);
        check(opened.observe(A, SOUTH, 2, MEASURED) == opened);
        check(opened.observe(A, SOUTH, 1, OBSCURED) == opened);
        check(opened.observe(A, SOUTH, 1, REMOTE) == opened);

        var learned = opened.observe(A, SOUTH, 1, MANUAL_TRIAL);
        check(learned.knows(A, SOUTH) && learned.knows(A, MILL));
        check(!learned.knows(B, SOUTH) && !learned.knows(A, OTHER) && !learned.knows(A, LOCK));
        check(learned.observe(A, MILL, 0, MEASURED) == learned);
        check(!learned.gates().get(MILL).open() && !learned.gates().get(OTHER).open());
        var restored = reload(learned);
        var late = restored.observe(B, SOUTH, 1, MEASURED);
        check(late.knowledge().size() == 2 && late.knows(B, MILL));
        check(late.gates().equals(opened.gates()));
        var closed = reload(late.set(SOUTH, 1, false));
        check(closed.set(SOUTH, 0, true) == closed);
        check(!closed.gates().get(SOUTH).open() && closed.gates().get(SOUTH).revision() == 2);
        check(closed.knows(A, SOUTH) && closed.knows(B, SOUTH));
        check(closed.observe(B, SOUTH, 2, MEASURED) == closed);
        check(fresh().equals(original));
        badData();
        System.out.println("SluiceCheck OK: shared position, stale operations, personal learning, late visit, reload");
    }

    private static SluiceState fresh() {
        Position base = new Position("depth", false, 0);
        return new SluiceState(1, Map.of(SOUTH, base, MILL, base, OTHER, base,
                LOCK, new Position("balance", true, 0)), Set.of());
    }

    private static SluiceState reload(SluiceState source) {
        var gates = new HashMap<>(source.gates());
        var lessons = new HashSet<>(source.knowledge());
        var result = new SluiceState(1, gates, lessons);
        gates.clear();
        lessons.clear();
        check(result.equals(source));
        return result;
    }

    private static void badData() {
        reject(() -> new SluiceState(0, Map.of(), Set.of()));
        reject(() -> new SluiceState(2, Map.of(), Set.of()));
        reject(() -> new Gate("test:valley", " "));
        reject(() -> new Position("depth", false, -1));
        reject(() -> new Knowledge(A, "test:valley", ""));
        reject(() -> fresh().set(SOUTH, -1, true));
        reject(() -> fresh().observe(A, SOUTH, -1, MEASURED));
        reject(() -> fresh().set(new Gate("test:valley", "unknown"), 0, true));
        var limit = new SluiceState(1, Map.of(SOUTH, new Position("x", false, Long.MAX_VALUE)), Set.of());
        try {
            limit.set(SOUTH, Long.MAX_VALUE, true);
            throw new AssertionError("Revision wrapped");
        } catch (ArithmeticException expected) {
            check(!limit.gates().get(SOUTH).open());
        }
        try {
            limit.gates().clear();
            throw new AssertionError("Writable positions");
        } catch (UnsupportedOperationException expected) {
            check(limit.gates().size() == 1);
        }
    }

    private static void reject(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("Expected invalid input");
        } catch (IllegalArgumentException expected) {
            // Invalid snapshots never replace the current state.
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
