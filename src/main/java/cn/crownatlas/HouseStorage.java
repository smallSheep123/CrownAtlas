package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The original block entities remain the only inventories, including items
 * left by an earlier version. Ownership never allocates, copies or clears slots. */
final class HouseStorage {
    private HouseStorage() {}

    static boolean intact(ServerLevel level, BlockPos pos) {
        if (!HouseSite.storage(pos) || !level.isPositionEntityTicking(pos)
                || !level.getBlockState(pos.below()).is(Blocks.SPRUCE_PLANKS)) return false;
        var state = level.getBlockState(pos);
        if (HouseSite.CHEST.equals(pos))
            return state.is(Blocks.CHEST) && state.getValue(ChestBlock.TYPE) == ChestType.SINGLE
                    && level.getBlockState(pos.above()).isAir()
                    && level.getBlockEntity(pos) instanceof ChestBlockEntity;
        if (HouseSite.BARREL.equals(pos))
            return state.is(Blocks.BARREL) && level.getBlockEntity(pos) instanceof BarrelBlockEntity;
        return state.is(Blocks.FURNACE) && level.getBlockEntity(pos) instanceof FurnaceBlockEntity;
    }

    // Use the same five-block centre check as the doorpost offer. Native
    // block use still enforces reach, lock names and menu lifetime.
    static boolean allowed(boolean owner, boolean present, double distanceSquared) {
        return owner && present && distanceSquared >= 0 && distanceSquared <= 25;
    }

    static boolean canOpen(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        boolean owner = player.isAlive() && !player.isSpectator() && VoyageBook.get(level).ownsHouse(player.getUUID());
        Vec3 eye = player.getEyePosition(), centre = Vec3.atCenterOf(pos);
        if (!allowed(owner, intact(level, pos), eye.distanceToSqr(centre))
                || !RoadFooting.loaded(level, eye, centre, 0)) return false;
        var hit = level.clip(new ClipContext(eye, centre, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos);
    }
}
