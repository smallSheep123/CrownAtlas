package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LayeredCauldronBlock;

import static cn.crownatlas.HouseFrame.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Public halls in the large cities. The right-hand stair and its two
 * landings are kept free on every floor. All fixtures use vanilla blocks. */
final class HouseGuild {
    private HouseGuild(){}

    static void furnish(HouseHall h,boolean academy){
        HouseFrame f=h.f;
        // Paired reading bays with tall leaded lights, or a fortified
        // front with arrow loops. Both keep the centre balcony clear.
        for(int signSide:HouseHall.BOTH){
            int u=signSide*(h.a-2),v=h.b+1;
            Block surround=academy?f.trim:POLISHED_DEEPSLATE;
            for(int dx=-1;dx<=1;dx++){
                int at=u+dx;
                f.fill(at,0,v,at,1,v,surround);
                for(int y=2;y<h.eave-1;y++){
                    boolean opening=y%5>=2&&y%5<=3;
                    if(academy&&opening){
                        f.put(at,y,v,dx==0?YELLOW_STAINED_GLASS:LIGHT_BLUE_STAINED_GLASS);
                        f.put(at,y,h.b,dx==0?GLASS:SMOOTH_QUARTZ);
                    }else if(!academy&&opening&&dx==0){
                        f.put(at,y,v,f.grate);f.put(at,y,h.b,GRAY_STAINED_GLASS);
                    }else f.put(at,y,v,y%5==0?f.trim:academy?CALCITE:DEEPSLATE_BRICKS);
                }
                f.put(at,h.eave-1,v,surround);
                if(dx!=0){
                    f.fill(at,0,v+1,at,4,v+1,surround);
                    f.put(at,5,v+1,academy?CHISELED_QUARTZ_BLOCK:CHISELED_DEEPSLATE);
                    f.put(at,6,v+1,LANTERN);
                }
            }
        }
        // A guild mark under the balcony, within the existing porch paving.
        int sign=h.b+h.porch-1;
        f.put(2,1,sign,academy?POLISHED_DIORITE:POLISHED_DEEPSLATE);
        if(academy){
            f.put(2,2,sign,BOOKSHELF);
            f.put(2,3,sign,LECTERN.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
            readingRoom(h);
            if(h.upper)library(h);
        }else{
            f.put(2,2,sign,ANVIL.defaultBlockState().setValue(HORIZONTAL_FACING,f.side));
            foundry(h);
            if(h.upper)armoury(h);
        }
        if(h.third)loft(h,academy);
        for(int y=0;y<h.eave;y+=5){
            HouseRooms.lamp(f,1,y,3);
            HouseRooms.lamp(f,2,y,-3);
            HouseRooms.lamp(f,-4,y,2);
        }
    }

    private static void readingRoom(HouseHall h){
        HouseFrame f=h.f;
        int rear=2-h.b;
        f.fill(-3,1,rear,3,1,rear,f.wood);
        f.put(-2,1,rear,CARTOGRAPHY_TABLE);
        f.put(2,1,rear,CRAFTING_TABLE);
        f.put(0,1,rear+1,LECTERN.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        f.candle(-3,2,rear,3);
        f.put(3,2,rear,POTTED_FERN);
        for(int s:HouseHall.BOTH){
            int u=s*2;
            f.fill(u,1,-1,u,1,2,top(f.slab));
            for(int z:new int[]{-1,1}){
                f.put(u+s,1,z,stair(f.stairs,f.edge(s),false));
                f.put(u,2,z,WHITE_CARPET);
            }
            f.candle(u,2,2,2);
        }
        int west=2-h.a;
        f.fill(west,1,-2,west,3,2,BOOKSHELF);
        for(int s:HouseHall.BOTH)f.upright(west,s*3,1,4);
        for(int z=rear+2;z<h.b;z++)f.put(0,1,z,z%4==0?YELLOW_CARPET:BLUE_CARPET);
    }

    private static void library(HouseHall h){
        HouseFrame f=h.f;
        // Three banks of books with two clear air layers in the gap.
        // The southern side stays open to the aisle from the stairs.
        f.put(-1,6,-1,ENCHANTING_TABLE);
        f.fill(-3,6,-3,1,8,-3,BOOKSHELF);
        for(int u:new int[]{-3,1}){
            f.fill(u,6,-2,u,7,0,BOOKSHELF);
            f.fill(u,8,-2,u,8,0,top(f.slab));
            f.upright(u,1,6,7);
            f.candle(u,8,1,3);
        }
        f.fill(-2,6,2,0,6,4,BLUE_CARPET);
        f.put(-1,6,3,YELLOW_CARPET);
        // Empty, accessible shelves for player-written books.
        f.fill(-3,6,5,-3,7,5,CHISELED_BOOKSHELF.defaultBlockState().setValue(HORIZONTAL_FACING,f.side));
        f.put(-4,6,5,BOOKSHELF);
        f.put(-4,7,5,LANTERN);
        f.put(2,6,5,CARTOGRAPHY_TABLE);
    }

    private static void foundry(HouseHall h){
        HouseFrame f=h.f;
        int v=2-h.b;
        f.fill(-4,0,v,3,0,2,POLISHED_ANDESITE);
        // Double hearth, masonry lintel, and a cold quench trough.
        f.fill(-4,1,v,-1,4,v,BRICKS);
        for(int u:new int[]{-3,-2}){
            f.put(u,1,v,BLAST_FURNACE.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
            f.put(u,2,v,f.grate);
            f.put(u,2,v-1,SHROOMLIGHT);
            f.put(u,3,v,CHISELED_STONE_BRICKS);
        }
        f.put(-4,1,v+1,COAL_BLOCK);
        f.put(-4,2,v+1,COAL_BLOCK);
        f.put(1,1,v,SMITHING_TABLE);
        f.put(2,1,v,CRAFTING_TABLE);
        f.put(3,1,v,FURNACE.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        f.put(-2,1,-1,ANVIL.defaultBlockState().setValue(HORIZONTAL_FACING,f.side));
        f.put(-3,1,1,WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3));
        f.put(2,1,-1,GRINDSTONE.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        f.put(2,1,1,STONECUTTER.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        f.fill(2-h.a,1,3,-2,1,3,f.wood);
        f.put(-2,2,3,LANTERN);
        f.put(-4,2,3,BARREL.defaultBlockState().setValue(FACING,f.front));
    }

    private static void armoury(HouseHall h){
        HouseFrame f=h.f;
        int v=2-h.b;
        // Accessible equipment lockers behind an iron screen.
        for(int u=-4;u<=2;u++){
            if(u%3==0)f.upright(u,v,6,9);
            else f.fill(u,6,v,u,7,v,BARREL.defaultBlockState().setValue(FACING,f.front));
        }
        f.fill(-4,6,-2,-2,7,-2,f.grate);
        f.upright(-1,-2,6,9);
        f.put(-3,6,0,SMITHING_TABLE);
        f.put(-2,6,0,ANVIL.defaultBlockState().setValue(HORIZONTAL_FACING,f.side));
        f.put(2,6,-1,GRINDSTONE.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        f.put(2,6,1,CRAFTING_TABLE);
        f.fill(-4,6,3,-2,6,3,f.wood);
        f.put(-3,7,3,LECTERN.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        f.candle(-2,7,3,2);
        f.fill(0,6,-2,0,6,h.b-2,RED_CARPET);
    }

    private static void loft(HouseHall h,boolean academy){
        HouseFrame f=h.f;
        int back=2-h.b;
        // The top floor is a map studio or the fletchers' workshop.
        for(int x=-3;x<=3;x+=3){
            f.put(x,11,back,academy?CARTOGRAPHY_TABLE:FLETCHING_TABLE);
            f.put(x+1,11,back,f.wood);
            if(x==0)f.candle(x+1,12,back,2);
            else f.put(x+1,12,back,BARREL.defaultBlockState().setValue(FACING,f.front));
        }
        for(int x:new int[]{-2,1}){
            f.fill(x,11,-1,x,11,2,top(f.slab));
            f.put(x,12,0,academy?WHITE_CARPET:LIGHT_GRAY_CARPET);
            f.put(x,11,3,stair(f.stairs,f.front,false));
        }
        if(academy){
            f.fill(-5,11,-2,-5,13,1,BOOKSHELF);
            f.put(-4,11,3,LECTERN.defaultBlockState().setValue(HORIZONTAL_FACING,f.side));
        }else{
            f.fill(-5,11,-2,-5,12,1,HAY_BLOCK);
            f.put(-4,12,-1,TARGET);
            f.put(-4,11,3,CRAFTING_TABLE);
        }
    }
}
