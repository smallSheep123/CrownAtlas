package cn.crownatlas;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32;
import static cn.crownatlas.PackCargo.*;

/** JDK 17 only. Run with PackCargo, Freight and trade/TradeLedger. No entity or wallet writes. */
public final class PackCargoCheck {
    private static final UUID WORLD = new UUID(1, 1), ELSEWHERE = new UUID(1, 2);
    private static final UUID ALICE = new UUID(2, 1), BOB = new UUID(2, 2);
    private static final UUID BAY = new UUID(3, 1), GREY = new UUID(3, 2);
    private static final Hand HAND = new Hand(2);
    private static final Mount A = mount(BAY, 2, 0), B = mount(GREY, 1, 25);
    private static int checks, rejected, reloads, corrupt;

    private PackCargoCheck() {}

    private static Mount mount(UUID horse, int slots, double d2) {
        return new Mount(WORLD, horse, ALICE, slots, true, true, true, true, d2);
    }

    private static void expect(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    private static void reject(PackCargo c, BooleanSupplier operation, String why) {
        byte[] before = c.snapshot();
        expect(!operation.getAsBoolean() && Arrays.equals(before, c.snapshot()), why);
        rejected++;
    }

    private static PackCargo replay(PackCargo c) {
        byte[] bytes = c.snapshot();
        var loaded = restore(WORLD, bytes);
        expect(loaded.stamp().equals(c.stamp()) && Arrays.equals(loaded.snapshot(), bytes), "unstable snapshot");
        Arrays.fill(bytes, (byte) 0);
        expect(Arrays.equals(loaded.snapshot(), c.snapshot()), "externally mutable bytes");
        reloads++;
        return loaded;
    }

    private static void goods() {
        // Get the real serial from an ordinary purchase. Only the original market
        // has the bale. The world adapter must consult the index before using it.
        var result = Freight.open().trade(ALICE, 6, 0, 6, Freight.Good.SALT, 0, Freight.Cord.BLUE);
        var market = result.after();
        expect(result.result() == Freight.Result.BOUGHT && market.pack(ALICE).size() == 1, "fixture purchase");
        var original = market.pack(ALICE).get(0);
        long id = original.serial();
        var c = replay(new PackCargo(WORLD));
        expect(c.holding(id) == null && !c.inHand(ALICE, id), "empty");
        reject(c, () -> c.move(c.stamp(), ALICE, id, A, HAND), "take from empty horse");
        reject(c, () -> c.register(c.stamp(), null, id), "missing owner");
        reject(c, () -> c.register(c.stamp(), ALICE, 0), "invalid serial");
        var foreign = new PackCargo(ELSEWHERE);
        reject(c, () -> c.register(foreign.stamp(), ALICE, id), "foreign registration");
        expect(c.register(c.stamp(), ALICE, id) && c.inHand(ALICE, id), "register existing bale");
        reject(c, () -> c.register(c.stamp(), BOB, id), "foreign duplicate");
        var load = c.stamp();
        expect(c.move(load, ALICE, id, HAND, A) && !c.inHand(ALICE, id), "load");
        reject(c, () -> c.register(c.stamp(), ALICE, id), "duplicate in transit");
        reject(c, () -> c.move(load, ALICE, id, HAND, A), "repeat load");
        reject(c, () -> c.move(c.stamp(), ALICE, id, HAND, B), "second location");
        reject(c, () -> c.move(c.stamp(), ALICE, id, B, HAND), "wrong horse");
        reject(c, () -> c.move(c.stamp(), BOB, id, A, HAND), "theft");
        reject(c, () -> c.lost(c.stamp(), BOB, BAY), "foreign loss");
        reject(c, () -> c.move(c.stamp(), ALICE, id, A, A), "self transfer");
        var unload = c.stamp();
        var next = replay(c);
        expect(next.move(unload, ALICE, id, A, HAND) && next.inHand(ALICE, id), "take original");
        reject(next, () -> next.move(unload, ALICE, id, A, HAND), "repeat take");
        reject(next, () -> next.move(load, ALICE, id, HAND, A), "old load after return");
        expect(market.pack(ALICE).size() == 1 && market.pack(ALICE).get(0) == original
                && market.custody.isEmpty() && next.holding(id).owner().equals(ALICE), "one unchanged original");
    }

    private static void sale() {
        // One hand slot. B goes onto the horse, then A is bought and sold at port.
        var hand = new Hand(1);
        var c = new PackCargo(WORLD);
        var first = Freight.open().trade(ALICE, 6, 0, 6, Freight.Good.SALT, 0, Freight.Cord.BLUE);
        var market = first.after();
        long b = market.pack(ALICE).get(0).serial();
        expect(c.register(c.stamp(), ALICE, b) && c.move(c.stamp(), ALICE, b, hand, A), "pack B");
        var second = market.trade(ALICE, first.cash(), market.revision, 6, Freight.Good.SALT, 0, Freight.Cord.RED);
        var pair = second.after();
        long a = pair.pack(ALICE).get(1).serial();
        expect(c.register(c.stamp(), ALICE, a), "hold A");
        // Captured from commit 393f3d3 before support for final hand exits.
        byte[] legacy = java.util.HexFormat.of().parseHex(
                "00000001000000000000000100000000000000010000000000000003000000020000000000000001"
                + "00000000000000020000000000000001010000000000000003000000000000000100000000000000"
                + "020000000000000002000000000000000100000000000000000000000000000000003a7b1d59");
        expect(Arrays.equals(c.snapshot(), legacy), "changed v1 encoding");
        var active = restore(WORLD, legacy);
        var sale = active.stamp();
        reject(active, () -> active.move(sale, ALICE, b, A, hand), "hand occupied before sale");
        reject(active, () -> active.release(sale, ALICE, b), "remote sale from horse");
        reject(active, () -> active.release(sale, BOB, a), "foreign sale");
        reject(active, () -> active.release(new Stamp(ELSEWHERE, sale.revision()), ALICE, a), "wrong world sale");
        var sold = pair.trade(ALICE, second.cash(), pair.revision, 7, Freight.Good.SALT, a, Freight.Cord.RED);
        expect(sold.result() == Freight.Result.SOLD && sold.after().pack(ALICE).size() == 1
                && sold.after().pack(ALICE).get(0).serial() == b, "sale fixture");
        expect(active.release(sale, ALICE, a) && !active.inHand(ALICE, a) && active.holding(a) == null, "release A");
        var next = replay(active);
        reject(next, () -> next.release(sale, ALICE, a), "delayed sale");
        reject(next, () -> next.release(next.stamp(), ALICE, a), "repeated sale");
        reject(next, () -> next.register(next.stamp(), BOB, a), "assign sold serial again");
        reject(next, () -> next.move(next.stamp(), ALICE, a, hand, B), "load sold serial");
        byte[] mixed = next.snapshot();
        bad(WORLD, seal(ByteBuffer.wrap(mixed.clone()).putInt(0, 1))); // v1 cannot have spent rows
        bad(WORLD, seal(ByteBuffer.wrap(mixed.clone()).putLong(77, b))); // both live and spent
        bad(WORLD, seal(ByteBuffer.wrap(mixed.clone()).putInt(73, Integer.MAX_VALUE)));
        bad(WORLD, seal(ByteBuffer.wrap(mixed.clone()).putLong(77, 0)));
        bad(WORLD, seal(ByteBuffer.wrap(mixed.clone()).putLong(20, 3)));
        expect(next.move(next.stamp(), ALICE, b, A, hand) && next.inHand(ALICE, b), "hand freed for B");
        reject(next, () -> next.release(sale, ALICE, b), "stale request after B changed hands");
        expect(next.release(next.stamp(), ALICE, b), "final handover");
        var empty = replay(next);
        reject(empty, () -> empty.register(empty.stamp(), ALICE, a), "recreate hand after reload");
        reject(empty, () -> empty.register(empty.stamp(), ALICE, b), "recreate handover after reload");
        bad(WORLD, seal(ByteBuffer.wrap(empty.snapshot()).putLong(44, b))); // duplicate spent serial
        bad(WORLD, seal(ByteBuffer.wrap(empty.snapshot()).putInt(32, 0)));
    }

    private static void identities() {
        UUID nil = new UUID(0, 0);
        try {
            new PackCargo(nil);
            throw new AssertionError("zero world");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
        var c = new PackCargo(WORLD);
        reject(c, () -> c.register(c.stamp(), nil, 1), "zero owner");
        expect(c.register(c.stamp(), ALICE, 1), "real identity");
        reject(c, () -> c.move(c.stamp(), ALICE, 1, HAND, mount(nil, 1, 1)), "zero mount");
        expect(c.move(c.stamp(), ALICE, 1, HAND, A), "real horse");
        for (int at : new int[]{4, 40, 57}) {
            var invalid = seal(ByteBuffer.wrap(c.snapshot()).putLong(at, 0).putLong(at + 8, 0));
            bad(at == 4 ? nil : WORLD, invalid);
        }
    }

    private static void reach() {
        var c = new PackCargo(WORLD);
        expect(c.register(c.stamp(), ALICE, 10), "reach fixture");
        var hidden = new Mount(WORLD, BAY, ALICE, 2, true, true, true, false, 1);
        var unloaded = new Mount(WORLD, BAY, ALICE, 2, false, true, true, true, 1);
        var dead = new Mount(WORLD, BAY, ALICE, 2, true, false, true, true, 1);
        var otherDimension = new Mount(WORLD, BAY, ALICE, 2, true, true, false, true, 1);
        var otherSave = new Mount(ELSEWHERE, BAY, ALICE, 2, true, true, true, true, 1);
        var otherOwner = new Mount(WORLD, BAY, BOB, 2, true, true, true, true, 1);
        var invalid = new Mount[]{hidden, unloaded, dead, otherDimension, otherSave, otherOwner,
                mount(null, 2, 1), mount(BAY, -1, 1), mount(BAY, 2, Math.nextUp(25.0)), mount(BAY, 2, -1),
                mount(BAY, 2, Double.POSITIVE_INFINITY), mount(BAY, 2, Double.NaN), null};
        for (var unavailable : invalid) {
            reject(c, () -> c.move(c.stamp(), ALICE, 10, HAND, unavailable), "unreachable target " + unavailable);
        }
        var inside = mount(BAY, 2, Math.nextDown(25.0));
        expect(c.move(c.stamp(), ALICE, 10, HAND, inside), "inside five blocks");
        var offline = replay(c);
        for (var unavailable : invalid) {
            reject(offline, () -> offline.move(offline.stamp(), ALICE, 10, unavailable, HAND), "unreachable source");
            reject(offline, () -> offline.move(offline.stamp(), ALICE, 10, unavailable, B), "remote swap");
        }
        expect(offline.holding(10).equals(new Holding(ALICE, BAY, false)), "chunk unload is not loss");
        var edge = mount(BAY, 2, 25);
        expect(offline.move(offline.stamp(), ALICE, 10, edge, B), "both at boundary");
        reject(offline, () -> offline.move(offline.stamp(), ALICE, 10, B, unloaded), "swap onto unloaded");
        expect(offline.move(offline.stamp(), ALICE, 10, B, HAND), "return at five blocks");
    }

    private static void transfers() {
        var c = new PackCargo(WORLD);
        for (long id : new long[]{13, 12, 11}) expect(c.register(c.stamp(), ALICE, id), "goods registration");
        expect(c.register(c.stamp(), BOB, 21), "second owner");
        reject(c, () -> c.move(c.stamp(), ALICE, 11, HAND, mount(BAY, 0, 1)), "no panniers");
        expect(c.move(c.stamp(), ALICE, 11, HAND, A), "first slot");
        reject(c, () -> c.move(c.stamp(), ALICE, 11, A, HAND), "hand full");
        expect(c.move(c.stamp(), ALICE, 12, HAND, A), "last slot");
        reject(c, () -> c.move(c.stamp(), ALICE, 13, HAND, A), "mount full");
        var claimed = new Mount(WORLD, BAY, BOB, 5, true, true, true, true, 1);
        reject(c, () -> c.move(c.stamp(), BOB, 21, HAND, claimed), "mixed ownership on one horse");
        var old = c.stamp();
        expect(c.move(old, ALICE, 11, A, B), "direct swap");
        reject(c, () -> c.move(c.stamp(), ALICE, 12, A, B), "swap onto full horse");
        reject(c, () -> c.lost(old, ALICE, BAY), "old callback must not lose remaining cargo");
        expect(c.move(c.stamp(), ALICE, 11, B, A), "return to first horse");
        var saved = replay(c);
        reject(saved, () -> saved.move(old, ALICE, 11, A, B), "stale swap after round trip");
        reject(saved, () -> saved.lost(old, ALICE, BAY), "stale loss after round trip");
        var foreign = new Stamp(ELSEWHERE, saved.stamp().revision());
        reject(saved, () -> saved.lost(foreign, ALICE, BAY), "foreign loss stamp");
        reject(saved, () -> saved.move(foreign, ALICE, 11, A, B), "foreign move stamp");
        expect(saved.move(saved.stamp(), ALICE, 13, HAND, B), "load other horse");
        var event = saved.stamp();
        expect(saved.lost(event, ALICE, BAY), "both lots lost");
        var after = replay(saved);
        reject(after, () -> after.lost(event, ALICE, BAY), "replayed loss");
        reject(after, () -> after.lost(after.stamp(), ALICE, BAY), "duplicate loss");
        for (long id : new long[]{11, 12}) {
            expect(after.holding(id).equals(new Holding(ALICE, BAY, true)), "exact loss record");
            reject(after, () -> after.release(after.stamp(), ALICE, id), "release lost item");
            reject(after, () -> after.register(after.stamp(), ALICE, id), "lost serial recycled");
            reject(after, () -> after.move(after.stamp(), ALICE, id, A, HAND), "recover without original");
        }
        reject(after, () -> after.move(after.stamp(), ALICE, 13, B, A), "reload lost horse");
        expect(after.move(after.stamp(), ALICE, 13, B, HAND), "other load intact");
        expect(after.inHand(BOB, 21) && after.inHand(ALICE, 13) && !after.inHand(BOB, 13), "owners isolated");
        reject(after, () -> after.lost(after.stamp(), ALICE, GREY), "empty loss");
    }

    private static void bad(UUID world, byte[] raw) {
        try {
            restore(world, raw);
            throw new AssertionError("bad snapshot accepted");
        } catch (IllegalArgumentException rejectedData) {
            corrupt++;
        }
    }

    // Recompute a valid checksum after a semantic error so the decoder,
    // not just the checksum, has to reject the impossible ownership state.
    private static byte[] seal(ByteBuffer buffer) {
        byte[] data = buffer.array();
        var crc = new CRC32();
        crc.update(data, 0, data.length - 4);
        buffer.putInt(data.length - 4, (int) crc.getValue());
        return data;
    }

    private static void archive() {
        var c = new PackCargo(WORLD);
        var reverse = new PackCargo(WORLD);
        for (long i = 1; i <= 2; i++) {
            expect(c.register(c.stamp(), ALICE, i) && c.move(c.stamp(), ALICE, i, HAND, A), "archive fixture");
            expect(reverse.register(reverse.stamp(), ALICE, 3 - i)
                    && reverse.move(reverse.stamp(), ALICE, 3 - i, HAND, A), "reverse fixture");
        }
        byte[] raw = c.snapshot();
        expect(Arrays.equals(raw, reverse.snapshot()), "noncanonical row order");
        bad(ELSEWHERE, raw);
        bad(WORLD, null);
        for (int i = 0; i < raw.length; i++) {
            bad(WORLD, Arrays.copyOf(raw, i));
            byte[] copy = raw.clone();
            copy[i] ^= 1;
            bad(WORLD, copy);
        }
        bad(WORLD, seal(ByteBuffer.wrap(Arrays.copyOf(raw, raw.length + 1))));
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).putInt(0, 2))); // missing v2 tail
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).putInt(0, 3))); // unknown version
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).putLong(20, 3))); // two loads require four actions
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).putLong(20, Long.MAX_VALUE)));
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).putInt(28, Integer.MAX_VALUE)));
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).putLong(32, 0)));
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).putLong(73, 1))); // repeated serial
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).putLong(89, 2))); // same horse, second owner
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).put(56, (byte) 0))); // hand with horse UUID
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).put(56, (byte) 2).putLong(20, 5))); // mixed life state
        bad(WORLD, seal(ByteBuffer.wrap(raw.clone()).put(56, (byte) 3)));
        var end = restore(WORLD, seal(ByteBuffer.wrap(raw.clone()).putLong(20, Long.MAX_VALUE - 2)));
        reject(end, () -> end.move(end.stamp(), ALICE, 1, A, B), "reserved final unloads");
        reject(end, () -> end.register(end.stamp(), ALICE, 3), "spent sequence");
        expect(end.move(end.stamp(), ALICE, 1, A, HAND) && end.move(end.stamp(), ALICE, 2, A, HAND),
                "last two unloads");
        expect(replay(end).stamp().revision() == Long.MAX_VALUE, "revision overflow");
    }

    public static void main(String[] args) {
        goods();
        sale();
        identities();
        reach();
        transfers();
        archive();
        System.out.println("PACK_CARGO_OK checks=" + checks + " refused=" + rejected
                + " reloads=" + reloads + " badSnapshots=" + corrupt);
    }
}
