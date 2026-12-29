package cn.crownatlas;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.AtlasSmoke.*;

/** This check runs on live columns, after world generation. The sign,
 * the closest camera and the goods should all describe the same trade. */
final class AtlasSmokeMarkets {
    static void visit(ServerLevel level,String label){
        if(!label.startsWith("stall_"))return;
        String[] bits=label.split("_");
        var town=Atlas.graph.towns.get(Integer.parseInt(bits[1]));
        var f=SettlementPlan.get(town.id()).forum;
        int index=Integer.parseInt(bits[2]),d=f.gate;
        int[] offset=f.stands.get(index);
        int cx=town.x()+offset[0],cz=town.z()+offset[1],floor=Atlas.at(cx,cz).y();
        var type=f.procession.get(index);
        Block expected=switch(type){
            case BALANCE->CHAIN; case ORE->RAW_IRON_BLOCK; case TOOLS->GRINDSTONE;
            case FLETCHER->FLETCHING_TABLE; case BOOKS->BOOKSHELF;
            case SCRIBE,NAVIGATOR->CARTOGRAPHY_TABLE;
            case DYER->WATER_CAULDRON; case LOOM->LOOM; case FLAGS->SEA_LANTERN;
            case FELT->WHITE_WOOL; case FISH->SMOKER; case ICE->BLUE_ICE;
            case SALT->QUARTZ_BRICKS; case TIMBER->STONECUTTER;
            case HERBS->POTTED_FERN; case CANDLES->YELLOW_CANDLE;
            case HONEY->BEEHIVE; case AMBER->ORANGE_STAINED_GLASS;
            case SPICES->POTTED_CACTUS; case GRAIN->HAY_BLOCK; case PRODUCE->MELON;
        };
        int wares=0,clear=0,found=0;
        var pos=new BlockPos.MutableBlockPos();
        for(int u=-3;u<=3;u++)for(int v=-3;v<=3;v++){
            int x=cx+DX[d]*u-DZ[d]*v,z=cz+DZ[d]*u+DX[d]*v;
            if(Math.abs(v)<=1){
                for(int i=1;i<=8;i++){
                    var state=level.getBlockState(pos.set(x,floor+i,z));
                    if(!state.isAir())wares++;
                    if(state.is(expected))found++;
                }
            }else{
                int y=Atlas.at(x,z).y();
                boolean open=f.tile(x-town.x(),z-town.z())>0;
                for(int j=2;j<=3;j++){
                    pos.set(x,y+j,z);
                    var state=level.getBlockState(pos);
                    if(!state.getFluidState().isEmpty()||!state.getCollisionShape(level,pos).isEmpty())open=false;
                }
                if(open)clear++;
            }
        }
        boolean ok=clear==28&&wares>5&&found>0;
        log("STALL name="+label+" trade="+type+" pass="+ok+" flanks="+clear+"/28 blocks="+wares+" goods="+found);
    }
}
