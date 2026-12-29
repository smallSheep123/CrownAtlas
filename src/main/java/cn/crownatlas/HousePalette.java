package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static net.minecraft.world.level.block.Blocks.*;

/** Structural materials. The two tile sets share a pitch, so weathered
 * roofs can sit alongside new ones without changing the town silhouette. */
enum HousePalette {
    RED(STRIPPED_SPRUCE_LOG,SPRUCE_PLANKS,SPRUCE_STAIRS,SPRUCE_SLAB,SPRUCE_DOOR,
            BRICKS,CALCITE,WHITE_TERRACOTTA,GLASS_PANE,Cover.BRICK,Cover.CLAY),
    RIVER(DARK_OAK_LOG,DARK_OAK_PLANKS,DARK_OAK_STAIRS,DARK_OAK_SLAB,DARK_OAK_DOOR,
            STRIPPED_SPRUCE_WOOD,SPRUCE_PLANKS,STRIPPED_OAK_WOOD,LIGHT_BLUE_STAINED_GLASS_PANE,Cover.SPRUCE,Cover.SLATE),
    FIR(STRIPPED_BIRCH_LOG,BIRCH_PLANKS,BIRCH_STAIRS,BIRCH_SLAB,BIRCH_DOOR,
            WAXED_WEATHERED_CUT_COPPER,CALCITE,SMOOTH_QUARTZ,CYAN_STAINED_GLASS_PANE,Cover.VERDIGRIS,Cover.COPPER),
    IRON(STRIPPED_DARK_OAK_LOG,DARK_OAK_PLANKS,DARK_OAK_STAIRS,DARK_OAK_SLAB,SPRUCE_DOOR,
            POLISHED_DEEPSLATE,BRICKS,GRANITE,GRAY_STAINED_GLASS_PANE,Cover.SLATE,Cover.BLACK),
    FROST(SPRUCE_LOG,SPRUCE_PLANKS,SPRUCE_STAIRS,SPRUCE_SLAB,SPRUCE_DOOR,
            DARK_OAK_WOOD,STRIPPED_SPRUCE_WOOD,SPRUCE_PLANKS,GLASS_PANE,Cover.DARK,Cover.SPRUCE),
    BAY(STRIPPED_BIRCH_LOG,BIRCH_PLANKS,BIRCH_STAIRS,BIRCH_SLAB,WARPED_DOOR,
            WARPED_PLANKS,CALCITE,WHITE_TERRACOTTA,LIGHT_BLUE_STAINED_GLASS_PANE,Cover.CLAY,Cover.BRICK),
    SAND(STRIPPED_JUNGLE_LOG,JUNGLE_PLANKS,JUNGLE_STAIRS,JUNGLE_SLAB,JUNGLE_DOOR,
            CUT_RED_SANDSTONE,SMOOTH_SANDSTONE,CUT_SANDSTONE,ORANGE_STAINED_GLASS_PANE,Cover.SAND,Cover.SAND),
    MAPLE(MANGROVE_LOG,MANGROVE_PLANKS,MANGROVE_STAIRS,MANGROVE_SLAB,MANGROVE_DOOR,
            STRIPPED_MANGROVE_WOOD,SMOOTH_SANDSTONE,PACKED_MUD,YELLOW_STAINED_GLASS_PANE,Cover.DARK,Cover.CLAY),
    GRAIN(DARK_OAK_LOG,OAK_PLANKS,OAK_STAIRS,OAK_SLAB,OAK_DOOR,
            DARK_OAK_PLANKS,LIGHT_GRAY_TERRACOTTA,WHITE_TERRACOTTA,GLASS_PANE,Cover.STRAW,Cover.STRAW);

    final Block log,planks,stairs,slab,door,trim,wall,alternate,glass;
    final Cover main,secondary;
    HousePalette(Block log,Block planks,Block stairs,Block slab,Block door,Block trim,
                 Block wall,Block alternate,Block glass,Cover main,Cover secondary){
        this.log=log;this.planks=planks;this.stairs=stairs;this.slab=slab;this.door=door;
        this.trim=trim;this.wall=wall;this.alternate=alternate;this.glass=glass;
        this.main=main;this.secondary=secondary;
    }
    static HousePalette of(Tradition t){
        return switch(t){
            case RED -> RED; case RIVER -> RIVER; case FIR -> FIR;
            case IRON -> IRON; case FROST -> FROST; case BAY -> BAY;
            case SAND -> SAND; case MAPLE -> MAPLE; case GRAIN -> GRAIN;
        };
    }
    Cover cover(int age){return age==0?secondary:main;}
    record Cover(Block full,Block stairs,Block slab){
        static final Cover BRICK=new Cover(BRICKS,BRICK_STAIRS,BRICK_SLAB);
        static final Cover CLAY=new Cover(ORANGE_TERRACOTTA,SMOOTH_RED_SANDSTONE_STAIRS,SMOOTH_RED_SANDSTONE_SLAB);
        static final Cover SPRUCE=new Cover(SPRUCE_PLANKS,SPRUCE_STAIRS,SPRUCE_SLAB);
        static final Cover DARK=new Cover(DARK_OAK_PLANKS,DARK_OAK_STAIRS,DARK_OAK_SLAB);
        static final Cover BLACK=new Cover(POLISHED_BLACKSTONE_BRICKS,POLISHED_BLACKSTONE_BRICK_STAIRS,POLISHED_BLACKSTONE_BRICK_SLAB);
        static final Cover SLATE=new Cover(DEEPSLATE_TILES,DEEPSLATE_TILE_STAIRS,DEEPSLATE_TILE_SLAB);
        static final Cover VERDIGRIS=new Cover(WAXED_OXIDIZED_CUT_COPPER,WAXED_OXIDIZED_CUT_COPPER_STAIRS,WAXED_OXIDIZED_CUT_COPPER_SLAB);
        static final Cover COPPER=new Cover(WAXED_WEATHERED_CUT_COPPER,WAXED_WEATHERED_CUT_COPPER_STAIRS,WAXED_WEATHERED_CUT_COPPER_SLAB);
        static final Cover SAND=new Cover(SANDSTONE,SMOOTH_SANDSTONE_STAIRS,SMOOTH_SANDSTONE_SLAB);
        static final Cover STRAW=new Cover(HAY_BLOCK,BAMBOO_MOSAIC_STAIRS,BAMBOO_MOSAIC_SLAB);
    }
}
