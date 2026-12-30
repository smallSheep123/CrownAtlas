package cn.crownatlas.provisions;

import java.util.Objects;
import java.util.UUID;

/** Whole portions and server runtime ticks. Each proposal covers at most one scheduled meal. */
public record SquadProvisions(UUID squad, long revision, long lastEvent, long runtime, long nextMeal,
                              Policy policy, Stock stock, int morale) {
    public record Policy(long interval, long perPerson, int fedGain, int shortageLoss) {
        public Policy {
            if (interval <= 0 || perPerson <= 0 || fedGain < 0 || fedGain > 100
                    || shortageLoss < 0 || shortageLoss > 100) throw new IllegalArgumentException("Invalid policy");
        }
    }

    public record Stock(long camp, long carried, long capacity, long consumed) {
        public Stock {
            if (camp < 0 || carried < 0 || carried > capacity || consumed < 0) {
                throw new IllegalArgumentException("Invalid food stock");
            }
        }
    }

    public record Event(UUID squad, long id, long expectedRevision, long at) {
        public Event {
            Objects.requireNonNull(squad);
            if (id <= 0 || expectedRevision < 0 || at < 0) throw new IllegalArgumentException("Invalid event");
        }
    }

    public enum Result { STALE, UNAVAILABLE, NOT_DUE, DUE_FIRST, SUPPLIED, FED, SHORT }
    public record Proposal(Event event, SquadProvisions before, SquadProvisions after,
                           Result result, long missing) {}

    public SquadProvisions {
        Objects.requireNonNull(squad);
        Objects.requireNonNull(policy);
        Objects.requireNonNull(stock);
        if (revision < 0 || lastEvent < 0 || runtime < 0 || nextMeal <= runtime
                || morale < 0 || morale > 100) throw new IllegalArgumentException("Invalid squad state");
    }

    private boolean stale(Event e) {
        return !squad.equals(e.squad) || e.id <= lastEvent || e.expectedRevision != revision || e.at < runtime;
    }

    private Proposal reject(Event event, Result reason) {
        return new Proposal(event, this, this, reason, 0);
    }

    public Proposal supply(Event e, long portions) {
        if (portions <= 0) throw new IllegalArgumentException("Nonpositive supply");
        if (stale(e)) return reject(e, Result.STALE);
        if (e.at >= nextMeal) return reject(e, Result.DUE_FIRST);
        if (portions > stock.camp || portions > stock.capacity - stock.carried) {
            return reject(e, Result.UNAVAILABLE);
        }
        var loaded = new Stock(stock.camp - portions, stock.carried + portions, stock.capacity, stock.consumed);
        var after = new SquadProvisions(squad, Math.incrementExact(revision), e.id, e.at,
                nextMeal, policy, loaded, morale);
        return new Proposal(e, this, after, Result.SUPPLIED, 0);
    }

    /** Observe a due meal at or after its scheduled tick. Late processing never skips an interval. */
    public Proposal meal(Event e, long scheduled, int mouths) {
        if (mouths <= 0 || scheduled < 0) throw new IllegalArgumentException("Invalid meal");
        if (stale(e) || scheduled != nextMeal) return reject(e, Result.STALE);
        if (e.at < scheduled) return reject(e, Result.NOT_DUE);
        long demand = Math.multiplyExact(policy.perPerson, mouths);
        long eaten = Math.min(stock.carried, demand);
        long shortage = demand - eaten;
        var left = new Stock(stock.camp, stock.carried - eaten, stock.capacity,
                Math.addExact(stock.consumed, eaten));
        int change = shortage == 0 ? policy.fedGain : -policy.shortageLoss;
        var after = new SquadProvisions(squad, Math.incrementExact(revision), e.id, scheduled,
                Math.addExact(scheduled, policy.interval), policy, left, Math.max(0, Math.min(100, morale + change)));
        return new Proposal(e, this, after, shortage == 0 ? Result.FED : Result.SHORT, shortage);
    }
}
