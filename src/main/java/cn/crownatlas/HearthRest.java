package cn.crownatlas;

import cn.crownatlas.HouseholdPlan.Bedside;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** The daytime circuit remains the owner's only job. This reversible spur
 * starts and ends at one of its stops. A daylight change can reverse the
 * walk even halfway up a stair, without ever resetting the actor's feet. */
final class HearthRest {
    // Only assigned street workers get a spur. The door, first safe wake
    // side and bed are surveyed once, never searched for in loaded chunks.
    private record Room(Bedside route,boolean blue,boolean reverseWake) {}
    private static final class Homes {
        static final Map<String,Room> ROOMS=Map.of(
                GreenWay.GREEN,new Room(GreenWay.cottage(),false,false),
                // The tailor goes round the planters to the loom house.
                // A chest beside the pillow rules out the east exit.
                MarketLife.Job.TAILOR.id,new Room(new Bedside(4,List.of(
                        tile(-82,-1514),tile(-84,-1514),tile(-84,-1516),tile(-88,-1516),
                        tile(-88,-1511),tile(-90,-1511),tile(-90,-1500),tile(-93,-1500)),
                        new BlockPos(-93,161,-1498),Direction.SOUTH,false),true,true));
        static final Set<BlockPos> BEDS=ROOMS.values().stream()
                .flatMap(room->java.util.stream.Stream.of(room.route.head(),room.route.foot()))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        private static Vec3 tile(int x,int z){return new Vec3(x+.5,161,z+.5);}
    }
    static boolean streetBed(BlockPos pos){return Homes.BEDS.contains(pos);}
    static HearthRest streetHome(StreetLifeRoutes.Route route){
        var room=Homes.ROOMS.get(route.id());
        if(room==null||room.route.branch()!=route.night())return null;
        var entry=route.stops()[route.night()];
        // Leave a moved workshop on its normal schedule until resurveyed.
        if(room.route.way().get(0).distanceToSqr(entry.x()+.5,entry.y(),entry.z()+.5)>.001)return null;
        return new HearthRest(room);
    }
    final Bedside bed;
    private final boolean blue,reverseWake;
    private int edge = -1;
    private int retryBed;
    private Vec3 saved;
    private boolean lease, privateBed;

    HearthRest(Bedside bed) { this(new Room(bed,bed.inn(),false)); }
    private HearthRest(Room room) {
        bed=room.route;
        blue=room.blue;
        reverseWake=room.reverseWake;
    }
    boolean active() { return edge >= 0; }
    Vec3 feet() { return saved; }
    boolean privateBed() { return privateBed; }
    void reserve() { privateBed = true; }
    void reset() { edge = -1; saved = null; lease = false; retryBed = 0; }
    void start(Vec3 feet) {
        edge = 0;
        retryBed = 0;
        saved = feet;
    }
    int target(boolean day) { return day ? edge : min(edge + 1, bed.way().size() - 1); }
    void arrived(boolean day, Vec3 feet) {
        edge = day ? target(true) - 1 : target(false);
        saved = active() ? feet : null;
    }

    // Retain an exact position on the lower-index edge in both directions.
    // A sleeping record stores the last standing tile, never a position
    // inside the mattress. Reload must validate the bed anew.
    void write(CompoundTag root) {
        if (privateBed) root.putBoolean("privateBed", true);
        if (!active()) return;
        CompoundTag tag = new CompoundTag();
        tag.putInt("edge", edge);
        tag.putDouble("x", saved.x); tag.putDouble("y", saved.y); tag.putDouble("z", saved.z);
        if (lease) tag.putBoolean("sleeping", true);
        root.put("rest", tag);
    }
    void read(CompoundTag root, boolean atBranch) {
        reset();
        privateBed = root.getBoolean("privateBed");
        if (!atBranch || !root.contains("rest", Tag.TAG_COMPOUND)) return;
        var tag = root.getCompound("rest");
        if (!tag.contains("edge", Tag.TAG_INT) || !tag.contains("x", Tag.TAG_DOUBLE)
                || !tag.contains("y", Tag.TAG_DOUBLE) || !tag.contains("z", Tag.TAG_DOUBLE)) return;
        int index = tag.getInt("edge");
        Vec3 point = new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
        if (!bed.along(index, point)) return;
        edge = index; saved = point;
        lease = tag.getBoolean("sleeping") && index == bed.way().size() - 1
                && point.distanceToSqr(bed.aisle()) < .001;
    }

