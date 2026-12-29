package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A three-wide descending stair with a level entrance, two full blocks
 * overhead at the deepest turn and a distinct chamber behind each stair.
 * All of it is masonry. Nothing here opens a menu or needs a block entity. */
final class RelicVault {
    private RelicVault(){}
    enum Room { ARMOURY, BARROW, SLUICE, CRYPT }

    static void open(RelicSite s,int x,int y,int z,Room room){
        int bottom=y-6;
        if(!s.near(x,z+3,8))return;
        Block frame=switch(room){
            case ARMOURY -> POLISHED_ANDESITE;
            case BARROW -> POLISHED_DEEPSLATE;
            case SLUICE -> WAXED_WEATHERED_CUT_COPPER;
            case CRYPT -> CALCITE;
        };
        // Put the collar through the original slope before cutting a hole.
        // The roof can safely carry a pier, a mound or a nave above it.
        s.box(x-4,bottom-1,z-4,x+4,y-1,z+4,STONE_BRICKS);
        s.box(x-3,bottom+1,z-3,x+3,y-2,z+3,AIR);
        for(int u=-3;u<=3;u++)for(int v=-3;v<=3;v++){
            int q=abs(u)+abs(v);
            s.put(x+u,bottom,z+v,q==2?frame:s.rock(x+u,bottom,z+v));
        }
        for(int sign:new int[]{-1,1}){
            for(int v:new int[]{-3,3}){
                int a=x+sign*3,b=z+v;
                s.column(a,b,bottom+1,bottom+3,frame);
                s.put(a,bottom+4,b,CHISELED_STONE_BRICKS);
                s.stair(a-sign,bottom+4,b,STONE_BRICK_STAIRS,sign==1?EAST:WEST);
            }
            s.hang(x+2*sign,bottom+4,z);
            s.column(x+sign*2,z+4,bottom+1,bottom+4,frame);
        }
        s.box(x-1,bottom+1,z+4,x+1,bottom+3,z+4,AIR);
        s.put(x,bottom+4,z+4,CHISELED_STONE_BRICKS);
        for(int j=0;j<6;j++){
            int at=z+10-j,h=y-j;
            for(int side:new int[]{-2,2}){
                s.ashlar(x+side,at,bottom-1,y);
                s.put(x+side,y+1,at,j<4?STONE_BRICK_SLAB:frame);
            }
            s.box(x-1,bottom-1,at,x+1,h-1,at,STONE_BRICKS);
            s.box(x-1,h,at,x+1,y+3,at,AIR);
            s.box(x-1,h,at,x+1,h,at,s.face(STONE_BRICK_STAIRS,SOUTH));
            if(j>=4)s.box(x-1,y,at,x+1,y,at,frame);
            if(j==5)s.box(x-1,y-1,at,x+1,y-1,at,STONE_BRICKS);
        }
        // The pair of lights marks the actual head of the descending flight.
        for(int i:new int[]{-2,2}){
            s.column(x+i,z+10,y+1,y+2,frame);
            s.put(x+i,y+3,z+10,LANTERN);
        }
        s.put(x,bottom+2,z-4,OCHRE_FROGLIGHT);
        switch(room){
            case ARMOURY -> {
                s.box(x-2,bottom+1,z-3,x+2,bottom+1,z-3,SPRUCE_SLAB);
                s.put(x,bottom+1,z-3,SMITHING_TABLE);
                for(int n=0;n<3;n++){
                    s.put(x-3,bottom+1,z-1+n,s.aligned(STRIPPED_OAK_LOG,true));
                    s.rail(x-3,bottom+2,z-1+n,IRON_BARS,false);
                    s.put(x+3,bottom+1,z-1+n,n==1?IRON_BLOCK:OAK_PLANKS);
                }
                s.put(x+3,bottom+2,z,CHAIN);
                s.put(x+3,bottom+3,z,CHAIN);
                s.put(x+3,bottom+4,z,CHAIN);
            }
            case BARROW -> {
                s.box(x-1,bottom+1,z-1,x+1,bottom+1,z+1,POLISHED_DEEPSLATE);
                s.put(x,bottom+2,z,SEA_LANTERN);
                s.put(x,bottom+3,z,LIGHT_BLUE_STAINED_GLASS);
                for(int i:new int[]{-1,1}){
                    s.stair(x+i,bottom+2,z,DEEPSLATE_BRICK_STAIRS,i<0?EAST:WEST);
                    s.put(x,bottom+2,z+i,DEEPSLATE_BRICK_SLAB);
                }
                s.put(x,bottom+2,z-4,CHISELED_DEEPSLATE);
            }
            case SLUICE -> {
                for(int i=-3;i<=3;i++){
                    s.put(x+i,bottom,z,frame);
                    s.rail(x+i,bottom+1,z,IRON_BARS,true);
                }
                for(int i:new int[]{-2,2}){
                    s.column(x+i,z-3,bottom+1,bottom+4,STRIPPED_OAK_LOG);
                    s.column(x+i,z-2,bottom+2,bottom+4,CHAIN);
                    s.put(x+i,bottom+1,z-2,OXIDIZED_COPPER);
                }
                s.put(x,bottom+1,z,AIR);
            }
            case CRYPT -> {
                for(int side:new int[]{-2,2}){
                    s.box(x+side,bottom+1,z-2,x+side,bottom+1,z+1,ANDESITE);
                    s.box(x+side,bottom+2,z-1,x+side,bottom+2,z+1,SMOOTH_STONE_SLAB);
                    s.put(x+side,bottom+2,z-2,CHISELED_STONE_BRICKS);
                }
                s.put(x,bottom+1,z-3,BOOKSHELF);
                s.put(x,bottom+2,z-3,QUARTZ_SLAB);
                s.put(x,bottom+3,z-4,YELLOW_STAINED_GLASS);
            }
        }
    }
}
