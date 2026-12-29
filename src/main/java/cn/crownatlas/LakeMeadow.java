package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Relief.hash;
import static java.lang.Math.*;

final class LakeMeadow {
    private LakeMeadow(){}

    static void willow(LakePlot p){
        // The trunk bends in two places. Each fork is face connected back
        // to the stump. Broad overlapping crowns end in thin hanging twigs.
        crown(p,4,10,-2,4,3,401);
        crown(p,-2,10,-3,4,4,731);
        crown(p,-5,8,2,4,3,93);
        crown(p,1,11,3,5,4,721);
        crown(p,1,12,0,4,4,429);
        for(int[] root:new int[][]{{-3,0},{-2,-1},{-2,1},{-1,0},{-3,-1}})
            p.box(root[0],1,root[1],root[0],3,root[1],MANGROVE_ROOTS);
        p.box(-2,1,0,-2,5,0,OAK_LOG);
        p.box(-1,3,0,-1,6,0,OAK_LOG);
        p.bar(-3,5,0,4,true,OAK_LOG);
        p.box(0,6,0,0,9,0,OAK_LOG);
        p.bar(0,9,0,3,true,OAK_LOG);
        p.box(1,9,0,1,12,0,OAK_LOG);
        p.bar(0,8,0,4,false,OAK_LOG);
        p.box(0,9,3,0,11,3,OAK_LOG);
        p.bar(0,7,0,4,true,OAK_LOG);
        p.bar(3,7,-2,3,false,OAK_LOG);
        p.box(3,8,-2,3,10,-2,OAK_LOG);
        p.bar(-2,6,-3,4,false,OAK_LOG);
        p.box(-2,7,-3,-2,10,-3,OAK_LOG);
        p.bar(-5,5,0,3,true,OAK_LOG);
        p.bar(-5,6,0,3,false,OAK_LOG);
        p.box(-5,7,2,-5,8,2,OAK_LOG);
        // A low landing for a fisherman. No barrel or extra boat supply.
        for(int u=0;u<=3;u++){
            p.pile(u,1,-4,STRIPPED_SPRUCE_LOG);
            p.pile(u,1,-5,SPRUCE_PLANKS);
        }
        p.pile(3,3,-5,SPRUCE_LOG);
        p.set(3,4,-5,LANTERN);
        p.set(0,2,-4,OAK_SLAB);
    }

    private static void crown(LakePlot p,int x,int y,int z,int a,int b,int seed){
        for(int i=-a;i<=a;i++)for(int j=-b;j<=b;j++){
            int h=hash(seed,i,j);
            double r=hypot(i/(double)a,j/(double)b);
            if(r>1.0||r>.81&&(h&7)==0)continue;
            int top=y+(r<.73?1:0)+(r<.43?1:0);
            int low=y-1-((h>>>4)&1);
            if(r>.69&&(h&3)!=0)low=max(3,low-1-((h>>>6)&3));
            for(int k=low;k<=top;k++){
                Block leaf=k<y-2?MANGROVE_LEAVES:OAK_LEAVES;
                p.set(x+i,k,z+j,leaf.defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true));
            }
        }
    }

    static void bundles(LakePlot p){
        // Straw is stored on raised timber over the mud.
        stack(p,-5,1,5,4,3);
        stack(p,1,3,4,3,2);
        stack(p,6,-1,3,3,1);
        p.pile(0,1,-2,PACKED_MUD);
        p.set(0,2,-2,CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT,false));
        p.pile(2,1,-3,OAK_LOG);
        p.set(2,2,-3,CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES,2)
                .setValue(BlockStateProperties.LIT,true));
        p.pile(-1,1,-3,MUD_BRICKS);
        p.set(-1,2,-3,COMPOSTER);
        for(int j=-5;j<=-2;j++){
            p.pile(-4,1,j,OAK_PLANKS);
            p.pile(-5,1,j,STRIPPED_SPRUCE_LOG);
        }
    }
    private static void stack(LakePlot p,int x,int z,int width,int depth,int n){
        for(int i=0;i<width;i++)for(int j=0;j<depth;j++){
            int u=x+i-width/2,v=z+j-depth/2;
            int h=2+n+(i>0&&i+1<width&&j+1<depth?1:0);
            p.pile(u,1,v,STRIPPED_OAK_LOG);
            p.box(u,2,v,u,h-1,v,HAY_BLOCK);
            var axis=(i&1)==0?Direction.Axis.X:Direction.Axis.Z;
            p.set(u,h,v,HAY_BLOCK.defaultBlockState().setValue(BlockStateProperties.AXIS,axis));
            if(j==0&&(i==0||i+1==width))p.pile(u,h-1,v-1,DARK_OAK_LOG);
        }
    }
    static void lilies(LakePlot p){
        // Coppice stump with the snapped limb now lying across the islet.
        p.pile(-6,4,0,OAK_LOG);
        p.pile(-5,1,0,ROOTED_DIRT);
        p.pile(0,0,-1,MANGROVE_ROOTS);
        p.pile(5,0,-1,MANGROVE_ROOTS);
        p.bar(-5,2,0,3,true,OAK_LOG);
        p.bar(-3,1,0,3,true,OAK_LOG);
        p.bar(-1,1,-1,2,false,OAK_LOG);
        p.bar(0,1,-1,7,true,STRIPPED_OAK_LOG);
        p.set(2,2,-1,OAK_LOG);
        p.bar(4,1,-2,2,true,OAK_LOG);
        p.bar(6,0,-1,3,true,STRIPPED_OAK_LOG);
    }
    static void pebbles(LakePlot p){
        for(int[] q:new int[][]{{-7,1,2},{-6,1,1},{-3,0,1},{2,0,3},{3,0,2},{2,1,2},{9,-1,1}}){
            int u=q[0],v=q[1],cap=q[2];
            p.pile(u,cap-1,v,ANDESITE);
            p.set(u,cap,v,cap==3?TUFF:ANDESITE_SLAB);
        }
    }
}
