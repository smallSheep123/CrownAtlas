package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static net.minecraft.world.level.block.Blocks.*;

/** Cut stone, fieldstone, weathering, dressings, and carpentry for one
 * local building tradition. The cloth and thread form the heraldic colours. */
enum FortMasonry {
    RED(STONE_BRICKS,ANDESITE,CRACKED_STONE_BRICKS,CALCITE,CHISELED_STONE_BRICKS,
            DARK_OAK_LOG,SPRUCE_PLANKS,RED_NETHER_BRICKS,BRICK_STAIRS,RED_WOOL,YELLOW_TERRACOTTA),
    RIVER(STONE_BRICKS,TUFF,MOSSY_COBBLESTONE,POLISHED_ANDESITE,CHISELED_STONE_BRICKS,
            STRIPPED_DARK_OAK_LOG,DARK_OAK_PLANKS,DARK_PRISMARINE,DARK_PRISMARINE_STAIRS,CYAN_WOOL,WHITE_WOOL),
    FIR(STONE_BRICKS,ANDESITE,CRACKED_STONE_BRICKS,SMOOTH_QUARTZ,CHISELED_QUARTZ_BLOCK,
            SPRUCE_LOG,SPRUCE_PLANKS,WAXED_OXIDIZED_CUT_COPPER,WAXED_OXIDIZED_CUT_COPPER_STAIRS,GREEN_WOOL,WHITE_WOOL),
    IRON(DEEPSLATE_BRICKS,DEEPSLATE_TILES,CRACKED_DEEPSLATE_BRICKS,BRICKS,CHISELED_DEEPSLATE,
            DARK_OAK_LOG,DARK_OAK_PLANKS,POLISHED_BLACKSTONE_BRICKS,POLISHED_BLACKSTONE_BRICK_STAIRS,BLACK_WOOL,ORANGE_WOOL),
    FROST(ANDESITE,TUFF,COBBLESTONE,POLISHED_ANDESITE,CHISELED_STONE_BRICKS,
            SPRUCE_LOG,SPRUCE_PLANKS,DEEPSLATE_BRICKS,DEEPSLATE_BRICK_STAIRS,BLUE_WOOL,WHITE_WOOL),
    BAY(SMOOTH_SANDSTONE,SANDSTONE,CUT_SANDSTONE,CALCITE,CHISELED_SANDSTONE,
            STRIPPED_MANGROVE_LOG,MANGROVE_PLANKS,BRICKS,BRICK_STAIRS,LIGHT_BLUE_WOOL,YELLOW_WOOL),
    SAND(SANDSTONE,CUT_SANDSTONE,SMOOTH_SANDSTONE,CUT_RED_SANDSTONE,CHISELED_SANDSTONE,
            STRIPPED_ACACIA_LOG,JUNGLE_PLANKS,SMOOTH_RED_SANDSTONE,SMOOTH_RED_SANDSTONE_STAIRS,ORANGE_WOOL,WHITE_WOOL),
    MAPLE(STONE_BRICKS,ANDESITE,MOSSY_STONE_BRICKS,STRIPPED_MANGROVE_WOOD,CALCITE,
            MANGROVE_LOG,DARK_OAK_PLANKS,DARK_OAK_PLANKS,DARK_OAK_STAIRS,RED_WOOL,ORANGE_WOOL),
    GRAIN(STONE_BRICKS,STONE,ANDESITE,DIORITE,CHISELED_STONE_BRICKS,
            DARK_OAK_LOG,OAK_PLANKS,SMOOTH_SANDSTONE,SMOOTH_SANDSTONE_STAIRS,YELLOW_WOOL,BROWN_WOOL);

    final Block stone,field,worn,trim,carving,post,boards,tile,eave,cloth,thread;
    FortMasonry(Block stone,Block field,Block worn,Block trim,Block carving,Block post,
                Block boards,Block tile,Block eave,Block cloth,Block thread){
        this.stone=stone;this.field=field;this.worn=worn;this.trim=trim;this.carving=carving;
        this.post=post;this.boards=boards;this.tile=tile;this.eave=eave;
        this.cloth=cloth;this.thread=thread;
    }

    // Cap the gate bay, including its haunches, at 63 blocks across. The
    // stairs and the independent wall bends share the two remaining flanks.
    int portal(){
        return switch(this){
            case RED,FIR -> 10;
            case RIVER,IRON,MAPLE -> 12;
            case FROST,GRAIN -> 11;
            case SAND -> 13;
            case BAY -> 15;
        };
    }
    int towerRadius(){
        return switch(this){
            case RED,IRON,FROST,GRAIN -> 9;
            case FIR,MAPLE,SAND,BAY,RIVER -> 7;
        };
    }
    int height(CityPlan.Rank rank){
        int baseline=switch(this){
            case RIVER,MAPLE -> 23;
            case GRAIN,FROST -> 24;
            case BAY,SAND -> 25;
            case RED,FIR -> 27;
            case IRON -> 28;
        };
        return baseline+switch(rank){case KEEP -> 0;case CITY -> 2;case CAPITAL -> 4;};
    }
    int rhythm(){
        return switch(this){
            case RED -> 13;
            case RIVER -> 8;
            case FIR -> 12;
            case IRON -> 10;
            case FROST -> 7;
            case BAY -> 11;
            case SAND -> 14;
            case MAPLE -> 9;
            case GRAIN -> 15;
        };
    }
    boolean gallery(){return this==RIVER||this==MAPLE||this==FROST;}
}
