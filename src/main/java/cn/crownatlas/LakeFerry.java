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

/** Local excursion and river packet. A separate save and a separate visit
 * per service keep a passenger's last deck and the other bank independent
 * of each other and of the ocean charter book. */
final class LakeFerry {
    private static final LakeFerry WHITE=new LakeFerry(false,false),SOUTH=new LakeFerry(true,false),
            SPAN=new LakeFerry(false,true);
    private final boolean south,span;
    private LakeFerry(boolean south,boolean span){this.south=south;this.span=span;}
    private final Map<ServerLevel,Visit> visits=new WeakHashMap<>();
    private final Map<ServerLevel,UUID> away=new WeakHashMap<>();
    private static final double SEE=112.,FADE=136.;
    private static final class Visit {
        final ShipLine rope=new ShipLine();
        final LakeWings wings=new LakeWings();
        final SpindleRest rest=new SpindleRest();
        boolean pier;
        Waiting waiting;
        long blocked;
    }
    private record Waiting(UUID id,Vec3 at,long since){}
    private Visit visit(ServerLevel l){return visits.computeIfAbsent(l,k->new Visit());}
    static boolean riverDistrict(double x,double z){
        return SouthCourse.district(x,z)||SpindleCourse.district(x,z)||DeltaCourse.district(x,z);
    }
    private static boolean riverPier(ServerPlayer p,double radius){
        return SouthCourse.nearBank(p.getX(),p.getZ(),radius)||SpindleCourse.nearSpindle(p.getX(),p.getZ(),radius)||
                DeltaCourse.nearBank(p.getX(),p.getZ(),radius);
    }
    private boolean district(ServerPlayer p){
        return p.level().dimension()==Level.OVERWORLD&&(span?LakeSpanCourse.district(p.getX(),p.getZ()):south?riverDistrict(p.getX(),p.getZ()):
                p.getX()>=2200&&p.getX()<=2880&&p.getZ()>=-175&&p.getZ()<=240);
    }
    private boolean quay(ServerPlayer p,double radius){
        return span?LakeSpanCourse.nearBank(p.getX(),p.getZ(),radius):south&&riverPier(p,radius);
    }
    private LakeLaunch existing(ServerLevel l){
        return span?LakeLaunch.savedSpan(l):south?LakeLaunch.savedSouth(l):trip(l);
    }
    private LakeLaunch trip(ServerLevel l){return span?LakeLaunch.span(l):south?LakeLaunch.south(l):LakeLaunch.get(l);}
    private static boolean landing(ServerLevel l,LakeLaunch trip){
        if(trip.span())return LakeSpanLanding.ready(l,trip.docked()?trip.atSpanBay():!trip.upstream());
        if(!trip.river())return LakeCourse.landing(l);
        // When sailing the landing to check is the destination. At rest
        // validate the actual quay next to this vessel, even after a reload.
        if(trip.offshore())return DeltaLanding.ready(l,true);
        if(trip.delta()){
            boolean farther=trip.docked()?(trip.capeward()?trip.atCape():trip.atFerry()):!trip.upstream();
            if(trip.capeward())return DeltaLanding.ready(l,farther);
            return farther?DeltaLanding.ready(l,false):SpindleLanding.ready(l);
        }
        if(trip.spindle()){
            boolean spindle=trip.docked()?trip.atSpindle():!trip.upstream();
            return spindle?SpindleLanding.ready(l):SouthLanding.ready(l);
        }
        boolean vineyard=trip.docked()?trip.atVineyard():!trip.upstream();
        return vineyard?SouthLanding.ready(l):LakeCourse.southBay(l);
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
        (ship.span()?SPAN:ship.river()?SOUTH:WHITE).handle(p,ship,op,token);
    }
    private void handle(ServerPlayer p,Windship ship,SailOrder op,long token){
        var l=p.serverLevel();
        if(!district(p)||!RoadCamp.single(l)||l.players().get(0)!=p||p.isRemoved()||
                !p.isAlive()||p.isSpectator()||!ship.lake()||ship.wing()||token!=ship.lakeToken()||
                l.getEntity(ship.getUUID())!=ship)return;
        var trip=trip(l);
        if(trip.locked()||!trip.ship().equals(ship.getUUID()))return;
        var id=p.getUUID();
        var v=visit(l);
        if(op==SailOrder.WAKE){v.rest.cancel(p,ship);return;}
        if(v.rest.busy())return;
        if(op==SailOrder.REST_EVENT){
            if((south||span)&&trip.longReach()&&!v.rope.occupied())v.rest.ask(p,ship,trip);
            return;
        }
        if(op==SailOrder.RESCUE){
            if(!trip.sailing()&&(trip.owns(id)||trip.docked())&&nearWater(p,ship))v.rope.cast(p,ship);
            return;
        }
        if(op==SailOrder.HOLD){
            if(ship.aboard(p)&&trip.pause(id)){ship.presentLake(trip);v.wings.hold(l,trip);}
            return;
        }
        boolean convoy=op==SailOrder.DRILL;
        boolean down=op==SailOrder.DOWNRIVER;
        boolean cast=op==SailOrder.CAST||convoy||down;
        if(!cast&&op!=SailOrder.RESUME||(convoy||down)&&!p.isShiftKeyDown()||v.rope.occupied())return;
        if(down&&(!south||!(trip.atVineyard()||trip.atSpindle()||trip.atFerry())))return;
        if(!steady(p,ship)){say(p,"shore");return;}
        if(occupied(VoyageBook.get(l),p)){say(p,"busy");return;}
        if(cast&&!landing(l,trip)){say(p,"blocked");return;}
        boolean raid=convoy&&trip.atCape()&&CapeRaid.requested(p,ship);
        if(raid&&!CapeRaid.ready(p))return;
        boolean defend=convoy&&trip.atCape()&&CapeGuard.requested(p,ship);
        if(defend&&!CapeGuard.ready(p))return;
        boolean armed=convoy&&trip.atBay()&&CapeGuard.requested(p,ship);
        if(armed&&!RiverDuel.ready(p))return;
        boolean underway=!cast?trip.resume(id):down?trip.startDownstream(id):
                armed?trip.startDuel(id):raid?trip.startRaid(id):convoy&&trip.atCape()?trip.startCape(id,defend):trip.start(id,convoy);
        if(underway){
            trip.remember(id,p.getX(),p.getY(),p.getZ());
            v.blocked=0;
            ship.presentLake(trip);
            if(cast&&span)p.displayClientMessage(SailText.get(trip.upstream()?"span.leaveBay":"span.leaveWhite"),true);
            else if(armed)p.sendSystemMessage(RiverDuel.msg("cast"));
            else if(raid)p.sendSystemMessage(CapeRaid.msg("cast"));
            else if(defend)p.sendSystemMessage(CapeGuard.msg("cast"));
            else if(cast&&trip.offshore())say(p,"capeCast");
            else if(cast&&trip.delta())say(p,trip.capeward()?
                    (trip.upstream()?"toFerry":"toCape"):(trip.upstream()?"backSpindle":"toFerry"));
            else if(cast&&trip.spindle())say(p,trip.upstream()?"fromSpindle":"toSpindle");
            else if(cast&&south)say(p,convoy?"riverCast":trip.upstream()?"fromVine":"fromBay");
            else say(p,convoy?"departWings":"depart");
        }
    }

