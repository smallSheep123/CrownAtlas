package cn.crownatlas.routine;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import static cn.crownatlas.routine.NpcRoutine.*;
import static cn.crownatlas.routine.NpcRoutine.Intent.*;
import static cn.crownatlas.routine.NpcRoutine.Update.OBSERVE;

public final class NpcRoutineCheck {
    private static final Schedule DAY = new Schedule(List.of(
            new Slot(500, WALK, true), new Slot(1000, WORK, true), new Slot(12000, REST, false)));
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);

    public static void main(String[] args) {
        clock();
        conversation();
        interruptions();
        invalid();
        System.out.println("NpcRoutineCheck OK: day boundaries, two residents, sessions, danger, weather, unload");
    }

    private static Scene calm(long tick) {
        return new Scene(tick, true, false, false, true);
    }

    private static NpcRoutine next(NpcRoutine state, Scene scene, Request event) {
        return state.advance(state.resident(), state.sequence() + 1, DAY, scene, event);
    }

    private static NpcRoutine reload(NpcRoutine s) {
        return new NpcRoutine(s.resident(), s.sequence(), s.talk(), s.intent());
    }

    private static void clock() {
        for (long tick = 0; tick < 72_000; tick++) {
            long t = tick % 24_000;
            Intent expected = t < 500 || t >= 12_000 ? REST : t < 1000 ? WALK : WORK;
            check(DAY.at(tick).activity() == expected);
        }
        check(DAY.at(-1).activity() == REST);
        var slots = new ArrayList<>(List.of(new Slot(0, REST, false)));
        var nightShift = new Schedule(slots);
        slots.clear();
        var first = next(unloaded("resident-a"), calm(1100), OBSERVE);
        var second = unloaded("resident-b").advance("resident-b", 1, nightShift, calm(1100), OBSERVE);
        check(first.intent() == WORK && second.intent() == REST);
        check(first.advance("resident-b", 2, DAY, calm(1100), new Begin(B)) == first);
    }

    private static void conversation() {
        var r = next(unloaded("a"), calm(11999), new Begin(A));
        var original = r.talk().orElseThrow();
        check(r.intent() == TALK);
        check(r.advance("a", 1, DAY, calm(11999), new Begin(A)) == r);
        r = next(reload(r), calm(12000), new Begin(B));
        check(r.talk().orElseThrow().equals(original));
        r = next(r, calm(12001), new End(new Talk(1, B)));
        check(r.intent() == TALK);
        r = next(r, calm(13000), new End(original));
        check(r.intent() == REST && r.talk().isEmpty());
        r = next(r, calm(13001), new Begin(A));
        r = next(r, calm(13002), new End(original));
        check(r.intent() == TALK && r.talk().orElseThrow().startedBy() == 5);
        r = next(r, new Scene(13003, true, false, false, false), OBSERVE);
        check(r.intent() == REST);
    }

    private static void interruptions() {
        var r = next(unloaded("b"), calm(500), new Begin(A));
        r = next(r, new Scene(501, true, true, true, true), new Begin(B));
        check(r.intent() == EVASION && r.talk().isEmpty());
        r = next(r, new Scene(502, true, false, true, true), OBSERVE);
        check(r.intent() == SHELTER);
        r = next(r, new Scene(12000, true, false, true, true), OBSERVE);
        check(r.intent() == REST);
        r = next(r, calm(23000), new Begin(A));
        r = next(r, new Scene(23001, false, false, false, true), OBSERVE);
        check(r.intent() == UNLOADED && r.talk().isEmpty());
        r = next(reload(r), calm(49_000), OBSERVE);
        check(r.intent() == WORK && r.resident().equals("b"));
        check(r.advance("b", 5, DAY, calm(23000), new Begin(A)) == r);
    }

    private static void invalid() {
        reject(() -> new Slot(-1, WALK, true));
        reject(() -> new Slot(24000, WORK, true));
        reject(() -> new Slot(0, TALK, false));
        reject(() -> new Schedule(List.of()));
        reject(() -> new Schedule(List.of(new Slot(0, WORK, false), new Slot(0, WALK, true))));
        reject(() -> unloaded("a").advance("a", 2, DAY, calm(0), OBSERVE));
        reject(() -> new NpcRoutine("a", 1, Optional.of(new Talk(2, A)), TALK));
        reject(() -> new NpcRoutine("a", 0, Optional.empty(), TALK));
    }

    private static void reject(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("Invalid state accepted");
        } catch (IllegalArgumentException expected) {
            // Expected validation failure.
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
