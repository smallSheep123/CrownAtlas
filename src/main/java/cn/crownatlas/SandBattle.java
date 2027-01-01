package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;
import cn.crownatlas.conflict.Conflict.Phase;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandFront.MAX;

/** A single witness can bring the two armies into the world. The only durable
 * roster is SandFront. Four or eight six-slot companies give each body its own identity
 * without sharing an escort, watch, player regiment or toll-gate encounter. */
final class SandBattle implements LineCommand {
    private static final int NOTICE=88,ENTER=60,LEAVE=72;
    private static final double RANGE=RoadMelee.PURSUIT*RoadMelee.PURSUIT;
    private static final int[] DX={-1,1,0,0,-1,-1,1,1},DZ={0,0,-1,1,-1,1,-1,1};
    private final SandFront front;
    private final SandAid aid=new SandAid();
    private final RoadFighter[] line=new RoadFighter[MAX];
    private final LivingEntity[] foe=new LivingEntity[MAX];
    private UUID batch,witness;
    private long retry;
    private boolean ready;

    SandBattle(SandFront front){this.front=front;}
    boolean active(){return ready;}
    @Override public boolean inCompany(int i){return front.inCompany(i);}
    private boolean mustering(){return front.phase()==Phase.STANDOFF;}
    RoadFighter fighter(int i){
        var f=inCompany(i)?line[i]:null;
        return f==null||f.isRemoved()?null:f;
    }

