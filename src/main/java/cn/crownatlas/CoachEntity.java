package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import static java.lang.Math.*;

/** One server-driven seat. The driver and horse are parts of the same model.
 * The passenger cannot steer, advance the timetable or select another route. */
final class CoachEntity extends Entity {
    private static final EntityDataAccessor<Integer> FROM=SynchedEntityData.defineId(CoachEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TO=SynchedEntityData.defineId(CoachEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> LENGTH=SynchedEntityData.defineId(CoachEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DISTANCE=SynchedEntityData.defineId(CoachEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> LIFT=SynchedEntityData.defineId(CoachEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> YAW=SynchedEntityData.defineId(CoachEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> WAIT=SynchedEntityData.defineId(CoachEntity.class,EntityDataSerializers.BOOLEAN);
    private CoachMotion.Line line;
    private UUID customer;
    private BiConsumer<ServerPlayer,CoachTravel.End> listener;
    private double metres,speed;
    private int stalled,arrived;
    private boolean ended;
    private Vec3 target;
    private float oldDistance,distance,oldLift,lift,oldRoll,roll;

    CoachEntity(EntityType<? extends CoachEntity> type,Level level){
        super(type,level);
        setNoGravity(true);
        blocksBuilding=true;
    }
    @Override protected void defineSynchedData(){
        entityData.define(FROM,-1);
        entityData.define(TO,-1);
        entityData.define(LENGTH,0f);
        entityData.define(DISTANCE,0f);
        entityData.define(YAW,0f);
        entityData.define(LIFT,0f);
        entityData.define(WAIT,false);
    }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override protected void readAdditionalSaveData(CompoundTag data){}
    @Override protected void addAdditionalSaveData(CompoundTag data){}
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean isAttackable(){return false;}
    @Override public boolean isPickable(){return false;}
    @Override public boolean isPushable(){return false;}
    @Override public AABB getBoundingBoxForCulling(){return getBoundingBox().inflate(4.5,.75,4.5);}
    @Override public double getPassengersRidingOffset(){return 1.30;}
    @Override protected boolean canAddPassenger(Entity e){return e.getUUID().equals(customer)&&!isVehicle()&&!ended;}

    int from(){return entityData.get(FROM);}
    int to(){return entityData.get(TO);}
    int remaining(){return max(0,round(entityData.get(LENGTH)-travelled()));}
    boolean waiting(){return entityData.get(WAIT);}
    float travelled(){return entityData.get(DISTANCE);}
    float travelled(float partial){return Mth.lerp(partial,oldDistance,distance);}
    float rolling(float partial){return Mth.lerp(partial,oldRoll,roll);}
    float heading(float partial){return Mth.rotLerp(partial,yRotO,getYRot());}
    float horseLift(float partial){return Mth.lerp(partial,oldLift,lift);}

    boolean prepare(ServerPlayer rider,int from,int to,CoachMotion.Stop start){
        var level=rider.serverLevel();
        line=CoachMotion.route(from,to);
        if(line==null)return false;
        var pose=line.at(from,0);
        if(!CoachRoadbed.loaded(level,pose,start.y()))return false;
        var floor=CoachRoadbed.departure(level,pose,start.y(),rider);
        if(floor==null)return false;
        var feet=floor.centre();
        if(!CoachRoadbed.canBoard(level,rider.position(),feet))return false;
        moveTo(feet.x,feet.y,feet.z,pose.yaw(),0);
        setOnGround(true);
        if(!rider.hasLineOfSight(this))return false;
        customer=rider.getUUID();
        entityData.set(FROM,from);
        entityData.set(TO,to);
        entityData.set(LENGTH,(float)line.length());
        entityData.set(LIFT,floor.horseLift());
        entityData.set(YAW,pose.yaw());
        return true;
    }
    void booked(BiConsumer<ServerPlayer,CoachTravel.End> callback){
        listener=callback;
    }
    private ServerPlayer rider(ServerLevel level){
        if(customer==null)return null;
        if(getFirstPassenger() instanceof ServerPlayer p&&customer.equals(p.getUUID()))return p;
        return level.getEntity(customer) instanceof ServerPlayer p?p:null;
    }
    boolean end(CoachTravel.End reason){
        if(ended||!(level() instanceof ServerLevel level))return false;
        ended=true;
        var rider=rider(level);
        if(rider!=null&&rider.getVehicle()==this){
            rider.stopRiding();
            if(rider.getVehicle()==this){ended=false;return false;}
        }
        var callback=listener;
        listener=null;
        discard();
        if(callback!=null&&rider!=null)callback.accept(rider,reason);
        return true;
    }
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity passenger){
        return level() instanceof ServerLevel level?CoachRoadbed.landing(level,position()):position();
    }
    @Override public void tick(){
        super.tick();
        if(isRemoved())return;
        setDeltaMovement(Vec3.ZERO);
        if(level() instanceof ServerLevel level)drive(level);
        else interpolate();
    }
    private void drive(ServerLevel level){
        var rider=rider(level);
        if(line==null||rider==null||rider.level()!=level||!rider.isAlive()||rider.isSpectator()||rider.hasDisconnected()){
            end(CoachTravel.End.INTERRUPTED);return;
        }
        if(rider.getVehicle()!=this){end(CoachTravel.End.LEFT);return;}
        if(metres>=line.length()){
            if(++arrived>=6)end(CoachTravel.End.ARRIVED);
            return;
        }
        if(stalled>0&&++stalled%5!=0)return;
        double nextSpeed=CoachMotion.stride(speed,line.length()-metres);
        double next=min(line.length(),metres+nextSpeed);
        var pose=line.at(from(),next);
        if(!CoachRoadbed.loaded(level,pose,getY())){
            pause(600);return;
        }
        var floor=CoachRoadbed.check(level,pose,getY(),getY()+entityData.get(LIFT),rider);
        if(floor==null){pause(200);return;}
        var delta=floor.centre().subtract(position());
        if(delta.horizontalDistance()>CoachMotion.STRIDE+.001){
            end(CoachTravel.End.BLOCKED);return;
        }
        // Vanilla resolves vertical motion first. Descending needs the
        // horizontal leg first so the rear wheel clears the previous step.
        var turn=CoachTurn.plan(getBoundingBox(),delta,box->level.noCollision(this,box));
        if(turn==CoachTurn.Order.BLOCKED){pause(200);return;}
        if(stalled>0){
            // The original, full attempted step is clear again. Pull away
            // from rest on the next tick, without jumping at cruising speed.
            stalled=0;speed=0;
            entityData.set(WAIT,false);
            return;
        }
        if(turn!=CoachTurn.Order.NORMAL){
            if(delta.y>0)move(MoverType.SELF,new Vec3(0,delta.y,0));
            if(turn==CoachTurn.Order.X_FIRST){
                move(MoverType.SELF,new Vec3(delta.x,0,0));
                move(MoverType.SELF,new Vec3(0,0,delta.z));
            }else{
                move(MoverType.SELF,new Vec3(0,0,delta.z));
                move(MoverType.SELF,new Vec3(delta.x,0,0));
            }
            if(delta.y<0)move(MoverType.SELF,new Vec3(0,delta.y,0));
        }else if(delta.y<0){
            move(MoverType.SELF,new Vec3(delta.x,0,delta.z));
            move(MoverType.SELF,new Vec3(0,delta.y,0));
        }else move(MoverType.SELF,delta);
        if(position().distanceToSqr(floor.centre())>1e-6){
            end(CoachTravel.End.BLOCKED);return;
        }
        setOnGround(true);
        setYRot(pose.yaw());
        entityData.set(YAW,pose.yaw());
        entityData.set(LIFT,floor.horseLift());
        entityData.set(DISTANCE,(float)next);
        entityData.set(WAIT,false);
        speed=nextSpeed;metres=next;stalled=0;
        positionRider(rider);
    }
    private void pause(int timeout){
        // Keep the original attempted stride for retries. Replacing it by
        // the tiny first acceleration step would inch up to the barrier
        // and reset the timeout every time that shorter probe succeeded.
        if(stalled==0)stalled=1;
        entityData.set(WAIT,true);
        if(stalled>=timeout)end(CoachTravel.End.BLOCKED);
    }

    // Only packets set the client goal. A missing packet never sends the
    // passenger ahead into unseen chunks or advances the trip by itself.
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){
        if(!level().isClientSide){super.lerpTo(x,y,z,yaw,pitch,steps,teleport);return;}
        target=new Vec3(x,y,z);
    }
    private void interpolate(){
        oldDistance=distance;
        oldLift=lift;
        oldRoll=roll;
        if(target!=null){
            var d=target.subtract(position());
            double length=d.horizontalDistance();
            setPos(length>.65?position().add(d.scale(.65/length)):target);
        }
        setYRot(entityData.get(YAW));
        distance=travelled();
        lift=entityData.get(LIFT);
        if(tickCount<=1){
            oldDistance=distance;oldLift=lift;yRotO=getYRot();
        }
        roll=min(1f,max(0f,(distance-oldDistance)/(float)CoachMotion.STRIDE));
    }
}
