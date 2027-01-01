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
    private int count,allowance,addedThisTick;
    private long spoken=-1;
    private UUID witness,batch;
    final WestOnsite battle;
    final WestBypass bypass;
    WestColumn(WestCampaign campaign){c=campaign;battle=new WestOnsite(c,this);bypass=new WestBypass(c);}
    boolean vacant(){return count==0;}
    boolean attended(UUID id){return batch!=null&&batch.equals(id)&&battle.attending();}
    @Override public boolean inCompany(int i){return i>=0&&i<COUNT;}
    RoadFighter fighter(int i){
        var f=inCompany(i)?men[i]:null;
        return f==null||!f.isAlive()||f.isRemoved()?null:f;
    }
    @Override public boolean marching(){return c.phase()!=Phase.WAR;}
    @Override public boolean hostile(RoadFighter f,Entity other){return battle.hostile(f,other);}
    @Override public void report(RoadFighter f){battle.report(f);}
    boolean belongs(RoadFighter f){
        return f!=null&&inCompany(f.sandIndex())&&f==men[f.sandIndex()]&&witness!=null&&witness.equals(f.owner())&&
                batch!=null&&batch.equals(c.batch());
    }
    @Override public void inspect(ServerPlayer p,RoadFighter f){
        if(!belongs(f)||!RoadCompany.present(f,witness,p)||!p.getMainHandItem().isEmpty()||
                p.distanceToSqr(f)>4.5*4.5||!p.hasLineOfSight(f)||c.phase()==Phase.IDLE)return;
        long now=p.level().getGameTime();
        if(spoken>now)return;
        spoken=now+8;
        int i=f.sandIndex();
        if(c.fight()!=null){battle.inspect(p,i,now);return;}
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
            battle.report(f);
            f.standDownBow();
            if(!f.isRemoved())f.discard();
            men[i]=null;count--;
        }
        next[i]=0;
    }
    void clear(){
        bypass.clear();
        clearLine();
    }
    private void clearLine(){
        if(witness==null&&batch==null)return;
        for(int i=0;i<COUNT;i++)drop(i);
        battle.reset();witness=batch=null;spoken=-1;allowance=0;
    }
    private boolean add(ServerLevel l,int i,Vec3 at){
        if(!l.isPositionEntityTicking(BlockPos.containing(at)))return false;
        int side=SandFront.side(i);
        var w=c.fight();
        var f=RoadFighter.spawnSand(l,batch,witness,i,at,side==1?-90:90,
                w==null?20:w.hp(i),w==null?null:w.effort(i),this,w==null?0:w.spent(i));
        if(f==null)return false;
        if(i%6==0||i%6==3)f.gear(1);
        var name=SandColors.name(side);
        f.setCustomName(captain(i)?msg("captain",name):standard(i)?msg("banner",name):
                SandFront.bow(i)?SandColors.msg(side==1?"wheatBow":"copperBow"):msg("rearguard",name));
        if(captain(i))f.setCustomNameVisible(true);
        men[i]=f;count++;addedThisTick++;
        return true;
    }
    private boolean restore(ServerLevel l,int i,Vec3 at){
        // Re-enter a real roster close to its last feet. The witness,
        // corpses and other companies may now occupy the saved spot.
        for(int n=0;n<=16;n++){
            int k=(n-1)&7,r=(n+7)/8;
            int x=(k==0||k==4||k==6?-1:k==1||k==5||k==7?1:0)*r;
            int z=(k==2||k==4||k==5?-1:k==3||k==6||k==7?1:0)*r;
            var hint=at.add(x,0,z);
            if(!l.isPositionEntityTicking(BlockPos.containing(hint)))continue;
            var v=StreetLifeGround.footing(l,hint.x,hint.y,hint.z);
            if(v==null)v=StreetLifeGround.footing(l,hint.x,hint.y-1,hint.z);
            if(WestMelee.inside(v)&&add(l,i,v))return true;
        }
        return false;
    }
    private void clash(ServerLevel l,ServerPlayer p,long now){
        var w=c.fight();
        int added=0;
        boolean full=true;
        for(int i=0;i<COUNT;i++){
            var f=men[i];
            if(w.hp(i)<=0){
                // Let vanilla finish its death animation.
                if(f!=null&&(f.isRemoved()||f.isAlive()))drop(i);
                continue;
            }
            if(f!=null&&(!RoadCompany.present(f,witness,p)||l.getEntity(f.getUUID())!=f||
                    !l.isPositionEntityTicking(f.blockPosition()))){
                drop(i);next[i]=now+4;f=null;
            }
            if(f!=null)continue;
            if(added>=ADD_LIMIT||allowance<=0||next[i]>now){full=false;continue;}
            var at=w.feet(i);
            if(!restore(l,i,at==null?WestMelee.post(i):at)){
                next[i]=now+5;full=false;continue;
            }
            allowance--;added++;
        }
        battle.turn(l,p,now,full);
    }
    void update(ServerLevel l,ServerPlayer p,long now){
        addedThisTick=0;
        updateLine(l,p,now);
        // The two armies get first claim on body slots and additions. The
        // north trail runs beyond the field's exit radius on either end.
        bypass.update(l,p,now,addedThisTick);
    }
    private void updateLine(ServerLevel l,ServerPlayer p,long now){
        boolean site=c.fight()!=null&&c.phase()!=Phase.MARCH;
        if(c.fight()!=null)battle.outside(p);
        if(site&&(c.phase()==Phase.IDLE||p.distanceToSqr(WestRoute.CENTER)>(count==0?ENTER*ENTER:LEAVE*LEAVE))){
            clearLine();return;
        }
        if(c.started()<0||now<c.started()||!near(p.getX(),p.getZ())){clearLine();return;}
        if(batch!=null&&(!batch.equals(c.batch())||!witness.equals(p.getUUID())))clearLine();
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
        if(site){clash(l,p,now);return;}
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
            if(c.plan()!=Plan.BATTLE&&age>=WestRoute.roadEnd(c.plan())&&f.position().distanceToSqr(
                    WestRoute.at(i,c.plan(),WestRoute.duration(c.plan())))<.4*.4){
                f.holdSand(WestRoute.facing(i));
            }else f.order(p,WestRoute.goal(i,c.plan(),age,f.position()),null,false);
        }
    }
    static boolean near(double x,double z){
        return x>=11240&&x<=11690&&z>=7900&&z<=8120;
    }
}
