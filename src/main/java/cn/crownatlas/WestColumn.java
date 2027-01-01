package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.WestRoute.Plan;

/** Short real steps around the witness. No cross-country search and no
 * need to materialize the rear of a column on a different road. */
final class WestColumn implements LineCommand {
    static final int ENTER=66,LEAVE=81,ADD_LIMIT=4,ROAD_BUDGET=32;
    private final WestCampaign c;
    private final RoadFighter[] men=new RoadFighter[COUNT];
    private final long[] next=new long[COUNT];
    private int count,allowance;
    private long spoken=-1;
    private UUID witness,batch;
    WestColumn(WestCampaign campaign){c=campaign;}
    @Override public boolean inCompany(int i){return i>=0&&i<COUNT;}
    RoadFighter fighter(int i){
        var f=inCompany(i)?men[i]:null;
        return f==null||!f.isAlive()||f.isRemoved()?null:f;
    }
    @Override public boolean marching(){return true;}
    @Override public boolean hostile(RoadFighter f,Entity other){return false;}
    @Override public void report(RoadFighter f){}
    private boolean belongs(RoadFighter f){
        return f!=null&&f==fighter(f.sandIndex())&&witness!=null&&witness.equals(f.owner())&&
                batch!=null&&batch.equals(c.batch());
    }
    @Override public void inspect(ServerPlayer p,RoadFighter f){
        if(!belongs(f)||!RoadCompany.present(f,witness,p)||!p.getMainHandItem().isEmpty()||
                p.distanceToSqr(f)>4.5*4.5||!p.hasLineOfSight(f)||c.phase()==Phase.IDLE)return;
        long now=p.level().getGameTime();
        if(spoken>now)return;
        spoken=now+8;
        int i=f.sandIndex();
        if(captain(i)&&c.meet(p.getUUID())){
            int side=SandFront.side(i);
            if(c.phase()==Phase.REST){
                p.sendSystemMessage(msg("camp",SandColors.name(side),Waystation.town(side==1?134:123)));
                return;
            }
            p.sendSystemMessage(msg(c.plan()==Plan.DETOUR&&side==1?"detour":"officer",
                    SandColors.name(side),COUNT/2,Waystation.town(side==1?134:123)));
            if(c.plan()==Plan.DETOUR&&side==1)p.sendSystemMessage(msg("hub"));
        }else p.sendSystemMessage(msg(c.phase()==Phase.REST?"campLine":"soldier"));
    }
    static boolean captain(int i){return i==0||i==3;}
    static boolean standard(int i){return i==1||i==5;}
    static int room(int earlier,int local){
        return Math.max(0,Math.min(COUNT-local,ROAD_BUDGET-earlier));
    }
    private void drop(int i){
        var f=men[i];
        if(f!=null){
            f.standDownBow();
            if(!f.isRemoved())f.discard();
            men[i]=null;count--;
        }
        next[i]=0;
    }
    void clear(){
        if(witness==null&&batch==null)return;
        for(int i=0;i<COUNT;i++)drop(i);
        witness=batch=null;spoken=-1;allowance=0;
    }
    private boolean add(ServerLevel l,int i,Vec3 at){
        if(!l.isPositionEntityTicking(BlockPos.containing(at)))return false;
        int side=SandFront.side(i);
        var f=RoadFighter.spawnSand(l,batch,witness,i,at,side==1?-90:90,20,null,this,0);
        if(f==null)return false;
        if(i%6==0||i%6==3)f.gear(1);
        var name=SandColors.name(side);
        f.setCustomName(captain(i)?msg("captain",name):standard(i)?msg("banner",name):
                SandFront.bow(i)?SandColors.msg(side==1?"wheatBow":"copperBow"):msg("rearguard",name));
        if(captain(i))f.setCustomNameVisible(true);
        men[i]=f;count++;
        return true;
    }
    void update(ServerLevel l,ServerPlayer p,long now){
        if(c.started()<0||now<c.started()||!near(p.getX(),p.getZ())){clear();return;}
        if(batch!=null&&(!batch.equals(c.batch())||!witness.equals(p.getUUID())))clear();
        boolean march=c.phase()!=Phase.IDLE;
        if(!march&&count==0)return;
        if(batch==null){
            batch=c.batch();witness=p.getUUID();
        }
        // Shared budget includes hired troops, other formations and road
        // guards in the same area. Releasing a far unit never kills it.
        if(march&&now%10==0){
            int nearby=l.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(LEAVE),
                    RoadFighter::isAlive).size();
            allowance=room(nearby,count);
        }
        int age=(int)Math.min(now-c.started(),WestRoute.duration(c.plan()));
        int added=0;
        for(int i=0;i<COUNT;i++){
            var f=men[i];
            if(f!=null&&(!RoadCompany.present(f,witness,p)||l.getEntity(f.getUUID())!=f||
                    p.distanceToSqr(f)>LEAVE*LEAVE||!l.isPositionEntityTicking(f.blockPosition()))){
                drop(i);next[i]=now+8;continue;
            }
            if(!march){
                if(f!=null){
                    if(p.distanceToSqr(f)>35*35&&!StreetLifeGround.visible(l,f.position()))drop(i);
                    else f.holdSand(WestRoute.facing(i));
                }
                continue;
            }
            if(f==null){
                if(next[i]>now||added>=ADD_LIMIT||allowance<=0)continue;
                var aim=WestRoute.at(i,c.plan(),age);
                if(p.distanceToSqr(aim)>ENTER*ENTER){
                    next[i]=now+5;continue;
                }
                if(!add(l,i,aim)){next[i]=now+6;continue;}
                f=men[i];allowance--;added++;
            }
            if(age>=WestRoute.roadEnd(c.plan())&&f.position().distanceToSqr(
                    WestRoute.at(i,c.plan(),WestRoute.duration(c.plan())))<.4*.4){
                f.holdSand(WestRoute.facing(i));
            }else f.order(p,WestRoute.goal(i,c.plan(),age,f.position()),null,false);
        }
    }
    static boolean near(double x,double z){
        return x>=11240&&x<=11690&&z>=7900&&z<=8120;
    }
}
