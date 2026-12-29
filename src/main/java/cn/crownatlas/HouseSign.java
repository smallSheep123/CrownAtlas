package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.AttachFace;

import static cn.crownatlas.HouseFrame.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** The shopkeeper's right-hand corner, inside the apron. The three central
 * door lanes remain open, as does the lantern on the opposite bracket.
 * Combine shop stock with rigid hanging boards. No sign entities. */
final class HouseSign {
    private HouseSign(){}

    static void paint(HouseHall h,SettlementPlan.Use key){
        HouseFrame f=h.f;
        if(key==SettlementPlan.Use.MILL){
            // The windmill has its own three-wide lintel at V=7.
            f.put(-1,4,7,f.along);
            millstone(f,-1,3,7);
            return;
        }
        int v=h.b+h.porch;
        if(!f.hit(2,h.b+1,2,v))return;
        int u=2;
        // A full tie runs back to the facade, even below a slab canopy.
        // Keep a normal home's awning quiet and unmarked.
        if(key==SettlementPlan.Use.HOME){
            f.put(u,3,v,stair(f.stairs,f.side,true));
            return;
        }
        f.railV(u,4,h.b+1,v);
        switch(key){
            case LODGE -> {
                // End grain on the road side, with a dark iron cradle.
                f.put(u,3,v,CHAIN);
                f.put(u,2,v,axis(STRIPPED_OAK_LOG,f.front));
                f.put(u,2,v-1,axis(STRIPPED_SPRUCE_LOG,f.front));
                f.put(u,1,v,top(POLISHED_BLACKSTONE_SLAB));
            }
            case BAKE -> {
                // A brick arch with the warm light of the oven behind it.
                f.put(u,3,v,stair(BRICK_STAIRS,f.face(-1),true));
                f.put(u,2,v,f.grate);
                f.put(u,2,v-1,SHROOMLIGHT);
                f.put(u,1,v,BRICKS);
            }
            case FORGE -> {
                // An actual anvil needs a solid stump, not a hanging chain.
                f.put(u,1,v,STRIPPED_DARK_OAK_LOG);
                f.put(u,2,v,ANVIL.defaultBlockState().setValue(HORIZONTAL_FACING,f.side));
                f.put(u,3,v,CHAIN);
            }
            case WEAVE -> {
                Block dye=switch(f.tradition){
                    case RED,MAPLE -> RED_WOOL;
                    case FIR,RIVER -> CYAN_WOOL;
                    case SAND,GRAIN -> ORANGE_WOOL;
                    case IRON,FROST,BAY -> BLUE_WOOL;
                };
                f.put(u,3,v,WHITE_WOOL);
                f.put(u,2,v,dye);
                f.put(u,2,v-1,axis(STRIPPED_BIRCH_LOG,f.side));
            }
            case STABLE -> {
                // A harness on a peg above the horse trough.
                f.put(u,3,v,CHAIN);
                f.put(u,2,v,BROWN_TERRACOTTA);
                f.put(u,1,v,CAULDRON);
            }
            case BARN -> {
                f.put(u,3,v,CHAIN);
                f.put(u,2,v,axis(HAY_BLOCK,f.side));
                f.put(u,1,v,HAY_BLOCK);
            }
            case HALL -> {
                f.put(u,3,v,CHISELED_STONE_BRICKS);
                f.put(u,2,v,stair(POLISHED_ANDESITE_STAIRS,f.face(-1),true));
            }
            case BELL -> {
                f.put(u,3,v,CHAIN);
                f.put(u,2,v,GOLD_BLOCK);
                f.put(u,1,v,top(WAXED_CUT_COPPER_SLAB));
            }
            case STORE -> {
                f.put(u,3,v,CHAIN);
                f.put(u,2,v,CRAFTING_TABLE);
                f.put(u,1,v,STRIPPED_SPRUCE_LOG);
            }
            case FISH -> {
                f.put(u,3,v,CHAIN);
                f.put(u,2,v,stair(PRISMARINE_BRICK_STAIRS,f.face(-1),true));
                f.put(u,2,v-1,DARK_PRISMARINE);
                f.put(u,1,v,PRISMARINE_BRICK_SLAB);
            }
            case ACADEMY -> {
                f.put(u,3,v,CHAIN);
                f.put(u,2,v,BOOKSHELF);
                f.put(u,1,v,top(DARK_OAK_SLAB));
            }
            case ARMOURY -> {
                f.put(u,3,v,IRON_BLOCK);
                millstone(f,u,2,v);
                f.put(u,1,v,CHISELED_DEEPSLATE);
            }
            default -> f.light(u,3,v);
        }
        ShopBoard.hang(f,key,u,v);
    }

    private static void millstone(HouseFrame f,int u,int height,int v){
        f.put(u,height,v,GRINDSTONE.defaultBlockState().setValue(ATTACH_FACE,AttachFace.CEILING)
                .setValue(HORIZONTAL_FACING,f.front));
    }
}
