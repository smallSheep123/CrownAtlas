package cn.crownatlas;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Latest survey only, never a request for a missing chunk. */
final class PortTide implements HarbourWash.Sounding,Sounding.Columns {
    private final BlockPos.MutableBlockPos probe=new BlockPos.MutableBlockPos();
    private ClientLevel world;
    private HarbourWash wash;
    private ReefBreak reef;
    private ShoalBreak shoal;
    void reset(){wash=null;reef=null;shoal=null;world=null;}
    boolean visible(ClientLevel level){return level!=null&&level==world&&(wash!=null||reef!=null||shoal!=null);}
    void tick(ClientLevel level,Vec3 eye,int quality){
        var h=HarbourWash.near(eye.x,eye.y,eye.z);
        if(h==null){
            var site=eye.y>StormWake.SURFACE&&eye.y<StormWake.SURFACE+42
                    ?SeaOutlook.nearest(eye.x,eye.z,106):null;
            if(site==null){
                var b=eye.y>StormWake.SURFACE&&eye.y<StormWake.SURFACE+42
                        ?Shoal.near((int)Math.floor(eye.x),(int)Math.floor(eye.z),115):null;
                if(b==null){reset();return;}
                if(level!=world||shoal==null||b!=shoal.site){
                    wash=null;reef=null;world=level;shoal=new ShoalBreak(b);
                }
                shoal.tick(this,quality,level.getGameTime(),level.getRainLevel(1),level.getThunderLevel(1));
                return;
            }
            if(level!=world||reef==null||site!=reef.site){
                wash=null;shoal=null;world=level;reef=new ReefBreak(site);
            }
            reef.tick(this,quality,level.getGameTime(),level.getRainLevel(1),level.getThunderLevel(1));
            return;
        }
        if(level!=world||wash==null||h!=wash.h){
            reef=null;shoal=null;world=level;wash=new HarbourWash(h);
        }
        wash.tick(this,eye.x,eye.z,level.getGameTime(),level.getRainLevel(1),level.getThunderLevel(1),quality);
    }
    private LevelChunk loaded(int x,int z){
        return world.getChunkSource().getChunk(x>>4,z>>4,ChunkStatus.FULL,false);
    }
    @Override public boolean ready(int x,int z){return loaded(x,z)!=null;}
    @Override public int depth(int x,int z,int cap){
        var c=loaded(x,z);
        if(c==null||!c.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE)||
                c.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15)!=Relief.SEA)return -1;
        for(int d=0;d<cap;d++){
            var state=c.getBlockState(probe.set(x,Relief.SEA-d,z));
            if(state.is(Blocks.WATER)&&state.getFluidState().isSource())continue;
            return state.canOcclude()&&state.getFluidState().isEmpty()?d:-1;
        }
        return cap;
    }
    @Override public int sample(int x,int z){
        var c=loaded(x,z);
        if(c==null)return -1;
        var state=c.getBlockState(probe.set(x,63,z));
        if(state.is(Blocks.WATER)&&state.getFluidState().isSource()&&
                c.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15)==63)return 0;
        return state.isSolidRender(world,probe)?1:-1;
    }
    @Override public boolean light(int x,int y,int z){
        var c=loaded(x,z);
        if(c==null)return false;
        var state=c.getBlockState(probe.set(x,y,z));
        return state.is(Blocks.LANTERN)||state.is(Blocks.OCHRE_FROGLIGHT)||state.is(Blocks.SHROOMLIGHT);
    }
    void draw(ClientLevel level,StormWake.Ink ink,int mode,double partial,double sky,Vec3 eye,
              double dx,double dy,double dz){
        if(!visible(level))return;
        if(shoal!=null)shoal.emit(this,ink,mode,partial,eye.x,eye.y,eye.z,dx,dy,dz);
        else if(reef!=null)reef.emit(this,ink,mode,partial,eye.x,eye.y,eye.z,dx,dy,dz);
        else wash.emit(this,ink,mode,partial,sky,eye.x,eye.y,eye.z,dx,dy,dz);
    }
    HarbourWash view(){return wash;}
    ReefBreak reef(){return reef;}
    ShoalBreak shoal(){return shoal;}
}
