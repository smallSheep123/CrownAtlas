package cn.crownatlas;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Local weather follows the real server cycle and only shades open air.
 * Terrain generation, time, gamerules, precipitation and tick rate stay vanilla. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class RoadWeather {
    private RoadWeather(){}
    private static final int[] DX={0,12,-12,0,0},DZ={0,0,0,12,-12};
    private static ClientLevel world;
    private static float marsh,sea,snow,open,damp,aboard;
    private static int age;
    private static BlockPos last;
    private static RoadAir air;
    static float coast(ClientLevel level){return level==world?sea:0;}

    private static void sample(ClientLevel level,BlockPos eye,boolean fresh){
        float low=0,coast=0,ice=0,weight=0;
        for(int i=0;i<DX.length;i++){
            var pos=eye.offset(DX[i],0,DZ[i]);
            var column=level.getChunkSource().getChunk(pos.getX()>>4,pos.getZ()>>4,ChunkStatus.FULL,false);
            if(column==null)continue;
            var zone=level.getBiome(pos);
            int w=i==0?2:1;
            weight+=w;
            if(zone.is(Biomes.SWAMP)||zone.is(Biomes.RIVER))low+=w;
            // A deck can be in the meadow biome a few blocks above the lake.
            // Use the water surface, not just the eye's biome, in port.
            else if(zone.is(Biomes.BEACH)||zone.is(Biomes.OCEAN))coast+=w;
            else if(eye.getY()<99){
                int surface=column.getHeight(Heightmap.Types.MOTION_BLOCKING,pos.getX(),pos.getZ());
                if(surface==Relief.SEA&&column.getFluidState(pos.atY(surface)).is(FluidTags.WATER))coast+=w;
            }
            if(zone.value().getPrecipitationAt(pos)==Biome.Precipitation.SNOW)ice+=w;
        }
        if(weight==0)return;
        float ease=fresh?1:.17f;
        float lowAir=1-Mth.clamp((eye.getY()-83)/36f,0,1);
        marsh=Mth.lerp(ease,marsh,low/weight*lowAir);
        sea=Mth.lerp(ease,sea,Math.min(1,coast/weight*2)*lowAir);
        snow=Mth.lerp(ease,snow,ice/weight);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        var level=mc.level;
        if(level==null||mc.player==null||!HighlandSky.KEY.equals(level.dimensionType().effectsLocation())){
            world=null;air=null;last=null;return;
        }
        if(mc.isPaused())return;
        Camera camera=mc.gameRenderer.getMainCamera();
        if(!camera.isInitialized()||camera.getEntity()==null||camera.getEntity().level()!=level)return;
        var eye=camera.getBlockPosition();
        if(level.getChunkSource().getChunk(eye.getX()>>4,eye.getZ()>>4,ChunkStatus.FULL,false)==null){
            air=null;return;
        }
        boolean fresh=world!=level||last==null||last.distSqr(eye)>48*48;
        float rain=level.getRainLevel(1);
        if(fresh){
            age=0;
            if(world!=level)damp=rain;
            world=level;
        }
        if(age++%5==0)sample(level,eye,fresh);
        last=eye.immutable();
        // Cached vessel, once per client tick. A gradual transition keeps
        // mist from snapping at the gangway or during a short hop.
        float deck=camera.getEntity()==mc.player&&SailClient.onDeck()?1:0;
        aboard=fresh?deck:Mth.approach(aboard,deck,.05f);
        float sky=Mth.clamp((level.getBrightness(LightLayer.SKY,eye)-5)/10f,0,1);
        open=fresh?sky:Mth.lerp(.096f,open,sky);
        // After a shower the low ground holds moisture for about a minute.
        damp=Math.max(rain,damp-1/1200f);
        air=RoadAir.at(level.getDayTime(),rain,level.getThunderLevel(1),marsh,sea,snow,open,damp);
    }
    private static boolean allowed(Camera camera){
        if(air==null||world!=Minecraft.getInstance().level||camera.getFluidInCamera()!=FogType.NONE)return false;
        return !(camera.getEntity() instanceof LivingEntity living&&
                (living.hasEffect(MobEffects.BLINDNESS)||living.hasEffect(MobEffects.DARKNESS)));
    }
    @SubscribeEvent(priority=EventPriority.LOW)
    public static void distance(ViewportEvent.RenderFog event){
        if(event.getMode()!=FogRenderer.FogMode.FOG_TERRAIN||event.getType()!=FogType.NONE||
                !allowed(event.getCamera()))return;
        float far=event.getFarPlaneDistance(),near=event.getNearPlaneDistance();
        if(!Float.isFinite(far)||!Float.isFinite(near)||far<50||near<=0||near>=far)return;
        float start=air.start(near,far,aboard),end=air.end(far,aboard);
        if(start>=near&&end>=far)return;
        event.setNearPlaneDistance(start);
        event.setFarPlaneDistance(end);
        event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOW)
    public static void colour(ViewportEvent.ComputeFogColor event){
        if(!allowed(event.getCamera()))return;
        float r=event.getRed(),g=event.getGreen(),b=event.getBlue();
        float y=.213f*r+.715f*g+.072f*b;
        float amount=air.tint();
        event.setRed(Mth.clamp(Mth.lerp(amount,r,air.red(y)),0,1));
        event.setGreen(Mth.clamp(Mth.lerp(amount,g,air.green(y)),0,1));
        event.setBlue(Mth.clamp(Mth.lerp(amount,b,air.blue(y)),0,1));
    }
}
