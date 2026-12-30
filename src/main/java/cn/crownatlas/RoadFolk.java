package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Through travellers to White Sail and Redridge. Outside simulation
 * distance a person is a clock and a distance along a real road. No chunk
 * tickets or entities are retained merely to simulate distant footsteps. */
final class RoadFolk extends SavedData {
    private static final String KEY="crownatlas_road_folk_v1";
    private final Walker[] people=new Walker[NorthWay.FIRST+NorthWay.COUNT];
    private CompoundTag unsupported;
    private final BridgeWalk bridge=new BridgeWalk();
    private int live,peak,created,retired,maxProbes,maxScans;

    /** Transient, per-level counts. No entities, timers or diagnostics in saves. */
    record Budget(int live,int peak,int created,int retired,int maxProbes,int maxScans){}
    static Budget budget(ServerLevel level){
        var g=level.getDataStorage().computeIfAbsent(RoadFolk::load,RoadFolk::new,KEY);
        return new Budget(g.live,g.peak,g.created,g.retired,g.maxProbes,g.maxScans);
    }
    static boolean inclineBusy(ServerLevel level){
        var g=level.getDataStorage().computeIfAbsent(RoadFolk::load,RoadFolk::new,KEY);
        var visitor=g.people[RidgePause.WALKER];
        return visitor.pause!=null&&visitor.body!=null;
    }

