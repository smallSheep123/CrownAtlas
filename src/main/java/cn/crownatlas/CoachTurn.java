package cn.crownatlas;

import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Both endpoints of a diagonal step can be legal while the inside corner
 * of the vanilla major-axis sweep catches a raised quarter of a paving
 * stone. Check both complete wheel paths at the higher of the two treads.
 * The caller still moves the real car with the normal collision resolver. */
final class CoachTurn {
    private CoachTurn(){}
    enum Order { NORMAL, X_FIRST, Z_FIRST, BLOCKED }
    static void move(Entity entity,Vec3 delta,Order turn){
        if(turn==Order.BLOCKED)throw new IllegalArgumentException("blocked coach");
        if(turn!=Order.NORMAL){
            if(delta.y>0)entity.move(MoverType.SELF,new Vec3(0,delta.y,0));
            if(turn==Order.X_FIRST){
                entity.move(MoverType.SELF,new Vec3(delta.x,0,0));
                entity.move(MoverType.SELF,new Vec3(0,0,delta.z));
            }else{
                entity.move(MoverType.SELF,new Vec3(0,0,delta.z));
                entity.move(MoverType.SELF,new Vec3(delta.x,0,0));
            }
            if(delta.y<0)entity.move(MoverType.SELF,new Vec3(0,delta.y,0));
        }else if(delta.y<0){
            entity.move(MoverType.SELF,new Vec3(delta.x,0,delta.z));
            entity.move(MoverType.SELF,new Vec3(0,delta.y,0));
        }else entity.move(MoverType.SELF,delta);
    }
    static Order plan(AABB box,Vec3 delta,Predicate<AABB> clear){
        double x=delta.x,z=delta.z;
        if(x==0||z==0)return Order.NORMAL;
        var lifted=box.move(0,Math.max(0,delta.y),0);
        boolean majorX=Math.abs(x)>=Math.abs(z);
        if(legal(lifted,x,z,majorX,clear))return Order.NORMAL;
        if(legal(lifted,x,z,!majorX,clear))return majorX?Order.Z_FIRST:Order.X_FIRST;
        return Order.BLOCKED;
    }
    private static boolean legal(AABB box,double dx,double dz,boolean xFirst,Predicate<AABB> clear){
        double x=xFirst?dx:0,z=xFirst?0:dz;
        return clear.test(box.expandTowards(x,0,z))&&
                clear.test(box.move(x,0,z).expandTowards(dx-x,0,dz-z));
    }
}
