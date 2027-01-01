package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING;

/** Three independently generated, single-chunk details. The cyan cloth
 * repeats the broken standard already standing at the abbey turn-off. */
final class AbbeyTrail {
    private AbbeyTrail(){}
    static final BlockPos WINDOW=new BlockPos(11692,75,8282);
    static final BlockPos RIDGE=new BlockPos(11635,92,8312);
    static final BlockPos RACK=new BlockPos(11580,98,8310);

    static BlockPos part(BlockPos pos){
        if(pos.getX()<11577||pos.getX()>11693||pos.getZ()<8281||pos.getZ()>8313)return null;
        if(over(pos,WINDOW))return WINDOW;
        if(over(pos,RIDGE))return RIDGE;
        return over(pos,RACK)?RACK:null;
    }
    private static boolean over(BlockPos pos,BlockPos anchor){
        int x=pos.getX()-anchor.getX(),y=pos.getY()-anchor.getY(),z=pos.getZ()-anchor.getZ();
        return x>=-3&&y>=-2&&(anchor==RACK?x<=3&&Math.abs(z)<=3&&y<=9:
                x<=1&&Math.abs(z)<=1&&y<=5);
    }
    static boolean nearPiston(BlockPos piston){
        return WINDOW.closerThan(piston,28)||RIDGE.closerThan(piston,28)||RACK.closerThan(piston,28);
    }
    static boolean generated(ServerLevel level,BlockPos anchor){
        if(level.dimension()!=Level.OVERWORLD||!(level.getChunkSource().getGenerator() instanceof MapGenerator))return false;
        var chunk=level.getChunkSource().getChunkNow(anchor.getX()>>4,anchor.getZ()>>4);
        // Unique buried footing: old terrain, builds and partially explored
        // worlds never acquire a protected zone from coordinates alone.
        return chunk!=null&&chunk.getBlockState(anchor.below(2)).is(BEDROCK);
    }
    static void paint(Painter p){
        if(!p.intersects(11577,8281,11693,8313))return;
        paint(p,WINDOW);paint(p,RIDGE);paint(p,RACK);
    }
    private static void paint(Painter p,BlockPos anchor){
        int x=anchor.getX(),y=anchor.getY(),z=anchor.getZ();
        if((x&~15)!=p.x0||(z&~15)!=p.z0||p.ground(x,z)!=y-1)return;
        p.set(x,y-2,z,BEDROCK);
        if(anchor!=RACK){
            p.set(x,y-1,z,RED_SANDSTONE);
            p.set(x,y,z,CHISELED_RED_SANDSTONE);
            for(int d:new int[]{-1,1})p.set(x,p.ground(x,z+d)+1,z+d,RED_SANDSTONE_SLAB);
            vane(p,x,y+1,z);
            return;
        }
        // Low, open-fronted stone hide on the natural shelf. No chest or
        // item entity: only a successful handover supplies the bow.
        p.box(x-3,y-1,z-3,x+3,y-1,z+3,CUT_RED_SANDSTONE);
        p.box(x-3,y,z-3,x+3,y+4,z+3,AIR);
        p.box(x-3,y,z-3,x-3,y+2,z+3,RED_SANDSTONE);
        p.set(x-3,y+1,z,AIR);
        for(int d:new int[]{-1,1}){
            int edge=z+3*d;
            p.box(x-2,y,edge,x+2,y,edge,RED_SANDSTONE);
            p.box(x-2,y+1,edge,x,y+1,edge,SMOOTH_RED_SANDSTONE);
            p.box(x+2,y+1,edge,x+2,y+2,edge,STRIPPED_ACACIA_LOG);
            p.box(x-2,y+2,z+2*d,x-2,y,z+2*d,STRIPPED_ACACIA_LOG);
        }
        p.box(x-3,y+3,z-3,x+2,y+3,z+3,ACACIA_PLANKS);
        p.box(x-3,y+4,z-3,x-1,y+4,z+3,ACACIA_SLAB);
        p.box(x+1,y+3,z+1,x+2,y+3,z+2,AIR);
        p.box(x-2,y,z-1,x-2,y,z+1,SMOOTH_RED_SANDSTONE);
        p.set(x-2,y+1,z+1,LANTERN);
        p.set(x-2,y+1,z-1,FLOWER_POT);
        p.set(x,y,z,FLETCHING_TABLE);
        vane(p,x,y+4,z-2);
    }
    private static void vane(Painter p,int x,int y,int z){
        p.box(x,y,z,x,y+3,z,STRIPPED_ACACIA_LOG);
        p.set(x,y+4,z,WAXED_WEATHERED_CUT_COPPER);
        p.set(x,y+2,z,WAXED_WEATHERED_CUT_COPPER);
        p.box(x-2,y+2,z,x-1,y+3,z,CYAN_WOOL);
        p.set(x-1,y+2,z,LIGHT_GRAY_WOOL);
        p.set(x-3,y+3,z,CYAN_WOOL);
        p.set(x-1,y+1,z,LANTERN.defaultBlockState().setValue(HANGING,true));
    }
}
