package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Two shoulders of the same stretch of road, leaving the centre free.
 * The watch belongs to the current patrol. It is not a second roster. */
record ReedOrder(Vec3 first,Vec3 second,boolean screen) {
    static final double GAP=1.35;
    static final int REACH=7;

    ReedOrder(Vec3 first,Vec3 second){this(first,second,false);}
    ReedOrder {
        if(!RoadFooting.finite(first)||!RoadFooting.finite(second)||
                !ReedPatrolMarch.path(first)||!ReedPatrolMarch.path(second))
            throw new IllegalArgumentException("unusable shoulders");
        if(screen){
            if(!ReedScreen.valid(first,second))throw new IllegalArgumentException("invalid covering line");
        }else{
            var across=ReedPatrolMarch.across(first.lerp(second,.5));
            if(across==null||abs(first.y-second.y)>1.01||abs(second.x-first.x-2*across.x)>1e-6||
                    abs(second.z-first.z-2*across.z)>1e-6)throw new IllegalArgumentException("not across the patrol road");
        }
    }
    Vec3 post(int slot){
        return switch(slot){
            case 0 -> first;
            case 1 -> second;
            default -> throw new IllegalArgumentException("not a footman");
        };
    }
    boolean covers(int slot,Vec3 soldier,Vec3 enemy){
        if(slot<0||slot>1||!RoadFooting.finite(soldier)||!RoadFooting.finite(enemy))return false;
        var at=post(slot);
        return soldier.distanceToSqr(at)<(REACH+1)*(REACH+1)&&enemy.distanceToSqr(at)<=REACH*REACH;
    }
    CompoundTag write(){
        var t=new CompoundTag();
        if(screen)t.putBoolean("screen",true);
        t.putDouble("x0",first.x);t.putDouble("y0",first.y);t.putDouble("z0",first.z);
        t.putDouble("x1",second.x);t.putDouble("y1",second.y);t.putDouble("z1",second.z);
        return t;
    }
    static ReedOrder read(CompoundTag t){
        return new ReedOrder(new Vec3(t.getDouble("x0"),t.getDouble("y0"),t.getDouble("z0")),
                new Vec3(t.getDouble("x1"),t.getDouble("y1"),t.getDouble("z1")),t.getBoolean("screen"));
    }
}
