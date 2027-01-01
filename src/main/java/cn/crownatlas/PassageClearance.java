package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.Shapes;

import static java.lang.Math.*;

/** Last check before moving the hull. Chart clearance alone is insufficient
 * if a player has built something in the channel. No new chunk is requested. */
final class PassageClearance {
    enum Status { CLEAR, UNLOADED, GROUND, OBSTACLE }
    private PassageClearance(){}
    static Status test(ServerLevel level,VesselCourse state){
        if(!SailingLane.safe(state.x(),state.z(),state.yaw()))return Status.OBSTACLE;
        return physical(level,ShipFrame.of(state.x(),state.z(),state.yaw()));
    }
    static Status physical(ServerLevel level,ShipFrame frame){
        var hull=new Footprint(frame);
        return hull.scan(new Loaded(level,hull));
    }

    /** Only after an obstruction on the forward recovery path. Never step
     * through unloaded terrain or skip a blocked station on the main line. */
    static VesselCourse release(ServerLevel level,VesselCourse current,VesselCourse proposed){
        return release(current,proposed,p->test(level,p));
    }
    static VesselCourse release(VesselCourse current,VesselCourse proposed,
                                java.util.function.Function<VesselCourse,Status> clearance){
        for(int mode=0;mode<4;mode++){
            var candidate=current.withdrawal(mode);
            if(candidate==null||candidate.equals(proposed))continue;
            if(!SailingLane.safe(candidate.x(),candidate.z(),candidate.yaw()))continue;
            var result=clearance.apply(candidate);
            if(result==Status.UNLOADED)return null;
            if(result==Status.CLEAR)return candidate;
        }
        return null;
    }

    interface Survey {
        Status column(int x,int z,boolean keel);
    }

    /** The stepped outline of the deck is the union of five rectangles.
     * Test both world and ship axes, so oblique corner clips count while
     * mere contact with the face of the boarding gate does not. */
    static final class Footprint {
        private static final double EPS=1e-7;
        private final ShipFrame f;
        private final double c,s;
        Footprint(ShipFrame f){this.f=f;c=abs(f.c());s=abs(f.s());}
        boolean overlaps(double x,double z,double rx,double rz,boolean rig){
            double dx=x-f.x(),dz=z-f.z();
            double u=abs(f.c()*dx+f.s()*dz)-rx*c-rz*s+EPS;
            double v=abs(-f.s()*dx+f.c()*dz)-rx*s-rz*c+EPS;
            double east=abs(dx)-rx+EPS,south=abs(dz)-rz+EPS;
            if(rig)return u<7.25&&v<8&&east<7.25*c+8*s&&south<7.25*s+8*c;
            if(u>=4.5||v>=12.5)return false;
            for(int i=0;i<=4&&u<4.5-i;i++){
                double beam=4.5-i,end=8.5+i;
                if(v<end&&east<beam*c+end*s&&south<beam*s+end*c)return true;
            }
            return false;
        }
        private static double extent(double c,double s){
            return max(max(4.5*c+8.5*s,.5*c+12.5*s),7.25*c+8*s);
        }
        Status scan(Survey survey){
            double w=extent(c,s),d=extent(s,c);
            int x0=(int)floor(f.x()-w),x1=(int)floor(f.x()+w);
            int z0=(int)floor(f.z()-d),z1=(int)floor(f.z()+d);
            for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++)
                for(int x=max(x0,cx*16);x<=min(x1,cx*16+15);x++)
                    for(int z=max(z0,cz*16);z<=min(z1,cz*16+15);z++){
                        boolean keel=overlaps(x+.5,z+.5,.5,.5,false);
                        if(!keel&&!overlaps(x+.5,z+.5,.5,.5,true))continue;
                        var status=survey.column(x,z,keel);
                        if(status!=Status.CLEAR)return status;
                    }
            return Status.CLEAR;
        }
    }

    // A shape may read its neighbours. Give it a loaded-only BlockGetter,
    // not the ServerLevel, and defer the tick on any missing dependency.
    private static final class Loaded implements Survey,BlockGetter,Shapes.DoubleLineConsumer {
        private final ServerLevel level;
        private final Footprint hull;
        private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        private LevelChunk current;
        private boolean missing,blocked;
        Loaded(ServerLevel level,Footprint hull){this.level=level;this.hull=hull;}
        private LevelChunk loaded(int x,int z){
            int cx=x>>4,cz=z>>4;
            if(current!=null&&current.getPos().x==cx&&current.getPos().z==cz)return current;
            var chunk=level.getChunkSource().getChunkNow(cx,cz);
            if(chunk==null)missing=true;
            return chunk;
        }
        @Override public int getMinBuildHeight(){return level.getMinBuildHeight();}
        @Override public int getHeight(){return level.getHeight();}
        @Override public BlockEntity getBlockEntity(BlockPos p){
            var chunk=loaded(p.getX(),p.getZ());
            return chunk==null?null:chunk.getBlockEntity(p,LevelChunk.EntityCreationType.CHECK);
        }
        @Override public BlockState getBlockState(BlockPos p){
            var chunk=loaded(p.getX(),p.getZ());
            return chunk==null?Blocks.AIR.defaultBlockState():chunk.getBlockState(p);
        }
        @Override public FluidState getFluidState(BlockPos p){return getBlockState(p).getFluidState();}
        @Override public void consume(double x0,double y0,double z0,double x1,double y1,double z1){
            if(blocked)return;
            double x=pos.getX()+(x0+x1)*.5,z=pos.getZ()+(z0+z1)*.5;
            double rx=(x1-x0)*.5,rz=(z1-z0)*.5;
            blocked=hull.overlaps(x,z,rx,rz,false)
                    ||pos.getY()+y1>71&&hull.overlaps(x,z,rx,rz,true);
        }
        private boolean collides(BlockState block){
            var shape=block.getCollisionShape(this,pos);
            if(!shape.isEmpty())shape.forAllBoxes(this);
            return blocked||missing;
        }
        @Override public Status column(int x,int z,boolean keel){
            current=loaded(x,z);
            if(current==null)return Status.UNLOADED;
            if(keel)for(int y=62;y<=63;y++){
                var state=current.getBlockState(pos.set(x,y,z));
                // A waterlogged post still has wood in the keel's path.
                if(state.is(Blocks.WATER)&&state.getFluidState().isSource())continue;
                var fluid=state.getFluidState();
                if(!fluid.is(FluidTags.WATER)||!fluid.isSource())return Status.GROUND;
                if(collides(state))return missing?Status.UNLOADED:Status.OBSTACLE;
            }
            // WORLD_SURFACE includes thin collision blocks. The common
            // open-water column ends at 63 and needs no air reads at all.
            int top=min(86,current.getHeight(Heightmap.Types.WORLD_SURFACE,x,z));
            for(int y=top;y>=(keel?64:71);y--){
                var state=current.getBlockState(pos.set(x,y,z));
                if(!state.isAir()&&collides(state))return missing?Status.UNLOADED:Status.OBSTACLE;
            }
            return Status.CLEAR;
        }
    }
}
