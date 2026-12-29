package cn.crownatlas;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Short water courts along the contour. A stone sill closes every reach
 * flush with the higher waterline. Water never touches a slab or fence,
 * nor depends on a neighbouring chunk having generated first. */
final class CanalCourt {
    private CanalCourt(){}

    static void paint(RelicSite s,int r){
        int bridge=0;
        for(int k:Civic.SIDES){
            // Keep the longest continuous reach shorter than six blocks.
            int split=r>=9?r/2:0;
            int inner=s.ground(k*(split==0?3:2),0);
            int outer=split==0?inner:s.ground(k*(split+r)/2,0);
            bridge=max(bridge,inner);
            for(int j=2;j<=r;j++){
                int x=k*j;
                boolean gate=j==split,end=j==r;
                int level=gate?max(inner,outer):j<split?inner:outer;
                for(int z=-2;z<=2;z++){
                    if(!s.owns(x,z))continue;
                    boolean bank=abs(z)==2||gate||end;
                    s.floor(x,level-1,z,STONE_BRICKS);
                    if(!bank){
                        s.put(x,level,z,WATER);
                        continue;
                    }
                    s.put(x,level,z,gate?STRIPPED_DARK_OAK_WOOD:s.roll(x,0,z,5)==0?
                        MOSSY_STONE_BRICKS:STONE_BRICKS);
                    if(end||gate||abs(z)==2&&j%4==0)
                        s.put(x,level+1,z,gate?SPRUCE_SLAB:STONE_BRICK_SLAB);
                    if((gate||end)&&abs(z)==2){
                        s.put(x,level+1,z,STRIPPED_SPRUCE_LOG);
                        if(gate)s.put(x,level+2,z,SPRUCE_SLAB);
                        if(end&&z==-2)s.put(x,level+2,z,LANTERN);
                    }
                }
            }
        }
        // A three-file footbridge between the basins. Extend the abutments
        // down past both waterlines and ease the apron down to the street.
        for(int x=-1;x<=1;x++)for(int z=-2;z<=2;z++){
            s.floor(x,bridge-2,z,STONE_BRICKS);
            s.put(x,bridge-1,z,STONE_BRICKS);
            s.put(x,bridge,z,SPRUCE_PLANKS);
        }
        int side=(s.variant&1)==0?1:-1,arm=side*3;
        int top=bridge+6;
        for(int k:Civic.SIDES){
            s.column(arm,k*2,s.ground(2*side,0)+1,top,STRIPPED_SPRUCE_LOG);
            s.put(arm,top+1,k*2,SPRUCE_SLAB);
        }
        s.box(arm,top,-2,arm,top,2,s.aligned(STRIPPED_DARK_OAK_LOG,false));
        s.column(arm,0,bridge+3,top-1,CHAIN);
        s.put(arm,bridge+2,0,CAULDRON);
        s.hang(arm,top-1,1);
        s.put(arm,top+1,0,WAXED_WEATHERED_CUT_COPPER_SLAB);
    }
}
