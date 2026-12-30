package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import static java.lang.Math.*;

/** Real passenger entities at fixed stations. The training cutter has one
 * standing post. The attack boat also has two benches and no player seat. */
final class EscortBoat extends Entity {
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"crownatlas");
    static final RegistryObject<EntityType<EscortBoat>> TYPE=TYPES.register("escort_cutter",()->
            EntityType.Builder.<EscortBoat>of(EscortBoat::new,MobCategory.MISC)
                    .sized(1,1).clientTrackingRange(8).updateInterval(1).noSave().noSummon().fireImmune()
                    .build("crownatlas:escort_cutter"));
    static void register(IEventBus bus){TYPES.register(bus);}
    private static final EntityDataAccessor<Byte> SIDE=SynchedEntityData.defineId(EscortBoat.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> YAW=SynchedEntityData.defineId(EscortBoat.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Byte> TRIM=SynchedEntityData.defineId(EscortBoat.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> COMPANY=SynchedEntityData.defineId(EscortBoat.class,EntityDataSerializers.BYTE);
    private final EscortLines hull=new EscortLines();
    private final Section[] parts=new Section[EscortLines.STRIPS+1];
    private ShipFrame frame;
    private double goalX,goalZ;
    private long lastTick;
    private Wayfarer rider;
    private int missed;
    private float cloth=1,previousCloth=1;
    EscortBoat(EntityType<? extends EscortBoat> type,Level level){
        super(type,level);
        setNoGravity(true);blocksBuilding=true;
        for(int i=0;i<parts.length;i++)parts[i]=new Section(this);
    }
    private static final class Section extends PartEntity<EscortBoat>{
        private boolean active;
        Section(EscortBoat owner){super(owner);}
        @Override public boolean canBeCollidedWith(){return active&&!getParent().isRemoved();}
        @Override public boolean isPickable(){return false;}
        @Override public boolean is(Entity e){return e==this||e==getParent();}
        @Override public boolean shouldBeSaved(){return false;}
        @Override protected void defineSynchedData(){}
        @Override protected void addAdditionalSaveData(CompoundTag tag){}
        @Override protected void readAdditionalSaveData(CompoundTag tag){}
        void set(boolean enabled,double x0,double y0,double z0,double x1,double y1,double z1){
            active=enabled;
            setPos(.5*(x0+x1),y0,.5*(z0+z1));
            setBoundingBox(new AABB(x0,y0,z0,x1,y1,z1));
        }
    }
    @Override public void setId(int id){
        super.setId(id);
        if(parts!=null)for(int i=0;i<parts.length;i++)parts[i].setId(id+i+1);
    }
    @Override public boolean isMultipartEntity(){return true;}
    @Override public PartEntity<?>[] getParts(){return parts;}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean isPushable(){return false;}
    @Override public boolean isAttackable(){return false;}
    @Override public boolean isPickable(){return false;}
    @Override public boolean shouldRiderSit(){return false;}
    @Override protected boolean canAddPassenger(Entity e){
        if(lighter()){
            if(!(e instanceof Wayfarer w)||!w.identity().startsWith("deck/lighter/")||
                    w.role()!=Wayfarer.Role.PILOT&&w.role()!=Wayfarer.Role.HAND)return false;
            for(var aboard:getPassengers())if(aboard instanceof Wayfarer a&&a.role()==w.role())return false;
            return true;
        }
        if(!(e instanceof Wayfarer w)||w.role()!=Wayfarer.Role.RAIDER)return false;
        if(company()==0)return !isVehicle()&&w.identity().startsWith("deck/escort/");
        if(RaidSeats.company(w.identity())!=company())return false;
        int row=RaidSeats.row(w.identity());
        for(var seated:getPassengers())if(seated instanceof Wayfarer a&&RaidSeats.row(a.identity())==row)return false;
        return true;
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag){}
    @Override protected void readAdditionalSaveData(CompoundTag tag){}
    @Override protected void defineSynchedData(){
        entityData.define(SIDE,(byte)1);
        entityData.define(YAW,0f);
        entityData.define(TRIM,(byte)100);
        entityData.define(COMPANY,(byte)0);
    }
    @Override public AABB getBoundingBoxForCulling(){return new AABB(getX()-5,62,getZ()-5,getX()+5,72,getZ()+5);}
    @Override public boolean shouldRenderAtSqrDistance(double d){return d<128*128;}
    // Values +/-1 are the unchanged exercise and raider stations. The
    // sign also tells which side of the lighter faces the merchantman.
    boolean lighter(){return abs(entityData.get(SIDE))==2;}
    int side(){return Integer.signum(entityData.get(SIDE));}
    int company(){return entityData.get(COMPANY);}
    void company(int value){
        if(value<0||value>3)throw new IllegalArgumentException("cutter company");
        entityData.set(COMPANY,(byte)value);
    }
    float trim(float partial){return previousCloth+(cloth-previousCloth)*partial;}
    int missedFrames(){return missed;}
    boolean board(Wayfarer value){
        if(company()==0||value.isPassenger()||!canAddPassenger(value)||!value.startRiding(this,true))return false;
        if(RaidSeats.row(value.identity())==0)rider=value;
        positionRider(value);
        return true;
    }
    void detach(Wayfarer value){
        if(rider==value)rider=null;
        if(value!=null&&value.getVehicle()==this)value.stopRiding();
    }
    void actor(Wayfarer value){
        if(value==null){detach(rider);return;}
        rider=value;
        positionRider(value);
    }
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity passenger){
        if((lighter()||company()!=0)&&passenger instanceof Wayfarer)return passenger.position();
        return super.getDismountLocationForPassenger(passenger);
    }
    ShipFrame frame(){return frame!=null?frame:ShipFrame.of(getX(),getZ(),getYRot());}
    double stationX(){return frame().wx(RaidSeats.u(side(),0),RaidSeats.v(0));}
    double stationZ(){return frame().wz(RaidSeats.u(side(),0),RaidSeats.v(0));}
    @Override protected void positionRider(Entity passenger,MoveFunction move){
        if(!hasPassenger(passenger))return;
        if(lighter()&&passenger instanceof Wayfarer actor){
            boolean aft=actor.role()==Wayfarer.Role.PILOT;
            double u=Fairway.seatU(aft),v=Fairway.seatV(aft);
            move.accept(actor,frame().wx(u,v),EscortCourse.DECK,frame().wz(u,v));
            if(level().isClientSide)actor.yBodyRot=actor.getYRot();
            return;
        }
        if(company()!=0&&passenger instanceof Wayfarer actor){
            int row=RaidSeats.row(actor.identity());
            if(row!=0){
                float yaw=getYRot()+180;
                actor.setYRot(yaw);actor.setYBodyRot(yaw);actor.setYHeadRot(yaw);
                double u=RaidSeats.u(side(),row),v=RaidSeats.v(row);
                move.accept(actor,frame().wx(u,v),EscortCourse.DECK,frame().wz(u,v));
                return;
            }
        }
        move.accept(passenger,stationX(),EscortCourse.DECK,stationZ());
    }
    void begin(EscortCourse.Pose pose,int side){
        entityData.set(SIDE,(byte)side);
        follow(pose);
    }
    void heaveTo(){
        lastTick=level().getGameTime();
        entityData.set(TRIM,(byte)12);
    }
    void follow(EscortCourse.Pose pose){
        lastTick=level().getGameTime();
        entityData.set(YAW,pose.yaw());
        entityData.set(TRIM,(byte)switch(pose.phase()){
            case BREAK,RETIRE->34;
            case BEAM->72;
            default->100;
        });
        place(pose.x(),pose.z(),pose.yaw());
        for(var actor:getPassengers())positionRider(actor);
    }
    private void place(double x,double z,float yaw){
        setPos(x,EscortCourse.DECK,z);setYRot(yaw);
        var f=frame=ShipFrame.of(x,z,yaw);
        hull.orient(f);
        for(int i=0;i<EscortLines.STRIPS;i++){
            double centre=z+(i-EscortLines.STRIPS/2)*.5;
            boolean on=hull.strip(centre);
            parts[i].set(on,on?hull.low:x,63.05,centre-.2501,on?hull.high:x,getY(),centre+.2501);
        }
        double mx=f.wx(0,EscortLines.MAST),mz=f.wz(0,EscortLines.MAST);
        parts[EscortLines.STRIPS].set(true,mx-.105,getY(),mz-.105,mx+.105,getY()+5.28,mz+.105);
    }
    @Override public void onAddedToWorld(){
        super.onAddedToWorld();
        goalX=getX();goalZ=getZ();
        place(goalX,goalZ,getYRot());
    }
    @Override public void onRemovedFromWorld(){
        // The section manager iterates the rider and hull in the same
        // list. Escort.dismiss and tick own removal, never this callback.
        rider=null;
        super.onRemovedFromWorld();
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int ticks,boolean teleport){
        goalX=x;goalZ=z;
    }
    @Override public void tick(){
        super.tick();
        if(level().isClientSide){
            previousCloth=cloth;
            cloth+=max(-.035f,min(.035f,entityData.get(TRIM)*.01f-cloth));
            double x=getX(),z=getZ(),dx=goalX-x,dz=goalZ-z,d=hypot(dx,dz);
            float yaw=getYRot();
            double angle=IEEEremainder((double)entityData.get(YAW)-yaw,360);
            double rate=1;
            if(d>10||abs(angle)>90){if(tickCount>3)missed++;}
            else{
                if(d>.99)rate=.99/d;
                if(abs(angle)>2.4)rate=min(rate,2.4/abs(angle));
            }
            place(x+dx*rate,z+dz*rate,(float)(yaw+angle*rate));
        }else if(level().getGameTime()-lastTick>4||company()==0&&!lighter()&&(rider==null||rider.getVehicle()!=this)){
            if(lighter()){
                for(var actor:getPassengers())if(actor instanceof Wayfarer w&&
                        w.identity().startsWith("deck/lighter/"))w.discard();
            }else if(company()==0){
                if(rider!=null&&!rider.isRemoved())rider.discard();
            }else{
                // Only still-seated raiders belong to a stale cutter. A
                // boarder in transfer or on the merchant ship is independent.
                for(var actor:getPassengers())if(actor instanceof Wayfarer w&&w.getVehicle()==this&&
                        RaidSeats.company(w.identity())==company())w.discard();
            }
            discard();
        }
        setDeltaMovement(Vec3.ZERO);
    }
}
