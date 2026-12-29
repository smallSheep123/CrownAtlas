package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Fixed navigation marks. All positions refer to the water surface at 63.
 * The red daymark is a flat square, the green a taper. River lights use
 * one drum, the offshore turning light two. No fluid sources, block entities
 * or neighbour writes are required. The footprint is a true radius of four. */
final class ChannelMarks {
    private ChannelMarks(){}
    private static final int SEA=63;
    static void paint(Painter p,int cx,int cz,int kind,int variant){
        int r=kind<2?1:4;
        if(!p.intersects(cx-r,cz-r,cx+r,cz+r))return;
        if(kind==0||kind==1)buoy(p,cx,cz,kind==0);
        if(kind==2||kind==3)tower(p,cx,cz,kind==3,variant);
    }

    private static void buoy(Painter p,int cx,int cz,boolean red){
        // One vertical, waterlogged chain to an embedded anchor stone.
        if(p.intersects(cx,cz,cx,cz)){
            int bottom=p.cell(cx,cz).bed();
            p.set(cx,bottom,cz,CHISELED_STONE_BRICKS);
            if(bottom+1<SEA)p.box(cx,bottom+1,cz,cx,SEA-1,cz,
                CHAIN.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,true));
        }
        Block paint=red?RED_CONCRETE:GREEN_CONCRETE;
        Block pane=red?RED_STAINED_GLASS:LIME_STAINED_GLASS;
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            int x=cx+i,z=cz+j,d=i*i+j*j;
            if(d==2){
                // Leave the four corners of the waterline open.
                if(red)p.set(x,SEA+4,z,paint);
                continue;
            }
            p.set(x,SEA,z,DARK_OAK_WOOD);
            p.set(x,SEA+1,z,d==0?STRIPPED_SPRUCE_LOG:paint);
            if(d==0){
                p.set(x,SEA+2,z,WAXED_CUT_COPPER);
                p.set(x,SEA+3,z,red?SHROOMLIGHT:VERDANT_FROGLIGHT);
            }else{
                p.set(x,SEA+2,z,red?RED_TERRACOTTA:LIME_TERRACOTTA);
                p.set(x,SEA+3,z,pane);
            }
            p.set(x,SEA+4,z,paint);
        }
        if(!red)p.set(cx,SEA+5,cz,GREEN_CONCRETE);
        p.set(cx,SEA+(red?5:6),cz,LANTERN);
    }

    private static void tower(Painter p,int cx,int cz,boolean sea,int variant){
        final int deck=sea?79:73;
        // Use a deep central caisson and four narrow outer fenders. The
        // approach ledge is flush with the sea on the south, then steps up
        // into a three-wide entrance. A swimmer can board it unaided.
        for(int i=-3;i<=3;i++)for(int j=-3;j<=4;j++){
            int d=i*i+j*j,x=cx+i,z=cz+j;
            if(!p.intersects(x,z,x,z))continue;
            boolean fender=abs(i)==2&&abs(j)==3;
            if(d>10&&!fender&&!(i==0&&j==4))continue;
            if(d<=2||d==4||fender){
                int y=p.cell(x,z).bed();
                if(y<=SEA-2)p.box(x,y,z,x,SEA-2,z,fender?DARK_OAK_LOG:STONE_BRICKS);
                if(y<SEA-2)p.set(x,y,z,COBBLESTONE);
            }
            if(d<=8||fender)p.set(x,SEA-1,z,fender?DARK_OAK_LOG:POLISHED_ANDESITE);
            p.set(x,SEA,z,j>=3?SPRUCE_PLANKS:STONE_BRICKS);
            if(j==4)continue;
            if(fender){
                p.set(x,SEA+1,z,STRIPPED_DARK_OAK_LOG);
                p.set(x,SEA+2,z,j>0?LANTERN:STONE_BRICK_SLAB);
            }else if(j==3){
                p.set(x,SEA+1,z,SPRUCE_STAIRS.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING,NORTH));
            }else p.set(x,SEA+1,z,d>4?POLISHED_ANDESITE:STONE_BRICKS);
        }
        boolean port=(variant&1)==0;
        Block band=sea?POLISHED_BLACKSTONE:port?RED_TERRACOTTA:GREEN_TERRACOTTA;
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            int x=cx+i,z=cz+j;
            if(!p.intersects(x,z,x,z))continue;
            boolean shell=max(abs(i),abs(j))==2;
            if(!shell){
                if(sea)p.set(x,71,z,SPRUCE_PLANKS);
                continue;
            }
            for(int y=65;y<deck;y++){
                if(j==2&&abs(i)<2&&y<=68-abs(i))continue;
                boolean stripe=y==69||y==70||sea&&(y==75||y==76);
                Block material=stripe?band:y==65||y==deck-1?POLISHED_ANDESITE:
                    abs(i*j)==4?SMOOTH_SANDSTONE:CALCITE;
                if(abs(i)==2&&j==0&&(y==67||sea&&y==73))material=OCHRE_FROGLIGHT;
                if(j==2&&y==69-abs(i)&&abs(i)<2)material=CHISELED_STONE_BRICKS;
                p.set(x,y,z,material);
            }
        }

        // The ladder runs through every platform. Keep both the top rung
        // and its backing clear of the projecting gallery and lamp cage.
        for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++){
            int d=i*i+j*j,x=cx+i,z=cz+j;
            if(d>13||!p.intersects(x,z,x,z))continue;
            p.set(x,deck,z,d>=9?STRIPPED_DARK_OAK_LOG:SPRUCE_PLANKS);
            if(d>=9){
                p.set(x,deck+1,z,d==13?STRIPPED_SPRUCE_LOG:SPRUCE_SLAB);
                if(i*j==0||d==13)p.set(x,deck-1,z,STRIPPED_SPRUCE_LOG);
            }
            int top=deck+(sea?9:6);
            if(d==8)p.box(x,deck+1,z,x,top-1,z,STRIPPED_DARK_OAK_LOG);
            if(d<=2){
                drum(p,x,z,d,deck+3,sea);
                if(sea)drum(p,x,z,d,deck+6,true);
                p.set(x,top,z,WAXED_EXPOSED_CUT_COPPER);
            }
            int ring=max(abs(i),abs(j)),h=top+3-ring;
            Block tile=sea?DEEPSLATE_TILES:WAXED_WEATHERED_CUT_COPPER;
            p.set(x,h-1,z,ring==3?STRIPPED_SPRUCE_LOG:tile);
            p.set(x,h,z,ring==0?WAXED_CUT_COPPER:tile);
        }
        p.set(cx,deck+1,cz-2,CHISELED_STONE_BRICKS);
        p.box(cx,65,cz-1,cx,deck+1,cz-1,LADDER.defaultBlockState()
            .setValue(BlockStateProperties.HORIZONTAL_FACING,SOUTH));
        if(sea){
            p.set(cx,deck+13,cz,IRON_BARS);
            p.set(cx,deck+14,cz,RAW_GOLD_BLOCK);
        }
    }
    private static void drum(Painter p,int x,int z,int d,int base,boolean sea){
        // An amber or white lens at every cardinal bearing. The landing
        // beneath it has exactly two unobstructed blocks of headroom.
        p.set(x,base,z,WAXED_CUT_COPPER);
        p.set(x,base+1,z,d==0?(sea?SEA_LANTERN:OCHRE_FROGLIGHT):
            d==1?(sea?WHITE_STAINED_GLASS:YELLOW_STAINED_GLASS):WAXED_EXPOSED_CUT_COPPER);
        p.set(x,base+2,z,WAXED_CUT_COPPER);
    }
}
