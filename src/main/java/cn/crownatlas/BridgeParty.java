package cn.crownatlas;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** One transient projection of a consignment. The caller owns its clock,
 * casualties and delivery. Neither body, the rope nor the cargo is saved. */
final class BridgeParty {
    record Leg(UUID trip,boolean woods,boolean returning,double metres,
               boolean merchantAlive,boolean muleAlive,boolean grain) {
        Leg {
            Objects.requireNonNull(trip);
            if(!Double.isFinite(metres))throw new IllegalArgumentException("bridge party progress");
            metres=max(0,min(metres,EscortTrail.route(woods).length()));
        }
        String key(boolean mule){return "bridge/"+trip+(mule?"/mule":"/merchant");}
    }
    record Result(boolean local,double metres,boolean blocked){}
    static boolean is(String id){
        return id!=null&&id.length()==52&&id.startsWith("bridge/")&&id.endsWith("/merchant");
    }
    private final PackRoad.Passing passing=new PackRoad.Passing();
    private RoadApproach window=new RoadApproach();
    private UUID trip;
    private BridgePartyPath here;
    private Wayfarer merchant;
    private PackMule mule;
    private List<Mob> traffic=List.of();
    private int scan,shoulder;
    private boolean turning;
    Wayfarer merchant(){return merchant;}
    PackMule mule(){return mule;}
    void retire(){
        if(merchant!=null){merchant.endConversation();merchant.discard();merchant=null;}
        if(mule!=null){mule.discard();mule=null;}
        traffic=List.of();passing.clear();scan=shoulder=0;turning=false;
        here=null;trip=null;window=new RoadApproach();
    }
    private static boolean present(ServerLevel level,Mob body){
        return body==null||body.level()==level&&body.isAlive();
    }
    private static int tracking(ServerLevel level){
        var server=level.getServer();
        int radius=max(Travellers.ACTOR.get().clientTrackingRange(),Travellers.PACK.get().clientTrackingRange());
        return min(server.getScaledTrackingDistance(radius*16),server.getPlayerList().getViewDistance()*16);
    }
    private static boolean ticking(ServerLevel level,Mob body,EscortTrail.Point next){
        return body==null||level.isPositionEntityTicking(next==null?body.blockPosition():
                BlockPos.containing(next.x(),next.y(),next.z()));
    }
    private boolean inRange(ServerLevel level){
        Mob first=merchant!=null?merchant:mule;
        double limit=RoadApproach.ACTIVE*RoadApproach.ACTIVE;
        for(var p:NearbyPlayers.around(level,first.getX(),first.getZ()))
            if(!p.isSpectator()&&p.isAlive()&&
                    (merchant!=null&&merchant.distanceToSqr(p.getX(),merchant.getY(),p.getZ())<limit||
                     mule!=null&&mule.distanceToSqr(p.getX(),mule.getY(),p.getZ())<limit))return true;
        return false;
    }
    private static boolean seen(ServerLevel level,Mob body,double range){
        if(body==null)return false;
        for(var p:NearbyPlayers.around(level,body.getX(),body.getZ()))
            if(body.distanceToSqr(p.getX(),body.getY(),p.getZ())<=range*range)
                return StreetLifeGround.visible(level,body.position());
        return false;
    }
    // On short simulation distances the pair can reach the last ticking
    // column before the usual 100 m exit. Hand off only out of view and
    // never use this escape to bypass a real obstruction in a ticking cell.
    private Result edge(ServerLevel level,Leg leg){
        if(level.getGameTime()%5!=0)return stop(true);
        int range=tracking(level);
        if(seen(level,merchant,range)||seen(level,mule,range))return stop(true);
        retire();
        return new Result(false,leg.metres,false);
    }

