package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.SlabType;
import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** The gate sees the short end (+x) first. Keep each display on its paved
 * island (-3..3, -1..1), including beams, shades and hanging pans. */
final class MarketStalls {
    private MarketStalls(){}

    static void paint(RelicSite s,Tradition style,CityForum.Stall stall){
        switch(stall){
            case BALANCE -> balance(s,style);
            case ORE -> ore(s);
            case TOOLS -> tools(s,style);
            case FLETCHER -> fletcher(s,style);
            case BOOKS -> books(s,style);
            case SCRIBE -> scribe(s,style);
            case NAVIGATOR -> navigator(s,style);
            case LOOM -> loom(s,style);
            case DYER -> dyer(s,style);
            case FLAGS -> flags(s,Civic.colour(style));
            case FELT -> felt(s,style);
            case FISH -> fish(s,style);
            case ICE -> ice(s);
            case SALT -> salt(s);
            case TIMBER -> timber(s);
            case HERBS -> herbs(s);
            case CANDLES -> candles(s);
            case HONEY -> honey(s);
            case AMBER -> amber(s);
            case SPICES -> spices(s,Civic.colour(style));
            case GRAIN -> grain(s);
            case PRODUCE -> produce(s);
        }
        // The bay belongs to a real trade and is painted only in its own
        // 7 x 3 island. Match the surveyed side even in a rotated city.
        for(var m:CounterFolk.ALL)if(m.town()==s.variant&&m.trade()==stall){
            if(m.rain()!=m.work())counter(s,style,m);
            break;
        }
    }
    // The standing figure is one cell beyond the stand. Its feet span
    // all four paving quadrants; the highest corner supports both boots.
    // Use the same bank cuts on either side of a generation seam.
    private static int rise(RelicSite s,int u,int v){
        int cuts=s.pavingCut(u,v*2),drop=2;
        for(int i=0;i<4;i++,cuts/=3)drop=Math.min(drop,cuts%3);
        return 2*s.pavedHalf(u,v*2)-drop;
    }
    private static void top(RelicSite s,int u,int v,Block foot,Block slab,Block board){
        int q=rise(s,u,v);
        // Flat quarter courses use the existing four equal corner cuts.
        // The plate is directly supported, even on the uphill flank.
        if(q>=0)s.put(u,1,v,foot==ANVIL?s.face(ANVIL,NORTH):foot.defaultBlockState());
        if(q==0)return;
        int y=q<0?1:2;
        s.put(u,y,v,(q&1)==0?slab.defaultBlockState():
                SlopingStreet.apron(board,(q&3)==1?1:0,40,s.turn()));
    }
    private static void counter(RelicSite s,Tradition style,CounterFolk.Member m){
        int u=m.work(),v=Integer.signum(m.side());
        switch(m.trade()){
            case TOOLS -> {
                // Set the anvil on the paving by the worker. Leave the
                // old block as a stump and put a dark striking plate on
                // the horn only where the street climbs above the base.
                s.put(u,2,0,AIR);
                top(s,u,v,ANVIL,POLISHED_BLACKSTONE_SLAB,COBBLED_DEEPSLATE);
            }
            case BALANCE -> {
                // One copper pan hangs from a full chain, the other is
                // the loading pan on a fixed brass foot. The beam stays
                // high enough for the operator to see the far weight.
                s.put(u,1,-v,cap(WAXED_CUT_COPPER_SLAB));
                s.put(u,2,-v,CHAIN);
                if(rise(s,u,v)==0){
                    s.put(u,1,v,cap(WAXED_CUT_COPPER_SLAB));
                    s.put(u,2,v,CHAIN);
                }else{
                    s.put(u,2,v,AIR);s.put(u,3,v,AIR);
                    top(s,u,v,WAXED_CUT_COPPER,WAXED_CUT_COPPER_SLAB,POLISHED_ANDESITE);
                }
            }
            case ORE -> top(s,u,v,COAL_BLOCK,POLISHED_BLACKSTONE_SLAB,COBBLED_DEEPSLATE);
            case FLETCHER -> top(s,u,v,FLETCHING_TABLE,BIRCH_SLAB,OAK_PLANKS);
            case BOOKS -> {
                s.put(1,1,v,s.face(LECTERN,EAST));
                top(s,u,v,BOOKSHELF,DARK_OAK_SLAB,DARK_OAK_PLANKS);
            }
            case NAVIGATOR -> top(s,u,v,CARTOGRAPHY_TABLE,WAXED_CUT_COPPER_SLAB,DARK_OAK_PLANKS);
            case DYER -> {
                if(v<0)s.put(-1,1,1,CAULDRON);
                top(s,u,v,style==Tradition.MAPLE?MAGENTA_WOOL:CYAN_WOOL,MANGROVE_SLAB,SPRUCE_PLANKS);
            }
            case LOOM -> top(s,u,v,style==Tradition.BAY?BLUE_WOOL:WHITE_WOOL,BIRCH_SLAB,OAK_PLANKS);
            case FLAGS -> top(s,u,v,RED_WOOL,OAK_SLAB,OAK_PLANKS);
            case FELT -> top(s,u,v,style==Tradition.FROST?GRAY_WOOL:RED_WOOL,SPRUCE_SLAB,SPRUCE_PLANKS);
            case FISH -> top(s,u,v,BARREL,POLISHED_DIORITE_SLAB,POLISHED_DIORITE);
            case ICE -> {
                s.put(-1,1,v,s.face(STONECUTTER,SOUTH));
                top(s,u,v,PACKED_ICE,POLISHED_DIORITE_SLAB,POLISHED_DIORITE);
            }
            case SALT -> top(s,u,v,QUARTZ_BRICKS,QUARTZ_SLAB,POLISHED_DIORITE);
            case TIMBER -> {
                s.put(u,2,v,AIR);s.put(u,1,0,s.face(STONECUTTER,EAST));
                top(s,u,v,SPRUCE_LOG,SPRUCE_SLAB,SPRUCE_PLANKS);
            }
            case HERBS -> {
                s.put(0,1,0,MOSS_BLOCK);s.put(0,2,0,POTTED_FERN);
                s.cut(u,v,2,3);
                top(s,u,v,SPRUCE_PLANKS,SPRUCE_SLAB,SPRUCE_PLANKS);
                // Extend the drying beam over the herb rack. Green
                // copper only on the drip edge of the fir kingdom roof.
                s.column(2,1,1,3,SPRUCE_FENCE);
                s.box(2,4,-1,2,4,1,s.aligned(STRIPPED_SPRUCE_LOG,false));
                s.box(-1,4,0,1,4,0,SPRUCE_PLANKS);
                for(int i=-1;i<=1;i++){
                    s.put(i,4,-1,WAXED_OXIDIZED_CUT_COPPER_SLAB);
                    s.put(i,4,1,SPRUCE_SLAB);
                }
            }
            case CANDLES -> {
                s.put(u,2,v,AIR);
                s.put(2,1,v,STRIPPED_OAK_WOOD);s.put(2,2,v,lights(WHITE_CANDLE,2));
                top(s,u,v,HONEYCOMB_BLOCK,OAK_SLAB,OAK_PLANKS);
            }
            case HONEY -> top(s,u,v,HONEYCOMB_BLOCK,OAK_SLAB,OAK_PLANKS);
            case AMBER -> {
                top(s,u,v,STRIPPED_DARK_OAK_WOOD,CUT_SANDSTONE_SLAB,DARK_OAK_PLANKS);
                if(style==Tradition.SAND){
                    // Alternating ochre fabric hangs from a raised ridge.
                    for(int i:new int[]{-1,1})s.column(i,-1,1,3,ACACIA_FENCE);
                    s.box(-1,4,-1,1,4,-1,s.aligned(STRIPPED_ACACIA_LOG,true));
                    s.box(-1,4,0,1,4,0,WHITE_WOOL);
                    s.box(-1,4,1,1,4,1,ORANGE_WOOL);
                    s.box(-1,5,0,1,5,0,CUT_SANDSTONE_SLAB);
                }
            }
            case SPICES -> {
                s.put(-1,1,1,RED_CARPET);
                top(s,u,v,STRIPPED_ACACIA_WOOD,ACACIA_SLAB,SMOOTH_SANDSTONE);
            }
            case PRODUCE -> {
                top(s,u,v,PUMPKIN,OAK_SLAB,OAK_PLANKS);
                // A half shade leaves the melons and compost basket open.
                s.column(-3,0,1,3,OAK_FENCE);s.column(0,-1,1,3,OAK_FENCE);
                s.box(-3,4,-1,0,4,-1,s.aligned(STRIPPED_OAK_LOG,true));
                for(int i=-3;i<=0;i++){
                    s.put(i,4,0,(i&1)==0?YELLOW_WOOL:WHITE_WOOL);
                    s.put(i,4,1,OAK_SLAB);
                }
            }
            // Clerks keep a ledger in hand so the recess stays open.
            // The grain cart already has a loading plank at hand height.
            case SCRIBE, GRAIN -> {}
        }
    }
    private static BlockState cap(Block slab){
        return slab.defaultBlockState().setValue(SLAB_TYPE,SlabType.TOP);
    }
    private static BlockState lights(Block colour,int count){
        return colour.defaultBlockState().setValue(CANDLES,count).setValue(LIT,true);
    }

