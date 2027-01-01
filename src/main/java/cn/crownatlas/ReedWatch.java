package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/** One human sentry at the western bier. He owns no loot or sluice progress.
 * The temporary road body never saves itself into a chunk. */
final class ReedWatch extends SavedData {
    static final String KEY = "crownatlas_reed_watch";
    private static final UUID NIL = new UUID(0, 0);
    private static final UUID RUN = UUID.nameUUIDFromBytes("crownatlas/reed/west".getBytes(StandardCharsets.UTF_8));
    private static final int SLOT = 3;
    private static final Vec3 POST = new Vec3(737.5, 60, 126.5);
    private UUID owner;
    private float hp = -1;
    private long[] effort;
    private CompoundTag unsupported;
    private long grace, retry, provokedUntil;
    private boolean tried, returning, engaged;

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(ReedWatch::tick);
    }

    static UUID id(ServerLevel level) { return RoadFighter.id(level, RUN, SLOT); }

    private static ReedWatch get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(ReedWatch::load, () ->
                missing(level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(KEY + ".dat")), KEY);
    }

    static ReedWatch missing(Path file) {
        return Files.notExists(file, LinkOption.NOFOLLOW_LINKS) ? new ReedWatch() : load(new CompoundTag());
    }

    static ReedWatch load(CompoundTag tag) {
        var w = new ReedWatch();
        try {
            if (!tag.hasUUID("owner")) throw new IllegalArgumentException("missing guard owner");
            w.owner = tag.getUUID("owner");
            if (NIL.equals(w.owner)) throw new IllegalArgumentException("empty guard owner");
            w.hp = tag.getFloat("hp");
            w.effort = RoadReserve.restore(RUN, SLOT, tag.getLongArray("effort")).save();
            if (w.hp >= 0 && w.hp <= RoadFighter.HEALTH && tag.equals(w.save(new CompoundTag()))) return w;
        } catch (IllegalArgumentException invalid) {
            // Retain malformed and future records verbatim. Neither can authorise a fresh body.
        }
        w.unsupported = tag.copy();
        w.hp = Float.NaN;
        return w;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (unsupported != null) return unsupported.copy();
        if (owner != null) {
            tag.putInt("version", 1);
            tag.putUUID("owner", owner);
            tag.putFloat("hp", hp);
            tag.putLongArray("effort", effort.clone());
        }
        return tag;
    }

    /** Absent = -1, dead = 0, unknown = NaN. Only a successful spawn creates a record. */
    static float health(ServerLevel level) { return get(level).hp; }

    boolean available(UUID player) {
        return player != null && !NIL.equals(player) && (hp == -1 || hp > 0 && player.equals(owner));
    }

    boolean posted(UUID player) {
        if (!available(player)) return false;
        if (hp == -1) {
            owner = player;
            hp = RoadFighter.HEALTH;
            effort = new RoadReserve(RUN, SLOT).save();
            setDirty();
        }
        return true;
    }

    boolean wound(UUID player, float remaining) {
        if (owner == null || !owner.equals(player) || !(remaining >= 0 && remaining < hp)) return false;
        hp = remaining;
        setDirty();
        return true;
    }

    private void remember(RoadFighter f) {
        var next = f.effort().save();
        if (!Arrays.equals(next, effort)) {
            effort = next;
            setDirty();
        }
    }

    // Synchronous after the actual hit. A removed body or an obstructed post never counts as a kill.
    void report(RoadFighter f) {
        if (!(f.level() instanceof ServerLevel l) || !l.getServer().isSameThread() || !RUN.equals(f.run())
                || f.slot() != SLOT || l.getEntity(id(l)) != f || get(l) != this) return;
        if (wound(f.owner(), f.getHealth())) {
            remember(f);
            grace = 0;
            // Being struck from outside the west aisle is not a free hit.
            // Do not carry a pursuit across a save, or beyond the chamber.
            provokedUntil = l.getGameTime() + 120;
            engaged = true;
        }
    }

    private static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel l)
                || l.dimension() != Level.OVERWORLD || !ReedChamber.generated(l)) return;
        get(l).order(l, RoadCamp.single(l) ? l.players().get(0) : null);
    }

    static boolean challenge(boolean low, boolean active, long now, long grace, double x, double y, double z) {
        // The arch and eastbound route are neutral for a peaceful traveller.
        return low && now >= grace && x >= 737 && x < (active ? 741 : 740)
                && y >= 60 && y < 62 && z >= 125 && z < 128;
    }

    static boolean retaliate(ReedSluice.Snapshot room, long now, long until, double x, double y, double z) {
        // Reflooding closes the north arch, but an opened side door still
        // lets an attacker return. Keep both corridors outside the pursuit.
        return room != null && (room.lowWater() || room.doorOpen())
                && now >= 0 && now < until && x >= 737 && x < 749
                && y >= 60 && y < 62 && z >= 125 && z < 128;
    }

    enum Placement { WAIT, HIDDEN, LOGIN }

    // The first loaded tick may find the player standing on the post.
    // Do not spend the one visible restoration until there is safe room.
    Placement placement(int age, double gap, boolean visible) {
        if (!tried) {
            returning = owner != null && hp > 0 && age >= 0 && age <= 50;
            tried = true;
        }
        if (!WoodlandWatch.admit(returning, gap, visible)) return Placement.WAIT;
        var plan = returning ? Placement.LOGIN : Placement.HIDDEN;
        returning = false;
        return plan;
    }

    private void order(ServerLevel l, ServerPlayer p) {
        var entity = l.getEntity(id(l));
        if (entity != null && (!(entity instanceof RoadFighter f) || !RUN.equals(f.run())
                || f.slot() != SLOT || owner == null || !owner.equals(f.owner()) || !f.isAlive())) return;
        var f = (RoadFighter) entity;
        if (p == null || !available(p.getUUID()) || !p.isAlive() || p.isRemoved() || p.hasDisconnected()
                || p.gameMode.getGameModeForPlayer() != GameType.SURVIVAL || p.distanceToSqr(POST) > 96 * 96) {
            if (f != null) f.discard();
            engaged = false;
            returning = false;
            provokedUntil = 0;
            return;
        }
        long now = l.getGameTime();
        if (f == null) {
            if (now < retry || p.distanceToSqr(POST) > 76 * 76
                    || !l.isPositionEntityTicking(BlockPos.containing(POST))) return;
            retry = now + 10;
            double gap = POST.subtract(p.position()).horizontalDistanceSqr();
            var plan = placement(p.tickCount, gap, StreetLifeGround.visible(l, POST));
            if (plan == Placement.WAIT) return;
            var last = effort == null ? null : RoadReserve.restore(RUN, SLOT, effort);
            f = RoadFighter.spawn(l, RUN, p.getUUID(), SLOT, true, POST, -90,
                    hp == -1 ? RoadFighter.HEALTH : hp, last);
            if (f == null) return;
            if (!posted(p.getUUID())) { f.discard(); return; }
            f.atReed(this);
            f.setCustomName(Component.translatable("journey.crownatlas.reed.sentry"));
            grace = plan == Placement.LOGIN ? now + 40 : 0;
            engaged = false;
        }
        if (!l.isPositionEntityTicking(f.blockPosition())) return;
        var room = ReedChamberData.get(l).snapshot();
        boolean low = room != null && room.lowWater();
        boolean anger = retaliate(room, now, provokedUntil, p.getX(), p.getY(), p.getZ());
        boolean defending = f.getX() < 741 && challenge(low, engaged, now, grace, p.getX(), p.getY(), p.getZ());
        boolean contact = (anger || defending)
                && RoadFooting.loaded(l, f.position(), p.position(), 1) && f.hasLineOfSight(p);
        if (!anger || !contact) provokedUntil = 0;
        // An explicit retreat clears the last sighting before walking home.
        f.order(p, POST, contact ? p : null, !contact && (engaged || f.distanceToSqr(POST) > .16));
        engaged = contact;
        remember(f);
    }
}
