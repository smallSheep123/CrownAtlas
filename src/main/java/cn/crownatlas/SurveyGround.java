package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import static cn.crownatlas.SurveyTint.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Samples only an already resident chunk. All four swatches, their light
 * neighbours and the depth probes stay inside it. Never asks a generator. */
final class SurveyGround {
    private SurveyGround(){}
    private static int top(LevelChunk c,int x,int z){
        return c.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
    }
    static int sample(LevelChunk c,int x,int z,BlockPos.MutableBlockPos pos){
        int packed=0;
        for(int i=0;i<4;i++){
            int sx=x+((i&1)<<1),sz=z+(i&2);
            int y=top(c,sx,sz);
            if(y<c.getMinBuildHeight()||y>=c.getMaxBuildHeight())return 0;
            BlockState state=c.getBlockState(pos.set(sx,y,sz));
            int kind;
            if(state.getFluidState().is(FluidTags.WATER)&&!state.is(BlockTags.LEAVES)){
                kind=c.getBlockState(pos.set(sx,y-4,sz)).getFluidState().is(FluidTags.WATER)?SEA:SHORE;
            }else kind=material(state);
            int slope;
            if(kind==SEA||kind==SHORE||kind==LANE||kind==SurveyTint.ICE)slope=0;
            else {
                int drop=y-top(c,sx+1,sz+1);
                // Northwest light and small variations in vegetation. Avoid
                // high-frequency noise on flat roofs, roads and open water.
                slope=drop==0&&kind==WOODS&&(((sx*3+sz*7)>>>1)&7)==2?-1:-Integer.signum(drop);
            }
            packed|=shade(kind,slope)<<(i*8);
        }
        return packed;
    }
    private static int material(BlockState s){
        var b=s.getBlock();
        if(b instanceof SlopingStreet||b==DIRT_PATH||b==GRAVEL||b==COARSE_DIRT||b==PACKED_MUD)return LANE;
        if(b instanceof RoofTile||b==BRICKS||b==BRICK_STAIRS||b==RED_TERRACOTTA||b==TERRACOTTA)return TILE;
        if(b==net.minecraft.world.level.block.Blocks.SNOW||b==SNOW_BLOCK||b==POWDER_SNOW)return SurveyTint.SNOW;
        if(b==net.minecraft.world.level.block.Blocks.ICE||b==PACKED_ICE||b==BLUE_ICE)return SurveyTint.ICE;
        if(s.is(BlockTags.LEAVES))return WOODS;
        if(s.is(BlockTags.LOGS))return PLANK;
        if(b==SAND||b==RED_SAND||b==SANDSTONE||b==SMOOTH_SANDSTONE)return DUNE;
        if(s.is(BlockTags.PLANKS)||s.is(BlockTags.WOODEN_STAIRS)||s.is(BlockTags.WOODEN_SLABS)||
                s.is(BlockTags.WOODEN_FENCES)||s.is(BlockTags.WOODEN_TRAPDOORS))return PLANK;
        if(b==net.minecraft.world.level.block.Blocks.STONE||b==ANDESITE||b==TUFF||b instanceof CliffFace)return SurveyTint.STONE;
        if(b==DEEPSLATE||b==COBBLED_DEEPSLATE||b==BLACKSTONE||b==DEEPSLATE_TILES)return SLATE;
        if(b==MUD||b==MOSS_BLOCK||b==LILY_PAD||b==SUGAR_CANE)return MARSH;
        if(b==DIRT||b==PODZOL||b==ROOTED_DIRT||b==FARMLAND)return SOIL;
        if(b==GRASS_BLOCK||b==GRASS||b==TALL_GRASS||b==FERN||b==LARGE_FERN||
                s.is(BlockTags.FLOWERS)||s.is(BlockTags.CROPS)||s.is(BlockTags.SAPLINGS))return MEADOW;
        return MASONRY;
    }
}
