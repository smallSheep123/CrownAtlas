package cn.crownatlas;

import java.util.Locale;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;

/** Traverse each arm on real blocks, on either flank of the market island.
 * Hold the server chunks while probing underneath archways and canopies. */
final class AtlasSmokeStreets {
    static void visit(ServerLevel level,String name){
        if(!name.startsWith("street_"))return;
        String key=name.substring(7).toUpperCase(Locale.ROOT);
        var town=Atlas.graph.towns.stream().filter(t->t.kind()==4&&
            CityPlan.of(t).estate.key.equals(key)).findFirst().orElseThrow();
        new AtlasSmokeStreets(level,CityPlan.of(town));
    }
    private final ServerLevel level;
    private final CityPlan city;
    private int steps;
    private int failX,failZ;
    private AtlasSmokeStreets(ServerLevel level,CityPlan city){
        this.level=level;this.city=city;
        int open=0,gates=0;
        for(int d=0;d<4;d++){
            if(city.hasGate(d))gates++;
            boolean ok=false;
            for(int flank:new int[]{3,-3,4,-4})if(run(d,flank)){ok=true;break;}
            if(ok)open++;
            else AtlasSmoke.log("GATE_BLOCKED "+city.estate+" d="+d+" x="+failX+" z="+failZ);
        }
        AtlasSmoke.log("STREETS plan="+city.estate+" arms="+open+" gates="+gates+" samples="+steps+" pass="+(open==4));
    }
    private boolean run(int d,int flank){
        double old=Double.NaN;
        for(int at=9;at<=city.radius[d]+(city.hasGate(d)?16:-16);at++){
            int cross=city.streets.offset(d,at)+flank;
            int x=city.t.x()+DX[d]*at-DZ[d]*cross,z=city.t.z()+DZ[d]*at+DX[d]*cross;
            if(!level.hasChunk(x>>4,z>>4))level.getChunk(x>>4,z>>4);
            var planned=Atlas.at(x,z);
            double y=planned.y()+1+(planned.step()?.5:0);
            double floor=Double.NEGATIVE_INFINITY;
            AABB feet=new AABB(x+.201,y-.64,z+.201,x+.799,y+.60,z+.799);
            for(var part:level.getBlockCollisions(null,feet))
                for(var shape:part.toAabbs())if(shape.intersects(feet))floor=max(floor,shape.maxY);
            steps++;failX=x;failZ=z;
            if(!Double.isFinite(floor)||abs(floor-y)>.6||abs(old-floor)>.6)return false;
            AABB body=new AABB(x+.201,floor+.001,z+.201,x+.799,floor+1.799,z+.799);
            if(level.getBlockCollisions(null,body).iterator().hasNext()||level.containsAnyLiquid(body))return false;
            old=floor;
        }
        return true;
    }
}
