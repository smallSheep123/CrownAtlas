package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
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
    private static final int VERSION = 1;
    private static final Vec3 MEETING = meeting();
    private static final Set<String> FIELDS = Set.of("version", "id", "revision", "owner", "x", "y", "z");
    private CompanionPact pact = CompanionPact.FREE;
    private Vec3 feet;
    private CompoundTag unsupported;
    private WeakReference<Wayfarer> body;
    private final StreetLifeGround gait = new StreetLifeGround();
    private final FreeMarchTrail trail = new FreeMarchTrail();
    private final ArrayDeque<FreeMarchTrail.Mark> pending = new ArrayDeque<>();
    private FreeMarchTrail.Mark cursor, landing, previous, bridge;
    private Vec3 lastPlayerFoot;
    private int still;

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
        // highlands.json and MapGenerator span 576 blocks starting at -64.
        // Apply the same bounds on load, on each grounded step and on return.
        return RoadFooting.finite(at) && at.y >= -64 && at.y < 512;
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

    private void forgetTrail() {
        if (trail.size() > 0) trail.clear();
        pending.clear();
        cursor = landing = previous = bridge = null;
        lastPlayerFoot = null;
        still = 0;
    }

    private void stop(Wayfarer actor) {
        forgetTrail();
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

    private static boolean nearby(Vec3 here, Vec3 goal) {
        return here.distanceToSqr(goal) <= 25 && Math.abs(here.y - goal.y) <= 1.01;
    }

    // Keep unwalked marks across a local break. The ordinary trail only
    // contains the newest leg and therefore cannot remember an earlier bend.
    private void observe(Vec3 here, Vec3 sample) {
        if (sample == null) return;
        var last = trail.latest();
        if (!trail.mark(sample)) {
            if (trail.size() == 0) forgetTrail();
            return;
        }
        if (pending.size() == 64 || trail.size() == 1 && last != null
                && (!nearby(last.feet(), sample)
                || cursor == null && last.feet().distanceToSqr(sample) > 2.5 * 2.5)) {
            forgetTrail();
            trail.mark(sample);
        } else if (trail.size() == 1) {
            bridge = last;
            landing = null;
        } else if (Math.abs(here.y - sample.y) > 1.01 && nearby(here, last.feet())) {
            // A close turn can skip two marks. Preserve the preceding riser.
            landing = last;
        }
        pending.addLast(trail.latest());
    }

    private Vec3 aim(FreeMarchTrail.Mark target) {
        while (!pending.isEmpty() && pending.getFirst().sequence() < target.sequence())
            previous = pending.removeFirst();
        cursor = target;
        return target.feet();
    }

    // Only a level, forward straight can be aimed as one step. Use the
    // measured line, allowing for rounding in the world coordinates.
    private boolean straight(Vec3 here) {
        var start = previous == null ? here : previous.feet();
        var end = bridge.feet();
        if (start.y != end.y) return false;
        double x = end.x - start.x, z = end.z - start.z;
        double extent = x * x + z * z;
        double epsilon = 8 * Math.max(Math.ulp(Math.max(Math.abs(start.x), Math.abs(end.x))),
                Math.ulp(Math.max(Math.abs(start.z), Math.abs(end.z)))) * Math.sqrt(extent);
        double along = 0;
        for (var mark : pending) {
            if (mark == bridge) return along < extent;
            var point = mark.feet();
            double dx = point.x - start.x, dz = point.z - start.z;
            double projection = x * dx + z * dz;
            if (point.y != start.y || projection <= along || Math.abs(dx * z - dz * x) > epsilon)
                return false;
            along = projection;
        }
        return false;
    }

    Vec3 nextStep(Vec3 here, Vec3 print) {
        observe(here, print);
        // The player can pause while the traveller is still in motion.
        // Retire reached steps even if lead() has no newer goal yet.
        while (pending.size() > 1 && here.distanceToSqr(pending.getFirst().feet()) < .16) {
            previous = pending.removeFirst();
            if (bridge != null) cursor = previous;
            if (previous == bridge) bridge = null;
        }
        if (bridge != null) {
            var next = pending.getFirst();
            if (!nearby(here, next.feet())) {
                forgetTrail();
                return null;
            }
            return aim(nearby(here, bridge.feet()) && straight(here) ? bridge : next);
        }
        // Once the bend is reached, start on the first unwalked mark.
        // A spatial nearest search could skip a hairpin on the new leg.
        long from = cursor == null ? -1 : Math.max(cursor.sequence(), pending.getFirst().sequence());
        var target = trail.lead(0, from, here);
        if (target != null && nearby(here, target.feet())) return aim(target);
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
                || !gait.onSteps(level, actor, new PilgrimWay.Point(goal.x, goal.z))) {
            gait.stop(actor);
            actor.setActivity(Wayfarer.Activity.IDLE);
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
