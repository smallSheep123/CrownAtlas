package cn.crownatlas.routine;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** One stable resident. Day time selects the job, server event order owns the conversation. */
public record NpcRoutine(String resident, long sequence, Optional<Talk> talk, Intent intent) {
    public enum Intent { UNLOADED, EVASION, TALK, SHELTER, WORK, REST, WALK }

    public record Slot(int start, Intent activity, boolean outside) {
        public Slot {
            if (start < 0 || start >= 24_000
                    || (activity != Intent.WORK && activity != Intent.REST && activity != Intent.WALK)) {
                throw new IllegalArgumentException("Invalid schedule entry");
            }
        }
    }

    /** Transitions are ordered. Before the first change the previous day's last job continues. */
    public record Schedule(List<Slot> slots) {
        public Schedule {
            slots = List.copyOf(slots);
            if (slots.isEmpty()) throw new IllegalArgumentException("No activities");
            int previous = -1;
            for (Slot slot : slots) {
                if (slot.start <= previous) throw new IllegalArgumentException("Unordered schedule");
                previous = slot.start;
            }
        }

        public Slot at(long dayTime) {
            int tick = Math.floorMod(dayTime, 24_000);
            Slot selected = slots.get(slots.size() - 1);
            for (Slot slot : slots) {
                if (slot.start > tick) break;
                selected = slot;
            }
            return selected;
        }
    }

    public record Talk(long startedBy, UUID player) {
        public Talk {
            if (startedBy <= 0) throw new IllegalArgumentException("Invalid session");
            Objects.requireNonNull(player);
        }
    }

    public sealed interface Request permits Update, Begin, End {}
    public enum Update implements Request { OBSERVE }
    public record Begin(UUID player) implements Request {
        public Begin { Objects.requireNonNull(player); }
    }
    public record End(Talk session) implements Request {
        public End { Objects.requireNonNull(session); }
    }

    public record Scene(long dayTime, boolean loaded, boolean danger, boolean raining, boolean canTalk) {}

    public NpcRoutine {
        Objects.requireNonNull(intent);
        if (resident.isBlank() || sequence < 0 || (intent == Intent.TALK) != talk.isPresent()
                || (talk.isPresent() && talk.get().startedBy > sequence)) {
            throw new IllegalArgumentException("Inconsistent resident state");
        }
    }

    public static NpcRoutine unloaded(String resident) {
        return new NpcRoutine(resident, 0, Optional.empty(), Intent.UNLOADED);
    }

    public NpcRoutine advance(String id, long event, Schedule schedule, Scene scene, Request request) {
        if (!resident.equals(id) || event <= sequence) return this;
        if (event - sequence != 1) throw new IllegalArgumentException("Missing resident event");
        Objects.requireNonNull(request);
        if (!scene.loaded) return idle(event, Intent.UNLOADED);
        if (scene.danger) return idle(event, Intent.EVASION);

        Optional<Talk> current = scene.canTalk ? talk : Optional.empty();
        if (request instanceof End end && current.filter(end.session::equals).isPresent()) {
            current = Optional.empty();
        } else if (request instanceof Begin begin && scene.canTalk && current.isEmpty()) {
            current = Optional.of(new Talk(event, begin.player));
        }
        if (current.isPresent()) return new NpcRoutine(resident, event, current, Intent.TALK);
        Slot slot = schedule.at(scene.dayTime);
        return idle(event, scene.raining && slot.outside ? Intent.SHELTER : slot.activity);
    }

    private NpcRoutine idle(long event, Intent activity) {
        return new NpcRoutine(resident, event, Optional.empty(), activity);
    }
}
