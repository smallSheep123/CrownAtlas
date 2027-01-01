package cn.crownatlas;

import cn.crownatlas.SettlementPlan.Use;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;

/** One short-lived Wayfarer per shift, at most two in each town. */
final class HouseholdLife extends SavedData {
    static final String KEY = "crownatlas_households";
    private static final int VERSION = 1;
    private final List<Shift> shifts = List.of(new Shift(0), new Shift(1),
            new Shift(0, Use.BAKE), new Shift(1, Use.FORGE), new Shift(3));
    private CompoundTag unsupported;

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(HouseholdLife::tick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, HouseholdLife::placed);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, HouseholdLife::visitor);
    }

    private static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getPlacedBlock().getBlock() instanceof BedBlock)
                || !active(level)) return;
        StreetLife.streetBed(level,event.getPos(),true);
        var data = level.getDataStorage().computeIfAbsent(HouseholdLife::load, HouseholdLife::new, KEY);
        if (data.unsupported != null) return;
        for (var shift : data.shifts) if (shift.rest.bed.owns(event.getPos())) {
            shift.rest.reserve();
            data.setDirty();
        }
    }

    // Yield a guest bed before vanilla processes its use. Never change
    // another sleeper's occupancy, spawn point or interaction result.
    private static void visitor(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getHand() != InteractionHand.MAIN_HAND
                || event.getEntity().isSpectator() || event.getEntity().isShiftKeyDown() || !active(level)
                || !level.isPositionEntityTicking(event.getPos())
                || !(level.getBlockState(event.getPos()).getBlock() instanceof BedBlock)) return;
        StreetLife.streetBed(level,event.getPos(),false);
        var data = level.getDataStorage().get(HouseholdLife::load, KEY);
        if (data == null || data.unsupported != null) return;
        for (var shift : data.shifts) if (shift.rest.bed.owns(event.getPos())) {
            var actor = shift.body == null ? null : shift.body.get();
            if (actor == null || actor.isRemoved()) {
                if (shift.rest.release(level, actor)) data.setDirty();
            } else if (actor.isAlive() && actor.isSleeping() && shift.rest.tick(level, actor, true)) data.setDirty();
        }
    }

    private static boolean active(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD
                && level.getChunkSource().getGenerator() instanceof MapGenerator;
    }

    // Only a currently admitted keeper on their own ground floor can
    // handle bags. A copied identity or a traveller from another inn cannot.
    static boolean atInn(ServerLevel level, Wayfarer keeper) {
        if (!active(level) || keeper.level() != level || keeper.role() != Wayfarer.Role.COURIER
                || !keeper.getUUID().equals(Wayfarer.stableId(level, keeper.identity()))) return false;
        var data = level.getDataStorage().get(HouseholdLife::load, KEY);
        if (data == null || data.unsupported != null) return false;
        for (var shift : data.shifts) {
            if (shift.body == null || shift.body.get() != keeper) continue;
            var plan = shift.plan;
            return plan.lot.use() == Use.LODGE && plan.id.equals(keeper.identity())
                    && plan.inside(keeper.getX(), keeper.getY(), keeper.getZ());
        }
        return false;
    }

    private static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
                || !active(level)) return;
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
        final HearthRest rest;
        private final StreetLifeGround gait = new StreetLifeGround();
        private WeakReference<Wayfarer> body;
        private UUID uuid;
        private Vec3 saved;
        private int goal, remaining;
        private long awayUntil;

        Shift(int town) { this(town, Use.LODGE); }
        Shift(int town, Use use) {
            plan = new HouseholdPlan(town, use);
            rest = new HearthRest(plan.bedside());
        }

        CompoundTag write() {
            var tag = new CompoundTag();
            tag.putLong("awayUntil", awayUntil);
            rest.write(tag);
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
            rest.read(tag, false);
            if (!tag.contains("x", Tag.TAG_DOUBLE) || !tag.contains("z", Tag.TAG_DOUBLE)
                    || !tag.contains("goal", Tag.TAG_INT) || !tag.contains("remaining", Tag.TAG_INT)) return;
            double x = tag.getDouble("x"), z = tag.getDouble("z");
            int next = tag.getInt("goal"), ticks = tag.getInt("remaining");
            if (next < 0 || next >= plan.circuit.size() || !plan.onLeg(x, z, next)
                    || ticks < 0 || ticks > plan.circuit.get(next).pause()) return;
            saved = new Vec3(x, plan.floor, z);
            goal = next;
            remaining = ticks;
            if (goal == rest.bed.branch() && saved.distanceToSqr(rest.bed.way().get(0)) <= .05)
                rest.read(tag, true);
        }

        private boolean near(ServerLevel level, int range) {
            for (var player : NearbyPlayers.around(level, plan.lot.x(), plan.lot.z())) {
                if (!player.isSpectator() && player.distanceToSqr(plan.lot.x() + .5, plan.floor,
                        plan.lot.z() + .5) < range * range) return true;
            }
            return false;
        }

        // HouseRooms places the smithing table on a log, one course above the feet.
        private boolean station(ServerLevel level, HouseholdPlan.Task task) {
            int edge = 1 - plan.lot.a();
            return switch (task) {
                case COUNTER -> at(level, 2, 0, 3 - plan.lot.b()).is(BlockTags.PLANKS);
                case OVEN -> at(level, edge + 1, 0, 2 - plan.lot.b()).is(Blocks.SMOKER);
                case MIX -> at(level, edge, 0, -1).is(Blocks.CRAFTING_TABLE);
                case BREAD -> at(level, edge, 0, 1).is(Blocks.STRIPPED_OAK_LOG);
                case STOCK -> at(level, edge, 0, 4).is(Blocks.BARREL);
                case BENCH -> at(level, edge, 1, -2).is(Blocks.SMITHING_TABLE);
                case ANVIL -> at(level, -2, 0, 0).is(BlockTags.ANVIL);
                default -> false;
            };
        }

        private BlockState at(ServerLevel level, int u, int up, int v) {
            var pos = new BlockPos(plan.x(u, v), plan.floor + up, plan.z(u, v));
            return level.isPositionEntityTicking(pos) ? level.getBlockState(pos) : Blocks.AIR.defaultBlockState();
        }

        private boolean admit(ServerLevel level) {
            if (level.getGameTime() < awayUntil || !near(level, 48)) return false;
            var home = plan.circuit.get(0);
            var at = rest.active() ? rest.feet() : saved != null ? saved : new Vec3(home.feet().x(), plan.floor, home.feet().z());
            if (!level.isPositionEntityTicking(BlockPos.containing(at))
                    || !rest.active() && !station(level, home.task())) return false;
            var floor = StreetLifeGround.resume(level, at);
            if (floor == null || !(rest.active() ? rest.mayResume(floor) : plan.inside(floor.x, floor.y, floor.z))
                    || saved == null && StreetLifeGround.visible(level, floor)) return false;
            var role = switch (plan.lot.use()) {
                case BAKE -> Wayfarer.Role.TRAVELLER;
                case FORGE -> Wayfarer.Role.HAND;
                default -> Wayfarer.Role.COURIER;
            };
            var mob = Wayfarer.create(level, role, plan.id);
            mob.moveTo(floor.x, floor.y, floor.z, rest.resumeYaw(home.yaw()), 0);
            if (!level.noCollision(mob) || !level.getEntities(mob, mob.getBoundingBox(),
                    e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()).isEmpty()
                    || !level.addFreshEntity(mob)) return false;
            body = new WeakReference<>(mob);
            if (saved == null) remaining = home.pause();
            if (rest.active()) rest.tick(level, mob, HouseholdPlan.daytime(level.getDayTime()));
            else saved = floor;
            return true;
        }

        static void face(Wayfarer mob, float angle, float rate) {
            float yaw = Mth.approachDegrees(mob.getYRot(), angle, rate);
            mob.setYRot(yaw);
            mob.setYBodyRot(yaw);
            if (!mob.watchingStreet()) mob.setYHeadRot(Mth.approachDegrees(mob.getYHeadRot(), yaw, 10));
        }

        boolean update(ServerLevel level) {
            if (uuid == null) uuid = Wayfarer.stableId(level, plan.id);
            var entity = level.getEntity(uuid);
            if (entity == null) {
                // A hidden section can retain a noSave body outside the UUID index.
                var old = body == null ? null : body.get();
                // A visitor may be standing on the only clear tile to
                // re-admit the resident. Do not leave an orphaned claim.
                boolean released = rest.release(level, old);
                if (old != null && !old.isRemoved()) old.discard();
                body = null;
                return admit(level) || released;
            }
            if (!(entity instanceof Wayfarer mob) || !plan.id.equals(mob.identity())) return false;
            if (!mob.isAlive()) {
                if (awayUntil > level.getGameTime()) return false;
                rest.release(level, mob);
                rest.reset();
                awayUntil = level.getGameTime() + 24000;
                saved = null;
                goal = remaining = 0;
                gait.stop(mob);
                return true;
            }
            if (!mob.busy() && !near(level, 64)) {
                gait.stop(mob);
                rest.release(level, mob);
                mob.discard();
                body = null;
                return true;
            }
            if (!level.isPositionEntityTicking(mob.blockPosition())) return false;
            if (!rest.active() && mob.onGround() && Math.abs(mob.getY() - plan.floor) < .125
                    && plan.onLeg(mob.getX(), mob.getZ(), goal)) saved = mob.position();
            boolean talking = mob.busy();
            boolean day = HouseholdPlan.daytime(level.getDayTime());
            if (rest.active() && mob.isSleeping()) return rest.tick(level, mob, day);
            if (talking || mob.hurtTime > 0) {
                gait.stop(mob);
                mob.setActivity(talking ? Wayfarer.Activity.TALK : Wayfarer.Activity.IDLE);
                return false;
            }
            if (rest.active()) return rest.tick(level, mob, day);
            var target = plan.circuit.get(goal);
            var end = target.feet();
            boolean workshop = plan.lot.use() != Use.LODGE;
            if (mob.distanceToSqr(end.x(), plan.floor, end.z()) > .05) {
                var point = plan.approach(goal, mob.getX(), mob.getZ());
                // Turn in place first. Moving through a half-turn at the
                // counter pushes the courier sideways into an adjacent stool.
                float heading = (float) Math.toDegrees(Math.atan2(mob.getX() - point.x(), point.z() - mob.getZ()));
                if (Math.abs(Mth.wrapDegrees(heading - mob.getYRot())) > 25) {
                    gait.stop(mob);
                    mob.setActivity(Wayfarer.Activity.IDLE);
                    face(mob, heading, 24);
                    return true;
                }
                // Reuse the narrow passage gait: wait for visitors, never push past a door.
                if (!gait.onSteps(level, mob, point)) gait.stop(mob);
                if (workshop && mob.getMainHandItem().is(Items.STICK))
                    mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                return true;
            }
            gait.stop(mob);
            if (!day && goal == rest.bed.branch() && mob.onGround()) {
                saved = mob.position();
                remaining = 0;
                rest.start(saved);
                return true;
            }
            if (!day || remaining == 0) {
                goal = (goal + 1) % plan.circuit.size();
                remaining = plan.circuit.get(goal).pause();
                return true;
            }
            boolean work = target.task() != HouseholdPlan.Task.DOOR && (!workshop || station(level, target.task()));
            mob.setActivity(work ? Wayfarer.Activity.WORK : Wayfarer.Activity.IDLE);
            if (workshop && work) {
                // Wayfarer disables loot, equipment drops and pickups. No container is touched.
                var tool = switch (target.task()) {
                    case BENCH, ANVIL -> Items.IRON_INGOT;
                    case MIX, STOCK -> Items.WHEAT;
                    default -> Items.BREAD;
                };
                if (!mob.getMainHandItem().is(tool)) mob.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
            }
            face(mob, target.yaw(), 12);
            if (work && remaining % 38 == 12) mob.swing(InteractionHand.MAIN_HAND);
            remaining--;
            return true;
        }
    }
}