    /** Call once per server level END. Request the same mileage to stop.
     * A blocked turn, conversation or unfinished step never earns metres. */
    Result tick(ServerLevel level,Leg leg){
        if(!leg.trip.equals(trip)){
            if(trip!=null)retire();
            trip=leg.trip;
        }
        if(!leg.merchantAlive&&merchant!=null){merchant.endConversation();merchant.discard();merchant=null;}
        if(!leg.muleAlive&&mule!=null){mule.discard();mule=null;}
        if(here!=null&&(merchant==null&&mule==null||!present(level,merchant)||!present(level,mule)||!inRange(level)))
            retire();
        if(here==null){
            long now=level.getGameTime();
            if(trip!=null&&(leg.merchantAlive||leg.muleAlive)&&!level.players().isEmpty()&&window.due(now,3))
                appear(level,leg,now);
            return new Result(here!=null,leg.metres,false);
        }
        if(mule!=null)mule.grain(leg.grain);
        var aligned=here.align(leg.woods,leg.returning);
        if(aligned==null)return stop(true);
        if(aligned!=here){
            turning=true;passing.clear();scan=shoulder=0;
            here=aligned;
        }
        if(merchant!=null&&merchant.busy()){turning=true;return stop(true);}
        if(!ticking(level,merchant,null)||!ticking(level,mule,null))return edge(level,leg);
        if(turning){
            boolean a=face(merchant,here.mark(false).yaw());
            boolean b=face(mule,here.mark(true).yaw());
            turning=!a||!b;
            scan=0;
            return stop(true);
        }
        if(leg.metres==here.metres())return stop(false);
        observe(level);
        var next=here.step(leg.metres,shoulder);
        if(next==here)return stop(true);
        var feet=advance(level,next);
        // When a pedestrian is exactly in front, first make room sideways.
        if(feet==null){
            if(!ticking(level,merchant,next.mark(false))||!ticking(level,mule,next.mark(true)))return edge(level,leg);
            next=here.sidestep(next);
            if(next==here||(feet=advance(level,next))==null)return stop(true);
        }
        boolean a=stride(merchant,feet.first,next.mark(false));
        boolean b=stride(mule,feet.last,next.mark(true));
        if(merchant!=null)merchant.setActivity(WALK);
        boolean blocked=!a||!b||here.metres()==next.metres();
        if(a&&b)here=next;
        return new Result(true,here.metres(),blocked);
    }
    private Result stop(boolean blocked){
        if(merchant!=null){
            merchant.setDeltaMovement(Vec3.ZERO);
            if(!merchant.busy())merchant.setActivity(IDLE);
        }
        if(mule!=null)mule.setDeltaMovement(Vec3.ZERO);
        return new Result(true,here.metres(),blocked);
    }

    private static double distance(EscortTrail.Point p,double x,double z){
        if(p==null)return Double.POSITIVE_INFINITY;
        double dx=p.x()-x,dz=p.z()-z;
        return dx*dx+dz*dz;
    }
    private static void place(Mob actor,Vec3 at,float yaw){
        actor.moveTo(at.x,at.y,at.z,yaw,0);
        actor.setYBodyRot(yaw);actor.setYHeadRot(yaw);
    }
    private void appear(ServerLevel level,Leg leg,long now){
        var start=new BridgePartyPath(leg.woods,leg.returning,leg.metres,0);
        var first=leg.merchantAlive?start.mark(false):null;
        var last=leg.muleAlive?start.mark(true):null;
        var anchor=first!=null?first:last;
        double near=Double.POSITIVE_INFINITY,spectator=near;
        for(var p:NearbyPlayers.around(level,anchor.x(),anchor.z())){
            double d=min(distance(first,p.getX(),p.getZ()),distance(last,p.getX(),p.getZ()));
            if(p.isSpectator()||!p.isAlive())spectator=min(spectator,d);else near=min(near,d);
        }
        var entry=window.entry(now,near,spectator,tracking(level));
        if(entry==RoadApproach.Entry.WAIT||near<1.5*1.5)return;
        var a=first==null?null:ground(level,first,null,false);
        var b=last==null?null:ground(level,last,null,true);
        if(first!=null&&a==null||last!=null&&b==null)return;
        if(entry==RoadApproach.Entry.NORMAL_VIEW&&
                (a!=null&&StreetLifeGround.visible(level,a)||b!=null&&StreetLifeGround.visible(level,b)))return;
        Wayfarer driver=null;
        PackMule beast=null;
        if(a!=null){
            String key=leg.key(false);
            if(level.getEntity(Wayfarer.stableId(level,key))!=null)return;
            driver=Wayfarer.create(level,Wayfarer.Role.PORTER,key);
            driver.setNoAi(true);driver.setInvulnerable(true);driver.setMaxUpStep(.6f);
            place(driver,a,first.yaw());
            if(!clear(level,driver))return;
        }
        if(b!=null){
            var id=Wayfarer.stableId(level,leg.key(true));
            if(level.getEntity(id)!=null)return;
            beast=new PackMule(Travellers.PACK.get(),level);
            beast.setUUID(id);beast.grain(leg.grain);
            beast.setCustomName(Component.translatable("journey.crownatlas.mule.name"));
            if(driver!=null)beast.handler(driver);
            place(beast,b,last.yaw());
            if(!clear(level,beast))return;
        }
        if(driver!=null&&!level.addFreshEntity(driver))return;
        if(beast!=null&&!level.addFreshEntity(beast)){
            if(driver!=null)driver.discard();
            return;
        }
        merchant=driver;mule=beast;here=start;
    }
    private static boolean clear(ServerLevel level,Mob actor){
        return level.noCollision(actor)&&level.getEntitiesOfClass(Mob.class,
                actor.getBoundingBox().inflate(.12),Mob::isAlive).isEmpty();
    }

