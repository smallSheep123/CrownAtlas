package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;

/** Single request, direct resident chunk reads. No heightmap creation,
 * ray tracing, shape queries through neighbours or chunk requests. */
final class SoundingWater implements Sounding.Columns {
    private final ServerLevel level;
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private LevelChunk chunk;
    SoundingWater(ServerLevel level){this.level=level;}
    @Override public int depth(int x,int z,int cap){
        int cx=x>>4,cz=z>>4;
        if(chunk==null||chunk.getPos().x!=cx||chunk.getPos().z!=cz)
            chunk=level.getChunkSource().getChunkNow(cx,cz);
        if(chunk==null)return Sounding.UNKNOWN;
        int min=level.getMinBuildHeight();
        for(int d=0;d<cap;d++){
            int y=Relief.SEA-d;
            if(y<min)return Sounding.UNKNOWN;
            var b=chunk.getBlockState(pos.set(x,y,z));
            if(b.is(Blocks.WATER)&&b.getFluidState().isSource())continue;
            if(b.is(Blocks.SEAGRASS)||b.is(Blocks.TALL_SEAGRASS)||b.is(Blocks.KELP)||b.is(Blocks.KELP_PLANT))continue;
            return d;
        }
        return cap;
    }
}
