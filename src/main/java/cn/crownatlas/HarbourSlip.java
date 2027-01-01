package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.SlabType;

import static cn.crownatlas.HarbourPlan.LIP;
import static cn.crownatlas.HarbourPlan.SLIP;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE;

/** Stages use local coordinates centred on the front lip, V towards the water.
 * A landing must physically exist even if its coordinates are on the chart. */
record HarbourSlip(int x,int z,int ux,int uz,int vx,int vz,float heading,String hint) {
    static final HarbourSlip ISLAND=new HarbourSlip(IsleWatch.PIER_X,IsleWatch.LIP_Z,-1,0,0,1,23.2f,"island");
    static final HarbourSlip FEN=new HarbourSlip(556,72,0,-1,1,0,-13f,"fen_out");
    static final HarbourSlip HUT=new HarbourSlip(610,284,-1,0,0,-1,122f,"fen_back");
    static final HarbourSlip WATCH=new HarbourSlip(515,360,0,-1,-1,0,-175f,"fen_watch");
    static final HarbourSlip AMBER=new HarbourSlip(HarbourPlan.ALL[2],"amberford");
    static final HarbourSlip EAST=new HarbourSlip(EastQuay.X,EastQuay.Z,1,0,0,-1,180,"east_post");
    private static final HarbourSlip[] OPEN={
        new HarbourSlip(HarbourPlan.ALL[0],"whiteport"),
        new HarbourSlip(HarbourPlan.ALL[3],"southbay"),ISLAND,FEN,HUT,WATCH,AMBER,EAST
    };
    private HarbourSlip(HarbourPlan p,String name){
        this(p.x(SLIP,LIP),p.z(SLIP,LIP),p.ux,p.uz,p.vx,p.vz,
             (float)Math.toDegrees(Math.atan2(p.x(SLIP,LIP+2)-p.x(0,190),p.z(0,190)-p.z(SLIP,LIP+2))),name);
    }
    private int u(int bx,int bz){return (bx-x)*ux+(bz-z)*uz;}
    private int v(int bx,int bz){return (bx-x)*vx+(bz-z)*vz;}

    static HarbourSlip target(BlockPos pos){
        if(pos.getY()<65||pos.getY()>67)return null;
        for(var slip:OPEN){
            if(slip.u(pos.getX(),pos.getZ())==-2&&slip.v(pos.getX(),pos.getZ())==0)return slip;
        }
        return null;
    }
    static HarbourSlip approach(int x,int z){
        for(var slip:OPEN){
            int v=slip.v(x,z);
            if(Math.abs(slip.u(x,z))<=2&&v<=0&&v>=-8)return slip;
        }
        return null;
    }
    BlockPos post(){return new BlockPos(x-2*ux,65,z-2*uz);}
    BlockPos berth(){return new BlockPos(x+2*vx,64,z+2*vz);}
    boolean intact(ServerLevel level){
        var p=post();
        if(this==EAST&&!EastQuay.sealed(level))return false;
        return (this!=FEN&&this!=HUT&&this!=WATCH||CreekLanding.sealed(level,this))&&level.getBlockState(p).is(STRIPPED_SPRUCE_LOG)
            &&level.getBlockState(p.above()).is(STRIPPED_SPRUCE_LOG)
            &&level.getBlockState(p.above(2)).is(STRIPPED_SPRUCE_LOG)
            &&level.getBlockState(p.above(3)).is(DARK_OAK_FENCE)
            &&level.getBlockState(p.above(4)).is(WAXED_CUT_COPPER)
            &&level.getBlockState(p.above(5)).is(LANTERN);
    }
    boolean board(ServerLevel level,int x,int z){
        int v=v(x,z);
        if(Math.abs(u(x,z))>1||v< -1||v>0)return false;
        var state=level.getBlockState(new BlockPos(x,64,z));
        return state.is(v==0?DARK_OAK_SLAB:SPRUCE_SLAB)&&state.getValue(SLAB_TYPE)==SlabType.BOTTOM;
    }
    private boolean ready(ServerLevel level){
        for(int cx=(x-2)>>4;cx<=((x+2)>>4);cx++)
            for(int cz=(z-3)>>4;cz<=((z+3)>>4);cz++)
                if(!level.getChunkSource().hasChunk(cx,cz))return false;
        if(!intact(level))return false;
        for(int i=-1;i<=1;i++)for(int j=-1;j<=0;j++)
            if(!board(level,x+i*ux+j*vx,z+i*uz+j*vz))return false;
        return StoneFerry.openWater(level,berth());
    }
    static BlockPos landing(ServerLevel level,int x,int z){
        for(var slip:OPEN){
            int u=slip.u(x,z),v=slip.v(x,z);
            if(Math.abs(u)<=1&&v>=0&&v<=2&&(slip!=ISLAND&&slip!=FEN&&slip!=HUT&&slip!=WATCH&&
                    slip!=AMBER&&slip!=EAST||slip.ready(level)))
                return new BlockPos(slip.x+u*slip.ux,64,slip.z+u*slip.uz);
        }
        return null;
    }
}
