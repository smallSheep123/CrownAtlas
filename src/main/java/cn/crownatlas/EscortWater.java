package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import static java.lang.Math.*;

/** Strict loaded-only water, including sweep allowance. No world-level
 * block or neighbour queries, chunk tickets, writes or terrain edits. */
final class EscortWater {
    private final ServerLevel level;
    private final Windship host;
    private final BlockPos.MutableBlockPos at=new BlockPos.MutableBlockPos();
    EscortWater(ServerLevel level,Windship host){this.level=level;this.host=host;}
    boolean clear(EscortCourse.Pose p,EscortBoat boat){
        var area=EscortHull.of(p);
        var box=new AABB(p.x()-5.5,62,p.z()-5.5,p.x()+5.5,72,p.z()+5.5);
        for(var other:level.getEntitiesOfClass(EscortBoat.class,box.inflate(5)))
            if(other!=boat&&hypot(other.getX()-p.x(),other.getZ()-p.z())<9.6)return false;
        for(var other:level.getEntitiesOfClass(Windship.class,box.inflate(15)))
            if(other!=host&&hypot(other.getX()-p.x(),other.getZ()-p.z())<19)return false;
        int x0=(int)floor(p.x()-5.3),x1=(int)floor(p.x()+5.3);
        int z0=(int)floor(p.z()-5.3),z1=(int)floor(p.z()+5.3);
        for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++){
            LevelChunk chunk=null;
            for(int x=max(x0,cx*16);x<=min(x1,cx*16+15);x++)
                for(int z=max(z0,cz*16);z<=min(z1,cz*16+15);z++){
                    if(!area.overlaps(x+.5,z+.5,.5,.5,.56))continue;
                    if(chunk==null){
                        if(boat!=null&&boat.lighter()&&!level.isPositionEntityTicking(at.set(x,63,z)))return false;
                        chunk=level.getChunkSource().getChunkNow(cx,cz);
                    }
                    if(chunk==null)return false;
                    for(int y=62;y<=63;y++){
                        var b=chunk.getBlockState(at.set(x,y,z));
                        if(!b.is(Blocks.WATER)||!b.getFluidState().isSource())return false;
                    }
                    // Keep clear of bridges and high spans, even where a
                    // lower mast could physically slip underneath one.
                    int top=min(86,chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z));
                    for(int y=64;y<=top;y++)if(!chunk.getBlockState(at.set(x,y,z)).isAir())return false;
                }
        }
        return true;
    }
}
