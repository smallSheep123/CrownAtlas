package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/** One short-lived Wayfarer per inn. Only the level owns the saved shifts. */
final class HouseholdLife extends SavedData {
    static final String KEY = "crownatlas_households";
    private static final int VERSION = 1;
    private final List<Shift> shifts = List.of(new Shift(0), new Shift(1));
    private CompoundTag unsupported;

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(HouseholdLife::tick);
    }

    private static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
                || level.dimension() != Level.OVERWORLD
                || !(level.getChunkSource().getGenerator() instanceof MapGenerator)) return;
        var data = level.getDataStorage().computeIfAbsent(HouseholdLife::load, HouseholdLife::new, KEY);
        if (data.unsupported != null) return;
        for (var shift : data.shifts) {
            if (shift.body == null && (level.players().isEmpty() || level.getGameTime() % 20 != 0)) continue;
            if (shift.update(level)) data.setDirty();
        }
    }

    static HouseholdLife load(CompoundTag tag) {
        var data = new HouseholdLife();
        if (!tag.contains("version", Tag.TAG_INT) || tag.getInt("version") != VERSION) {
            data.unsupported = tag.copy();
            return data;
        }
        for (var shift : data.shifts) shift.read(tag.getCompound(shift.plan.id));
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (unsupported != null) return unsupported.copy();
        tag.putInt("version", VERSION);
        for (var shift : shifts) tag.put(shift.plan.id, shift.write());
        return tag;
    }

    static final class Shift {
        final HouseholdPlan plan;
        private final StreetLifeGround gait = new StreetLifeGround();
        private WeakReference<Wayfarer> body;
        private UUID uuid;
        private Vec3 saved;
        private int goal, remaining;
        private long awayUntil;

        Shift(int town) { plan = new HouseholdPlan(town); }

        CompoundTag write() {
            var tag = new CompoundTag();
            tag.putLong("awayUntil", awayUntil);
            if (saved != null) {
                tag.putDouble("x", saved.x);
                tag.putDouble("z", saved.z);
                tag.putInt("goal", goal);
                tag.putInt("remaining", remaining);
            }
            return tag;
        }

        void read(CompoundTag tag) {
            awayUntil = Math.max(0, tag.getLong("awayUntil"));
            if (!tag.contains("x", Tag.TAG_DOUBLE) || !tag.contains("z", Tag.TAG_DOUBLE)
                    || !tag.contains("goal", Tag.TAG_INT) || !tag.contains("remaining", Tag.TAG_INT)) return;
            double x = tag.getDouble("x"), z = tag.getDouble("z");
            int next = tag.getInt("goal"), ticks = tag.getInt("remaining");
            if (!plan.inside(x, plan.floor, z) || next < 0 || next >= plan.circuit.size()
                    || ticks < 0 || ticks > plan.circuit.get(next).pause()) return;
            saved = new Vec3(x, plan.floor, z);
            goal = next;
            remaining = ticks;
        }

        private boolean near(ServerLevel level, int range) {
            for (var player : NearbyPlayers.around(level, plan.lot.x(), plan.lot.z())) {
                if (!player.isSpectator() && player.distanceToSqr(plan.lot.x() + .5, plan.floor,
                        plan.lot.z() + .5) < range * range) return true;
            }
            return false;
        }

        private boolean admit(ServerLevel level) {
            if (level.getGameTime() < awayUntil || !near(level, 48)) return false;
            var home = plan.circuit.get(0);
            var at = saved != null ? saved : new Vec3(home.feet().x(), plan.floor, home.feet().z());
            var counter = new BlockPos(plan.x(2, 3 - plan.lot.b()), plan.floor, plan.z(2, 3 - plan.lot.b()));
            if (!level.isPositionEntityTicking(BlockPos.containing(at)) ||
                    !level.isPositionEntityTicking(counter) || !level.getBlockState(counter).is(BlockTags.PLANKS))
                return false;
            var floor = StreetLifeGround.resume(level, at);
            if (floor == null || !plan.inside(floor.x, floor.y, floor.z)
                    || saved == null && StreetLifeGround.visible(level, floor)) return false;
            var mob = Wayfarer.create(level, Wayfarer.Role.COURIER, plan.id);
            mob.moveTo(floor.x, floor.y, floor.z, home.yaw(), 0);
            if (!level.noCollision(mob) || !level.getEntities(mob, mob.getBoundingBox(),
                    e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()).isEmpty()
                    || !level.addFreshEntity(mob)) return false;
            body = new WeakReference<>(mob);
            if (saved == null) remaining = home.pause();
            saved = floor;
            return true;
        }

        boolean update(ServerLevel level) {
            if (uuid == null) uuid = Wayfarer.stableId(level, plan.id);
            var entity = level.getEntity(uuid);
            if (entity == null) {
                // A hidden section can retain a noSave body outside the UUID index.
                var old = body == null ? null : body.get();
                if (old != null && !old.isRemoved()) old.discard();
                body = null;
                return admit(level);
            }
            if (!(entity instanceof Wayfarer mob) || !plan.id.equals(mob.identity())) return false;
            if (!mob.isAlive()) {
                if (awayUntil > level.getGameTime()) return false;
                awayUntil = level.getGameTime() + 24000;
                saved = null;
                goal = remaining = 0;
                gait.stop(mob);
                return true;
            }
            if (!mob.busy() && !near(level, 64)) {
                gait.stop(mob);
                mob.discard();
                body = null;
                return true;
            }
            if (!level.isPositionEntityTicking(mob.blockPosition())) return false;
            if (mob.onGround() && plan.inside(mob.getX(), mob.getY(), mob.getZ())) saved = mob.position();
            if (mob.busy() || mob.hurtTime > 0 || !HouseholdPlan.daytime(level.getDayTime())) {
                gait.stop(mob);
                mob.setActivity(mob.busy() ? Wayfarer.Activity.TALK :
                        mob.hurtTime > 0 ? Wayfarer.Activity.IDLE : Wayfarer.Activity.REST);
                return false;
            }
            var target = plan.circuit.get(goal);
            var point = target.feet();
            if (mob.distanceToSqr(point.x(), plan.floor, point.z()) > .05) {
                // Reuse the narrow passage gait: wait for visitors, never push past a door.
                if (!gait.onSteps(level, mob, point)) gait.stop(mob);
                return true;
            }
            gait.stop(mob);
            if (remaining == 0) {
                goal = (goal + 1) % plan.circuit.size();
                remaining = plan.circuit.get(goal).pause();
                return true;
            }
            boolean door = target.task() == HouseholdPlan.Task.DOOR;
            mob.setActivity(door ? Wayfarer.Activity.IDLE : Wayfarer.Activity.WORK);
            float yaw = Mth.approachDegrees(mob.getYRot(), target.yaw(), 12);
            mob.setYRot(yaw);
            mob.setYBodyRot(yaw);
            mob.setYHeadRot(Mth.approachDegrees(mob.getYHeadRot(), yaw, 10));
            if (!door && remaining % 38 == 12) mob.swing(InteractionHand.MAIN_HAND);
            remaining--;
            return true;
        }
    }
}
