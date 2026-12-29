package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE;
import static net.minecraft.world.level.block.state.properties.AttachFace.FLOOR;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.core.Direction.*;

/**
 * Domestic outbuildings, not street furniture. Local +Z faces the lane.
 * A is 5 by 3 about the origin, B is 3 by 2 with its front at z=0.
 * The two approach files (-1,0) stay open. No pads, block entities,
 * fluid placement, random ticks or clearing of neighbouring columns.
 */
final class YardAnnex {
    private YardAnnex(){}

    static void paint(RelicSite s,Tradition style,CityPlan.Ward ward,SettlementPlan.Use home,boolean large){
        int r=large?2:1;
        if(s.x1>r||s.x2< -r||s.z1>(large?1:0)||s.z2< -1)return;
        new Frame(s,style,ward==CityPlan.Ward.LOW).build(YardTrade.choose(s.variant,style,ward,home,large));
    }

    private static final class Frame {
        private final RelicSite s;
        private final Block timber,base,boards,dye,pole;
        private final boolean poor,reverse;
        Frame(RelicSite s,Tradition t,boolean poor){
            this.s=s;this.poor=poor;reverse=(s.variant&16)!=0;
            timber=switch(t){
                case MAPLE,BAY -> STRIPPED_MANGROVE_LOG;
                case GRAIN,SAND -> STRIPPED_OAK_LOG;
                case FROST,FIR,RIVER -> SPRUCE_LOG;
                default -> DARK_OAK_LOG;
            };
            pole=switch(t){
                case MAPLE,BAY -> MANGROVE_FENCE;
                case GRAIN,SAND -> OAK_FENCE;
                case IRON,RED -> DARK_OAK_FENCE;
                default -> SPRUCE_FENCE;
            };
            boards=switch(t){
                case MAPLE,BAY -> MANGROVE_PLANKS;
                case GRAIN,SAND -> OAK_PLANKS;
                case IRON,RED -> DARK_OAK_PLANKS;
                default -> SPRUCE_PLANKS;
            };
            base=switch(t){
                case IRON -> COBBLED_DEEPSLATE;
                case RED -> BRICKS;
                case SAND,BAY -> CUT_SANDSTONE;
                case FIR -> POLISHED_DIORITE;
                case GRAIN,MAPLE -> MUD_BRICKS;
                default -> ANDESITE;
            };
            dye=switch(t){
                case RIVER -> CYAN_WOOL;
                case GRAIN -> YELLOW_WOOL;
                case FIR -> GREEN_WOOL;
                case FROST -> BLUE_WOOL;
                case BAY -> LIGHT_BLUE_WOOL;
                case SAND -> ORANGE_WOOL;
                case IRON -> GRAY_WOOL;
                case MAPLE -> BROWN_WOOL;
                default -> RED_WOOL;
            };
        }

        void build(YardTrade kind){
            switch(kind){
                case POTTERY -> pottery();
                case BRINERY -> brinery();
                case WAX_SHED -> wax();
                case BLOOMERY -> bloomery();
                case WOODSHED -> woodshed();
                case OIL_PRESS -> press();
                case SPICE_MILL -> spice();
                case PAPER_SHED -> paper();
                case GRAIN_CRIB -> grain();
                case FELTING -> felt();
                case HARNESS -> harness();
                case JOINERY -> joinery();
                default -> bench(kind);
            }
        }

        // Joinery shares a fixed datum. Each foot and free-standing prop
        // uses its own terrain column, including on a one-block crossfall.
        private void foot(int x,int z,int y,Block b){
            if(s.owns(x,z))s.column(x,z,s.ground(x,z)+1,y,b);
        }
        private void loose(int x,int z,Block b){
            if(s.owns(x,z))s.put(x,s.ground(x,z)+1,z,b);
        }
        private void pair(int x,int z,Block b,Block cap){
            if(!s.owns(x,z))return;
            int y=s.ground(x,z)+1;
            s.put(x,y,z,b);s.put(x,y+1,z,cap);
        }
        private void tie(int first,int last,int y,int z){
            s.box(first,y,z,last,y,z,s.aligned(timber,true));
        }
        private void arm(int x,int y,int first,int last){
            s.box(x,y,first,x,y,last,s.aligned(timber,false));
        }
        private void course(int x,int y,Block b){
            s.box(x,y,-1,x,y,1,b);
        }
        private void roof(int x,int y,Block b,boolean slopeRight){
            s.box(x,y,-1,x,y,1,s.face(b,slopeRight?EAST:WEST));
        }

