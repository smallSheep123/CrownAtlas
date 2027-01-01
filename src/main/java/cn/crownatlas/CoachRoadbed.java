package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Resolve the running gear against the road players actually see. Nothing
 * here requests chunks or rebuilds the road from its original height map. */
final class CoachRoadbed {
    private CoachRoadbed(){}
    record Ground(Vec3 centre,float horseLift){}

    static boolean loaded(ServerLevel level,CoachMotion.Pose pose,double y){
        var point=new Vec3(pose.x(),y,pose.z());
        return RoadFooting.loaded(level,point,point,6)&&level.isPositionEntityTicking(BlockPos.containing(point));
    }

    // Visibility alone would allow mounting over a fence or across a hole.
    static boolean canBoard(ServerLevel level,Vec3 start,Vec3 finish){
        if(!RoadFooting.loaded(level,start,finish,2))return false;
        int samples=max(1,(int)ceil(start.distanceTo(finish)/.4));
        double y=start.y;
        for(int step=1;step<=samples;step++){
            var pos=start.lerp(finish,(double)step/samples);
            var floor=StreetLifeGround.footing(level,pos.x,y,pos.z);
            if(floor==null||abs(floor.y-y)>.601)return false;
            y=floor.y;
        }
        return abs(y-finish.y)<=.601;
    }

    static Vec3 landing(ServerLevel level,Vec3 centre){
        var floor=StreetLifeGround.footing(level,centre.x,centre.y,centre.z);
        if(floor!=null&&abs(floor.y-centre.y)<=.601)return floor;
        // A block can have changed while waiting. Stay within the footprint
        // of the vehicle and try a wheel edge instead of dropping into a hole.
        for(int i=0;i<8;i++){
            double a=i*PI/4;
            var edge=StreetLifeGround.footing(level,centre.x+.67*cos(a),centre.y,centre.z+.67*sin(a));
            if(edge!=null&&abs(edge.y-centre.y)<=.601)return edge;
        }
        return centre;
    }

    // At rest there is no previous hoof height. The station records the
    // coarse half-block survey, while sloped paving uses sixteenths.
    static Ground departure(ServerLevel level,CoachMotion.Pose pose,double y,ServerPlayer rider){
        var support=StreetLifeGround.laden(level,pose.x(),y,pose.z());
        return support==null?null:check(level,pose,y,support.y,rider);
    }
    static Ground check(ServerLevel level,CoachMotion.Pose pose,double y,double horseY,ServerPlayer rider){
        var cart=StreetLifeGround.laden(level,pose.x(),y,pose.z());
        if(cart==null||abs(cart.y-y)>.601)return null;
        // A wide axle can bridge a hole. Do not take a passenger anywhere
        // the player could not safely dismount at the centre of the car.
        var seat=StreetLifeGround.footing(level,cart.x,cart.y,cart.z);
        if(seat==null||abs(seat.y-cart.y)>.601)return null;
        double hx=pose.aheadX(CoachMotion.TEAM),hz=pose.aheadZ(CoachMotion.TEAM);
        var horse=StreetLifeGround.laden(level,hx,horseY,hz);
        if(horse==null||abs(horse.y-horseY)>.601||abs(horse.y-cart.y)>1.001)return null;
        if(!clear(level,cart.x,cart.y,cart.z,.72,2.91)||
                !clear(level,hx,horse.y,hz,.72,2.55))return null;
        // Include the rear, coachman's bench and the team between the two
        // measured supports. Half-step clearance is below the carriage.
        for(double d=-1.2;d<=3.61;d+=1.2){
            double base=d<1.5?cart.y:horse.y;
            if(!clear(level,pose.aheadX(d),base+.601,pose.aheadZ(d),.72,2.3))return null;
        }
        // Never board through another coach or a player in front of the team.
        var lane=new AABB(cart.x,cart.y,cart.z,hx,horse.y+2.5,hz).inflate(1.4,.1,1.4);
        for(var e:level.getEntities(rider,lane,e->e!=rider.getVehicle()&&
                (e instanceof CoachEntity||e instanceof ServerPlayer)&&e.isAlive()&&!e.isSpectator())){
            double dx=e.getX()-cart.x,dz=e.getZ()-cart.z;
            double side=abs(dx*(hz-cart.z)-dz*(hx-cart.x))/CoachMotion.TEAM;
            double along=(dx*(hx-cart.x)+dz*(hz-cart.z))/CoachMotion.TEAM;
            if(side<.76+e.getBbWidth()*.5&&along>=-1.2&&along<4.2)return null;
        }
        return new Ground(cart,(float)(horse.y-cart.y));
    }
    private static boolean clear(ServerLevel level,double x,double y,double z,double radius,double height){
        var box=new AABB(x-radius,y+.001,z-radius,x+radius,y+height,z+radius);
        return level.getWorldBorder().isWithinBounds(box)&&!level.getBlockCollisions(null,box).iterator().hasNext()
                &&!level.containsAnyLiquid(box);
    }
}
