package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.core.Direction;
import static net.minecraft.world.level.block.Blocks.*;

/** Six masonry vaults with cutwaters supporting a level deck. The channel
 * stays open under each arch, including for vanilla boats. */
final class OldBridge {
    private static Block stone(int x,int y,int z) {
        int v=Relief.hash(y+19,x,z)%25;
        return v<2?MOSSY_STONE_BRICKS:v<5?CRACKED_STONE_BRICKS:v<8?ANDESITE:STONE_BRICKS;
    }
    static void paint(Painter p){
        if(!p.intersects(194,-5,282,5))return;
        for(int x=Math.max(196,p.x0);x<=Math.min(280,p.x0+15);x++){
            int k=(x-196)%14,m=Math.min(k,14-k);
            int low=switch(m){case 0,1->53;case 2->66;case 3->68;case 4->69;default->70;};
            for(int z=-3;z<=3;z++){
                int a=Math.abs(z);
                var cell=p.cell(x,z);
                for(int y=Math.max(cell.bed(),low);y<72;y++)
                    p.set(x,y,z, y==low?POLISHED_ANDESITE:stone(x,y,z));
                p.set(x,72,z,a==3?POLISHED_ANDESITE:stone(x,72,z));
                p.box(x,73,z,x,78,z,AIR);
                if(a<3)continue;
                p.set(x,73,z,stone(x,73,z));
                p.set(x,74,z,STONE_BRICK_SLAB);
                if(m<=1) {
                    int out=Integer.signum(z)*4;
                    p.box(x,54,out,x,70,out,ANDESITE);
                    p.set(x,71,out,STONE_BRICK_SLAB);
                }
                if(m==0) {
                    int out=Integer.signum(z)*5;
                    p.box(x,54,out,x,68,out,STONE_BRICKS);
                    p.set(x,69,out,STONE_BRICK_SLAB);
                    p.set(x,74,z,CHISELED_STONE_BRICKS);
                    p.set(x,75,z,LANTERN);
                }
            }
        }
        for(int x:new int[]{196,280}){
            for(int z:new int[]{-3,3}){
                p.box(x-1,71,z,x+1,74,z,STONE_BRICKS);
                p.box(x,74,z,x,79,z,STRIPPED_DARK_OAK_LOG);
                p.set(x,75,z,CHISELED_STONE_BRICKS);
                p.set(x-1,75,z,LANTERN);p.set(x+1,75,z,LANTERN);
                p.set(x,79,z,DARK_OAK_PLANKS);
            }
            for(int z=-4;z<=4;z++){
                p.set(x,79,z,SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.Z));
                int extent=2-Math.abs(z)/2;
                p.box(x,80,z,x,80+extent,z,STRIPPED_SPRUCE_WOOD);
                p.box(x-1,80+extent,z,x+1,80+extent,z,DEEPSLATE_TILES);
                if(Math.abs(z)<=2 && Math.abs(z)%2==0)
                    p.box(x-1,81+extent,z,x+1,81+extent,z,DEEPSLATE_TILE_SLAB);
                if(Math.abs(z)<=1)p.box(x-1,79,z,x+1,79,z,z==0?YELLOW_TERRACOTTA:RED_TERRACOTTA);
            }
            p.box(x,83,0,x,86,0,SPRUCE_FENCE);
            p.box(x+1,85,0,x+3,86,0,RED_WOOL);
            p.set(x+2,85,0,YELLOW_WOOL);
        }
    }
}
