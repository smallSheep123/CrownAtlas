package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.Locale;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WetRoad.*;

/** Optional tool-only probe. In AtlasSmokeWeather.inspect add
 * AtlasSmokeWetRoad.inspect(mc,v.name()); The renderer has no test hooks. */
final class AtlasSmokeWetRoad {
    private AtlasSmokeWetRoad(){}
    private static Object snapshot(String key){
        try{
            var f=WetRoadClient.class.getDeclaredField(key);
            f.setAccessible(true);
            return f.get(null);
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
    }
    static void inspect(Minecraft mc,String name){
        if(!name.startsWith("rain_pave_")&&!name.startsWith("sky_pave_"))return;
        var level=mc.level;
        var eye=mc.gameRenderer.getMainCamera().getPosition();
        int count=(int)snapshot("count");
        double limit=(double)snapshot("limit"),poolLimit=(double)snapshot("poolLimit");
        var patches=(WetRoadClient.Patch[])snapshot("visible");
        int scanned=(int)snapshot("scanned"),surveyed=(int)snapshot("surveyed"),checked=(int)snapshot("inspected");
        check(count<=MAX_FACES&&scanned<=SCANS&&surveyed<=SURVEYS&&checked<=16,"paving cadence");
        int block=0,slab=0,cut=0,water=0;
        float peak=0;
        for(int i=0;i<count;i++){
            var p=patches[i];
            var pos=p.pos;
            var chunk=WetRoadClient.loaded(level,pos.getX(),pos.getZ());
            check(WetRoadClient.intact(chunk,p)&&p.state.getFluidState().isEmpty(),"stale or waterlogged "+pos);
            var air=pos.above();
            check(chunk.getHeight(Heightmap.Types.WORLD_SURFACE,pos.getX()&15,pos.getZ()&15)==pos.getY()
                    &&chunk.getBlockState(air).isAir()&&level.canSeeSky(air)
                    &&level.getBiome(air).value().getPrecipitationAt(air)==Biome.Precipitation.RAIN,
                    "must be an exposed rainy course "+pos);
            if(p.state.getBlock() instanceof SlopingStreet){
                int code=SlopingStreet.code(p.state);
                for(int j=0;j<4;j++)check(p.top.y(j)==SlopingStreet.corner(code,j),"street corner");
                check(p.top.y(4)==SlopingStreet.heightAt(code,.5,.5),"street centre");
            }else check(p.top.y(4)==p.state.getCollisionShape(chunk,pos)
                    .max(net.minecraft.core.Direction.Axis.Y),"course height "+pos);
            double d2=eye.distanceToSqr(pos.getX()+.5,pos.getY()+p.top.y(4),pos.getZ()+.5);
            check(p.pool==null||p.top.flat(),"puddle on slope");
            if(d2>=limit||p.damp*attenuation(d2,limit)<.009f)continue;
            if(p.top==BLOCK)block++;
            else if(p.top==SLAB)slab++;
            else cut++;
            peak=Math.max(peak,p.damp);
            if(p.pool!=null&&water<MAX_POOLS&&poolStrength(p.damp)*attenuation(d2,poolLimit)>=.01f)water++;
        }
        log(String.format(Locale.ROOT,"WET_ROAD view=%s count=%d blocks=%d slabs=%d cuts=%d puddles=%d peak=%.3f scans=%d surveys=%d inspected=%d",
                name,count,block,slab,cut,water,peak,scanned,surveyed,checked));
        switch(name){
            case "sky_pave_cart_dry","sky_pave_cart_after","sky_pave_stone_dry",
                 "rain_pave_snow","rain_pave_dune","rain_pave_bridge","rain_pave_inn" ->
                check(count==0,"unexpected wet road "+name);
            case "rain_pave_cart" -> check(peak>.9f&&water>0&&count>30,"earthen ruts");
            case "rain_pave_stone" -> check(peak>.9f&&cut>0&&count>30,"stone taper");
            case "sky_pave_cart_damp" -> check(peak>0&&peak<.94f&&level.getRainLevel(1)<.005f,"drying");
        }
    }
}
