package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Maps are sold on the edge of the inner thoroughfare. Only test the few
 * local columns when a clerk actually needs to enter a loaded settlement. */
final class WaystationSites {
    private WaystationSites(){}
    record Spot(double x,double y,double z,float yaw){
        double front(){return x+(yaw<0?1:-1);}
    }
    @FunctionalInterface interface Ground {double feet(Spot address);}
    // The forum plinth can be shifted two blocks south. Keep every possible
    // fallback, including its customer, outside the five-wide plinth.
    private static final int[] OFFSETS={0,1,-1,2,3};

    static Spot primary(Routes.Town t){
        if(t.id()==0)return new Spot(-3.5,83,45.5,-90);
        double x=t.x()+3.5,z=t.z()+6.5;
        // Used only for presence and range. Avoid surveying all 168 centres
        // or constructing city forum grids on the first player's login.
        return new Spot(x,t.plane(x,z)+1,z,90);
    }
    static Spot locate(Routes.Town t,Ground ground){
        var address=primary(t);
        for(int d:OFFSETS){
            double x=address.x(),z=address.z()+d;
            var cell=Atlas.at((int)floor(x),(int)floor(z));
            if(cell.water()||cell.span()||cell.spur()||cell.quay()||!cell.reserved()||
               t.id()!=0&&!cell.road())continue;
            double top=cell.y()+(cell.step()?1.5:1);
            if(abs(top-address.y())>1)continue;
            var slot=new Spot(x,top,z,address.yaw());
            double y=ground.feet(slot);
            // SlopingStreet cuts up to half a metre off a generated tread.
            // A new step, table, wall or missing foundation is not a street.
            if(!Double.isFinite(y)||y>top+.001||y<top-(cell.road()?.501:.001))continue;
            return new Spot(x,y,z,address.yaw());
        }
        return null;
    }
    static Vec3 find(ServerLevel level,int town){
        if(!RoadCharts.valid(town))return null;
        var site=locate(RoadCharts.town(town),s->measured(level,s));
        return site==null?null:new Vec3(site.x(),site.y(),site.z());
    }
    private static double measured(ServerLevel level,Spot slot){
        if(!level.isPositionEntityTicking(BlockPos.containing(slot.x(),slot.y(),slot.z())))return Double.NaN;
        var feet=StreetLifeGround.footing(level,slot.x(),slot.y(),slot.z());
        if(feet==null)return Double.NaN;
        // footing already verifies the complete loaded collision halo.
        var base=BlockPos.containing(feet.x,feet.y-.001,feet.z);
        var state=level.getBlockState(base);
        if(state.hasBlockEntity()||state.is(BlockTags.LEAVES)||!state.getFluidState().isEmpty()||
                !(state.getBlock() instanceof SlopingStreet||state.getBlock() instanceof SlabBlock||
                  state.isCollisionShapeFullBlock(level,base)))return Double.NaN;
        var approach=StreetLifeGround.footing(level,slot.front(),feet.y,slot.z());
        if(approach==null||abs(approach.y-feet.y)>.501)return Double.NaN;
        return feet.y;
    }
}