    // Weigh at the street end and record the sale on the square side.
    private static void balance(RelicSite s,Tradition style){
        Block sample=switch(style){
            case IRON->RAW_IRON_BLOCK;
            case GRAIN->QUARTZ_BRICKS;
            case RED->RAW_COPPER_BLOCK;
            default->WAXED_CUT_COPPER;
        };
        Block beam=switch(style){
            case GRAIN->STRIPPED_OAK_LOG;
            case BAY->STRIPPED_ACACIA_LOG;
            case RED->STRIPPED_MANGROVE_LOG;
            default->STRIPPED_DARK_OAK_LOG;
        };
        s.put(2,1,0,POLISHED_BLACKSTONE_BRICKS);
        s.column(2,0,2,3,DARK_OAK_FENCE);
        s.box(2,4,-1,2,4,1,s.aligned(beam,false));
        s.put(2,5,0,style==Tradition.IRON?POLISHED_BLACKSTONE_SLAB:WAXED_CUT_COPPER_SLAB);
        for(int side=-1;side<=1;side+=2){
            s.put(2,3,side,CHAIN);
            s.put(2,2,side,cap(WAXED_CUT_COPPER_SLAB));
        }
        s.put(0,1,0,sample);
        s.put(-1,1,0,SMOOTH_STONE_SLAB);
        s.put(-2,1,0,s.face(LECTERN,WEST));
        s.put(-2,1,-1,DARK_OAK_PLANKS);
        s.put(-2,2,-1,lights(CANDLE,2));
    }
    private static void ore(RelicSite s){
        // Step the sorted samples down to a crucible.
        s.box(-2,1,0,2,1,0,POLISHED_DEEPSLATE);
        s.put(-2,2,0,CAULDRON);
        s.put(-1,2,0,COAL_BLOCK);
        s.put(1,2,0,RAW_IRON_BLOCK);s.put(1,3,0,RAW_COPPER_BLOCK);
        s.put(2,2,0,RAW_IRON_BLOCK);s.put(2,1,1,TUFF);
        s.put(-1,1,-1,COAL_BLOCK);s.put(-2,1,-1,POLISHED_BLACKSTONE_SLAB);
        s.put(3,1,0,s.face(STONECUTTER,EAST));
    }
    private static void tools(RelicSite s,Tradition style){
        Block post=style==Tradition.GRAIN?STRIPPED_OAK_LOG:STRIPPED_DARK_OAK_LOG;
        s.put(-3,1,0,s.face(GRINDSTONE,WEST).setValue(ATTACH_FACE,AttachFace.FLOOR));
        s.put(-1,1,0,SMITHING_TABLE);
        s.put(0,1,0,post);
        s.put(0,2,0,style==Tradition.IRON?HEAVY_WEIGHTED_PRESSURE_PLATE:IRON_TRAPDOOR);
        s.put(1,1,0,post);s.put(1,2,0,s.face(ANVIL,EAST));
        s.put(2,1,1,WATER_CAULDRON);
        // The metalworker has a short hearth hood on the back edge.
        if(style!=Tradition.GRAIN){
            s.column(-1,-1,1,3,style==Tradition.RED?BRICKS:DEEPSLATE_BRICKS);
            s.box(-1,4,-1,0,4,0,POLISHED_BLACKSTONE_SLAB);
            s.hang(-1,3,0);
        }
    }
    private static void fletcher(RelicSite s,Tradition style){
        s.put(-2,1,0,CRAFTING_TABLE);
        s.box(-1,1,0,0,1,0,s.aligned(STRIPPED_BIRCH_LOG,true));
        s.put(-1,2,0,BIRCH_PRESSURE_PLATE);
        s.put(0,2,0,lights(CANDLE,1));
        s.put(1,1,0,FLETCHING_TABLE);
        s.put(2,1,0,STRIPPED_SPRUCE_LOG);
        s.put(2,2,0,s.aligned(HAY_BLOCK,true));s.put(2,3,0,TARGET);
        s.put(2,4,0,SPRUCE_SLAB);
        s.put(2,1,-1,style==Tradition.RED?RED_WOOL:GRAY_WOOL);
        s.put(3,1,-1,SPRUCE_SLAB);
    }

