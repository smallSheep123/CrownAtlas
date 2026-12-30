package cn.crownatlas;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** One first home. The cash and the deed share the buyer's existing purse row. */
final class HousePurchase {
    static final int PRICE = 30;
    static final int LIFETIME = 800; // server game ticks
    private static final int VERSION = 14;
    private static final String PREVIOUS = "beforeHouseDeed", KEY = "houseDeed";
    private static final Set<String> FIELDS = Set.of("version", "dimension", "houseId", "owner", "revision");
    private HouseDeed deed;
    private Quote pending;

    record Quote(HouseDeed.Ticket ticket, long cash, long opened) {}

    boolean sold() { return deed != null && deed.snapshot().owner() != null; }
    boolean owns(UUID player) { return deed != null && deed.owns(player); }

    boolean allows(UUID player, Collection<HouseDeed.Cell> affected) {
        return deed != null && deed.allows(HouseSite.plan().key(), player, affected);
    }

    Quote offer(VoyageBook book, UUID buyer, long now) {
        if (book.house != this || book.locked() || !Freight.carrier(buyer) || book.mounts.issued(buyer)
                || sold() || now < 0) return null;
        if (deed == null) deed = HouseDeed.vacant(HouseSite.plan());
        pending = new Quote(deed.offer(buyer), book.coins(buyer), now);
        return pending;
    }

    void cancel(Quote quote) {
        if (quote == pending) pending = null;
    }

    /** The live server checks the premises immediately before calling.
     * Consume a matching answer even when its recorded balance is stale. */
    boolean buy(VoyageBook book, UUID buyer, Quote quote, long now) {
        if (book.house != this || book.locked() || quote == null || quote != pending
                || !quote.ticket.buyer().equals(buyer)) return false;
        pending = null;
        if (now < quote.opened || now - quote.opened >= LIFETIME || quote.cash < PRICE
                || book.coins(buyer) != quote.cash || book.mounts.issued(buyer)
                || !deed.claim(quote.ticket, buyer)) return false;
        book.credit(buyer, -PRICE);
        return true;
    }

    /** Inspect this layer only. Other assets may wrap the deed or precede it. */
    static int unwrap(CompoundTag raw, int current) {
        boolean wrapped = current == VERSION;
        if (current < 1 || current > VERSION || raw.contains(KEY) || wrapped != raw.contains(PREVIOUS))
            throw new IllegalArgumentException("Unpaired house deed");
        if (!wrapped) return current;
        int previous = raw.getInt(PREVIOUS);
        if (!raw.contains(PREVIOUS, Tag.TAG_INT) || previous < 1 || previous >= VERSION)
            throw new IllegalArgumentException("Unsupported previous house ledger");
        return previous;
    }

    /** Pass the same layer as unwrap, after validating the purse rows. */
    void read(CompoundTag raw, int current) {
        boolean wrapped = current == VERSION;
        HouseDeed found = null;
        for (var tag : raw.getList("purses", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) tag;
            if (!row.contains(KEY)) continue;
            var data = row.getCompound(KEY);
            if (!wrapped || found != null || !data.getAllKeys().equals(FIELDS)
                    || !data.contains("version", Tag.TAG_INT) || !data.hasUUID("owner")
                    || !data.contains("revision", Tag.TAG_LONG) || !data.contains("dimension", Tag.TAG_STRING)
                    || !data.contains("houseId", Tag.TAG_STRING) || !row.getUUID("player").equals(data.getUUID("owner")))
                throw new IllegalArgumentException("Invalid house account");
            var key = new HouseDeed.Key(data.getString("dimension"), data.getString("houseId"));
            found = HouseDeed.restore(HouseSite.plan(), new HouseDeed.Snapshot(
                    data.getInt("version"), key, data.getUUID("owner"), data.getLong("revision")));
        }
        if (wrapped && found == null) throw new IllegalArgumentException("Missing house deed");
        deed = found;
    }

    void write(CompoundTag row, UUID player) {
        if (!owns(player)) return;
        var saved = deed.snapshot();
        var data = new CompoundTag();
        data.putInt("version", saved.version());
        data.putString("dimension", saved.key().dimension());
        data.putString("houseId", saved.key().houseId());
        data.putUUID("owner", saved.owner());
        data.putLong("revision", saved.revision());
        row.put(KEY, data);
    }

    void wrap(CompoundTag tag) {
        if (!sold()) {
            tag.remove(PREVIOUS);
            return;
        }
        tag.putInt(PREVIOUS, tag.getInt("version"));
        tag.putInt("version", VERSION);
    }
}
