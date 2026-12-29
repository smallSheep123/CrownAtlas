package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.abs;

/** Two stationary timber works of the inland sea. Local north faces the boats. */
final class LakeCraft {
    private LakeCraft(){}
    private static final int[] SIDES={-1,1};
    private static final int HUB=-2;

    static void mill(LakePlot p){
        // A flat-bottomed scow. The middle thirteen frames rest on the
        // submerged sand ridge; the overhanging ends rise out of the water.
        for(int u=-6;u<=6;u++){
            int half=abs(u)==6?1:2;
            for(int v=1-half;v<=1+half;v++)p.pile(u,-1,v,DARK_OAK_PLANKS);
        }
        for(int u=-8;u<=8;u++){
            int half=abs(u)==8?1:abs(u)==7?2:3;
            for(int v=1-half;v<=1+half;v++){
                int rim=abs(v-1);
                if(rim==half)p.set(u,0,v,DARK_OAK_PLANKS);
                else p.set(u,0,v,SPRUCE_PLANKS);
            }
            for(int side:SIDES){
                int v=1+side*half;
                if(abs(u)>=7){
                    p.set(u,1,v,STRIPPED_SPRUCE_WOOD);
                    p.set(u,2,v,DARK_OAK_SLAB);
                }else if(u==-6||u==5||u==6){
                    p.set(u,1,v,STRIPPED_DARK_OAK_LOG);
                }else if(side>0||u<0&&u!=HUB){
                    p.set(u,1,v,SPRUCE_SLAB);
                }
            }
        }
        for(int end:new int[]{-8,8}){
            p.set(end,1,1,STRIPPED_DARK_OAK_LOG);
            p.set(end,2,1,end<0?DARK_OAK_SLAB:SPRUCE_LOG);
        }

        // Mill bay and low wheelhouse. A handcart-sized open doorway faces
        // the foredeck. The only light hangs from the window's oak lintel.
        for(int u:new int[]{1,5})for(int v:new int[]{-1,3})
            p.box(u,1,v,u,4,v,DARK_OAK_LOG);
        p.box(2,1,3,4,4,3,SPRUCE_PLANKS);
        p.box(2,1,-1,4,2,-1,SPRUCE_PLANKS);
        for(int u:new int[]{2,4})p.set(u,3,-1,STRIPPED_SPRUCE_LOG);
        p.bar(2,4,-1,3,true,STRIPPED_DARK_OAK_LOG);
        p.set(3,3,-1,LANTERN.defaultBlockState().setValue(HANGING,true));
        p.bar(2,2,-2,3,true,STRIPPED_SPRUCE_LOG);
        // The sill is cantilevered from the two plank courses, not the wheel.
        for(int v=0;v<=2;v++){
            if(v!=1)p.box(5,1,v,5,3,v,SPRUCE_PLANKS);
            p.set(5,4,v,SPRUCE_PLANKS);
            if(v!=1)p.box(1,1,v,1,3,v,SPRUCE_PLANKS);
            p.set(1,4,v,SPRUCE_PLANKS);
        }
        for(int v:new int[]{-1,3}){
            p.bar(2,5,v,3,true,STRIPPED_SPRUCE_LOG);
            p.set(3,6,v,DARK_OAK_LOG);
        }
        // Stepped gable with a through ridge. The west slope runs into
        // the lower cover over the shaft, well behind the wheel's rim.
        for(int v=-2;v<=4;v++){
            for(int i=0;i<3;i++){
                p.set(i,4+i,v,stair(DARK_OAK_STAIRS,Direction.EAST));
                p.set(6-i,4+i,v,stair(DARK_OAK_STAIRS,Direction.WEST));
            }
        }
        p.bar(3,7,-2,7,false,STRIPPED_SPRUCE_LOG);
        p.box(-4,1,0,-4,3,0,SPRUCE_LOG);
        p.box(-4,1,2,-4,2,2,SPRUCE_LOG);
        p.bar(-4,3,2,5,true,STRIPPED_SPRUCE_LOG);
        p.box(-4,4,0,-1,4,2,SPRUCE_SLAB);
        for(int x=-4;x<0;x++)if(x!=HUB)p.set(x,3,-1,DARK_OAK_PLANKS);
        p.set(-4,2,-1,SPRUCE_FENCE);
        p.set(-4,1,-1,SPRUCE_FENCE);
        p.set(4,1,2,HAY_BLOCK);
        p.set(4,2,2,BROWN_CARPET);

        // A broad four-spoked undershot wheel, 9 blocks across. The rim
        // is continuous in the face plane; eight floats reach towards
        // the observer and the hull. The bottom float dips into the lake.

        for(int a=-4;a<=4;a++)for(int b=-4;b<=4;b++){
            int r=a*a+b*b;
            if(r<10||r>18||a==0||b==0)continue;
            if(abs(a)==3&&abs(b)==3)p.bar(HUB+a,3+b,-5,3,false,SPRUCE_LOG);
            else p.set(HUB+a,3+b,-4,DARK_OAK_PLANKS);
        }
        for(int sign:SIDES){
            p.bar(HUB+4*sign,3,-5,3,false,SPRUCE_LOG);
            p.bar(HUB,3+4*sign,-5,3,false,SPRUCE_LOG);
            p.bar(sign<0?HUB-3:HUB+1,3,-4,3,true,STRIPPED_SPRUCE_LOG);
            for(int i=1;i<=3;i++)p.set(HUB,3+sign*i,-4,STRIPPED_SPRUCE_LOG);
        }
        // Upright bearing on deck and axle across the water gap.
        p.set(HUB,2,-2,DARK_OAK_LOG);
        p.set(HUB,1,-2,DARK_OAK_LOG);
        p.set(HUB,4,-2,DARK_OAK_SLAB);
        p.bar(HUB,3,-5,7,false,STRIPPED_OAK_LOG);
        p.set(HUB,1,1,STONE_BRICKS);
        p.set(HUB,2,1,ANDESITE);
    }

