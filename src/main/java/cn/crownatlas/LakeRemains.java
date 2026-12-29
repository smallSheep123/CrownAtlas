package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

import static java.lang.Math.abs;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** Two drowned masonry sites. The near elevations face the water at negative v. */
final class LakeRemains {
    private LakeRemains(){}

    private static BlockState stair(Block block,Direction high,Half half){
        return block.defaultBlockState().setValue(HORIZONTAL_FACING,high).setValue(HALF,half);
    }

    private static void wall(LakePlot p,int u,int v,int top){
        p.pile(u,Math.min(0,top),v,MOSSY_COBBLESTONE);
        for(int y=1;y<=top;y++){
            Block b=y==1&&((u+v)&3)!=0?MOSSY_STONE_BRICKS:
                Math.floorMod(u*5+v*7+y*3,13)==0?CRACKED_STONE_BRICKS:STONE_BRICKS;
            p.set(u,y,v,b);
        }
    }

    // West coping survives. On the other rake the upper courses have fallen
    // through the roof. Leave sky all the way through the opening.
    private static final int[] GABLE={5,6,7,8,9,7,6,6,4};
    private static final int[] WEST_WALL={5,4,1,4,2,1};
    private static final int[] EAST_WALL={4,3,3,1,0,-1};
    private static final int[] APSE={2,1,0,-1,-1,0,1};
    static void chapel(LakePlot p){
        for(int dx=-4;dx<=4;dx++){
            int u=dx-2,r=abs(dx),cap=GABLE[dx+4];
            wall(p,u,-3,r>2?cap:1);
            if(dx<0)p.set(u,cap+1,-3,stair(dx==-4?MOSSY_STONE_BRICK_STAIRS:STONE_BRICK_STAIRS,EAST,Half.BOTTOM));
            if(r==4){
                int h=dx<0?4:2;
                wall(p,u,-4,h);
                p.set(u,h+1,-4,stair(STONE_BRICK_STAIRS,SOUTH,Half.BOTTOM));
            }else if(r==3){
                wall(p,u,-4,4);
                p.set(u,5,-4,POLISHED_ANDESITE);
            }else{
                // Two rings, a recessed sill and a single surviving light.
                wall(p,u,-4,0);
                p.set(u,1,-4,MOSSY_STONE_BRICK_SLAB);
                int first=7-r;
                for(int v=-4;v<=-3;v++){
                    if(r==0)p.set(u,first,v,v==-4?CHISELED_STONE_BRICKS:STONE_BRICKS);
                    else p.set(u,first,v,stair(STONE_BRICK_STAIRS,dx<0?WEST:EAST,Half.TOP));
                    for(int y=first+1;y<=(v==-4?first+1:cap);y++)
                        p.set(u,y,v,v==-4?ANDESITE:STONE_BRICKS);
                }
            }
        }
        p.set(-2,10,-3,CRACKED_STONE_BRICKS);
        p.set(1,7,-3,STONE_BRICK_SLAB);
        p.set(-1,2,-3,CANDLE.defaultBlockState().setValue(LIT,true));
        wall(p,-6,-5,1);
        p.set(-6,2,-5,stair(MOSSY_STONE_BRICK_STAIRS,SOUTH,Half.BOTTOM));

        // The low break in the sanctuary opens into the lake. A single
        // narrow lancet is left in the taller return wall.
        for(int v=-2;v<=3;v++){
            wall(p,-6,v,WEST_WALL[v+2]);
            wall(p,2,v,EAST_WALL[v+2]);
        }
        p.set(-6,4,0,CRACKED_STONE_BRICKS);
        wall(p,-7,-2,2);
        p.set(-7,3,-2,stair(STONE_BRICK_STAIRS,EAST,Half.BOTTOM));
        wall(p,-7,2,0);
        for(int u=-5;u<=1;u++)wall(p,u,4,APSE[u+5]);
        wall(p,-5,3,1);
        wall(p,1,3,0);
        p.set(-4,2,4,MOSSY_STONE_BRICK_SLAB);

        // The side porch was propped in timber after the east wall failed.
        // Keep the three-wide entrance open at boat height.
        for(int v=-3;v<=0;v+=3){
            wall(p,6,v,v==-3?1:2);
            if(v==-3)p.set(6,2,v,SPRUCE_LOG);
            p.set(3,2,v,stair(SPRUCE_STAIRS,WEST,Half.TOP));
            p.set(5,2,v,stair(SPRUCE_STAIRS,EAST,Half.TOP));
            p.bar(3,3,v,4,true,STRIPPED_SPRUCE_LOG);
        }
        p.bar(3,4,-3,4,false,SPRUCE_LOG);
        p.bar(5,4,-3,4,false,STRIPPED_SPRUCE_LOG);
        p.set(3,5,-3,stair(SPRUCE_STAIRS,WEST,Half.BOTTOM));
        p.set(3,5,-2,stair(SPRUCE_STAIRS,WEST,Half.BOTTOM));
        p.set(4,4,-3,SPRUCE_SLAB);
        p.set(4,4,0,SPRUCE_SLAB);
        wall(p,7,-3,0);
        p.set(7,1,-3,stair(MOSSY_COBBLESTONE_STAIRS,WEST,Half.BOTTOM));
        wall(p,6,1,1);
        wall(p,5,1,0);
    }