    private RoadFolk(){
        for(int i=0;i<people.length;i++)people[i]=new Walker(i);
    }
    static void tick(ServerLevel level){
        boolean empty=level.players().isEmpty();
        var group=level.getDataStorage().computeIfAbsent(RoadFolk::load,RoadFolk::new,KEY);
        if(group.unsupported!=null)return;
        long time=level.getGameTime();
        int probes=0,scans=0;
        group.live=0;
        // Already known western walkers only. Never query a chunk for traffic.
        for(int i=PilgrimWay.COUNT;i<NorthWay.FIRST;i++){
            var body=group.people[i].body;
            group.bridge.track(i,body==null?null:body.get(),group.people[i].east);
        }
        for(var person:group.people){
            if(person.body==null&&(empty||!person.approach.due(time,person.number)))continue;
            var before=person.body;
            person.gait.probes=person.gait.scans=0;
            if(person.tick(level,time,group.bridge))group.setDirty();
            if(before!=person.body){
                if(before!=null)group.retired++;
                if(person.body!=null)group.created++;
            }
            if(person.body!=null)group.live++;
            probes+=person.gait.probes;
            scans+=person.gait.scans;
        }
        group.peak=max(group.peak,group.live);
        group.maxProbes=max(group.maxProbes,probes);
        group.maxScans=max(group.maxScans,scans);
    }
    private static RoadFolk load(CompoundTag root){
        var data=new RoadFolk();
        if(!root.contains("version",Tag.TAG_INT)||root.getInt("version")!=1){
            data.unsupported=root.copy();
            return data;
        }
        for(var w:data.people)if(root.contains(w.id,Tag.TAG_COMPOUND))w.load(root.getCompound(w.id));
        return data;
    }
    @Override public CompoundTag save(CompoundTag root){
        if(unsupported!=null)return unsupported.copy();
        root.putInt("version",1);
        for(var w:people)root.put(w.id,w.save());
        return root;
    }
    private static boolean near(ServerLevel level,double x,double z,int range){
        for(var p:NearbyPlayers.around(level,x,z))if(!p.isSpectator()){
            double tx=x-p.getX(),tz=z-p.getZ();
            if(tx*tx+tz*tz<=range*range)return true;
        }
        return false;
    }
    private static final class Walker {
        final int number;
        final String id;
        final Wayfarer.Role role;
        final StreetLifeGround gait=new StreetLifeGround();
        final RoadApproach approach=new RoadApproach();
        final PilgrimWay road;
        final double rate;
        WeakReference<Wayfarer> body;
        Vec3 position;
        RidgePause pause;
        long time,after;
        double phase;
        int next,blocked,shelter;
        boolean east;
        Walker(int i){
            number=i;
            if(i>=NorthWay.FIRST){
                int lane=i-NorthWay.FIRST;
                role=lane==0?Wayfarer.Role.COURIER:Wayfarer.Role.TRAVELLER;
                id=NorthWay.id(lane);
                road=NorthWay.road(lane);
                rate=NorthWay.rate(lane);
                phase=NorthWay.start(lane);
                return;
            }
            if(i==ThroughWay.NUMBER){
                role=Wayfarer.Role.COURIER;
                id=ThroughWay.ID;
                road=ThroughWay.road();
                rate=ThroughWay.RATE;
                phase=ThroughWay.start();
                return;
            }
            if(i>=PilgrimWay.COUNT){
                int west=i-PilgrimWay.COUNT;
                role=GreenWay.role(west);
                id=GreenWay.id(west);
                road=GreenWay.road(west);
                rate=GreenWay.pace(west);
                phase=GreenWay.start(west);
                return;
            }
            road=PilgrimWay.reed();
            role=(i&1)==0?Wayfarer.Role.COURIER:Wayfarer.Role.HERB;
            id=(i%2==0?"dispatch/":"herbs/")+(i/2);
            // Start on staggered parts of the road, travelling both ways.
            phase=road.start(i);
            rate=PilgrimWay.pace(i);
        }
        CompoundTag save(){
            var tag=new CompoundTag();
            tag.putLong("time",time);tag.putLong("after",after);
            tag.putDouble("phase",phase);
            tag.putInt("shelter",shelter);
            if(position!=null){
                tag.putDouble("x",position.x);tag.putDouble("y",position.y);tag.putDouble("z",position.z);
                if(pause!=null)pause.save(tag);
            }
            return tag;
        }
        void load(CompoundTag t){
            double p=t.getDouble("phase");
            if(!t.contains("phase",Tag.TAG_DOUBLE)||!t.contains("time",Tag.TAG_LONG)||
                    !Double.isFinite(p)||p<0||p>=road.period()||t.getLong("time")<0)return;
            phase=p;time=t.getLong("time");after=t.getLong("after");
            if(after<0||after>time&&after-time>24000)after=0;
            shelter=Mth.clamp(t.getInt("shelter"),-600,160);
            if(t.contains("x",Tag.TAG_DOUBLE)&&t.contains("y",Tag.TAG_DOUBLE)&&t.contains("z",Tag.TAG_DOUBLE)){
                var place=road.locate(phase);
                var at=new Vec3(t.getDouble("x"),t.getDouble("y"),t.getDouble("z"));
                if(number==RidgePause.WALKER)pause=RidgePause.load(t,phase,at);
                if(pause!=null||at.y>60&&at.y<320&&hypot(place.x()-at.x,place.z()-at.z)<7)position=at;
            }
        }
        boolean tick(ServerLevel level,long now,BridgeWalk bridge){
            var npc=body==null?null:body.get();
            if(npc==null||npc.isRemoved()){
                body=null;
                return !level.players().isEmpty()&&now>=after&&appear(level,now);
            }
            if(!npc.isAlive()){
                time=now;
                after=now+24000;
                body=null;
                position=null;
                pause=null;
                return true;
            }
            time=now;
            if(npc.onGround()&&!npc.isInWaterOrBubble())position=npc.position();
            if(!near(level,npc.getX(),npc.getZ(),RoadApproach.ACTIVE)||!level.isPositionEntityTicking(npc.blockPosition())){
                // Keep the last known dry footing as a short, exact resume point.
                npc.discard();
                body=null;
                after=now+40;
                return true;
            }
            if(npc.busy()){
                gait.stop(npc);
                return true;
            }
            if(blocked>0){
                npc.setActivity(IDLE);
                blocked--;
                return true;
            }
            if(pause!=null){
                if(!pause.tick(level,npc,gait)){
                    pause=null;
                    shelter=-600;
                    next=RidgePause.FORK-1;
                }
                return true;
            }
            var here=road.locate(phase);
            if(here.pause()>0){
                gait.stop(npc);
                boolean late=LanternRoad.dark(level.getDayTime());
                boolean dry=level.isRaining()&&!level.canSeeSky(npc.blockPosition().above());
                boolean reading=here.next()==road.sign();
                if(number>=NorthWay.FIRST){
                    int lane=number-NorthWay.FIRST;
                    float target=NorthWay.facing(lane,reading,here.east(),here.pause()/rate);
                    float yaw=Mth.approachDegrees(npc.getYRot(),target,6);
                    npc.setYRot(yaw);npc.setYHeadRot(yaw);npc.setYBodyRot(yaw);
                }else if(number==ThroughWay.NUMBER){
                    // At the forge, face the anvil first. Read in daylight
                    // from the open porch or glance at the lantern at dusk.
                    double spent=ThroughWay.CHECK*rate-here.pause();
                    if(reading&&late)LanternRoad.rest(level,npc,PilgrimWay.WAIT-spent,rate);
                    else{
                        float target=here.east()?-90:0;
                        if(reading)target=spent<rate*25?151:12;
                        float yaw=Mth.approachDegrees(npc.getYRot(),target,7);
                        npc.setYRot(yaw);npc.setYHeadRot(yaw);npc.setYBodyRot(yaw);
                    }
                }else if(reading){
                    float yaw=Mth.approachDegrees(npc.getYRot(),180,12);
                    npc.setYRot(yaw);npc.setYHeadRot(yaw);npc.setYBodyRot(yaw);
                }else if(late&&number>=PilgrimWay.COUNT&&here.next()==road.last())
                    LanternRoad.rest(level,npc,here.pause(),rate);
                npc.setActivity(late?REST:dry?SHELTER:reading&&role!=Wayfarer.Role.COURIER?IDLE:WORK);
                if(npc.activity()==WORK&&(now+number*11)%80==0)npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                phase=road.cycle(phase+rate);
                var advance=road.locate(phase);
                next=advance.next();east=advance.east();
                return true;
            }
            // A brief pause under real cover on a wet journey. There is no
            // arbitrary roof search or route through neighbouring buildings.
            if(shelter>0){
                if(!level.isRaining()||level.canSeeSky(npc.blockPosition().above()))shelter=0;
                else{
                    shelter--;
                    if(shelter==0)shelter=-600;
                    npc.setActivity(SHELTER);
                    return true;
                }
            }
            if(shelter<0)shelter++;
            if(shelter==0&&next!=road.sign()&&level.isRaining()&&now%10==0&&!level.canSeeSky(npc.blockPosition().above())){
                shelter=80+(number%PilgrimWay.COUNT)*9;
                gait.stop(npc);npc.setActivity(SHELTER);
                return true;
            }
            if(road.reached(next,east,npc.getX(),npc.getZ())){
                phase=road.phase(road.at(next),east);
                if(next==0||next==road.last()||next==road.sign()){
                    if(number<PilgrimWay.COUNT&&next==road.last()&&east)WhiteSailRelay.arrive(level,npc);
                    gait.stop(npc);
                    return true;
                }
                if(number==RidgePause.WALKER&&RidgePause.candidate(number,next,east,npc.getX(),npc.getZ())){
                    pause=RidgePause.enter(level,gait,npc);
                    if(pause!=null)return true;
                }
                next+=east?1:-1;
            }
            boolean western=number>=PilgrimWay.COUNT&&number<NorthWay.FIRST;
            boolean guided=western&&bridge.advance(level,number,npc,gait,east,road.point(next));
            if(!guided&&!gait.travel(level,npc,road.point(next))){
                gait.stop(npc);
                blocked=20+number*3;
                return true;
            }
            if(western)PackVerge.passing(level,npc);
            double measured=road.project(next,east,npc.getX(),npc.getZ());
            // Never pass an end stop through a clipped segment projection.
            phase=road.moving(next,east,measured);
            return true;
        }

