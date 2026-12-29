package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static net.minecraft.core.Direction.*;
import static cn.crownatlas.Civic.SIDES;

/** Five-by-three recesses facing the street. Furniture is grouped around
 * a task so an empty corner reads as part of a household or a trade. */
final class StreetNook {
    private StreetNook(){}
    static void paint(RelicSite s,Tradition style,CityPlan.Ward ward){
        int pick=s.roll(1,3,6,5);
        Block wood=style==Tradition.MAPLE?STRIPPED_MANGROVE_LOG:
            style==Tradition.GRAIN?STRIPPED_OAK_LOG:STRIPPED_SPRUCE_LOG;
        Block stone=StreetPaving.trim(style);
        s.pad(0,0,2,1,0,ward==CityPlan.Ward.LOW?PACKED_MUD:stone);
        // Each district keeps some common household jobs, alongside its
        // own dominant craft. The front centre always remains clear.
        if(ward==CityPlan.Ward.MANORS&&pick<4){arbour(s,style,wood);return;}
        if(ward==CityPlan.Ward.LOW&&pick<2){oven(s,stone,wood);return;}
        if(pick==4){pump(s,wood);return;}
        if(pick==3){repair(s,wood);return;}
        switch(style){
            case RED,FROST -> oven(s,stone,wood);
            case RIVER,SAND -> pump(s,wood);
            case IRON -> repair(s,wood);
            case FIR -> arbour(s,style,wood);
            case BAY,MAPLE -> line(s,style,wood);
            case GRAIN -> harvest(s,wood);
        }
    }
    private static void oven(RelicSite s,Block stone,Block wood){
        s.box(-2,1,-1,0,2,0,stone);
        s.put(-1,1,0,s.face(SMOKER,SOUTH));
        s.put(-1,2,0,SHROOMLIGHT);
        s.column(-1,-1,3,5,BRICKS);
        s.put(-1,6,-1,BRICK_SLAB);
        s.box(-2,3,0,0,3,0,BRICK_SLAB);
        s.put(-2,1,1,CRAFTING_TABLE);
        s.put(-2,2,1,CAKE);
        for(int i=1;i<=2;i++){
            s.box(i,1,-1,i,i,0,s.aligned(wood,false));
            s.put(i,3,-1,wood);s.put(i,3,0,SPRUCE_SLAB);
        }
        s.put(2,1,1,COMPOSTER);
    }
    private static void pump(RelicSite s,Block wood){
        // A working wash trough beside a covered well shaft.
        s.box(-2,1,-1,0,1,1,STONE_BRICKS);
        s.put(-1,1,0,WATER);
        for(int x=-2;x<=0;x+=2)s.column(x,0,2,4,wood);
        s.box(-2,4,0,0,4,0,s.aligned(wood,true));
        s.put(-1,3,0,CHAIN);
        s.put(-1,2,0,CAULDRON);
        s.box(-2,5,-1,0,5,1,SPRUCE_SLAB);
        s.put(1,1,-1,WATER_CAULDRON);
        s.put(2,1,-1,WATER_CAULDRON);
        s.put(2,1,0,wood);s.put(2,2,0,WHITE_CARPET);
    }
    private static void repair(RelicSite s,Block wood){
        s.box(-2,1,-1,2,1,-1,s.aligned(wood,true));
        for(int k:SIDES){
            s.column(2*k,-1,2,4,wood);
            s.put(2*k,1,0,k>0?s.face(ANVIL,EAST):s.face(GRINDSTONE,SOUTH));
        }
        s.box(-2,4,-1,2,4,-1,s.aligned(wood,true));
        for(int i=-1;i<=1;i++){
            s.put(i,2,-1,i==0?WAXED_COPPER_BLOCK:COAL_BLOCK);
            s.put(i,3,-1,IRON_BARS);
        }
        s.put(-1,1,0,SMITHING_TABLE);
        s.put(1,1,0,RAW_IRON_BLOCK);
    }
    private static void arbour(RelicSite s,Tradition style,Block wood){
        for(int k:SIDES){
            s.column(2*k,-1,1,4,wood);s.column(2*k,1,1,4,wood);
            s.put(k,1,1,STRIPPED_OAK_WOOD);
            s.put(k,2,1,k>0?POTTED_RED_TULIP:LANTERN);
        }
        for(int i=-2;i<=2;i++){
            s.box(i,4,-1,i,4,1,s.aligned(wood,false));
            if(i>-2&&i<2)s.stair(i,1,-1,SPRUCE_STAIRS,NORTH);
            Block b=style==Tradition.MAPLE?CHERRY_LEAVES:
                style==Tradition.FIR?SPRUCE_LEAVES:i==0?FLOWERING_AZALEA_LEAVES:AZALEA_LEAVES;
            s.box(i,5,-1,i,5,1,b.defaultBlockState().setValue(PERSISTENT,true));
        }
    }
    private static void line(RelicSite s,Tradition style,Block wood){
        for(int k:SIDES)s.column(k*2,-1,1,5,wood);
        s.box(-1,5,-1,1,5,-1,s.aligned(CHAIN,true));
        s.box(-1,3,-1,-1,4,-1,WHITE_WOOL);
        s.box(1,2,-1,1,4,-1,Civic.colour(style));
        s.put(-2,1,0,s.face(LOOM,SOUTH));
        s.put(2,1,0,WATER_CAULDRON);
    }
    private static void harvest(RelicSite s,Block wood){
        for(int k:SIDES)s.column(k*2,-1,1,4,wood);
        s.box(-2,4,-1,2,4,-1,s.aligned(wood,true));
        s.box(-2,4,0,2,4,0,SPRUCE_SLAB);
        s.box(-1,1,-1,1,2,-1,HAY_BLOCK);
        s.put(-2,1,0,COMPOSTER);s.put(2,1,0,PUMPKIN);
        s.put(1,1,0,MELON);s.put(-1,1,0,wood);s.put(-1,2,0,LANTERN);
    }
}
