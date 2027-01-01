package cn.crownatlas;

import java.util.function.BiPredicate;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/**
 * Read-only sale survey for the original Greenfield lot. The frame, filled
 * spaces AND empty cells matter: selling over a different floor, a new
 * cupboard or a changed carpet would put the player's work under the deed.
 * Never use this survey to build, restore or replace blocks.
 */
final class HouseSurvey {
    private HouseSurvey() {}

    // Rows run north to south, west to east, from (-27,82,41). Block types
    // from the original single-storey HOME, including the mixed foundations.
    // Open doors, burning furnaces, occupied beds and contents are transient.
    private static final String[] PLAN = {
        // Floor
        "ABBABBCBBBBBBCB" +
        "BDDDDDDDDDDDDDB".repeat(4) +
        "CDDDDDDDDDDDDDC" +
        "BDDDDDDDDDDDDDB" +
        "CDDDDDDDDDDDDDC" +
        "ADDDDDDDDDDDDDC" +
        "BDDDDDDDDDDDDDB" +
        "EDDDDDDDDDDDDDB" +
        "BDDDDDDDDDDDDDB" +
        "ECCFBBBBBBBABBB",
        // Ground-floor furniture
        "GBBBBGAGAGBBBBG" +
        "BD.....H...IIIB" +
        "AJJ...........C" +
        "BDDG..........B" +
        "GD............G" +
        "BKK....LMMMML.G" +
        "GDDG...MMMMMM.N" +
        "BD.....LMMMML.G" +
        "GJJ...........G" +
        "BDDG..........B" +
        "BD....OOO.....B" +
        "CPP..QRSRTDUV.C" +
        "GBABCGEGBGBBBBB",
        "GWWXXGWGWGXXWWG" +
        "WY.........IIIW" +
        "X.............X" +
        "WDDG..........W" +
        "GY............G" +
        "W.............G" +
        "GDDG..........N" +
        "WY............G" +
        "G.............G" +
        "WDDG..........W" +
        "XZ............X" +
        "W.....LfL.a...W" +
        "GWWXXGWGWGXXWWW",
        "GWWXXGWGWGXXWWG" +
        "W.............W" +
        "X.............X" +
        "WDDG..........W" +
        "G.............d" +
        "W.............G" +
        "GDDG....b.....d" +
        "W.............G" +
        "G.............d" +
        "WDDG..........W" +
        "X.............X" +
        "W.............W" +
        "GWWXXGWGWGXXWWW",
        "GWWWWGWGWGWWWWG" +
        "W.............W".repeat(2) +
        "W..G..........W" +
        "G.............G" +
        "W.............W" +
        "G..G....c.....X" +
        "W.............W" +
        "G.............G" +
        "W..G..........W" +
        "W.............W".repeat(2) +
        "GWWWWGWGWGWWWWW",
        // Ceiling
        "eeeeeeeeeeeeeee" +
        "dDDdDDDdDDDdDDd".repeat(11) +
        "eeeeeeeeeeeeeed"
    };

