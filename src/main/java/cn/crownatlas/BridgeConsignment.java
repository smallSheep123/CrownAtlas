package cn.crownatlas;

import cn.crownatlas.trade.TradeLedger;
import cn.crownatlas.trade.TradeLedger.Account;
import cn.crownatlas.trade.TradeLedger.Quote;
import cn.crownatlas.trade.TradeLedger.Stop;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static cn.crownatlas.trade.TradeLedger.Side.BUY_AT_SOURCE;
import static cn.crownatlas.trade.TradeLedger.Side.SELL_AT_DESTINATION;

/**
 * One load on one road. The server owns the current instance, reserves its three
 * accounts and installs a replacement under the same ticket as the scene handoff.
 * The returned ledger already includes all accepted transfers. No wallet callbacks.
 */
public final class BridgeConsignment {
    public enum Side { DISTANT, SCENE }
    public enum Stage { ROAD, INTERCEPTED, CLEAR, RETURNING, DELIVERED, RETREATED, LOST }
    public enum Decision { HOLD, CONTINUE, RETREAT }

    /** Stable slot order, health in server HP. A dead member keeps the slot at zero. */
    public record Member(UUID id, float hp) {
        public Member {
            require(valid(id) && Float.isFinite(hp) && Float.compare(hp, 0) >= 0, "invalid traveller");
        }
    }

    // Leave room for both division and multiplication rounding when mapping
    // ticks to double distance. Adjacent steps must have distinct metre marks.
    private static final long MAX_STEPS = 1L << 51;

    /** Departure is an absolute gameTime. The two following nodes are elapsed
     * route ticks, excluding stops. Prices are integer silver per grain unit. */
    public record Plan(UUID world, UUID batch, UUID owner, boolean woods, long departure,
                       long intercept, long arrival, List<Member> crew, Quote load, long sellPrice) {
        public Plan {
            require(valid(world) && valid(batch) && valid(owner), "missing shipment identity");
            require(departure >= 0 && intercept > 0 && arrival > intercept && arrival <= MAX_STEPS
                    && departure <= Long.MAX_VALUE - arrival && intercept <= (Long.MAX_VALUE - departure) / 2,
                    "invalid route");
            require(load != null && load.side() == BUY_AT_SOURCE && load.event() < Long.MAX_VALUE
                    && load.revision() <= Long.MAX_VALUE - 2 && sellPrice > 0, "invalid contract");
            crew = roster(crew);
            var ids = new HashSet<UUID>();
            for (var member : crew) require(member.hp > 0 && ids.add(member.id), "invalid starting roster");
        }

        /** Along the selected EscortTrail, measured from Greenfield in both directions.
         * One travel step spans length / arrival metres. Keep the same step
         * on encounter entry and on the first frame after turning around. */
        public double metres(long progress) {
            require(progress >= 0 && progress <= arrival, "outside itinerary");
            double length = EscortTrail.route(woods).length();
            if (progress == arrival) return length;
            return length * ((double) progress / arrival);
        }

        /** Round toward the last completed step. Compare the actual double marks
         * to avoid reaching a node one step early due to a rounded division. */
        public long progress(double metres, boolean returning) {
            double length = EscortTrail.route(woods).length();
            require(Double.isFinite(metres) && metres >= 0 && metres <= length, "outside trail");
            if (metres == 0) return 0;
            if (metres == length) return arrival;
            long low = 0, high = arrival;
            while (high - low > 1) {
                long mid = low + (high - low) / 2;
                double mark = metres(mid);
                if (metres == mark) return mid;
                if (metres < mark) high = mid;
                else low = mid;
            }
            return returning ? high : low;
        }
    }

    /** Cumulative damage and stolen units for this batch. HOLD keeps the scene open. */
    public record Outcome(List<Member> crew, long stolen, Decision decision) {
        public Outcome {
            crew = roster(crew);
            require(stolen >= 0 && decision != null, "invalid encounter result");
        }
    }

    /** Ephemeral. The caller must use the exact ticket issued by the live instance.
     * Reopening a save invalidates the previous scene even at the same revision. */
    public record Ticket(UUID world, UUID batch, Side side, long revision) {}

