package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;

/** Bind the headless surface plan to the existing paving materials.
 * Use the same stone on a flat half-course where a close slab exists. */
final class RoadPaving {
    private RoadPaving(){}
    static Block half(RoadWear face){
        return switch(face){
            case MUD_BRICKS->MUD_BRICK_SLAB;
            case POLISHED_GRANITE->POLISHED_GRANITE_SLAB;
            case STONE_BRICKS,MOSSY_STONE_BRICKS->STONE_BRICK_SLAB;
            case COBBLED_DEEPSLATE->COBBLED_DEEPSLATE_SLAB;
            case COBBLESTONE->COBBLESTONE_SLAB;
            case STONE,TUFF->STONE_SLAB;
            case SANDSTONE->SANDSTONE_SLAB;
            case CUT_SANDSTONE->CUT_SANDSTONE_SLAB;
            case SMOOTH_SANDSTONE->SMOOTH_SANDSTONE_SLAB;
            case RED_SANDSTONE->RED_SANDSTONE_SLAB;
            case TERRACOTTA,PACKED_MUD,COARSE_DIRT,ROOTED_DIRT,DIRT,PODZOL,MOSS_BLOCK,GRASS_BLOCK->GRANITE_SLAB;
            default->ANDESITE_SLAB;
        };
    }
    static Block block(RoadWear face){
        return switch(face){
            case MUD_BRICKS->MUD_BRICKS;
            case POLISHED_GRANITE->POLISHED_GRANITE;
            case ANDESITE->ANDESITE;
            case TUFF->TUFF;
            case COBBLED_DEEPSLATE->COBBLED_DEEPSLATE;
            case COBBLESTONE->COBBLESTONE;
            case STONE_BRICKS->STONE_BRICKS;
            case STONE->STONE;
            case MOSSY_STONE_BRICKS->MOSSY_STONE_BRICKS;
            case PACKED_MUD->PACKED_MUD;
            case GRAVEL->GRAVEL;
            case COARSE_DIRT->COARSE_DIRT;
            case DIRT->DIRT;
            case PODZOL->PODZOL;
            case MOSS_BLOCK->MOSS_BLOCK;
            case ROOTED_DIRT->ROOTED_DIRT;
            case GRASS_BLOCK->GRASS_BLOCK;
            case TERRACOTTA->TERRACOTTA;
            case RED_SANDSTONE->RED_SANDSTONE;
            case SMOOTH_SANDSTONE->SMOOTH_SANDSTONE;
            case SANDSTONE->SANDSTONE;
            case CUT_SANDSTONE->CUT_SANDSTONE;
            case MOSSY_COBBLESTONE->MOSSY_COBBLESTONE;
            case COBBLESTONE_SLAB->COBBLESTONE_SLAB;
            case ANDESITE_SLAB->ANDESITE_SLAB;
            case RED_SANDSTONE_SLAB->RED_SANDSTONE_SLAB;
            case GRANITE_SLAB->GRANITE_SLAB;
            case STONE_SLAB->STONE_SLAB;
        };
    }
}