        private boolean appear(ServerLevel level,long now){
            long elapsed=max(0,now-time);
            boolean resume=elapsed<=100&&position!=null;
            var branch=pause==null||resume?pause:pause.later(elapsed);
            double travel=resume||branch!=null?0:pause==null?elapsed:max(0,elapsed-pause.remaining());
            double projected=road.cycle(phase+rate*travel);
            var at=road.locate(projected);
            var spot=branch==null?at:branch.at();
            double x=resume?position.x:spot.x(),z=resume?position.z:spot.z();
            double nearest=Double.POSITIVE_INFINITY,spectator=Double.POSITIVE_INFINITY;
            for(var p:NearbyPlayers.around(level,x,z)){
                double dx=p.getX()-x,dz=p.getZ()-z,d2=dx*dx+dz*dz;
                if(p.isSpectator())spectator=min(spectator,d2);
                else nearest=min(nearest,d2);
            }
            var server=level.getServer();
            int track=min(server.getScaledTrackingDistance(Travellers.ACTOR.get().clientTrackingRange()*16),
                    server.getPlayerList().getViewDistance()*16);
            var entry=approach.entry(now,nearest,spectator,track);
            if(entry==RoadApproach.Entry.WAIT)return false;
            int ix=Mth.floor(x),iz=Mth.floor(z);
            // Never inspect a far chunk or generate terrain for a passer-by.
            if(!level.isPositionEntityTicking(BlockPos.containing(x,70,z)))return false;
            double estimate=resume?position.y:branch==null?Atlas.at(ix,iz).y()+1:RidgePause.expectedY(z);
            var feet=resume&&branch!=null?StreetLifeGround.resume(level,position):gait.probe(level,x,estimate,z);
            // A saved body must be present when a player logs straight back
            // into the scene. This exception is only for the exact old foot
            // position, never a predicted new encounter or an occupied spot.
            boolean reload=resume&&after==0&&elapsed<=40;
            if(feet==null||(reload?near(level,x,z,1):
                    entry==RoadApproach.Entry.NORMAL_VIEW&&StreetLifeGround.visible(level,feet)))return false;
            var uuid=Wayfarer.stableId(level,id);
            if(level.getEntity(uuid)!=null)return false;
            var npc=Wayfarer.create(level,role,id);
            npc.moveTo(feet.x,feet.y,feet.z,spot.yaw(),0);
            if(!level.noCollision(npc)||!level.addFreshEntity(npc))return false;
            npc.setYHeadRot(spot.yaw());npc.setYBodyRot(spot.yaw());
            body=new WeakReference<>(npc);
            gait.stop(npc);
            // A player can approach while the traveller is still unloading.
            // Only count a new crossing, never the same pause after a reload.
            double untilDesk=road.cycle(road.length()-phase);
            if(number<PilgrimWay.COUNT&&!resume&&at.east()&&at.pause()>0&&untilDesk>0&&untilDesk<=rate*travel)
                WhiteSailRelay.arrive(level,npc);
            time=now;phase=projected;east=at.east();next=at.next();
            pause=branch;
            blocked=0;after=0;position=feet;
            if(!resume)shelter=0;
            return true;
        }
    }
}