    private static void books(RelicSite s,Tradition style){
        // Low return next to the sloped reading stand. The tall shelf is
        // deliberately off-centre, leaving a view into the book alley.
        s.box(-2,1,-1,2,1,-1,BOOKSHELF);
        s.box(0,2,-1,2,2,-1,BOOKSHELF);
        s.put(2,3,-1,BOOKSHELF);
        Block top=style==Tradition.FIR?WAXED_WEATHERED_CUT_COPPER_SLAB:CUT_SANDSTONE_SLAB;
        s.put(2,4,-1,top);s.put(1,3,-1,top);s.put(0,3,-1,top);
        s.put(2,1,0,BOOKSHELF);
        s.put(2,2,0,lights(CANDLE,3));
        s.put(2,1,1,s.face(LECTERN,EAST));
        s.put(-2,1,0,s.face(LECTERN,WEST));
        s.stair(-1,1,1,SPRUCE_STAIRS,SOUTH);
        s.stair(0,1,1,SPRUCE_STAIRS,SOUTH);
    }
    private static void scribe(RelicSite s,Tradition style){
        Block desk=style==Tradition.MAPLE?MANGROVE_PLANKS:DARK_OAK_PLANKS;
        s.put(-2,1,0,BOOKSHELF);
        s.put(-1,1,0,CARTOGRAPHY_TABLE);
        s.box(0,1,0,2,1,0,desk);
        s.put(0,2,0,lights(CANDLE,2));
        s.put(1,2,0,WHITE_CARPET);
        s.put(2,2,0,FLOWER_POT);
        s.stair(1,1,-1,DARK_OAK_STAIRS,NORTH);
        s.put(3,1,0,s.face(LECTERN,EAST));
        // Half shade over the maps. The ink and the lectern remain open.
        Block eave=switch(style){
            case MAPLE->MANGROVE_STAIRS;
            case FIR->WAXED_WEATHERED_CUT_COPPER_STAIRS;
            default->ACACIA_STAIRS;
        };
        s.column(-1,-1,1,3,style==Tradition.MAPLE?MANGROVE_FENCE:DARK_OAK_FENCE);
        for(int i=-2;i<=0;i++){
            s.put(i,4,-1,desk);s.put(i,4,0,i==-1?Civic.colour(style):WHITE_WOOL);
            s.stair(i,4,1,eave,NORTH);
        }
    }
    private static void navigator(RelicSite s,Tradition style){
        // Brass sighting ring with a crystal bead above the map table.
        s.put(-2,1,0,s.face(LECTERN,WEST));s.put(-1,1,0,CARTOGRAPHY_TABLE);
        s.put(0,1,0,style==Tradition.SAND?CUT_SANDSTONE:DARK_OAK_PLANKS);
        s.put(0,2,0,WHITE_CARPET);
        s.put(2,1,0,CHISELED_SANDSTONE);
        s.put(2,2,-1,cap(WAXED_CUT_COPPER_SLAB));
        s.put(2,2,1,cap(WAXED_CUT_COPPER_SLAB));
        s.put(2,2,0,SEA_LANTERN);
        s.put(2,3,-1,WAXED_CUT_COPPER);s.put(2,3,1,WAXED_CUT_COPPER);
        s.box(2,4,-1,2,4,1,WAXED_CUT_COPPER_SLAB);
        s.put(2,3,0,AMETHYST_CLUSTER);
    }