        // Tapered updraft clay kiln and a two-level drying shelf.
        private void pottery(){
            for(int x=1;x<=2;x++){
                foot(x,-1,3,BRICKS);
                foot(x,0,2,x==1?BLACKSTONE:RED_TERRACOTTA);
                s.put(x,3,0,BRICKS);
                s.stair(x,4,0,BRICK_STAIRS,NORTH);
            }
            int vent=reverse?1:2;
            s.put(3-vent,4,-1,BRICK_SLAB);
            s.put(vent,4,-1,BRICKS);
            s.put(vent,5,-1,BRICK_WALL);
            s.put(1,2,1,IRON_BARS);
            foot(1,1,1,base);
            foot(2,1,2,base);
            s.put(2,3,1,FLOWER_POT);
            foot(-2,-1,4,timber); foot(0,-1,4,timber);
            s.put(-1,4,-1,fired());
            s.box(-2,5,-1,0,5,0,BRICK_SLAB);
            foot(-1,-1,2,CLAY);s.put(-1,3,-1,FLOWER_POT);
            pair(-2,0,boards,fired());
        }
        private Block fired(){return poor?TERRACOTTA:s.roll(2,3,4,2)==0?RED_TERRACOTTA:ORANGE_TERRACOTTA;}

        // Low skinning board under a deep one-way fish-curing rack.
        private void brinery(){
            for(int x=-2;x<=2;x+=4){
                foot(x,-1,4,timber);foot(x,1,3,pole);
                arm(x,4,0,1);
            }
            tie(-1,1,4,1);tie(-2,2,5,-1);
            s.box(-2,5,0,2,5,0,boards);
            s.box(-2,5,1,2,5,1,s.face(SPRUCE_STAIRS,NORTH));
            s.box(-1,4,-1,1,4,-1,s.aligned(CHAIN,true));
            for(int x=-1;x<=1;x++){
                s.put(x,3,-1,x==0?WAXED_CUT_COPPER:POLISHED_DIORITE);
                s.put(x,2,-1,x==0?DIORITE_WALL:ANDESITE_WALL);
            }
            loose(-2,0,WATER_CAULDRON);
            pair(2,0,boards,CALCITE);
            s.hang(1,3,1);
        }

        // Wax combs under a steep, off-centre copper hood. Solid comb
        // blocks are deliberately used in place of living hives.
        private void wax(){
            foot(-2,-1,3,timber);foot(0,-1,3,pole);
            foot(-2,1,3,pole);
            arm(-2,4,-1,1);arm(0,4,-1,1);arm(-1,5,-1,1);
            s.put(-1,4,-1,boards);s.put(-1,4,1,boards);
            roof(-2,5,WAXED_OXIDIZED_CUT_COPPER_STAIRS,true);
            roof(0,5,WAXED_OXIDIZED_CUT_COPPER_STAIRS,false);
            course(-1,6,WAXED_OXIDIZED_CUT_COPPER_SLAB);
            foot(-1,-1,2,HONEYCOMB_BLOCK);s.put(-1,3,-1,SPRUCE_SLAB);
            pair(-2,0,boards,HONEYCOMB_BLOCK);
            for(int x=1;x<=2;x++){
                foot(x,-1,x+1,boards);
                s.put(x,x+2,-1,HONEYCOMB_BLOCK);
                s.put(x,x+3,-1,SPRUCE_SLAB);
            }
            pair(2,0,timber,LANTERN);
        }

