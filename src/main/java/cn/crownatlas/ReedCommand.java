package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** One order for just the two infantry posts. Use fixed compass bearings:
 * the west file is on the same side of the gate for both armies. */
final class ReedCommand {
    private ReedCommand(){}
    static final int DRESS=100,OPENING=120;
    static int west(int side){return side==1?0:3;}
    static int east(int side){return side==1?1:5;}

    // Shared by the post's preview, the clearance test and the actual
    // orders. Both men leave a lane for the bowman between the gate piers.
    static Vec3 target(int slot,int owner,int side){
        if(side==0||ReedFront.side(slot)!=side)return ReedGate.muster(slot,owner);
        var arch=Vec3.atBottomCenterOf(ReedGate.center().north(5));
        boolean lead=west(side)==slot;
        return arch.add(lead?-1.93:-1.04,0,(side==owner?1:-1)*(lead?2.55:4.20));
    }
    static boolean prefer(double nearest,double west){
        // Keep the ordinary target when someone else is already in striking
        // range. Do not chase a retreating point man through the other line.
        return nearest>2.9*2.9&&west<=nearest+4*4&&west<RoadMelee.PURSUIT*RoadMelee.PURSUIT;
    }
    private static boolean route(ServerLevel l,RoadFighter unit,Vec3 goal,RoadFighter moved){
        var from=unit.position();
        if(!unit.onGround()||!ReedGate.inside(from)||from.distanceToSqr(goal)>6*6||
                !RoadFooting.loaded(l,from,goal,1))return false;
        int count=Math.max(1,(int)Math.ceil(from.distanceTo(goal)*4));
        for(int i=1;i<=count;i++){
            var at=from.lerp(goal,(double)i/count);
            if(!l.isPositionEntityTicking(BlockPos.containing(at)))return false;
            var feet=StreetLifeGround.footing(l,at.x,at.y,at.z);
            if(feet==null||Math.abs(feet.y-at.y)>.1)return false;
            var space=unit.getDimensions(unit.getPose()).makeBoundingBox(feet).inflate(.10,0,.10);
            if(!l.getEntitiesOfClass(LivingEntity.class,space,e->e!=unit&&e!=moved&&e.isAlive()&&!e.isSpectator()).isEmpty())
                return false;
        }
        return true;
    }
    static boolean separated(Vec3 lead,Vec3 start,Vec3 end){
        var leg=end.subtract(start);
        double t=leg.lengthSqr()==0?0:lead.subtract(start).dot(leg)/leg.lengthSqr();
        return start.lerp(end,Math.max(0,Math.min(1,t))).distanceToSqr(lead)>1.25*1.25;
    }
    static boolean clear(ServerLevel level,int owner,int side,RoadFighter lead,RoadFighter rear){
        if(lead==null||rear==null||lead.slot()!=west(side)||rear.slot()!=east(side)||
                lead.gateSide()!=side||rear.gateSide()!=side)return false;
        var a=target(lead.slot(),owner,side);var b=target(rear.slot(),owner,side);
        // The west man steps up first. Only after he clears his old post
        // does the east man cross the street behind him.
        return separated(a,rear.position(),b)&&route(level,lead,a,null)&&route(level,rear,b,lead);
    }
}
