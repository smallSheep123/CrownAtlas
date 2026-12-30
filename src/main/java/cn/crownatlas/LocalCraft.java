package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import static cn.crownatlas.HouseFrame.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Final generation pass only. No runtime retrofit or neighbouring reads.
 * Check the complete volume before placing even the first stone footing. */
final class LocalCraft {
    private LocalCraft(){}
    private static final Direction[] FACE={Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.NORTH};

    private static boolean clear(Painter p,LocalCraftPlan site){
        for(int u=-site.width;u<=site.width;u++)for(int v=-site.depth;v<=site.depth;v++){
            int x=site.x(u,v),z=site.z(u,v);
            if((x&~15)!=p.x0||(z&~15)!=p.z0)return false;
            var c=p.cell(x,z);
            if(c.y()!=site.y||!c.reserved()||c.water()||c.road()||c.spur()||c.span()||c.quay())return false;
            var b=p.localState(x,site.y,z);
            if(!b.is(GRASS_BLOCK)&&!b.is(DIRT)&&!b.is(PODZOL)&&!b.is(STONE)&&!b.is(TUFF)&&
                    !b.is(ANDESITE)&&!b.is(TERRACOTTA)&&!b.is(RED_SANDSTONE))return false;
            for(int h=1;h<=site.height;h++){
                var above=p.localState(x,site.y+h,z);
                if(above.isAir())continue;
                if(h==1&&(above.is(GRASS)||above.is(FERN)||above.is(DANDELION)||above.is(POPPY)||
                        above.is(CORNFLOWER)||above.is(AZURE_BLUET)))continue;
                return false;
            }
        }
        return true;
    }
    static void paint(Painter p){
        var site=LocalCraftPlan.at(p.x0,p.z0);
        if(site==null||!clear(p,site))return;
        var town=Atlas.graph.towns.get(site.town);
        var f=new HouseFrame(p,site.x,site.z,FACE[site.face],site.y,town.kind(),site.town);
        var palette=new BlockState[LocalCraftPlan.Part.values().length];
        for(var e:site.build().entrySet()){
            var pt=e.getKey();
            int i=e.getValue().ordinal();
            if(palette[i]==null)palette[i]=block(f,e.getValue());
            f.put(pt.u(),pt.h(),pt.v(),palette[i]);
        }
    }
    private static BlockState block(HouseFrame f,LocalCraftPlan.Part part){
        return switch(part){
            case STONE->COBBLESTONE.defaultBlockState();
            case BRICK->STONE_BRICKS.defaultBlockState();
            case POST->STRIPPED_SPRUCE_LOG.defaultBlockState();
            case BARK->SPRUCE_LOG.defaultBlockState();
            case WHITEWOOD->BIRCH_LOG.defaultBlockState();
            case AXLE->axis(SPRUCE_LOG,f.side);
            case JOIST->axis(STRIPPED_SPRUCE_LOG,f.front);
            case LOG->axis(OAK_LOG,f.side);
            case CUT->axis(STRIPPED_OAK_LOG,f.side);
            case PLANK->OAK_PLANKS.defaultBlockState();
            case DECK->SPRUCE_PLANKS.defaultBlockState();
            case SHINGLE->DARK_OAK_SLAB.defaultBlockState();
            case LEFT->stair(SPRUCE_STAIRS,f.edge(-1),false);
            case RIGHT->stair(SPRUCE_STAIRS,f.side,false);
            case FORE->stair(SPRUCE_STAIRS,f.front,false);
            case AFT->stair(SPRUCE_STAIRS,f.face(-1),false);
            case KEEL->DARK_OAK_SLAB.defaultBlockState();
            case TRAY->top(DARK_OAK_SLAB);
            case SPAR->SPRUCE_FENCE.defaultBlockState();
            case CORD->CHAIN.defaultBlockState();
            case RAIL->rail(SPRUCE_FENCE,f.side);
            case NET->rail(OAK_FENCE,f.side);
            case LIGHT->LANTERN.defaultBlockState().setValue(HANGING,true);
            case RUNG->LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,f.face(-1));
            case BALE->axis(HAY_BLOCK,f.front);
            case GRAIN->axis(STRIPPED_BAMBOO_BLOCK,f.front);
            case LIME->WHITE_TERRACOTTA.defaultBlockState();
            case OCHRE->YELLOW_TERRACOTTA.defaultBlockState();
            case RUSSET->RED_TERRACOTTA.defaultBlockState();
            case BLUE->BLUE_WOOL.defaultBlockState();
            case WHITE->WHITE_WOOL.defaultBlockState();
            case GREEN->GREEN_WOOL.defaultBlockState();
            case REED->BAMBOO_MOSAIC.defaultBlockState();
            case TEAL->CYAN_WOOL.defaultBlockState();
        };
    }
}
