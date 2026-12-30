package cn.crownatlas;

import java.util.UUID;
import java.util.function.Predicate;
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
    private Vec3 lead;

    boolean occupied(){return swimmer!=null;}
    void release(){swimmer=null;ticks=0;clear=false;lead=null;}

    private static AABB shaft(double x,double y,double z){
        return new AABB(x-.299999,y+.005,z-.299999,x+.299999,70.85,z+.299999);
    }
    private static AABB below(Vec3 p,double x,double z){
        // Ignore a one-micrometre rounding error against a touching hull.
        return new AABB(p.x-.299999,p.y+.005,p.z-.299999,p.x+.299999,66.99,p.z+.299999)
                .expandTowards(x-p.x,0,z-p.z);
    }
    private static AABB across(double x,double z,double endX,double endZ){
        return new AABB(x-.33,68.24,z-.33,x+.33,70.85,z+.33).expandTowards(endX-x,0,endZ-z);
    }
    // A rotated rail can overhang the deck's collision strips. Only that
    // rail permits a short outward lead; a pier roof is not a rescue route.
    static Vec3 liftPoint(ShipFrame f,Vec3 p,double x,double z,Predicate<AABB> open,Predicate<AABB> rail){
        var up=shaft(p.x,p.y,p.z);
        if(open.test(up))return open.test(across(p.x,p.z,x,z))?p:null;
        if(p.y>=65||!rail.test(up))return null;
        double a=f.u(p.x,p.z),b=f.v(p.x,p.z);
        double du=Math.abs(a)<1?0:Math.copySign(1,a),dv=Math.abs(b)>8?Math.copySign(1,b):0;
        double length=Math.hypot(du,dv);
        if(length==0)return null;
        for(int i=1;i<=7;i++){
            double k=.2*i/length,tx=f.wx(a+k*du,b+k*dv),tz=f.wz(a+k*du,b+k*dv);
            if(!open.test(below(p,tx,tz)))return null;
            if(open.test(shaft(tx,p.y,tz).inflate(.04,0,.04))&&open.test(across(tx,tz,x,z)))return new Vec3(tx,p.y,tz);
        }
        return null;
    }
    private static boolean ownRail(Windship ship,AABB area){
        for(var part:ship.getParts()){
            var box=part.getBoundingBox();
            if(part.canBeCollidedWith()&&box.minY==ship.getY()&&box.maxY<ship.getY()+1.1&&
                    box.intersects(area))return true;
        }
        return false;
    }
    private static boolean open(ServerPlayer p,AABB area){
        var level=p.serverLevel();
        for(int x=Mth.floor(area.minX)>>4;x<=Mth.floor(area.maxX)>>4;x++)
            for(int z=Mth.floor(area.minZ)>>4;z<=Mth.floor(area.maxZ)>>4;z++)
                if(level.getChunkSource().getChunkNow(x,z)==null)return false;
        return level.noCollision(p,area)&&level.getEntitiesOfClass(ServerPlayer.class,area,
                other->other!=p&&other.isAlive()&&!other.isSpectator()).isEmpty();
    }

    private boolean landing(ServerPlayer player,Windship ship,double x,double z){
        var f=ship.frame();
        double px=f.wx(x,z),pz=f.wz(x,z);
        // Include the full vertical path back to the deck, not just the feet.
        if(!open(player,new AABB(px-.35,67.01,pz-.35,px+.35,70.85,pz+.35)))return false;
        for(var other:ship.level().players())if(other!=player&&!other.isSpectator()&&
                other.distanceToSqr(px,67,pz)<1.25)return false;
        lead=liftPoint(f,player.position(),px,pz,area->open(player,area),area->ownRail(ship,area));
        if(lead==null)return false;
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
        if(!clear&&!open(p,shaft(p.getX(),p.getY(),p.getZ()))){
            // Do not chase a moving swimmer, force them into another hull
            // or keep winching against a new obstruction.
            if(lead==null||ticks>14||p.getY()>=65||!open(p,below(p.position(),lead.x,lead.z))||
                    !open(p,shaft(lead.x,p.getY(),lead.z))){release();return;}
            double a=lead.x-p.getX(),b=lead.z-p.getZ(),left=Math.hypot(a,b);
            if(left<.005||left>1.65){release();return;}
            double rate=Math.min(.21,left*.85)/left;
            p.setDeltaMovement(a*rate,.035,b*rate);
            p.hurtMarked=true;
            return;
        }
        lead=null;
        if(!open(p,across(p.getX(),p.getZ(),f.wx(u,v),f.wz(u,v)))||
                !open(p,shaft(f.wx(u,v),67,f.wz(u,v)))){release();return;}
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
