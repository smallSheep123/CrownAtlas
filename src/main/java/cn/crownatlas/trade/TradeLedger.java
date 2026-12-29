package cn.crownatlas.trade;

import java.util.Objects;

/** One good, two markets and the carrying merchant. All amounts are whole units. */
public record TradeLedger(Key key, long revision, long lastEvent, Account source,
                          Account cart, Account destination) {
    public enum Side { BUY_AT_SOURCE, SELL_AT_DESTINATION }
    public enum Stop { SOURCE, IN_TRANSIT, BLOCKED, DESTINATION }
    public enum Status { ACCEPTED, STALE, UNAVAILABLE, SHORT_STOCK, NO_SPACE, SHORT_CASH }

    public record Key(String source, String cart, String destination, String good) {
        public Key {
            if (source.isBlank() || cart.isBlank() || destination.isBlank() || good.isBlank()
                    || source.equals(cart) || source.equals(destination) || cart.equals(destination)) {
                throw new IllegalArgumentException("Invalid trading parties or good");
            }
        }
    }

    public record Account(long units, long capacity, long coins) {
        public Account {
            if (units < 0 || units > capacity || coins < 0) throw new IllegalArgumentException("Invalid account");
        }
    }

    /** Issued by the server for a specific ledger revision. A retry uses the same event ID. */
    public record Quote(Key key, long event, long revision, Side side, long units, long unitPrice) {
        public Quote {
            Objects.requireNonNull(key);
            Objects.requireNonNull(side);
            if (event <= 0 || revision < 0 || units <= 0 || unitPrice <= 0) {
                throw new IllegalArgumentException("Invalid quote");
            }
        }
    }

    public record Proposal(Quote quote, Status status, TradeLedger after) {}

    public TradeLedger {
        Objects.requireNonNull(key);
        Objects.requireNonNull(source);
        Objects.requireNonNull(cart);
        Objects.requireNonNull(destination);
        if (revision < 0 || lastEvent < 0) throw new IllegalArgumentException("Invalid ledger counters");
    }

    public Proposal propose(Quote quote, Stop verifiedStop) {
        Objects.requireNonNull(verifiedStop);
        if (!key.equals(quote.key) || quote.revision != revision || quote.event <= lastEvent) {
            return new Proposal(quote, Status.STALE, this);
        }
        boolean loading = quote.side == Side.BUY_AT_SOURCE;
        if (verifiedStop != (loading ? Stop.SOURCE : Stop.DESTINATION)) {
            return new Proposal(quote, Status.UNAVAILABLE, this);
        }

        Account seller = loading ? source : cart;
        Account buyer = loading ? cart : destination;
        long quantity = quote.units;
        if (seller.units < quantity) return new Proposal(quote, Status.SHORT_STOCK, this);
        if (buyer.capacity - buyer.units < quantity) return new Proposal(quote, Status.NO_SPACE, this);
        long cost = Math.multiplyExact(quantity, quote.unitPrice);
        if (buyer.coins < cost) return new Proposal(quote, Status.SHORT_CASH, this);

        Account paid = new Account(seller.units - quantity, seller.capacity, Math.addExact(seller.coins, cost));
        Account stocked = new Account(buyer.units + quantity, buyer.capacity, buyer.coins - cost);
        TradeLedger result = new TradeLedger(key, Math.incrementExact(revision), quote.event,
                loading ? paid : source, loading ? stocked : paid, loading ? destination : stocked);
        return new Proposal(quote, Status.ACCEPTED, result);
    }
}