    private void observe(ServerLevel level){
        if(--scan>0)return;
        scan=5;
        Mob front=here.returning()&&mule!=null||merchant==null?mule:merchant;
        var bounds=merchant!=null&&mule!=null?
                merchant.getBoundingBox().minmax(mule.getBoundingBox()):front.getBoundingBox();
        traffic=level.getEntitiesOfClass(Mob.class,bounds.inflate(8,2,8),e->e!=merchant&&e!=mule&&e.isAlive());
        var head=here.mark(front==mule);
        double angle=toRadians(head.yaw());
        var direction=new PackRoad.Mark(head.x(),head.z(),-sin(angle),cos(angle));
        passing.begin(here.sign()*here.side());
        for(var p:NearbyPlayers.around(level,head.x(),head.z()))
            if(p.isAlive()&&!p.isSpectator()&&abs(p.getY()-front.getY())<=2.5)
                passing.watch(direction,p.getX()-head.x(),p.getZ()-head.z());
        for(var mob:traffic)if(abs(mob.getY()-front.getY())<=2.5)
            passing.watch(direction,mob.getX()-head.x(),mob.getZ()-head.z());
        shoulder=passing.finish();
    }
    private static Vec3 ground(ServerLevel level,EscortTrail.Point mark,Mob actor,boolean laden){
        double x=mark.x(),z=mark.z(),y=actor==null?mark.y():actor.getY();
        if(actor!=null){
            // An outside push cannot become a long corrective move.
            double dx=x-actor.getX(),dz=z-actor.getZ(),length=hypot(dx,dz);
            if(length>.16){x=actor.getX()+.16*dx/length;z=actor.getZ()+.16*dz/length;}
        }
        Vec3 at=new Vec3(x,y,z);
        BlockPos pos=BlockPos.containing(at);
        if(!level.isPositionEntityTicking(pos)||!level.getWorldBorder().isWithinBounds(pos)||
                !RoadFooting.loaded(level,at,at,2))return null;
        Vec3 feet=laden?StreetLifeGround.laden(level,x,y,z):StreetLifeGround.footing(level,x,y,z);
        return feet==null||actor!=null&&abs(feet.y-y)>.601?null:feet;
    }
    private static AABB box(Mob mob,Vec3 target){
        return mob.getBoundingBox().move(target.subtract(mob.position())).inflate(.04,.01,.04);
    }
    private record Feet(Vec3 first,Vec3 last){}
    private Feet advance(ServerLevel level,BridgePartyPath next){
        Vec3 a=merchant==null?null:ground(level,next.mark(false),merchant,false);
        Vec3 b=mule==null?null:ground(level,next.mark(true),mule,true);
        if(merchant!=null&&a==null||mule!=null&&b==null)return null;
        AABB first=a==null?null:box(merchant,a),last=b==null?null:box(mule,b);
        if(first!=null&&last!=null&&first.intersects(last))return null;
        Vec3 centre=a!=null?a:b;
        for(var p:NearbyPlayers.around(level,centre.x,centre.z))if(!p.isSpectator()&&p.isAlive()&&
                (first!=null&&first.intersects(p.getBoundingBox())||last!=null&&last.intersects(p.getBoundingBox())))return null;
        for(var mob:traffic)if(mob.isAlive()&&
                (first!=null&&first.intersects(mob.getBoundingBox())||last!=null&&last.intersects(mob.getBoundingBox())))return null;
        return new Feet(a,b);
    }
    private static boolean face(Mob body,float target){
        if(body==null)return true;
        float yaw=Mth.approachDegrees(body.getYRot(),target,9);
        body.setYRot(yaw);body.setYBodyRot(yaw);body.setYHeadRot(yaw);
        body.setXRot(Mth.approachDegrees(body.getXRot(),0,8));
        return abs(Mth.wrapDegrees(yaw-target))<.1&&abs(body.getXRot())<.1;
    }
    private static boolean stride(Mob body,Vec3 target,EscortTrail.Point mark){
        if(body==null)return true;
        body.setDeltaMovement(Vec3.ZERO);
        body.move(MoverType.SELF,new Vec3(target.x-body.getX(),-.035,target.z-body.getZ()));
        if(body.getY()>target.y+.001)
            body.move(MoverType.SELF,new Vec3(0,max(-.601,target.y-body.getY()-.01),0));
        face(body,mark.yaw());
        return distance(mark,body.getX(),body.getZ())<.012*.012;
    }
}
