package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.Wayfarer.Activity.*;

/** The passenger keeps her UUID and her live body across the gangway.
 * The visit belongs to the world, never to the paid-off or departing hull. */
final class ChandlerVisit {
    final ChandlerWay way;
    private final StreetLifeGround gait=new StreetLifeGround();
    private Wayfarer body;
    ChandlerVisit(ChandlerWay way){this.way=way;}

    static ChandlerVisit disembark(GuestRoute route,Wayfarer actor,boolean missed){
        var visit=new ChandlerVisit(new ChandlerWay(route,actor.position(),missed));
        visit.body=actor;
        actor.chandler(visit.way.identity());
        visit.gait.stop(actor);
        return visit;
    }
    Wayfarer waiting(){
        return body!=null&&!body.isRemoved()&&body.onGround()&&!body.busy()&&
                way.ready()&&way.near(body.position())?body:null;
    }
    private boolean restore(ServerLevel level){
        Vec3 at=way.feet;
        if(!level.isPositionEntityTicking(BlockPos.containing(at))||
                level.getEntity(Wayfarer.stableId(level,way.route.id))!=null)return false;
        var pos=StreetLifeGround.resume(level,at);
        if(pos==null||Math.abs(pos.y-at.y)>.06||StreetLifeGround.visible(level,pos))return false;
        var w=Wayfarer.create(level,Wayfarer.Role.TRAVELLER,way.route.id);
        w.chandler(way.identity());
        w.moveTo(pos.x,pos.y,pos.z,way.target().facing(),0);
        if(!level.noCollision(w)||!level.addFreshEntity(w))return false;
        body=w;gait.stop(w);return true;
    }
    private static boolean near(ServerLevel level,Vec3 at){
        for(var p:NearbyPlayers.around(level,at.x,at.z))if(p.distanceToSqr(at)<104*104)return true;
        return false;
    }
    // Returns true only for a changed, saveable itinerary. No pathfinder,
    // forced chunks, custom client state or clock advance in empty districts.
    boolean tick(ServerLevel level,long arrived,ShipRecord ferry){
        if(body!=null&&body.isRemoved())body=null;
        if(body==null){
            if(level.getGameTime()%20!=0||!near(level,way.feet)||!restore(level))return false;
        }
        var w=body;
        if(!w.busy()&&!near(level,w.position())){
            gait.stop(w);w.discard();body=null;
            return true;
        }
        if(!level.isPositionEntityTicking(w.blockPosition()))return false;
        if(w.busy()){
            gait.stop(w);w.setActivity(TALK);return false;
        }
        boolean moved=w.onGround()&&!w.isInWaterOrBubble()&&w.position().distanceToSqr(way.feet)>1e-8;
        if(moved)way.feet=w.position();
        if(w.onGround()&&way.near(w.position())){
            long now=level.getDayTime(),clock=Math.floorMod(now,24000);
            boolean day=clock<12500||clock>=23000;
            boolean dry=day&&!level.isRaining();
            boolean booked=ferry!=null&&ferry.stage==ShipRecord.Stage.SIGNED&&ferry.course.to()==way.route.home;
            int previous=way.node(),pause=way.pause();
            boolean going=way.returning();
            boolean walk=way.advance(ChandlerWay.due(now,arrived),dry,booked,ferry!=null&&ferry.free());
            if(!way.identity().equals(w.identity()))w.chandler(way.identity());
            if(!walk){
                gait.stop(w);
                // Stop sliding, but let the vanilla gravity step keep real
                // contact with the floor on every tick of the visit.
                w.setDeltaMovement(0,w.getDeltaMovement().y,0);
                int here=way.node();
                var pose=here==ChandlerWay.SHOP?!day?REST:!dry?SHELTER:WORK:IDLE;
                w.setActivity(pose);
                float facing=way.target().facing();
                if(here==ChandlerWay.SHOP&&dry&&w.tickCount%213<73)facing=way.route==GuestRoute.CHANDLER?169:-178;
                float yaw=Mth.approachDegrees(w.getYRot(),facing,9);
                w.setYRot(yaw);w.setYBodyRot(yaw);w.setYHeadRot(yaw);
                w.setXRot(Mth.approachDegrees(w.getXRot(),pose==WORK?12:4,3));
                return moved||previous!=here||pause!=way.pause()||going!=way.returning();
            }
            gait.stop(w);
            moved=true;
        }
        if(!gait.advance(level,w,way.target(),false)){
            gait.stop(w);way.retry();
            return true;
        }
        return moved;
    }
}