    static void tick(ServerLevel level){
        if(level.dimension()!=Level.OVERWORLD||!(level.getChunkSource().getGenerator() instanceof MapGenerator))return;
        var front=SandFront.get(level);
        if(front.locked())return;
        var p=RoadCamp.single(level)?level.players().get(0):null;
        if(p==null||p.isRemoved()||!p.isAlive()||p.isSpectator()||p.hasDisconnected()||VoyageBook.get(level).locked()){
            if(front.scene.batch!=null)front.scene.release();
            return;
        }
        front.scene.advance(level,p,level.getGameTime());
    }
    private boolean belongs(RoadFighter f){
        int i=f.sandIndex();
        return inCompany(i)&&line[i]==f&&batch!=null&&batch.equals(front.batch())&&
                witness.equals(f.owner())&&f.gateSide()==2+SandFront.side(i);
    }
    @Override public void inspect(ServerPlayer p,RoadFighter soldier){
        if(ready&&belongs(soldier)&&witness.equals(p.getUUID()))aid.inspect(front,p,soldier);
    }
    // Called again on every cut and arrow impact, even for a player attack.
    @Override public boolean hostile(RoadFighter f,Entity target){
        if(!ready||!belongs(f)||!SandField.inside(f.position()))return false;
        if(target instanceof ServerPlayer p)
            return witness.equals(p.getUUID())&&!p.isCreative()&&!p.isSpectator()&&
                    SandField.inside(p.position())&&front.opposing(batch,f.sandIndex(),witness);
        return target instanceof RoadFighter other&&belongs(other)&&SandField.inside(other.position())&&
                front.opposing(batch,f.sandIndex(),other.sandIndex());
    }
    // A death, wound or shot must reach the roster in the originating call,
    // before another fighter acts or the witness leaves. Do not recreate a
    // missing actor from full health or treat a chunk unload as a casualty.
    @Override public void report(RoadFighter f){
        if(!belongs(f))return;
        int i=f.sandIndex();
        if(f.arrowsSpent()>front.spent(i))front.shot(batch,i,f.arrowsSpent());
        float raw=f.getHealth();
        if(raw<front.hp(i)&&front.wound(batch,i,raw)&&front.hp(i)>raw){
            // Apply the pad in the same hit, before the attacker checks
            // wages or another soldier acts. A fatal blow never enters.
            f.setHealth(front.hp(i));
            if(f.level() instanceof ServerLevel level&&level.getEntity(witness) instanceof ServerPlayer p){
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF,
                        f.getX(),f.getY()+1.2,f.getZ(),4,.22,.13,.22,0);
                SandWagon.brief(p,front);
            }
        }
        if(front.hp(i)>0)front.remember(batch,i,f.position(),f.effort());
    }
    private void release(){
        aid.clear();
        boolean deployed=ready;
        ready=false;
        for(int i=0;i<MAX;i++){
            var f=line[i];
            if(f!=null){
                if(deployed)report(f);
                f.standDownBow();
                if(!f.isRemoved())f.discard();
            }
            foe[i]=line[i]=null;
        }
        batch=witness=null;
    }
    private boolean complete(ServerLevel level,ServerPlayer p){
        for(int i=0;i<front.count();i++)if(front.hp(i)>0){
            var f=line[i];
            if(f==null||!RoadCompany.present(f,witness,p)||level.getEntity(f.getUUID())!=f||
                    !level.isPositionEntityTicking(f.blockPosition()))return false;
        }
        return true;
    }
    private Vec3 place(ServerLevel level,int i,Vec3[] taken,long now){
        var origin=front.last(i);
        boolean saved=origin!=null;
        if(mustering())origin=SandMarch.arrive(i,now-front.opened(),origin);
        else if(!saved)origin=SandField.post(i);
        var body=RoadCompany.FIGHTER.get().getDimensions();
        // Two men may be almost touching on save, or the witness may now
        // occupy a saved spot. Try only the immediate shoulder of that spot.
        next:for(int n=0;n<=16;n++){
            int k=(n-1)&7,r=(n+7)/8;
            double x=origin.x+DX[k]*r,z=origin.z+DZ[k]*r;
            if(!level.isPositionEntityTicking(BlockPos.containing(x,origin.y,z)))continue;
            var at=StreetLifeGround.footing(level,x,origin.y,z);
            // A blow can lift the saved body above the normal step window.
            if(saved&&at==null)at=StreetLifeGround.footing(level,x,origin.y-1,z);
            if(at==null||!front.deployment(i,at))continue;
            var box=body.makeBoundingBox(at);
            for(int j=0;j<i;j++)if(taken[j]!=null&&box.intersects(body.makeBoundingBox(taken[j])))continue next;
            if(level.getEntitiesOfClass(LivingEntity.class,box,e->e.isAlive()&&!e.isSpectator()).isEmpty())return at;
        }
        return null;
    }
    private static boolean lead(int i){return i%6==0||i%6==3;}
    private void stage(ServerLevel level,ServerPlayer p,long now){
        if(now<retry)return;
        var at=new Vec3[front.count()];
        for(int i=0;i<front.count();i++)if(front.hp(i)>0){
            at[i]=place(level,i,at,now);
            // Never introduce a new formation over the witness's shoulder.
            // A reloaded eyewitness may of course already be among them.
            if(at[i]==null||mustering()&&front.last(i)==null&&p.distanceToSqr(at[i])<35*35&&
                    StreetLifeGround.visible(level,at[i])){retry=now+12;return;}
        }
        batch=front.batch();witness=p.getUUID();
        for(int i=0;i<front.count();i++)if(at[i]!=null){
            boolean wheat=SandFront.side(i)==1;
            var f=RoadFighter.spawnSand(level,batch,witness,i,at[i],wheat?0:180,front.hp(i),
                    front.effort(i),this,front.spent(i));
            if(f==null){release();retry=now+12;return;}
            line[i]=f;
            if(lead(i))f.gear(1);
            f.setCustomName(Component.translatable("journey.crownatlas.sand."+
                    (wheat?"wheat":"copper")+(SandFront.bow(i)?"Bow":"Foot")));
        }
        ready=true;
    }

    private static boolean holds(LivingEntity f){
        return f!=null&&f.isAlive()&&f.onGround()&&!f.isPassenger()&&f.distanceToSqr(SandField.center())<=9;
    }
    private int holder(ServerPlayer p){
        int side=holds(p)&&!p.isCreative()&&witness.equals(p.getUUID())?front.sideOf(witness):0;
        for(int i=0;i<front.count();i++)if(holds(line[i])){
            if(side!=0&&side!=SandFront.side(i))return 0;
            side=SandFront.side(i);
        }
        return side;
    }
    private static boolean seen(ServerPlayer p,RoadFighter f,LivingEntity target){
        return RoadFooting.loaded(p.serverLevel(),f.position(),target.position(),1)&&f.hasLineOfSight(target);
    }
    private LivingEntity target(ServerPlayer p,int i,long now,boolean advance,boolean bow){
        var f=line[i];
        var prior=foe[i];
        // Keep a committed cut aimed at its original opponent. The actual
        // movement controller still checks contact, cover and range per tick.
        if(prior!=null&&prior.isAlive()&&f.distanceToSqr(prior)<=RANGE&&hostile(f,prior)){
            if(f.pose()==Pose.WINDUP||f.pose()==Pose.GUARD)return prior;
        }else prior=null;
        var striker=f.getLastHurtByMob();
        if(striker!=null&&striker.isAlive()&&f.tickCount-f.getLastHurtByMobTimestamp()<12&&
                f.distanceToSqr(striker)<3.5*3.5&&hostile(f,striker))return striker;
        // Six or eight staggered file scans per tick, never a world search. A challenger
        // can close on a reserve before it has been released to charge.
        if((now+i)%(front.relief()?6:4)!=0)return prior;
        double best=advance?RANGE:bow?6.25*6.25:4*4;
        LivingEntity pick=null;
        for(int j=0;j<=front.count();j++){
            LivingEntity other=j==front.count()?p:line[j];
            if(other==null||!other.isAlive()||j<front.count()&&SandFront.side(i)==SandFront.side(j))continue;
            double d=f.distanceToSqr(other);
            if(d>RANGE)continue;
            if(other==prior)d*=.8;
            if(d<best&&hostile(f,other)){best=d;pick=other;}
        }
        // The open strip between shields is the first volley. Do not loose
        // into a friendly back, or ignore somebody already inside that strip.
        if(bow&&f.arrowsSpent()==0&&(pick==null||best>6.25*6.25)){
            var opposite=line[i%6==2?i+2:i-2];
            if(opposite!=null&&opposite.isAlive()&&f.distanceToSqr(opposite)<=RANGE&&
                    hostile(f,opposite)&&seen(p,f,opposite))return opposite;
        }
        return pick!=null&&seen(p,f,pick)?pick:null;
    }
    // The defending officer only sees an actual turning movement. A body
    // in contact or committed to a cut stays with its current opponent.
    private boolean spare(ServerPlayer p,SandFlank plan,int i){
        var f=fighter(i);
        if(f==null||!f.isAlive()||f.pose()==Pose.WINDUP||
                hostile(f,p)&&f.distanceToSqr(p)<=3.5*3.5)return false;
        boolean sight=false;
        for(int j=0;j<front.count();j++){
            var enemy=line[j];
            if(enemy==null||!enemy.isAlive()||SandFront.side(i)==SandFront.side(j))continue;
            if(f.distanceToSqr(enemy)<=3.5*3.5)return false;
            if(!sight&&plan.wing(j)&&plan.exposed(enemy.position())&&hostile(f,enemy)&&seen(p,f,enemy))sight=true;
        }
        return sight;
    }
    private void answer(ServerPlayer p,SandFlank plan,long now){
        if(!plan.pending(now))return;
        for(int i=0;i<12;i++)if(plan.wing(i)){
            var f=fighter(i);
            if(f==null||!f.isAlive()||!plan.exposed(f.position()))continue;
            plan.decide(front,now,j->spare(p,plan,j));
            if(front.reserve.sponsor(p.getUUID(),SandFront.side(i)))
                p.sendSystemMessage(SandColors.msg(plan.guard(now)>=0?"flank.screen":"flank.open"));
            return;
        }
    }
    private LivingEntity flankTarget(ServerPlayer p,SandFlank plan,int i,long now){
        var f=line[i];
        var close=target(p,i,now,false,false);
        if(close!=null&&(f.distanceToSqr(close)<=4*4||f.pose()==Pose.WINDUP||f.pose()==Pose.GUARD))return close;
        if(!plan.canPursue(i,f.position()))return null;
        boolean raid=plan.wing(i);
        if((now+i)%(front.relief()?6:4)!=0){
            return close instanceof RoadFighter prev&&(raid?plan.bowTarget(prev.sandIndex()):
                    plan.wing(prev.sandIndex()))?prev:null;
        }
        RoadFighter pick=null;double best=RANGE;
        for(int j=0;j<front.count();j++){
            if(!(raid?plan.bowTarget(j):plan.wing(j)))continue;
            var other=line[j];
            if(other==null||!other.isAlive())continue;
            double d=f.distanceToSqr(other);
            if(d<best&&hostile(f,other)&&seen(p,f,other)){pick=other;best=d;}
        }
        return pick;
    }
    private void orders(ServerPlayer p,long now){
        boolean war=front.phase()==Phase.WAR;
        long elapsed=war?SandFront.BATTLE-front.remaining(now):0;
        var plan=front.reserve.flank();
        if(plan!=null&&plan.active(front,now))answer(p,plan,now);
        else plan=null;
        for(int n=0;n<front.count();n++){
            int i=(now&1)==0?n:front.count()-1-n;
            var f=line[i];
            if(f==null||!f.isAlive())continue;
            var goal=SandField.post(i);
            f.gateEnemy(war&&!p.isCreative()&&front.opposing(batch,i,witness));
            if(war&&front.reserve.holding(i,now)){
                // Hold the original post under the same combat rules. A
                // local defence must not turn into a chase across the field.
                var close=target(p,i,now,false,false);
                foe[i]=close!=null&&close.distanceToSqr(goal)<=5*5?close:null;
            }else if(plan!=null&&(plan.wing(i)||plan.guard(now)==i)){
                goal=plan.route(i,f.position());
                foe[i]=flankTarget(p,plan,i,now);
            }else if(war){
                // Front shields compress, bows get one clear line, the
                // second rank follows. A nearby attack overrides the wait.
                boolean bow=f.getMainHandItem().is(Items.BOW);
                boolean advance=elapsed>=(lead(i)?82:102)+i/6*2;
                double depth=bow?7.2:advance?0:lead(i)?4:6.5;
                goal=new Vec3(goal.x,goal.y,SandField.center().z+(SandFront.side(i)==1?-depth:depth));
                foe[i]=target(p,i,now,advance,bow);
                // Once their own file clears, the relief companies wheel
                // towards the ford. They still have to walk past the shields.
                if(i>=SandFront.LIMIT&&advance&&elapsed>550&&foe[i]==null){
                    double inset=(i/6-4)*1.25+(i%3)*.8;
                    goal=new Vec3(SandField.center().x+inset,goal.y,goal.z);
                }
            }
            if(!war)goal=SandMarch.order(i,now-front.opened(),f.position());
            if(!war&&Math.hypot(f.getX()-goal.x,f.getZ()-goal.z)<.32)f.holdSand(SandFront.side(i)==1?0:180);
            else f.order(p,goal,foe[i],false);
            // Preserve the exact step on quit. Stationary ranks do not
            // touch the save, and combat keeps its staggered reporting.
            if(war?(now+i)%10==0:!f.position().equals(front.last(i)))report(f);
        }
    }
    private void withdraw(ServerPlayer p,long now){
        for(int i=0;i<front.count();i++){
            var f=line[i];
            if(f==null)continue;
            if(ready){foe[i]=null;f.standDownBow();f.gateEnemy(false);}
            if(!f.isAlive()){line[i]=null;continue;}
            var home=SandField.approach(i);
            if(f.distanceToSqr(home)>.25)f.order(p,home,null,true);
            else if((now+i)%20==0&&!StreetLifeGround.visible(p.serverLevel(),f.position())){
                f.discard();line[i]=null;
            }
        }
        ready=false;
    }
    private void advance(ServerLevel level,ServerPlayer p,long now){
        double distance=p==null?Double.POSITIVE_INFINITY:p.position().subtract(SandField.center()).horizontalDistanceSqr();
        boolean near=distance<=NOTICE*NOTICE;
        var phase=front.phase();
        if(phase==Phase.PEACE&&!near&&batch==null&&now<front.musterAt())return;
        // Settle the preceding interval before changing authority. A player
        // first seeing a remote skirmish does not erase its previous blows.
        boolean local=ready&&batch.equals(front.batch());
        boolean decide=local&&phase==Phase.WAR&&front.remaining(now)==0;
        front.campaign(now,near,local,decide?holder(p):0);
        if(batch!=null&&(p==null||distance>LEAVE*LEAVE||!witness.equals(p.getUUID())||!batch.equals(front.batch())))release();
        if(p==null||front.phase()==Phase.PEACE)return;
        if(front.phase()==Phase.TRUCE){
            aid.stop(p);
            if(batch!=null)withdraw(p,now);
            return;
        }
        if(ready&&!complete(level,p))release();
        if(!ready&&distance<=ENTER*ENTER)stage(level,p,now);
        if(ready){
            aid.tick(front,p,now);
            orders(p,now);
        }
    }
}
