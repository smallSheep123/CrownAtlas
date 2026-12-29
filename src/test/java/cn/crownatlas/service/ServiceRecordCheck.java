package cn.crownatlas.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import static cn.crownatlas.service.ServiceRecord.*;
import static cn.crownatlas.service.ServiceRecord.Deed.*;
import static cn.crownatlas.service.ServiceRecord.Order.*;
import static cn.crownatlas.service.ServiceRecord.Role.*;

public final class ServiceRecordCheck {
    private static final UUID PLAYER = new UUID(0, 1);
    private static final UUID TERM = new UUID(1, 2);
    private static final UUID OTHER = new UUID(1, 3);
    private static final List<UUID> FOUR = List.of(new UUID(2, 1), new UUID(2, 2), new UUID(2, 3), new UUID(2, 4));
    private static final Award FIRST = new Award("ford", Set.of(COVER_RETREAT, RESCUE), 2);

    public static void main(String[] args) {
        var free = civilian(PLAYER, TERM);
        check(free.apply(TERM, 1, FIRST).merit() == 0 && !free.canDirect(FOUR.get(0)));
        var soldier = free.apply(TERM, 1, ENLIST).apply(TERM, 2, new Roster(FOUR));
        check(soldier.role() == SOLDIER && soldier.troops().isEmpty());
        var credited = soldier.apply(TERM, 3, FIRST);
        check(credited.merit() == 2 && credited.credited().size() == 1);
        check(reload(credited).apply(TERM, 3, FIRST).equals(credited));
        var again = credited.apply(TERM, 4, new Award("ford", Set.of(RESCUE), 8));
        check(again.merit() == 2);
        check(again.apply(OTHER, 5, RETIRE) == again);
        check(again.apply(TERM, 5, new Offer(3, true, 4, true)).role() == SOLDIER);
        check(again.apply(TERM, 5, new Offer(2, false, 4, true)).role() == SOLDIER);
        check(again.apply(TERM, 5, new Offer(2, true, 0, true)).role() == SOLDIER);
        var veteran = again.apply(TERM, 5, new Offer(2, true, 4, false));
        check(veteran.role() == VETERAN && veteran.merit() == 2 && veteran.allowance() == 0);
        check(veteran.apply(TERM, 5, new Offer(2, true, 4, true)) == veteran);
        var advanced = veteran.apply(TERM, 6, new Award("port", Set.of(HOLD_OBJECTIVE), 1));
        check(advanced.merit() == 3 && advanced.role() == VETERAN);

        for (int limit = 1; limit <= 4; limit++) {
            var leader = advanced.apply(TERM, 7, new Offer(2, true, limit, true));
            check(leader.role() == LEADER && leader.troops().isEmpty());
            var unit = leader.apply(TERM, 8, new Roster(FOUR.subList(0, limit)));
            check(unit.troops().size() == limit && unit.canDirect(FOUR.get(0)) && !unit.canDirect(OTHER));
            var excess = unit.apply(TERM, 9, new Roster(List.of(FOUR.get(0), FOUR.get(1),
                    FOUR.get(2), FOUR.get(3), OTHER)));
            check(excess.troops().equals(unit.troops()) && !excess.canDirect(OTHER));
            check(leader.apply(TERM, 8, new Roster(FOUR)).troops().size() == (limit == 4 ? 4 : 0));
            var deputy = reload(unit.apply(TERM, 9, DELEGATE));
            check(deputy.troops().equals(unit.troops()) && !deputy.canDirect(FOUR.get(0)));
            check(deputy.apply(TERM, 10, RESUME).canDirect(FOUR.get(0)));
            var returned = deputy.apply(TERM, 10, RELINQUISH);
            check(returned.role() == VETERAN && returned.troops().isEmpty() && returned.merit() == 3);
            var retired = reload(deputy.apply(TERM, 10, RETIRE));
            check(retired.role() == RETIRED && retired.troops().isEmpty() && retired.allowance() == 0);
            check(retired.apply(TERM, 11, ENLIST) == retired);
        }
        reject(() -> new Offer(1, true, 5, true));
        reject(() -> new Award("fort", Set.of(), 2));
        reject(() -> new Roster(List.of(OTHER, OTHER)));
        reject(() -> free.apply(TERM, 2, ENLIST));
        reject(() -> new ServiceRecord(PLAYER, TERM, 1, SOLDIER, 1, Set.of("a"), 1, List.of(OTHER)));
        reject(() -> new ServiceRecord(PLAYER, TERM, 1, LEADER, 1, Set.of("a"), 1, List.of(PLAYER)));
        var max = soldier.apply(TERM, 3, new Award("one", Set.of(RESCUE), Long.MAX_VALUE));
        try {
            max.apply(TERM, 4, FIRST);
            throw new AssertionError("Merit wrapped");
        } catch (ArithmeticException expected) {
            check(max.credited().size() == 1);
        }
        System.out.println("ServiceRecordCheck OK: merit, voluntary command, 1..4 troops, delegation, return");
    }

    private static ServiceRecord reload(ServiceRecord s) {
        return new ServiceRecord(s.player(), s.term(), s.sequence(), s.role(), s.merit(), s.credited(),
                s.allowance(), s.troops());
    }

    private static void reject(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("Invalid state accepted");
        } catch (IllegalArgumentException expected) {
            // Invalid input is rejected before a replacement can be published.
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
