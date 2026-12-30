package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static cn.crownatlas.AtlasSmoke.log;

/** Drive only the temporary server's normal weather packets. Never synthesize
 * client rain, change a production save, or shorten the client's fade. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWeather {
    private AtlasSmokeWeather(){}
    private static boolean previous;
    private static float near,far;
    private static boolean applied;
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void planes(ViewportEvent.RenderFog e){
        if(e.getMode()!=FogRenderer.FogMode.FOG_TERRAIN)return;
        near=e.getNearPlaneDistance();far=e.getFarPlaneDistance();applied=e.isCanceled();
    }
    private static boolean storm(View v){return v.name().startsWith("storm_");}
    private static boolean wet(View v){return storm(v)||v.name().startsWith("rain_");}
    private static boolean scene(View v){return wet(v)||v.name().startsWith("sky_");}

    static void set(ServerLevel level,View v){
        if(!scene(v)&&!previous)return;
        previous=wet(v);
        level.setWeatherParameters(wet(v)?0:1_000_000,wet(v)?1_000_000:0,wet(v),storm(v));
    }
    static boolean ready(Minecraft mc,View v){
        if(!scene(v))return true;
        var level=mc.level;
        return Math.abs(level.getRainLevel(1)-(wet(v)?1:0))<.005f&&
                Math.abs(level.getThunderLevel(1)-(storm(v)?1:0))<.005f;
    }
    static void inspect(Minecraft mc,View v){
        if(!scene(v)&&!v.name().startsWith("refuge_"))return;
        AtlasSmokeWetRoad.inspect(mc,v.name());
        AtlasSmokeTide.inspect(mc,v.name());
        if(v.name().startsWith("sky_reef_")||v.name().startsWith("storm_reef_")){
            var path=StormSail.SUN;
            boolean below=mc.gameRenderer.getMainCamera().getPosition().y<StormWake.SURFACE;
            log("SEAGLASS view="+v.name()+" live="+path.visible(mc.level)+" faces="+path.view().faces+
                    " glints="+path.view().flashes+" scans="+path.scanned+" below="+below);
            AtlasSmoke.check(below?!path.visible(mc.level):path.visible(mc.level)&&path.view().faces>0,
                    "reflection state "+v.name());
            var reef=StormSail.TIDE.reef();
            if(below)AtlasSmoke.check(reef==null,"underwater crest");
            else{
                AtlasSmoke.check(reef!=null&&reef.probes<=32&&reef.foam>0&&
                        reef.foam+reef.spray<=ReefBreak.HIGH_LIMIT,"reef break "+v.name());
                log("REEF_BREAK view="+v.name()+" site="+reef.site.id()+" probes="+reef.probes+
                        " foam="+reef.foam+" spray="+reef.spray);
            }
        }
        AtlasSmokePortGulls.inspect(mc,v.name());
        var level=mc.level;
        var pos=mc.gameRenderer.getMainCamera().getBlockPosition();
        var biome=level.getBiome(pos);
        log("WEATHER view="+v.name()+" rain="+level.getRainLevel(1)+" storm="+level.getThunderLevel(1)+
                " biome="+biome.unwrapKey().orElseThrow().location()+" precipitation="+biome.value().getPrecipitationAt(pos)+
                " eye="+pos+" coverY="+level.getHeight(Heightmap.Types.MOTION_BLOCKING,pos.getX(),pos.getZ())+
                " sky="+level.canSeeSky(pos)+" exposed="+level.isRainingAt(pos)+
                " fog="+applied+" near="+near+" far="+far);
        log("SOUND view="+v.name()+" "+TrailSounds.sample(level,mc.player.getEyePosition())+
                " total="+TrailSounds.stats());
    }
}
