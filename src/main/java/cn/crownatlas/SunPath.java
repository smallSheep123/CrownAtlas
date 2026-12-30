package cn.crownatlas;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SeaGlass.*;
import static java.lang.Math.*;

/** A rotating scan of loaded shore chunks. Keep integer masks, never chunk
 * references. Recheck the nearest shore frequently and fade new edges in. */
final class SunPath {
    private final View view=new View();
    private final Pane[] slots=new Pane[COUNT],live=new Pane[COUNT];
    private final BlockPos.MutableBlockPos probe=new BlockPos.MutableBlockPos();
    private ClientLevel world;
    private double coast;
    private int epoch=1,count,radius;
    private long frame;
    int scanned;
    SunPath(){for(int i=0;i<COUNT;i++)slots[i]=new Pane();}
    void reset(){
        if(world!=null)epoch++;
        count=0;world=null;coast=0;
    }
    boolean visible(ClientLevel level){return count!=0&&world==level;}
    View view(){return view;}
    private boolean water(LevelChunk chunk,int x,int y,int z){
        return chunk.getBlockState(probe.set(x,y,z)).is(Blocks.WATER);
    }
    // The ocean-floor heightmap may not be present on clients. Never
    // initialise it here. Sample at most four existing cells per column.
    private byte depth(LevelChunk chunk,int x,int z){
        if(!water(chunk,x,Relief.SEA,z)||!water(chunk,x,Relief.SEA-3,z))return 0;
        if(!water(chunk,x,Relief.SEA-7,z))return 32;
        if(!water(chunk,x,Relief.SEA-13,z))return 74;
        return 100;
    }
    private void read(LevelChunk chunk,Pane pane,int x,int z){
        int startX=x*16,startZ=z*16;
        for(int k=0;k<16;k++){
            int row=0;
            for(int j=0;j<16;j++){
                if(chunk.getHeight(Heightmap.Types.WORLD_SURFACE,j,k)!=Relief.SEA)continue;
                var state=chunk.getBlockState(probe.set(startX+j,Relief.SEA,startZ+k));
                if(state.is(Blocks.WATER)&&state.getFluidState().isSource())row|=1<<j;
            }
            pane.mask[k]=row;
        }
        pane.collect();pane.seen=frame;scanned++;
        if(pane.count==0)return;
        for(int iz=0;iz<=16;iz+=4)for(int ix=0;ix<=16;ix+=4){
            int bx=startX+ix,bz=startZ+iz;
            var neighbour=ix<16&&iz<16?chunk:
                    world.getChunkSource().getChunk(bx>>4,bz>>4,ChunkStatus.FULL,false);
            pane.depths[iz/4*5+ix/4]=neighbour==null
                    ?depth(chunk,startX+min(15,ix),startZ+min(15,iz))
                    :depth(neighbour,bx,bz);
        }
    }
    void tick(ClientLevel level,Vec3 eye,int mode,int distance){
        if(eye.y<=StormWake.SURFACE||eye.y>StormWake.SURFACE+30){reset();return;}
        if(level!=world){reset();world=level;}
        double water=RoadWeather.coast(level);
        coast+=(water-coast)*.22;
        count=0;scanned=0;
        if(coast<.008)return;
        frame++;
        int cx=((int)floor(eye.x))>>4,cz=((int)floor(eye.z))>>4;
        radius=16*distance;
        int reach=min(REACH,distance);
        int limit=mode==StormWake.FULL?9:6;
        for(int k:ORDER){
            int u=k%SIDE-REACH,v=k/SIDE-REACH,q=u*u+v*v;
            if(q>(reach+1)*(reach+1))break;
            int x=cx+u,z=cz+v;
            var p=slots[slot(x,z)];
            var c=level.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false);
            if(c==null){p.epoch=0;continue;}
            if(!p.current(x,z,epoch)){
                if(scanned>=limit)continue;
                p.cx=x;p.cz=z;p.epoch=epoch;p.age=0;
                read(c,p,x,z);
            }else if(scanned<limit&&frame-p.seen>=(q<2?9:q<10?31:89)){
                read(c,p,x,z);
            }
            if(p.age<9)p.age++;
            if(p.count>0)live[count++]=p;
        }
    }
    void shade(ClientLevel level,Vec3 eye,int mode,float partial){
        view.begin(eye.x,eye.y,eye.z,radius,mode,level.getGameTime()+partial,
                floorMod(level.getDayTime(),24000)+partial,level.getSkyDarken(partial),
                level.getRainLevel(partial),level.getThunderLevel(partial),coast);
    }
    void draw(ClientLevel level,SeaGlass.Water ink,double dx,double dz){
        for(int i=0;i<count&&!view.full();i++){
            var p=live[i];
            if(level.getChunkSource().getChunk(p.cx,p.cz,ChunkStatus.FULL,false)!=null)view.draw(p,ink,dx,dz);
        }
    }
}
