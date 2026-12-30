package cn.crownatlas.exploration;

import cn.crownatlas.exploration.ExplorationLedger.Key;
import cn.crownatlas.exploration.ExplorationLedger.Snapshot;
import cn.crownatlas.exploration.ExplorationLedger.Visit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class ExplorationCheck {
    private static final UUID ONE = new UUID(0, 1);
    private static final UUID TWO = new UUID(0, 2);
    private static final String WORLD = "minecraft:overworld";
    private static final String OTHER = "test:other";
    private static final Key BIRCH = new Key(ONE, WORLD, "town/-88/-766");

    public static void main(String[] args) {
        visits();
        roundTrip();
        damaged();
        System.out.println("ExplorationCheck OK: visits, isolation, snapshots, invalid data");
    }

    private static void visits() {
        ExplorationLedger ledger = new ExplorationLedger();
        Snapshot empty = ledger.snapshot();
        check(ExplorationLedger.restore(empty).snapshot().equals(empty));
        for (int i = 0; i < 1000; i++) {
            check(ledger.firstVisit(new Key(ONE, WORLD, "unseen/" + i)).isEmpty());
        }
        check(ledger.snapshot().equals(empty));
        check(ledger.arrive(BIRCH, 42));
        check(!ledger.arrive(new Key(ONE, WORLD, "town/-88/-766"), 43));
        check(!ledger.arrive(BIRCH, 0));
        check(ledger.firstVisit(BIRCH).orElseThrow() == 42);
        check(ledger.firstVisit(new Key(ONE, WORLD, "town/88/766")).isEmpty());
        check(new ExplorationLedger().firstVisit(BIRCH).isEmpty());

        Key otherPlayer = new Key(TWO, WORLD, BIRCH.placeId());
        Key otherDimension = new Key(ONE, OTHER, BIRCH.placeId());
        check(ledger.firstVisit(otherPlayer).isEmpty());
        check(ledger.firstVisit(otherDimension).isEmpty());
        check(ledger.arrive(otherPlayer, 0));
        check(ledger.arrive(otherDimension, Long.MAX_VALUE));
        check(ledger.firstVisit(new Key(TWO, OTHER, BIRCH.placeId())).isEmpty());
        ExplorationLedger copy = ExplorationLedger.restore(ledger.snapshot());
        check(!copy.arrive(BIRCH, 999));
        check(copy.firstVisit(BIRCH).orElseThrow() == 42);
        check(copy.firstVisit(otherPlayer).orElseThrow() == 0);
        check(copy.firstVisit(otherDimension).orElseThrow() == Long.MAX_VALUE);
        check(copy.snapshot().equals(ledger.snapshot()));
    }

    private static void roundTrip() {
        Visit a = new Visit(BIRCH, 22);
        Visit b = new Visit(new Key(ONE, WORLD, "town/0/0"), 5);
        Visit c = new Visit(new Key(ONE, OTHER, "a"), 8);
        Visit d = new Visit(new Key(TWO, WORLD, "a"), 7);
        List<Visit> input = new ArrayList<>(List.of(d, b, c, a));
        Snapshot snapshot = new Snapshot(1, input);
        input.clear();
        check(snapshot.visits().equals(List.of(a, b, c, d)));
        try {
            snapshot.visits().clear();
            throw new AssertionError("Writable export");
        } catch (UnsupportedOperationException expected) {
            // Public list is read-only.
        }
        ExplorationLedger ledger = new ExplorationLedger();
        for (Visit visit : List.of(c, b, a, d)) check(ledger.arrive(visit.key(), visit.firstTick()));
        check(ledger.snapshot().equals(snapshot));
        ExplorationLedger restored = ExplorationLedger.restore(snapshot);
        check(restored.arrive(new Key(TWO, OTHER, "b"), 1));
        check(snapshot.visits().size() == 4);
        check(ledger.snapshot().equals(snapshot));
        check(restored.snapshot().visits().size() == 5);
    }

    private static void damaged() {
        ExplorationLedger ledger = new ExplorationLedger();
        check(ledger.arrive(BIRCH, 1));
        Snapshot before = ledger.snapshot();
        Visit valid = before.visits().get(0);
        reject(() -> new Snapshot(0, List.of()));
        reject(() -> new Snapshot(2, List.of(valid)));
        reject(() -> new Snapshot(1, null));
        reject(() -> new Snapshot(1, Arrays.asList(valid, null)));
        reject(() -> new Snapshot(1, List.of(valid, valid)));
        reject(() -> new Snapshot(1, List.of(valid, new Visit(new Key(TWO, WORLD, "a"), 0),
                new Visit(BIRCH, 2))));
        reject(() -> ExplorationLedger.restore(null));
        reject(() -> new Key(null, WORLD, "a"));
        reject(() -> new Key(ONE, null, "a"));
        reject(() -> new Key(ONE, WORLD, null));
        for (String bad : List.of("", " ", "a\tb", "a\u0000b", "\u3000", "\ud800")) {
            reject(() -> new Key(ONE, WORLD, bad));
        }
        for (String bad : List.of("", ":world", "test:", "test:a:b", "a b", "TEST:a")) {
            reject(() -> new Key(ONE, bad, "a"));
        }
        reject(() -> new Visit(null, 0));
        reject(() -> new Visit(BIRCH, -1));
        reject(() -> ledger.arrive(BIRCH, -1));
        reject(() -> ledger.arrive(null, 0));
        reject(() -> ledger.firstVisit(null));
        check(ledger.snapshot().equals(before));
    }

    private static void reject(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("Accepted corrupt input");
        } catch (IllegalArgumentException | NullPointerException expected) {
            // Invalid values are rejected before publication.
        }
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
