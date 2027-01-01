package cn.crownatlas;

import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A stationary civilian can call out a visible closing step. No targeting,
 * combat bonus, map marker, stored sighting or promise of a hit. */
final class CompanionWatch {
    private CompanionWatch() {}

    // The same local radius as CompanionWire's danger check, in blocks.
    private static final double RANGE_SQ = 12 * 12;

    static boolean starting(RoadMelee attack, long tick) {
        return attack.pressing() && attack.windupTicks() > 0 && attack.untilHit(tick) == attack.windupTicks();
    }

    static String direction(Vec3 player, Vec3 witness, Vec3 attacker, BooleanSupplier visible) {
        if (player == null || witness == null || attacker == null || !RoadFooting.finite(player)
                || !RoadFooting.finite(witness) || !RoadFooting.finite(attacker)
                || witness.distanceToSqr(player) > RANGE_SQ || witness.distanceToSqr(attacker) > RANGE_SQ
                || player.distanceToSqr(attacker) > RANGE_SQ) return null;
        double dx = attacker.x - player.x, dz = attacker.z - player.z;
        if ((dx == 0 && dz == 0) || !visible.getAsBoolean()) return null;
        return CompanionBearing.octant(dx, dz);
    }

    // RoadFighter.order has already admitted one order for this body and tick,
    // identified the actual target and updated the displayed wind-up.
    static void warn(ServerLevel level, ServerPlayer player, RoadFighter foe) {
        if (level.dimension() != Level.OVERWORLD || !RoadCamp.single(level)
                || player.serverLevel() != level || !player.isAlive() || player.hasDisconnected()
                || player.isCreative() || player.isSpectator() || player.isPassenger() || player.isSleeping()
                || level.getEntity(player.getUUID()) != player || !foe.pressing() || !foe.onWatch()
                || !foe.visibleEnemy() || foe.level() != level || !RoadCompany.hostile(foe, player)) return;
        var data = Companion.get(level);
        if (!data.onWatch(player.getUUID())) return;
        if (!(level.getEntity(Wayfarer.stableId(level, Companion.ID)) instanceof Wayfarer witness)
                || !data.present(witness) || witness.busy() || witness.isPassenger() || !witness.onGround()
                || witness.isInWaterOrBubble() || witness.isInWall()
                || !level.isPositionEntityTicking(witness.blockPosition())) return;
        var bearing = direction(player.position(), witness.position(), foe.position(),
                () -> witness.hasLineOfSight(foe) && witness.hasLineOfSight(player)
                        && player.hasLineOfSight(witness) && player.hasLineOfSight(foe));
        if (bearing != null)
            player.displayClientMessage(CompanionWire.msg("warning", CompanionWire.msg(bearing)), true);
    }
}
