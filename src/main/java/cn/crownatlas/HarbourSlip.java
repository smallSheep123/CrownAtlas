package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.SlabType;

import static cn.crownatlas.HarbourPlan.LIP;
import static cn.crownatlas.HarbourPlan.SLIP;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE;

/** The two rowing stages already built by WaterStairs. The commercial
 * placards and the other ports are deliberately outside this service. */
record HarbourSlip(HarbourPlan plan,String hint) {
    private static final HarbourSlip[] OPEN={
        new HarbourSlip(HarbourPlan.ALL[0],"whiteport"),
        new HarbourSlip(HarbourPlan.ALL[3],"southbay")
    };

    static HarbourSlip target(BlockPos pos){
        if(pos.getY()<65||pos.getY()>67)return null;
        for(var slip:OPEN){
            var h=slip.plan;
            if(h.u(pos.getX(),pos.getZ())==SLIP-2&&h.v(pos.getX(),pos.getZ())==LIP)return slip;
        }
        return null;
    }
    static HarbourSlip approach(int x,int z){
        for(var slip:OPEN){
            var h=slip.plan;
            int v=h.v(x,z);
            if(Math.abs(h.u(x,z)-SLIP)<=2&&v<=LIP&&v>=LIP-8)return slip;
        }
        return null;
    }
    BlockPos post(){return new BlockPos(plan.x(SLIP-2,LIP),65,plan.z(SLIP-2,LIP));}
    BlockPos berth(){return new BlockPos(plan.x(SLIP,LIP+2),64,plan.z(SLIP,LIP+2));}
    float heading(){
        // Aim at the first fairway point in the rowing chart.
        int dx=plan.x(0,190)-plan.x(SLIP,LIP+2),dz=plan.z(0,190)-plan.z(SLIP,LIP+2);
        return (float)Math.toDegrees(Math.atan2(-dx,dz));
    }
    boolean intact(ServerLevel level){
        var p=post();
        return level.getBlockState(p).is(STRIPPED_SPRUCE_LOG)
            &&level.getBlockState(p.above()).is(STRIPPED_SPRUCE_LOG)
            &&level.getBlockState(p.above(2)).is(STRIPPED_SPRUCE_LOG)
            &&level.getBlockState(p.above(3)).is(DARK_OAK_FENCE)
            &&level.getBlockState(p.above(4)).is(WAXED_CUT_COPPER)
            &&level.getBlockState(p.above(5)).is(LANTERN);
    }
    boolean board(ServerLevel level,int x,int z){
        int v=plan.v(x,z);
        if(Math.abs(plan.u(x,z)-SLIP)>1||v<LIP-1||v>LIP)return false;
        var state=level.getBlockState(new BlockPos(x,64,z));
        return state.is(v==LIP?DARK_OAK_SLAB:SPRUCE_SLAB)&&state.getValue(SLAB_TYPE)==SlabType.BOTTOM;
    }
    static BlockPos landing(int x,int z){
        for(var slip:OPEN){
            var h=slip.plan;
            int u=h.u(x,z),v=h.v(x,z);
            if(Math.abs(u-SLIP)<=1&&v>=LIP&&v<=LIP+2)
                return new BlockPos(h.x(u,LIP),64,h.z(u,LIP));
        }
        return null;
    }
}
