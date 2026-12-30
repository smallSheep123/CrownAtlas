package cn.crownatlas;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** The passenger cannot replace a post or hide an extra officer. All
 * unrecognised identities stay in the original exact-count checks. */
final class GuestProbe {
    private static final java.lang.reflect.Field POSTS=reference(DeckHands.class,"actors");
    private static final java.lang.reflect.Field PASSENGER=reference(ShipGuest.class,"actor");
    private static java.lang.reflect.Field reference(Class<?> owner,String name){
        try{
            var f=owner.getDeclaredField(name);f.setAccessible(true);return f;
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    private static void include(java.util.List<Wayfarer> near,Wayfarer actor,ServerLevel level){
        if(actor==null)return;
        check(actor.isAlive()&&!actor.isRemoved()&&actor.level()==level&&actor.isAddedToWorld(),
                "inactive guest or crew "+actor.identity());
        // Identity comparison, not Entity.equals: two objects sharing an
        // entity id would be a duplicate, not an excuse to count only one.
        for(var seen:near)if(actor==seen)return;
        near.add(actor);
    }
    private int handoffs;
    private void includeBodies(java.util.List<Wayfarer> near,ServerLevel level,ShipRecord trip,Windship ship){
        // During a section hand-off an actor can be live and standing on
        // deck while absent from the area's spatial index for this tick.
        int found=near.size();
        try{
            var actors=(Wayfarer[])POSTS.get(trip.crew);
            for(int i=0;i<4;i++){
                var w=actors[i];
                check(w!=null&&w.identity().equals("deck/"+trip.id+"/"+i)&&ship.aboard(w),
                        "missing crew post "+i+" at "+trip.course.progress());
                include(near,w,level);
            }
            include(near,(Wayfarer)PASSENGER.get(trip.crew.guest),level);
        }catch(IllegalAccessException e){throw new IllegalStateException(e);}
        if(found!=near.size()&&++handoffs<=4)log("GUEST_HANDOFF indexed="+found+
                " observed="+near.size()+" along="+trip.course.progress());
    }
    static boolean guest(Wayfarer w){
        if(!ShipGuest.is(w.identity()))return false;
        check(w.role()==Wayfarer.Role.TRAVELLER&&w.getMainHandItem().isEmpty()&&w.getOffhandItem().isEmpty(),
                "invalid passenger or held item");
        if(w.level() instanceof ServerLevel s)
            check(w.getUUID().equals(Wayfarer.stableId(s,GuestRoute.forActor(w.identity()).id)),"unexpected passenger identity");
        return true;
    }

    private UUID person;
    private Wayfarer companion;
    Wayfarer ashore(){return companion;}
    private final boolean home;
    private final GuestRoute route;
    private boolean prepared;
    GuestProbe(){this(false);}
    GuestProbe(boolean home){this(home,GuestRoute.CHANDLER);}
    GuestProbe(boolean home,GuestRoute route){this.home=home;this.route=route;}
    private double lastU,lastV,lastY,walked,nearest=100;
    private int ticks,seenAtSea,restored,waiting;
    private boolean fromGate,walking,resting,reload,lastReload;
    private volatile boolean toGate,ashore;
    boolean atExit(){return toGate;}
    boolean landed(){return ashore;}
    private int hash;
    void sample(ServerPlayer player,Windship ship,ShipRecord v,boolean joined){
        var level=player.serverLevel();
        var book=VoyageBook.get(level);
        var visitor=book.guest(route.home);
        if(home&&!prepared){
            // Only the disposable guest_home scene. Give the town a previous
            // visit, never a seat, signed berth, wage, passenger or ship state.
            check(!joined&&v.free()&&v.port()==route.market&&visitor!=null&&!visitor.occupied()
                    &&visitor.arrivedDay()<0,"unexpected prior guest history");
            var prior=new net.minecraft.nbt.CompoundTag();
            prior.putInt("city",route.market);prior.putLong("date",0);prior.putLong("landed",0);
            visitor=GuestPresence.read(prior,route);
            if(route==GuestRoute.CHANDLER)book.visitor=visitor;
            else book.sailmaker=visitor;
            if(level.getDayTime()<24000)level.setDayTime(level.getDayTime()+24000);
            book.setDirty();prepared=true;
            log("GUEST_RETURN_FIXTURE priorVisitOnly=true city="+route.market+" date=0 now="+level.getDayTime());
        }
        var near=new java.util.ArrayList<>(level.getEntitiesOfClass(Wayfarer.class,ship.getBoundingBox().inflate(18)));
        includeBodies(near,level,v,ship);
        Wayfarer w=null;int staff=0;
        for(var a:near){
            if(guest(a)){
                check(w==null&&!v.crew.owns(a),"passenger duplicate or assigned to crew");w=a;
            }else if(ship.aboard(a)){
                check(v.crew.owns(a),"unrecognised person aboard "+a.identity());
                staff++;
            }
        }
        if(home&&person==null&&v.free()){
            check(w==null,"boarded before selecting destination "+route.home);return;
        }
        if(w==null){
            check(person==null||joined&&!reload,"passenger disappeared");
            check(++waiting<55,"passenger never spawned");return;
        }
        check(staff==4&&w.isAlive()&&!w.isPassenger()&&!w.isPushable(),
                "guest count crew="+staff+" live="+w.isAlive()+" vehicle="+w.isPassenger()+" push="+w.isPushable());
        if(person==null)person=w.getUUID();
        check(person.equals(w.getUUID()),"changed guest");
        var f=ship.frame();
        if(!home&&visitor.visit!=null){
            check(toGate&&f.u(w.getX(),w.getZ())>=5.5&&route.bank.equals(w.identity())&&
                    w==companion&&visitor.city()==route.market&&
                    !visitor.sailing()&&!ship.aboard(w),"invalid local handover");
        }else check((home?route.back:route.id).equals(w.identity()),"wrong guest direction");
        double u=(home?-1:1)*f.u(w.getX(),w.getZ()),z=f.v(w.getX(),w.getZ()),y=w.getY();
        if(ticks>0&&joined==lastReload){
            double delta=hypot(u-lastU,z-lastV);
            check(delta<=GuestWalk.STEP+.001&&abs(y-lastY)<=.501,"guest jumped or slid "+delta);
            walked+=delta;
            if(delta>.01&&w.activity()==Wayfarer.Activity.WALK)walking=true;
        }
        lastU=u;lastV=z;lastY=y;lastReload=joined;ticks++;
        if(joined&&!reload){log("GUEST_RESTORED u="+u+" v="+z+" uuid="+person);reload=true;}
        if(joined&&v.onDuty())restored++;
        if(v.onDuty()){
            check(ship.aboard(w)&&y==67,"guest left moving ship");
            if(abs(u)<=3)check(SparFloor.walkable(u,z,6),"guest intersects fitting "+u+","+z);
            seenAtSea++;
            if(w.activity()==Wayfarer.Activity.IDLE)resting=true;
        }
        for(var other:near)if(v.crew.owns(other)){
            nearest=min(nearest,w.distanceTo(other));
            check(nearest>=.9,"guest walks into crew "+nearest);
        }
        check(w.distanceTo(player)>.72,"guest walks into player "+u+","+z);
        if(abs(abs(u)-5)<.5){
            check(ship.mooring()&&!level.getBlockCollisions(w,w.getBoundingBox().deflate(.02)).iterator().hasNext(),
                    "closed or obstructed gangway");
            if(u<0)fromGate=true;else{toGate=true;companion=w;}
        }
        if(!ashore&&joined&&u>12&&abs(y-66)<.01&&!ship.aboard(w)){
            check(visitor.city()==(home?route.home:route.market)&&visitor.arrivedDay()>=0&&!visitor.sailing(),
                    "destination not recorded");
            companion=w;ashore=true;log("GUEST_ASHORE u="+u+" v="+z+" y="+y);
        }
        int step=ashore?5:toGate?4:joined?3:v.onDuty()?2:fromGate?1:0;
        if(step!=hash){
            hash=step;log("GUEST_TRACE phase="+step+" u="+u+" v="+z+" y="+y+" along="+v.course.progress());
        }
    }
    void verify(boolean landing){
        log("GUEST_END preGate="+fromGate+" sea="+seenAtSea+" rejoin="+restored+" postGate="+toGate+
                " pier="+ashore+" metres="+walked+" nearestCrew="+nearest+" ticks="+ticks);
        check(fromGate&&walking&&resting&&seenAtSea>60&&walked>8&&nearest>=.90,"incomplete trip");
        if(landing)check(reload&&restored>50&&toGate&&ashore&&walked>17,"incomplete onward trip");
    }
}