        // High slag stack, cold hearth and a cantilevered bellows arm.
        private void bloomery(){
            for(int x=1;x<=2;x++){
                foot(x,-1,4,DEEPSLATE_BRICKS);
                foot(x,0,3,x==2?base:POLISHED_BLACKSTONE);
                s.stair(x,4,0,DEEPSLATE_BRICK_STAIRS,NORTH);
            }
            int vent=reverse?1:2;
            s.put(vent,5,-1,DEEPSLATE_BRICKS);s.put(vent,6,-1,DEEPSLATE_BRICK_WALL);
            s.put(3-vent,5,-1,DEEPSLATE_BRICK_SLAB);
            pair(2,1,base,COAL_BLOCK);
            foot(-1,-1,3,timber);tie(-2,0,4,-1);
            s.put(0,3,-1,IRON_BARS);
            s.put(-2,3,-1,CHAIN);
            foot(-2,-1,2,WAXED_EXPOSED_CUT_COPPER);
            loose(-2,0,SMITHING_TABLE);loose(-2,1,RAW_IRON_BLOCK);
        }

        // Split logs lie end-on below a roof which dips at the saw end.
        private void woodshed(){
            for(int x=-2;x<=2;x++){
                int h=5-((reverse?-x:x)+3)/2;
                // At the low pitch the bearing stays over the log pile.
                // A full-depth rafter would cut the high-side headroom.
                arm(x,h,-1,h==3&&(x&1)!=0?-1:1);
                if((x&1)==0)course(x,h+1,SPRUCE_SLAB);
                else roof(x,h+1,SPRUCE_STAIRS,reverse);
            }
            int low=reverse?-2:2;
            foot(-low,-1,4,timber);foot(low,-1,2,timber);
            foot(-low,1,4,timber);foot(low,1,2,timber);
            for(int x=-1;x<=1;x++)if(s.owns(x,-1)){
                int t=x*low<0?3:2;
                s.box(x,s.ground(x,-1)+1,-1,x,t,-1,s.aligned(SPRUCE_LOG,false));
            }
            pair(-low,0,timber,SPRUCE_SLAB);
            loose(low,0,STONECUTTER);
        }

        // A long screw in a frame above a stack of pressing mats. The
        // receiving vessel stands outside the frame on the lower side.
        private void press(){
            foot(-2,-1,4,base);foot(1,-1,4,base);
            tie(-2,2,5,-1);
            for(int x=-1;x<=0;x++){
                foot(x,-1,2,SMOOTH_SANDSTONE);
                s.put(x,3,-1,poor?BROWN_WOOL:GREEN_WOOL);
                s.put(x,4,-1,timber);
            }
            int screw=reverse?0:-1;
            arm(screw,4,0,1);
            s.put(screw,6,-1,CHISELED_SANDSTONE);
            pair(-2,0,base,CAULDRON);
            s.put(2,4,-1,CHAIN);s.put(2,3,-1,base);
            pair(2,0,timber,MELON);
        }

        // Masonry screen crossed by a single sloping cloth wing.
        private void spice(){
            foot(2,-1,4,CUT_SANDSTONE);foot(2,1,4,CUT_SANDSTONE);
            foot(2,0,2,CHISELED_SANDSTONE);
            s.put(2,3,0,FLOWER_POT);
            arm(2,5,-1,1);course(2,6,SMOOTH_SANDSTONE_SLAB);
            foot(-2,-1,3,timber);foot(-2,1,3,pole);
            arm(-2,4,-1,1);
            course(-1,4,dye);
            course(0,4,WHITE_WOOL);
            course(0,5,WHITE_WOOL);
            course(1,5,dye);
            pair(-2,0,base,CAULDRON);
            pair(-1,-1,base,RED_TERRACOTTA);
            pair(0,-1,base,YELLOW_TERRACOTTA);
            pair(1,-1,base,FLOWER_POT);
        }

        // The paper-making family leans a drying screen on one side of
        // the vat. Front eave stops short, exposing a second bamboo frame.
        private void paper(){
            foot(-2,-1,4,timber);foot(0,-1,4,timber);
            foot(-1,-1,2,BAMBOO_MOSAIC);
            s.put(-1,3,-1,WHITE_WOOL);
            s.put(-1,4,-1,WHITE_WOOL);
            tie(-2,0,5,-1);
            s.box(-2,5,0,0,5,0,s.face(MANGROVE_STAIRS,NORTH));
            for(int x=1;x<=2;x++){
                foot(x,-1,2,BAMBOO_PLANKS);
                s.rail(x,3,-1,BAMBOO_FENCE,true);
                s.put(x,4,-1,BAMBOO_SLAB);
            }
            foot(-2,0,3,BAMBOO_MOSAIC);
            loose(-2,1,WATER_CAULDRON);
            pair(2,0,boards,WHITE_CARPET);
        }

