package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Arrays;
import static cn.crownatlas.WetRoad.*;

/** Cosmetic client-side overlay. Only the local cache gets wet. A road plan
 * never authorises drawing unless the exposed, loaded paving still agrees. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class WetRoadClient {
    private WetRoadClient(){}
    static final class Patch {
        final BlockPos pos;
        final BlockState state;
        final BlockPos below;
        final BlockState support;
        final Top top;
        final Pool pool;
        final int[] shades=new int[5];
        float damp,previous;
        Patch(Road road,BlockPos pos,BlockState state,Top top,BlockState support){
            this.pos=pos;this.state=state;this.top=top;
            this.support=support;below=support==null?null:pos.below();
            pool=top.flat()?road.pool():null;
            int x=pos.getX(),z=pos.getZ(),tone=road.tone();
            shades[0]=shade(x,z,tone);shades[1]=shade(x+1,z,tone);
            shades[2]=shade(x+1,z+1,tone);shades[3]=shade(x,z+1,tone);
            shades[4]=(shades[0]+shades[1]+shades[2]+shades[3]+2)/4;
        }
    }
    private static final class Column {
        int x,z,seen,inspect;
        Road road;
        Patch patch;
    }
    private static final Column[] slots=new Column[CACHE*CACHE];
    private static final Patch[] visible=new Patch[MAX_FACES];
    static {Arrays.setAll(slots,i->new Column());}

    private static ClientLevel world;
    private static int clock,drying,count,scanned,surveyed,inspected;
    private static int centreX,centreZ;
    private static double limit,poolLimit;
    private static float shower;
    private static void clear(){
        if(world==null)return;
        world=null;drying=0;count=0;clock=0;shower=0;
        for(var col:slots){col.road=null;col.patch=null;col.seen=0;}
        Arrays.fill(visible,null);
    }
    static LevelChunk loaded(ClientLevel level,int x,int z){
        return level.getChunkSource().getChunk(x>>4,z>>4,ChunkStatus.FULL,false);
    }
    private static int surface(LevelChunk chunk,int x,int z){
        return chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
    }
    static boolean intact(LevelChunk chunk,Patch patch){
        var pos=patch.pos;
        return chunk!=null&&surface(chunk,pos.getX(),pos.getZ())==pos.getY()
                &&chunk.getBlockState(pos)==patch.state
                &&(patch.support==null||chunk.getBlockState(patch.below)==patch.support);
    }
    private static boolean openSky(ClientLevel level,BlockPos above){
        // BiomeManager may use an adjacent noise cell. Guard it before the
        // exact biome query at a snow line, rather than guessing from altitude.
        int x=above.getX(),z=above.getZ();
        int dx=(x&15)<4?-4:(x&15)>=12?4:0,dz=(z&15)<4?-4:(z&15)>=12?4:0;
        if(dx!=0&&loaded(level,x+dx,z)==null||dz!=0&&loaded(level,x,z+dz)==null||
           dx!=0&&dz!=0&&loaded(level,x+dx,z+dz)==null)return false;
        return level.getBrightness(LightLayer.SKY,above)==15&&
            level.getBiome(above).value().getPrecipitationAt(above)==Biome.Precipitation.RAIN;
    }
    private static Patch inspect(ClientLevel level,LevelChunk chunk,Road road){
        int x=road.x(),z=road.z(),y=surface(chunk,x,z);
        if(y<road.y()||y>road.y()+1)return null; // roof, snow layer, leaves, water...
        var pos=new BlockPos(x,y,z);
        var s=chunk.getBlockState(pos);
        var body=RoadPaving.block(road.face());
        boolean full=s.is(body);
        var support=y>road.y()?chunk.getBlockState(pos.below()):null;
        if(!height(road,y,support!=null&&support.is(body),full)
           ||!s.getFluidState().isEmpty()||!chunk.getBlockState(pos.above()).isAir())return null;
        Top top;
        if(full&&s.isCollisionShapeFullBlock(chunk,pos))top=BLOCK;
        else if(s.is(RoadPaving.half(road.face()))&&s.getValue(SlabBlock.TYPE)==SlabType.BOTTOM)top=SLAB;
        else if(s.getBlock() instanceof SlopingStreet){
            int code=SlopingStreet.code(s);
            var paving=ForgeRegistries.BLOCKS.getKey(s.getBlock());
            var source=ForgeRegistries.BLOCKS.getKey(body);
            if(code<1||code>158||paving==null||source==null||!paving.getPath().equals("pave_"+source.getPath()))
                return null;
            top=new Top((float)SlopingStreet.corner(code,0),(float)SlopingStreet.corner(code,1),
                    (float)SlopingStreet.corner(code,2),(float)SlopingStreet.corner(code,3));
            if(!top.valid())return null;
        }else return null;
        return openSky(level,pos.above())?new Patch(road,pos,s,top,support):null;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        var level=mc.level;
        if(level!=world)clear();
        if(level==null||mc.player==null||!HighlandSky.KEY.equals(level.dimensionType().effectsLocation())){
            clear();return;
        }
        if(mc.isPaused())return;
        var camera=mc.gameRenderer.getMainCamera();
        if(!camera.isInitialized()||camera.getEntity()==null||camera.getEntity().level()!=level){
            clear();return;
        }
        var eye=camera.getBlockPosition();
        if(Math.abs(eye.getX()-centreX)>CACHE||Math.abs(eye.getZ()-centreZ)>CACHE)clear();
        float rain=level.getRainLevel(1);
        if(rain>.20f)drying=602;
        else if(drying<=0||--drying==0){clear();return;}
        world=level;clock++;count=scanned=surveyed=inspected=0;limit=RADIUS*RADIUS;
        int pools=0;
        poolLimit=100;
        shower=wet(shower,rain);
        centreX=eye.getX();centreZ=eye.getZ();
        for(var offset:NEAR){
            int x=centreX+offset.x(),z=centreZ+offset.z();
            var col=slots[slot(x,z)];
            boolean fresh=col.seen==0||col.x!=x||col.z!=z;
            boolean arriving=fresh||col.seen!=clock-1;
            if(fresh){
                if(rain<=.20f||scanned>=SCANS||surveyed>=SURVEYS)continue;
                if(loaded(level,x,z)==null)continue;
                scanned++;
                var leg=near(x,z);
                col.x=x;col.z=z;col.inspect=clock;col.patch=null;
                if(leg!=null)surveyed++;
                col.road=survey(x,z,leg);
            }else if(arriving){col.patch=null;col.inspect=clock;}
            col.seen=clock;
            if(col.road==null)continue;
            if(Math.abs(eye.getY()-col.road.y())>RADIUS+2){col.patch=null;continue;}
            var patch=col.patch;
            if(patch!=null&&(!intact(loaded(level,x,z),patch)||
                    ((clock+11*x+5*z)&31)==0&&!openSky(level,patch.pos.above()))){
                col.patch=null;col.inspect=clock+8;continue;
            }
            if(patch==null){
                if(rain<=.20f||clock<col.inspect||inspected>=16)continue;
                var chunk=loaded(level,x,z);
                col.inspect=clock+14+(slot(x,z)&7);
                if(chunk==null)continue;
                inspected++;
                col.patch=patch=inspect(level,chunk,col.road);
                if(patch==null)continue;
                // Rain has fallen ahead of the traveller too. Seed only
                // newly arrived fringe columns, never newly uncovered ones.
                if(arriving)patch.damp=shower*(1-attenuation(offset.d2(),RADIUS*RADIUS));
            }
            patch.previous=patch.damp;
            patch.damp=wet(patch.previous,rain);
            if(patch.damp<=0){col.patch=null;continue;}
            if(count==MAX_FACES){limit=Math.min(limit,offset.d2());break;}
            if(patch.pool!=null&&patch.damp>.44f&&++pools>MAX_POOLS)
                poolLimit=Math.min(poolLimit,offset.d2());
            visible[count++]=patch;
        }
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent e){
        if(count==0||e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES||
                world==null||world!=Minecraft.getInstance().level||
                e.getCamera().getFluidInCamera()!=FogType.NONE)return;
        WetRoadLayer.draw(e,world,visible,count,limit,poolLimit);
    }
}
