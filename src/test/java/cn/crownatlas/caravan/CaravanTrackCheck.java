package cn.crownatlas.caravan;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import static cn.crownatlas.caravan.CaravanTrack.*;
import static cn.crownatlas.caravan.CaravanTrack.Owner.*;

public final class CaravanTrackCheck {
    private static final UUID CART = new UUID(1, 1);
    private static final UUID DRIVER = new UUID(1, 2);
    private static final Trip TRIP = new Trip(CART, 9, "test:valley", "mill-port-mill", 10_001, List.of(DRIVER));

    public static void main(String[] args) {
        ownership();
        compareTrips();
        limits();
        System.out.println("CaravanTrackCheck OK: owner handoff, re-entry, blockage, 72000 ticks, reload, extremes");
    }

    private static CaravanTrack start(Owner owner) {
        return new CaravanTrack(TRIP, owner, 0, 100, 0);
    }

    private static CaravanTrack reload(CaravanTrack state) {
        Trip t = state.trip();
        var crew = new ArrayList<>(t.crew());
        Trip copy = new Trip(t.cart(), t.journey(), t.dimension(), t.route(), t.length(), crew);
        crew.clear();
        var restored = new CaravanTrack(copy, state.owner(), state.revision(), state.runtime(), state.progress());
        check(state.equals(restored));
        return restored;
    }

    private static void ownership() {
        var near = start(ENTITY);
        var old = near.ticket();
        var distant = reload(near.advance(old, 110, 100, DISTANT));
        check(distant.owner() == DISTANT && distant.progress() == 1000 && distant.revision() == 1);
        check(distant.advance(old, 110, 100, DISTANT) == distant);
        check(distant.advance(old, 120, 100, ENTITY) == distant);
        var stopped = distant.advance(distant.ticket(), 120, 0, DISTANT);
        check(stopped.runtime() == 120 && stopped.progress() == 1000);
        var back = reload(stopped.advance(stopped.ticket(), 120, 100, ENTITY));
        check(back.progress() == 1000 && back.owner() == ENTITY && back.trip().equals(TRIP));
        check(back.advance(old, 130, 100, ENTITY) == back);
        check(back.advance(new Ticket(CART, 8, ENTITY, 3), 130, 100, ENTITY) == back);
        check(back.advance(new Ticket(DRIVER, 9, ENTITY, 3), 130, 100, ENTITY) == back);
        check(back.advance(new Ticket(CART, 9, DISTANT, 3), 130, 100, ENTITY) == back);
        check(back.advance(back.ticket(), 120, 100, ENTITY) == back);
        check(back.advance(back.ticket(), 121, 100, ENTITY).progress() == 1100);
    }

    private static void compareTrips() {
        for (Owner owner : Owner.values()) {
            var r = start(owner);
            var before = r.advance(r.ticket(), 200, 100, owner);
            check(!before.arrived() && before.progress() == 10_000);
            for (long end : new long[]{201, 202, Long.MAX_VALUE}) {
                var done = r.advance(r.ticket(), end, 100, owner);
                check(done.arrived() && done.runtime() == 201 && done.progress() == 10_001);
                check(done.advance(done.ticket(), 300, 100, DISTANT) == done);
            }
        }

        var longTrip = new Trip(CART, 10, "test:valley", "round", 2_000_000, List.of(DRIVER));
        var near = new CaravanTrack(longTrip, ENTITY, 0, 0, 0);
        var far = new CaravanTrack(longTrip, DISTANT, 0, 0, 0);
        var mixed = near;
        for (int tick = 1; tick <= 72_000; tick++) {
            near = near.advance(near.ticket(), tick, 13, ENTITY);
            var old = mixed.ticket();
            Owner owner = (tick / 97) % 2 == 0 ? ENTITY : DISTANT;
            mixed = mixed.advance(old, tick, 13, owner);
            check(mixed.advance(old, tick + 1, 13, owner) == mixed);
            if (tick % 24_000 == 0) mixed = reload(mixed);
        }
        far = far.advance(far.ticket(), 72_000, 13, DISTANT);
        check(mixed.progress() == 936_000 && near.progress() == mixed.progress());
        check(far.progress() == near.progress() && far.runtime() == mixed.runtime());
        check(mixed.trip().equals(far.trip()) && mixed.trip().crew().equals(List.of(DRIVER)));
    }

    private static void limits() {
        var r = start(ENTITY);
        reject(() -> r.advance(r.ticket(), 99, 1, ENTITY));
        reject(() -> r.advance(r.ticket(), 100, -1, DISTANT));
        reject(() -> new CaravanTrack(TRIP, ENTITY, 0, 0, 10_002));
        reject(() -> new Trip(CART, 9, "d", "r", 1, List.of(DRIVER, DRIVER)));
        check(r.advance(r.ticket(), Long.MAX_VALUE, Long.MAX_VALUE, DISTANT).runtime() == 101);
        var max = new CaravanTrack(TRIP, ENTITY, Long.MAX_VALUE, 1, 0);
        try {
            max.advance(max.ticket(), 1, 0, DISTANT);
            throw new AssertionError("Revision wrapped");
        } catch (ArithmeticException expected) {
            check(max.owner() == ENTITY);
        }
    }

    private static void reject(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Invalid input accepted");
        } catch (IllegalArgumentException expected) {
            // Invalid track cannot replace the previous owner.
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
