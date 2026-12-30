package cn.crownatlas;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import static cn.crownatlas.HouseDeed.*;

/** The single-storey, east-facing HOME at (-20,47) in Greenfield.
 * Keep these world coordinates fixed across saves and available to the preview
 * without starting the generator. A changed lot must not inherit this deed. */
final class HouseSite {
    private HouseSite() {}
    private static final BlockPos DOOR = new BlockPos(-13, 83, 47);
    private static final BlockPos SIGN = DOOR.above().north();
    static final BlockPos CHEST = new BlockPos(-20, 83, 42);
    static final BlockPos BARREL = new BlockPos(-15, 83, 52);
    static final BlockPos STOVE = new BlockPos(-18, 83, 52);
    private static final Plan PLAN = survey();

    static Plan plan() { return PLAN; }
    static BlockPos sign() { return SIGN; }
    static BlockPos door() { return DOOR; }
    static boolean storage(BlockPos at) {
        return CHEST.equals(at) || BARREL.equals(at) || STOVE.equals(at);
    }
    static Cell cell(BlockPos pos) { return new Cell(pos.getX(), pos.getY(), pos.getZ()); }
    static boolean contains(BlockPos pos) { return PLAN.contains(cell(pos)); }

    private static Plan survey() {
        // Two furnishing bays. Preserve the whole central aisle, beds, tables,
        // lamp, work surfaces and access lanes beside the three inventories.
        var rooms = new HashSet<Cell>();
        var keep = new HashSet<>(Set.of(cell(SIGN), cell(DOOR), cell(DOOR.above()),
                cell(CHEST), cell(BARREL), cell(STOVE)));
        for (int x = -18; x <= -15; x++) for (int y = 83; y <= 85; y++) {
            for (int z = 44; z <= 50; z++) {
                var c = new Cell(x, y, z);
                if (z == 47) keep.add(c);
                else rooms.add(c);
            }
        }
        return new Plan(new Key("minecraft:overworld", "green/home/southwest"),
                new Cell(-27, 82, 41), new Cell(-13, 87, 53), rooms, keep);
    }

    static boolean active(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD && level.getChunkSource().getGenerator() instanceof MapGenerator;
    }

    static boolean shell(Predicate<BlockPos> intact) {
        var lo = PLAN.min();
        var hi = PLAN.max();
        for (var pos : BlockPos.betweenClosed(lo.x(), lo.y(), lo.z(), hi.x(), hi.y(), hi.z())) {
            if ((pos.getX() == lo.x() || pos.getX() == hi.x() || pos.getY() == lo.y() || pos.getY() == hi.y()
                    || pos.getZ() == lo.z() || pos.getZ() == hi.z()) && !intact.test(pos)) return false;
        }
        return true;
    }

    private static boolean solid(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.isAir() || !state.getFluidState().isEmpty()) return false;
        // An intact window or door has a partial collision shape. A carpet,
        // liquid or torch cannot stand in for a missing floor or roof beam.
        if (pos.getY() == PLAN.min().y() || pos.getY() == PLAN.max().y())
            return state.isCollisionShapeFullBlock(level, pos);
        return state.is(Blocks.GLASS_PANE) || state.is(Blocks.SPRUCE_DOOR)
                || state.isCollisionShapeFullBlock(level, pos);
    }

    /** Purchase preflight only. Never load missing chunks, repair the shell or
     * replace a container. Open and closed leaves belong to the same doorway. */
    static boolean present(ServerLevel level) {
        if (!active(level) || !level.isPositionEntityTicking(SIGN)) return false;
        var lo = PLAN.min();
        var hi = PLAN.max();
        for (int x = lo.x() >> 4; x <= hi.x() >> 4; x++)
            for (int z = lo.z() >> 4; z <= hi.z() >> 4; z++)
                if (!level.getChunkSource().hasChunk(x, z)) return false;
        for (var half : DoubleBlockHalf.values()) {
            var state = level.getBlockState(half == DoubleBlockHalf.LOWER ? DOOR : DOOR.above());
            if (!state.is(Blocks.SPRUCE_DOOR) || state.getValue(DoorBlock.HALF) != half
                    || state.getValue(DoorBlock.FACING) != Direction.EAST) return false;
        }
        return level.getBlockState(SIGN).is(Blocks.STRIPPED_SPRUCE_LOG)
                && level.getBlockState(new BlockPos(-21, 82, 47)).is(Blocks.SPRUCE_PLANKS)
                && level.getBlockState(new BlockPos(-20, 87, 47)).is(Blocks.STRIPPED_SPRUCE_LOG)
                && HouseStorage.intact(level, CHEST) && HouseStorage.intact(level, BARREL)
                && HouseStorage.intact(level, STOVE) && shell(pos -> solid(level, pos));
    }
}
