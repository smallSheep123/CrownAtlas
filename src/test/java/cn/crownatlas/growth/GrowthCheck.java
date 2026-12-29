package cn.crownatlas.growth;

import java.util.Optional;
import java.util.UUID;
import static cn.crownatlas.growth.CompanionSlot.*;
import static cn.crownatlas.growth.CompanionSlot.Choice.*;
import static cn.crownatlas.growth.CompanionSlot.Request.*;

public final class GrowthCheck {
    private static final UUID PLAYER = new UUID(0, 1);
    private static final UUID FRIEND = new UUID(0, 2);
    private static final UUID OTHER = new UUID(0, 3);
    private static final String SKILL = "lamp";

    public static void main(String[] args) {
        study();
        travel();
        invalid();
        System.out.println("GrowthCheck OK: voluntary instruction, one companion, refusal, separation, replay");
    }

    private static void study() {
        var course = new Training(PLAYER, SKILL, 100, 0, 0);
        check(course.practice(FRIEND, SKILL, 0, 50, true, true) == course);
        check(course.practice(PLAYER, "other", 0, 50, true, true) == course);
        var declined = course.practice(PLAYER, SKILL, 0, 50, false, true);
        check(declined.attended() == 0);
        check(declined.practice(PLAYER, SKILL, 0, 50, true, true) == declined);
        var absent = declined.practice(PLAYER, SKILL, 50, 61, true, false);
        check(absent.attended() == 0);
        var near = absent.practice(PLAYER, SKILL, 61, 160, true, true);
        check(near.attended() == 99 && !near.learned());
        var loaded = new Training(near.learner(), near.skill(), near.required(), near.attended(), near.through());
        check(loaded.practice(PLAYER, SKILL, 61, 160, true, true) == loaded);
        check(loaded.practice(PLAYER, SKILL, 160, 160, true, true) == loaded);
        reject(() -> loaded.practice(PLAYER, SKILL, 159, 161, true, true));
        var learned = loaded.practice(PLAYER, SKILL, 72_160, 72_161, true, true);
        check(learned.learned() && learned.attended() == 100);
        check(learned.practice(PLAYER, SKILL, 72_161, 72_162, true, true) == learned);
        check(course.practice(PLAYER, SKILL, 0, 101, true, true).attended() == 100);
        check(course.practice(PLAYER, SKILL, 0, Long.MAX_VALUE, true, true).attended() == 100);
    }

    private static void travel() {
        var alone = CompanionSlot.empty(PLAYER).apply(1, FRIEND, INVITE, DECLINE);
        check(alone.mode() == Mode.ALONE && alone.companion().isEmpty());
        check(alone.apply(1, FRIEND, INVITE, ACCEPT) == alone);
        var pair = alone.apply(2, FRIEND, INVITE, ACCEPT);
        check(pair.mode() == Mode.FOLLOW);
        pair = pair.apply(3, OTHER, INVITE, ACCEPT);
        pair = pair.apply(4, OTHER, PART, ACCEPT);
        check(pair.companion().orElseThrow().equals(FRIEND));
        var waiting = pair.apply(5, FRIEND, FOLLOW, REFUSE_DANGER);
        check(waiting.mode() == Mode.STAY && waiting.companion().equals(pair.companion()));
        var restored = new CompanionSlot(PLAYER, waiting.sequence(), waiting.companion(), waiting.mode());
        check(restored.apply(5, FRIEND, FOLLOW, ACCEPT) == restored);
        var refused = restored.apply(6, FRIEND, FOLLOW, DECLINE);
        check(refused.mode() == Mode.STAY);
        var back = refused.apply(7, FRIEND, FOLLOW, ACCEPT);
        check(back.mode() == Mode.FOLLOW);
        var camp = back.apply(8, FRIEND, STAY, ACCEPT);
        check(camp.mode() == Mode.STAY);
        var parted = camp.apply(9, FRIEND, PART, ACCEPT);
        check(parted.mode() == Mode.ALONE && parted.companion().isEmpty());
        check(parted.apply(2, FRIEND, INVITE, ACCEPT) == parted);
    }

    private static void invalid() {
        reject(() -> new Training(PLAYER, SKILL, 0, 0, 0));
        reject(() -> new Training(PLAYER, SKILL, 1, 2, 2));
        reject(() -> new Training(PLAYER, SKILL, 2, 1, 0));
        reject(() -> new Training(PLAYER, SKILL, 1, 0, 0).practice(PLAYER, SKILL, 1, 0, true, true));
        reject(() -> CompanionSlot.empty(PLAYER).apply(1, PLAYER, INVITE, ACCEPT));
        reject(() -> CompanionSlot.empty(PLAYER).apply(2, FRIEND, INVITE, ACCEPT));
        reject(() -> new CompanionSlot(PLAYER, 1, Optional.empty(), Mode.FOLLOW));
        reject(() -> new CompanionSlot(PLAYER, 1, Optional.of(FRIEND), Mode.ALONE));
    }

    private static void reject(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("Invalid input accepted");
        } catch (IllegalArgumentException expected) {
            // Invalid input never mutates existing state.
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