    /** The opening balances are a read-only receipt for validation. Only ledger
     * owns the current balances. The server persists the whole snapshot together. */
    public record Snapshot(int version, Plan plan, TradeLedger opening, TradeLedger ledger, Side side,
                           Stage stage, long revision, long time, long progress, List<Member> crew, long stolen,
                           long distributed) {
        public Snapshot(int version, Plan plan, TradeLedger opening, TradeLedger ledger, Side side,
                        Stage stage, long revision, long time, long progress, List<Member> crew, long stolen) {
            this(version,plan,opening,ledger,side,stage,revision,time,progress,crew,stolen,0);
        }
        public Snapshot { crew = roster(crew); }
    }

    private static final int VERSION = 1;
    private final Snapshot state;
    private final Ticket ticket;

    private BridgeConsignment(Snapshot state) {
        this.state = state;
        ticket = new Ticket(state.plan.world, state.plan.batch, state.side, state.revision);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }

    private static boolean valid(UUID id) {
        return id != null && (id.getMostSignificantBits() != 0 || id.getLeastSignificantBits() != 0);
    }

    private static List<Member> roster(List<Member> crew) {
        require(crew != null && !crew.isEmpty(), "empty caravan");
        for (var member : crew) require(member != null, "missing traveller");
        return List.copyOf(crew);
    }

    public Plan plan() { return state.plan; }
    public Ticket ticket() { return ticket; }
    public Side side() { return state.side; }
    public Stage stage() { return state.stage; }
    public long revision() { return state.revision; }
    public long time() { return state.time; }
    public long progress() { return state.progress; }
    public double metres() { return plan().metres(progress()); }
    public List<Member> crew() { return state.crew; }
    public long stolen() { return state.stolen; }
    public long distributed() { return state.distributed; }
    public TradeLedger ledger() { return state.ledger; }
    public long sold() { return stage() == Stage.DELIVERED ? plan().load.units() - stolen() : 0; }
    public Snapshot snapshot() { return state; }

    /** A stale purchase or a fixed contract which cannot close fails before dispatch.
     * Invalid inputs, including overflowing quotes, throw IllegalArgumentException. */
    public static BridgeConsignment load(Plan plan, TradeLedger opening) {
        var loaded = purchase(plan, opening);
        return new BridgeConsignment(new Snapshot(VERSION, plan, opening, loaded, Side.DISTANT,
                Stage.ROAD, 0, plan.departure, 0, plan.crew, 0));
    }

    private static TradeLedger purchase(Plan plan, TradeLedger opening) {
        try {
            return reserve(plan, opening);
        } catch (ArithmeticException invalid) {
            throw new IllegalArgumentException("overflowing shipment quote", invalid);
        }
    }

    private static TradeLedger reserve(Plan plan, TradeLedger opening) {
        require(plan != null && opening != null && opening.cart().units() == 0, "cart unavailable");
        var proposal = opening.propose(plan.load, Stop.SOURCE);
        require(proposal.status() == TradeLedger.Status.ACCEPTED, "purchase refused");
        var loaded = proposal.after();
        // Reserve the worst case (all grain survives). No debit at the warehouse yet.
        var warehouse = loaded.destination();
        long total = Math.multiplyExact(plan.load.units(), plan.sellPrice);
        require(warehouse.capacity() - warehouse.units() >= plan.load.units() && warehouse.coins() >= total
                && loaded.cart().coins() <= Long.MAX_VALUE - total, "cannot receive entire shipment");
        return loaded;
    }

    private static TradeLedger settle(Plan plan, TradeLedger ledger, long removed, Stage stage) {
        long remaining = plan.load.units() - removed;
        var cart = ledger.cart();
        if (remaining != cart.units()) {
            require(remaining >= 0 && remaining < cart.units(), "cargo cannot increase");
            ledger = new TradeLedger(ledger.key(), ledger.revision(), ledger.lastEvent(), ledger.source(),
                    new Account(remaining, cart.capacity(), cart.coins()), ledger.destination());
        }
        if (stage != Stage.DELIVERED) return ledger;
        var sale = new Quote(ledger.key(), plan.load.event() + 1, ledger.revision(),
                SELL_AT_DESTINATION, remaining, plan.sellPrice);
        var proposal = ledger.propose(sale, Stop.DESTINATION);
        require(proposal.status() == TradeLedger.Status.ACCEPTED, "reserved warehouse unavailable");
        return proposal.after();
    }

