package cn.crownatlas;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.zip.CRC32;

/**
 * One server-thread index per save. Register an existing in-hand serial once.
 * A owns the actual lot and mount. Keep this index in the same transaction as
 * the lot, and gate hand use (including sale, weight and consignment) on inHand.
 * Neither the mount entity nor this index receives a second copy of the goods.
 */
final class PackCargo {
    record Stamp(UUID world, long revision) {}

    // A null horse is a hand location in the index only. A missing endpoint
    // in a player request is never interpreted as an instruction to unload.
    record Holding(UUID owner, UUID horse, boolean lost) {}

    sealed interface Place permits Hand, Mount {
        int slots();
    }

    // Total available places for registered serials, including occupied ones.
    record Hand(int slots) implements Place {}

    // Sample both endpoints on the server at execution, never from the menu.
    // Same 3D reach and visibility requirement as PackWorkWire / FreightWire.
    record Mount(UUID world, UUID horse, UUID owner, int slots, boolean loaded, boolean alive,
                 boolean sameDimension, boolean visible, double distanceSquared) implements Place {}

    private final UUID world;
    private final TreeMap<Long, Holding> lots = new TreeMap<>();
    private final TreeSet<Long> released = new TreeSet<>();
    private long revision;

    PackCargo(UUID world) {
        if (!valid(world)) throw new IllegalArgumentException("Missing world identity");
        this.world = world;
    }

    private static boolean valid(UUID id) { return id != null && !ZERO.equals(id); }

    Stamp stamp() { return new Stamp(world, revision); }
    Holding holding(long serial) { return lots.get(serial); }

    boolean inHand(UUID actor, long serial) {
        var item = lots.get(serial);
        return item != null && item.owner.equals(actor) && item.horse == null;
    }

    boolean register(Stamp expected, UUID owner, long serial) {
        if (!stamp().equals(expected) || !valid(owner) || serial <= 0 || lots.containsKey(serial)
                || released.contains(serial)
                || revision >= Long.MAX_VALUE - carried()) return false;
        lots.put(serial, new Holding(owner, null, false));
        revision++;
        return true;
    }

    /** Final exit of a real hand lot in the same transaction as its sale or
     * permanent handover. Keep only the spent serial, never a hand slot. */
    boolean release(Stamp expected, UUID owner, long serial) {
        if (!stamp().equals(expected) || !inHand(owner, serial) || revision >= Long.MAX_VALUE - carried()) return false;
        lots.remove(serial);
        released.add(serial);
        revision++;
        return true;
    }

    private int carried() {
        int count = 0;
        for (var item : lots.values()) if (item.horse != null && !item.lost) count++;
        return count;
    }

    private boolean accessible(UUID actor, Place place) {
        if (place == null || place.slots() < 0) return false;
        if (place instanceof Hand) return true;
        var m = (Mount) place;
        return world.equals(m.world) && valid(m.horse) && !actor.equals(m.horse) && actor.equals(m.owner)
                && m.loaded && m.alive && m.sameDimension && m.visible
                && m.distanceSquared >= 0 && m.distanceSquared <= 25;
    }

    private static UUID horse(Place place) {
        return place instanceof Mount m ? m.horse : null;
    }

    /** One replacement even for a direct horse-to-horse transfer. No transient hand slot. */
    boolean move(Stamp expected, UUID actor, long serial, Place from, Place to) {
        var item = lots.get(serial);
        if (!stamp().equals(expected) || item == null || item.lost || !item.owner.equals(actor)
                || !accessible(actor, from) || !accessible(actor, to)) return false;
        UUID next = horse(to);
        if (!Objects.equals(item.horse, horse(from)) || Objects.equals(item.horse, next)) return false;

        int used = 0;
        for (var other : lots.values()) {
            if (!Objects.equals(other.horse, next)) continue;
            if (next != null && (other.lost || !other.owner.equals(actor))) return false;
            if (other.owner.equals(actor)) used++;
        }
        if (used >= to.slots()) return false;
        // As in Freight.transfer, reserve a last unload for each carried lot.
        int change = (next == null ? 0 : 1) - (item.horse == null ? 0 : 1);
        if (revision >= Long.MAX_VALUE - carried() - change) return false;
        lots.put(serial, new Holding(actor, next, false));
        revision++;
        return true;
    }

