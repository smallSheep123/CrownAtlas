package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.ReedWatch.challenge;
import static cn.crownatlas.ReedWatch.retaliate;
import static cn.crownatlas.ReedWatch.Placement.*;

/** Real compressed NBT and the western aisle boundaries. Actual combat needs the client route. */
public final class ReedWatchCheck {
    private static final UUID HOST = new UUID(2, 6), OTHER = new UUID(3, 7);
    private static int checks, saves, blocked;

    private static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    private static CompoundTag disk(CompoundTag tag) throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, bytes);
        saves++;
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }

    private static ReedWatch back(CompoundTag tag) throws IOException {
        var copy = ReedWatch.load(disk(tag));
        check(!copy.isDirty() && copy.save(new CompoundTag()).equals(tag), "changed on reload");
        return copy;
    }

    private static void broken(CompoundTag source, Consumer<CompoundTag> change) throws IOException {
        var tag = source.copy();
        change.accept(tag);
        var input = disk(tag);
        var guard = ReedWatch.load(input);
        input.putInt("version", 9);
        check(!guard.available(HOST) && !guard.posted(HOST) && !guard.wound(HOST, 0), "corrupt post revived");
        var returned = guard.save(new CompoundTag());
        check(!guard.isDirty() && returned.equals(tag), "invalid record changed");
        returned.putInt("version", 9);
        check(guard.save(new CompoundTag()).equals(tag), "escaped opaque record");
        blocked++;
    }

    private static void aisle() {
        check(!challenge(false, true, 100, 0, 739.5, 60, 126), "high water");
        check(!challenge(true, false, 39, 40, 739.5, 60, 126)
                && challenge(true, false, 40, 40, 739.5, 60, 126), "login grace");
        check(!challenge(true, true, 70, 0, 741.5, 60, 126.5)
                && !challenge(true, true, 70, 0, 746.5, 60, 126.5), "eastbound route attacked");
        var sluice = new ReedSluice();
        check(!retaliate(null, 70, 129, 739.3, 60, 126.5)
                && !retaliate(sluice.snapshot(), 70, 129, 739.3, 60, 126.5), "sealed or unknown room");
        sluice.use(0, 1, ReedSluice.Action.INLET, HOST, true);
        sluice.use(1, 2, ReedSluice.Action.OUTLET, HOST, true);
        var dry = sluice.snapshot();
        check(dry.lowWater() && !retaliate(dry, 70, 0, 741.5, 60, 126.5), "unprovoked pursuit");
        check(retaliate(dry, 70, 129, 741.5, 60, 126.5)
                && retaliate(dry, 128, 129, 748.5, 60, 126.5)
                && !retaliate(dry, 129, 129, 748.5, 60, 126.5), "retaliation duration");
        check(!retaliate(dry, 70, 129, 741.5, 60, Math.nextDown(125.0))
                && !retaliate(dry, 70, 129, 746.5, 60, 124.5)
                && !retaliate(dry, 70, 129, 746.5, 60, 128)
                && !retaliate(dry, 70, 129, 746.5, 62, 126)
                && !retaliate(dry, 70, 129, 746.5, 59, 126)
                && !retaliate(dry, 70, 129, 749, 60, 126)
                && !retaliate(dry, 70, 129, 736, 60, 126), "pursued beyond the cross aisle");
        sluice.use(2, 3, ReedSluice.Action.CLAIM, HOST, true);
        sluice.use(3, 4, ReedSluice.Action.DOOR, HOST, true);
        for (var lever : new ReedSluice.Action[]{ReedSluice.Action.INLET, ReedSluice.Action.OUTLET}) {
            var high = new ReedSluice(sluice.snapshot());
            high.use(4, 5, lever, HOST, true);
            var room = high.snapshot();
            check(!room.lowWater() && room.doorOpen() && room.receipt() == 3, "reflood setup");
            check(!challenge(room.lowWater(), false, 70, 0, 739.3, 60, 126.5)
                    && !retaliate(room, 70, 0, 739.3, 60, 126.5), "ambush on peaceful reflood visit");
            check(retaliate(room, 70, 129, 739.3, 60, 126.5)
                    && retaliate(room, 80, 129, 743.5, 60, 126.5)
                    && !retaliate(room, 85, 129, 746.5, 60, 124.5), "reflooded chamber self-defence");
        }
        for (boolean active : new boolean[]{false, true}) {
            double limit = active ? 741 : 740;
            check(challenge(true, active, 1, 0, Math.nextDown(limit), 60, 125)
                    && !challenge(true, active, 1, 0, limit, 60, 125)
                    && !challenge(true, active, 1, 0, Math.nextUp(limit), 60, 125), "gate line");
            check(challenge(true, active, 1, 0, 737, Math.nextDown(62.0), Math.nextDown(128.0))
                    && !challenge(true, active, 1, 0, Math.nextDown(737.0), 60, 125)
                    && !challenge(true, active, 1, 0, 738, 60, Math.nextDown(125.0))
                    && !challenge(true, active, 1, 0, 738, 60, 128)
                    && !challenge(true, active, 1, 0, 738, Math.nextDown(60.0), 125)
                    && !challenge(true, active, 1, 0, 738, 62, 125), "outside west aisle");
        }
        check(!WoodlandWatch.admit(false, 255.99, false) && !WoodlandWatch.admit(false, 256, true)
                && WoodlandWatch.admit(false, 256, false) && !WoodlandWatch.admit(true, 6.24, true)
                && WoodlandWatch.admit(true, 6.25, true), "unsafe placement");
    }

    public static void main(String[] args) throws IOException {
        aisle();
        var path = Path.of(".");
        check(!ReedWatch.missing(path).available(HOST), "unreadable file treated as new");
        var post = ReedWatch.missing(path.resolve(UUID.randomUUID() + ".dat"));
        check(!post.isDirty() && post.available(HOST) && !post.available(null) && !post.posted(null)
                && !post.posted(new UUID(0, 0)) && !post.wound(HOST, 0) && !post.isDirty(), "vacant post counted");
        check(post.posted(HOST) && post.isDirty() && !post.posted(OTHER), "first post");
        var tag = post.save(new CompoundTag());
        check(tag.size() == 4 && tag.getInt("version") == 1 && tag.getUUID("owner").equals(HOST)
                && tag.getFloat("hp") == 20 && java.util.Arrays.equals(tag.getLongArray("effort"),
                new long[]{100, 0, 0, 0, 0, 0, 0}), "wrong initial record");
        post = back(tag);
        check(post.posted(HOST) && !post.isDirty() && !post.wound(OTHER, 0)
                && !post.wound(HOST, 20) && !post.wound(HOST, 21) && !post.wound(HOST, Float.NaN)
                && !post.wound(HOST, -1) && !post.isDirty(), "unearned injury");
        check(post.wound(HOST, 13.5f) && post.isDirty(), "missed hit");
        var hurt = post.save(new CompoundTag());
        hurt.putLongArray("effort", new long[]{8, 1, 8, 0, 0, 0, 13});
        post = back(hurt);
        check(post.placement(15, 0, true) == WAIT && post.placement(55, 6.24, true) == WAIT
                && post.placement(65, 6.25, true) == LOGIN, "standing on post consumed login restoration");
        check(post.placement(75, 6.25, true) == WAIT && post.placement(85, 256, true) == WAIT
                && post.placement(95, 256, false) == HIDDEN, "two visible restorations");
        check(back(hurt).placement(51, 6.25, true) == WAIT, "non-login visible restoration");
        check(post.posted(HOST) && !post.wound(HOST, 13.5f) && !post.wound(HOST, 14)
                && !post.isDirty() && hurt.equals(post.save(new CompoundTag())), "healed on reentry");
        post.save(new CompoundTag()).getLongArray("effort")[0] = 100;
        check(post.save(new CompoundTag()).getLongArray("effort")[0] == 8, "effort array escaped");
        check(post.wound(HOST, 0) && !post.wound(HOST, 0) && !post.available(HOST), "duplicate death");
        var dead = post.save(new CompoundTag());
        for (int visit = 0; visit < 3; visit++) {
            var gone = back(dead);
            check(!gone.available(HOST) && !gone.available(OTHER) && !gone.posted(HOST)
                    && !gone.posted(OTHER) && !gone.wound(HOST, 0) && !gone.isDirty(), "revived after reload");
        }
        for (var key : new String[]{"version", "owner", "hp", "effort"}) broken(tag, t -> t.remove(key));
        broken(tag, t -> t.putInt("version", 2));
        broken(tag, t -> t.putInt("hp", 20));
        broken(tag, t -> t.putFloat("hp", -1));
        broken(tag, t -> t.putFloat("hp", 20.01f));
        broken(tag, t -> t.putFloat("hp", Float.POSITIVE_INFINITY));
        broken(tag, t -> t.putString("owner", HOST.toString()));
        broken(tag, t -> t.putUUID("owner", new UUID(0, 0)));
        broken(tag, t -> t.putLongArray("effort", new long[6]));
        broken(hurt, t -> t.getLongArray("effort")[0] = 101);
        broken(hurt, t -> t.getLongArray("effort")[2] = Long.MAX_VALUE);
        broken(hurt, t -> t.getLongArray("effort")[4] = 1);
        broken(hurt, t -> t.getLongArray("effort")[6] = 14);
        broken(dead, t -> t.put("future", hurt.copy()));
        System.out.println("REED_WATCH_CHECK OK checks=" + checks + " saves=" + saves + " locked=" + blocked);
    }
}
