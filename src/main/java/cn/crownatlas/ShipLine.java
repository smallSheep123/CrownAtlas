package cn.crownatlas;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** An attended life line on a stationary hull. The ship's crew heave until
 * the swimmer's feet clear the gunwale and then pull inboard. All movement
 * uses the normal player velocity, water and solid collision rules. */
final class ShipLine {
    private UUID swimmer;
    private int ticks;
    private double u,v;
    private boolean clear;

    boolean occupied(){return swimmer!=null;}
    void release(){swimmer=null;ticks=0;clear=false;}

    private boolean landing(ServerPlayer player,Windship ship,double x,double z){
        var f=ship.frame();
        double px=f.wx(x,z),pz=f.wz(x,z);
        // Include the full vertical path back to the deck, not just the feet.
        if(!ship.level().noCollision(player,new AABB(px-.35,67.01,pz-.35,px+.35,70.85,pz+.35)))return false;
        for(var other:ship.level().players())if(other!=player&&!other.isSpectator()&&
                other.distanceToSqr(px,67,pz)<1.25)return false;
        u=x;v=z;
        return true;
    }

    boolean cast(ServerPlayer player,Windship ship){
        if(occupied()||player.isPassenger()||!player.isInWater())return false;
        var f=ship.frame();
        double x=f.u(player.getX(),player.getZ()),z=f.v(player.getX(),player.getZ());
        double side=x<0?-1:1;
        double end=Mth.clamp(z,-8.0,8.0);
        double inner=Math.abs(z)>8?1.46:2.55;
        if(!landing(player,ship,side*inner,end)&&!landing(player,ship,side*1.53,end)&&
                !landing(player,ship,side*1.6,end*.8))return false;
        swimmer=player.getUUID();
        ticks=0;clear=false;
        return true;
    }

    void tick(ServerLevel level,Windship ship){
        if(!occupied())return;
        if(++ticks>70||!(level.getEntity(swimmer) instanceof ServerPlayer p)||p.isSpectator()||
                !p.isAlive()||p.isPassenger()||p.getAbilities().flying||p.distanceToSqr(ship)>18*18||
                p.getY()<59||p.getY()>71||ship.aboard(p)&&p.onGround()){
            release();return;
        }
        var f=ship.frame();
        double dx=f.wx(u,v)-p.getX(),dz=f.wz(u,v)-p.getZ();
        double remaining=Math.hypot(dx,dz);
        // Stop pulling horizontally before letting the climber drop. Never
        // launch a player through a mast if the landing has become occupied.
        if(clear&&remaining<.44){
            p.setDeltaMovement(0,-.08,0);
            p.hurtMarked=true;
            release();
            return;
        }
        double lift=68.56-p.getY();
        if(p.getY()>68.31)clear=true;
        double step=clear?Math.min(.33,remaining*.65):.0;
        double force=step/Math.max(remaining,.01);
        p.setDeltaMovement(new Vec3(dx*force,Mth.clamp(lift*.5+.074,-.14,.46),dz*force));
        p.fallDistance=0;
        p.hurtMarked=true;
    }
}
