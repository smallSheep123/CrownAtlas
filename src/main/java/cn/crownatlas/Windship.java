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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.network.NetworkHooks;

/** One ship. The service owns its voyage, while this body only exists near
 * a real traveller. No block-copying, invisible mounts or chunk tickets. */
public final class Windship extends Entity {
    private static final EntityDataAccessor<Integer> PURSUER=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LINES=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> HOOK=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> HEADING=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> LOAD=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> SAIL=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Byte> OPEN=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DRILL=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> PARCEL=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> WHEEL=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DRIVE=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> ANCHOR=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.BOOLEAN);
    // A zero value always denotes an ordinary coastal vessel. The trial
    // boat changes the serial only at mooring, departure and anchor changes.
    private static final EntityDataAccessor<Integer> LAKE=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> LINE=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> TARGET=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> BED=SynchedEntityData.defineId(Windship.class,EntityDataSerializers.BYTE);
    private final DeckParts deck;
    final ShipAir air=new ShipAir();
    MooringTarget mark;
    private ShipFrame frame;
    private ShipFrame previous,second,third;
    ShipFrame previous(int age){
        return switch(age){case 1->previous;case 2->second;case 3->third;default->null;};
    }
    private final DeckMotion motion=new DeckMotion();
    private float heading;
    private int delayFrames;
    int packetPeak(){return motion.peak();}
    int missedDeckFrames(){return delayFrames;}
    private int oldOpen;
    private int oldLoad,oldParcelMask;

    Windship(EntityType<? extends Windship> type,Level level){
        super(type,level);
        deck=new DeckParts(this);
        setNoGravity(true);
        blocksBuilding=true;
    }
    @Override protected void defineSynchedData(){
        entityData.define(PURSUER,0);entityData.define(LINES,0);
        entityData.define(HOOK,0);
        entityData.define(HEADING,0f);
        entityData.define(LOAD,0);
        entityData.define(SAIL,0f);
        entityData.define(OPEN,(byte)0);
        entityData.define(DRILL,false);
        entityData.define(PARCEL,0);
        entityData.define(WHEEL,(byte)0);
        entityData.define(DRIVE,(byte)0);
        entityData.define(ANCHOR,true);
        entityData.define(LAKE,0);
        entityData.define(BED,(byte)0);
        entityData.define(LINE,(byte)0);
        entityData.define(TARGET,(byte)0);
    }
    @Override public void setId(int id){
        super.setId(id);
        if(deck!=null)deck.ids(id);
    }
    @Override public boolean isMultipartEntity(){return true;}
    @Override public PartEntity<?>[] getParts(){return deck.parts;}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){
        return NetworkHooks.getEntitySpawningPacket(this);
    }
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean isPickable(){return false;}
    @Override public boolean isPushable(){return false;}
    @Override public boolean isAttackable(){return false;}
    @Override protected void addAdditionalSaveData(CompoundTag tag){}
    @Override protected void readAdditionalSaveData(CompoundTag tag){}
    @Override public AABB getBoundingBoxForCulling(){
        return new AABB(getX()-14,getY()-5,getZ()-14,getX()+14,getY()+21,getZ()+14);
    }
    @Override public boolean shouldRenderAtSqrDistance(double d){return d<320*320;}
    public boolean mooring(){return openSide()!=0;}
    int openSide(){return entityData.get(OPEN);}
    public int parcels(){return entityData.get(PARCEL);}
    public int parcelMask(){int p=parcels();return p==0?0:(p>>5)==0?1:3;}
    public boolean drill(){return entityData.get(DRILL);}
    public float sail(){return entityData.get(SAIL);}
    public int cargo(){return entityData.get(LOAD);}
    // During a throw the ladder is still down. Reuse those five bits
    // for the time remaining on the rail, without a second update stream.
    void pursue(EscortBoat actor,int sign,int progress){
        entityData.set(PURSUER,actor==null?0:actor.getId());
        entityData.set(LINES,(sign<<5)|Math.max(0,Math.min(24,progress)));
    }
    int alert(){return entityData.get(LINES)>>5;}
    int ladder(){return Math.abs(alert())==RaidRun.CAST?0:entityData.get(LINES)&31;}
    int lineTime(){return Math.abs(alert())==RaidRun.CAST?entityData.get(LINES)&31:0;}
    EscortBoat rival(){
        int id=entityData.get(PURSUER);
        return id!=0&&level().getEntity(id) instanceof EscortBoat boat&&!boat.isRemoved()&&boat.company()!=0?boat:null;
    }
    int hook(){return entityData.get(HOOK);}
    void hook(int value){entityData.set(HOOK,value);}
    ShipFrame frame(){return frame==null?ShipFrame.of(getX(),getZ(),getYRot()):frame;}
    boolean aboard(Entity rider){
        return rider.level()==level()&&!rider.isPassenger()&&rider.isAlive()&&!rider.isSpectator()&&
                rider.getY()>=getY()-.08&&rider.getY()<getY()+2.85&&
                (frame().covers(rider.getX(),rider.getZ(),.08)||
                        rider instanceof net.minecraft.server.level.ServerPlayer player&&player.onGround()&&
                        !player.getAbilities().flying&&!player.isInWaterOrBubble()&&!mooring()&&entityData.get(DRIVE)!=0&&
                        deck.touchesFloor(player.getX(),player.getY(),player.getZ()));
    }
    int lakeToken(){return entityData.get(LAKE);}
    boolean lake(){return lakeToken()!=0;}
    // Both passenger services meet in the same harbour. A coordinate
    // alone cannot identify the hull or grant an order on the other ship.
    boolean span(){return lake()&&entityData.get(LINE)==3;}
    boolean river(){return lake()&&(entityData.get(LINE)==2||
            entityData.get(LINE)==0&&LakeFerry.riverDistrict(getX(),getZ()));}
    boolean wing(){return lakeToken()<0;}
    int targetBoard(){return entityData.get(TARGET);}
    void setTargetBoard(int mark){
        if(mark!=targetBoard())entityData.set(TARGET,(byte)mark);
    }
    int wingLane(){return wing()&&shoalLane()<0?-lakeToken()-1:-1;}
    int shoalLane(){return wing()&&entityData.get(LINE)==4?-lakeToken()-1:-1;}
    // Transient cargo hulls share deck physics. The negative passenger
    // token rules out helm, berth, rescue and passenger-order requests.
    void presentShoal(int lane,LakeCourse.Pose pose,boolean moving){
        if(lane<0||lane>=ShoalRun.COUNT)throw new IllegalArgumentException("merchant lane");
        entityData.set(LINE,(byte)4);
        entityData.set(LAKE,-1-lane);
        entityData.set(LOAD,2+lane);
        setLakePose(pose,moving,false);
    }
    boolean lakeUnderWay(){return lake()&&!entityData.get(ANCHOR);}
    boolean longReach(){return lake()&&entityData.get(BED)!=0;}
    boolean riverResting(){return longReach()&&entityData.get(BED)==3;}
    boolean riverBed(){return longReach()&&entityData.get(BED)==2;}
    boolean restAhead(){return longReach()&&entityData.get(BED)==4;}
    void riverResting(boolean value){
        if(riverResting()==value||wing()||!lake())return;
        entityData.set(BED,(byte)(value?3:1));
        // Retire both the request and cancellation tokens, even if the
        // action left the pilot at anchor with the same passenger.
        entityData.set(LAKE,((lakeToken()+4)&0x7ffffffc)|(lakeToken()&3));
    }
    void presentWing(int lane,LakeCourse.Pose pose,boolean underway){
        if(lane<0||lane>=3)throw new IllegalArgumentException("wing lane");
        entityData.set(LAKE,-1-lane);
        setLakePose(pose,underway,false);
    }
    void presentLake(LakeLaunch trip){
        setTargetBoard(CapeGuard.display(trip.guard(),trip.tick()));
        entityData.set(LINE,(byte)(trip.span()?3:trip.river()?2:1));
        var pose=trip.pose();
        int mode=trip.docked()?1:trip.sailing()?2:3;
        if(!trip.longReach()||trip.docked()||trip.convoy())entityData.set(BED,(byte)0);
        else if(!riverResting())entityData.set(BED,(byte)(SpindleRestPlan.target(trip)<0?1:trip.sailing()?4:2));
        if((lakeToken()&3)!=mode)entityData.set(LAKE,((lakeToken()+4)&0x7ffffffc)|mode);
        setLakePose(pose,trip.sailing(),trip.docked());
    }
    private void setLakePose(LakeCourse.Pose pose,boolean underway,boolean docked){
        double speed=underway?pose.speed():0;
        entityData.set(HEADING,pose.yaw());
        // The rig reads a fraction of canvas. DRIVE still uses signed blocks per tick.
        entityData.set(SAIL,(float)Math.min(1,Math.max(0,speed/LakeCourse.CRUISE_SPEED)));
        entityData.set(OPEN,(byte)(docked?pose.openSide():0));
        entityData.set(DRIVE,(byte)Math.round(speed*200));
        entityData.set(ANCHOR,!underway||speed==0&&wing());
        position(pose.x(),pose.z(),pose.yaw(),false);
    }
    void present(VesselCourse state,int loads,boolean open,boolean drill){
        present(state,loads,open,drill,parcels());
    }
    void present(VesselCourse state,int loads,boolean open,boolean drill,int parcels){
        entityData.set(PARCEL,parcels);
        entityData.set(HEADING,state.yaw());
        entityData.set(SAIL,state.sail()*.5f);
        entityData.set(LOAD,loads);
        entityData.set(OPEN,(byte)(open?SeaBerth.side(state.arrived()?state.to():state.from()):0));
        entityData.set(DRILL,drill);
        entityData.set(WHEEL,(byte)Math.round(state.helm()*100));
        entityData.set(DRIVE,(byte)Math.round(state.speed()*200));
        entityData.set(ANCHOR,state.anchor());
        position(state.x(),state.z(),state.yaw(),false);
    }
    // Only convert a local passenger's own displacement between neighbouring
    // frames. Vanilla player input still performs the walk, jump and collision
    // tests. A lost packet or streaming boundary may never catch a distant player.
    private void position(double x,double z,float yaw,boolean carry){
        if(frame!=null&&getX()==x&&getZ()==z&&heading==yaw&&oldLoad==cargo()&&oldOpen==openSide()&&oldParcelMask==parcelMask())return;
        var next=ShipFrame.of(x,z,yaw);
        double dx=x-getX(),dz=z-getZ();
        double distance=dx*dx+dz*dz;
        if(carry&&frame!=null&&distance<3&&absTurn(yaw,heading)<5){
            for(var passenger:level().players()){
                if(!passenger.isLocalPlayer()||!aboard(passenger)||passenger.getAbilities().flying)continue;
                double u=frame.u(passenger.getX(),passenger.getZ()),v=frame.v(passenger.getX(),passenger.getZ());
                passenger.setPos(next.wx(u,v),passenger.getY(),next.wz(u,v));
            }
        }
        if(!level().isClientSide){
            if(distance>1.0||absTurn(yaw,heading)>2)third=second=previous=null;
            else if(distance>1e-5){third=second;second=previous;previous=frame;}
        }
        heading=yaw;
        frame=next;
        setYRot(yaw);
        setPos(x,SailingLane.DECK_Y,z);
        oldOpen=openSide();
        oldLoad=cargo();
        oldParcelMask=parcelMask();
        deck.place(next,getY(),oldOpen,oldLoad,oldParcelMask);

    }
    private static float absTurn(float a,float b){return Math.abs(Mth.wrapDegrees(a-b));}
    @Override public void onAddedToWorld(){
        super.onAddedToWorld();
        motion.reset(getX(),getZ(),getYRot());
        position(getX(),getZ(),getYRot(),false);
    }
    // The source chunk can stop ticking as soon as the passenger moves.
    // Waiting for a tick there to apply a distant lerp can strand the hull
    // permanently. Rebase the matching client hull, never carry a bystander.
    void arrival(BerthWire.Dawn msg){
        if(!level().isClientSide()||isRemoved()||getId()!=msg.entity()||!getUUID().equals(msg.ship()))return;
        entityData.set(HEADING,msg.yaw());
        entityData.set(OPEN,(byte)msg.side());
        if(msg.side()!=0)entityData.set(DRIVE,(byte)0);
        motion.reset(msg.hullX(),msg.hullZ(),msg.yaw());
        position(msg.hullX(),msg.hullZ(),msg.yaw(),false);
        setOldPosAndRot();
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int ticks,boolean teleport){
        motion.accept(x,z);
    }
    @Override public void tick(){
        super.tick();
        if(level().isClientSide){
            boolean carry=motion.advance(entityData.get(HEADING),mooring()?0:entityData.get(DRIVE)/200f);
            if(!carry&&tickCount>3)delayFrames++;
            position(motion.x(),motion.z(),motion.yaw(),carry);
            air.tick(this,entityData.get(DRIVE)/200f,entityData.get(WHEEL)/100f,entityData.get(ANCHOR));
        }
        setDeltaMovement(Vec3.ZERO);
    }
}
