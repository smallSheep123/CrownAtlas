package cn.crownatlas;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;

/** Reuse vanilla's LOOK goal and its look controller. The street scheduler
 * keeps ownership of MOVE, doors and the work clock. No extra entity packets. */
final class VillageGlance extends LookAtPlayerGoal {
    private final Wayfarer person;
    private int scanAt,end,readyAt,neighbourAt;
    private boolean watching;

    VillageGlance(Wayfarer person){
        super(person,Player.class,7,1);
        this.person=person;
        setFlags(EnumSet.of(Flag.LOOK));
    }
    boolean watching(Player p){return watching&&p!=null&&p==lookAt;}
    boolean active(){return watching;}
    private boolean available(){
        if(person.busy()||person.isSleeping()||person.isPassenger()||person.isDeadOrDying()||
                person.role()==Wayfarer.Role.RAIDER||person.onWindship()||person.hurtTime>0)return false;
        String id=person.identity();
        if(id.isEmpty()||id.startsWith("deck/")||PackRoad.GUIDE.equals(id))return false;
        return switch(person.activity()){
            case IDLE,WALK,WORK,SHELTER,GUARD -> true;
            default -> false;
        };
    }
    private boolean visible(ServerLevel world,LivingEntity visitor,boolean following){
        if(!visitor.isAlive()||visitor.isSpectator()||visitor.isInvisible()||visitor.isRemoved()||
                visitor.level()!=world||visitor.isSleeping())return false;
        double dx=visitor.getX()-person.getX(),dz=visitor.getZ()-person.getZ();
        if(!StreetAttention.inView(dx,visitor.getEyeY()-person.getEyeY(),dz,person.getYRot(),
                following,visitor instanceof Player))return false;
        return RoadFooting.loaded(world,person.position(),visitor.position(),0)&&
                person.getSensing().hasLineOfSight(visitor);
    }
    @Override public boolean canUse(){
        int t=person.tickCount;
        if(t<scanAt||t<readyAt||!(person.level() instanceof ServerLevel world))return false;
        scanAt=t+5+Math.floorMod(person.getId(),5);
        if(!available())return false;
        double closest=31;
        LivingEntity found=null;
        boolean observed=false;
        for(var player:NearbyPlayers.around(world,person.getX(),person.getZ())){
            double d=person.distanceToSqr(player);
            if(d<24*24)observed=true;
            if(d<closest&&visible(world,player,false)){
                closest=d;
                found=player;
            }
        }
        // An exchange of glances on a quiet street is cheaper than having
        // every resident search the crowd on every tick. Never load an aisle.
        if(found==null&&observed&&t>=neighbourAt){
            neighbourAt=t+58+Math.floorMod(person.getId(),41);
            var box=person.getBoundingBox().inflate(3.4,1,3.4);
            for(var other:world.getEntitiesOfClass(Wayfarer.class,box)){
                if(other==person||other.busy()||other.role()==Wayfarer.Role.RAIDER||
                        other.identity().startsWith("deck/")||other.activity()==Wayfarer.Activity.REST)continue;
                double d=person.distanceToSqr(other);
                if(d<closest&&visible(world,other,false)){closest=d;found=other;}
            }
        }
        lookAt=found;
        return found!=null;
    }
    @Override public void start(){
        super.start();
        watching=true;
        int id=person.identity().hashCode();
        end=person.tickCount+StreetAttention.hold(id,person.tickCount,lookAt instanceof Player);
    }
    @Override public boolean requiresUpdateEveryTick(){return true;}
    @Override public boolean canContinueToUse(){
        return person.tickCount<end&&available()&&super.canContinueToUse()&&
                lookAt instanceof LivingEntity target&&person.level() instanceof ServerLevel world&&visible(world,target,true);
    }
    @Override public void stop(){
        boolean passing=lookAt instanceof Player;
        super.stop();
        watching=false;
        // A neighbour should not make the shopkeeper miss a real customer.
        readyAt=person.tickCount+(passing?StreetAttention.pause(person.identity().hashCode(),person.tickCount):4);
    }
}