    private static void pier(LakePlot p,int u,int v,int top){
        p.pile(u,0,v,MOSSY_COBBLESTONE);
        for(int y=1;y<=top;y++)
            p.set(u,y,v,y==1&&((u-v)&1)==0?MOSSY_COBBLESTONE:y==top?ANDESITE:COBBLESTONE);
    }

    static void causeway(LakePlot p){
        // The central three columns stay open all the way to the lake bed.
        // Each seven-wide barrel vault bears on its own pair of stone piers.
        for(int u=-13;u<=13;u++){
            int d=abs(u);
            if(d<=1)continue;
            Direction high=u<0?WEST:EAST;
            for(int v=-2;v<=2;v++){
                if(d==2){
                    if(v==(u<0?-2:2))continue;
                    int h=(u<0?v<0:v>0)?0:1;
                    pier(p,u,v,h);
                    p.set(u,h+1,v,stair(MOSSY_COBBLESTONE_STAIRS,high,Half.BOTTOM));
                }else if(d==3){
                    pier(p,u,v,2);
                    p.set(u,3,v,stair(COBBLESTONE_STAIRS,high,Half.BOTTOM));
                }else if(d>=11){
                    pier(p,u,v,4);
                }else{
                    int r=abs(d-7),spring=r==3?1:r==2?2:3;
                    boolean edge=abs(v)==2;
                    if(r==0)p.set(u,3,v,edge?POLISHED_ANDESITE:ANDESITE);
                    else{
                        Direction foot=d>7?high:high.getOpposite();
                        p.set(u,spring,v,stair(r==3?MOSSY_COBBLESTONE_STAIRS:ANDESITE_STAIRS,foot,Half.TOP));
                        for(int h=spring+1;h<=3;h++)p.set(u,h,v,edge?ANDESITE:COBBLESTONE);
                    }
                    if(d==4)p.set(u,4,v,stair(ANDESITE_STAIRS,high,Half.BOTTOM));
                    else p.set(u,4,v,edge?STONE_BRICKS:ANDESITE);
                }
            }
            if(d==3||d==11){
                int h=d==11?2:1;
                pier(p,u,-3,h);
                p.set(u,h+1,-3,stair(MOSSY_COBBLESTONE_STAIRS,SOUTH,Half.BOTTOM));
            }
        }
        // Interrupted parapets, with the longer intact run on the far face.
        for(int u=-13;u<=-7;u++)p.set(u,5,2,u<-10?COBBLESTONE:MOSSY_COBBLESTONE_SLAB);
        for(int u=8;u<=12;u++)p.set(u,5,2,u==12?ANDESITE:ANDESITE_SLAB);
        p.set(-10,5,-2,ANDESITE_SLAB);
        p.set(-9,5,-2,MOSSY_COBBLESTONE_SLAB);
        p.set(-6,5,-2,COBBLESTONE_SLAB);
        p.set(6,5,-2,MOSSY_COBBLESTONE_SLAB);
        p.set(9,5,-2,ANDESITE_SLAB);
        p.set(10,5,-2,COBBLESTONE);
        p.set(11,5,-2,MOSSY_COBBLESTONE_SLAB);

        // Shallow roadside recess. The lantern stands on the solid abutment.
        p.box(-13,5,-1,-11,6,-1,COBBLESTONE);
        p.set(-13,5,-2,MOSSY_STONE_BRICKS);
        p.set(-11,5,-2,STONE_BRICKS);
        p.set(-12,5,-2,LANTERN);
        p.set(-13,6,-2,stair(STONE_BRICK_STAIRS,EAST,Half.BOTTOM));
        p.set(-11,6,-2,stair(STONE_BRICK_STAIRS,WEST,Half.BOTTOM));
        p.set(-12,6,-2,CHISELED_STONE_BRICKS);
    }
}