        // A rat-proof crib, elevated on four short masonry shoes.
        private void grain(){
            for(int x=-2;x<=2;x+=4){
                foot(x,-1,2,base);foot(x,1,2,base);
                arm(x,3,-1,1);course(x,4,boards);
                roof(x,5,OAK_STAIRS,x<0);
            }
            tie(-1,1,3,-1);
            for(int x=-1;x<=1;x++){
                arm(x,4,0,1);
                s.put(x,4,-1,HAY_BLOCK);
                s.box(x,5,-1,x,5,0,HAY_BLOCK);
                s.put(x,5,1,x==0&&reverse?boards:HAY_BLOCK);
                if(x==0)course(0,6,OAK_SLAB);
                else roof(x,6,OAK_STAIRS,x<0);
            }
            int bin=reverse?-2:2;
            pair(-bin,0,boards,PUMPKIN);
            loose(bin,0,COMPOSTER);loose(bin/2,-1,HAY_BLOCK);
        }

        // A working felt frame. Coloured fabric rolls around a horizontal
        // spindle, with a single striped panel descending to the vat.
        private void felt(){
            foot(-2,-1,4,timber);foot(2,-1,4,timber);
            tie(-2,2,5,-1);
            s.box(-2,6,-1,2,6,0,DARK_OAK_SLAB);
            for(int x=-1;x<=1;x++){
                boolean stripe=(x==0)!=reverse;
                s.put(x,4,-1,stripe?WHITE_WOOL:dye);
                s.put(x,3,-1,stripe?dye:WHITE_WOOL);
            }
            s.box(-1,2,-1,1,2,-1,s.aligned(STRIPPED_BIRCH_LOG,true));
            foot(-2,0,2,boards);foot(2,0,2,boards);
            s.put(-2,3,0,dye);s.put(2,3,0,WHITE_WOOL);
            loose(-2,1,WATER_CAULDRON);
            if(s.owns(2,1))s.put(2,s.ground(2,1)+1,1,s.face(LOOM,SOUTH));
        }

        // Open tack bay. One tall rail under the roof and a projecting
        // saddle tree above two short legs, with the aisle beside it.
        private void harness(){
            for(int x=0;x<=2;x+=2){
                foot(x,-1,3,timber);
                arm(x,4,-1,1);roof(x,5,SPRUCE_STAIRS,x==0);
            }
            foot(2,1,3,pole);
            arm(1,5,-1,1);course(1,6,SPRUCE_SLAB);
            s.put(1,4,-1,boards);s.put(1,4,1,boards);
            foot(1,-1,2,boards);
            foot(1,1,2,pole);
            arm(1,3,-1,1);
            s.put(1,4,0,BROWN_WOOL);
            foot(-2,-1,3,timber);tie(-2,-1,4,-1);
            s.put(-1,3,-1,CHAIN);s.put(-1,2,-1,dye);
            pair(-2,0,boards,WATER_CAULDRON);
        }

        // Timber trestles hold an unfinished spar. Behind it a stepped
        // bank of planks, kept dry by a narrow roof over only half the bay.
        private void joinery(){
            foot(-2,-1,4,timber);foot(1,-1,4,timber);
            tie(-2,1,5,-1);
            s.box(-2,5,0,1,5,0,s.face(DARK_OAK_STAIRS,NORTH));
            for(int x=-1;x<=0;x++){
                foot(x,-1,2-x,boards);
                s.put(x,3-x,-1,OAK_SLAB);
            }
            foot(2,-1,2,pole);foot(2,1,2,pole);
            arm(2,3,-1,1);
            loose(-2,0,CRAFTING_TABLE);loose(-2,1,STONECUTTER);
            loose(1,1,timber);
        }