    private static Block material(char symbol) {
        return switch (symbol) {
            case '.' -> Blocks.AIR;
            case 'A' -> Blocks.STONE_BRICKS;
            case 'B' -> Blocks.COBBLESTONE;
            case 'C' -> Blocks.ANDESITE;
            case 'D' -> Blocks.SPRUCE_PLANKS;
            case 'E' -> Blocks.CRACKED_STONE_BRICKS;
            case 'F' -> Blocks.MOSSY_COBBLESTONE;
            case 'G', 'd', 'e' -> Blocks.STRIPPED_SPRUCE_LOG;
            case 'H' -> Blocks.CHEST;
            case 'I' -> Blocks.BOOKSHELF;
            case 'J' -> Blocks.CYAN_BED;
            case 'K' -> Blocks.WHITE_BED;
            case 'L' -> Blocks.WHITE_CARPET;
            case 'M' -> Blocks.BROWN_CARPET;
            case 'N' -> Blocks.SPRUCE_DOOR;
            case 'O' -> Blocks.SPRUCE_STAIRS;
            case 'P' -> Blocks.BROWN_BED;
            case 'Q' -> Blocks.CRAFTING_TABLE;
            case 'R' -> Blocks.STRIPPED_OAK_LOG;
            case 'S' -> Blocks.OAK_SLAB;
            case 'T' -> Blocks.FURNACE;
            case 'U' -> Blocks.WATER_CAULDRON;
            case 'V' -> Blocks.BARREL;
            case 'W' -> Blocks.CALCITE;
            case 'X' -> Blocks.GLASS_PANE;
            case 'Y' -> Blocks.POTTED_FERN;
            case 'Z', 'f' -> Blocks.CANDLE;
            case 'a' -> Blocks.POTTED_BLUE_ORCHID;
            case 'b' -> Blocks.LANTERN;
            case 'c' -> Blocks.CHAIN;
            default -> throw new IllegalStateException("Unmapped survey cell " + symbol);
        };
    }

    static boolean matches(BiPredicate<BlockPos, Character> intact) {
        var start = HouseSite.plan().min();
        var end = HouseSite.plan().max();
        int width = end.x() - start.x() + 1, depth = end.z() - start.z() + 1;
        if (PLAN.length != end.y() - start.y() + 1) return false;
        var pos = new BlockPos.MutableBlockPos();
        for (int y = 0; y < PLAN.length; y++) {
            String layer = PLAN[y];
            if (layer.length() != width * depth) return false;
            for (int i = 0; i < layer.length(); i++) {
                pos.set(start.x() + i % width, start.y() + y, start.z() + i / width);
                if (!intact.test(pos, layer.charAt(i))) return false;
            }
        }
        return true;
    }

    // Compare persistent construction choices only. Do not peek into or
    // initialise container inventories, or treat an open door as a remodel.
    private static boolean original(BlockPos pos, char expected, BlockState state) {
        if (!state.getFluidState().isEmpty() || !state.is(material(expected))) return false;
        return switch (expected) {
            case 'G', 'R', 'c' -> state.getValue(AXIS) == Direction.Axis.Y;
            case 'd' -> state.getValue(AXIS) == Direction.Axis.Z;
            case 'e' -> state.getValue(AXIS) == Direction.Axis.X;
            case 'H' -> state.getValue(HORIZONTAL_FACING) == Direction.EAST;
            case 'J', 'K', 'P' -> state.getValue(HORIZONTAL_FACING) == Direction.WEST
                    && state.getValue(BED_PART) == (pos.getX() == -26 ? BedPart.HEAD : BedPart.FOOT);
            case 'N' -> state.getValue(DOOR_HINGE) == DoorHingeSide.LEFT;
            case 'O' -> state.getValue(HORIZONTAL_FACING) == Direction.NORTH
                    && state.getValue(HALF) == Half.BOTTOM && state.getValue(STAIRS_SHAPE) == StairsShape.STRAIGHT;
            case 'S' -> state.getValue(SLAB_TYPE) == SlabType.TOP;
            case 'T' -> state.getValue(HORIZONTAL_FACING) == Direction.NORTH;
            case 'V' -> state.getValue(FACING) == Direction.EAST;
            case 'Z', 'f' -> state.getValue(CANDLES) == (expected == 'Z' ? 1 : 2);
            case 'b' -> state.getValue(HANGING);
            default -> true;
        };
    }

    // HouseSite.present has already verified loading and the working door,
    // chest, barrel and stove. Never run a sale survey after purchase.
    static boolean original(ServerLevel level) {
        return original(level::getBlockState);
    }

    static boolean original(Function<BlockPos, BlockState> read) {
        return matches((pos, expected) -> original(pos, expected, read.apply(pos)));
    }
}
