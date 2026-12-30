package cn.crownatlas;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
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
    record Result(boolean local,double metres,boolean blocked){
        // Acknowledges only this exact requested point, never a rounded
        // inverse projection or a remote clock tick. Keep the integer
        // request number in the caller and commit it once on success.
        boolean reached(Leg request){return local&&!blocked&&metres==request.metres;}
    }
    static boolean is(String id){
        return id!=null&&id.length()==52&&id.startsWith("bridge/")&&id.endsWith("/merchant");
    }
    private final PackRoad.Passing passing=new PackRoad.Passing();
    private BridgePartyPath.Approach window=new BridgePartyPath.Approach();
    private UUID trip;
    private BridgePartyPath here;
    private Wayfarer merchant;
    private PackMule mule;
    private int scan,shoulder;
    private boolean turning;
    Wayfarer merchant(){return merchant;}
    PackMule mule(){return mule;}
    boolean visible(ServerLevel level){
        int range=tracking(level);
        return merchant!=null&&(merchant.busy()||seen(level,merchant.position(),range))||
                mule!=null&&seen(level,mule.position(),range);
    }
    // A completed load has no remaining paid mileage. A visible empty
    // return retraces the last physical route, including its forest fork.
    static Leg depotLeg(UUID previous,BridgePartyPath at,boolean leave){
        boolean back=leave||at.returning();
        return new Leg(previous,at.woods(),back,back?0:at.metres(),true,true,false);
    }
    static boolean atDepot(BridgePartyPath at){return !at.assembling()&&at.metres()==0;}

    /** True while the pair from the previous load is still walking home.
     * The next dispatch can be recorded, but cannot earn its first step yet. */
    boolean unloading(ServerLevel level,UUID next,boolean leave){
        if(here==null||trip.equals(next))return false;
        if(next!=null&&atDepot(here)){
            // Keep both live entities, UUIDs, rope and feet. Only the freight
            // receipt changes. Normal align() handles the turn and new route.
            trip=next;
            return false;
        }
        if(leave&&level.getGameTime()%20==0&&!visible(level)){
            retire();
            return false;
        }
        tick(level,depotLeg(trip,here,leave));
        return here!=null;
    }
    void retire(){
        if(merchant!=null){merchant.endConversation();merchant.discard();merchant=null;}
        if(mule!=null){mule.discard();mule=null;}
        passing.clear();scan=shoulder=0;turning=false;
        here=null;trip=null;window=new BridgePartyPath.Approach();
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
    // Forge tracks the horizontal circle including its boundary. Test the
    // lower leg, saddlebags and head: a low canopy can hide only one ray.
    static boolean behind(Vec3 eye,Vec3 look,Vec3 middle){
        return eye.distanceToSqr(middle)>=9&&look.dot(middle.subtract(eye))< -1.25;
    }
    private static boolean seen(ServerLevel level,Vec3 feet,double range){
        if(feet==null)return false;
        for(var p:NearbyPlayers.around(level,feet.x,feet.z)){
            if(p.distanceToSqr(feet.x,p.getY(),feet.z)>range*range)continue;
            var eye=p.getEyePosition();
            var middle=feet.add(0,.92,0);
            if(eye.distanceToSqr(middle)<9)return true;
            if(behind(eye,p.getLookAngle(),middle))continue;
            if(!RoadFooting.loaded(level,eye,feet,1))return true;
            for(int i=0;i<3;i++)
                if(level.clip(new ClipContext(eye,middle.add(0,(i-1)*.78,0),
                        ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS)return true;
        }
        return false;
    }
    // On short simulation distances the pair can reach the last ticking
    // column before the usual 100 m exit. Hand off only out of view and
    // never use this escape to bypass a real obstruction in a ticking cell.
    private Result edge(ServerLevel level,Leg leg){
        if(level.getGameTime()%5!=0)return stop(true);
        int range=tracking(level);
        if(merchant!=null&&seen(level,merchant.position(),range)||
                mule!=null&&seen(level,mule.position(),range))return stop(true);
        retire();
        return new Result(false,leg.metres,false);
    }

    /** Call once per server level END. Request the same mileage to stop.
     * A blocked turn, conversation or unfinished step never earns metres. */
    Result tick(ServerLevel level,Leg leg){return tick(level,leg,leg);}

    // Supply the last acknowledged position independently of this tick's
    // destination. Entering the active radius never spawns a step ahead.
    Result tick(ServerLevel level,Leg current,Leg leg){
        if(!current.trip.equals(leg.trip))throw new IllegalArgumentException("bridge trip changed during step");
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
            if(trip!=null&&(current.merchantAlive||current.muleAlive)&&!level.players().isEmpty()&&window.due(now))
                appear(level,current,now);
            if(here==null)return new Result(false,leg.metres,false);
            return stop(here.assembling()||here.woods()!=leg.woods||here.returning()!=leg.returning||here.metres()!=leg.metres);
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
        boolean holding=!here.assembling()&&leg.metres==here.metres();
        if(holding&&arrived(merchant,here.mark(false))&&arrived(mule,here.mark(true)))return stop(false);
        observe(level);
        var next=holding?here:here.step(leg.metres,shoulder);
        if(!holding&&next==here)return stop(true);
        var feet=advance(level,next);
        // When a pedestrian is exactly in front, first make room sideways.
        if(feet==null){
            if(!ticking(level,merchant,next.mark(false))||!ticking(level,mule,next.mark(true)))return edge(level,leg);
            next=here.sidestep(next);
            if(next==here||(feet=advance(level,next))==null)return stop(true);
        }
        boolean a=stride(merchant,feet.first,next.mark(false));
        boolean b=stride(mule,feet.last,next.mark(true));
        if(!a||!b)return stop(true);
        if(holding)return stop(false);
        if(merchant!=null)merchant.setActivity(WALK);
        boolean blocked=here.metres()==next.metres();
        here=next;
        return new Result(true,here.metres(),blocked);
    }
    private Result stop(boolean blocked){
        if(merchant!=null){
            merchant.setDeltaMovement(Vec3.ZERO);
            if(!merchant.busy())merchant.setActivity(blocked?IDLE:WORK);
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
        appear(level,leg,now,start);
        // From the default north-facing spawn both loading spots are in
        // plain sight. Try the road behind the observer, subject to the
        // exact same visibility, collision and ticking checks. This is
        // only an option for a new departure, never a live trip reload.
        if(here!=null||leg.metres!=0||leg.returning)return;
        var post=EscortTrail.START;
        for(var p:NearbyPlayers.around(level,post.x(),post.z()))
            if(p.isAlive()&&!p.isSpectator()&&distance(post,p.getX(),p.getZ())<=36*36){
                appear(level,leg,now,BridgePartyPath.south(leg.woods));
                return;
            }
    }
    private void appear(ServerLevel level,Leg leg,long now,BridgePartyPath start){
        var first=leg.merchantAlive?start.mark(false):null;
        var last=leg.muleAlive?start.mark(true):null;
        var anchor=first!=null?first:last;
        double near=Double.POSITIVE_INFINITY,spectator=near;
        for(var p:NearbyPlayers.around(level,anchor.x(),anchor.z())){
            double d=min(distance(first,p.getX(),p.getZ()),distance(last,p.getX(),p.getZ()));
            if(p.isSpectator()||!p.isAlive())spectator=min(spectator,d);else near=min(near,d);
        }
        int range=tracking(level);
        var entry=window.entry(now,near,spectator,range);
        if(entry==RoadApproach.Entry.WAIT)return;
        var a=first==null?null:ground(level,first,null,false);
        var b=last==null?null:ground(level,last,null,true);
        if(first!=null&&a==null||last!=null&&b==null)return;
        if(entry==RoadApproach.Entry.NORMAL_VIEW&&(seen(level,a,range)||seen(level,b,range)))return;
        Wayfarer driver=null;
        PackMule beast=null;
        if(a!=null){
            String key=leg.key(false);
            if(level.getEntity(Wayfarer.stableId(level,key))!=null)return;
            driver=Wayfarer.create(level,Wayfarer.Role.HAND,key);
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
            if(driver!=null){beast.handler(driver);driver.bridgeLead(beast);}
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
        return level.noCollision(actor)&&level.getEntitiesOfClass(LivingEntity.class,
                actor.getBoundingBox().inflate(.12),e->e.isAlive()&&!e.isSpectator()).isEmpty();
    }

    private void observe(ServerLevel level){
        if(--scan>0)return;
        scan=5;
        Mob front=here.returning()&&mule!=null||merchant==null?mule:merchant;
        var bounds=merchant!=null&&mule!=null?
                merchant.getBoundingBox().minmax(mule.getBoundingBox()):front.getBoundingBox();
        var traffic=level.getEntitiesOfClass(Mob.class,bounds.inflate(8,2,8),e->e!=merchant&&e!=mule&&e.isAlive());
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
    static AABB sweep(AABB current,Vec3 delta){
        return current.minmax(current.move(delta)).inflate(.04,.01,.04);
    }
    private record Feet(Vec3 first,Vec3 last){}
    private Feet advance(ServerLevel level,BridgePartyPath next){
        Vec3 a=merchant==null?null:ground(level,next.mark(false),merchant,false);
        Vec3 b=mule==null?null:ground(level,next.mark(true),mule,true);
        if(merchant!=null&&a==null||mule!=null&&b==null)return null;
        AABB first=a==null?null:sweep(merchant.getBoundingBox(),a.subtract(merchant.position()));
        AABB last=b==null?null:sweep(mule.getBoundingBox(),b.subtract(mule.position()));
        if(first!=null&&last!=null&&first.intersects(last))return null;
        // The five-tick shoulder scan is tactical only. A rider or newly
        // loaded pedestrian may have entered the next footfall since then.
        var sweep=first==null?last:last==null?first:first.minmax(last);
        if(!level.getEntitiesOfClass(LivingEntity.class,sweep,e->e!=merchant&&e!=mule&&e.isAlive()&&!e.isSpectator()&&
                (first!=null&&first.intersects(e.getBoundingBox())||last!=null&&last.intersects(e.getBoundingBox()))).isEmpty())return null;
        return new Feet(a,b);
    }
    private static boolean face(Mob body,float target){
        if(body==null)return true;
        float yaw=Mth.approachDegrees(body.getYRot(),target,9);
        body.setYRot(yaw);body.setYBodyRot(yaw);
        if(body instanceof Wayfarer)return abs(Mth.wrapDegrees(yaw-target))<.1;
        body.setYHeadRot(yaw);
        body.setXRot(Mth.approachDegrees(body.getXRot(),0,8));
        return abs(Mth.wrapDegrees(yaw-target))<.1&&abs(body.getXRot())<.1;
    }
    private static boolean arrived(Mob body,EscortTrail.Point mark){
        return body==null||BridgePartyPath.onMark(mark,body.getX(),body.getZ());
    }
    private static boolean stride(Mob body,Vec3 target,EscortTrail.Point mark){
        if(body==null)return true;
        body.setDeltaMovement(Vec3.ZERO);
        body.move(MoverType.SELF,new Vec3(target.x-body.getX(),-.035,target.z-body.getZ()));
        if(body.getY()>target.y+.001)
            body.move(MoverType.SELF,new Vec3(0,max(-.601,target.y-body.getY()-.01),0));
        face(body,mark.yaw());
        return arrived(body,mark);
    }
}
