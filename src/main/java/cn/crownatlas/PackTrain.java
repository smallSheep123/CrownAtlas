package cn.crownatlas;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Only the itinerary owns these two short-lived bodies. There is no
 * cross-chunk leash, passenger list, cargo container or entity ticket. */
final class PackTrain extends SavedData {
    static final String KEY="crownatlas_west_pack";
    private final PackRoad.Clock clock;
    private final RoadApproach window=new RoadApproach();
    private CompoundTag unsupported;
    private Wayfarer guide;
    private PackMule mule;
    private List<Mob> walkers=List.of();
    private long anchor,retry,laps;
    private final PackRoad.Passing passing=new PackRoad.Passing();
    private final PassingThanks thanks=new PassingThanks();
    private final PackHalt halt=new PackHalt();
    private int shoulder,scan;
    private boolean fresh,turningBack;
    private int visits,probes,queries,retired;
    record Budget(boolean present,int visits,int retired,int probes,int queries,int phase){}
    private PackTrain(){clock=new PackRoad.Clock();}
    private PackTrain(CompoundTag tag){
        clock=PackRoad.Clock.read(tag);
        laps=tag.getLong("laps");
        if(clock==null||!halt.restore(tag,clock))unsupported=tag.copy();
        else{
            anchor=tag.getLong("time");fresh=true;
            if(tag.contains("laps")&&(!tag.contains("laps",net.minecraft.nbt.Tag.TAG_LONG)||
                    laps<0||laps>1+anchor/PackRoad.period()))unsupported=tag.copy();
        }
    }
    @Override public CompoundTag save(CompoundTag t){
        if(unsupported!=null)return unsupported.copy();
        t.merge(clock.write(anchor));
        halt.write(t);
        if(laps>0)t.putLong("laps",laps);
        return t;
    }
    static PackTrain present(ServerLevel level){
        var train=level.getDataStorage().get(PackTrain::new,KEY);
        return train!=null&&train.guide!=null&&train.guide.isAlive()&&train.mule.isAlive()?train:null;
    }
    Wayfarer actor(){return guide;}
    int phase(){return clock.phase;}
    long leg(){return laps*2+(clock.phase<PackRoad.back()?1:2);}
    int marker(){return (int)Math.round(guide.getX()*100);}
    boolean moving(){return clock.now().moving()&&!halt.stopped();}
    boolean atShelter(){return halt.stopped();}
    boolean offRoad(){return halt.active();}
    boolean near(net.minecraft.server.level.ServerPlayer p){
        return guide.distanceToSqr(p)<=100||mule.distanceToSqr(p)<=100;
    }
    static Budget budget(ServerLevel level){
        PackTrain p=level.getDataStorage().get(PackTrain::new,KEY);
        return p==null||p.clock==null?null:new Budget(p.guide!=null,p.visits,p.retired,p.probes,p.queries,p.clock.phase);
    }
    static void tick(ServerLevel level){
        var train=level.getDataStorage().computeIfAbsent(PackTrain::new,PackTrain::new,KEY);
        if(train.unsupported!=null)return;
        long time=level.getGameTime();
        if(train.guide!=null){
            int before=train.clock.phase;
            if(!train.active(level))train.clear(time);
            if(train.clock.phase<before)train.laps++;
            train.anchor=time;train.setDirty();
        }else if(!level.players().isEmpty()&&time>=train.retry&&train.window.due(time,0)){
            train.appear(level,time);
        }
    }
    private void clear(long now){
        thanks.clear();guide.discard();mule.discard();
        guide=null;mule=null;walkers=List.of();
        retired++;retry=now+40;scan=shoulder=0;passing.clear();turningBack=false;
    }
    private static boolean ticking(ServerLevel level,PackRoad.Mark p){
        return level.isPositionEntityTicking(BlockPos.containing(p.x(),70,p.z()));
    }
    private Vec3 ground(ServerLevel level,PackRoad.Mark p,double y,boolean animal){
        probes++;
        return animal?StreetLifeGround.laden(level,p.x(),y,p.z()):StreetLifeGround.footing(level,p.x(),y,p.z());
    }
    private static double estimate(PackRoad.Mark p){
        return Atlas.at(Mth.floor(p.x()),Mth.floor(p.z())).y()+1;
    }
    private static double distance(PackRoad.Mark p,double x,double z){
        double dx=p.x()-x,dz=p.z()-z;return dx*dx+dz*dz;
    }
    private static void place(Mob m,Vec3 foot,PackRoad.Mark p){
        m.moveTo(foot.x,foot.y,foot.z,p.yaw(),0);
        m.setYHeadRot(p.yaw());m.setYBodyRot(p.yaw());
    }
    private void appear(ServerLevel level,long time){
        long elapsed=max(0,time-anchor);
        boolean reload=fresh&&elapsed<=44;
        boolean resume=reload||retry!=0&&elapsed<=100;
        var at=resume?halt.feet(clock.now()):PackRoad.at(PackRoad.cycle(clock.phase+elapsed%PackRoad.period()),0,0);
        var a=at.guide();var b=at.mule();
        double nearest=Double.POSITIVE_INFINITY,spectator=Double.POSITIVE_INFINITY;
        for(var p:NearbyPlayers.around(level,a.x(),a.z())){
            double d=min(distance(a,p.getX(),p.getZ()),distance(b,p.getX(),p.getZ()));
            if(p.isSpectator())spectator=min(spectator,d);else nearest=min(nearest,d);
        }
        var server=level.getServer();
        int track=min(server.getScaledTrackingDistance(Travellers.ACTOR.get().clientTrackingRange()*16),
                server.getPlayerList().getViewDistance()*16);
        var entry=window.entry(time,nearest,spectator,track);
        if(entry==RoadApproach.Entry.WAIT||nearest<1.45*1.45||!ticking(level,a)||!ticking(level,b))return;
        var x=ground(level,a,estimate(a),false);var z=ground(level,b,estimate(b),true);
        if(x==null||z==null||!reload&&entry==RoadApproach.Entry.NORMAL_VIEW&&
                (StreetLifeGround.visible(level,x)||StreetLifeGround.visible(level,z)))return;
        var id=Wayfarer.stableId(level,PackRoad.GUIDE);var beast=Wayfarer.stableId(level,PackRoad.BEAST);
        if(level.getEntity(id)!=null||level.getEntity(beast)!=null)return;
        var g=Wayfarer.create(level,Wayfarer.Role.PORTER,PackRoad.GUIDE);
        var m=new PackMule(Travellers.PACK.get(),level);
        m.setUUID(beast);
        m.setCustomName(Component.translatable("journey.crownatlas.mule.name"));
        m.grain(at.grain());
        g.setNoAi(true);g.setInvulnerable(true);g.setMaxUpStep(.6f);
        place(g,x,a);place(m,z,b);
        if(!level.noCollision(g)||!level.noCollision(m)||
                !level.getEntitiesOfClass(Wayfarer.class,m.getBoundingBox().inflate(.2).minmax(g.getBoundingBox().inflate(.2))).isEmpty())return;
        m.handler(g);
        if(!level.addFreshEntity(g))return;
        if(!level.addFreshEntity(m)){g.discard();return;}
        guide=g;mule=m;visits++;fresh=false;
        if(!resume){
            int period=PackRoad.period();
            laps+=elapsed/period+(elapsed%period+clock.phase>=period?1:0);
            clock.dormant(elapsed);
            halt.forget();
        }
        shoulder=clock.side();
        anchor=time;retry=0;setDirty();
    }
    private boolean visibleRange(ServerLevel level){
        // Admission and Minecraft tracking both use XZ. A player high on a
        // roof must not make the pair churn between admission and removal.
        double radius=RoadApproach.ACTIVE;
        for(var p:(guide.distanceToSqr(mule)>20*20?level.players():NearbyPlayers.around(level,guide.getX(),guide.getZ())))if(!p.isSpectator()&&
                (guide.distanceToSqr(p.getX(),guide.getY(),p.getZ())<radius*radius||
                mule.distanceToSqr(p.getX(),mule.getY(),p.getZ())<radius*radius))return true;
        return false;
    }
    private void observe(ServerLevel level,PackRoad.Step step){
        if(--scan>0)return;
        queries++;scan=5;
        var box=guide.getBoundingBox().minmax(mule.getBoundingBox()).inflate(4,1.5,4);
        walkers=level.getEntitiesOfClass(Mob.class,box,e->e!=guide&&e!=mule&&e.isAlive());
        var a=step.guide();
        thanks.observe(level,guide,a,walkers);
        if(halt.active()||PackRoad.width(a.x())==0){passing.clear();shoulder=0;return;}
        passing.begin(clock.side());
        for(var p:NearbyPlayers.around(level,guide.getX(),guide.getZ())){
            if(p.isSpectator()||!p.isAlive()||abs(p.getY()-guide.getY())>3)continue;
            passing.watch(a,p.getX()-guide.getX(),p.getZ()-guide.getZ());
        }
        shoulder=passing.finish();
    }
    private boolean occupied(ServerLevel level,Vec3 a,Vec3 b){
        var first=guide.getBoundingBox().move(a.subtract(guide.position())).inflate(.18,.02,.18);
        var last=mule.getBoundingBox().move(b.subtract(mule.position())).inflate(.12,.02,.12);
        for(var p:NearbyPlayers.around(level,a.x,a.z))if(!p.isSpectator()&&p.isAlive()&&
                (first.intersects(p.getBoundingBox())||last.intersects(p.getBoundingBox())))return true;
        for(var w:walkers)if(w.isAlive()&&(first.intersects(w.getBoundingBox())||last.intersects(w.getBoundingBox())))return true;
        return false;
    }
    private static void facing(Mob m,float target){
        float yaw=Mth.approachDegrees(m.getYRot(),target,9);
        m.setYRot(yaw);m.setYBodyRot(yaw);m.setYHeadRot(yaw);
    }
    private static void stride(Mob m,Vec3 target,PackRoad.Mark at){
        Vec3 delta=target.subtract(m.position());
        m.setDeltaMovement(Vec3.ZERO);
        // Use normal block collision and vanilla step-up. Finish a downward
        // half tread only after the trailing corner has cleared its edge.
        m.move(MoverType.SELF,new Vec3(delta.x,-.035,delta.z));
        if(m.getY()>target.y+.001)m.move(MoverType.SELF,new Vec3(0,max(-.601,target.y-m.getY()-.01),0));
        facing(m,at.yaw());
    }
    private void waitHere(){waitHere(IDLE);}
    private void waitHere(Wayfarer.Activity pose){
        guide.setActivity(pose);
        guide.setDeltaMovement(Vec3.ZERO);mule.setDeltaMovement(Vec3.ZERO);
    }
    private boolean active(ServerLevel level){
        if(!guide.isAlive()||!mule.isAlive()||!visibleRange(level)||
                !level.isPositionEntityTicking(guide.blockPosition())||!level.isPositionEntityTicking(mule.blockPosition()))return false;
        thanks.follow(level,guide);
        if(guide.busy()){turningBack=true;waitHere(TALK);return true;}
        var raw=clock.now();
        if(!halt.active()&&PackHalt.entry(raw)&&clock.centred()&&PackVerge.ready(level,guide,mule)){
            halt.enter();
            scan=shoulder=0;passing.clear();
        }
        var current=halt.feet(raw);
        int age=current.stop();
        boolean handling=age>=18&&age<PackRoad.REST-30||halt.working();
        float heading=handling?(float)toDegrees(atan2(guide.getX()-mule.getX(),mule.getZ()-guide.getZ())):
                current.guide().yaw();
        if(turningBack){
            guide.setXRot(Mth.approachDegrees(guide.getXRot(),0,8));
            if(abs(Mth.wrapDegrees(guide.getYRot()-heading))>9||abs(guide.getXRot())>.1f){
                facing(guide,heading);waitHere();return true;
            }
            // A bystander may have entered the way during the conversation.
            turningBack=false;scan=0;
        }
        if(!current.moving()){
            // Keep the same pose across the knot, including the cargo swap.
            // An IDLE -> WORK toggle would dirty the entity data every tick.
            waitHere(handling?WORK:IDLE);
            facing(guide,heading);
            mule.setEating(age>48&&age<116);
            mule.grain(current.grain());
            clock.advance(0);return true;
        }
        int before=halt.age();
        if(halt.active()&&halt.pause(raw,level.isRaining(),level.isThundering())){
            var step=halt.feet(raw);
            float look=halt.age()<PackHalt.LAST-19?
                    (float)toDegrees(atan2(guide.getX()-mule.getX(),mule.getZ()-guide.getZ())):current.guide().yaw();
            if(step.guide().distance(current.guide())>.00001){
                observe(level,current);
                var g=step.guide();
                var foot=ticking(level,g)?ground(level,g,guide.getY(),false):null;
                if(foot==null||abs(foot.y-guide.getY())>.1||occupied(level,foot,mule.position())){
                    halt.waitForSpace(before);waitHere();return true;
                }
                stride(guide,foot,new PackRoad.Mark(g.x(),g.z(),-sin(toRadians(look)),cos(toRadians(look))));
                guide.setActivity(WALK);
            }else{
                waitHere(halt.working()?WORK:IDLE);
                facing(guide,look);
            }
            mule.setEating(halt.eating());
            return true;
        }
        observe(level,current);
        var next=halt.feet(clock.tryStep(shoulder));
        var front=next.guide();var back=next.mule();
        if(!ticking(level,front)||!ticking(level,back)){waitHere();return true;}
        var a=ground(level,front,guide.getY(),false);var b=ground(level,back,mule.getY(),true);
        if(a==null||b==null||abs(a.y-guide.getY())>.601||abs(b.y-mule.getY())>.601||
                a.subtract(guide.position()).horizontalDistance()>.18||b.subtract(mule.position()).horizontalDistance()>.18||
                occupied(level,a,b)){waitHere();return true;}
        stride(guide,a,front);stride(mule,b,back);
        if(a.subtract(guide.position()).horizontalDistance()<.025&&b.subtract(mule.position()).horizontalDistance()<.025){
            clock.advance(shoulder);
            guide.setActivity(WALK);
        }else waitHere();
        return true;
    }
}
