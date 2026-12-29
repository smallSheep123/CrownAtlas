package cn.crownatlas.provisions;

import java.math.BigInteger;
import java.util.UUID;
import static cn.crownatlas.provisions.SquadProvisions.*;
import static cn.crownatlas.provisions.SquadProvisions.Result.*;

public final class SquadProvisionsCheck {
    private static final UUID ID = new UUID(1, 2);
    private static final Policy PLAN = new Policy(10, 2, 3, 7);

    public static void main(String[] args) {
        delivery();
        meals();
        catchUp();
        invalid();
        System.out.println("SquadProvisionsCheck OK: camp + carried + consumed, morale, clock, catch-up and replay");
    }

    private static SquadProvisions state(long carried, int morale) {
        return new SquadProvisions(ID, 0, 0, 0, 10, PLAN, new Stock(8, carried, 10, 0), morale);
    }

    private static SquadProvisions reload(SquadProvisions s) {
        return new SquadProvisions(s.squad(), s.revision(), s.lastEvent(), s.runtime(), s.nextMeal(),
                s.policy(), s.stock(), s.morale());
    }

    private static BigInteger total(Stock s) {
        return BigInteger.valueOf(s.camp()).add(BigInteger.valueOf(s.carried())).add(BigInteger.valueOf(s.consumed()));
    }

    private static SquadProvisions verify(Proposal p, Result result) {
        check(p.result() == result && total(p.before().stock()).equals(total(p.after().stock())));
        if (result != FED && result != SHORT && result != SUPPLIED) check(p.before() == p.after());
        return p.after();
    }

    private static void delivery() {
        var e = new Event(ID, 1, 0, 9);
        var s = state(2, 50);
        verify(s.supply(e, 9), UNAVAILABLE);
        verify(state(3, 50).supply(e, 8), UNAVAILABLE);
        verify(s.supply(new Event(ID, 1, 0, 10), 1), DUE_FIRST);
        var full = reload(verify(s.supply(e, 8), SUPPLIED));
        check(full.stock().equals(new Stock(0, 10, 10, 0)) && full.morale() == 50);
        verify(full.supply(e, 8), STALE);
        verify(full.supply(new Event(ID, 2, 1, 8), 1), STALE);
        verify(full.supply(new Event(new UUID(1, 3), 2, 1, 9), 1), STALE);
        var fed = verify(full.meal(new Event(ID, 2, 1, 10), 10, 4), FED);
        check(fed.stock().equals(new Stock(0, 2, 10, 8)) && fed.morale() == 53);
    }

    private static void meals() {
        var due = new Event(ID, 1, 0, 10);
        verify(state(8, 50).meal(new Event(ID, 1, 0, 9), 10, 4), NOT_DUE);
        for (int portions = 0; portions <= 10; portions++) {
            for (int morale = 0; morale <= 100; morale++) {
                var meal = state(portions, morale).meal(due, 10, 4);
                var after = reload(verify(meal, portions < 8 ? SHORT : FED));
                check(meal.missing() == (portions < 8 ? 8 - portions : 0));
                check(after.morale() == (portions < 8 ? Math.max(0, morale - 7) : Math.min(100, morale + 3)));
                check(after.stock().consumed() == Math.min(portions, 8));
                verify(after.meal(due, 10, 4), STALE);
                verify(after.meal(new Event(ID, 2, 1, 11), 10, 4), STALE);
            }
        }
    }

    private static void catchUp() {
        var a = state(10, 50);
        var b = a;
        for (int i = 1; i <= 3; i++) {
            Result result = i == 1 ? FED : SHORT;
            a = verify(a.meal(new Event(ID, i, i - 1, i * 10), i * 10, 4), result);
            b = reload(verify(b.meal(new Event(ID, i, i - 1, 31), i * 10, 4), result));
        }
        check(a.equals(b) && b.nextMeal() == 40 && b.stock().consumed() == 10 && b.morale() == 39);
        verify(b.meal(new Event(ID, 4, 3, 31), 40, 4), NOT_DUE);
    }

    private static void invalid() {
        reject(IllegalArgumentException.class, () -> state(11, 0));
        reject(IllegalArgumentException.class, () -> state(0, -1));
        reject(IllegalArgumentException.class, () -> state(0, 101));
        reject(IllegalArgumentException.class, () -> new Policy(0, 1, 1, 1));
        var e = new Event(ID, 1, 0, 10);
        reject(IllegalArgumentException.class, () -> state(0, 20).meal(e, 10, 0));
        reject(IllegalArgumentException.class, () -> state(0, 20).supply(e, 0));
        var large = new SquadProvisions(ID, 0, 0, 0, 10, new Policy(1, Long.MAX_VALUE, 1, 1),
                new Stock(0, 1, 1, 0), 50);
        reject(ArithmeticException.class, () -> large.meal(e, 10, 2));
        var late = new SquadProvisions(ID, 0, 0, 0, Long.MAX_VALUE, PLAN, large.stock(), 1);
        reject(ArithmeticException.class, () -> late.meal(new Event(ID, 1, 0, Long.MAX_VALUE), Long.MAX_VALUE, 1));
    }

    private static void reject(Class<? extends RuntimeException> type, Runnable action) {
        try {
            action.run();
            throw new AssertionError("Invalid input accepted");
        } catch (RuntimeException ex) {
            if (!type.isInstance(ex)) throw ex;
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
