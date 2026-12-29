package cn.crownatlas.trade;

import java.math.BigInteger;
import static cn.crownatlas.trade.TradeLedger.*;
import static cn.crownatlas.trade.TradeLedger.Side.*;
import static cn.crownatlas.trade.TradeLedger.Status.*;
import static cn.crownatlas.trade.TradeLedger.Stop.*;

public final class TradeLedgerCheck {
    private static final Key KEY = new Key("mill", "cart", "port", "grain");

    public static void main(String[] args) {
        journey();
        thresholds();
        invalid();
        System.out.println("TradeLedgerCheck OK: 468 buy + 468 sell boundaries, replay, capacity and overflow");
    }

    private static TradeLedger fresh() {
        return new TradeLedger(KEY, 0, 0, new Account(9, 10, 5),
                new Account(0, 5, 35), new Account(2, 7, 50));
    }

    private static TradeLedger reload(TradeLedger r) {
        return new TradeLedger(r.key(), r.revision(), r.lastEvent(), r.source(), r.cart(), r.destination());
    }

    private static TradeLedger test(TradeLedger before, Quote quote, Stop stop, Status expected) {
        Proposal result = before.propose(quote, stop);
        check(result.status() == expected);
        TradeLedger after = result.after();
        if (expected != ACCEPTED) check(after == before);
        check(sum(before, true).equals(sum(after, true)));
        check(sum(before, false).equals(sum(after, false)));
        return after;
    }

    private static BigInteger sum(TradeLedger r, boolean money) {
        BigInteger total = BigInteger.ZERO;
        for (Account a : new Account[]{r.source(), r.cart(), r.destination()}) {
            total = total.add(BigInteger.valueOf(money ? a.coins() : a.units()));
        }
        return total;
    }

    private static void journey() {
        Quote buy = new Quote(KEY, 8, 0, BUY_AT_SOURCE, 5, 7);
        Quote sell = new Quote(KEY, 9, 1, SELL_AT_DESTINATION, 5, 10);
        test(fresh(), new Quote(KEY, 1, 0, SELL_AT_DESTINATION, 1, 1), DESTINATION, SHORT_STOCK);
        test(fresh(), buy, DESTINATION, UNAVAILABLE);
        TradeLedger loaded = reload(test(fresh(), buy, SOURCE, ACCEPTED));
        check(loaded.source().equals(new Account(4, 10, 40)));
        check(loaded.cart().equals(new Account(5, 5, 0)));
        test(loaded, buy, SOURCE, STALE);
        test(loaded, new Quote(KEY, 8, 1, SELL_AT_DESTINATION, 5, 10), DESTINATION, STALE);
        test(loaded, new Quote(KEY, 10, 0, SELL_AT_DESTINATION, 5, 10), DESTINATION, STALE);
        var other = new Key("mill", "other", "port", "grain");
        test(loaded, new Quote(other, 9, 1, SELL_AT_DESTINATION, 5, 10), DESTINATION, STALE);
        for (Stop stop : new Stop[]{SOURCE, IN_TRANSIT, BLOCKED}) {
            test(loaded, sell, stop, UNAVAILABLE);
        }
        TradeLedger delivered = reload(test(loaded, sell, DESTINATION, ACCEPTED));
        check(delivered.destination().equals(new Account(7, 7, 0)));
        check(delivered.cart().equals(new Account(0, 5, 50)));
        check(delivered.source().equals(loaded.source()));
        test(delivered, sell, DESTINATION, STALE);
        check(delivered.revision() == 2 && delivered.lastEvent() == 9);
    }

    private static void thresholds() {
        Quote quote = new Quote(KEY, 1, 0, BUY_AT_SOURCE, 3, 3);
        Quote sale = new Quote(KEY, 2, 1, SELL_AT_DESTINATION, 3, 3);
        for (int stock = 0; stock <= 5; stock++) {
            for (int capacity = 0; capacity <= 5; capacity++) {
                for (int coins = 0; coins <= 12; coins++) {
                    var before = new TradeLedger(KEY, 0, 0, new Account(stock, 5, 1),
                            new Account(0, capacity, coins), new Account(0, 1, Long.MAX_VALUE));
                    Status expected = stock < 3 ? SHORT_STOCK : capacity < 3 ? NO_SPACE
                            : coins < 9 ? SHORT_CASH : ACCEPTED;
                    var after = test(before, quote, SOURCE, expected);
                    if (expected == ACCEPTED) {
                        check(after.cart().units() == 3 && after.source().coins() == 10);
                        check(after.source().units() == stock - 3 && after.cart().coins() == coins - 9);
                        test(reload(after), quote, SOURCE, STALE);
                    }

                    // Mirror the constraints on delivery. The destination already holds two units.
                    var loaded = new TradeLedger(KEY, 1, 1, new Account(4, 5, Long.MAX_VALUE),
                            new Account(stock, 5, 1), new Account(2, 2 + capacity, coins));
                    var sold = test(loaded, sale, DESTINATION, expected);
                    check(sold.source().equals(loaded.source()));
                    if (expected == ACCEPTED) {
                        check(sold.destination().equals(new Account(5, 2 + capacity, coins - 9)));
                        check(sold.cart().equals(new Account(stock - 3, 5, 10)));
                        check(sold.lastEvent() == 2 && sold.revision() == 2);
                        test(reload(sold), sale, DESTINATION, STALE);
                    }
                }
            }
        }
    }

    private static void invalid() {
        reject(IllegalArgumentException.class, () -> new Key("a", "a", "b", "x"));
        reject(IllegalArgumentException.class, () -> new Account(3, 2, 0));
        reject(IllegalArgumentException.class, () -> new Account(0, 2, -1));
        reject(IllegalArgumentException.class, () -> new Quote(KEY, 1, 0, BUY_AT_SOURCE, 0, 7));
        reject(IllegalArgumentException.class, () -> new Quote(KEY, 1, 0, BUY_AT_SOURCE, 1, -1));
        reject(ArithmeticException.class, () -> fresh().propose(
                new Quote(KEY, 1, 0, BUY_AT_SOURCE, 2, Long.MAX_VALUE), SOURCE));
        var rich = new TradeLedger(KEY, 0, 0, new Account(1, 1, Long.MAX_VALUE),
                fresh().cart(), fresh().destination());
        reject(ArithmeticException.class, () -> rich.propose(
                new Quote(KEY, 1, 0, BUY_AT_SOURCE, 1, 1), SOURCE));
        check(rich.source().units() == 1 && rich.cart().coins() == 35);
    }

    private static void reject(Class<? extends RuntimeException> type, Runnable action) {
        try {
            action.run();
            throw new AssertionError("Invalid trade accepted");
        } catch (RuntimeException ex) {
            if (!type.isInstance(ex)) throw ex;
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