    private static boolean closed(Stage stage) {
        return stage == Stage.DELIVERED || stage == Stage.RETREATED || stage == Stage.LOST;
    }

    private static boolean lost(Plan plan, List<Member> crew, long stolen) {
        return stolen == plan.load.units() || crew.stream().noneMatch(m -> m.hp > 0);
    }

    private static void checkCrew(List<Member> before, List<Member> after) {
        require(before.size() == after.size(), "changed crew size");
        for (int i = 0; i < before.size(); i++) {
            var member = after.get(i);
            var prior = before.get(i);
            require(member.id.equals(prior.id) && member.hp <= prior.hp, "replaced or revived traveller");
        }
    }

    // A scene must still be able to surrender control, and the distant side
    // must have at least one revision left for a final unattended advance.
    private static boolean room(Plan plan, Side side, Stage stage, long revision, long time, long progress) {
        long remaining = switch (stage) {
            case RETURNING -> progress;
            case ROAD, INTERCEPTED -> Math.max(plan.arrival, 2 * plan.intercept) - progress;
            default -> plan.arrival - progress;
        };
        return revision <= Long.MAX_VALUE - (side == Side.SCENE ? 2 : 1)
                && remaining <= Long.MAX_VALUE - time;
    }

    // A number of snapshots can balance on paper but require more actions
    // than were recorded. At departure only a same-tick handoff can change
    // the revision. A first unattended interval cannot include a scene stop.
    private static boolean reachable(Snapshot s) {
        long elapsed = s.time - s.plan.departure;
        long walked = s.stage == Stage.RETURNING || s.stage == Stage.RETREATED
                ? 2 * s.plan.intercept - s.progress : s.progress;
        if (elapsed < walked) return false;
        if (elapsed == 0) return (s.revision & 1) == (s.side == Side.SCENE ? 1 : 0);
        if (s.revision == 0 || s.revision == 1 && elapsed != walked) return false;
        // On a one-step final leg the first takeover cannot occur between
        // the gate and the finish. A late finish needs a third action.
        if (s.revision == 2 && elapsed > walked) {
            if (s.stage == Stage.RETREATED && s.plan.intercept == 1) return false;
            if (s.stage == Stage.DELIVERED && s.plan.arrival - s.plan.intercept == 1) return false;
        }
        if (s.stage == Stage.INTERCEPTED) {
            int actions = s.side == Side.SCENE ? 1 : 2;
            if (s.stolen > 0 || !s.crew.equals(s.plan.crew)) actions++;
            return s.revision >= actions;
        }
        // An exact-gate takeover gives the scene an unresolved encounter.
        // Entering strictly beyond it can already be CLEAR on revision one.
        if ((s.stage == Stage.CLEAR || s.stage == Stage.RETURNING) && s.progress == s.plan.intercept) {
            if (s.side == Side.SCENE) return s.revision >= 2;
            // At the first step there is no earlier positive advance to
            // split off. A remote decision here takes one action or at least three.
            if (s.plan.intercept == 1 && s.revision == 2) return false;
            if (elapsed > s.progress) return s.revision >= 3;
        }
        return true;
    }

