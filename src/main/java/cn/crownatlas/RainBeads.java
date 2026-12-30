package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.function.Function;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.WaterDropParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Only ground impacts in the Wayfarer sky. Snow, rain curtains, swimming,
 * waterfalls and other dimensions keep their own renderers and providers. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class RainBeads {
    private RainBeads(){}
    private static boolean enabled;
    private static Points points;
    private static WeakReference<ClientLevel> owner=new WeakReference<>(null);
    private static int soundTime,ticks,attempts,drops,voices,rgb;

    static boolean compatible(Function<String,String> source){
        if(!CrownAtlas.WEAVE.equals(source.apply("textures/environment/rain.png"))||
                !"vanilla".equals(source.apply("particles/rain.json"))||
                !"vanilla".equals(source.apply("atlases/particles.json")))return false;
        for(String sprite:new String[]{"generic_0","generic_1","splash_0","splash_1","splash_2","splash_3"}){
            var path="textures/particle/"+sprite+".png";
            if(!"vanilla".equals(source.apply(path)))return false;
            String metadata=source.apply(path+".mcmeta");
            if(metadata!=null&&!"vanilla".equals(metadata))return false;
        }
        return true;
    }
    @SubscribeEvent public static void install(RegisterClientReloadListenersEvent event){
        event.registerReloadListener((ResourceManagerReloadListener)manager->{
            points=null;
            enabled=compatible(path->manager.getResource(ResourceLocation.tryParse("minecraft:"+path))
                    .map(Resource::sourcePackId).orElse(null));
        });
    }

    // The coloured splash sprites contain pixels with zero red. Multiplying
    // those colours cannot produce a neutral bead. Reuse one- and two-pixel
    // white marks already stitched into the particle atlas instead.
    private record Points(TextureAtlasSprite dot,TextureAtlasSprite pair) implements SpriteSet {
        public TextureAtlasSprite get(int age,int life){return age==0?pair:dot;}
        public TextureAtlasSprite get(RandomSource random){return random.nextBoolean()?pair:dot;}
        // ParticleEngine registers this specific atlas with TextureManager in 1.20.1.
        @SuppressWarnings("deprecation")
        static Points find(Minecraft mc){
            if(!(mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES,null) instanceof TextureAtlas atlas))
                return null;
            var a=ResourceLocation.tryParse("minecraft:generic_0");
            var b=ResourceLocation.tryParse("minecraft:generic_1");
            var dot=atlas.getSprite(a);
            var pair=atlas.getSprite(b);
            if(!dot.contents().name().equals(a)||!pair.contents().name().equals(b))return null;
            return new Points(dot,pair);
        }
    }
    static int colour(float light){
        // Keep the night tint close to neutral. The particle shader still
        // applies the actual light map, including warm local block light.
        float day=Math.min(1,Math.max(0,(light-.18f)*2));
        return Math.round(111+12*day)<<16|Math.round(113+28*day)<<8|Math.round(110+45*day);
    }
    static int budget(float intensity,boolean fancy,boolean reduced){
        float rain=fancy?intensity:intensity*.5f;
        return (int)(100*rain*rain)/(reduced?2:1);
    }
    private static boolean ready(ClientLevel level,BlockPos eye){
        // Include the biome sampler's neighbouring noise cells.
        int x=eye.getX(),z=eye.getZ();
        for(int i=(x-14)>>4;i<=(x+14)>>4;i++)for(int j=(z-14)>>4;j<=(z+14)>>4;j++)
            if(level.getChunkSource().getChunk(i,j,ChunkStatus.FULL,false)==null)return false;
        return true;
    }

    static boolean tick(ClientLevel level,int tick,Camera camera){
        if(!enabled||!HighlandSky.KEY.equals(level.dimensionType().effectsLocation()))return false;
        var mc=Minecraft.getInstance();
        if(mc.level!=level||!camera.isInitialized()||level.getRainLevel(1)<=0)return false;
        var status=mc.options.particles().get();
        if(status==ParticleStatus.MINIMAL)return false;
        var eye=camera.getBlockPosition();
        if(!ready(level,eye))return false;
        if(points==null&&(points=Points.find(mc))==null)return false;
        if(owner.get()!=level){
            owner=new WeakReference<>(level);
            soundTime=ticks=attempts=drops=voices=0;
        }
        // Forge's dimension hook owns both impacts and weather sound when
        // it returns true. Keep the 1.20.1 sample budget and sound cadence.
        boolean reduced=status==ParticleStatus.DECREASED;
        int count=budget(level.getRainLevel(1),Minecraft.useFancyGraphics(),reduced);
        var random=RandomSource.create(tick*312987231L);
        rgb=colour(level.getSkyDarken(1f));
        ticks++;attempts+=count;
        BlockPos last=null;
        for(int i=0;i<count;i++){
            var column=eye.offset(random.nextInt(21)-10,0,random.nextInt(21)-10);
            var sky=level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING,column);
            if(sky.getY()<=level.getMinBuildHeight()||Math.abs(sky.getY()-eye.getY())>10||
                    level.getBiome(sky).value().getPrecipitationAt(sky)!=Biome.Precipitation.RAIN)continue;
            last=sky.below();
            var state=level.getBlockState(last);
            var fluid=state.getFluidState();
            double u=random.nextDouble(),v=random.nextDouble();
            double top=state.getCollisionShape(level,last).max(Direction.Axis.Y,u,v);
            double x=last.getX()+u,z=last.getZ()+v,y=last.getY()+Math.max(top,fluid.getHeight(level,last));
            if(fluid.is(FluidTags.LAVA)||state.is(Blocks.MAGMA_BLOCK)||CampfireBlock.isLitCampfire(state)){
                level.addParticle(ParticleTypes.SMOKE,x,y,z,0,0,0);
                continue;
            }
            // createParticle enqueues the provider's particle exactly once.
            // Apply LevelRenderer's normal reduced-status admission as well.
            if(reduced&&level.random.nextInt(3)==0)continue;
            var p=mc.particleEngine.createParticle(ParticleTypes.RAIN,x,y,z,0,0,0);
            if(p!=null&&p.getClass()==WaterDropParticle.class){
                ((WaterDropParticle)p).pickSprite(points);
                p.setColor((rgb>>16)/255f,(rgb>>8&255)/255f,(rgb&255)/255f);
                drops++;
            }
        }
        if(last!=null&&random.nextInt(3)<soundTime++){
            soundTime=0;voices++;
            boolean roof=last.getY()>eye.getY()+1&&level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING,eye).getY()>eye.getY();
            level.playLocalSound(last,roof?SoundEvents.WEATHER_RAIN_ABOVE:SoundEvents.WEATHER_RAIN,
                    SoundSource.WEATHER,roof?.1f:.2f,roof?.5f:1,false);
        }
        return true;
    }
    record Sample(boolean enabled,int ticks,int attempts,int drops,int voices,int rgb){}
    static Sample sample(ClientLevel level){
        return owner.get()==level?new Sample(enabled,ticks,attempts,drops,voices,rgb):new Sample(enabled,0,0,0,0,0);
    }
}
