package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.SeaOutlookPlan.*;
import static cn.crownatlas.SeaOutlook.R;
import static cn.crownatlas.Relief.SEA;
import static java.lang.Math.*;

final class SeaOutlookPainter {
    private SeaOutlookPainter(){}
    static void paint(Painter p){
        var s=SeaOutlook.chunk(p.x0>>4,p.z0>>4);
        if(s==null)return;
        var plan=SeaOutlookPlan.of(s);
        int reach=ReefFoot.REACH;
        var foot=ReefFoot.of(s);
        for(int x=max(p.x0,s.x()-reach);x<=min(p.x0+15,s.x()+reach);x++)
            for(int z=max(p.z0,s.z()-reach);z<=min(p.z0+15,s.z()+reach);z++){
                int u=s.u(x,z),v=s.v(x,z),index=ReefFoot.column(u,v);
                var cell=p.cell(x,z);
                if(!cell.water()||cell.road()||cell.reserved()||cell.span()||cell.quay()||cell.spur())continue;
                int top=foot.top(index,cell.bed());
                if(top>cell.bed())p.solid(x,cell.bed()+1,top,z,block(foot.rock(index)));
                if(abs(u)>R||abs(v)>R)continue;
                int col=column(u,v);
                var base=plan.get(col,BOTTOM);
                if(base!=Tile.SKIP&&top<SEA+BOTTOM-1)p.solid(x,top+1,SEA+BOTTOM-1,z,block(base));
                for(int y=max(BOTTOM,cell.bed()+1-SEA);y<=TOP;y++){
                    var tile=plan.get(col,y);
                    if(tile!=Tile.SKIP)p.set(x,y+SEA,z,block(tile));
                }
            }
    }
    private static Block block(Tile t){
        return switch(t){
            case SKIP -> throw new IllegalArgumentException("empty sea column");
            case SLATE -> DEEPSLATE;
            case TUFF -> TUFF;
            case BASALT -> BASALT;
            case CHALK -> CALCITE;
            case SAND -> SMOOTH_SANDSTONE;
            case MOSS -> MOSSY_COBBLESTONE;
            case GRANITE -> GRANITE;
            case ICE -> PACKED_ICE;
            case SNOW -> SNOW_BLOCK;
            case WALL -> STONE_BRICKS;
            case ASH -> POLISHED_BLACKSTONE_BRICKS;
            case RUST -> RED_TERRACOTTA;
            case WOOD -> DARK_OAK_WOOD;
            case BOARD -> SPRUCE_PLANKS;
            case OAK -> STRIPPED_OAK_WOOD;
            case RAIL -> SPRUCE_FENCE;
            case ROPE -> CHAIN;
            case IRON -> POLISHED_DEEPSLATE;
            case GILT -> YELLOW_TERRACOTTA;
            case COPPER -> WAXED_WEATHERED_CUT_COPPER;
            case TILE -> DEEPSLATE_TILES;
            case CLOTH -> WHITE_WOOL;
            case RED -> RED_WOOL;
            case BLUE -> BLUE_WOOL;
            case HONEY -> OCHRE_FROGLIGHT;
            case COOL -> SEA_LANTERN;
            case PEARL -> PEARLESCENT_FROGLIGHT;
            case EAVE -> WAXED_WEATHERED_CUT_COPPER_SLAB;
            case STEP -> SPRUCE_SLAB;
            case FLINT -> ANDESITE;
            case KELP -> MOSS_BLOCK;
            case SHUTTER -> DARK_OAK_PLANKS;
            case THATCH -> HAY_BLOCK;
        };
    }
}
