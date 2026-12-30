package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import static cn.crownatlas.ReedSluice.*;

/** One chamber per level. The claimant's second receipt travels with their
 * inventory, so restoring only an older chamber record cannot pay them twice. */
final class ReedChamberData extends SavedData {
    static final String KEY = "crownatlas_reed_sluice";
    static final String MARK = "crownatlas:reed_sluice";
    enum Outcome { CHANGED, RECEIPT, STALE, OUTSIDE, HIGH_WATER, ALREADY_OPEN, ALREADY_CLAIMED, INVALID, FULL, LOCKED }

    private Snapshot state = new ReedSluice().snapshot();
    private CompoundTag unsupported;
    private boolean handingOver;
    private long lastTick = -1;

    static ReedChamberData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(ReedChamberData::load, () -> {
            // Vanilla can return no data for an unreadable existing file.
            // Never replace such a file with a new unclaimed chamber.
            Path root = level.getServer().getWorldPath(LevelResource.ROOT);
            Path dir = DimensionType.getStorageFolder(level.dimension(), root);
            return missing(dir.resolve("data").resolve(KEY + ".dat"));
        }, KEY);
    }

    static ReedChamberData missing(Path file) {
        return Files.notExists(file, LinkOption.NOFOLLOW_LINKS)
                ? new ReedChamberData() : load(new CompoundTag());
    }

    boolean locked() { return unsupported != null; }
    Snapshot snapshot() { return locked() ? null : state; }

    // Collapse callbacks for the same server tick. A reload starts a new
    // session; the durable interaction number still rejects an old request.
    boolean begin(long tick) {
        if (locked() || handingOver || tick <= lastTick) return false;
        lastTick = tick;
        return true;
    }

    static ReedChamberData load(CompoundTag tag) {
        var data = new ReedChamberData();
        try {
            data.state = new Snapshot(tag.getInt("version"), tag.getLong("revision"),
                    tag.getBoolean("inletOpen"), tag.getBoolean("outletOpen"), tag.getBoolean("doorOpen"),
                    tag.hasUUID("claimant") ? tag.getUUID("claimant") : null, tag.getLong("receipt"));
            // Reject missing, extra, wrongly typed and non-canonical fields.
            if (!data.save(new CompoundTag()).equals(tag)) data.unsupported = tag.copy();
        } catch (IllegalArgumentException invalid) {
            data.unsupported = tag.copy();
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (locked()) return unsupported.copy();
        tag.putInt("version", state.version());
        tag.putLong("revision", state.revision());
        tag.putBoolean("inletOpen", state.inletOpen());
        tag.putBoolean("outletOpen", state.outletOpen());
        tag.putBoolean("doorOpen", state.doorOpen());
        if (state.claimant() != null) tag.putUUID("claimant", state.claimant());
        tag.putLong("receipt", state.receipt());
        return tag;
    }

    private static CompoundTag stamp(UUID owner, long number) {
        var tag = new CompoundTag();
        tag.putInt("version", VERSION);
        tag.putUUID("owner", owner);
        tag.putLong("receipt", number);
        return tag;
    }

    // The site handler verifies the clicked block, reach and side on the server.
    Outcome use(ServerPlayer p, long expected, long interaction, Action action, boolean inside) {
        if (locked()) return Outcome.LOCKED;
        if (p == null || !p.isAlive() || p.isRemoved() || p.isSpectator() || p.hasDisconnected()
                || !p.serverLevel().getServer().isSameThread() || get(p.serverLevel()) != this)
            return Outcome.INVALID;
        var result = settle(p.getUUID(), expected, interaction, action, inside, p.getPersistentData(), () -> {
            var inventory = p.getInventory();
            int slot = inventory.getFreeSlot();
            if (slot < 0) return false;
            var sword = new ItemStack(Items.IRON_SWORD);
            sword.setHoverName(Component.translatable("journey.crownatlas.reed.loot"));
            sword.getOrCreateTag().putString("crownatlas:relic", "reed_warden");
            inventory.setItem(slot, sword);
            return true;
        });
        if (result == Outcome.RECEIPT) {
            p.getInventory().setChanged();
            p.inventoryMenu.broadcastChanges();
        }
        return result;
    }

    // Stage a transition against the live revision. An empty-slot check and
    // one complete handover precede both receipts. A full pack changes nothing.
    Outcome settle(UUID player, long expected, long interaction, Action action, boolean inside,
                   CompoundTag root, BooleanSupplier deliver) {
        if (locked() || handingOver) return Outcome.LOCKED;
        var next = new ReedSluice(state);
        var result = Outcome.valueOf(next.use(expected, interaction, action, player, inside).name());
        if (result == Outcome.RECEIPT) {
            if (root == null || deliver == null) return Outcome.INVALID;
            String key = Player.PERSISTED_NBT_TAG;
            if (root.contains(key) && !(root.get(key) instanceof CompoundTag)) return Outcome.LOCKED;
            var saved = root.getCompound(key);
            if (saved.contains(MARK)) {
                var old = saved.getCompound(MARK);
                long id = old.getLong("receipt");
                return id >= 3 && old.equals(stamp(player, id)) ? Outcome.ALREADY_CLAIMED : Outcome.LOCKED;
            }
            handingOver = true;
            try {
                if (!deliver.getAsBoolean()) return Outcome.FULL;
            } finally {
                handingOver = false;
            }
            saved.put(MARK, stamp(player, interaction));
            root.put(key, saved);
        }
        if (result == Outcome.CHANGED || result == Outcome.RECEIPT) {
            state = next.snapshot();
            setDirty();
        }
        return result;
    }
}
