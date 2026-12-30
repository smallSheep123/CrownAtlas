package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;

/** One local, short-lived visual. The ledger, never this entity, records collection. */
public final class MooringTarget extends Entity {
    private static final EntityDataAccessor<Integer> HULL=SynchedEntityData.defineId(MooringTarget.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> MARK=SynchedEntityData.defineId(MooringTarget.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> STEP=SynchedEntityData.defineId(MooringTarget.class,EntityDataSerializers.BYTE);
    static final int CAST=12,FINISH=CAST+24;
    private double goalX,goalZ;
    private float goalYaw;
    MooringTarget(EntityType<? extends MooringTarget> type,Level level){
        super(type,level);
        noPhysics=true;
        setNoGravity(true);
    }
    void place(Windship owner,SeaEncounterRoute.Site site,boolean skiff){
        entityData.set(HULL,owner.getId());
        entityData.set(MARK,(byte)(site.side()*(skiff?2:1)));
        moveTo(site.x(),64,site.z(),site.yaw(),0);
    }
    @Override protected void defineSynchedData(){
        entityData.define(HULL,0);
        entityData.define(MARK,(byte)1);
        entityData.define(STEP,(byte)-1);
    }
    public Windship source(){
        return level().getEntity(entityData.get(HULL)) instanceof Windship hull&&!hull.isRemoved()?hull:null;
    }
    @Override protected boolean canAddPassenger(Entity e){
        return fishing()&&!isVehicle()&&e instanceof Wayfarer w&&w.identity().startsWith("deck/adrift/");
    }
    @Override public boolean shouldRiderSit(){return false;}
    @Override protected void positionRider(Entity passenger,MoveFunction move){
        if(!hasPassenger(passenger))return;
        var f=ShipFrame.of(getX(),getZ(),getYRot());
        move.accept(passenger,f.wx(0,-.58),64.90,f.wz(0,-.58));
    }
    boolean yielding(){return Math.abs(entityData.get(MARK))>2;}
    void shift(MooringPass.Shift next){
        if(!yielding()){
            entityData.set(MARK,(byte)(side()*(fishing()?4:3)));
            if(!safe())step(-1);
        }
        if(fishing()){
            float yaw=(float)Math.toDegrees(Math.atan2(getX()-next.x(),next.z()-getZ()));
            setYRot(Mth.approachDegrees(getYRot(),yaw,2.5f));
        }
        setPos(next.x(),64,next.z());
        if(getFirstPassenger()!=null)positionRider(getFirstPassenger());
    }
    @Override public void onAddedToWorld(){
        super.onAddedToWorld();
        goalX=getX();goalZ=getZ();goalYaw=getYRot();
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int ticks,boolean teleport){
        goalX=x;goalZ=z;goalYaw=yaw;
    }
    @Override public void tick(){
        super.tick();
        if(level().isClientSide){
            double dx=goalX-getX(),dz=goalZ-getZ(),d=Math.hypot(dx,dz);
            if(d>0){
                double rate=d>.355?.355/d:1;
                setPos(getX()+dx*rate,64,getZ()+dz*rate);
            }
            setYRot(Mth.approachDegrees(getYRot(),goalYaw,3));
            Windship hull=source();
            if(hull!=null)hull.mark=this;
        }
    }
    @Override public void onRemovedFromWorld(){
        var hull=source();
        if(hull!=null&&hull.mark==this)hull.mark=null;
        super.onRemovedFromWorld();
    }
    public boolean fishing(){return (entityData.get(MARK)&1)==0;}
    public int side(){return entityData.get(MARK)>0?1:-1;}
    int step(){return entityData.get(STEP);}
    void step(int age){entityData.set(STEP,(byte)age);}
    boolean armed(){return step()==-2;}
    public boolean safe(){return step()>=FINISH;}
    public float tow(float partial){
        int age=step();
        if(age<0)return -1;
        float t=age+partial;
        return t<CAST?t/CAST:Math.min(2,1+(t-CAST)/(FINISH-CAST));
    }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){
        return NetworkHooks.getEntitySpawningPacket(this);
    }
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean isPickable(){return false;}
    @Override public boolean isPushable(){return false;}
    @Override public boolean isAttackable(){return false;}
    @Override public boolean shouldRenderAtSqrDistance(double sq){return sq<112*112;}
    @Override protected void addAdditionalSaveData(CompoundTag tag){}
    @Override protected void readAdditionalSaveData(CompoundTag tag){}
}
