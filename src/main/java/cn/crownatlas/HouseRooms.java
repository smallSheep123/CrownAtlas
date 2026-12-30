package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.SettlementPlan.Use.*;

/** The middle aisle and the right-hand stair landing stay clear.
 * Fixtures are ordinary blocks. No ticking displays or inventory fillers. */
final class HouseRooms {
    private HouseRooms(){}
    private static final Block[] LINEN={RED_BED,BLUE_BED,CYAN_BED,BROWN_BED,GREEN_BED,WHITE_BED};
    private static final Block[] RUNNER={RED_CARPET,CYAN_CARPET,GREEN_CARPET,BROWN_CARPET,BLUE_CARPET};
    static void furnish(HouseHall house){
        HouseFrame f=house.f;
        int a=house.a,b=house.b;
        switch(house.use){
            case STABLE,BARN -> stalls(house);
            case FORGE -> smith(house);
            case BELL -> chapel(house);
            case HOME -> {
                if(!house.upper)beds(house,0);
                bench(f,-a+1,0,0,false);
                if(house.upper)hearth(house,-a+2,-b+1,false);
                if(!house.upper)chest(f,a-1,1,0);
                f.put(-a+1,1,-2,CRAFTING_TABLE);
                f.put(-a+1,1,2,FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,f.side));
                f.put(-a+1,1,4,waterTub());
                f.put(-a+1,1,5,barrel(f));
                f.fill(a-1,1,4,a-1,2,b-1,BOOKSHELF);
                f.put(-a+1,1,3,SPRUCE_PLANKS);
                f.put(-a+1,2,3,POTTED_BLUE_ORCHID);
            }
            case LODGE -> {
                hearth(house,-a+2,-b+1,false);
                HouseInn.taproom(house);
                if(house.upper)HouseInn.guestRooms(house);
            }
            case HALL -> {
                hearth(house,-a+2,-b+1,false);
                bench(f,-3,0,0,true);
                int v=-b+2;
                for(int k=-1;k<=a-2;k++){
                    f.put(k,1,v,STRIPPED_SPRUCE_LOG);
                    f.put(k,2,v-1,k%2==0?BOOKSHELF:f.wood);
                    f.put(k,1,v-1,SPRUCE_PLANKS);
                }
                f.put(1,2,v,FLOWER_POT);f.put(3,2,v,CAKE);f.candle(-1,2,v,3);
                f.fill(2,1,1,2,1,b-2,rail(DARK_OAK_FENCE,f.front));
                f.fill(-a+1,1,2,-a+1,3,b-2,BOOKSHELF);
                f.put(-a+1,1,b-1,CARTOGRAPHY_TABLE);
                f.put(0,2,v,LECTERN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,f.front));
                for(int i=-b+4;i<b-1;i++)f.put(0,1,i,i%4==0?YELLOW_CARPET:RED_CARPET);
            }
            case BAKE -> {
                hearth(house,-a+2,-b+1,true);
                f.fill(-a+1,1,0,-a+1,1,3,STRIPPED_OAK_LOG);
                f.put(-a+1,2,1,CAKE);f.put(-a+1,2,2,WHITE_CARPET);f.candle(-a+1,2,3,2);
                f.put(-a+1,1,4,barrel(f));f.put(a-2,1,-b+1,HAY_BLOCK);
                f.put(a-3,1,-b+1,HAY_BLOCK);
                f.put(a-3,2,-b+1,HAY_BLOCK);
                f.put(-2,1,b+1,HAY_BLOCK);
                f.put(-a+1,1,-1,CRAFTING_TABLE);
                f.put(-a+1,1,-2,waterTub());
            }
            case WEAVE -> {
                f.fill(-a+1,1,-b+1,-a+1,1,0,SPRUCE_PLANKS);
                f.put(-a+1,2,0,LOOM);f.put(-a+1,2,-1,WHITE_WOOL);
                f.put(-a+1,2,-2,f.coast?LIGHT_BLUE_WOOL:RED_WOOL);
                f.put(-a+1,2,-3,BROWN_WOOL);
                f.put(-a+2,1,0,stair(OAK_STAIRS,f.side,false));
                f.put(-2,1,2,WHITE_WOOL);f.put(-2,1,3,CYAN_WOOL);
                f.put(-a+1,1,2,waterTub());
                f.put(-a+1,1,3,barrel(f));
                if(!house.upper){
                    f.bed(a-1,1,-b+1,BLUE_BED);chest(f,a-2,1,-b+1);
                }
            }
            case FISH,STORE -> {
                int v=-b+1;
                f.fill(-a+1,1,v,-a+1,1,2,SPRUCE_PLANKS);
                for(int i=v;i<=2;i++){
                    if(i%3==0)f.put(-a+1,2,i,barrel(f));
                    else f.put(-a+1,2,i,house.use==FISH?WHITE_CARPET:BROWN_WOOL);
                }
                f.put(-a+2,1,v,barrel(f));f.put(-a+2,2,v,barrel(f));chest(f,-a+3,1,v);
                f.put(-3,1,b+1,barrel(f));f.put(-3,2,b+1,barrel(f));f.put(-2,1,b+1,barrel(f));
                if(house.use==FISH){
                    f.put(-a+1,1,3,waterTub());
                    f.put(-a+1,1,4,SMOKER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,f.side));
                    f.fill(-a+2,4,-2,-a+2,4,2,CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS,f.front.getAxis()));
                }else{
                    f.put(-a+1,1,3,CARTOGRAPHY_TABLE);
                    f.put(-a+1,1,4,CRAFTING_TABLE);
                }
            }
            default -> {}
        }
        // These two single-floor workshops have an occupied back room.
        // Do not stamp a bed over stock or a second stove in other plans.
        if(!house.upper&&(house.use==BAKE&&f.cx==18&&f.cz==-19||
                house.use==FORGE&&f.cx==-106&&f.cz==-785))f.bed(a-1,1,3-b,BROWN_BED);
        if(house.upper&&house.use!=LODGE)beds(house,5);
        if(house.use!=SettlementPlan.Use.BELL)lamp(f,0,0,1);
        if(house.upper)lamp(f,0,5,1);
    }
    static void lamp(HouseFrame f,int x,int y,int z){
        f.put(x,y+4,z,CHAIN);f.light(x,y+3,z);
    }
    static net.minecraft.world.level.block.state.BlockState barrel(HouseFrame f){
        return BARREL.defaultBlockState().setValue(BlockStateProperties.FACING,f.front);
    }
    private static net.minecraft.world.level.block.state.BlockState waterTub(){
        return WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3);
    }
    static void chest(HouseFrame f,int u,int y,int v){
        f.put(u,y,v,CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,f.front));
    }
    static void bench(HouseFrame f,int x,int y,int z,boolean longTable){
        int span=longTable?2:1;
        for(int i=-span;i<=span;i++){
            f.put(x,y+1,z+i,Math.abs(i)==span?STRIPPED_OAK_LOG.defaultBlockState():top(OAK_SLAB));
            if(i%2==0||!longTable){
                f.put(x+1,y+1,z+i,stair(SPRUCE_STAIRS,f.side,false));
                if(longTable)f.put(x-1,y+1,z+i,stair(SPRUCE_STAIRS,f.edge(-1),false));
            }
        }
        f.candle(x,y+2,z,2);
        f.put(x,y+2,z+span,longTable?CAKE:WHITE_CARPET);
        f.put(x,y+2,z-span,WHITE_CARPET);
    }
    private static void beds(HouseHall house,int y){
        HouseFrame f=house.f;
        int a=house.a,b=house.b;
        boolean chimney=house.use==HALL||house.use==BAKE||house.use==HOME&&house.upper;
        int start=chimney?-a+4:-a+1;
        for(int k=start;k<=(house.upper?a-4:a-2);k+=3){
            int v=-b+1;
            f.bed(k,y+1,v,LINEN[f.dice(k,0,LINEN.length)]);
            f.put(k+1,y+1,v,f.wood);
            if(k==start)f.candle(k+1,y+2,v,1);else f.put(k+1,y+2,v,POTTED_FERN);
            if(k+2<=a-3){
                f.fill(k+2,y+1,v,k+2,y+3,v+1,f.wood);
                f.upright(k+2,house.upper?Math.min(-4,v+2):v+2,y+1,y+4);
            }
        }
        int x=-a+1;
        if(y>0){
            f.fill(x,y+1,0,x,y+2,1,BOOKSHELF);
            chest(f,x,y+1,2);
            f.put(x,y+1,3,CRAFTING_TABLE);
            if(house.use==HALL){
                f.bed(x+2,y+1,1,RED_BED);
                f.bed(x+2,y+1,4,GREEN_BED);
                f.upright(x+3,3,y+1,y+4);
            }
        }
        Block rug=RUNNER[f.dice(y,19,RUNNER.length)];
        for(int i=0;i<=b-2;i++)for(int j=-1;j<=1;j++){
            f.put(j,y+1,i,(i==0||i==b-2)&&j!=0?WHITE_CARPET:rug);
        }
    }
    private static void hearth(HouseHall house,int x,int v,boolean kiln){
        var f=house.f;
        Block shell=kiln?BRICKS:STONE_BRICKS;
        int roof=house.roofY(x,v)+(house.use==FORGE?4:0);
        f.fill(x-1,1,v-1,x+1,3,v+1,shell);
        Block appliance=switch(house.use){
            case FORGE -> BLAST_FURNACE;
            case BAKE,LODGE -> SMOKER;
            default -> FURNACE;
        };
        f.put(x,1,v+1,appliance.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,f.front));
        f.put(x,2,v+1,f.grate);
        f.put(x,1,v,OCHRE_FROGLIGHT);f.put(x,2,v,SHROOMLIGHT);
        f.put(x,3,v+1,kiln?CHISELED_STONE_BRICKS:POLISHED_ANDESITE);
        f.fill(x-1,4,v,x+1,4,v,shell);
        f.fill(x,4,v,x,roof+2,v,shell);
        f.fill(x,roof-1,v,x,roof+2,v-1,shell);
        f.fill(x,roof+3,v-1,x,roof+3,v,STONE_BRICK_SLAB);
        f.put(x,roof+3,v,BRICKS);
        f.put(x,roof+4,v,FLOWER_POT);
    }
    private static void smith(HouseHall h){
        var f=h.f;
        hearth(h,2,-h.b+1,true);
        f.fill(-h.a+1,1,-3,-h.a+1,1,2,STRIPPED_OAK_LOG);
        f.put(-h.a+1,2,-2,SMITHING_TABLE);
        f.put(-h.a+1,2,0,POLISHED_BLACKSTONE);
        f.put(-h.a+1,2,2,IRON_BARS);
        f.put(-3,1,h.b+2,ANVIL.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,f.side));
        f.put(-4,1,h.b+2,waterTub());
        f.put(3,1,h.b+1,SMITHING_TABLE);
        f.put(4,1,h.b+2,COAL_BLOCK);
        f.put(4,1,h.b+1,COAL_BLOCK);
        f.put(4,2,h.b+1,COAL_BLOCK);
        f.put(3,1,h.b+Math.min(3,h.porch),GRINDSTONE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,f.front));
        f.put(-2,1,0,CHIPPED_ANVIL);
        // Clear the headroom above the last rising step at a forge.
        f.light(f.ward==null?0:-3,3,h.b+h.porch);
    }
    private static void stalls(HouseHall h){
        var f=h.f;
        for(int i:HouseHall.BOTH){
            if(i>0&&h.upper)continue;
            int edge=i*(h.a-3);
            for(int v=-h.b+4;v<=h.b-2;v+=4){
                f.fill(edge,1,v,(h.a-1)*i,1,v,rail(SPRUCE_FENCE,f.side));
                f.upright(edge,v,1,4);
                f.put(i*(h.a-1),1,v-1,HAY_BLOCK);
                f.put(i*(h.a-1),1,v-2,HAY_BLOCK);
                f.put(i*(h.a-1),2,v-2,HAY_BLOCK);
                f.put(edge,1,v-2,rail(SPRUCE_FENCE,f.front));
                f.put(edge,1,v-1,rail(SPRUCE_FENCE,f.front));
            }
        }
        f.put(1,1,-h.b+1,waterTub());f.put(-1,1,-h.b+1,barrel(f));
        f.put(-h.a+1,1,-h.b+1,h.use==BARN?COMPOSTER:CRAFTING_TABLE);
        f.put(-3,1,h.b+1,HAY_BLOCK);f.put(-3,2,h.b+1,HAY_BLOCK);
        f.put(3,1,h.b+1,waterTub());
    }
    private static void chapel(HouseHall h){
        var f=h.f;
        for(int i:HouseHall.BOTH){
            for(int v=-h.b+5;v<h.b-1;v+=3){
                f.fill(i*2,1,v,i*(h.a-2),1,v,stair(SPRUCE_STAIRS,f.front,false));
                f.upright(i*(h.a-1),v,1,5);
                f.put(i*(h.a-1),3,v+1,flap(SPRUCE_TRAPDOOR,f.front));
                f.light(i*3,4,v);
            }
            f.put(i*2,1,1-h.b,CHISELED_STONE_BRICKS);
            f.candle(i*2,2,1-h.b,4);
        }
        f.fill(-1,1,2-h.b,1,1,2-h.b,POLISHED_DIORITE);
        f.put(0,2,2-h.b,LECTERN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,f.front));
        f.fill(0,1,-h.b+4,0,1,h.b-1,RED_CARPET);
    }
}