    /** Validate without applying any transaction to the live world. */
    public static BridgeConsignment restore(UUID world, Snapshot save) {
        require(save != null && save.version == VERSION && save.plan != null && save.plan.world.equals(world),
                "unknown or foreign shipment");
        var plan = save.plan;
        require(save.stage != null && save.side != null && save.revision >= 0 && save.time >= plan.departure
                && save.progress >= 0 && save.progress <= save.time - plan.departure
                && save.stolen >= 0 && save.stolen <= plan.load.units(), "invalid journey counters");
        checkCrew(plan.crew, save.crew);
        require(reachable(save), "impossible journey revision");
        require(closed(save.stage) ? save.side == Side.DISTANT
                : room(plan, save.side, save.stage, save.revision, save.time, save.progress), "stranded shipment");
        require((save.stage == Stage.LOST) == lost(plan, save.crew, save.stolen), "inconsistent loss");
        require(switch (save.stage) {
            case ROAD -> save.progress < plan.intercept && save.stolen == 0 && save.crew.equals(plan.crew);
            case INTERCEPTED, LOST -> save.progress == plan.intercept;
            case RETURNING -> save.progress > 0 && save.progress <= plan.intercept;
            case RETREATED -> save.progress == 0;
            case CLEAR -> save.progress >= plan.intercept && save.progress < plan.arrival;
            case DELIVERED -> save.progress == plan.arrival;
        }, "inconsistent route stage");
        var loaded = purchase(plan, save.opening);
        require(save.distributed == 0 || save.stage == Stage.RETREATED && save.stolen > 0
                && save.distributed == plan.load.units() - save.stolen, "invalid relief receipt");
        require(settle(plan, loaded, save.stolen + save.distributed, save.stage).equals(save.ledger),
                "invalid shipment balances");
        return new BridgeConsignment(save);
    }

    // A closed return can donate its entire remainder once. This does not
    // reopen the route, sell at the destination or hide the previous theft.
    BridgeConsignment distribute() {
        long units = ledger().cart().units();
        if (stage() != Stage.RETREATED || stolen() <= 0 || units <= 0 || distributed() != 0) return this;
        var empty = settle(plan(), ledger(), stolen() + units, stage());
        return new BridgeConsignment(new Snapshot(VERSION,plan(),state.opening,empty,side(),stage(),
                revision(),time(),progress(),crew(),stolen(),units));
    }

    private boolean accepts(Ticket expected, Side caller, long now) {
        return expected == ticket && side() == caller && !closed(stage()) && now >= time();
    }

    private BridgeConsignment change(Side next, Stage stage, long now, long progress, List<Member> crew, long stolen) {
        if (closed(stage)) next = Side.DISTANT;
        if (next == side() && stage == stage() && now == time() && progress == progress()
                && crew.equals(crew()) && stolen == stolen()) return this;
        long revision = Math.incrementExact(revision());
        if (!closed(stage) && !room(plan(), next, stage, revision, now, progress)) return this;
        var ledger = settle(plan(), ledger(), stolen, stage);
        return new BridgeConsignment(new Snapshot(VERSION, plan(), state.opening, ledger, next,
                stage, revision, now, progress, crew, stolen));
    }

    /** Advance the unattended interval once. Only a crossed encounter requires an outcome. */
    public BridgeConsignment advance(Ticket expected, long now, Outcome remote) {
        return distant(expected, now, remote, Side.DISTANT);
    }

    /** A scene entering exactly at the interception gets the first decision there. */
    public BridgeConsignment takeOver(Ticket expected, long now, Outcome remote) {
        return distant(expected, now, remote, Side.SCENE);
    }

    private BridgeConsignment distant(Ticket expected, long now, Outcome remote, Side next) {
        if (!accepts(expected, Side.DISTANT, now)) return this;
        long elapsed = now - time();
        if (elapsed == 0) return change(next, stage(), now, progress(), crew(), stolen());
        var plan = plan();
        var crew = crew();
        long stolen = stolen();
        if (stage() == Stage.RETURNING) return returnTrip(next, time(), now, progress(), crew, stolen);
        if (stage() != Stage.CLEAR) {
            long toGate = plan.intercept - progress();
            if (elapsed < toGate) return change(next, Stage.ROAD, now, progress() + elapsed, crew, stolen);
            if (next == Side.SCENE && elapsed == toGate)
                return change(next, Stage.INTERCEPTED, now, plan.intercept, crew, stolen);
            require(remote != null && remote.decision != Decision.HOLD && remote.stolen <= plan.load.units(),
                    "missing or invalid unattended outcome");
            checkCrew(plan.crew, remote.crew);
            // The fixed remote outcome and the scene describe the SAME encounter.
            // Keep recorded casualties and loot when the player leaves mid-fight.
            var survivors = new ArrayList<Member>(crew.size());
            for (int i = 0; i < crew.size(); i++) {
                var local = crew.get(i);
                var distant = remote.crew.get(i);
                survivors.add(local.hp <= distant.hp ? local : distant);
            }
            crew = survivors;
            stolen = Math.max(stolen, remote.stolen);
            var result = result(crew, stolen, remote.decision);
            if (closed(result)) return change(next, result, time() + toGate, plan.intercept, crew, stolen);
            if (result == Stage.RETURNING)
                return returnTrip(next, time() + toGate, now, plan.intercept, crew, stolen);
        }
        long toEnd = plan.arrival - progress();
        if (elapsed >= toEnd) return change(next, Stage.DELIVERED, time() + toEnd, plan.arrival, crew, stolen);
        return change(next, Stage.CLEAR, now, progress() + elapsed, crew, stolen);
    }

