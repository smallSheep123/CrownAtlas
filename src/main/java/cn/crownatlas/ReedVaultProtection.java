package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.PistonEvent;

/** Only the marked chamber, steps, quarry and three abbey trail details.
 * Old terrain retains its normal building rules without a local seal. */
final class ReedVaultProtection {
    private ReedVaultProtection() {}

    static void register() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(ReedVaultProtection::breaking);
        bus.addListener(ReedVaultProtection::placing);
        bus.addListener(ReedVaultProtection::bucket);
        bus.addListener(ReedVaultProtection::blast);
        bus.addListener(ReedVaultProtection::piston);
        bus.addListener(ReedVaultProtection::fluid);
    }

    private static boolean guarded(LevelAccessor level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return false;
        if (QuarryPit.contains(pos)) return Quarry.generated(server);
        var anchor = AbbeyTrail.part(pos);
        return anchor != null ? AbbeyTrail.generated(server, anchor)
                : ReedVault.protectedBlock(pos) && ReedChamber.generated(server);
    }

    private static void breaking(BlockEvent.BreakEvent event) {
        if (guarded(event.getLevel(), event.getPos())) event.setCanceled(true);
    }

    private static void placing(BlockEvent.EntityPlaceEvent event) {
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            if (multi.getReplacedBlockSnapshots().stream().noneMatch(s -> guarded(event.getLevel(), s.getPos())))
                return;
        } else if (!guarded(event.getLevel(), event.getPos())) return;
        event.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer player) player.inventoryMenu.sendAllDataToRemote();
    }

    private static void bucket(FillBucketEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(event.getEmptyBucket().getItem() instanceof BucketItem item)
                || !(event.getTarget() instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) return;
        var level = player.serverLevel();
        var pos = hit.getBlockPos();
        if (!level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return;
        var state = level.getBlockState(pos);
        var fluid = item.getFluid();
        boolean inside = state.getBlock() instanceof LiquidBlockContainer container
                && fluid != Fluids.EMPTY && container.canPlaceLiquid(level, pos, state, fluid);
        var target = LandCharter.bucketTarget(hit, fluid == Fluids.EMPTY, inside);
        if (!guarded(level, target)) return;
        event.setCanceled(true);
        player.inventoryMenu.sendAllDataToRemote();
        if (level.getChunkSource().hasChunk(target.getX() >> 4, target.getZ() >> 4))
            player.connection.send(new ClientboundBlockUpdatePacket(level, target));
    }

    private static void blast(ExplosionEvent.Detonate event) {
        event.getAffectedBlocks().removeIf(pos -> guarded(event.getLevel(), pos));
    }

    private static void fluid(BlockEvent.FluidPlaceBlockEvent event) {
        if (guarded(event.getLevel(), event.getPos())) event.setCanceled(true);
    }

    private static void piston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !ReedVault.SIGNATURE.closerThan(event.getPos(), 32)
                && !AbbeyTrail.nearPiston(event.getPos())
                && !QuarryPit.CART.closerThan(event.getPos(), 34)) return;
        if (guarded(level, event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        var moves = event.getStructureHelper();
        if (moves == null || !moves.resolve()) return;
        if (moves.getToDestroy().stream().anyMatch(p -> guarded(level, p))
                || moves.getToPush().stream().anyMatch(p -> guarded(level, p)
                || guarded(level, p.relative(moves.getPushDirection())))) event.setCanceled(true);
    }
}
