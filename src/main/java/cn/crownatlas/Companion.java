package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/** One civilian at the birch inn. The agreement and last grounded position
 * belong to the world. The Wayfarer, conversation and footprints do not. */
final class Companion extends SavedData {
    static final String ID = "companion/birch/0";
    static final String KEY = "crownatlas_first_companion";
    private static final int VERSION = 1, HOLD_VERSION = 2;
    private static final Vec3 MEETING = meeting();
    private static final Set<String> FIELDS = Set.of("version", "id", "revision", "owner", "x", "y", "z", "holding");
    private boolean holding;
    private boolean signalled; // only for the current continuous sneak; never persisted
    private CompanionPact pact = CompanionPact.FREE;
    private Vec3 feet;
    private CompoundTag unsupported;
    private WeakReference<Wayfarer> body;
    private final RecentHit<ServerPlayer> injury = new RecentHit<>();
    private final StreetLifeGround gait = new StreetLifeGround();
    private final FreeMarchTrail trail = new FreeMarchTrail();
    private final BirchGuide guide = new BirchGuide();
    private FreeMarchTrail.Mark cursor, landing;
    private Vec3 lastPlayerFoot;
    private int still;

    static Companion get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Companion::load, Companion::new, KEY);
    }

    CompanionPact pact() { return pact; }
    boolean locked() { return unsupported != null; }

    boolean onWatch(UUID visitor) {
        return holding && !locked() && visitor != null && visitor.equals(pact.owner());
    }

    // 1.20.1 saves HurtByTimestamp but restarts the player's tickCount on
    // login. A number alone can look recent again even minutes later. Only
    // remember a hit attributed to an attacker on this live player body.
    // Keep the original deadline if the attacker then dies or disappears.
    static final class RecentHit<P> {
        private WeakReference<P> victim;
        private int hit;

        boolean active(P player, int tick, int stamp, boolean attributed) {
            if (player == null) return false;
            boolean same = victim != null && victim.get() == player;
            if (attributed && stamp > 0 && stamp <= tick && tick - stamp < 80) {
                if (!same) victim = new WeakReference<>(player);
                if (!same || stamp > hit) hit = stamp;
                same = true;
            }
            return same && tick >= hit && tick - hit < 80;
        }
    }

    boolean recentlyHit(ServerPlayer player) {
        return injury.active(player, player.tickCount, player.getLastHurtByMobTimestamp(),
                player.getLastHurtByMob() != null);
    }

    // Only the person travelling with us may inspect the last grounded
    // footprint. No lookup of the body or its chunk is needed after a ride.
    Vec3 lastFootprint(UUID visitor) {
        return !locked() && visitor != null && visitor.equals(pact.owner()) ? feet : null;
    }

    Component trailNote(ServerPlayer player) {
        if (holding || lastFootprint(player.getUUID()) == null || body == null) return null;
        var actor = body.get();
        return actor != null && present(actor) && player.serverLevel().getEntity(actor.getUUID()) == actor
                ? guide.ask(player, actor) : null;
    }

    static Vec3 meeting() {
        var inn = new HouseholdPlan(1);
        int outside = inn.lot.b() + 4;
        return new Vec3(inn.x(-4, outside) + .5, inn.floor, inn.z(-4, outside) + .5);
    }

    static Companion load(CompoundTag tag) {
        var data = new Companion();
        try {
            int version = tag.getInt("version");
            if (!FIELDS.containsAll(tag.getAllKeys()) || !tag.contains("version", Tag.TAG_INT)
                    || !ID.equals(tag.getString("id"))
                    || !tag.contains("revision", Tag.TAG_LONG) || tag.contains("owner") && !tag.hasUUID("owner")
                    || !tag.contains("x", Tag.TAG_DOUBLE) || !tag.contains("y", Tag.TAG_DOUBLE)
                    || !tag.contains("z", Tag.TAG_DOUBLE)) throw new IllegalArgumentException("Companion fields");
            var at = new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
            if (!valid(at)) throw new IllegalArgumentException("Companion position");
            UUID owner = tag.contains("owner") ? tag.getUUID("owner") : null;
            // Keep v1 strict. Only an active owner and an explicit byte 1
            // can claim the new shape. A changed version alone is unreadable.
            boolean held = version == HOLD_VERSION && owner != null && tag.contains("holding", Tag.TAG_BYTE)
                    && tag.getByte("holding") == 1;
            if (!held && (version != VERSION || tag.contains("holding")))
                throw new IllegalArgumentException("Companion order");
            data.pact = new CompanionPact(owner, tag.getLong("revision"));
            data.holding = held;
            data.feet = at;
        } catch (IllegalArgumentException invalid) {
            data.unsupported = tag.copy();
        }
        return data;
    }

    private static boolean valid(Vec3 at) {
        // highlands.json and MapGenerator span 576 blocks starting at -64.
        // Apply the same bounds on load, on each grounded step and on return.
        return RoadFooting.finite(at) && at.y >= -64 && at.y < 512;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (locked()) return unsupported.copy();
        Vec3 at = feet == null ? MEETING : feet;
        tag.putInt("version", holding ? HOLD_VERSION : VERSION);
        if (holding) tag.putBoolean("holding", true);
        else tag.remove("holding");
        tag.putString("id", ID);
        tag.putLong("revision", pact.revision());
        if (pact.owner() != null) tag.putUUID("owner", pact.owner());
        else tag.remove("owner");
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
        if (!confirm(player.getUUID(), expected, choice, CompanionWire.choice(player, pact))) return false;
        stop(actor);
        return true;
    }

    boolean confirm(UUID visitor, long expected, CompanionPact.Choice choice, CompanionPact.Choice current) {
        if (locked()) return false;
        var next = pact.confirm(visitor, expected, choice, current);
        if (next == pact) return false;
        pact = next;
        holding = signalled = false;
        forgetTrail();
        setDirty();
        return true;
    }

    enum Order { HOLD, FOLLOW, BLOCKED, IGNORE }

    // Vanilla repeats use on a held button. Spend even a rejected gesture,
    // so finishing a meal or unequipping a shield cannot turn it into an order.
    void observeSneak(boolean down, boolean usingItem) {
        if (!down) signalled = false;
        // During a meal the client suppresses entity use. Its first packet
        // can arrive with both hands already empty on the very last bite.
        else if (usingItem) signalled = true;
    }

    Order order(UUID visitor, boolean mainEmpty, boolean offEmpty, boolean usingItem, Vec3 ground) {
        if (locked() || signalled || visitor == null || !visitor.equals(pact.owner())) return Order.IGNORE;
        signalled = true;
        if (!mainEmpty || !offEmpty || usingItem || ground == null || !valid(ground)) return Order.BLOCKED;
        feet = ground;
        holding = !holding;
        forgetTrail();
        setDirty();
        return holding ? Order.HOLD : Order.FOLLOW;
    }

    Order signal(ServerPlayer player, Wayfarer actor) {
        if (!present(actor) || !player.isShiftKeyDown()) return Order.IGNORE;
        boolean stable = player.onGround() && !player.isPassenger() && !player.isSleeping()
                && !player.isFallFlying() && !player.isInWaterOrBubble() && actor.onGround()
                && !actor.isPassenger() && !actor.isInWaterOrBubble() && !actor.isInWall();
        var result = order(player.getUUID(), player.getMainHandItem().isEmpty(),
                player.getOffhandItem().isEmpty(), player.isUsingItem(), stable ? actor.position() : null);
        if (result == Order.HOLD || result == Order.FOLLOW) {
            stop(actor);
            // Cancel only the residual horizontal stride at the agreed spot.
            if (result == Order.HOLD) actor.setDeltaMovement(0, actor.getDeltaMovement().y, 0);
        }
        return result;
    }

    private void forgetTrail() {
        if (trail.size() > 0) trail.clear();
        cursor = landing = null;
        lastPlayerFoot = null;
        still = 0;
    }

    private void stop(Wayfarer actor) {
        forgetTrail();
        guide.clear();
        if (actor != null && !actor.isRemoved()) {
            gait.stop(actor);
            if (!actor.busy()) actor.setActivity(Wayfarer.Activity.IDLE);
        }
    }

    private void retire() {
        var actor = body == null ? null : body.get();
        body = null;
        stop(actor);
        if (actor != null && !actor.isRemoved()) actor.discard();
    }

    private void appear(ServerLevel level, ServerPlayer player) {
        Vec3 at = feet == null ? MEETING : feet;
        if (player.distanceToSqr(at) > 48 * 48 || !level.isPositionEntityTicking(BlockPos.containing(at))) return;
        Vec3 spot = StreetLifeGround.resume(level, at);
        if (spot == null || !valid(spot) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(spot))) return;
        if (feet == null && StreetLifeGround.visible(level, spot)) return;
        if (level.getEntity(Wayfarer.stableId(level, ID)) != null) return;
        var actor = Wayfarer.create(level, Wayfarer.Role.TRAVELLER, ID);
        actor.setMaxUpStep(1f);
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
            data.observeSneak(false, false);
            data.retire();
            return;
        }
        var player = level.players().get(0);
        data.observeSneak(player.isShiftKeyDown() && player.isAlive() && !player.hasDisconnected()
                && player.getUUID().equals(data.pact.owner()), player.isUsingItem());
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
        if (data.holding || actor.busy() || !player.getUUID().equals(data.pact.owner()) || player.isPassenger()) {
            data.stop(actor);
            if (!data.holding && !actor.busy()) actor.noticeCustomer(player);
            return;
        }
        data.guide.pass(player, actor);
        data.walk(level, actor, player);
    }

    private static boolean nearby(Vec3 here, Vec3 goal) {
        return here.distanceToSqr(goal) <= 25 && Math.abs(here.y - goal.y) <= 1.01;
    }

    // Keep the last real footprint when the server samples several steps
    // at once. Never interpolate a route across a ride or between floors.
    Vec3 nextStep(Vec3 here, Vec3 print) {
        if (holding) return null;
        var last = trail.latest();
        if (print != null && trail.mark(print)) {
            if (trail.size() == 1) {
                landing = null;
                cursor = last != null && last.feet().distanceToSqr(print) <= 2.5 * 2.5
                        && Math.abs(last.feet().y - print.y) <= 1.01 ? last : null;
            } else if (Math.abs(here.y - print.y) > 1.01 && nearby(here, last.feet())) {
                // A close turn can skip two marks. Keep just the actual
                // predecessor of the first step on the higher/lower floor.
                landing = last;
            }
        }
        var target = trail.lead(0, cursor == null ? -1 : cursor.sequence(), here);
        if (target != null && nearby(here, target.feet())) {
            cursor = target;
            return target.feet();
        }
        if (target != null && landing != null && landing.sequence() + 1 == target.sequence())
            cursor = landing;
        // On a tight stair, lead can advance before our feet have climbed
        // the previous riser. Finish that step while it is still adjacent.
        if (cursor != null && (target == null || target.sequence() == cursor.sequence() + 1)
                && nearby(here, cursor.feet()) && here.distanceToSqr(cursor.feet()) >= .16)
            return cursor.feet();
        if (target != null) forgetTrail();
        return null;
    }

    // Close the last fraction of a leg once the player actually stops.
    // Never initiate movement from a stationary login or a lost trail.
    Vec3 arrival(Vec3 here, Vec3 goal, Vec3 player, boolean visible) {
        still = player != null && player.equals(lastPlayerFoot) ? Math.min(6, still + 1) : 0;
        lastPlayerFoot = player;
        // A nearby player on the far side of a wall has not been reached.
        if (!visible || still < 6 || goal == null || here.distanceToSqr(goal) > 1.5 * 1.5
                || Math.abs(here.y - player.y) > .6 || here.distanceToSqr(player) > 4 * 4) return goal;
        return here.distanceToSqr(player) > 2.75 * 2.75 ? player : null;
    }

    private void walk(ServerLevel level, Wayfarer actor, ServerPlayer player) {
        var here = actor.position();
        var print = player.onGround() && !player.isInWaterOrBubble() ? player.position() : null;
        var step = nextStep(here, print);
        double distanceSq = actor.distanceToSqr(player);
        boolean visible = step != null && distanceSq <= 4 * 4 && actor.hasLineOfSight(player);
        var goal = arrival(here, step, print, visible);
        if (goal == null || (visible && distanceSq < 4) || here.distanceToSqr(goal) < .16
                || !gait.onFootprint(level, actor, goal)) {
            gait.stop(actor);
            if (!guide.gesture(player, actor)) actor.setActivity(Wayfarer.Activity.IDLE);
            return;
        }
        // Keep the inn's floor and pedestrian checks in charge of every
        // step. Never override a yield, a missing floor or a blocked lane.
        if (actor.activity() != Wayfarer.Activity.WALK) return;
        double dx = goal.x - here.x, dz = goal.z - here.z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        if (Math.abs(Mth.wrapDegrees(actor.getYRot() - yaw)) > 32) {
            actor.getMoveControl().setWantedPosition(here.x, here.y, here.z, 0);
            actor.setYRot(Mth.approachDegrees(actor.getYRot(), yaw, 32));
            return;
        }
        double gap = player.position().subtract(here).horizontalDistance();
        actor.getMoveControl().setWantedPosition(goal.x, here.y, goal.z, pace(gap, Math.hypot(dx, dz)));
    }

    // A Wayfarer has .26 movement speed instead of a marcher's .275.
    // Brake over the last short step, as on a pier corner.
    static double pace(double gap, double remaining) {
        if (!Double.isFinite(gap) || !Double.isFinite(remaining) || gap < 0 || remaining <= 0) return 0;
        double stride = FreeMarch.stride(0, gap, false) * .275 / .26;
        return Math.min(stride, Math.sqrt(remaining * 2.05));
    }
}
