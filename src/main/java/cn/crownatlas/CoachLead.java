package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** One optional led mount on the Greenfields–Birch relay. Never make it a
 * passenger of the non-saving coach. Vanilla keeps the same horse in its
 * real chunk even if the player logs off or leaves en route. */
final class CoachLead {
    static final int EXTRA=1;
    enum Offer { NONE, PARK, READY }
    record Quote(UUID owner,UUID horse,int actor,int from,int to){}
    static boolean serves(int from,int to){return from==0&&to==1||from==1&&to==0;}
    static int total(int regular,boolean withHorse){
        return withHorse?Math.addExact(regular,EXTRA):regular;
    }

    /** The animal steps onto the departure post only after the coach has
     * vacated it, then follows exactly the same bends, one gap behind. */
    record Hitch(int from,CoachMotion.Line line,double x,double z,double gap){
        static Hitch at(int from,int to,Vec3 feet){
            if(!serves(from,to)||!RoadFooting.finite(feet))return null;
            var line=CoachMotion.route(from,to);
            if(line==null)return null;
            var s=line.stop(from);
            double a=toRadians(s.yaw()),dx=feet.x-s.x(),dz=feet.z-s.z();
            double gap=dx*sin(a)-dz*cos(a),side=dx*cos(a)+dz*sin(a);
            if(gap<2.6||gap>6.5||abs(side)>2.1||abs(feet.y-s.y())>1.6)return null;
            return new Hitch(from,line,feet.x,feet.z,gap);
        }
        CoachMotion.Pose target(double metres){
            if(!Double.isFinite(metres)||metres<0||metres>line.length())throw new IllegalArgumentException("road mileage");
            if(metres>=gap)return line.at(from,metres-gap);
            var s=line.stop(from);
            double t=metres/gap;
            return new CoachMotion.Pose(x+(s.x()-x)*t,z+(s.z()-z)*t,s.yaw());
        }
    }

    static Offer option(int from,int to,UUID deed,Quote q){
        if(!serves(from,to)||deed==null)return Offer.NONE;
        return q!=null&&deed.equals(q.horse())&&q.from()==from&&q.to()==to?Offer.READY:Offer.PARK;
    }
    private static boolean available(ServerPlayer p,Horse h){
        var l=p.serverLevel();
        return RoadCamp.single(l)&&p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&!p.isCreative()&&
                !p.hasDisconnected()&&l.getEntity(p.getUUID())==p&&h.level()==l&&l.getEntity(h.getUUID())==h&&
                h.isAlive()&&!h.isRemoved()&&!h.isPassenger()&&!h.isVehicle()&&!h.isLeashed()&&
                !h.isBaby()&&!h.isNoAi()&&h.isSaddled()&&h.hurtTime==0&&!h.isOnFire()&&!h.isInWaterOrBubble()&&
                p.distanceToSqr(h)<144&&l.isPositionEntityTicking(h.blockPosition())&&SaddleYard.owned(p.getUUID(),h);
    }
    static Quote quote(ServerPlayer p,int from,int to,UUID deed){
        if(!serves(from,to)||deed==null||!(p.serverLevel().getEntity(deed) instanceof Horse h)||
                !available(p,h)||!h.onGround()||Hitch.at(from,to,h.position())==null||!p.hasLineOfSight(h))return null;
        var start=CoachMotion.station(from,to);
        if(!CoachRoadbed.canBoard(p.serverLevel(),h.position(),new Vec3(start.x(),start.y(),start.z())))return null;
        return new Quote(p.getUUID(),deed,h.getId(),from,to);
    }
    static CoachLead prepare(ServerPlayer p,VoyageBook book,int from,int to,Quote offer){
        if(offer==null||book.locked()||!offer.equals(quote(p,from,to,book.mounts.owned(p.getUUID()))))return null;
        var h=(Horse)p.serverLevel().getEntity(offer.horse());
        var hitch=Hitch.at(from,to,h.position());
        return hitch==null?null:new CoachLead(h,hitch);
    }

    record Step(Vec3 delta,CoachTurn.Order order,float yaw){}
    private final Horse animal;
    private final Hitch path;
    private Vec3 last;
    private CoachLead(Horse h,Hitch path){
        animal=h;this.path=path;last=h.position();
    }
    boolean attached(ServerPlayer p){
        // A knock, a death or a different entity ends the trip here.
        // No attempt is made to pull anything back from an unloaded chunk.
        return available(p,animal)&&!VoyageBook.get(p.serverLevel()).locked()&&
                animal.position().subtract(last).horizontalDistanceSqr()<.0625&&abs(animal.getY()-last.y)<.61;
    }
    Step plan(ServerLevel l,double metres){
        var pose=path.target(metres);
        var at=animal.position();
        if(!l.isPositionEntityTicking(BlockPos.containing(pose.x(),at.y,pose.z())))return null;
        var feet=StreetLifeGround.laden(l,pose.x(),at.y,pose.z());
        if(feet==null||abs(feet.y-at.y)>1.001)return null;
        var d=feet.subtract(at);
        var room=animal.getBoundingBox().move(d);
        if(d.horizontalDistance()>.85||!l.getWorldBorder().isWithinBounds(room)||!l.noCollision(animal,room))return null;
        var turn=CoachTurn.plan(animal.getBoundingBox(),d,box->l.noCollision(animal,box));
        return turn==CoachTurn.Order.BLOCKED?null:new Step(d,turn,pose.yaw());
    }
    boolean step(Step s){
        var h=animal;
        var end=h.position().add(s.delta());
        h.getNavigation().stop();
        h.setDeltaMovement(Vec3.ZERO);
        h.setZza(0);h.setXxa(0);
        CoachTurn.move(h,s.delta(),s.order());
        if(h.position().distanceToSqr(end)>1e-6)return false;
        // A measured step down ends exactly on the road, without the
        // overshoot that normally tells vanilla a fall has ended. Do not
        // accumulate dozens of half-steps as one fall on release.
        h.setOnGround(true);h.resetFallDistance();
        h.setYRot(s.yaw());h.setYHeadRot(s.yaw());h.setYBodyRot(s.yaw());
        last=h.position();
        return true;
    }
}
