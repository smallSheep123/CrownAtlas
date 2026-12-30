package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import static cn.crownatlas.ReedChamberData.*;
import static cn.crownatlas.ReedChamberData.Outcome.*;
import static cn.crownatlas.ReedSluice.Action.*;

/** Real compressed NBT, simulated empty-slot handover. Inventory and blocks require the client route. */
public final class ReedChamberDataCheck {
    private static final UUID A = new UUID(1, 4), B = new UUID(2, 5);
    private static final String PLAYER = Player.PERSISTED_NBT_TAG;
    private static int checks, saves, locked;
    private static final BooleanSupplier NEVER = () -> { throw new AssertionError("unexpected handover"); };

    private static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    private static CompoundTag disk(CompoundTag original) throws IOException {
        var buffer = new ByteArrayOutputStream();
        NbtIo.writeCompressed(original, buffer);
        var tag = NbtIo.readCompressed(new ByteArrayInputStream(buffer.toByteArray()));
        check(original.equals(tag), "changed in compressed NBT");
        saves++;
        return tag;
    }

    private static ReedChamberData back(ReedChamberData data) throws IOException {
        var copy = load(disk(data.save(new CompoundTag())));
        check(!copy.locked() && !copy.isDirty() && copy.snapshot().equals(data.snapshot()), "lost state");
        return copy;
    }

    private static void broken(CompoundTag source, Consumer<CompoundTag> edit) throws IOException {
        var tag = source.copy();
        edit.accept(tag);
        var input = disk(tag);
        var room = load(input);
        input.putString("added", "later");
        check(room.locked() && !room.begin(0) && room.snapshot() == null, "not locked");
        check(room.settle(A, 0, 1, INLET, false, new CompoundTag(), NEVER) == LOCKED, "changed gate");
        check(room.settle(B, 2, 3, CLAIM, true, new CompoundTag(), NEVER) == LOCKED, "paid from damaged data");
        var first = room.save(new CompoundTag());
        check(!room.isDirty() && first.equals(tag), "damaged record overwritten");
        first.putString("added", "external");
        check(room.save(new CompoundTag()).equals(tag), "internal tag escaped");
        locked++;
    }

    private static void playerDenied(ReedChamberData low, CompoundTag tag, Outcome why) {
        var original = tag.copy();
        var before = low.snapshot();
        check(low.settle(B, 2, 4, CLAIM, true, tag, NEVER) == why, "incorrect personal receipt result");
        check(before == low.snapshot() && !low.isDirty() && original.equals(tag), "changed existing data");
    }

    public static void main(String[] args) throws IOException {
        var path = Path.of(".");
        check(missing(path).locked(), "an unreadable existing entry was treated as absent");
        var room = missing(path.resolve(UUID.randomUUID() + ".dat"));
        var start = room.save(new CompoundTag());
        check(!room.locked() && room.snapshot().dryExit() && room.snapshot().revision() == 0, "new chamber");
        check(!room.begin(-1) && room.begin(0) && !room.begin(0) && room.begin(1) && !room.begin(0), "tick replay");
        check(!room.isDirty() && room.save(new CompoundTag()).equals(start), "tick was saved");
        room = back(room);
        check(room.begin(0) && room.begin(Long.MAX_VALUE) && !room.begin(Long.MAX_VALUE), "tick on reload");

        var person = new CompoundTag();
        var misc = new CompoundTag();
        misc.putString("other", "keep");
        person.put(PLAYER, misc);
        var original = person.copy();
        check(room.settle(A, 0, 1, CLAIM, true, person, NEVER) == HIGH_WATER, "early prize");
        check(room.settle(A, 0, 1, INLET, false, person, NEVER) == CHANGED && room.isDirty(), "west handle");
        room = back(room);
        check(room.settle(A, 0, 1, INLET, false, person, NEVER) == STALE, "replayed west");
        check(room.settle(B, 1, 2, OUTLET, false, person, NEVER) == CHANGED, "east handle");
        var low = back(room);
        var before = low.snapshot();
        check(before.lowWater() && !before.doorOpen(), "wrong water");
        check(low.settle(B, 2, 3, CLAIM, false, person, NEVER) == OUTSIDE, "outside");
        check(low.settle(B, 2, 3, CLAIM, true, person, () -> false) == FULL, "full pack");
        check(before == low.snapshot() && !low.isDirty() && person.equals(original), "full pack spent a receipt");
        var available = back(low);
        int[] gifts = {0};
        check(available.settle(B, 2, 4, CLAIM, true, person, () -> {
            check(available.settle(A, 2, 5, CLAIM, true, new CompoundTag(), NEVER) == LOCKED, "nested claim");
            gifts[0]++;
            return true;
        }) == RECEIPT && gifts[0] == 1 && available.isDirty(), "no handover");
        var paid = back(available);
        var owner = disk(person);
        var stamp = owner.getCompound(PLAYER).getCompound(MARK);
        check(stamp.getUUID("owner").equals(B) && stamp.getLong("receipt") == 4
                && owner.getCompound(PLAYER).getString("other").equals("keep"), "player stamp");
        check(paid.snapshot().claimant().equals(B) && paid.snapshot().receipt() == 4, "shared receipt");
        check(paid.settle(B, 2, 4, CLAIM, true, owner, NEVER) == STALE, "duplicate interaction");
        check(paid.settle(A, 4, 6, CLAIM, true, new CompoundTag(), NEVER) == ALREADY_CLAIMED, "other player");
        check(paid.settle(B, 4, 6, CLAIM, true, original, NEVER) == ALREADY_CLAIMED, "old player record");
        check(paid.settle(A, 4, 7, DOOR, true, original, NEVER) == CHANGED, "return door");
        check(paid.settle(B, 7, 8, INLET, false, owner, NEVER) == CHANGED, "raise water");
        var raised = back(paid).snapshot();
        check(raised.dryExit() && raised.doorOpen() && !raised.lowWater() && raised.receipt() == 4, "lost exit");

        playerDenied(low, owner, ALREADY_CLAIMED); // rolled-back chamber, current player
        var bad = new CompoundTag();
        bad.putInt(PLAYER, 1);
        playerDenied(low, bad, LOCKED);
        stamp.putInt("version", 99);
        playerDenied(low, owner, LOCKED);
        owner.getCompound(PLAYER).putString(MARK, "unknown");
        playerDenied(low, owner, LOCKED);

        var claimed = available.save(new CompoundTag());
        for (String field : claimed.getAllKeys()) broken(claimed, t -> t.remove(field));
        broken(start, t -> t.putBoolean("doorOpen", true));
        broken(start, t -> t.putByte("inletOpen", (byte) 2));
        broken(start, t -> t.putInt("revision", 0));
        broken(start, t -> t.putLong("version", 1));
        broken(claimed, t -> t.putIntArray("claimant", new int[]{1, 2, 3}));
        broken(claimed, t -> t.putLong("receipt", 2));
        broken(claimed, t -> t.putBoolean("inletOpen", true));
        broken(claimed, t -> t.putString("extra", "preserve"));
        broken(claimed, t -> { t.putInt("version", 9); t.put("future", person.copy()); });
        System.out.println("ReedChamberDataCheck OK checks=" + checks + " compressed=" + saves
                + " rejectedSnapshots=" + locked + " simulatedGifts=" + gifts[0]);
    }
}
