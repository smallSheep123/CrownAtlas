package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import static cn.crownatlas.AtlasSmoke.log;
import static java.lang.Math.*;

/** Collision survey of the generated level, independent of the drawing routines.
 * Sample at quarter-block intervals using a player's width, height and step limit. */
final class AtlasSmokeSeats {
    private final ServerLevel level;
    private final CityPlan city;
    private final Estate q;
    private int samples;
    private boolean valid=true;
    static void visit(ServerLevel level,String name){
        if(!name.startsWith("hall_"))return;
        String key=name.substring(5).toUpperCase(Locale.ROOT);
        var town=Atlas.graph.towns.stream().filter(t->t.kind()==4&&
                CityPlan.of(t).estate.key.equals(key)).findFirst().orElseThrow();
        new AtlasSmokeSeats(level,CityPlan.of(town));
    }
    private AtlasSmokeSeats(ServerLevel level,CityPlan city){
        this.level=level;this.city=city;q=city.estate;
        // The colliding player footprint straddles adjacent chunk borders.
        for(int a=0;a<=144;a+=16)for(int b=0;b<=144;b+=16){
            int i=(city.t.x()+city.rx(a,-b))>>4,j=(city.t.z()+city.rz(a,-b))>>4;
            if(!level.hasChunk(i,j))level.getChunk(i,j);
        }
        var from=q.entry;
        double y=q.datum(city)+1;
        for(int i=1;i<q.approach.length;i++){
            var b=q.approach[i];y=segment(from,b,y,q.datum(city));from=b;
        }
        for(var b:q.audience){
            y=segment(from,b,y,q.floorY(city));from=b;
        }
        from=q.side[0];y=q.floorY(city)+1+from.h();
        for(int i=1;i<q.side.length;i++){
            var b=q.side[i];y=segment(from,b,y,q.floorY(city));from=b;
        }
        // Full roof silhouette, sampled from the real server heightmap.
        byte[] bytes=new byte[130*130];
        int high=0;
        for(int v=6;v<=135;v++)for(int u=-66;u<=63;u++){
            int x=city.t.x()+city.rx(u+72,-v),z=city.t.z()+city.rz(u+72,-v);
            if(!level.hasChunk(x>>4,z>>4))level.getChunk(x>>4,z>>4);
            int h=level.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1-q.datum(city);
            high=max(high,h);
            bytes[(135-v)*130+u+66]=(byte)max(0,min(255,64+h));
        }
        try{
            Path path=Path.of("screenshots","roof-"+q.name()+".bin");
            Files.createDirectories(path.getParent());Files.write(path,bytes);
        }catch(IOException ex){throw new IllegalStateException(ex);}
        log("ROYAL plan="+q+" pass="+valid+" samples="+samples+" maxHeight="+high+
            " rise="+q.rise+" seat="+RoyalPlan.x(city,q.seat)+","+RoyalPlan.z(city,q.seat));
    }
    private double segment(RoyalPlan.Stop a,RoyalPlan.Stop b,double y,int base){
        int count=(abs(b.u()-a.u())+abs(b.v()-a.v()))*4;
        double x0=RoyalPlan.x(city,a)+.5,z0=RoyalPlan.z(city,a)+.5;
        double dx=(RoyalPlan.x(city,b)+.5-x0)/count,dz=(RoyalPlan.z(city,b)+.5-z0)/count;
        for(int i=0;i<=count;i++){
            samples++;
            double x=x0+i*dx,z=z0+i*dz;
            AABB search=new AABB(x-.299,y-1.05,z-.299,x+.299,y+.601,z+.299);
            double next=Double.NEGATIVE_INFINITY;
            for(var shape:level.getBlockCollisions(null,search))
                for(var box:shape.toAabbs())if(box.intersects(search))next=max(next,box.maxY);
            boolean ok=abs(next-y)<=.601;
            if(ok){
                AABB body=new AABB(x-.299,next+.001,z-.299,x+.299,next+1.799,z+.299);
                ok=!level.getBlockCollisions(null,body).iterator().hasNext()&&!level.containsAnyLiquid(body);
            }
            if(!ok){
                log("ROYAL_GAP "+q+" "+a+" -> "+b+" xyz="+x+","+y+","+z+" to="+next+
                        " at="+level.getBlockState(BlockPos.containing(x,y+.03,z)));
                valid=false;return base+b.h()+1;
            }
            y=next;
        }
        if(abs(y-base-b.h()-1)>.61){
            valid=false;log("ROYAL_FLOOR "+q+" "+b+" actual="+y+" expected="+(base+b.h()+1));
        }
        return y;
    }
}
