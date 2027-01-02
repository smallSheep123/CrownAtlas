package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.WestRoute.Plan;

/** Only the bodies a witness actually had at the end of an ordinary
 * crossing. Their roster and orders never become the incoming battle's.
 * These soldiers do not fight, issue offers, pay out or repopulate. */
final class WestCamp implements LineCommand {
    private final WestCampaign c;
    private final Vec3[] feet=new Vec3[COUNT];
    private final RoadFighter[] men=new RoadFighter[COUNT];
    private UUID owner,batch;
    private long departure,called,nextSpeech,retry;
    private Plan old;
    private int saved,live;

    WestCamp(WestCampaign c){this.c=c;}
    UUID batch(){return batch;}
    int count(){return saved;}
    RoadFighter fighter(int i){return inCompany(i)?men[i]:null;}
    @Override public boolean inCompany(int i){return i>=0&&i<COUNT&&feet[i]!=null;}
    @Override public boolean marching(){return true;}
    @Override public boolean hostile(RoadFighter f,Entity other){return false;}
    @Override public void report(RoadFighter f){}
    @Override public void inspect(ServerPlayer p,RoadFighter f){
        var level=p.serverLevel();
        if(f==null||fighter(f.sandIndex())!=f||!RoadCompany.present(f,owner,p)||
                level.getEntity(f.getUUID())!=f||!p.getMainHandItem().isEmpty()||p.distanceToSqr(f)>4.5*4.5||
                !p.hasLineOfSight(f)||level.getGameTime()<nextSpeech)return;
        nextSpeech=level.getGameTime()+8;
        WestColumn.replyAtCamp(p,f.sandIndex());
    }

    static boolean ordinary(long start,Plan plan,long signal){
        return start>=FIRST&&(start-FIRST)%PERIOD==0&&(plan==Plan.DETOUR||plan==Plan.PASS)&&
                signal>=start&&signal-start>=WestRoute.duration(plan)+80&&signal-start<PERIOD;
    }
    static boolean ready(WestCampaign c,long signal){
        return !c.locked()&&c.guide()==null&&c.fight()==null&&(c.phase()==Phase.REST||c.phase()==Phase.IDLE)&&
                ordinary(c.started(),c.plan(),signal);
    }
    // Preflight before touching either roster. No soldier is discarded or
    // given another UUID, faction, slot, weapon, position or health.
    boolean take(RoadFighter[] line,UUID witness,long signal,long speech){
        if(saved!=0||!ready(c,signal)||witness==null)return false;
        for(int i=0;i<COUNT;i++){
            var f=line[i];
            if(f!=null&&(!c.scene.belongs(f)||!f.isAlive()||f.isRemoved()||!witness.equals(f.owner())||
                    f.sandIndex()!=i||!SandFront.group(c.batch(),i).equals(f.run())))return false;
        }
        for(int i=0;i<COUNT;i++){
            var f=line[i];if(f==null)continue;
            f.restAtCamp(c.scene,this);
            feet[i]=f.position();men[i]=f;line[i]=null;saved++;
        }
        if(saved==0)return false;
        live=saved;departure=c.started();old=c.plan();batch=c.batch();owner=witness;called=signal;
        nextSpeech=speech;retry=0;
        return true;
    }

    /** The save data survives a single-player disconnect. Leaving sight
     * actually forgets the slot; coming back is not a new deployment. */
    void clearBodies(){
        if(live==0)return;
        for(int i=0;i<COUNT;i++)drop(i);
        retry=nextSpeech=0;
    }
    private void drop(int i){
        var f=men[i];
        if(f!=null){if(!f.isRemoved())f.discard();men[i]=null;live--;}
    }
    // Drop the saved slot together with the physical one; a later retry
    // or reload cannot recreate a patrol that is already out of sight.
    void forget(int i){
        if(!inCompany(i))return;
        drop(i);feet[i]=null;saved--;c.setDirty();
        if(saved==0){batch=owner=null;old=null;nextSpeech=retry=0;}
    }
    static boolean left(double squared,boolean visible){
        return squared>WestColumn.LEAVE*WestColumn.LEAVE||squared>35*35&&!visible;
    }
    void hold(ServerLevel l,ServerPlayer p,long now){
        if(saved==0)return;
        for(int i=0;i<COUNT;i++){
            if(feet[i]==null)continue;
            var f=men[i];var at=f==null?feet[i]:f.position();
            double d=p.distanceToSqr(at);
            // Check each sight line at most every eight ticks. A player at
            // the camp never needs an occlusion ray, even after reloading.
            boolean visible=d<=35*35||d>WestColumn.LEAVE*WestColumn.LEAVE||
                    (now+i)%8!=0||StreetLifeGround.visible(l,at);
            if(!owner.equals(p.getUUID())||left(d,visible)){forget(i);continue;}
            if(f==null)continue;
            if(!RoadCompany.present(f,owner,p)||l.getEntity(f.getUUID())!=f||
                    !l.isPositionEntityTicking(f.blockPosition())){forget(i);continue;}
            f.holdSand(WestRoute.facing(i));
        }
    }