    // Boarding shares the existing client login protection. On the server
    // the shore remains untouched; never place the player on a missing boat.
    static UUID returning(ServerPlayer p){
        UUID passage=SPAN.resumeAtLogin(p);
        return passage!=null?passage:(SOUTH.district(p)?SOUTH:WHITE).resumeAtLogin(p);
    }
    private UUID resumeAtLogin(ServerPlayer p){
        if(!district(p)||!p.isAlive()||p.isSpectator()||p.isPassenger()||
                !p.getServer().isSingleplayerOwner(p.getGameProfile())||p.getServer().isPublished())return null;
        var l=p.serverLevel();
        var trip=existing(l);
        if(trip==null||trip.locked()||trip.rejoin(p.getUUID(),p.getX(),p.getY(),p.getZ())==null)return null;
        visit(l).waiting=new Waiting(p.getUUID(),p.position(),l.getGameTime());
        return trip.ship();
    }
    static void leaving(ServerPlayer p){
        PacketCall.leave(p);
        WHITE.departAtLogout(p);
        SOUTH.departAtLogout(p);
        SPAN.departAtLogout(p);
    }
    private void departAtLogout(ServerPlayer p){
        var l=p.serverLevel();
        away.remove(l);
        var v=visits.get(l);
        if(v==null)return;
        v.rest.release(l);
        v.waiting=null;v.rope.release();v.pier=false;
        var trip=trip(l);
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
        if(status!=CLEAR||waterTraffic(l,next.frame(),ship,p)){
            trip.pause(id);say(p,trip.convoy()?"haltWing":"blocked");return;
        }
        if(trip.tick()+1==trip.length()&&!landing(l,trip)){
            if(trip.missBerth(id))say(p,"noPier");
            else{trip.pause(id);say(p,"blocked");}
            return;
        }
        int cover=trip.guard(),armed=trip.duel(),raid=trip.raid();
        if(!trip.advance(id))return;
        if(armed>=0){
            if(!trip.docked())RiverDuel.advance(l,trip,p,v.wings.rival());
            else if(armed==2)RiverDuel.landed(p);
        }
        if(raid>=0){
            if(!trip.docked())CapeRaid.advance(l,trip,p,v.wings);
            else if(raid==DeckArrow.BOTH)CapeRaid.landed(p);
        }
        if(cover>=0){
            if(!trip.docked())CapeGuard.advance(l,trip,p);
            else if(cover==DeckArrow.BOTH)CapeGuard.landed(p);
        }
        if(trip.span()){
            if(trip.docked())p.displayClientMessage(SailText.get(trip.atSpanBay()?"span.atBay":"span.atWhite"),true);
            else for(int i=0;i<LakeSpanCourse.MARKS;i++){
                if(trip.tick()!=LakeSpanCourse.mark(trip.upstream(),i)-75)continue;
                String sight=switch(LakeSpanCourse.sight(trip.upstream(),i)){
                    case 0 -> "fort";case 1 -> "willow";default -> "reed";
                };
                p.displayClientMessage(SailText.get("span."+sight),true);
            }
        }else if(trip.docked())say(p,!trip.river()?"moored":trip.atCape()?"capeDock":trip.atFerry()?"ferryDock":
                trip.atSpindle()?"spindleDock":trip.atVineyard()?"grapeDock":"bayDock");
        else if(trip.offshore()){
            if(trip.tick()==CapeConvoy.FORM)say(p,"capeForm");
            if(trip.tick()==CapeConvoy.STOP)say(p,"capeSplit");
        }else if(trip.delta()){
            boolean up=trip.upstream();
            if(trip.tick()==trip.reach().mark(up,0)-140)say(p,trip.capeward()?(up?"seaIn":"seaOut"):"span");
        }
        else if(trip.spindle()){
            if(trip.tick()==SpindleCourse.bridge(trip.upstream(),0)-140||
                    trip.tick()==SpindleCourse.bridge(trip.upstream(),1)-140)say(p,"span");
        }
        else if(trip.river()&&trip.tick()==SouthCourse.bridge(trip.upstream())-140)say(p,"passBridge");
        else if(trip.river()&&trip.convoy()){
            if(trip.tick()==SouthConvoy.FORM)say(p,"riverFormed");
            if(trip.tick()==SouthConvoy.BREAK+SouthConvoy.RAMP)say(p,"riverSplit");
        }else if(trip.convoy()){
            if(trip.tick()==LakeConvoy.FORM)say(p,"formed");
            if(trip.tick()==LakeConvoy.BREAK)say(p,"separate");
        }
    }