    private static void loom(RelicSite s,Tradition style){
        Block bolt=switch(style){
            case BAY->BLUE_WOOL;
            case MAPLE->PINK_WOOL;
            default->CYAN_WOOL;
        };
        s.put(-2,1,0,WHITE_WOOL);s.put(-2,1,-1,bolt);
        s.put(-1,1,0,bolt);s.put(-1,2,0,WHITE_CARPET);
        s.put(0,1,0,s.face(LOOM,SOUTH));s.put(1,1,0,s.face(LOOM,EAST));
        // A narrow cloth roll section sits high behind the looms.
        Block post=style==Tradition.MAPLE?MANGROVE_FENCE:SPRUCE_FENCE;
        s.column(-1,-1,1,3,post);s.column(2,-1,1,3,post);
        s.box(-1,4,-1,2,4,-1,s.aligned(STRIPPED_BIRCH_LOG,true));
        s.put(0,3,-1,bolt);s.put(0,2,-1,bolt);s.put(1,3,-1,WHITE_WOOL);
        s.put(2,1,1,BIRCH_SLAB);s.put(2,1,0,bolt);
    }
    private static void dyer(RelicSite s,Tradition style){
        boolean maple=style==Tradition.MAPLE;
        Block dark=maple?MAGENTA_WOOL:CYAN_WOOL;
        Block pale=maple?PINK_WOOL:LIGHT_BLUE_WOOL;
        // The first length on the beam is unrolled, its neighbour just
        // unfurled. Vats and folded cloth sit on the other side of the pole.
        s.column(1,-1,1,3,maple?STRIPPED_MANGROVE_LOG:STRIPPED_SPRUCE_LOG);
        s.box(1,4,-1,1,4,1,s.aligned(STRIPPED_OAK_LOG,false));
        s.column(1,0,2,3,dark);s.put(1,3,1,pale);
        s.put(2,1,0,WATER_CAULDRON.defaultBlockState().setValue(LEVEL_CAULDRON,3));
        s.put(2,1,-1,pale);s.put(2,2,-1,WHITE_CARPET);
        s.put(0,1,-1,CAULDRON);s.put(-1,1,-1,WATER_CAULDRON);
        s.put(-2,1,0,s.face(LOOM,WEST));s.put(-1,1,0,WHITE_WOOL);
        s.put(-2,1,1,dark);s.put(-2,2,1,LANTERN);
    }
    private static void flags(RelicSite s,Block dye){
        // A short mast and two tapering streamers over the folded flags.
        s.put(2,1,-1,STRIPPED_DARK_OAK_LOG);
        s.column(2,-1,2,5,STRIPPED_DARK_OAK_LOG);
        s.put(2,6,-1,SEA_LANTERN);
        s.put(2,5,0,dye);s.put(2,5,1,WHITE_WOOL);
        s.put(2,4,0,dye);s.put(2,4,1,dye);
        s.put(1,3,-1,RED_WOOL);s.put(0,3,-1,WHITE_WOOL);
        s.put(-1,3,-1,RED_WOOL);
        s.put(2,1,0,s.face(LOOM,EAST));
        s.box(-2,1,0,0,1,0,WHITE_WOOL);
        s.put(-2,2,0,dye);s.put(-1,2,0,BLUE_CARPET);
        s.put(-2,1,1,RED_WOOL);
    }
    private static void felt(RelicSite s,Tradition style){
        boolean north=style==Tradition.FROST;
        Block rug=north?GRAY_WOOL:RED_WOOL;
        Block end=north?LIGHT_GRAY_CARPET:ORANGE_CARPET;
        s.box(-2,1,-1,1,1,0,rug);
        s.box(-2,2,0,0,2,0,end);
        s.put(1,2,0,WHITE_WOOL);s.put(2,1,0,WHITE_WOOL);
        s.put(2,2,0,end);
        s.box(-1,2,-1,1,2,-1,north?LIGHT_GRAY_WOOL:ORANGE_WOOL);
        s.put(1,3,-1,rug);s.put(1,4,-1,end);
        s.put(-2,2,-1,LANTERN);
        s.box(-1,1,1,1,1,1,end);
    }

