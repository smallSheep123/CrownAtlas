package cn.crownatlas;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.registries.ForgeRegistries;

/** Independent of the optional public charter. Never grant a build permission
 * elsewhere, force a block write, or refund an item already restored by Forge. */
final class HouseInterior {
    private HouseInterior() {}

    // Another Furniture 3.0.4 is optional. Never resolve or register its blocks on startup.
    private static final ResourceLocation OAK_CHAIR = ResourceLocation.tryParse("another_furniture:oak_chair");
    private static final ResourceLocation SEAT = ResourceLocation.tryParse("another_furniture:seat");

    static void register() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(HouseInterior::breakBlock);
        bus.addListener(HouseInterior::place);
        bus.addListener(HouseInterior::use);
        bus.addListener(HouseInterior::bucket);
        bus.addListener(HouseInterior::piston);
        bus.addListener(HouseInterior::blast);
    }

    // This dwelling contains ordinary furniture, not infrastructure. Its three
    // fixed inventories cannot be extended by a second chest or fed by hoppers.
    private static boolean furnishing(BlockState state) {
        return state.is(BlockTags.WOOL_CARPETS) || state.is(BlockTags.WOOL) || state.is(BlockTags.PLANKS)
                || state.is(BlockTags.LOGS) || state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.BEDS)
                || state.is(BlockTags.SLABS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.WOODEN_FENCES)
                || state.is(Blocks.GLASS) || state.is(Blocks.GLASS_PANE) || state.is(Blocks.BOOKSHELF)
                || state.is(Blocks.LANTERN) || state.is(Blocks.SOUL_LANTERN) || state.is(Blocks.TORCH)
                || state.is(Blocks.WALL_TORCH) || state.is(Blocks.SOUL_TORCH) || state.is(Blocks.SOUL_WALL_TORCH)
                || state.is(Blocks.STONE) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.BRICKS)
                || state.is(Blocks.STONE_BRICKS) || state.is(Blocks.CRAFTING_TABLE);
    }

    static boolean chair(ResourceLocation id, boolean blockEntity) {
        return OAK_CHAIR.equals(id) && !blockEntity;
    }

    private static boolean chair(BlockState state) {
        return chair(ForgeRegistries.BLOCKS.getKey(state.getBlock()), state.hasBlockEntity());
    }

    // Tucking projects into the next cell. A service bell can ignite TNT below a seat.
    // Reject these arrangements on placement and use, but still let the owner remove them.
    private static boolean standAlone(ServerLevel level, BlockPos at, BlockState state) {
        return state.getFluidState().isEmpty() && !level.getBlockState(at.below()).is(Blocks.TNT)
                && state.getBlock().getStateDefinition().getProperty("tucked") instanceof BooleanProperty tucked
                && !state.getValue(tucked);
    }

    private static boolean canSit(ServerLevel level, ServerPlayer p, BlockPos at, BlockState state) {
        if (p.isPassenger() || p.isCrouching() || p.isSecondaryUseActive() || !p.getMainHandItem().isEmpty()
                || !p.getOffhandItem().isEmpty() || !editable(level, p, List.of(at))
                || !standAlone(level, at, state)) return false;
        // Native use can seat a leashed mob or eject an occupant instead of sitting down.
        return level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(10),
                mob -> mob.getLeashHolder() == p).isEmpty()
                && level.getEntities(p, new AABB(at).inflate(.01),
                entity -> SEAT.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()))).isEmpty();
    }

    static boolean permitted(Collection<BlockPos> writes, Predicate<Collection<HouseDeed.Cell>> owns) {
        var cells = new ArrayList<HouseDeed.Cell>(writes.size());
        for (var pos : writes) {
            if (!HouseSite.contains(pos) || LandCharter.protectedAt(pos)) return false;
            cells.add(HouseSite.cell(pos));
        }
        return !cells.isEmpty() && owns.test(cells);
    }

    private static boolean editable(ServerLevel level, Entity source, List<BlockPos> writes) {
        return source instanceof ServerPlayer p && p.serverLevel() == level && p.isAlive() && !p.isSpectator()
                && permitted(writes, cells -> VoyageBook.get(level).allowsHouse(p.getUUID(), cells));
    }

    // A house-shaped area is not a deed. Old saves must retain vanilla
    // access even if the room is ineligible or its books cannot be read.
    // An offer, including an unanswered one, confers no ownership.
    static boolean claimed(VoyageBook book) {
        return !book.locked() && book.house.sold();
    }

    private static void deny(Event event, Entity source, boolean storage) {
        event.setCanceled(true);
        if (source instanceof ServerPlayer p) {
            if (!(event instanceof BlockEvent.BreakEvent)) p.inventoryMenu.sendAllDataToRemote();
            p.displayClientMessage(Component.translatable("journey.crownatlas.house."
                    + (storage ? "private" : "protected")), true);
        }
    }

    /** The upper door leaf depends on the lower one, which depends on its floor.
     * Beds only depend on the other half already included by breakBlock. */
    private static Direction support(BlockState state) {
        if (state.getBlock() instanceof WallTorchBlock)
            return state.getValue(WallTorchBlock.FACING).getOpposite();
        if (state.getBlock() instanceof LanternBlock)
            return state.getValue(LanternBlock.HANGING) ? Direction.UP : Direction.DOWN;
        return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof CarpetBlock
                || state.is(Blocks.TORCH) || state.is(Blocks.SOUL_TORCH) ? Direction.DOWN : null;
    }

    // A neighbour update removes attached fixtures without a second BreakEvent.
    // Each surveyed cell enters the list at most once. Never load another chunk.
    static List<BlockPos> removal(List<BlockPos> direct, Predicate<BlockPos> loaded,
                                  Function<BlockPos, Direction> support) {
        var writes = new ArrayList<>(direct);
        for (int i = 0; i < writes.size(); i++) {
            var at = writes.get(i);
            if (!HouseSite.plan().editable(HouseSite.cell(at))) return List.of();
            for (var dir : Direction.values()) {
                var next = at.relative(dir);
                if (writes.contains(next)) continue;
                if (!loaded.test(next)) return List.of();
                if (support.apply(next) == dir.getOpposite()) writes.add(next);
            }
        }
        return writes;
    }

    private static void breakBlock(BlockEvent.BreakEvent event) {
        var at = event.getPos();
        if (!(event.getLevel() instanceof ServerLevel level) || !HouseSite.active(level)) return;
        var state = event.getState();
        BlockPos other = null;
        if (state.getBlock() instanceof DoorBlock) {
            other = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? at.above() : at.below();
        } else if (state.getBlock() instanceof BedBlock) {
            var face = state.getValue(BedBlock.FACING);
            other = at.relative(state.getValue(BedBlock.PART) == BedPart.FOOT ? face : face.getOpposite());
        }
        if (!HouseSite.contains(at) && (other == null || !HouseSite.contains(other))) return;
        if (!claimed(VoyageBook.get(level))) return;
        var direct = other == null ? List.of(at) : List.of(at, other);
        if (!(furnishing(state) || chair(state)) || !editable(level, event.getPlayer(), removal(direct,
                pos -> level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4),
                pos -> support(level.getBlockState(pos))))) deny(event, event.getPlayer(), false);
    }

    private static void place(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !HouseSite.active(level)) return;
        // An outside first block does not exempt the second half of a bed.
        var snapshots = event instanceof BlockEvent.EntityMultiPlaceEvent multi
                ? multi.getReplacedBlockSnapshots() : List.of(event.getBlockSnapshot());
        var writes = snapshots.stream().map(BlockSnapshot::getPos).toList();
        if (writes.stream().noneMatch(HouseSite::contains) || !claimed(VoyageBook.get(level))) return;
        if (!editable(level, event.getEntity(), writes)
                || snapshots.stream().anyMatch(s -> {
                    var state = s.getCurrentBlock();
                    return chair(state) ? writes.size() != 1 || !standAlone(level, s.getPos(), state) : !furnishing(state);
                }))
            deny(event, event.getEntity(), false);
    }

    private static void use(PlayerInteractEvent.RightClickBlock event) {
        var at = event.getPos();
        if (!HouseSite.contains(at) || HouseSite.sign().equals(at) || !(event.getEntity() instanceof ServerPlayer p)
                || !(event.getLevel() instanceof ServerLevel level) || !HouseSite.active(level)) return;
        if (!claimed(VoyageBook.get(level))) return;
        // Entering and inspecting the property never changes the deed.
        boolean entrance = at.equals(HouseSite.door()) || at.equals(HouseSite.door().above());
        boolean storage = HouseSite.storage(at);
        var state = level.getBlockState(at);
        boolean seat = chair(state);
        if (seat && event.getItemStack().getItem() instanceof BlockItem) {
            event.setUseBlock(Event.Result.DENY); // place() still checks the actual destination.
            return;
        }
        // A potted plant is removed by Block.use, without a placement or
        // break event. Preserve the original furniture outside the two bays.
        if (state.getBlock() instanceof FlowerPotBlock && !editable(level, p, List.of(at))
                || seat && (event.getHand() != InteractionHand.MAIN_HAND || !canSit(level, p, at, state))) {
            event.setCancellationResult(InteractionResult.FAIL);
            deny(event, p, false);
            p.connection.send(new ClientboundBlockUpdatePacket(level, at));
            return;
        }
        if (!entrance && !storage && event.getItemStack().getItem() instanceof BlockItem) {
            // The clicked surface may be inside while the placement is outside.
            // Suppress use of a fixture, then inspect the actual write set in place().
            if (!VoyageBook.get(level).ownsHouse(p.getUUID())) event.setUseBlock(Event.Result.DENY);
            return;
        }
        if (storage ? !HouseStorage.canOpen(p, at) : !entrance && !VoyageBook.get(level).ownsHouse(p.getUUID())) {
            event.setCancellationResult(InteractionResult.FAIL);
            deny(event, p, storage);
            return;
        }
        // Ordinary block use (door, chest, bed, workbench) is still vanilla.
        // Block items are checked against every actual placement snapshot.
        if (!(event.getItemStack().getItem() instanceof BlockItem)) event.setUseItem(Event.Result.DENY);
    }

    private static void bucket(FillBucketEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !HouseSite.active(level)
                || !(event.getTarget() instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !(event.getEmptyBucket().getItem() instanceof BucketItem item)) return;
        var at = hit.getBlockPos();
        if (!HouseSite.contains(at) && !HouseSite.contains(at.relative(hit.getDirection()))) return;
        if (!level.getChunkSource().hasChunk(at.getX() >> 4, at.getZ() >> 4)) return;
        var state = level.getBlockState(at);
        var fluid = item.getFluid();
        boolean accepts = fluid != Fluids.EMPTY && state.getBlock() instanceof LiquidBlockContainer c
                && c.canPlaceLiquid(level, at, state, fluid);
        var target = LandCharter.bucketTarget(hit, fluid == Fluids.EMPTY, accepts);
        if (!HouseSite.contains(target) || !claimed(VoyageBook.get(level))) return;
        deny(event, event.getEntity(), false);
        if (event.getEntity() instanceof ServerPlayer p
                && level.getChunkSource().hasChunk(target.getX() >> 4, target.getZ() >> 4))
            p.connection.send(new ClientboundBlockUpdatePacket(level, target));
    }

    private static void piston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !HouseSite.active(level)) return;
        var at = event.getPos();
        var lo = HouseSite.plan().min();
        var hi = HouseSite.plan().max();
        // A piston can push twelve blocks and extend its head one block.
        if (at.getX() < lo.x() - 13 || at.getX() > hi.x() + 13 || at.getY() < lo.y() - 13
                || at.getY() > hi.y() + 13 || at.getZ() < lo.z() - 13 || at.getZ() > hi.z() + 13) return;
        if (!claimed(VoyageBook.get(level))) return;
        if (HouseSite.contains(at) || HouseSite.contains(event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        var resolver = event.getStructureHelper();
        if (resolver == null || !resolver.resolve()) return;
        var motion = event.getPistonMoveType().isExtend ? event.getDirection() : event.getDirection().getOpposite();
        if (resolver.getToDestroy().stream().anyMatch(HouseSite::contains)
                || resolver.getToPush().stream().anyMatch(pos -> HouseSite.contains(pos)
                || HouseSite.contains(pos.relative(motion)))) event.setCanceled(true);
    }

    private static void blast(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && HouseSite.active(level)
                && event.getAffectedBlocks().stream().anyMatch(HouseSite::contains)
                && claimed(VoyageBook.get(level)))
            event.getAffectedBlocks().removeIf(HouseSite::contains);
    }
}
