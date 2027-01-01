package cn.crownatlas;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** On-demand K note. A former, uninvited or unknown traveller is never
 * located. It reports a stored footprint, never a moving map marker. */
final class CompanionBearing {
    private CompanionBearing() {}
    private static final String[] DIR = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};

    static String octant(double dx, double dz) {
        return DIR[(int) Math.round(Math.atan2(dx, -dz) * 4 / Math.PI) & 7];
    }

    static Component read(ServerPlayer player) {
        var world = player.serverLevel();
        if (world.dimension() != Level.OVERWORLD || !RoadCamp.single(world)
                || player.isCreative() || player.isSpectator() || !player.isAlive()) return null;
        var companion = Companion.get(world);
        var last = companion.lastFootprint(player.getUUID());
        var normal = note(player.position(), last, player.isPassenger());
        if (normal == null || player.isPassenger()) return normal;
        var direction = companion.trailNote(player);
        return direction == null ? normal : direction.copy().append("\n").append(normal);
    }

    static Component note(Vec3 viewer, Vec3 last, boolean riding) {
        if (last == null || !RoadFooting.finite(viewer) || !RoadFooting.finite(last)) return null;
        double dx = last.x - viewer.x, dz = last.z - viewer.z;
        long distance = Math.round(last.distanceTo(viewer));
        if (riding) return CompanionWire.msg("station", distance);
        if (Math.abs(viewer.y - last.y) > 1.01 && dx * dx + dz * dz <= 4)
            return CompanionWire.msg("level");
        if (viewer.distanceToSqr(last) <= 25) return CompanionWire.msg("near", distance);
        return CompanionWire.msg("far", CompanionWire.msg(octant(dx, dz)), distance);
    }
}
