package cn.crownatlas;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * One existing dwelling per world, owned by the server thread. The caller
 * supplies the surveyed plan, checks public protection and handles payment,
 * world events and persistence. Opening a door is not a change to its blocks.
 */
final class HouseDeed {
    static final int VERSION = 1;
    private static final UUID NIL = new UUID(0, 0);

    record Key(String dimension, String houseId) {
        Key {
            if (dimension == null || !dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")
                    || houseId == null || houseId.isEmpty() || houseId.codePoints().anyMatch(c ->
                    Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c)
                    || Character.getType(c) == Character.SURROGATE))
                throw new IllegalArgumentException("Invalid dimension or stable house ID");
        }
    }

    /** Absolute block coordinates in the key's dimension. */
    record Cell(int x, int y, int z) {}

    /**
     * min and max include the walls, floor and ceiling. Only surveyed interior
     * candidates may be decorated. Reserve shared walls, both halves of doors,
     * load-bearing blocks and the full headroom of public passageways. A
     * reservation always wins, including when the survey lists a cell twice.
     */
    record Plan(Key key, Cell min, Cell max, Set<Cell> interior, Set<Cell> reserved) {
        Plan {
            if (key == null || min == null || max == null || (long) max.x - min.x < 2
                    || (long) max.y - min.y < 2 || (long) max.z - min.z < 2)
                throw new IllegalArgumentException("Invalid house envelope");
            try {
                interior = Set.copyOf(interior);
                reserved = Set.copyOf(reserved);
            } catch (NullPointerException invalid) {
                throw new IllegalArgumentException("Missing survey or cell", invalid);
            }
        }

        boolean contains(Cell c) {
            return c != null && min.x <= c.x && c.x <= max.x && min.y <= c.y && c.y <= max.y
                    && min.z <= c.z && c.z <= max.z;
        }

        /** Available for inspection before purchase. No ownership is granted here. */
        boolean editable(Cell c) {
            return c != null && min.x < c.x && c.x < max.x && min.y < c.y && c.y < max.y
                    && min.z < c.z && c.z < max.z && interior.contains(c) && !reserved.contains(c);
        }
    }

    /** Server-side handle. Send a separate menu token and keep this exact object. */
    record Ticket(UUID buyer) {}

    /** The only states are vacant (null owner, revision 0) and sold (revision 1). */
    record Snapshot(int version, Key key, UUID owner, long revision) {}

    private final Plan plan;
    private Snapshot state;
    private Ticket pending;

    private HouseDeed(Plan plan, Snapshot state) {
        this.plan = plan;
        this.state = state;
    }

    static HouseDeed vacant(Plan plan) {
        if (plan == null) throw new IllegalArgumentException("Missing house plan");
        return new HouseDeed(plan, new Snapshot(VERSION, plan.key, null, 0));
    }

    /** Use the server's current plan. An invalid or newer save must never become a vacant house. */
    static HouseDeed restore(Plan plan, Snapshot saved) {
        if (plan == null || saved == null || saved.version != VERSION || !plan.key.equals(saved.key)
                || NIL.equals(saved.owner) || saved.revision != (saved.owner == null ? 0 : 1))
            throw new IllegalArgumentException("Invalid house deed");
        return new HouseDeed(plan, saved);
    }

    Snapshot snapshot() { return state; }

    boolean owns(UUID player) {
        return state.owner != null && state.owner.equals(player);
    }

    /** A new valid offer supersedes the previous one. Tickets never survive a reload. */
    Ticket offer(UUID buyer) {
        if (state.owner != null || buyer == null || NIL.equals(buyer)) return null;
        pending = new Ticket(buyer);
        return pending;
    }

    /** Confirm once, after the server has checked the current offer and funds. */
    boolean claim(Ticket ticket, UUID buyer) {
        if (ticket == null || ticket != pending || !ticket.buyer.equals(buyer)) return false;
        state = new Snapshot(VERSION, plan.key, buyer, 1);
        pending = null;
        return true;
    }

    /** Provide every changed block of one operation, including secondary blocks. */
    boolean allows(Key key, UUID player, Collection<Cell> affected) {
        if (!owns(player) || !plan.key.equals(key) || affected == null) return false;
        Object[] cells = affected.toArray();
        if (cells.length == 0) return false;
        for (Object cell : cells)
            if (!(cell instanceof Cell c) || !plan.editable(c)) return false;
        return true;
    }
}