    // The active column gets first use of the tick's four admissions.
    // Only a reload can leave an occupied spot with no transient body.
    static int room(int nearby,int added){
        return Math.max(0,Math.min(WestColumn.ROAD_BUDGET-nearby,WestColumn.ADD_LIMIT-added));
    }
    int restore(ServerLevel l,ServerPlayer p,long now,int added){
        if(saved==live||now<retry||added>=WestColumn.ADD_LIMIT)return 0;
        int nearby=l.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(WestColumn.LEAVE),
                RoadFighter::isAlive).size();
        int limit=room(nearby,added),made=0;
        for(int i=0;i<COUNT&&made<limit;i++){
            var at=feet[i];
            if(at==null||men[i]!=null||!l.isPositionEntityTicking(BlockPos.containing(at)))continue;
            var f=RoadFighter.spawnSand(l,batch,owner,i,at,WestRoute.facing(i),20,null,this,0);
            if(f==null)continue;
            if(i%6==0||i%6==3)f.gear(1);
            WestColumn.label(f,i,WestColumn.standard(i));
            if(WestColumn.captain(i))f.setCustomNameVisible(true);
            men[i]=f;live++;made++;
            f.holdSand(WestRoute.facing(i));
        }
        retry=now+(made==0?6:1);
        return made;
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putLong("departure",departure);t.putLong("called",called);t.putString("order",old.name());
        t.putUUID("batch",batch);t.putUUID("owner",owner);
        var slots=new ListTag();
        for(int i=0;i<COUNT;i++)if(feet[i]!=null){
            var at=feet[i];var row=new CompoundTag();
            row.putInt("slot",i);row.putDouble("x",at.x);row.putDouble("y",at.y);row.putDouble("z",at.z);
            slots.add(row);
        }
        t.put("slots",slots);return t;
    }
    void read(CompoundTag t){
        departure=t.getLong("departure");called=t.getLong("called");old=Plan.valueOf(t.getString("order"));
        batch=t.getUUID("batch");owner=t.getUUID("owner");
        // An observer may have stayed at the same post beyond the next
        // regular departure. Never reinterpret those bodies as that order.
        if(!ordinary(departure,old,called)||called>c.started()||
                (called==c.started()?c.fight()==null:c.started()-departure<PERIOD)||
                !battleId(c.world(),departure).equals(batch)||owner.equals(new UUID(0,0)))
            throw new IllegalArgumentException("wrong retiring patrol");
        ListTag slots=t.getList("slots",Tag.TAG_COMPOUND);
        if(slots.isEmpty()||slots.size()>COUNT)throw new IllegalArgumentException("empty or oversized camp");
        for(int n=0;n<slots.size();n++){
            var row=slots.getCompound(n);int i=row.getInt("slot");
            var at=new Vec3(row.getDouble("x"),row.getDouble("y"),row.getDouble("z"));
            if(i<0||i>=COUNT||feet[i]!=null||!RoadFooting.finite(at)||at.x<11326||at.x>11586||
                    at.y<56||at.y>106||at.z<7974||at.z>8037)
                throw new IllegalArgumentException("bad resting soldier");
            for(var point:feet)if(point!=null&&point.distanceToSqr(at)<1e-6)
                throw new IllegalArgumentException("repeated camp position");
            feet[i]=at;saved++;
        }
        if(!t.equals(save()))throw new IllegalArgumentException("bad camp record");
    }
}