    private static void fish(RelicSite s,Tradition style){
        // Windbreak and smoke box at one end, open ice bed at the other.
        boolean north=style==Tradition.FROST;
        s.box(-2,1,-1,-1,1,0,SPRUCE_PLANKS);
        s.put(-2,2,0,s.face(SMOKER,WEST));s.put(-1,2,0,CAULDRON);
        s.column(-2,-1,2,3,STRIPPED_SPRUCE_LOG);
        s.box(-2,4,-1,-1,4,1,north?SPRUCE_SLAB:DARK_OAK_SLAB);
        s.hang(-1,3,1);
        s.box(0,1,0,2,1,0,PACKED_ICE);
        s.put(1,1,-1,BLUE_ICE);
        s.put(2,1,1,BARREL);s.put(3,1,0,SPRUCE_TRAPDOOR);
    }
    private static void ice(RelicSite s){
        s.box(-2,1,0,2,1,0,s.aligned(STRIPPED_SPRUCE_LOG,true));
        s.box(-1,2,0,2,2,0,PACKED_ICE);
        s.put(0,3,0,BLUE_ICE);s.put(1,3,0,PACKED_ICE);
        s.put(1,1,1,PACKED_ICE);s.put(0,1,1,s.face(STONECUTTER,SOUTH));
        s.put(-2,2,0,LANTERN);
        s.put(3,1,0,SPRUCE_SLAB);
    }
    private static void salt(RelicSite s){
        // Low drying trays with a pile of cut salt at the gate.
        s.box(-2,1,-1,0,1,0,QUARTZ_SLAB);
        s.box(-2,1,1,0,1,1,SPRUCE_TRAPDOOR);
        s.put(-3,1,-1,CAULDRON);
        s.box(1,1,-1,2,1,0,QUARTZ_BRICKS);
        s.put(1,2,-1,QUARTZ_BRICKS);s.put(2,2,-1,QUARTZ_SLAB);
        s.put(1,1,1,COMPOSTER);
    }
    private static void timber(RelicSite s){
        s.box(-2,1,-1,1,1,0,s.aligned(SPRUCE_LOG,true));
        s.box(-2,2,-1,1,2,-1,s.aligned(SPRUCE_LOG,true));
        s.box(-2,2,0,0,2,0,s.aligned(STRIPPED_SPRUCE_LOG,true));
        s.put(2,1,1,SPRUCE_LOG);s.put(2,2,1,s.face(STONECUTTER,EAST));
        s.put(3,1,0,SPRUCE_SLAB);
    }