        // On a 3x2 site the whole lane-side pair stays open. The back
        // row may carry a frame, or independent tools on natural ground.
        private void bench(YardTrade kind){
            switch(kind){
                case WHEEL -> {
                    pair(-1,-1,CLAY,FLOWER_POT);
                    pair(0,-1,base,CAULDRON);
                    foot(1,-1,3,timber);s.put(1,4,-1,BRICK_SLAB);
                    pair(1,0,boards,fired());
                }
                case SALT -> {
                    for(int x=-1;x<=1;x++){
                        pair(x,-1,boards,x==0?CALCITE:SMOOTH_QUARTZ_SLAB);
                    }
                    loose(1,0,WATER_CAULDRON);
                }
                case TAPERS -> {
                    foot(-1,-1,3,pole);foot(1,-1,3,pole);
                    tie(-1,1,4,-1);
                    s.hang(0,3,-1);
                    loose(0,-1,CAULDRON);
                    pair(1,0,HONEYCOMB_BLOCK,SPRUCE_SLAB);
                }
                case NAILS -> {
                    pair(-1,-1,SMITHING_TABLE,IRON_BARS);
                    loose(0,-1,CAULDRON);
                    foot(1,-1,3,DEEPSLATE_BRICKS);
                    s.put(1,4,-1,DEEPSLATE_BRICK_WALL);
                    loose(1,0,WAXED_CUT_COPPER);
                }
                case SAWBUCK -> {
                    foot(-1,-1,1,pole);foot(1,-1,1,pole);
                    tie(-1,1,2,-1);
                    loose(1,0,STONECUTTER);
                }
                case CORK -> {
                    foot(1,-1,3,pole);
                    arm(1,4,-1,0);
                    s.put(1,3,0,CHAIN);
                    loose(1,0,COMPOSTER);
                    pair(0,-1,boards,BROWN_CARPET);
                    pair(-1,-1,base,STRIPPED_OAK_LOG);
                }
                case MORTAR -> {
                    pair(-1,-1,base,CAULDRON);
                    pair(0,-1,base,FLOWER_POT);
                    foot(1,-1,2,base);s.put(1,3,-1,CHISELED_SANDSTONE);
                    s.put(1,4,-1,SMOOTH_SANDSTONE_SLAB);
                    loose(1,0,RED_TERRACOTTA);
                }
                case LACQUER -> {
                    foot(-1,-1,3,boards);
                    s.put(-1,4,-1,MANGROVE_SLAB);
                    pair(0,-1,boards,RED_CARPET);
                    pair(1,-1,boards,BLACK_CARPET);
                    loose(1,0,CAULDRON);
                }
                case MEAL -> {
                    int side=reverse?-1:1;
                    pair(-side,-1,HAY_BLOCK,OAK_SLAB);
                    if(s.owns(0,-1))s.put(0,s.ground(0,-1)+1,-1,s.face(GRINDSTONE,SOUTH).setValue(ATTACH_FACE,FLOOR));
                    pair(side,-1,boards,SMOOTH_SANDSTONE_SLAB);
                    loose(1,0,PUMPKIN);
                }
                case CARDING -> {
                    foot(1,-1,3,pole);tie(0,1,4,-1);
                    s.put(0,3,-1,dye);s.put(0,2,-1,WHITE_WOOL);
                    if(s.owns(-1,-1))s.put(-1,s.ground(-1,-1)+1,-1,s.face(LOOM,SOUTH));
                    pair(1,0,boards,dye);
                }
                case SADDLERY -> {
                    foot(0,-1,2,pole);foot(1,-1,2,pole);
                    tie(-1,1,3,-1);
                    s.stair(0,4,-1,DARK_OAK_STAIRS,NORTH);
                    loose(-1,-1,COMPOSTER);
                    loose(1,0,WATER_CAULDRON);
                }
                case CUTTING -> {
                    pair(-1,-1,base,STONECUTTER);
                    foot(1,-1,2,base);
                    s.put(1,3,-1,STONE_BRICK_WALL);
                    s.put(1,4,-1,LANTERN);
                    loose(0,-1,ANDESITE);
                    loose(1,0,COBBLESTONE_SLAB);
                }
                default -> throw new AssertionError(kind);
            }
        }
    }
}
