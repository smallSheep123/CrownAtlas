package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import java.util.*;
import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;
import static cn.crownatlas.Relief.SEA;

/** Cross-check the actual generated blocks with the reserved bridge
 * aperture. A successful boat alone proves very little about a tall mast. */
final class AtlasSmokeSpan {
    private AtlasSmokeSpan(){}
    static void audit(ServerLevel world,String key){
        if(!key.startsWith("under_"))return;
        int id=Integer.parseInt(key.substring(6));
        var s=RiverSpan.ordered().get(id);
        var r=s.river;
        int mid=r.v(s.x,s.z);
        int seen=0,water=0,air=999,depth=999,open=0;
        var here=new BlockPos.MutableBlockPos();
        for(int v=mid-36;v<=mid+36;v++)for(int u=-Outflow.FAIRWAY;u<=Outflow.FAIRWAY;u++){
            int x=r.east(v,u),z=r.south(v,u);
            var cell=Atlas.at(x,z);
            int draft=SEA-cell.bed();
            check(draft>=4,"shallow fairway "+x+" "+z);
            depth=Math.min(depth,draft);
            for(int dy=0;dy<Math.min(8,draft);dy++){
                check(world.getFluidState(here.set(x,SEA-dy,z)).is(FluidTags.WATER),"dry fairway "+here);
                water++;
            }
            for(int dy=1;dy<=RiverSpan.AIR;dy++){
                check(world.getBlockState(here.set(x,SEA+dy,z)).isAir(),"obstruction under bridge "+here);
                open++;
            }
            if(!cell.road())continue;
            check(cell.span(),"filled channel "+x+" "+z);
            int first=SEA+1+RiverSpan.AIR;
            while(first<=cell.y()&&world.getBlockState(here.set(x,first,z)).isAir())first++;
            int height=first-SEA-1;
            check(first<cell.y()&&height>=RiverSpan.air(x,z,cell),"soffit mismatch "+x+" "+z);
            air=Math.min(air,height);
            seen++;
        }
        check(seen>0&&air>=RiverSpan.AIR&&depth>=4,"unsurveyed bridge "+key);
        log("MAST id="+id+" pass=true form="+s.form+" arch="+seen+" depth="+depth+
            " air="+air+" wet="+water+" clear="+open);
    }
}
