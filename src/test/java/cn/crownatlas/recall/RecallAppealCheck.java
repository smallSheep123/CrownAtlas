package cn.crownatlas.recall;

import cn.crownatlas.recall.RecallAppeal.Charge;
import cn.crownatlas.recall.RecallAppeal.Phase;
import cn.crownatlas.recall.RecallAppeal.Verdict;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class RecallAppealCheck {
    private static final UUID OWNER = new UUID(3, 4);
    private static final Charge KEY = new Charge(OWNER, "guard", 7);

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void reject(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Accepted invalid input");
        } catch (IllegalArgumentException | NullPointerException expected) {
            // No partial snapshot.
        }
    }

    private static RecallAppeal reload(RecallAppeal state) {
        Charge key = state.charge();
        Charge restored = new Charge(UUID.fromString(key.player().toString()), key.legion(), key.orderId());
        RecallAppeal copy = new RecallAppeal(state.version(), restored, state.application(),
                Phase.valueOf(state.phase().name()));
        check(copy.equals(state));
        return copy;
    }

    public static void main(String[] args) {
        check(RecallAppeal.register(KEY, false, Optional.empty()).isEmpty());
        var initial = RecallAppeal.register(KEY, true, Optional.empty()).orElseThrow();
        check(initial.phase() == Phase.RECORDED && initial.application() == 0 && initial.liable());
        check(initial.decide(KEY, 1, Verdict.CLEAR).isEmpty());

        var first = reload(initial).submit(KEY, 1);
        check(first.phase() == Phase.PENDING && first.application() == 1 && first.liable());
        check(first.submit(KEY, 1).equals(first) && first.submit(KEY, 2).equals(first));
        check(first.decide(KEY, 2, Verdict.CLEAR).isEmpty());
        var denied = reload(first).decide(KEY, 1, Verdict.DENY).orElseThrow();
        check(denied.phase() == Phase.DENIED && denied.liable() && denied.application() == 1);
        check(denied.submit(KEY, 1).equals(denied));
        check(denied.decide(KEY, 1, Verdict.CLEAR).isEmpty());

        var next = reload(denied).submit(KEY, 3);
        check(next.phase() == Phase.PENDING && next.application() == 3 && next.liable());
        for (long id : new long[] {1, 2, 4, Long.MAX_VALUE}) {
            for (Verdict verdict : Verdict.values()) check(next.decide(KEY, id, verdict).isEmpty());
        }
        var cleared = reload(next).decide(KEY, 3, Verdict.CLEAR).orElseThrow();
        check(cleared.phase() == Phase.CLEARED && cleared.application() == 3 && !cleared.liable());
        check(reload(cleared).submit(KEY, 4).equals(cleared));
        check(initial.liable() && next.liable());

        var otherKeys = List.of(new Charge(new UUID(3, 5), "guard", 7),
                new Charge(OWNER, "fleet", 7), new Charge(OWNER, "guard", 6),
                new Charge(OWNER, "guard", 8));
        for (RecallAppeal state : List.of(initial, first, denied, next, cleared)) {
            var stored = Optional.of(reload(state));
            check(RecallAppeal.register(KEY, true, stored).equals(stored));
            check(RecallAppeal.register(KEY, false, stored).equals(stored));
            for (Charge other : otherKeys) {
                reject(() -> RecallAppeal.register(other, true, stored));
                check(state.submit(other, 5).equals(state));
                for (Verdict verdict : Verdict.values()) {
                    check(state.decide(other, Math.max(1, state.application()), verdict).isEmpty());
                }
            }
        }
        for (Verdict verdict : Verdict.values()) {
            check(reload(cleared).decide(KEY, 3, verdict).isEmpty());
            check(reload(denied).decide(KEY, 1, verdict).isEmpty());
        }
        check(reload(denied).submit(KEY, 2).phase() == Phase.PENDING);
        var last = new Charge(OWNER, "guard", Long.MAX_VALUE);
        var high = RecallAppeal.register(last, true, Optional.empty()).orElseThrow()
                .submit(last, Long.MAX_VALUE);
        check(high.decide(last, Long.MAX_VALUE - 1, Verdict.DENY).isEmpty());
        check(!reload(high).decide(last, Long.MAX_VALUE, Verdict.CLEAR).orElseThrow().liable());
        var finalDenial = high.decide(last, Long.MAX_VALUE, Verdict.DENY).orElseThrow();
        check(finalDenial.submit(last, 1).equals(finalDenial));

        reject(() -> new Charge(null, "guard", 7));
        reject(() -> new Charge(OWNER, " ", 7));
        reject(() -> new Charge(OWNER, null, 7));
        reject(() -> new RecallAppeal(1, null, 0, Phase.RECORDED));
        reject(() -> new RecallAppeal(1, KEY, 0, null));
        reject(() -> RecallAppeal.register(null, false, Optional.empty()));
        reject(() -> RecallAppeal.register(KEY, true, null));
        reject(() -> first.submit(null, 1));
        reject(() -> first.decide(null, 1, Verdict.CLEAR));
        reject(() -> first.decide(KEY, 1, null));
        for (long id : new long[] {Long.MIN_VALUE, -1, 0}) {
            reject(() -> new Charge(OWNER, "guard", id));
            reject(() -> initial.submit(KEY, id));
            reject(() -> first.decide(KEY, id, Verdict.CLEAR));
            for (Phase phase : List.of(Phase.PENDING, Phase.DENIED, Phase.CLEARED)) {
                reject(() -> new RecallAppeal(1, KEY, id, phase));
            }
        }
        reject(() -> new RecallAppeal(1, KEY, -1, Phase.RECORDED));
        reject(() -> new RecallAppeal(1, KEY, 1, Phase.RECORDED));
        reject(() -> new RecallAppeal(0, KEY, 0, Phase.RECORDED));
        reject(() -> new RecallAppeal(2, KEY, 1, Phase.CLEARED));
        System.out.println("RecallAppeal OK: 4 phases, 4 wrong keys, replay, reload and malformed records");
    }
}
