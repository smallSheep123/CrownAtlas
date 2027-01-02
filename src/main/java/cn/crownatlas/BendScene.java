package cn.crownatlas;

import java.util.Arrays;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.BendJourney.*;
import static cn.crownatlas.Waystation.msg;

/** Short visible segment on the outside of the bend. No tickets or scans
 * for combatants. Physical strikes and the distant resolver never overlap. */
final class BendScene implements LineCommand {
    static final int GUARD=6, RAID=7;
    private final BendJourney run;
    private final Mob[] bodies=new Mob[SIZE];
    private final long[] retry=new long[SIZE];
    private UUID observer,roster,offered;
    private long expires,speech;
    private boolean hinted,announced,assembled,aidHint;
    // Scope of exactly one direct, native hurt call. A refused hit never signs up.
    private RoadFighter opening;
    private int challenged=-1;
    private long respondUntil;
    BendScene(BendJourney run){this.run=run;}
    static int banner(int i){return i<PACK?GUARD:RAID;}
    static boolean near(ServerPlayer p){
        return p.getX()>10948&&p.getX()<11238&&p.getZ()>7990&&p.getZ()<8292;
    }
    Mob body(int i){return bodies[i];}
    @Override public boolean marching(){return true;}
    @Override public boolean inCompany(int i){return i>=0&&i<SIZE&&i!=PACK;}
    private boolean belongs(RoadFighter f){
        return inCompany(f.slot())&&bodies[f.slot()]==f&&run.batch().equals(f.run())&&
                f.owner().equals(observer)&&run.hp(f.slot())>0;
    }
    private boolean available(ServerPlayer p){
        return p.getUUID().equals(observer)&&assembled&&BendAid.live(run,p.level().getGameTime())&&
                BendAid.inside(p.position())&&BendAid.available(p);
    }
    boolean defending(ServerPlayer p){
        return (opening!=null||BendAid.helped(p,run))&&available(p);
    }
    boolean begin(ServerPlayer p,RoadFighter f){
        if(opening!=null||!available(p)||!belongs(f)||!RoadCompany.present(f,observer,p)||
                !BendRoad.field(p.position())||!BendRoad.field(f.position()))return false;
        var state=BendAid.state(p,run);
        if(!BendAid.admits(state,f.slot(),BendAid.blade(p),BendAid.close(p,f)))return false;
        if(state==BendAid.State.OPEN)opening=f;
        return true;
    }
    void finish(ServerPlayer p,RoadFighter f,boolean hurt,float before){
        boolean first=opening==f;opening=null;
        if(!hurt||f.getHealth()>=before||!p.isAlive())return;
        long now=p.level().getGameTime();
        if(first&&BendAid.engage(p.getPersistentData(),p.getUUID(),run,now,true,before,f.getHealth()))
            p.displayClientMessage(msg("bend.help"),false);
        challenged=f.slot();respondUntil=now+70;
    }
    @Override public boolean hostile(RoadFighter f,Entity target){
        if(!assembled||!BendAid.live(run,f.level().getGameTime())||!belongs(f)||!BendRoad.field(f.position()))return false;
        if(target instanceof ServerPlayer p)return f.slot()>PACK&&BendRoad.field(p.position())&&
                (opening==f||BendAid.helped(p,run))&&available(p);
        return target instanceof RoadFighter foe&&belongs(foe)&&banner(f.slot())!=banner(foe.slot())&&
                BendRoad.field(foe.position());
    }
    @Override public void report(RoadFighter f){
        if(belongs(f))run.hit(f.slot(),f.getHealth(),f.level().getGameTime());
    }
    private String status(){
        return switch(run.result()){
            case LOSS->"loss";case WIN->"win";case SAFE->"safe";case HOLD->"hold";
            default->run.warned()?"warn":"late";
        };
    }
    @Override public void inspect(ServerPlayer p,RoadFighter guard){
        long now=p.level().getGameTime();
        if(!belongs(guard)||guard.slot()>=PACK||!p.getUUID().equals(observer)||!p.isAlive()||
                p.isSpectator()||!p.getMainHandItem().isEmpty()||p.level()!=guard.level()||
                !RoadCamp.single(p.serverLevel())||guard.distanceToSqr(p)>4.5*4.5||
                !guard.hasLineOfSight(p)||!p.hasLineOfSight(guard)||now<speech)return;
        speech=now+8;
        String key;
        if(!run.choice(now))key=status();
        else if(!p.isShiftKeyDown()){
            offered=guard.getUUID();expires=now+200;
            key="offer";
        }else if(!guard.getUUID().equals(offered)||now>expires){
            offered=null;key="hint";
        }else{
            key=run.warn(now)?"warn":"late";offered=null;speech=now+40;
        }
        p.displayClientMessage(msg("bend."+key),false);
    }
    private void signal(ServerPlayer p,long now){
        if(now%10!=0)return;
        if(!aidHint&&assembled&&BendAid.live(run,now)&&BendAid.state(p,run)==BendAid.State.OPEN&&BendAid.available(p)){
            for(int i=PACK+1;i<SIZE;i++){
                var actor=bodies[i];
                if(actor!=null&&actor.isAlive()&&p.distanceToSqr(actor)<=18*18&&p.hasLineOfSight(actor)&&
                        p.getLookAngle().dot(actor.getEyePosition().subtract(p.getEyePosition()).normalize())>.5){
                    aidHint=true;p.displayClientMessage(msg("bend.aid"),true);break;
                }
            }
        }
        boolean hint=run.choice(now);
        if(hint?hinted:run.ended()<0||announced)return;
        for(int i=0;i<(hint?2:SIZE);i++){
            var actor=bodies[i];
            if(actor==null||!actor.isAlive()||p.distanceToSqr(actor)>(hint?22*22:44*44)||!p.hasLineOfSight(actor))continue;
            if(hint){
                if(p.getVehicle() instanceof CoachEntity)return;
                hinted=true;
                p.displayClientMessage(msg("bend.hint"),true);
            }else{
                announced=true;
                p.displayClientMessage(msg("bend."+status()),false);
            }
            return;
        }
    }
    void clear(){
        if(observer==null)return;
        for(var mob:bodies)if(mob!=null&&!mob.isRemoved())mob.discard();
        Arrays.fill(bodies,null);Arrays.fill(retry,0);
        observer=offered=null;assembled=false;opening=null;challenged=-1;
    }
    private Mob stage(ServerLevel l,ServerPlayer p,int i,Vec3 pos){
        if(!l.isPositionEntityTicking(BlockPos.containing(pos)))return null;
        // An estimated cell and the actual corner under a loaded hoof can
        // be half a stair apart. The normal road body checks still apply.
        var at=i==PACK?StreetLifeGround.laden(l,pos.x,pos.y,pos.z):StreetLifeGround.footing(l,pos.x,pos.y,pos.z);
        if(at==null)return null;
        if(i==PACK){
            var mule=RoadMule.spawn(l,roster,p.getUUID(),at,-142,run.hp(i));
            if(mule!=null)mule.accompany();
            return mule;
        }
        var f=RoadFighter.spawnBend(l,run,p.getUUID(),i,at);
        if(f!=null){
            f.setCustomName(msg(i<PACK?"bend.guard":"bend.raider"));
            f.setCustomNameVisible(i==0||i==3);
        }
        return f;
    }
    private void populate(ServerLevel l,ServerPlayer p,long now){
        int budget=2;
        for(int i=0;i<SIZE;i++){
            var mob=bodies[i];
            if(mob!=null){
                if(!mob.isRemoved()&&mob.distanceToSqr(p)<=96*96&&
                        l.isPositionEntityTicking(mob.blockPosition()))continue;
                if(!mob.isRemoved())mob.discard();
                bodies[i]=null;
            }
            if(budget==0||run.hp(i)<=0||now<retry[i])continue;
            retry[i]=now+10;
            var pos=run.placement(i,now);
            double d=p.distanceToSqr(pos);
            if(d>84*84||!l.isPositionEntityTicking(BlockPos.containing(pos)))continue;
            boolean returning=run.returning(i,now);
            if(d<20*20&&!returning&&StreetLifeGround.visible(l,pos))continue;
            // Only a returning body crowded at the instant of saving may
            // try the immediately adjoining step. Never move a live entity.
            mob=stage(l,p,i,pos);
            if(mob==null&&returning){
                double r=i==PACK?1.25:.78;
                for(int j=0;j<4&&mob==null;j++)
                    mob=stage(l,p,i,pos.add(j==0?r:j==1?-r:0,0,j==2?r:j==3?-r:0));
            }
            if(mob!=null){bodies[i]=mob;budget--;}
        }
    }
    private boolean contact(){
        if(run.opened()>=0||run.ended()>=0)return false;
        for(int i=0;i<2;i++){
            var guard=bodies[i];
            if(guard==null||!BendRoad.field(guard.position()))continue;
            for(int j=3;j<SIZE;j++){
                var band=bodies[j];
                if(band!=null&&guard.distanceToSqr(band)<=7.8*7.8&&guard.hasLineOfSight(band))return true;
            }
        }
        return false;
    }
    private boolean passed(){
        if(!run.warned())return false;
        for(int i=0;i<=PACK;i++)if(bodies[i]==null||BendRoad.mile(bodies[i].position())<1826)return false;
        return true;
    }
    private LivingEntity foe(RoadFighter f,ServerPlayer p,long now){
        RoadFighter nearest=null;
        double best=Double.MAX_VALUE;
        for(var member:bodies){
            if(!(member instanceof RoadFighter other)||!other.isAlive()||!hostile(f,other))continue;
            double d=f.distanceToSqr(other);
            if(d<best&&f.hasLineOfSight(other)){nearest=other;best=d;}
        }
        if(hostile(f,p)&&f.hasLineOfSight(p)){
            double d=f.distanceToSqr(p);
            if(d<best||f.slot()==challenged&&now<=respondUntil&&d<=9*9)return p;
        }
        return nearest;
    }
    void update(ServerLevel l,ServerPlayer p,long now){
        if(!p.getUUID().equals(observer))clear();
        boolean empty=true;
        for(var actor:bodies)if(actor!=null&&actor.isAlive()&&!actor.isRemoved()){empty=false;break;}
        if(empty){
            if(run.batch()==null||!run.recent(PACK,now))run.away(now);
            if(!run.batch().equals(roster)){
                roster=run.batch();hinted=announced=aidHint=false;offered=null;challenged=-1;
                Arrays.fill(retry,0);
            }
            observer=p.getUUID();
        }
        populate(l,p,now);
        if(empty){
            boolean present=false;
            for(var actor:bodies)if(actor!=null&&actor.isAlive()){present=true;break;}
            if(!present)return;
        }
        assembled=true;
        for(int i=0;i<SIZE;i++)if(run.hp(i)>0&&(bodies[i]==null||!bodies[i].isAlive()))assembled=false;
        if(BendAid.live(run,now)&&BendAid.helped(p,run))BendAid.withdraw(p,run);
        run.nearby(now,assembled&&contact(),assembled&&passed());
        boolean defending=defending(p);
        for(int i=0;i<SIZE;i++){
            if(run.hp(i)<=0)continue;
            var body=bodies[i];
            if(body==null||!body.isAlive())continue;
            var target=BendRoad.goal(run,i,now,body.position());
            if(body instanceof RoadMule mule){
                mule.order(p,target,false);
                run.record(i,mule.position(),null,now);
            }else if(body instanceof RoadFighter f){
                f.gateEnemy(defending&&i>PACK);
                f.order(p,target,foe(f,p,now),run.ended()>=0&&run.opened()>=0);
                run.record(i,f.position(),f.effort(),now);
            }
        }
        signal(p,now);
    }
}
