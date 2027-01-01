package cn.crownatlas;

import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import static cn.crownatlas.StormWake.*;

/** One bounded client pass after the water. No game particles,
 * player status, camera transforms, weather changes or navigation writes. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class StormSail {
    private StormSail(){}
    private static final WeakHashMap<Windship,StormWake> vessels=new WeakHashMap<>();
    private static final Windship[] here=new Windship[2];
    private static int quality;
    static final PortTide TIDE=new PortTide();
    static final SunPath SUN=new SunPath();
    @SubscribeEvent public static void join(EntityJoinLevelEvent e){
        if(e.getLevel().isClientSide&&e.getEntity() instanceof Windship ship)
            vessels.put(ship,new StormWake(ship.getUUID().hashCode()));
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e){
        if(e.getLevel().isClientSide&&e.getEntity() instanceof Windship ship){
            vessels.remove(ship);
            for(int i=0;i<here.length;i++)if(here[i]==ship)here[i]=null;
        }
    }

    private static LevelChunk loaded(ClientLevel level,int x,int z){
        return level.getChunkSource().getChunk(x>>4,z>>4,ChunkStatus.FULL,false);
    }
    private static boolean surface(LevelChunk chunk,int x,int z){
        return chunk!=null&&chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15)==63
                &&chunk.getBlockState(new BlockPos(x,63,z)).is(Blocks.WATER);
    }
    private static int water(ClientLevel level,ShipFrame f,int side,double u,double v,int bit){
        int x=Mth.floor(f.wx(side*u,v)),z=Mth.floor(f.wz(side*u,v));
        return surface(loaded(level,x,z),x,z)?part(side,bit):0;
    }
    private static int probes(ClientLevel level,ShipFrame f,int d){
        int water=0;
        for(int s=-1;s<=1;s+=2){
            water|=water(level,f,s,3.1,10*d,0);
            water|=water(level,f,s,4.8,0,1);
            water|=water(level,f,s,2.4,-11*d,2);
            water|=water(level,f,s,3.7,-19*d,3);
        }
        return water;
    }
    private static int mode(Minecraft mc){
        var particles=mc.options.particles().get();
        return particles==ParticleStatus.MINIMAL?NONE:particles==ParticleStatus.DECREASED?LOW:FULL;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        var level=mc.level;
        if(level!=null&&mc.isPaused())return;
        here[0]=here[1]=null;
        if(level==null||mc.player==null||!HighlandSky.KEY.equals(level.dimensionType().effectsLocation())){
            TIDE.reset();SUN.reset();vessels.clear();return;
        }
        var camera=mc.gameRenderer.getMainCamera();
        int next=mode(mc);
        if(!camera.isInitialized()||camera.getEntity()==null||camera.getEntity().level()!=level||
                camera.getFluidInCamera()!=FogType.NONE)next=NONE;
        if(next==NONE){
            if(quality!=NONE)for(var wake:vessels.values())wake.clear();
            TIDE.reset();SUN.reset();quality=NONE;return;
        }
        quality=next;
        var eye=camera.getPosition();
        TIDE.tick(level,eye,quality);
        if(WaterShaders.active())SUN.reset();
        else SUN.tick(level,eye,quality,mc.options.getEffectiveRenderDistance());
        if(vessels.isEmpty())return;
        double time=level.getGameTime();
        double angle=StormWake.bearing(time);
        int count=0;
        for(var entry:vessels.entrySet()){
            var ship=entry.getKey();var wake=entry.getValue();
            if(ship==null||ship.isRemoved()||ship.level()!=level||count>=here.length||ship.distanceToSqr(eye)>50*50){
                if(wake.count()!=0)wake.clear();
                continue;
            }
            var f=ship.frame();
            int x=Mth.floor(f.x()),z=Mth.floor(f.z());
            var centre=loaded(level,x,z);
            if(!surface(centre,x,z)){wake.clear();continue;}
            float rain=level.getRainLevel(1);
            if(rain>0&&centre.getNoiseBiome(x>>2,67>>2,z>>2).value()
                    .getPrecipitationAt(new BlockPos(x,67,z))!=Biome.Precipitation.RAIN)rain=0;
            float speed=ship.air.speed();
            // A dropped anchor brakes gradually. Keep the wash while the
            // hull still has way on it and let it settle with the ship.
            boolean stop=ship.mooring()||ship.air.anchored()&&Math.abs(speed)<.025f;
            int dir=speed<-.01?-1:speed>.01?1:wake.direction();
            int open=stop&&wake.power()<=0?0:probes(level,f,dir);
            wake.tick(f.x(),f.z(),ship.getYRot(),speed,ship.air.wind(),stop,rain,
                    rain>0?level.getThunderLevel(1):0,angle,open);
            here[count++]=ship;
        }
    }

    private static final class Layer extends RenderType {
        // Two wakes, port or reef, and the reflected sky share one translucent batch.
        private static final int BYTES=192*1024;
        private Layer(){
            super("crownatlas_sea_wash",DefaultVertexFormat.POSITION_COLOR_TEX,VertexFormat.Mode.QUADS,
                    BYTES,false,false,()->{},()->{});
        }
        private static ResourceLocation foam(){
            var image=new NativeImage(SeaRipple.SIZE,SeaRipple.SIZE,false);
            for(int frame=0;frame<=SeaRipple.FRAMES;frame++){
                int left=(frame&3)*SeaRipple.EDGE,top=(frame>>2)*SeaRipple.EDGE;
                for(int y=0;y<SeaRipple.EDGE;y++)for(int x=0;x<SeaRipple.EDGE;x++)
                    image.setPixelRGBA(left+x,top+y,frame==0?StormFoam.pixel(x,y):SeaRipple.pixel(x,y,frame-1));
            }
            return Minecraft.getInstance().getTextureManager().register("crownatlas/seafoam",new DynamicTexture(image));
        }
        static final RenderType SEA=RenderType.create("crownatlas_sea_wash",
                DefaultVertexFormat.POSITION_COLOR_TEX,VertexFormat.Mode.QUADS,BYTES,false,false,
                CompositeState.builder().setShaderState(POSITION_COLOR_TEX_SHADER)
                    .setTextureState(new TextureStateShard(foam(),true,false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setWriteMaskState(COLOR_WRITE)
                    .setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL)
                    .setLayeringState(POLYGON_OFFSET_LAYERING).createCompositeState(false));
        static final MultiBufferSource.BufferSource BATCH=MultiBufferSource.immediate(new BufferBuilder(BYTES));
    }
    private static final class Pass implements SeaGlass.Water {
        private final int[] colours={0x58ADC9,0xB6E5E9,0xF3FFFB,0xF8FFFF,0xC3D5D8,0xB2CED5,0xFFB557,0xFFDB83};
        private Matrix4f m;
        private VertexConsumer out;
        private double x,y,z;
        private float sky;
        private int tile,corner;
        @Override public void sea(double i,double j,double k,int localX,int localZ,int rgb,double alpha){
            if(out==null)out=Layer.BATCH.getBuffer(Layer.SEA);
            int phase=SUN.view().frame;
            float u=SeaRipple.uv(phase&3,localX),v=SeaRipple.uv(phase>>2,localZ);
            out.vertex(m,(float)(i-x),(float)(j-y),(float)(k-z)).color(rgb>>16,(rgb>>8)&255,rgb&255,
                    (int)Math.round(alpha*255)).uv(u,v).endVertex();
        }
        @Override public void tile(int n){tile=n;}
        @Override public void point(double i,double j,double k,int tone,double alpha){
            if(out==null)out=Layer.BATCH.getBuffer(Layer.SEA);
            int colour=tone==SeaGlass.GLINT?SUN.view().glint:colours[tone];
            int t=tone==SPRAY?(tile==3?3:1):tone==RAIN?0:tone==SHEEN?2:tile;
            float u=StormFoam.coord(t,corner==1||corner==2)*.25f;
            float v=StormFoam.coord(t>>2,corner>1)*.25f;
            corner=(corner+1)&3;
            float light=tone>=HarbourWash.AMBER?1f:tone<=SPRAY?sky*(1.19f-.19f*sky):sky;
            out.vertex(m,(float)(i-x),(float)(j-y),(float)(k-z)).color(
                    Math.round((colour>>16)*light),Math.round(((colour>>8)&255)*light),
                    Math.round((colour&255)*light),(int)Math.round(alpha*255)).uv(u,v).endVertex();
        }
        void finish(){
            if(out!=null)Layer.BATCH.endBatch(Layer.SEA);
            out=null;m=null;corner=tile=0;
        }
    }
    private static final Pass PASS=new Pass();
    @SubscribeEvent public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS||
                e.getCamera().getFluidInCamera()!=FogType.NONE)return;
        var mc=Minecraft.getInstance();var level=mc.level;
        if(level==null||quality==NONE||mode(mc)==NONE||
                here[0]==null&&here[1]==null&&!TIDE.visible(level)&&!SUN.visible(level))return;
        float partial=e.getPartialTick();
        var eye=e.getCamera().getPosition();
        PASS.m=e.getPoseStack().last().pose();
        PASS.x=eye.x;PASS.y=eye.y;PASS.z=eye.z;
        PASS.sky=Mth.clamp(.045f+.955f*level.getSkyDarken(partial),.11f,1);
        var sight=e.getCamera().getLookVector();
        if(SUN.visible(level)){
            SUN.shade(level,eye,quality,partial);
            SUN.draw(level,PASS,sight.x(),sight.z());
        }
        for(var ship:here){
            if(ship==null||ship.level()!=level||ship.isRemoved())continue;
            var wake=vessels.get(ship);
            if(wake==null)continue;
            PASS.tile(0);
            wake.emit(PASS,quality,partial,Math.sqrt(ship.distanceToSqr(eye)),
                    Mth.lerp(partial,ship.xOld,ship.getX()),Mth.lerp(partial,ship.zOld,ship.getZ()),
                    Mth.rotLerp(partial,ship.yRotO,ship.getYRot()));
        }
        TIDE.draw(level,PASS,quality,partial,PASS.sky,eye,sight.x(),sight.y(),sight.z());
        PASS.finish();
    }
}
