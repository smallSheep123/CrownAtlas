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
    // The original under_* rows sample a fixed width on the coordinate
    // axes. For a shipping panorama test the swept beam normal to bends,
    // including cells clipped by corners and both chart directions.
    private static Collection<BlockPos> columns(Outflow.Channel r,int mid,boolean shipping){
        if(!shipping){
            var cells=new ArrayList<BlockPos>();
            for(int v=mid-36;v<=mid+36;v++)for(int u=-Outflow.FAIRWAY;u<=Outflow.FAIRWAY;u++)
                cells.add(new BlockPos(r.east(v,u),0,r.south(v,u)));
            return cells;
        }
        var cells=new LinkedHashSet<BlockPos>();
        final int half=34;
        final double radius=half+Math.sqrt(.5);
        for(int origin:new int[]{r.head,r.end}){
            int low=mid-36-half;
            for(int v=low-Math.floorMod(low-origin,12);v<=mid+36+half;v+=12){
                int ax=r.x(v),az=r.z(v),bx=r.x(v+12),bz=r.z(v+12);
                double dx=bx-ax,dz=bz-az,len=dx*dx+dz*dz;
                for(int x=Math.min(ax,bx)-half;x<=Math.max(ax,bx)+half;x++)
                    for(int z=Math.min(az,bz)-half;z<=Math.max(az,bz)+half;z++){
                        if(Math.abs(r.v(x,z)-mid)>36)continue;
                        double f=Relief.clamp(((x-ax)*dx+(z-az)*dz)/len);
                        double u=x-ax-f*dx,w=z-az-f*dz;
                        if(u*u+w*w<=radius*radius)cells.add(new BlockPos(x,0,z));
                    }
            }
        }
        return cells;
    }
    static void audit(ServerLevel world,String key){
        boolean shipping=key.startsWith("outlet_");
        if(!shipping&&!key.startsWith("under_"))return;
        int id=Integer.parseInt(key.substring(shipping?7:6));
        var s=RiverSpan.ordered().get(id);
        var r=s.river;
        int mid=r.v(s.x,s.z);
        int seen=0,water=0,air=999,depth=999,open=0;
        var here=new BlockPos.MutableBlockPos();
        var samples=columns(r,mid,shipping);
        for(var column:samples){
            int x=column.getX(),z=column.getZ();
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
        if(shipping){
            check(open>=69*73*23&&air>=23&&depth>=4,"short shipping sweep "+key);
            log("OUTLET id="+id+" centre="+s.x+","+s.z+" width=68 columns="+samples.size()+
                    " depth="+depth+" air="+air+" clear="+open);
        }
        log("MAST id="+id+" pass=true form="+s.form+" arch="+seen+" depth="+depth+
            " air="+air+" wet="+water+" clear="+open);
    }
}
