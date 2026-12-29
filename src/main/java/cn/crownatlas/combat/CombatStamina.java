package cn.crownatlas.combat;

import java.util.Objects;
import java.util.UUID;

/** A server-owned stamina proposal for one combatant. Never starts actions or applies damage. */
public record CombatStamina(UUID actor, long life, Policy policy, long tick, long processed,
                            int points, int delayLeft) {
    public enum Owner { LOCAL, DRIVER }
    public enum Activity { BUSY, REST }
    public enum Use { SWING, SHIELD_IMPACT }
    public enum Result { PAID, EXHAUSTED, DELEGATED, REJECTED }

    /** Time in running ticks. Costs and recovery use whole stamina points. */
    public record Policy(Owner owner, int capacity, int swing, int impact, int delay, int recovery) {
        public Policy {
            Objects.requireNonNull(owner);
            if (capacity < 1 || swing < 1 || swing > capacity || impact < 1 || impact > capacity
                    || delay < 0 || recovery < 1) {
                throw new IllegalArgumentException("Invalid stamina policy");
            }
        }
    }

    /** Ordered once by the authority across swings and contacts, including failed attempts. */
    public record Attempt(UUID actor, long life, long sequence, long tick, Use use) {
        public Attempt {
            Objects.requireNonNull(actor);
            Objects.requireNonNull(use);
            if (life < 1 || sequence < 1 || tick < 0) throw new IllegalArgumentException("Invalid attempt");
        }
    }

    public record Decision(CombatStamina after, Result result) {}

    public CombatStamina {
        Objects.requireNonNull(actor);
        Objects.requireNonNull(policy);
        if (life < 1 || tick < 0 || processed < 0 || points < 0 || points > policy.capacity
                || delayLeft < 0 || delayLeft > policy.delay
                || policy.owner == Owner.DRIVER && (points != 0 || delayLeft != 0)) {
            throw new IllegalArgumentException("Invalid stamina snapshot");
        }
    }

    /** For a new lifetime only. Reattaching an actor must restore its existing state. */
    public static CombatStamina start(UUID actor, long life, Policy policy, long now) {
        int initial = policy.owner == Owner.LOCAL ? policy.capacity : 0;
        return new CombatStamina(actor, life, policy, now, 0, initial, 0);
    }

    /** The server certifies a single activity for the whole interval [tick, now). */
    public CombatStamina advance(long now, Activity activity) {
        Objects.requireNonNull(activity);
        if (now < 0) throw new IllegalArgumentException("Invalid clock");
        if (now <= tick) return this;
        int next = points;
        int delay = delayLeft;
        if (policy.owner == Owner.LOCAL) {
            if (activity == Activity.BUSY) {
                delay = policy.delay;
            } else {
                long elapsed = now - tick;
                int paused = (int) Math.min(elapsed, delay);
                delay -= paused;
                // Even at one point per tick, capacity ticks suffice. Avoid overflow on long intervals.
                long effective = Math.min(elapsed - paused, policy.capacity);
                next = (int) Math.min(policy.capacity, points + effective * policy.recovery);
            }
        }
        return new CombatStamina(actor, life, policy, now, processed, next, delay);
    }

    /** A paid swing stays spent on a miss or interruption. A refused attempt cannot later become paid. */
    public Decision attempt(Attempt event) {
        if (!actor.equals(event.actor) || event.life != life || event.tick != tick
                || processed == Long.MAX_VALUE || event.sequence != processed + 1) {
            return new Decision(this, Result.REJECTED);
        }
        int cost = event.use == Use.SWING ? policy.swing : policy.impact;
        Result result = policy.owner == Owner.DRIVER ? Result.DELEGATED
                : points >= cost ? Result.PAID : Result.EXHAUSTED;
        boolean paid = result == Result.PAID;
        var after = new CombatStamina(actor, life, policy, tick, event.sequence,
                paid ? points - cost : points, paid ? policy.delay : delayLeft);
        return new Decision(after, result);
    }
}
