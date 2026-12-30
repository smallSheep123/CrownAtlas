package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.GuestWalk.Phase.*;

/** Short-lived port handover. A foot on a plank is not a ship's seat.
 * The hull may be released before a guest can leave through its open gate. */
record ChandlerRamp(UUID hull,long run,int origin,GuestWalk.Phase phase,double u,double v) {
    static ChandlerRamp capture(ShipRecord ship,int origin,GuestWalk walk){
        var route=GuestRoute.at(origin);
        if(route==null||walk==null||walk.ended()||!ship.docked()||ship.port()!=route.market)return null;
        var phase=walk.phase();
        if(phase==LANDED||walk.aboard()&&!ship.free()&&ship.course.from()==origin&&
                ship.course.to()==route.other(origin))return null;
        // Match GuestWalk.withdraw even on the last metre. This is still
        // a gangway stride, outside the deck pathfinder's three-metre aisle.
        if(phase==BOARD&&origin==route.market&&ship.free())phase=MISSED;
        return new ChandlerRamp(ship.id,ship.run,origin,phase,walk.u(),walk.v());
    }
    boolean matches(ShipRecord ship){
        return ship!=null&&hull.equals(ship.id)&&run==ship.run&&ship.stage==ShipRecord.Stage.SIGNED&&
                ship.port()==GuestRoute.at(origin).market&&ship.course.to()==GuestRoute.at(origin).home;
    }
    int lane(){return origin==GuestRoute.at(origin).home?-1:1;}
    Vec3 position(){
        var p=SailingLane.berth(GuestRoute.at(origin).market);
        var f=ShipFrame.of(p.x(),p.z(),p.yaw());
        return new Vec3(f.wx(-lane()*u,v),GuestWalk.height(u),f.wz(-lane()*u,v));
    }
    GuestWalk resume(ShipRecord ship){
        var walk=GuestWalk.onRamp(phase,u,v);
        if(origin==GuestRoute.at(origin).market&&(phase!=BOARD||!matches(ship)))walk.withdraw();
        return walk;
    }
    CompoundTag write(){
        var t=new CompoundTag();
        t.putUUID("hull",hull);t.putLong("run",run);t.putInt("from",origin);
        t.putString("phase",phase.name());t.putDouble("u",u);t.putDouble("v",v);
        return t;
    }
    static ChandlerRamp read(CompoundTag t){return read(t,GuestRoute.CHANDLER);}
    static ChandlerRamp read(CompoundTag t,GuestRoute route){
        if(!t.hasUUID("hull")||!t.contains("run",Tag.TAG_LONG)||!t.contains("from",Tag.TAG_INT)||
                !t.contains("u",Tag.TAG_DOUBLE)||!t.contains("v",Tag.TAG_DOUBLE)||t.getLong("run")<0)return null;
        int from=t.getInt("from");
        double u=t.getDouble("u"),v=t.getDouble("v");
        if(!Double.isFinite(u)||!Double.isFinite(v)||from!=route.home&&from!=route.market)return null;
        GuestWalk.Phase phase;
        try{phase=GuestWalk.Phase.valueOf(t.getString("phase"));}
        catch(IllegalArgumentException bad){return null;}
        boolean safe=switch(phase){
            case BOARD -> from==route.market&&u>=-13.5&&u< -4&&Math.abs(v-1)<.4;
            case MISSED -> from==route.market&&u>=-13.5&&u<=-3&&Math.abs(v-1)<.4;
            case LEAVE -> from==route.home&&u>=3&&u<5.5&&v>=-1.01&&v<=-.49;
            case DECK -> Math.abs(u)<=3&&v>=-.5&&v<=8&&
                    (Math.abs(u)>=1.18||Math.abs(v-5)>=1.18);
            default -> false;
        };
        return safe?new ChandlerRamp(t.getUUID("hull"),t.getLong("run"),from,phase,u,v):null;
    }
}
