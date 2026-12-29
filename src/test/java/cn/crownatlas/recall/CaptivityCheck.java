package cn.crownatlas.recall;

import cn.crownatlas.recall.Captivity.Defeat;
import cn.crownatlas.recall.Captivity.Fact;
import cn.crownatlas.recall.Captivity.Status;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class CaptivityCheck {
    private static final UUID PLAYER = new UUID(1, 2);
    private static final Defeat FIRST = new Defeat(PLAYER, 1);
    private static final Defeat SECOND = new Defeat(PLAYER, 2);
    private static final Defeat OTHER = new Defeat(new UUID(1, 3), 1);
    private static final Set<Fact> READY = Set.of(Fact.ENABLED, Fact.DOWN, Fact.CAPTOR_CONFIRMED);

    public static void main(String[] args) {
        admission();
        release();
        replay();
        clock();
        System.out.println("Captivity OK: 32 admission samples, 2401 ticks, replay, reload and corrupt clocks");
    }

    private static void admission() {
        for (int mask = 0; mask < 32; mask++) {
            EnumSet<Fact> facts = EnumSet.noneOf(Fact.class);
            if ((mask & 1) != 0) facts.add(Fact.ENABLED);
            if ((mask & 2) != 0) facts.add(Fact.DOWN);
            if ((mask & 4) != 0) facts.add(Fact.CAPTOR_CONFIRMED);
            if ((mask & 8) != 0) facts.add(Fact.RESCUE_AVAILABLE);
            if ((mask & 16) != 0) facts.add(Fact.PROTECTED);
            check(Captivity.capture(Optional.empty(), FIRST, 100, facts).isPresent() == (mask == 7));
        }
    }

    private static void release() {
        Captivity held = start(100);
        check(held.defeat().equals(FIRST) && held.enteredAt() == 100);
        // At tick 100 there is already a free exit. No balance, successful attack or menu is needed.
        for (long tick = 100; tick <= 2500; tick++) {
            Captivity current = reload(held);
            Captivity request = current.advance(tick, Optional.of(FIRST));
            check(request.status() == (tick < 2500 ? Status.RELEASED_FREE : Status.TIME_LIMIT));
            check(request.observedAt() == tick && request.enteredAt() == 100);
            check(reload(request).advance(tick + 1, Optional.of(FIRST)).equals(request));
            // Repeated observations while offline or while the day clock jumps spend nothing.
            held = current.advance(tick, Optional.empty());
            check(held.status() == (tick < 2500 ? Status.HELD : Status.TIME_LIMIT));
            check(held.observedAt() == tick && held.enteredAt() == 100);
            check(reload(held).advance(tick, Optional.empty()).equals(held));
        }
        check(held.advance(2501, Optional.empty()).equals(held));
        check(start(100).advance(2501, Optional.of(FIRST)).equals(held));
        check(start(100).advance(Long.MAX_VALUE, Optional.empty()).equals(held));
    }

    private static void replay() {
        Captivity held = start(0).advance(20, Optional.of(OTHER)).advance(30, Optional.of(SECOND));
        check(held.status() == Status.HELD && held.enteredAt() == 0 && held.observedAt() == 30);
        for (Defeat key : Set.of(FIRST, SECOND, OTHER)) {
            check(captureAgain(held, key, 31).equals(held));
        }
        Captivity released = reload(held.advance(31, Optional.of(FIRST)));
        check(captureAgain(released, FIRST, 200).equals(released));
        check(captureAgain(released, new Defeat(OTHER.player(), 10), 200).equals(released));
        check(captureAgain(released, SECOND, 30).equals(released));
        check(captureAgain(released, SECOND, 31).equals(released));
        check(Captivity.capture(Optional.of(released), SECOND, 32,
                Set.of(Fact.ENABLED, Fact.DOWN, Fact.CAPTOR_CONFIRMED, Fact.PROTECTED))
                .orElseThrow().equals(released));
        Captivity next = captureAgain(released, SECOND, 70);
        check(next.defeat().equals(SECOND) && next.enteredAt() == 70 && next.status() == Status.HELD);
        check(next.advance(70, Optional.of(FIRST)).equals(next));
        Captivity timed = reload(next).advance(2470, Optional.of(OTHER));
        check(timed.status() == Status.TIME_LIMIT && timed.observedAt() == 2470);
        check(captureAgain(timed, FIRST, 4000).equals(timed));
        check(captureAgain(timed, SECOND, 4000).equals(timed));
    }

    private static void clock() {
        check(start(Long.MAX_VALUE - 2400).advance(Long.MAX_VALUE, Optional.empty()).status()
                == Status.TIME_LIMIT);
        invalid(() -> new Defeat(PLAYER, 0));
        invalid(() -> start(-1));
        invalid(() -> start(Long.MAX_VALUE - 2399));
        invalid(() -> start(100).advance(99, Optional.of(FIRST)));
        invalid(() -> new Captivity(FIRST, -1, 0, Status.HELD));
        invalid(() -> new Captivity(FIRST, 100, 99, Status.RELEASED_FREE));
        invalid(() -> new Captivity(FIRST, 100, 2500, Status.HELD));
        invalid(() -> new Captivity(FIRST, 100, 2500, Status.RELEASED_FREE));
        invalid(() -> new Captivity(FIRST, 100, 2499, Status.TIME_LIMIT));
        invalid(() -> new Captivity(FIRST, 100, 2501, Status.TIME_LIMIT));
    }

    private static Captivity start(long now) {
        return Captivity.capture(Optional.empty(), FIRST, now, READY).orElseThrow();
    }

    private static Captivity captureAgain(Captivity slot, Defeat defeat, long now) {
        return Captivity.capture(Optional.of(slot), defeat, now, READY).orElseThrow();
    }

    private static Captivity reload(Captivity slot) {
        Defeat key = new Defeat(slot.defeat().player(), slot.defeat().life());
        return new Captivity(key, slot.enteredAt(), slot.observedAt(), Status.valueOf(slot.status().name()));
    }

    private static void invalid(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Accepted invalid custody state");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