    boolean mayResume(Vec3 p) { return active() && bed.along(edge, p); }
    float resumeYaw(float ordinary) { return edge == bed.way().size() - 1 ? bedsideYaw() : ordinary; }

    private boolean loaded(ServerLevel level) {
        return level.isPositionEntityTicking(bed.head()) && level.isPositionEntityTicking(bed.foot())
                && RoadFooting.loaded(level, bed.aisle(), Vec3.atBottomCenterOf(bed.foot()), 3);
    }
    private boolean matches(ServerLevel level) {
        var head = level.getBlockState(bed.head());
        var foot = level.getBlockState(bed.foot());
        return head.is(blue ? Blocks.BLUE_BED : Blocks.BROWN_BED) && foot.is(head.getBlock())
                && head.getValue(BedBlock.PART) == BedPart.HEAD && foot.getValue(BedBlock.PART) == BedPart.FOOT
                && head.getValue(BedBlock.FACING) == bed.facing() && foot.getValue(BedBlock.FACING) == bed.facing();
    }
    private boolean reserved(ServerLevel level) {
        if (privateBed) return true;
        for (var player : level.getServer().getPlayerList().getPlayers())
            if (player.getRespawnDimension() == level.dimension() && bed.owns(player.getRespawnPosition())) return true;
        return false;
    }
    private static boolean occupied(ServerLevel level, Wayfarer actor, AABB bounds) {
        return !level.getEntities(actor, bounds, e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()).isEmpty();
    }
    private boolean clear(ServerLevel level, Wayfarer actor) {
        var head = Vec3.atBottomCenterOf(bed.head());
        var foot = Vec3.atBottomCenterOf(bed.foot());
        AABB room = new AABB(head, foot).inflate(.38, 0, .38).move(0, .58, 0).expandTowards(0, 1.1, 0);
        return !level.getBlockState(bed.head()).getValue(BedBlock.OCCUPIED)
                && !level.getBlockState(bed.foot()).getValue(BedBlock.OCCUPIED)
                && level.noCollision(actor, room) && !level.containsAnyLiquid(room) && !occupied(level, actor, room)
                && level.clip(new ClipContext(actor.getEyePosition(), head.add(0, .8, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, actor)).getType() == HitResult.Type.MISS;
    }

    // OCCUPIED is persistent, but a Wayfarer is not saved in the chunk.
    // Only clear a lease we wrote, on the original bed, with no other sleeper.
    private boolean otherSleeper(ServerLevel level, Wayfarer actor) {
        return !level.getEntities(actor, new AABB(bed.head()).inflate(2),
                e -> e instanceof LivingEntity person && person.isSleeping()
                        && person.getSleepingPos().filter(bed::owns).isPresent()).isEmpty();
    }
    boolean release(ServerLevel level, Wayfarer actor) {
        if (!lease || !loaded(level)) return false;
        if (!privateBed && matches(level)) {
            var state = level.getBlockState(bed.head());
            if (state.getValue(BedBlock.OCCUPIED) && !otherSleeper(level, actor))
                state.setBedOccupied(level, bed.head(), actor, false);
        }
        lease = false;
        return true;
    }

    private static void waitHere(Wayfarer actor) {
        actor.setActivity(IDLE);
        actor.setDeltaMovement(Vec3.ZERO);
    }
    private float bedsideYaw() {
        return (reverseWake ? bed.facing().getCounterClockWise() : bed.facing().getClockWise()).toYRot();
    }
    // In a partitioned cottage the first three vanilla exits are solid
    // walls. A remodel can change that order. Check the actual endpoint
    // before taking the bed, not just when the resident wakes up.
    private boolean canStand(ServerLevel level, Wayfarer actor) {
        var at = BedBlock.findStandUpPosition(actor.getType(), level, bed.head(), bed.facing(), bedsideYaw());
        return at.isPresent() && at.get().distanceToSqr(bed.aisle()) <= .001
                && !occupied(level, actor, actor.getType().getDimensions().makeBoundingBox(at.get()));
    }
    private boolean lieDown(ServerLevel level, Wayfarer actor) {
        waitHere(actor);
        if (!loaded(level) || reserved(level) || !matches(level) || actor.isPassenger() || actor.isInWaterOrBubble()
                || actor.distanceToSqr(bed.aisle()) > .001 || !clear(level, actor) || !canStand(level, actor)) {
            retryBed = 19;
            return false;
        }
        HouseholdLife.Shift.face(actor, bedsideYaw(), 20);
        if (abs(Mth.wrapDegrees(actor.getYRot() - bedsideYaw())) > .1f) return false;
        actor.startSleeping(bed.head());
        actor.setActivity(REST);
        lease = true;
        return true;
    }
    private boolean wake(ServerLevel level, Wayfarer actor) {
        if (!loaded(level)) return false;
        if (!lease || privateBed || !matches(level) || otherSleeper(level, actor)) {
            // A newly placed bed may already belong to someone else. Drop
            // this body's old link before vanilla tries to free that bed.
            actor.clearSleepingPos();
        } else {
            // Use exactly the same first-choice side as vanilla. If someone
            // stands there, wait rather than wake across a wall or on a bed.
            if (!canStand(level, actor)) return false;
            actor.setYRot(bedsideYaw());
        }
        actor.stopSleeping();
        actor.setActivity(IDLE);
        lease = false;
        return true;
    }

    /** Called only for a living, ticking resident with no conversation. */
    boolean tick(ServerLevel level, Wayfarer actor, boolean day) {
        if (actor.isSleeping()) {
            if (!day && !privateBed && actor.hurtTime == 0 && (!loaded(level)
                    || matches(level) && level.getBlockState(bed.head()).getValue(BedBlock.OCCUPIED)
                        && (level.getGameTime() % 20 != 0 || !reserved(level)))) return false;
            return wake(level, actor);
        }
        boolean released = release(level, actor);
        int next = target(day);
        var point = bed.way().get(next);
        if (actor.distanceToSqr(point) < .01 && point.subtract(actor.position()).horizontalDistanceSqr() < .0001) {
            if (!day && next == edge) {
                if (retryBed > 0) { retryBed--; return released; }
                return lieDown(level, actor) || released;
            }
            waitHere(actor);
            arrived(day, actor.position());
            return true;
        }
        if (!walk(level, actor, point)) return released;
        if (bed.along(edge, actor.position())) saved = actor.position();
        return true;
    }

    // The half-metre look-ahead of an outdoor walker can see two steps
    // ahead. Probe only the next actual footfall and use normal collision
    // and step-up. People, shut doors and missing floors stop the walk.
    private static boolean walk(ServerLevel level, Wayfarer actor, Vec3 point) {
        Vec3 here = actor.position();
        Vec3 delta = point.subtract(here).multiply(1, 0, 1);
        double length = delta.horizontalDistance();
        if (length < .0001 || !actor.onGround()) return false;
        float yaw = (float) toDegrees(atan2(-delta.x, delta.z));
        HouseholdLife.Shift.face(actor, yaw, 23);
        if (abs(Mth.wrapDegrees(yaw - actor.getYRot())) > 20) { waitHere(actor); return false; }
        var step = delta.scale(min(1, .105 / length));
        var aim = here.add(step);
        if (!level.isPositionEntityTicking(BlockPos.containing(aim)) || !RoadFooting.loaded(level, here, aim, 2)) {
            waitHere(actor); return false;
        }
        var under = StreetLifeGround.footing(level, aim.x, here.y, aim.z);
        if (under == null || abs(under.y - here.y) > .601
                || occupied(level, actor, actor.getType().getDimensions().makeBoundingBox(under).inflate(.07, 0, .07))) {
            waitHere(actor); return false;
        }
        actor.setActivity(WALK);
        if (actor.getMainHandItem().is(Items.STICK)) actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        actor.setDeltaMovement(Vec3.ZERO);
        actor.move(MoverType.SELF, new Vec3(step.x, -.035, step.z));
        if (actor.getY() > under.y + .001)
            actor.move(MoverType.SELF, new Vec3(0, max(-.601, under.y - actor.getY() - .01), 0));
        return true;
    }
}