    private static void herbs(RelicSite s){
        s.box(-2,1,-1,2,1,-1,SPRUCE_PLANKS);
        s.box(-1,2,-1,1,2,-1,SPRUCE_PLANKS);
        s.put(-1,3,-1,POTTED_AZURE_BLUET);
        s.put(0,3,-1,POTTED_ALLIUM);s.put(1,3,-1,POTTED_FERN);
        s.put(2,2,-1,POTTED_LILY_OF_THE_VALLEY);
        s.put(-1,1,0,COMPOSTER);s.put(1,1,0,WATER_CAULDRON);
        s.put(2,1,0,SPRUCE_PLANKS);s.put(2,2,0,FLOWER_POT);
        s.put(2,1,1,SPRUCE_SLAB);s.put(-2,1,0,MOSS_BLOCK);
        // Dry roots under the arm of a single post.
        s.column(-2,-1,2,3,SPRUCE_FENCE);
        s.box(-2,4,-1,-2,4,1,s.aligned(STRIPPED_SPRUCE_LOG,false));
        s.put(-2,3,0,HANGING_ROOTS);s.hang(-2,3,1);
    }
    private static void candles(RelicSite s){
        s.box(-2,1,0,2,1,0,STRIPPED_OAK_WOOD);
        s.put(-2,2,0,lights(YELLOW_CANDLE,2));s.put(-1,2,0,HONEYCOMB_BLOCK);
        s.put(0,2,0,lights(CANDLE,3));
        s.put(1,2,0,STRIPPED_OAK_WOOD);s.put(1,3,0,lights(WHITE_CANDLE,4));
        s.put(2,2,0,lights(CANDLE,1));s.put(1,1,1,OAK_SLAB);
        s.put(1,1,-1,HONEYCOMB_BLOCK);s.put(1,2,-1,lights(WHITE_CANDLE,2));
        s.column(-1,-1,1,3,QUARTZ_PILLAR);
        s.put(-1,4,-1,lights(CANDLE,4));
    }
    private static void honey(RelicSite s){
        s.box(-2,1,0,1,1,0,OAK_PLANKS);
        s.put(-2,2,0,lights(CANDLE,2));s.put(-1,2,0,HONEYCOMB_BLOCK);
        s.put(0,2,0,FLOWER_POT);
        s.put(1,2,0,s.face(BEEHIVE,EAST));
        s.put(2,1,0,s.face(BEEHIVE,EAST));
        s.put(1,3,0,OAK_SLAB);s.put(2,2,0,OAK_SLAB);
        s.put(1,1,-1,HONEYCOMB_BLOCK);s.put(2,1,-1,OAK_SLAB);
        s.put(2,1,1,OAK_PLANKS);s.put(2,2,1,POTTED_DANDELION);
    }
    private static void amber(RelicSite s){
        s.put(-2,1,0,s.face(GRINDSTONE,WEST).setValue(ATTACH_FACE,AttachFace.FLOOR));
        s.box(-1,1,0,2,1,0,STRIPPED_DARK_OAK_WOOD);
        s.put(-1,2,0,RAW_COPPER_BLOCK);s.put(0,2,0,ORANGE_STAINED_GLASS);
        s.put(0,1,-1,STRIPPED_DARK_OAK_WOOD);s.put(0,2,-1,OCHRE_FROGLIGHT);
        s.put(1,2,0,YELLOW_CARPET);s.put(2,2,0,lights(YELLOW_CANDLE,4));
        s.put(2,1,-1,WAXED_CUT_COPPER_SLAB);
    }
    private static void spices(RelicSite s,Block dye){
        // Small sunshade leaves the front jars out in the light.
        s.column(-1,0,1,3,ACACIA_FENCE);
        s.box(-2,4,-1,0,4,1,dye);
        s.box(-1,4,-1,-1,4,1,WHITE_WOOL);
        s.put(-1,5,0,CUT_SANDSTONE_SLAB);
        s.hang(-2,3,0);
        s.box(0,1,-1,2,1,0,STRIPPED_ACACIA_WOOD);
        s.put(0,2,-1,POTTED_CACTUS);s.put(0,2,0,FLOWER_POT);
        s.put(1,2,-1,RED_CARPET);s.put(1,2,0,YELLOW_CARPET);
        s.put(2,2,0,FLOWER_POT);s.put(2,2,-1,FLOWER_POT);
        s.put(3,1,-1,DECORATED_POT);
    }
    private static void grain(RelicSite s){
        // Cart with two end-grain wheels, shafts and an open grain measure.
        s.box(-2,1,0,1,1,0,SPRUCE_PLANKS);
        for(int side=-1;side<=1;side+=2){
            s.put(-1,1,side,s.aligned(DARK_OAK_LOG,false));
            s.box(1,1,side,3,1,side,cap(OAK_SLAB));
        }
        s.box(-2,2,0,0,2,0,s.aligned(HAY_BLOCK,true));
        s.put(-1,3,0,HAY_BLOCK);
        s.put(0,1,-1,HAY_BLOCK);s.put(1,2,0,COMPOSTER);
    }
    private static void produce(RelicSite s){
        s.box(-2,1,0,2,1,0,OAK_PLANKS);
        s.put(-2,2,0,PUMPKIN);s.put(-1,2,0,PUMPKIN);
        s.put(-2,1,1,PUMPKIN);
        s.put(1,2,0,MELON);s.put(2,2,0,MELON);
        s.put(2,1,-1,MELON);s.put(1,1,-1,MELON);
        s.put(0,2,0,WHITE_CARPET);s.put(2,1,1,COMPOSTER);
    }
}