    /** Only a confirmed permanent loss from the mount owner. Never call on chunk unload.
     * A delayed callback must carry the stamp observed at loss, not a newly issued one. */
    boolean lost(Stamp expected, UUID owner, UUID horse) {
        if (!stamp().equals(expected) || !valid(owner) || !valid(horse)) return false;
        boolean found = false;
        for (var item : lots.values()) {
            if (!horse.equals(item.horse)) continue;
            if (!owner.equals(item.owner) || item.lost) return false;
            found = true;
        }
        if (!found) return false;
        lots.replaceAll((serial, item) -> horse.equals(item.horse) ? new Holding(owner, horse, true) : item);
        revision++;
        return true;
    }

    // Big endian. Header: version, world UUID, revision, count. Rows in serial
    // order: serial, owner, location byte, horse UUID (zero for hand). After the
    // first release v2 adds a count and the sorted spent serials before the CRC32.
    private static final int V1 = 1, V2 = 2, HEADER = 32, ROW = 41, CHECK = 4;
    private static final UUID ZERO = new UUID(0, 0);

    byte[] snapshot() {
        long tail = released.isEmpty() ? 0 : Integer.BYTES + (long) Long.BYTES * released.size();
        var out = ByteBuffer.allocate(Math.toIntExact(HEADER + (long) ROW * lots.size() + tail + CHECK));
        out.putInt(released.isEmpty() ? V1 : V2);
        writeId(out, world);
        out.putLong(revision).putInt(lots.size());
        lots.forEach((serial, item) -> {
            out.putLong(serial);
            writeId(out, item.owner);
            out.put((byte) (item.horse == null ? 0 : item.lost ? 2 : 1));
            writeId(out, item.horse == null ? ZERO : item.horse);
        });
        if (!released.isEmpty()) {
            out.putInt(released.size());
            released.forEach(out::putLong);
        }
        out.putInt(check(out.array()));
        return out.array();
    }

    /** Reject a foreign or damaged index. Its caller must preserve the original bytes. */
    static PackCargo restore(UUID world, byte[] bytes) {
        if (!valid(world) || bytes == null || bytes.length < HEADER + CHECK) throw bad();
        var in = ByteBuffer.wrap(bytes);
        int version = in.getInt();
        if (in.getInt(bytes.length - CHECK) != check(bytes) || (version != V1 && version != V2)
                || !world.equals(readId(in))) throw bad();
        var result = new PackCargo(world);
        long revision = in.getLong();
        int count = in.getInt();
        long tail = in.remaining() - (long) ROW * count - CHECK;
        if (count < 0 || (version == V1 ? tail != 0 : tail < Integer.BYTES)) throw bad();
        long previous = 0, minimum = count;
        Map<UUID, Holding> horses = new HashMap<>();
        for (int i = 0; i < count; i++) {
            long serial = in.getLong();
            UUID owner = readId(in);
            int state = in.get();
            UUID horse = readId(in);
            if (serial <= previous || !valid(owner) || state < 0 || state > 2 || state == 0 && !ZERO.equals(horse)) throw bad();
            previous = serial;
            var item = new Holding(owner, state == 0 ? null : horse, state == 2);
            if (state != 0) {
                var prior = horses.putIfAbsent(horse, item);
                if (!valid(horse) || horse.equals(owner) || prior != null && !prior.equals(item)) throw bad();
                minimum++; // The item must have left the hand at least once.
                if (item.lost && prior == null) minimum++;
            }
            result.lots.put(serial, item);
        }
        if (version == V2) {
            int n = in.getInt();
            if (n < 1 || in.remaining() != (long) Long.BYTES * n + CHECK) throw bad();
            previous = 0;
            for (int i = 0; i < n; i++) {
                long serial = in.getLong();
                if (serial <= previous || result.lots.containsKey(serial)) throw bad();
                result.released.add(serial);
                previous = serial;
            }
            minimum += 2L * n; // Register, then release each spent serial.
        }
        if (minimum == 0 && revision != 0 || revision < minimum || revision > Long.MAX_VALUE - result.carried()) throw bad();
        result.revision = revision;
        return result;
    }

    private static void writeId(ByteBuffer out, UUID id) {
        out.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
    }

    private static UUID readId(ByteBuffer in) { return new UUID(in.getLong(), in.getLong()); }

    private static int check(byte[] bytes) {
        var crc = new CRC32();
        crc.update(bytes, 0, bytes.length - CHECK);
        return (int) crc.getValue();
    }

    private static IllegalArgumentException bad() {
        return new IllegalArgumentException("Invalid pack cargo snapshot");
    }
}
