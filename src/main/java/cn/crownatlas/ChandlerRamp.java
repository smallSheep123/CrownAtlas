package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.GuestWalk.Phase.*;

/** Short-lived Twinmast handover. A foot on a plank is not a ship's seat.
 * The hull may be released before a guest can leave through its open gate. */
record ChandlerRamp(UUID hull,long run,int origin,GuestWalk.Phase phase,double u,double v) {
    static ChandlerRamp capture(ShipRecord ship,int origin,GuestWalk walk){
        if(walk==null||walk.ended()||!ship.docked()||ship.port()!=7)return null;
        var phase=walk.phase();
        if(phase==LANDED||walk.aboard()&&!ship.free()&&ship.course.from()==origin&&
                ship.course.to()==13-origin)return null;
        // Match GuestWalk.withdraw even on the last metre. This is still
        // a gangway stride, outside the deck pathfinder's three-metre aisle.
        if(phase==BOARD&&origin==7&&ship.free())phase=MISSED;
        return new ChandlerRamp(ship.id,ship.run,origin,phase,walk.u(),walk.v());
    }
    boolean matches(ShipRecord ship){
        return ship!=null&&hull.equals(ship.id)&&run==ship.run&&ship.stage==ShipRecord.Stage.SIGNED&&
                ship.port()==7&&ship.course.to()==6;
    }
    int lane(){return origin==6?-1:1;}
    Vec3 position(){
        var berth=SailingLane.berth(7);
        return new Vec3(berth.x()-lane()*u,GuestWalk.height(u),berth.z()+v);
    }
    GuestWalk resume(ShipRecord ship){
        var walk=GuestWalk.onRamp(phase,u,v);
        if(origin==7&&(phase!=BOARD||!matches(ship)))walk.withdraw();
        return walk;
    }
    CompoundTag write(){
        var t=new CompoundTag();
        t.putUUID("hull",hull);t.putLong("run",run);t.putInt("from",origin);
        t.putString("phase",phase.name());t.putDouble("u",u);t.putDouble("v",v);
        return t;
    }
    static ChandlerRamp read(CompoundTag t){
        if(!t.hasUUID("hull")||!t.contains("run",Tag.TAG_LONG)||!t.contains("from",Tag.TAG_INT)||
                !t.contains("u",Tag.TAG_DOUBLE)||!t.contains("v",Tag.TAG_DOUBLE)||t.getLong("run")<0)return null;
        int from=t.getInt("from");
        double u=t.getDouble("u"),v=t.getDouble("v");
        if(!Double.isFinite(u)||!Double.isFinite(v)||from!=6&&from!=7)return null;
        GuestWalk.Phase phase;
        try{phase=GuestWalk.Phase.valueOf(t.getString("phase"));}
        catch(IllegalArgumentException bad){return null;}
        boolean safe=switch(phase){
            case BOARD -> from==7&&u>=-13.5&&u< -4&&Math.abs(v-1)<.4;
            case MISSED -> from==7&&u>=-13.5&&u<=-3&&Math.abs(v-1)<.4;
            case LEAVE -> from==6&&u>=3&&u<5.5&&v>=-1.01&&v<=-.49;
            case DECK -> Math.abs(u)<=3&&v>=-.5&&v<=8&&
                    (Math.abs(u)>=1.18||Math.abs(v-5)>=1.18);
            default -> false;
        };
        return safe?new ChandlerRamp(t.getUUID("hull"),t.getLong("run"),from,phase,u,v):null;
    }
}
