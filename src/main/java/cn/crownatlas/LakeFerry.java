package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.PassageClearance.Status.*;

/** One free, local excursion on White Sail's existing approach. This is
 * deliberately not a seventh freight contract. It neither reads nor writes
 * coastal ship state, passenger wages, manifests or fare receipts. */
final class LakeFerry {
    private LakeFerry(){}
    private static final Map<ServerLevel,Visit> visits=new WeakHashMap<>();
    private static final double SEE=112.,FADE=136.;
    private static final class Visit {
        final ShipLine rope=new ShipLine();
        final LakeWings wings=new LakeWings();
        boolean pier;
        Waiting waiting;
        long blocked;
    }
    private record Waiting(UUID id,Vec3 at,long since){}
    private static Visit visit(ServerLevel l){return visits.computeIfAbsent(l,k->new Visit());}
    private static boolean district(ServerPlayer p){
        return p.level().dimension()==Level.OVERWORLD&&p.getX()>=2200&&p.getX()<=2880&&
                p.getZ()>=-175&&p.getZ()<=240;
    }
    private static void say(ServerPlayer p,String key){
        p.displayClientMessage(SailText.get("lake."+key),true);
    }
    private static boolean occupied(VoyageBook b,ServerPlayer p){
        var id=p.getUUID();
        return b.locked()||b.contract(id)!=null||b.escorts.active(id)||id.equals(b.packWork.helper());
    }
    private static boolean steady(ServerPlayer p,Windship ship){
        return ship.aboard(p)&&p.onGround()&&!p.getAbilities().flying&&!p.isSleeping()&&
                !p.isInWaterOrBubble()&&Math.abs(p.getY()-LakeCourse.DECK_Y)<.08&&
                ship.frame().covers(p.getX(),p.getZ(),-.10);
    }
    private static boolean nearWater(ServerPlayer p,Windship ship){
        return !p.isPassenger()&&p.isInWater()&&p.getY()>61&&!ship.aboard(p)&&
                ship.frame().covers(p.getX(),p.getZ(),2.6);
    }
    static void request(ServerPlayer p,Windship ship,SailOrder op,long token){
        var l=p.serverLevel();
        if(!district(p)||!RoadCamp.single(l)||l.players().get(0)!=p||p.isRemoved()||
                !p.isAlive()||p.isSpectator()||!ship.lake()||ship.wing()||token!=ship.lakeToken()||
                l.getEntity(ship.getUUID())!=ship)return;
        var trip=LakeLaunch.get(l);
        if(trip.locked()||!trip.ship().equals(ship.getUUID()))return;
        var id=p.getUUID();
        var v=visit(l);
        if(op==SailOrder.RESCUE){
            if(!trip.sailing()&&(trip.owns(id)||trip.docked())&&nearWater(p,ship))v.rope.cast(p,ship);
            return;
        }
        if(op==SailOrder.HOLD){
            if(ship.aboard(p)&&trip.pause(id)){ship.presentLake(trip);v.wings.hold(l,trip);}
            return;
        }
        boolean convoy=op==SailOrder.DRILL;
        boolean cast=op==SailOrder.CAST||convoy;
        if(!cast&&op!=SailOrder.RESUME||convoy&&!p.isShiftKeyDown()||v.rope.occupied())return;
        if(!steady(p,ship)){say(p,"shore");return;}
        if(occupied(VoyageBook.get(l),p)){say(p,"busy");return;}
        if(cast&&!LakeCourse.landing(l)){say(p,"blocked");return;}
        if(cast?trip.start(id,convoy):trip.resume(id)){
            trip.remember(id,p.getX(),p.getY(),p.getZ());
            v.blocked=0;
            ship.presentLake(trip);
            say(p,convoy?"departWings":"depart");
        }
    }

    // Boarding shares the existing client login protection. On the server
    // the shore remains untouched; never place the player on a missing boat.
    static UUID returning(ServerPlayer p){
        if(!district(p)||!p.isAlive()||p.isSpectator()||p.isPassenger()||
                !p.getServer().isSingleplayerOwner(p.getGameProfile())||p.getServer().isPublished())return null;
        var l=p.serverLevel();
        var trip=LakeLaunch.get(l);
        if(trip.locked()||trip.rejoin(p.getUUID(),p.getX(),p.getY(),p.getZ())==null)return null;
        visit(l).waiting=new Waiting(p.getUUID(),p.position(),l.getGameTime());
        return trip.ship();
    }
    static void leaving(ServerPlayer p){
        var l=p.serverLevel();
        var v=visits.get(l);
        if(v==null)return;
        v.waiting=null;v.rope.release();v.pier=false;
        var trip=LakeLaunch.get(l);
        if(trip.locked()||!district(p))return;
        var id=p.getUUID();
        trip.pause(id);
        if(p.isAlive()&&!p.isRemoved()&&l.getEntity(trip.ship()) instanceof Windship ship&&ship.lake()){
            if(ship.aboard(p))trip.remember(id,p.getX(),p.getY(),p.getZ());
            else if(p.isInWaterOrBubble()||p.isPassenger())trip.clear(id);
            ship.presentLake(trip);
        }
    }
    private static void guard(Visit v,ServerPlayer p,LakeLaunch trip,Entity actor){
        var w=v.waiting;
        if(w==null)return;
        long age=p.level().getGameTime()-w.since;
        if(actor!=null||age<0||age>=Voyages.DECK_WAIT||!w.id.equals(p.getUUID())||
                !p.isAlive()||p.isRemoved()||p.isPassenger()||p.position().distanceToSqr(w.at)>1||
                Math.abs(p.getY()-w.at.y)>.09||trip.rejoin(w.id,p.getX(),p.getY(),p.getZ())==null){
            v.waiting=null;return;
        }
        var speed=p.getDeltaMovement();
        if(speed.y<0)p.setDeltaMovement(speed.x,0,speed.z);
        p.resetFallDistance();
    }

