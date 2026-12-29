package cn.crownatlas;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Ephemeral, per-voyage guard exercise. The order handler alone decides
 * when to start it. It never touches the purse, manifest or old duel. */
final class Escort {
    private EscortCourse course;
    private EscortWater water;
    private EscortBoat boat;
    private Wayfarer rival;
    private UUID owner,shipId;
    private long run;
    boolean active(){return course!=null&&boat!=null&&!boat.isRemoved();}
    EscortBoat boat(){return boat;}
    Wayfarer rival(){return rival;}
    int side(){return active()?course.side:0;}
    EscortCourse.Phase phase(){return !active()?EscortCourse.Phase.IDLE:
            course.withdrawing()?EscortCourse.Phase.RETIRE:course.pose().phase();}
    void withdraw(){if(active())course.withdraw();}
    void dismiss(){
        if(rival!=null&&!rival.isRemoved())rival.discard();
        if(boat!=null&&!boat.isRemoved())boat.discard();
        rival=null;boat=null;water=null;course=null;shipId=owner=null;
    }
    private static boolean eligible(ServerPlayer p,Windship ship,ShipRecord v){
        return v!=null&&v.onDuty()&&v.job==ShipRecord.Job.WATCH&&v.owns(p)&&!v.training()&&
                !ship.isRemoved()&&ship.getUUID().equals(v.id)&&p.isAlive()&&!p.isSpectator()&&
                ship.aboard(p)&&EscortCourse.cruising(v.course);
    }
    boolean start(ServerPlayer p,Windship ship,ShipRecord v){
        if(active()||!eligible(p,ship,v))return false;
        dismiss();
        var level=p.serverLevel();
        var check=new EscortWater(level,ship);
        int preferred=ship.frame().u(p.getX(),p.getZ())<0?-1:1;
        var plan=EscortCourse.plan(v.course,preferred);
        if(plan==null)return false;
        // Only inspect a short loaded prefix. The rest is checked again as
        // the two vessels advance, never loaded ahead of the player.
        if(!ready(check,plan)){
            int other=-plan.side;
            plan=EscortCourse.plan(v.course,other);
            if(plan==null||plan.side!=other||!ready(check,plan))return false;
        }
        String key="deck/escort/"+v.id+"/"+v.run;
        if(level.getEntity(Wayfarer.stableId(level,key))!=null)return false;
        var hull=new EscortBoat(EscortBoat.TYPE.get(),level);
        hull.begin(plan.pose(),plan.side);
        if(!level.addFreshEntity(hull))return false;
        var actor=Wayfarer.create(level,Wayfarer.Role.RAIDER,key);
        actor.noPhysics=true;
        actor.setNoGravity(true);actor.setNoAi(true);actor.setInvulnerable(true);
        actor.moveTo(hull.stationX(),EscortCourse.DECK,hull.stationZ(),hull.getYRot(),0);
        if(!level.addFreshEntity(actor)||!actor.startRiding(hull,true)){
            actor.discard();hull.discard();return false;
        }
        course=plan;water=check;boat=hull;rival=actor;
        owner=p.getUUID();shipId=v.id;run=v.run;
        hull.actor(actor);face(ship,v.guard.cast);
        return true;
    }
    private static boolean ready(EscortWater water,EscortCourse plan){
        for(int n=0;n<=22;n++)if(!water.clear(plan.ahead(n),null))return false;
        return true;
    }
    void tick(ServerLevel level,Windship ship,ShipRecord v){
        if(course==null)return;
        if(!active()||ship.level()!=level||boat.level()!=level||v==null||!shipId.equals(v.id)||run!=v.run||
                rival==null||!rival.isAlive()||rival.getVehicle()!=boat||
                !(level.getEntity(owner) instanceof ServerPlayer p)||!eligible(p,ship,v)||!course.advance(v.course)){
            dismiss();return;
        }
        if(!water.clear(course.pose(),boat)){dismiss();return;}
        if(!course.withdrawing()&&!water.clear(course.ahead(18),boat))course.withdraw();
        boat.follow(course.pose());face(ship,v.guard.cast);
    }
    private void face(Windship ship,HookCast cast){
        rival.setDeltaMovement(Vec3.ZERO);
        double x=ship.getX(),z=ship.getZ();
        if(phase()==EscortCourse.Phase.BEAM&&cast.zone()>=0){
            var f=ship.frame();
            x=f.wx(side()*HookCast.U,HookCast.v(cast.zone()));
            z=f.wz(side()*HookCast.U,HookCast.v(cast.zone()));
        }
        float aim=(float)toDegrees(atan2(rival.getX()-x,z-rival.getZ()));
        float yaw=Mth.approachDegrees(rival.getYRot(),aim,14);
        rival.setYRot(yaw);rival.setYBodyRot(yaw);rival.setYHeadRot(yaw);
        float pitch=(float)-toDegrees(atan2(ship.getY()+HookCast.Y-rival.getEyeY(),
                Math.hypot(x-rival.getX(),z-rival.getZ())));
        rival.setXRot(Mth.approachDegrees(rival.getXRot(),pitch,5));
        // Leave the exchange animation to the exercise controller.
        if(phase()==EscortCourse.Phase.BEAM&&rival.activity()!=Wayfarer.Activity.WORK)return;
        rival.setActivity(switch(phase()){
            case CLOSE,BEAM->Wayfarer.Activity.GUARD;
            default->Wayfarer.Activity.WORK;
        });
    }
}