    static void tick(ServerLevel l){
        if(l.dimension()!=Level.OVERWORLD)return;
        PacketCall.tick(l);
        WHITE.service(l);
        SOUTH.service(l);
        SPAN.service(l);
    }
    private void service(ServerLevel l){
        var v=visits.get(l);
        if(!RoadCamp.single(l)){
            // Opening to LAN suspends this private service without pulling
            // a physical deck out from under anyone in the same tick.
            if(v!=null){
                v.rest.release(l);
                var trip=trip(l);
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
        // Crossing the road west of the river must not assign the first
        // boat to the wrong bank. Existing mid-channel journeys still load.
        var trip=(south||span)&&v==null&&!quay(p,SEE)?existing(l):trip(l);
        if(trip==null||trip.locked()){
            if(v!=null)v.rest.release(l);
            return;
        }
        var here=trip.pose();
        double d=p.distanceToSqr(here.x(),67,here.z());
        if(south||span){
            if(d>FADE*FADE&&trip.docked()&&quay(p,8)&&
                    Math.abs(p.getY()-LakeCourse.PIER_Y)<2){
                if(!p.getUUID().equals(away.put(l,p.getUUID())))PacketCall.away(p,trip);
            }else away.remove(l);
        }
        if(v==null&&d>SEE*SEE&&trip.docked())return;
        if(v==null)v=visit(l);
        var id=p.getUUID();
        var actor=l.getEntity(trip.ship());
        guard(v,p,trip,actor);
        if(d>FADE*FADE){
            v.rest.release(l);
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
            v.rest.release(l);
            if(!p.isAlive()||p.isSpectator()||d>SEE*SEE||
                    trip.docked()&&!landing(l,trip)||!open(l,here)||
                    waterTraffic(l,here.frame(),null,p))return;
            var boat=new Windship(Voyages.SHIP.get(),l);
            boat.setUUID(trip.ship());
            boat.setCustomName(SailText.get(span?"span.name":south?"lake.packet":"lake.dock"));
            boat.presentLake(trip);
            if(!l.addFreshEntity(boat))return;
            actor=boat;
        }
        if(!(actor instanceof Windship ship)||!ship.lake())return;
        int x=span?(trip.atSpanBay()?LakeSpanLanding.BAY_X:LakeSpanLanding.WHITE_X):
                !south?LakeCourse.PIER_X:trip.atCape()?DeltaLanding.CAPE_X:trip.atFerry()?DeltaLanding.FERRY_X:
                trip.atSpindle()?SpindleLanding.X:trip.atVineyard()?SouthLanding.X:SouthCourse.BAY_X;
        int z=span?(trip.atSpanBay()?LakeSpanLanding.BAY_Z:LakeSpanLanding.WHITE_Z):
                !south?LakeCourse.PIER_Z:trip.atCape()?DeltaLanding.CAPE_Z:trip.atFerry()?DeltaLanding.FERRY_Z:
                trip.atSpindle()?SpindleLanding.Z:trip.atVineyard()?SouthLanding.Z:SouthCourse.BAY_Z;
        boolean byPier=trip.docked()&&p.distanceToSqr(x+.5,LakeCourse.PIER_Y,z+.5)<8*8&&
                !ship.aboard(p)&&p.onGround();
        if(byPier&&!v.pier&&span)p.displayClientMessage(SailText.get(trip.atSpanBay()?"span.nearBay":"span.nearWhite"),true);
        else if(byPier&&!v.pier)say(p,!south?"near":trip.atCape()?"nearCape":trip.atFerry()?"nearFerry":
                trip.atSpindle()?"nearSpindle":trip.atVineyard()?"nearVine":"nearBay");
        if(byPier&&!v.pier&&south&&trip.atBay())
            p.sendSystemMessage(RiverDuel.msg("hint",Component.keybind("journey.crownatlas.openChart")));
        if(south&&trip.atVineyard()&&p.tickCount%20==0&&(byPier||ship.aboard(p)))
            RiverDuel.retry(p);
        if(south&&trip.atCape()&&(byPier||ship.aboard(p))){
            if(byPier&&!v.pier)p.sendSystemMessage(CapeRaid.msg("hint",Component.keybind("journey.crownatlas.openChart")));
            if(p.tickCount%20==0)CapeRaid.retry(p);
        }
        v.pier=byPier;
        if(v.rope.occupied())v.rope.tick(l,ship);
        v.rest.tick(l,p,trip,ship);
        if(trip.sailing())sail(l,trip,v,ship,p);
        ship.presentLake(trip);
        v.wings.present(l,trip,p);
        if(v.rest.busy())return;
        if(ship.aboard(p)&&!p.getAbilities().flying&&!p.isInWaterOrBubble()){
            trip.remember(id,p.getX(),p.getY(),p.getZ());
        }else if(trip.hasFoot()&&v.waiting==null)trip.clear(id);
    }
}