    private static BlockState stair(Block b,Direction up){
        return b.defaultBlockState().setValue(HORIZONTAL_FACING,up);
    }

    // Every straight rail touches a driven post at either end. Turns have
    // their own posts, so no diagonal joins depend on a neighbour update.
    private static final int[][] LEADS={
        {-9,-3,1},{-6,-3,0},{-6,-1,2},{-3,-1,0},{-3,1,1},{0,1,0},{0,2,1},
        {2,2,0},{2,4,1},{4,4,0},{4,2,1},{6,2,0},{6,0,1},{10,0,0},
        {10,-2,2},{13,-2,0},{13,-4,1},{15,-4,0}
    };
    static void weir(LakePlot p){
        var across=SPRUCE_FENCE.defaultBlockState().setValue(EAST,true).setValue(WEST,true);
        var along=SPRUCE_FENCE.defaultBlockState().setValue(NORTH,true).setValue(SOUTH,true);
        int[] prev=null;
        for(int[] q:LEADS){
            int u=q[0],v=q[1],cap=q[2];
            p.pile(u,cap,v,cap==2?DARK_OAK_LOG:SPRUCE_LOG);
            if(prev!=null){
                for(int x=Math.min(u,prev[0])+1;x<Math.max(u,prev[0]);x++)p.set(x,0,v,across);
                for(int z=Math.min(v,prev[1])+1;z<Math.max(v,prev[1]);z++)p.set(u,0,z,along);
            }
            prev=q;
        }
        // The two leads end at a narrow submerged catching pocket.
        p.pile(3,-1,3,SPRUCE_LOG);
        p.set(3,0,3,COMPOSTER);
        // Low work shelter at the head of the longer lead. One open bay,
        // a bait tub under the eaves and a lamp above the outer edge.
        for(int x:new int[]{-14,-10})for(int z:new int[]{-3,0})
            p.pile(x,0,z,STRIPPED_DARK_OAK_LOG);
        for(int x=-15;x<=-10;x++)for(int z=-4;z<=0;z++){
            if((x==-14||x==-10)&&(z==-3||z==0))continue;
            p.set(x,0,z,SPRUCE_PLANKS);
        }
        for(int x:new int[]{-14,-10}){
            p.box(x,1,-3,x,3,-3,STRIPPED_SPRUCE_LOG);
            p.box(x,1,0,x,2,0,STRIPPED_SPRUCE_LOG);
        }
        p.bar(-14,4,-3,5,true,DARK_OAK_LOG);
        p.bar(-14,3,0,5,true,DARK_OAK_LOG);
        p.bar(-13,1,0,3,true,STRIPPED_SPRUCE_LOG);
        p.box(-14,4,-4,-11,4,-4,SPRUCE_PLANKS);
        p.set(-15,4,-4,DARK_OAK_SLAB);
        p.set(-10,4,-4,DARK_OAK_SLAB);
        p.set(-15,4,-3,DARK_OAK_SLAB);
        p.box(-15,4,-2,-10,4,-2,SPRUCE_SLAB);
        for(int x=-15;x<=-10;x++)p.set(x,3,-1,stair(SPRUCE_STAIRS,Direction.NORTH));
        p.set(-15,3,0,DARK_OAK_SLAB);
        p.set(-11,3,-4,LANTERN.defaultBlockState().setValue(HANGING,true));
        p.set(-13,1,-2,COMPOSTER);
    }
}
