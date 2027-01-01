package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;

/** Real wallet and compressed VoyageBook data. Live interaction and UI need Forge. */
public final class HousePurchaseCheck {
    private HousePurchaseCheck() {}
    private static final UUID OWNER = new UUID(83, 1), OTHER = new UUID(83, 2), HORSE = new UUID(83, 3);
    private static final UUID NIL = new UUID(0, 0);
    private static final String DEED = "houseDeed", PREVIOUS = "beforeHouseDeed";
    private static int checks, reads, rejected, versions;

    private static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    private static CompoundTag save(VoyageBook book) { return book.save(new CompoundTag()); }

    private static VoyageBook load(CompoundTag tag) throws IOException {
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, out);
        var copy = NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        var book = VoyageBook.read(copy);
        check(copy.equals(tag), "load changed original data");
        reads++;
        return book;
    }

    private static CompoundTag row(CompoundTag tag, UUID who) {
        for (var item : tag.getList("purses", Tag.TAG_COMPOUND)) {
            var account = (CompoundTag) item;
            if (who.equals(account.getUUID("player"))) return account;
        }
        throw new AssertionError("missing account");
    }

    private static VoyageBook wallet(long cash) {
        var b = new VoyageBook();
        b.credit(OWNER, cash - 6);
        b.credit(OTHER, 32);
        b.setDirty(false);
        return b;
    }

    private static void offers() throws IOException {
        var b = wallet(30);
        var prior = save(b);
        check(!HouseInterior.claimed(b), "vacant house blocks old inventories");
        check(HousePurchase.PRICE == 30 && b.house.offer(b, NIL, 0) == null
                && b.house.offer(b, null, 0) == null && b.house.offer(b, OWNER, -1) == null, "invalid buyer");
        var canceled = b.house.offer(b, OWNER, 0);
        b.house.cancel(canceled);
        check(!b.house.buy(b, OWNER, canceled, 1), "cancelled offer");
        var old = b.house.offer(b, OWNER, 1);
        var current = b.house.offer(b, OWNER, 1);
        check(!HouseInterior.claimed(b), "unanswered offer locks building");
        b.house.cancel(old);
        var copy = new HousePurchase.Quote(current.ticket(), current.cash(), current.opened());
        check(!b.house.buy(b, OWNER, copy, 1) && !b.house.buy(b, OWNER, old, 1)
                && !b.house.buy(b, OTHER, current, 1), "substituted buyer or ticket");
        var reloaded = load(prior);
        check(!reloaded.house.buy(reloaded, OWNER, current, 1) && !b.house.buy(reloaded, OWNER, current, 1)
                && !b.isDirty() && save(b).equals(prior), "sale through reload");
        b.credit(OWNER, 1);
        check(!b.house.buy(b, OWNER, current, 2), "different balance even with sufficient silver");
        b.credit(OWNER, -1);
        check(!b.house.buy(b, OWNER, current, 3), "replay stale balance");
        for (long when : new long[]{9, 810, 811}) {
            var q = b.house.offer(b, OWNER, 10);
            check(!b.house.buy(b, OWNER, q, when) && !b.house.buy(b, OWNER, q, 10), "clock " + when);
        }
        check(save(b).equals(prior), "failed sales changed ledger");
        for (long cash : new long[]{0, 6, 29, 30, 31, Long.MAX_VALUE}) {
            var trial = wallet(cash);
            var q = trial.house.offer(trial, OWNER, Long.MAX_VALUE - 799);
            boolean bought = cash >= 30;
            check(q.cash() == cash && trial.house.buy(trial, OWNER, q, Long.MAX_VALUE) == bought, "threshold " + cash);
            check(trial.isDirty() == bought && !trial.house.buy(trial, OWNER, q, Long.MAX_VALUE), "single debit");
            trial = load(save(trial));
            check(HouseInterior.claimed(trial) == bought, "protection before sale or lost on reload");
            check(!trial.locked() && trial.ownsHouse(OWNER) == bought && !trial.ownsHouse(OTHER)
                    && trial.coins(OWNER) == (bought ? cash - 30 : cash) && trial.coins(OTHER) == 38, "balance " + cash);
        }
    }

    private static void upgrade(VoyageBook source, int version) throws IOException {
        // A sailing vessel can anchor on restore. Compare only after normal loading.
        var book = load(save(source));
        var before = save(book);
        check(!HouseInterior.claimed(book), "legacy house privately reserved " + version);
        check(!book.locked() && before.getInt("version") == version && !before.contains(PREVIOUS), "legacy " + version);
        var quote = book.house.offer(book, OWNER, 20);
        check(!book.isDirty() && save(book).equals(before), "preview changed old book");
        check(book.house.buy(book, OWNER, quote, 20) && book.isDirty(), "buy on v" + version);
        var want = before.copy();
        want.putInt("version", 14);
        want.putInt(PREVIOUS, version);
        var receipt = new CompoundTag();
        receipt.putInt("version", 1);
        receipt.putString("dimension", "minecraft:overworld");
        receipt.putString("houseId", "green/home/southwest");
        receipt.putUUID("owner", OWNER);
        receipt.putLong("revision", 1);
        var account = row(want, OWNER);
        account.put(DEED, receipt);
        account.putLong("silver", account.getLong("silver") - 30);
        check(want.equals(save(book)), "unrelated receipts changed on v" + version);
        book = load(want);
        var rug = new HouseDeed.Cell(-16, 83, 46);
        var aisle = new HouseDeed.Cell(-16, 83, 47);
        check(!book.locked() && book.ownsHouse(OWNER) && !book.ownsHouse(OTHER)
                && book.allowsHouse(OWNER, List.of(rug)) && !book.allowsHouse(OWNER, List.of(rug, aisle))
                && !book.allowsHouse(OTHER, List.of(rug)), "rights after reload");
        check(!book.house.buy(book, OWNER, quote, 21) && book.house.offer(book, OTHER, 21) == null
                && !book.isDirty() && save(book).equals(want), "replay on v" + version);
        versions++;
    }

    /** Follow the real legacy transactions exercised in RegionalChartCheck and SaddleCheck. */
    private static void legacy() throws IOException {
        var b = wallet(125);
        upgrade(b, 1);
        b.atMarket(0);
        check(b.trade(OWNER, 0, 6, Freight.Good.SALT, 0, Freight.Cord.BLUE) == Freight.Result.BOUGHT, "buy salt");
        upgrade(b, 2);
        var salt = b.market().pack(OWNER).get(0);
        check(b.trade(OWNER, b.market().revision, 7, Freight.Good.SALT, salt.serial(), Freight.Cord.RED)
                == Freight.Result.SOLD, "sell salt");
        upgrade(b, 3);
        var ship = new ShipRecord(8);
        check(b.offer(ship) && b.bookPassage(ship, OTHER, ShipRecord.Job.HAND, 7), "hire");
        ship.load = 1;
        ship.stage = ShipRecord.Stage.SAILING;
        ship.course = ship.course.order(false, 2, 0, false);
        var site = SeaEncounterRoute.sites(8, 7).get(0);
        while (ship.course.progress() < site.along() && ship.sailingTicks < 50000) {
            ship.course = ship.course.tick();
            ship.sailingTicks++;
        }
        check(b.recover(ship, OTHER, site) == VoyageBook.LinePay.PAID, "salvage");
        upgrade(b, 4);
        var escort = new ShipRecord(4);
        var captain = new UUID(83, 4);
        check(b.offer(escort) && b.bookPassage(escort, captain, ShipRecord.Job.CAPTAIN, 5)
                && b.protect(escort, captain, true), "ship escort");
        upgrade(b, 5);
        check(ship.sounding.earn(ship), "soundings");
        upgrade(b, 6);
        check(b.rations.commit(b, OWNER, Rations.Kind.APPLE.seller, true, 10, Rations.Action.BUY, 0, 0,
                b.coins(OWNER)) == Rations.Action.BUY, "food");
        upgrade(b, 7);
        var e = b.escorts;
        check(e.act(b, OWNER, EscortLedger.Place.FARM, EscortLedger.Act.HIRE, 0, e.view(OWNER).revision,
                b.coins(OWNER), 1, e.quote(1), true) == EscortLedger.Answer.OK, "guard");
        upgrade(b, 8);
        b.elapsed = 1600;
        upgrade(b, 9);
        check(b.buyChart(OWNER, 0, b.coins(OWNER)), "map");
        upgrade(b, 10);
        check(b.mounts.buy(b, OWNER, HORSE, b.coins(OWNER)) && b.house.offer(b, HORSE, 1) == null, "mount");
        upgrade(b, 11);
        check(b.house.buy(b, OWNER, b.house.offer(b, OWNER, 1), 1) && b.mounts.lost(b, OWNER, HORSE), "mount loss");
        check(save(b).getInt(PREVIOUS) == 10 && load(save(b)).ownsHouse(OWNER), "inner version changed");
    }

    private static void reject(CompoundTag good, Consumer<CompoundTag> corrupt) throws IOException {
        var bad = good.copy();
        corrupt.accept(bad);
        var book = load(bad);
        var output = save(book);
        check(!HouseInterior.claimed(book), "invalid ledger traps old goods");
        check(book.locked() && !book.ownsHouse(OWNER) && book.house.offer(book, OWNER, 1) == null
                && !book.isDirty() && output.equals(bad), "lost unsupported ledger " + rejected);
        output.remove("purses");
        check(save(book).equals(bad), "mutable locked save");
        rejected++;
    }

    // An opaque outer asset on the second purse. Exercise our layer in isolation,
    // without claiming this branch can load the other branch's full ledger.
    private static void nested() {
        var book = wallet(30);
        var outer = save(book);
        outer.putInt("version", 15);
        row(outer, OTHER).putString("fixtureAsset", "keep");
        var empty = new HousePurchase();
        check(HousePurchase.unwrap(outer, 13) == 13, "no deed between assets");
        empty.read(outer, 13);
        check(!empty.sold(), "invented ownership");
        check(book.house.buy(book, OWNER, book.house.offer(book, OWNER, 0), 0), "nested purchase");
        row(outer, OWNER).merge(row(save(book), OWNER));
        for (int prior : new int[]{1, 11, 12, 13}) {
            outer.putInt(PREVIOUS, prior);
            var before = outer.copy();
            var restored = new HousePurchase();
            check(HousePurchase.unwrap(outer, 14) == prior, "lost inner layer " + prior);
            restored.read(outer, 14);
            check(restored.owns(OWNER) && !restored.owns(OTHER) && outer.equals(before), "nested deed " + prior);
        }
    }

    private static void malformed() throws IOException {
        var b = wallet(46);
        var old = save(b);
        check(b.house.buy(b, OWNER, b.house.offer(b, OWNER, 0), 0), "fixture");
        var good = save(b);
        for (int unknown : new int[]{12, 13, 15}) {
            reject(old, t -> { t.putInt("version", unknown); t.putString("future", "keep"); });
            reject(good, t -> t.putInt("version", unknown));
        }
        for (int inner : new int[]{0, 11, 12, 13, 14, Integer.MAX_VALUE})
            reject(good, t -> t.putInt(PREVIOUS, inner));
        reject(good, t -> t.putLong("version", 14));
        reject(good, t -> t.remove(PREVIOUS));
        reject(good, t -> t.putLong(PREVIOUS, 1));
        reject(good, t -> { t.putInt("version", 1); t.remove(PREVIOUS); });
        reject(good, t -> row(t, OWNER).remove(DEED));
        reject(good, t -> row(t, OWNER).putLong("silver", -1));
        reject(good, t -> row(t, OWNER).putString(DEED, "other format"));
        reject(good, t -> row(t, OWNER).getCompound(DEED).putLong("version", 1));
        reject(good, t -> row(t, OWNER).getCompound(DEED).putInt("version", 2));
        reject(good, t -> row(t, OWNER).getCompound(DEED).putInt("revision", 1));
        reject(good, t -> row(t, OWNER).getCompound(DEED).putLong("revision", 0));
        reject(good, t -> row(t, OWNER).getCompound(DEED).putUUID("owner", OTHER));
        reject(good, t -> row(t, OWNER).getCompound(DEED).putString("dimension", "minecraft:the_nether"));
        reject(good, t -> row(t, OWNER).getCompound(DEED).putString("houseId", "another"));
        reject(good, t -> row(t, OWNER).getCompound(DEED).putString("future", "keep"));
        reject(good, t -> {
            var second = row(t, OWNER).getCompound(DEED).copy();
            second.putUUID("owner", OTHER);
            row(t, OTHER).put(DEED, second);
        });
    }

    public static void main(String[] args) throws IOException {
        offers();
        legacy();
        nested();
        var logger = (Logger) LogManager.getLogger(VoyageBook.class);
        var filter = new AbstractFilter() {
            @Override public Result filter(LogEvent e) {
                return VoyageBook.class.getName().equals(e.getLoggerName())
                        && e.getThrown() instanceof IllegalArgumentException
                        && e.getMessage().getFormattedMessage().startsWith("Cannot safely resume shipping.")
                        ? Result.DENY : Result.NEUTRAL;
            }
        };
        logger.addFilter(filter);
        try { malformed(); }
        finally { logger.getContext().getConfiguration().getLoggerConfig(logger.getName()).removeFilter(filter); }
        System.out.println("HOUSE_PURCHASE_OK checks=" + checks + " compressed=" + reads
                + " versions=" + versions + " locked=" + rejected);
    }
}
