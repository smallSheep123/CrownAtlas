package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestCampaign.msg;
import static cn.crownatlas.WestRoute.Plan;

/** River Oath escorts from the Spindle road. They borrow the measured
 * north track, never a combat slot, engagement, contact or pay record. */
final class WestBypass implements LineCommand {
    static final int BANNER=5,SIZE=5;
    private static final int[] TRACK={0,1,2,6,7};
    private static final int HEAD_START=220;
    private final WestCampaign c;
    private final RoadFighter[] file=new RoadFighter[SIZE];
    private final long[] retry=new long[SIZE];
    private UUID batch,owner,run,asked;
    private long nextSpeech;
    WestBypass(WestCampaign campaign){c=campaign;}

    static UUID identity(UUID batch){
        return UUID.nameUUIDFromBytes((batch+"/west/river").getBytes(StandardCharsets.UTF_8));
    }
    static int age(WestCampaign c,long now){
        var w=c.fight();
        if(c.locked()||c.plan()!=Plan.BATTLE||w==null||c.phase()==WestCampaign.Phase.IDLE||
                now<w.opened()-HEAD_START)return -1;
        return (int)Math.min(now-(w.opened()-HEAD_START),WestRoute.duration(Plan.DETOUR));
    }
    static Vec3 at(int i,WestCampaign c,long now){
        int age=age(c,now);
        return i<0||i>=SIZE||age<0?null:WestRoute.at(TRACK[i],Plan.DETOUR,age);
    }
    // Hold room for every not-yet-visible soldier of BOTH armies, even
    // if the north trail enters the witness's bubble before the field.
    static int room(int outside,int here,int added){
        int spare=WestColumn.ROAD_BUDGET-WestCampaign.COUNT-outside;
        return Math.max(0,Math.min(Math.min(SIZE-here,spare),WestColumn.ADD_LIMIT-added));
    }
    @Override public boolean inCompany(int i){return i>=0&&i<SIZE;}
    @Override public boolean marching(){return true;}
    @Override public boolean hostile(RoadFighter f,Entity other){return false;}
    @Override public void report(RoadFighter f){}
    RoadFighter fighter(int i){
        var f=inCompany(i)?file[i]:null;
        return f==null||!f.isAlive()||f.isRemoved()?null:f;
    }
    boolean asked(UUID who){return who!=null&&who.equals(asked);}
    @Override public void inspect(ServerPlayer p,RoadFighter f){
        if(f==null||fighter(f.sandIndex())!=f||!RoadCompany.present(f,owner,p)||
                !p.getMainHandItem().isEmpty()||p.distanceToSqr(f)>4.5*4.5||!p.hasLineOfSight(f)||
                batch==null||!batch.equals(c.batch())||p.serverLevel().getEntity(f.getUUID())!=f)return;
        long now=p.level().getGameTime();
        if(now<nextSpeech||age(c,now)<0)return;
        nextSpeech=now+8;
        if(f.sandIndex()!=0){p.sendSystemMessage(msg("bypass.follow"));return;}
        asked=p.getUUID();
        var report=c.fight().ended()>0?c.result():msg(c.phase()==WestCampaign.Phase.WAR?"live":"notice");
        p.sendSystemMessage(msg("bypass.guide",report,Waystation.town(134)));
    }
    private void drop(int i){
        if(file[i]!=null&&!file[i].isRemoved())file[i].discard();
        file[i]=null;retry[i]=0;
    }
    void clear(){
        if(batch==null)return;
        for(int i=0;i<SIZE;i++)drop(i);
        batch=owner=run=asked=null;nextSpeech=0;
    }
    private RoadFighter add(ServerLevel l,int i,Vec3 point){
        if(!l.isPositionEntityTicking(BlockPos.containing(point)))return null;
        var f=RoadFighter.spawnBypass(l,run,owner,i,point,this);
        if(f==null)return null;
        if(i==0)f.gear(1);
        f.setCustomName(msg(i==0?"captain":"bypass.guard",Waystation.msg(RealmAtlas.RIVER.key)));
        if(i==0)f.setCustomNameVisible(true);
        file[i]=f;
        return f;
    }
    void update(ServerLevel l,ServerPlayer p,long now,int added){
        if(batch!=null&&(!batch.equals(c.batch())||!owner.equals(p.getUUID())))clear();
        int t=age(c,now);
        if(!WestColumn.near(p.getX(),p.getZ())||c.fight()==null){clear();return;}
        if(batch==null){
            if(t<0)return;
            batch=c.batch();owner=p.getUUID();run=identity(batch);
        }
        int have=0;
        for(int i=0;i<SIZE;i++){
            var f=file[i];if(f==null)continue;
            if(!RoadCompany.present(f,owner,p)||l.getEntity(f.getUUID())!=f||
                    p.distanceToSqr(f)>WestColumn.LEAVE*WestColumn.LEAVE||
                    !l.isPositionEntityTicking(f.blockPosition())){
                drop(i);retry[i]=now+8;
            }else have++;
        }
        if(t<0&&have==0){clear();return;}
        int allowed=-1;
        for(int i=0;i<SIZE;i++){
            int route=TRACK[i];
            var f=file[i];
            if(f==null){
                if(t<0||now<retry[i]||added>=WestColumn.ADD_LIMIT)continue;
                var point=WestRoute.at(route,Plan.DETOUR,t);
                if(p.distanceToSqr(point)>WestColumn.ENTER*WestColumn.ENTER){retry[i]=now+5;continue;}
                if(allowed<0){
                    int outside=l.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(WestColumn.LEAVE),
                            body->body.isAlive()&&!c.scene.belongs(body)).size();
                    allowed=room(outside,have,added);
                }
                if(allowed==0){retry[i]=now+10;continue;}
                f=add(l,i,point);
                if(f==null){retry[i]=now+6;continue;}
                allowed--;
            }
            if(t<0||t>=WestRoute.roadEnd(Plan.DETOUR)&&f.distanceToSqr(
                    WestRoute.at(route,Plan.DETOUR,WestRoute.duration(Plan.DETOUR)))<.16){
                f.holdSand(WestRoute.facing(route));
            }else f.order(p,WestRoute.goal(route,Plan.DETOUR,t,f.position()),null,false);
        }
    }
}
