package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** A nine by seven working yard facing a side street. The rear bench is
 * cut into the slope. Its front and both shoulder rows keep the local grade. */
final class TradeGarden {
    private TradeGarden(){}
    static void paint(RelicSite s,Tradition style,CityPlan.Ward ward,int elevation){
        Block coping=StreetPaving.trim(style);
        for(int i=-4;i<=4;i++)for(int j=-3;j<=3;j++){
            if(!s.owns(i,j))continue;
            int h=s.ground(i,j);
            if(j<=1){
                s.floor(i,0,j,abs(i)==4||j==-3?coping:s.earth(i,j));
                // A low capped retaining wall only where the bank rises.
                if((abs(i)==4||j==-3)&&h>0)s.column(i,j,1,h,coping);
            }else if(abs(i)>1){
                s.put(i,h,j,s.earth(i,j));
            }
        }
        s.path(0,1,3,0,1);
        if(ward==CityPlan.Ward.MANORS&&elevation>=2){
            lookout(s,style,coping);return;
        }
        if(ward==CityPlan.Ward.LOW&&s.roll(3,4,2,3)==0){
            woodpile(s,style);return;
        }
        switch(style){
            case RED -> writs(s);
            case RIVER -> nets(s);
            case FIR -> votive(s);
            case IRON -> hoist(s);
            case FROST -> smokehouse(s);
            case BAY -> sailmaker(s);
            case SAND -> cistern(s);
            case MAPLE -> dyehouse(s);
            case GRAIN -> thresh(s);
        }
    }
    private static void lookout(RelicSite s,Tradition style,Block coping){
        Block leaf=switch(style){
            case FIR,FROST,IRON->SPRUCE_LEAVES;
            case MAPLE->CHERRY_LEAVES;
            case RIVER,BAY->MANGROVE_LEAVES;
            default->FLOWERING_AZALEA_LEAVES;
        };
        for(int k:Civic.SIDES){
            s.box(k*3,1,-2,k*3,1,0,coping);
            s.box(k*3,2,-2,k*3,2,0,leaf.defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true));
            s.column(3*k,1,1,3,coping);s.put(3*k,4,1,LANTERN);
        }
        for(int x=-2;x<=2;x++){
            s.put(x,1,-2,coping);
            s.stair(x,1,-1,style==Tradition.SAND?SANDSTONE_STAIRS:DARK_OAK_STAIRS,NORTH);
        }
    }
    private static void woodpile(RelicSite s,Tradition style){
        Block log=style==Tradition.FROST||style==Tradition.FIR?SPRUCE_LOG:OAK_LOG;
        for(int x=-3;x<=2;x++){
            int h=1+s.roll(x,2,2,3);
            s.box(x,1,-2,x,h,-1,s.aligned(log,false));
            s.put(x,h+1,-2,SPRUCE_SLAB);s.put(x,h+1,-1,SPRUCE_SLAB);
        }
        s.put(3,1,0,log);s.put(3,2,0,LANTERN);
        s.box(-3,1,1,-2,1,1,s.aligned(log,true));
    }
    private static void writs(RelicSite s){
        // A weatherproof notice board with seals, a scribe's desk and bell.
        for(int k:Civic.SIDES){
            s.column(3*k,-1,1,5,STRIPPED_DARK_OAK_LOG);
            s.put(3*k,1,-1,BRICKS);s.hang(3*k,4,0);
        }
        s.box(-2,1,-1,2,4,-1,DARK_OAK_PLANKS);
        s.box(-2,2,0,-1,3,0,BIRCH_PLANKS);s.box(1,2,0,2,3,0,SMOOTH_SANDSTONE);
        s.put(0,3,0,RED_TERRACOTTA);
        s.box(-4,5,-2,4,5,0,BRICK_SLAB);
        s.box(-4,5,-1,4,5,-1,BRICKS);
        for(int x=-4;x<=4;x+=2)s.put(x,6,-1,BRICK_SLAB);
        s.put(2,1,1,s.face(LECTERN,NORTH));s.put(-2,1,1,CARTOGRAPHY_TABLE);
        s.put(-2,2,1,LANTERN);
    }
    private static void nets(RelicSite s){
        for(int k:Civic.SIDES){
            s.column(3*k,-2,1,5,STRIPPED_SPRUCE_LOG);
            s.put(3*k,6,-2,LANTERN);
            s.put(3*k,1,1,BARREL);
        }
        s.box(-3,5,-2,3,5,-2,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        for(int i=-2;i<=2;i++){
            int bottom=1+s.roll(i,2,3,3);
            for(int y=bottom;y<5;y++)s.rail(i,y,-2,SPRUCE_FENCE,true);
            s.put(i,bottom,-2,(i&1)==0?STRIPPED_OAK_WOOD:CYAN_WOOL);
        }
        s.put(-2,1,0,COMPOSTER);s.put(2,1,0,SMOKER);
    }
    private static void votive(RelicSite s){
        s.pad(0,-1,2,1,1,POLISHED_DIORITE);
        for(int k:Civic.SIDES){
            s.column(k*2,-1,2,5,QUARTZ_PILLAR);
            s.put(k*3,1,0,CHISELED_QUARTZ_BLOCK);s.put(k*3,2,0,POTTED_WHITE_TULIP);
            s.stair(k,1,1,POLISHED_DIORITE_STAIRS,NORTH);
        }
        s.put(0,2,-1,CHISELED_QUARTZ_BLOCK);
        s.put(0,3,-1,SOUL_LANTERN);
        for(int i=-3;i<=3;i++)for(int j=-2;j<=0;j++){
            int y=7-abs(i);
            s.put(i,y,j,WAXED_OXIDIZED_CUT_COPPER);
            if(i!=0)s.stair(i,y+1,j,WAXED_WEATHERED_CUT_COPPER_STAIRS,i<0?EAST:WEST);
        }
        s.put(0,8,-1,LANTERN);
    }
    private static void hoist(RelicSite s){
        s.box(-3,1,-2,-1,2,0,DEEPSLATE_BRICKS);
        s.column(-2,-1,3,7,STRIPPED_DARK_OAK_LOG);
        s.box(-3,7,-1,3,7,-1,s.aligned(STRIPPED_SPRUCE_LOG,true));
        s.put(-1,6,-1,STRIPPED_DARK_OAK_LOG);s.put(0,6,-1,STRIPPED_DARK_OAK_LOG);
        s.column(2,-1,4,6,CHAIN);
        s.put(2,3,-1,RAW_IRON_BLOCK);
        for(int i=1;i<=3;i++){
            s.put(i,1,-2,COAL_BLOCK);
            s.put(i,1,0,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        }
        s.put(-2,3,0,LANTERN);s.put(3,1,1,s.face(ANVIL,EAST));
    }
    private static void smokehouse(RelicSite s){
        s.column(-2,-1,1,7,COBBLED_DEEPSLATE);s.put(-2,1,0,s.face(SMOKER,SOUTH));
        s.put(-2,2,0,LANTERN);s.put(-2,8,-1,DEEPSLATE_BRICK_SLAB);
        for(int i=-3;i<=3;i+=6)s.column(i,-1,1,4,SPRUCE_LOG);
        s.box(-3,4,-1,3,4,-1,s.aligned(STRIPPED_SPRUCE_LOG,true));s.put(-2,4,-1,COBBLED_DEEPSLATE);
        for(int i=0;i<=2;i++){
            s.put(i,3,-1,CHAIN);s.put(i,2,-1,i==1?GRAY_WOOL:LIGHT_GRAY_WOOL);
            s.box(i,1,0,i,1,1,s.aligned(SPRUCE_LOG,false));
        }
        for(int i=-4;i<=4;i++){
            if(i!=-2)s.put(i,5,-1,DEEPSLATE_TILES);
            for(int k:Civic.SIDES)s.stair(i,4,-1+k,DEEPSLATE_TILE_STAIRS,k<0?SOUTH:NORTH);
        }
    }
    private static void sailmaker(RelicSite s){
        s.column(-3,-2,1,7,STRIPPED_OAK_LOG);
        s.column(3,-2,1,4,STRIPPED_OAK_LOG);
        s.box(-3,4,-2,3,4,-2,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        for(int x=-2;x<=2;x++){
            int h=1+(x+2)/2;
            s.column(x,-2,h,3,x==-2?BLUE_WOOL:WHITE_WOOL);
            if(x<=0)s.put(x,5,-2,WHITE_WOOL);
        }
        s.put(-2,6,-2,BLUE_WOOL);
        s.put(-3,8,-2,LANTERN);
        s.put(3,1,0,BARREL);s.put(2,1,0,s.face(LOOM,SOUTH));
        s.put(-3,1,1,WHITE_WOOL);s.put(-2,1,1,BLUE_WOOL);
    }
    private static void cistern(RelicSite s){
        s.box(-2,1,-2,2,1,0,SMOOTH_SANDSTONE);
        s.box(-1,1,-1,1,1,-1,WATER);
        for(int k:Civic.SIDES){
            s.column(3*k,-1,1,5,CUT_SANDSTONE);
            s.put(3*k,6,-1,CHISELED_SANDSTONE);
            s.put(3*k,7,-1,LANTERN);
            s.put(3*k,1,1,TERRACOTTA);s.put(3*k,2,1,POTTED_CACTUS);
        }
        for(int x=-3;x<=3;x++)for(int z=-2;z<=0;z++)
            s.put(x,4+abs(x)/2,z,z==-1?ORANGE_WOOL:WHITE_WOOL);
    }
    private static void dyehouse(RelicSite s){
        for(int k:Civic.SIDES){
            s.column(3*k,-2,1,5,STRIPPED_MANGROVE_LOG);
            s.put(3*k,6,-2,LANTERN);
            s.put(3*k,1,1,WATER_CAULDRON);
        }
        s.box(-3,5,-2,3,5,-2,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        for(int x=-2;x<=2;x++)if((x&1)==0)
            s.column(x,-2,1+s.roll(x,1,0,2),4,x<0?PINK_WOOL:x==0?MAGENTA_WOOL:RED_WOOL);
        s.put(2,1,0,s.face(LOOM,SOUTH));
    }
    private static void thresh(RelicSite s){
        for(int x=-3;x<=2;x++){
            int h=1+s.roll(x,1,0,2);
            s.column(x,-2,1,h,HAY_BLOCK);
            s.put(x,1,-1,s.aligned(HAY_BLOCK,true));
        }
        s.put(3,1,-1,BARREL);s.put(3,2,-1,LANTERN);
        s.put(-3,1,1,COMPOSTER);
        s.put(2,1,1,s.face(GRINDSTONE,SOUTH));
    }
}