    private BridgeConsignment returnTrip(Side next, long from, long now, long position,
                                           List<Member> crew, long stolen) {
        long elapsed = now - from;
        if (elapsed >= position) return change(next, Stage.RETREATED, from + position, 0, crew, stolen);
        return change(next, Stage.RETURNING, now, position - elapsed, crew, stolen);
    }

    /** For measured along-path distance. Reprojecting a computed XZ point can
     * return a value just short of its intended mark. Do not use that round trip
     * to confirm arrival at a known target. Use move with the verified step. */
    public BridgeConsignment moveMetres(Ticket expected, long now, double metres) {
        if (!accepts(expected, Side.SCENE, now)) return this;
        return move(expected, now, plan().progress(metres, stage() == Stage.RETURNING));
    }

    /** Drive toward plan.metres(next), increasing the step on the outbound
     * leg and decreasing it on the way home. Report next only after the scene
     * confirms actual arrival with collision and footing checks. A blocked
     * traveller reports the unchanged step to consume the waiting time. */
    public BridgeConsignment move(Ticket expected, long now, long progress) {
        if (!accepts(expected, Side.SCENE, now) || stage() == Stage.INTERCEPTED) return this;
        if (stage() == Stage.RETURNING) {
            if (progress < 0 || progress > progress() || progress() - progress > now - time()) return this;
            return change(Side.SCENE, progress == 0 ? Stage.RETREATED : Stage.RETURNING,
                    now, progress, crew(), stolen());
        }
        if (progress < progress() || progress - progress() > now - time()) return this;
        long gate = stage() == Stage.ROAD ? plan().intercept : plan().arrival;
        if (progress > gate) return this;
        Stage next = progress < gate ? stage() : stage() == Stage.ROAD ? Stage.INTERCEPTED : Stage.DELIVERED;
        return change(Side.SCENE, next, now, progress, crew(), stolen());
    }

    private Stage result(List<Member> crew, long stolen, Decision decision) {
        if (lost(plan(), crew, stolen)) return Stage.LOST;
        return switch (decision) {
            case HOLD -> Stage.INTERCEPTED;
            case CONTINUE -> Stage.CLEAR;
            case RETREAT -> Stage.RETURNING;
        };
    }

    public BridgeConsignment report(Ticket expected, long now, Outcome outcome) {
        if (!accepts(expected, Side.SCENE, now) || stage() != Stage.INTERCEPTED) return this;
        require(outcome != null && outcome.stolen >= stolen() && outcome.stolen <= plan().load.units(),
                "invalid cumulative loss");
        checkCrew(crew(), outcome.crew);
        if (outcome.decision == Decision.HOLD && outcome.crew.equals(crew()) && outcome.stolen == stolen())
            return this;
        return change(Side.SCENE, result(outcome.crew, outcome.stolen, outcome.decision), now,
                progress(), outcome.crew, outcome.stolen);
    }

    /** Leaving the scene is not a merchant retreat. Resume from the last verified
     * route position, never from the amount of time the scene spent loaded. */
    public BridgeConsignment release(Ticket expected, long now) {
        if (!accepts(expected, Side.SCENE, now)) return this;
        return change(Side.DISTANT, stage(), now, progress(), crew(), stolen());
    }
}