    static boolean waterTraffic(ServerLevel l,ShipFrame f,Windship self,ServerPlayer p){
        var region=new AABB(f.x()-16,61,f.z()-16,f.x()+16,71,f.z()+16);
        var hull=new PassageClearance.Footprint(f);
        for(var e:l.getEntities(self,region,e->e!=p&&e.isAlive()&&
                (e instanceof Boat||e instanceof Windship||e instanceof ServerPlayer))){
            var box=e.getBoundingBox();
            if(e instanceof Windship||hull.overlaps((box.minX+box.maxX)*.5,(box.minZ+box.maxZ)*.5,
                    box.getXsize()*.5+.12,box.getZsize()*.5+.12,false))return true;
        }
        return false;
    }
    static boolean open(ServerLevel l,LakeCourse.Pose pose){
        return l.isPositionEntityTicking(BlockPos.containing(pose.x(),LakeCourse.DECK_Y,pose.z()))&&
                PassageClearance.physical(l,pose.frame())==CLEAR;
    }
    private static void sail(ServerLevel l,LakeLaunch trip,Visit v,Windship ship,ServerPlayer p){
        var id=p.getUUID();
        if(!trip.owns(id))return;
        if(!p.isAlive()||p.isSpectator()||p.isPassenger()||p.getAbilities().flying||
                p.isInWaterOrBubble()||!ship.aboard(p)){
            if(trip.stop(id)&&p.isAlive())say(p,"overboard");
            return;
        }
        var next=trip.at(trip.tick()+1);
        var status=PassageClearance.physical(l,next.frame());
        if(status==CLEAR&&trip.convoy())status=v.wings.next(l,trip,p);
        if(status==UNLOADED||!l.isPositionEntityTicking(BlockPos.containing(next.x(),67,next.z()))){
            if(v.blocked++==0)say(p,"slow");
            if(v.blocked>=60)trip.pause(id);
            return;
        }
        v.blocked=0;
        if(status!=CLEAR||waterTraffic(l,next.frame(),ship,p)||
                trip.tick()+1==trip.length()&&!LakeCourse.landing(l)){
            trip.pause(id);say(p,trip.convoy()?"haltWing":"blocked");return;
        }
        if(!trip.advance(id))return;
        if(trip.docked())say(p,"moored");
        else if(trip.convoy()){
            if(trip.tick()==LakeConvoy.FORM)say(p,"formed");
            if(trip.tick()==LakeConvoy.BREAK)say(p,"separate");
        }
    }

    static void tick(ServerLevel l){
        if(l.dimension()!=Level.OVERWORLD)return;
        var v=visits.get(l);
        if(!RoadCamp.single(l)){
            // Opening to LAN suspends this private service without pulling
            // a physical deck out from under anyone in the same tick.
            if(v!=null){
                var trip=LakeLaunch.get(l);
                if(trip.sailing())trip.pause(trip.visitor());
                if(!trip.locked()&&l.getEntity(trip.ship()) instanceof Windship ship&&ship.lake())
                    ship.presentLake(trip);
                v.wings.hold(l,trip);
                v.rope.release();v.waiting=null;
            }
            return;
        }
        var p=l.players().get(0);
        if(v==null&&!district(p))return;
        var trip=LakeLaunch.get(l);
        if(trip.locked())return;
        var here=trip.pose();
        double d=p.distanceToSqr(here.x(),67,here.z());
        if(v==null&&d>SEE*SEE&&trip.docked())return;
        if(v==null)v=visit(l);
        var id=p.getUUID();
        var actor=l.getEntity(trip.ship());
        guard(v,p,trip,actor);
        if(d>FADE*FADE){
            v.wings.clear(l);
            if(trip.owns(id))trip.stop(id);
            trip.clear(id);
            if(actor instanceof Windship ship&&ship.lake())ship.discard();
            else if(actor==null){
                v.rope.release();
                if(trip.owns(id))trip.abandon(id);
                if(!trip.docked()&&l.getChunkSource().getChunkNow(((int)Math.floor(here.x()))>>4,
                        ((int)Math.floor(here.z()))>>4)==null)trip.recall();
                if(trip.docked())visits.remove(l);
            }
            return;
        }
        if(actor==null){
            if(!p.isAlive()||p.isSpectator()||d>SEE*SEE||
                    trip.docked()&&!LakeCourse.landing(l)||!open(l,here)||
                    waterTraffic(l,here.frame(),null,p))return;
            var boat=new Windship(Voyages.SHIP.get(),l);
            boat.setUUID(trip.ship());
            boat.setCustomName(SailText.get("lake.dock"));
            boat.presentLake(trip);
            if(!l.addFreshEntity(boat))return;
            actor=boat;
        }
        if(!(actor instanceof Windship ship)||!ship.lake())return;
        boolean byPier=trip.docked()&&p.distanceToSqr(LakeCourse.PIER_X+.5,LakeCourse.PIER_Y,
                LakeCourse.PIER_Z+.5)<8*8&&!ship.aboard(p)&&p.onGround();
        if(byPier&&!v.pier)say(p,"near");
        v.pier=byPier;
        if(v.rope.occupied())v.rope.tick(l,ship);
        if(trip.sailing())sail(l,trip,v,ship,p);
        ship.presentLake(trip);
        v.wings.present(l,trip,p);
        if(ship.aboard(p)&&!p.getAbilities().flying&&!p.isInWaterOrBubble()){
            trip.remember(id,p.getX(),p.getY(),p.getZ());
        }else if(trip.hasFoot()&&v.waiting==null)trip.clear(id);
    }
}
