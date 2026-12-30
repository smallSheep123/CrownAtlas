package cn.crownatlas.service;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The current or most recent defense per player and world, after a confirmed major recall report. */
public record DefenseDuty(Assignment assignment, long sequence, long runtime, Phase phase,
                          Set<Deed> witnessed, long restTicks) {
    public enum Phase { ON_DUTY, WITHDRAWN, DISMISSED }

    /** Same increasing order IDs as the player's recall slot, even across terms. */
    public record Order(UUID player, UUID term, String legion, long id) {
        public Order {
            Objects.requireNonNull(player);
            Objects.requireNonNull(term);
            if (legion.isBlank() || id < 1) throw new IllegalArgumentException("Invalid order");
        }
    }

    public record Assignment(Order order, String battle, String objective) {
        public Assignment {
            Objects.requireNonNull(order);
            if (battle.isBlank() || objective.isBlank()) throw new IllegalArgumentException("Invalid defense");
        }
    }

    public sealed interface Event permits Deed, Withdrawal, Dismissal {}
    public enum Deed implements Event { HOLD_OBJECTIVE, RESCUE, COVER_RETREAT }
    /** The end of a legitimate withdrawal, after recording any protection during the retreat. */
    public enum Withdrawal implements Event { AUTHORIZED }
    public record Dismissal(long restTicks) implements Event {
        public Dismissal {
            if (restTicks < 1) throw new IllegalArgumentException("Missing rest period");
        }
    }

    /** Only the first dismissal recommends a single aggregate, possibly with no qualifying deeds. */
    public record Change(DefenseDuty after, boolean dismissedNow) {
        public Set<Deed> recommendation() {
            return dismissedNow ? after.witnessed : Set.of();
        }
    }

    public DefenseDuty {
        Objects.requireNonNull(assignment);
        Objects.requireNonNull(phase);
        witnessed = Set.copyOf(witnessed);
        long minimum = witnessed.size() + (phase == Phase.ON_DUTY ? 0 : 1);
        if (runtime < 0 || sequence < minimum || restTicks < 0
                || (phase == Phase.DISMISSED) != (restTicks > 0)
                || (phase == Phase.ON_DUTY && sequence > 0 && witnessed.isEmpty())) {
            throw new IllegalArgumentException("Inconsistent defense");
        }
    }

    /** A supplies the actual reported order for the current service term, or empty for bystanders. */
    public static Optional<DefenseDuty> muster(Optional<DefenseDuty> slot, Assignment mission,
                                                Optional<Order> reported, long now) {
        if (now < 0) throw new IllegalArgumentException("Invalid time");
        if (!reported.equals(Optional.of(mission.order))) return slot;
        if (slot.isPresent()) {
            var old = slot.get();
            var last = old.assignment;
            if (!last.order.player.equals(mission.order.player) || mission.order.id <= last.order.id
                    || mission.battle.equals(last.battle) || !old.rested(now)) return slot;
        }
        return Optional.of(new DefenseDuty(mission, 0, now, Phase.ON_DUTY, Set.of(), 0));
    }

    /** Withdrawal releases the participant immediately. A new call still needs dismissal and rest. */
    public boolean onDuty() {
        return phase == Phase.ON_DUTY;
    }

    public boolean rested(long now) {
        if (now < runtime) throw new IllegalArgumentException("Clock reversed");
        return phase == Phase.DISMISSED && now - runtime >= restTicks;
    }

    /** Events are authoritative and ordered within one assignment. No kill counts or automatic penalties. */
    public Change apply(Assignment target, long next, long now, Event event) {
        if (!assignment.equals(target) || next <= sequence || phase == Phase.DISMISSED) {
            return new Change(this, false);
        }
        if (next - sequence != 1 || now < runtime) {
            throw new IllegalArgumentException("Missing defense event or clock reversed");
        }
        Objects.requireNonNull(event);
        if (event instanceof Dismissal end) {
            return new Change(new DefenseDuty(assignment, next, now, Phase.DISMISSED, witnessed, end.restTicks), true);
        }
        var deeds = EnumSet.noneOf(Deed.class);
        deeds.addAll(witnessed);
        if (onDuty() && event instanceof Deed deed) deeds.add(deed);
        var after = event == Withdrawal.AUTHORIZED ? Phase.WITHDRAWN : phase;
        return new Change(new DefenseDuty(assignment, next, now, after, deeds, 0), false);
    }
}
