package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/** One civilian at the birch inn. The agreement and last grounded position
 * belong to the world. The Wayfarer, conversation and footprints do not. */
final class Companion extends SavedData {
    static final String ID = "companion/birch/0";
    static final String KEY = "crownatlas_first_companion";
    private static final int VERSION = 1;
    private static final Vec3 MEETING = meeting();
    private static final Set<String> FIELDS = Set.of("version", "id", "revision", "owner", "x", "y", "z");
    private CompanionPact pact = CompanionPact.FREE;
    private Vec3 feet;
    private CompoundTag unsupported;
    private WeakReference<Wayfarer> body;
    private final StreetLifeGround gait = new StreetLifeGround();
    private final FreeMarchTrail trail = new FreeMarchTrail();
    private long cursor = -1;

    static Companion get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Companion::load, Companion::new, KEY);
    }

    CompanionPact pact() { return pact; }
    boolean locked() { return unsupported != null; }

    static Vec3 meeting() {
        var inn = new HouseholdPlan(1);
        int outside = inn.lot.b() + 4;
        return new Vec3(inn.x(-4, outside) + .5, inn.floor, inn.z(-4, outside) + .5);
    }

    static Companion load(CompoundTag tag) {
        var data = new Companion();
        try {
            if (!FIELDS.containsAll(tag.getAllKeys()) || !tag.contains("version", Tag.TAG_INT)
                    || tag.getInt("version") != VERSION || !ID.equals(tag.getString("id"))
                    || !tag.contains("revision", Tag.TAG_LONG) || tag.contains("owner") && !tag.hasUUID("owner")
                    || !tag.contains("x", Tag.TAG_DOUBLE) || !tag.contains("y", Tag.TAG_DOUBLE)
                    || !tag.contains("z", Tag.TAG_DOUBLE)) throw new IllegalArgumentException("Companion fields");
            var at = new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
            if (!valid(at)) throw new IllegalArgumentException("Companion position");
            UUID owner = tag.contains("owner") ? tag.getUUID("owner") : null;
            data.pact = new CompanionPact(owner, tag.getLong("revision"));
            data.feet = at;
        } catch (IllegalArgumentException invalid) {
            data.unsupported = tag.copy();
        }
        return data;
    }

    private static boolean valid(Vec3 at) {
        return RoadFooting.finite(at) && at.y >= -64 && at.y < 320;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (locked()) return unsupported.copy();
        Vec3 at = feet == null ? MEETING : feet;
        tag.putInt("version", VERSION);
        tag.putString("id", ID);
        tag.putLong("revision", pact.revision());
        if (pact.owner() != null) tag.putUUID("owner", pact.owner());
        tag.putDouble("x", at.x);
        tag.putDouble("y", at.y);
        tag.putDouble("z", at.z);
        return tag;
    }

    boolean present(Wayfarer actor) {
        return !locked() && body != null && body.get() == actor && actor.isAlive() && !actor.isRemoved();
    }

    boolean agree(ServerPlayer player, Wayfarer actor, long expected, CompanionPact.Choice choice) {
        if (!present(actor)) return false;
        var next = pact.confirm(player.getUUID(), expected, choice, CompanionWire.choice(player, pact));
        if (next == pact) return false;
        pact = next;
        stop(actor);
        setDirty();
        return true;
    }

    private void stop(Wayfarer actor) {
        trail.clear();
        cursor = -1;
        gait.stop(actor);
    }

    private void retire() {
        var actor = body == null ? null : body.get();
        body = null;
        if (actor != null && !actor.isRemoved()) {
            stop(actor);
            actor.discard();
        }
    }

    private void appear(ServerLevel level, ServerPlayer player) {
        Vec3 at = feet == null ? MEETING : feet;
        if (player.distanceToSqr(at) > 48 * 48 || !level.isPositionEntityTicking(BlockPos.containing(at))) return;
        Vec3 spot = StreetLifeGround.resume(level, at);
        if (spot == null || !valid(spot) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(spot))) return;
        if (feet == null && StreetLifeGround.visible(level, spot)) return;
        if (level.getEntity(Wayfarer.stableId(level, ID)) != null) return;
        var actor = Wayfarer.create(level, Wayfarer.Role.TRAVELLER, ID);
        actor.moveTo(spot.x, spot.y, spot.z, 90, 0);
        actor.setYBodyRot(90);
        actor.setYHeadRot(90);
        actor.setCustomName(CompanionWire.msg("name"));
        actor.setCustomNameVisible(true);
        actor.setInvulnerable(true);
        if (!level.noCollision(actor) || !level.getEntities(actor, actor.getBoundingBox(),
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()).isEmpty()
                || !level.addFreshEntity(actor)) return;
        body = new WeakReference<>(actor);
        if (!spot.equals(feet)) {
            feet = spot;
            setDirty();
        }
    }

    static void tick(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD || !(level.getChunkSource().getGenerator() instanceof MapGenerator))
            return;
        var data = get(level);
        if (data.locked()) return;
        if (!RoadCamp.single(level)) {
            data.retire();
            return;
        }
        var player = level.players().get(0);
        var actor = data.body == null ? null : data.body.get();
        if (!player.isAlive() || player.isSpectator() || player.isCreative() || player.hasDisconnected()) {
            data.retire();
            return;
        }
        if (actor == null || actor.isRemoved() || level.getEntity(actor.getUUID()) != actor) {
            data.retire();
            if (level.getGameTime() % 10 == 0) data.appear(level, player);
            return;
        }
        if (!actor.isAlive() || player.distanceToSqr(actor) > 64 * 64) {
            data.retire();
            return;
        }
        if (!level.isPositionEntityTicking(actor.blockPosition())) return;
        if (!actor.position().equals(data.feet) && actor.onGround() && !actor.isInWaterOrBubble()
                && !actor.isInWall() && valid(actor.position())) {
            data.feet = actor.position();
            data.setDirty();
        }
        if (actor.busy() || !player.getUUID().equals(data.pact.owner()) || player.isPassenger()) {
            data.stop(actor);
            if (!actor.busy()) actor.noticeCustomer(player);
            return;
        }
        data.walk(level, actor, player);
    }

    // Only ever aim at an actual footstep. Reuse the inn's yield and floor
    // checks. Separating leaves the traveller here, including across reloads.
    private void walk(ServerLevel level, Wayfarer actor, ServerPlayer player) {
        if (player.onGround() && !player.isInWaterOrBubble()) trail.mark(player.position());
        var target = trail.lead(0, cursor, actor.position());
        if (target != null) cursor = target.sequence();
        if (target == null || actor.distanceToSqr(player) < 4 || actor.distanceToSqr(target.feet()) < .16
                || !gait.onSteps(level, actor, new PilgrimWay.Point(target.feet().x, target.feet().z))) {
            gait.stop(actor);
            actor.setActivity(Wayfarer.Activity.IDLE);
        }
    }
}
