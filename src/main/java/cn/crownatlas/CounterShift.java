package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Short shifts at the grain exchange, wayhouse and travel counters.
 * The published address, conversation range and ticket checks never move.
 * All state here is ephemeral. Values retain no resident, player or world. */
final class CounterShift {
    private static final Map<Wayfarer,CounterShift> ACTIVE=new WeakHashMap<>();
    enum Job { GRAIN, LEDGER, CHART, HARNESS }
    record Counter(Job job,Vec3 post,Vec3 start,float yaw,CoachStand sign){
        Vec3 mark(int i){
            if(i==0)return start;
            return switch(job){
                // Stock side, road shoulder and a hand-off at the verge.
                case GRAIN -> switch(i){
                    case 1->post.add(.03,0,1.70);
                    case 2->post.add(-1.09,0,1.08);
                    default->post.add(-.96,0,.19);
                };
                // Keep the traveller's approach and the covered mule lane clear.
                case LEDGER -> switch(i){
                    case 1->post.add(1.05,0,.67);
                    case 2->post.add(-.12,0,1.25);
                    default->post.add(.56,0,.16);
                };
                case CHART -> start.add(i==1?.14:-.13,0,i==1?-.96:i==2?1.40:.63);
                case HARNESS -> {
                    double a=toRadians(yaw),along=i==1?-.91:i==2?1.03:.43;
                    double inward=i==3?.35:.18;
                    yield start.add(cos(a)*along-sin(a)*inward,0,sin(a)*along+cos(a)*inward);
                }
            };
        }
        boolean inside(Vec3 p){
            double range=job==Job.GRAIN||job==Job.LEDGER?2.55:4.67;
            if(p.distanceToSqr(post)>range*range||abs(p.y-start.y)>1.05)return false;
            if(job==Job.LEDGER&&PackHalt.occupied(p.x,p.z,.31))return false;
            return sign==null||abs(p.x-sign.x()-.5)>.85||abs(p.z-sign.z()-.5)>.85;
        }
    }
    private final Counter counter;
    private final int seed;
    private UUID serving;
    private int next,turn,current,previous=-1,goal,deadline;
    private Vec3 target,focus;

    private CounterShift(Wayfarer w,Vec3 post,float yaw,int from,int to){
        seed=w.identity().hashCode();
        var job=EscortMarch.FARM.equals(w.identity())?Job.GRAIN:
                EscortMarch.INN.equals(w.identity())?Job.LEDGER:to<0?Job.CHART:Job.HARNESS;
        CoachStand sign=null;
        if(job==Job.HARNESS)for(var s:CoachStand.ALL)if(s.from()==from&&s.to()==to){sign=s;break;}
        counter=new Counter(job,post,w.position(),yaw,sign);
        next=w.tickCount+24+offset(seed,0,22);
    }

    static int offset(int seed,int turn,int bound){
        int n=seed+turn*0x9e3779b9;
        n=(n^(n>>>16))*0x7feb352d;
        return floorMod(n^(n>>>15),bound);
    }
    static boolean resting(int seed,int turn,long time){
        long hour=floorMod(time,24000L);
        return hour>=13000&&hour<23000&&offset(seed,turn,4)==0;
    }
    static void attend(Wayfarer w,ServerPlayer visitor,double x,double y,double z,float yaw,int from,int to){
        var s=ACTIVE.computeIfAbsent(w,k->new CounterShift(k,new Vec3(x,y,z),yaw,from,to));
        if(w.busy()||w.isSleeping())return;
        ServerLevel level=visitor.serverLevel();
        if(s.serving!=null){
            if(level.getEntity(s.serving) instanceof ServerPlayer p&&customer(w,p,level,5))return;
            w.releaseCustomer();
            s.serving=null;
            s.next=w.tickCount+8;
        }
        ServerPlayer found=customer(w,visitor,level,4.1)?visitor:null;
        if(found==null&&level.players().size()>1)
            for(var p:NearbyPlayers.around(level,w.getX(),w.getZ()))
                if(p!=visitor&&customer(w,p,level,4.1)){found=p;break;}
        if(found!=null){
            pause(w);
            s.serving=found.getUUID();
            w.noticeCustomer(found);
        }
    }
    private static boolean customer(Wayfarer w,ServerPlayer p,ServerLevel level,double range){
        return p.isAlive()&&!p.isSpectator()&&!p.isInvisible()&&w.distanceToSqr(p)<=range*range&&
                RoadFooting.loaded(level,w.position(),p.position(),1)&&w.getSensing().hasLineOfSight(p);
    }

    static void pause(Wayfarer w){
        var s=ACTIVE.get(w);
        if(s==null)return;
        stop(w);
        s.target=s.focus=null;
        s.next=w.tickCount+10;
        w.setActivity(Wayfarer.Activity.IDLE);
    }
    private static void stop(Wayfarer w){
        w.getMoveControl().setWantedPosition(w.getX(),w.getY(),w.getZ(),0);
        w.setZza(0);w.setXxa(0);
        w.setDeltaMovement(0,w.getDeltaMovement().y,0);
        w.setHauling(false);
    }
    static void step(Wayfarer w){
        var s=ACTIVE.get(w);
        if(s==null||w.busy()||w.isSleeping()||!w.onGround())return;
        if(s.serving!=null){
            // Face the public side again, leaving any eye contact to VillageGlance.
            w.setActivity(Wayfarer.Activity.IDLE);
            if(!w.watchingStreet()){
                w.setYRot(Mth.approachDegrees(w.getYRot(),s.counter.yaw,8));
                w.setYBodyRot(w.getYRot());
            }
            return;
        }
        var level=(ServerLevel)w.level();
        if(s.target!=null)s.advance(w,level);
        else if(w.tickCount>=s.next)s.choose(w,level);
        else if(!w.watchingStreet()&&w.activity()==Wayfarer.Activity.WORK)s.inspect(w,level);
    }

    // Select only after checking the entire short leg. A closed alley, a
    // missing chunk or someone standing at the next stop is a reason to wait.
    private void choose(Wayfarer w,ServerLevel level){
        turn++;
        int first=offset(seed,turn,4);
        for(int i=0;i<5;i++){
            int index=i==4?previous:(first+i)%4;
            if(index<0||index==current||i<4&&index==previous)continue;
            Vec3 mark=counter.mark(index),from=w.position();
            double distance=hypot(mark.x-from.x,mark.z-from.z);
            if(distance<.45||distance>4||!RoadFooting.loaded(level,from,mark,1))continue;
            int count=(int)ceil(distance/.33);
            Vec3 last=from;
            for(int j=1;j<=count&&last!=null;j++)last=clear(w,level,last,from.lerp(mark,(double)j/count));
            if(last==null)continue;
            goal=index;target=last;focus=null;
            deadline=w.tickCount+65;
            w.setActivity(Wayfarer.Activity.WALK);
            w.setHauling(counter.job==Job.GRAIN&&index>=2&&current<2);
            return;
        }
        settle(w,level,false);
    }
    private Vec3 clear(Wayfarer w,ServerLevel level,Vec3 last,Vec3 p){
        var cell=BlockPos.containing(p);
        if(!level.getWorldBorder().isWithinBounds(cell)||!level.isPositionEntityTicking(cell))return null;
        var at=StreetLifeGround.footing(level,p.x,last.y,p.z);
        if(at==null||abs(at.y-last.y)>.601||!counter.inside(at))return null;
        var box=w.getBoundingBox().move(at.subtract(w.position())).inflate(.07,0,.07);
        if(!level.getEntities(w,box,e->e.isAlive()&&!e.isSpectator()&&
                (e instanceof LivingEntity||e instanceof CoachEntity)).isEmpty())return null;
        return at;
    }
    private void advance(Wayfarer w,ServerLevel level){
        var from=w.position();
        double dx=target.x-from.x,dz=target.z-from.z,d=hypot(dx,dz);
        if(d<.15){settle(w,level,true);return;}
        if(w.tickCount>=deadline||d>4||clear(w,level,from,from.lerp(target,min(.34/d,1)))==null){
            settle(w,level,false);return;
        }
        float facing=(float)toDegrees(atan2(-dx,dz));
        // Pivot before walking. Otherwise a sharp turn sweeps the player aisle.
        if(abs(Mth.wrapDegrees(facing-w.getYRot()))>24){
            w.setYRot(Mth.approachDegrees(w.getYRot(),facing,19));
            w.setYBodyRot(w.getYRot());
            return;
        }
        w.getMoveControl().setWantedPosition(target.x,target.y,target.z,min(.62,.26+d*.55));
    }
    private void settle(Wayfarer w,ServerLevel level,boolean reached){
        stop(w);target=focus=null;
        if(reached){previous=current;current=goal;}
        boolean rest=resting(seed,turn,level.getDayTime());
        boolean idle=!reached||offset(~seed,turn,6)==0;
        w.setActivity(rest?Wayfarer.Activity.REST:idle?Wayfarer.Activity.IDLE:Wayfarer.Activity.WORK);
        next=w.tickCount+(rest?99:idle?23:38)+offset(seed,turn,rest?74:idle?21:47);
    }
    private void inspect(Wayfarer w,ServerLevel level){
        if(focus==null)focus=workObject(w,level);
        double dx=focus.x-w.getX(),dz=focus.z-w.getZ();
        float yaw=(float)toDegrees(atan2(-dx,dz));
        w.setYRot(Mth.approachDegrees(w.getYRot(),yaw,7));
        w.setYBodyRot(w.getYRot());
        // Finish the check by looking down at the ledger, chart or harness.
        if(next-w.tickCount<19)w.getLookControl().setLookAt(w.getX()+dx*.4,w.getEyeY()-.65,w.getZ()+dz*.4,9,7);
        else w.getLookControl().setLookAt(focus.x,focus.y,focus.z,9,7);
    }
    private Vec3 workObject(Wayfarer w,ServerLevel level){
        var job=counter.job;
        if(job!=Job.CHART){
            var area=w.getBoundingBox().inflate(6,2,6);
            for(var e:level.getEntities(w,area,e->e.isAlive()&&
                    (job==Job.HARNESS?e instanceof CoachEntity:e instanceof RoadMule||e instanceof PackMule)))
                if(RoadFooting.loaded(level,w.position(),e.position(),1)&&w.getSensing().hasLineOfSight(e))
                    return e.position().add(0,1.15,0);
        }
        if(job==Job.LEDGER){
            var hitch=new BlockPos(132,85,-3);
            if(level.getChunkSource().hasChunk(hitch.getX()>>4,hitch.getZ()>>4)&&level.getBlockState(hitch).is(Blocks.SPRUCE_FENCE))
                return Vec3.atCenterOf(hitch);
        }
        var s=counter.sign;
        if(s!=null&&(current==0||current==1)){
            var p=new BlockPos(s.x(),s.y(),s.z());
            if(level.getChunkSource().hasChunk(s.x()>>4,s.z()>>4)&&level.getBlockState(p.below()).is(s.turf()?Blocks.GRASS_BLOCK:Blocks.COBBLESTONE)
                    &&level.isEmptyBlock(p)&&level.isEmptyBlock(p.above())&&level.isEmptyBlock(p.above(2)))
                return Vec3.atCenterOf(p.above());
        }
        double angle=toRadians(counter.yaw+(current==1?37:current==2?-31:0));
        return w.position().add(-sin(angle)*2,1.23,cos(angle)*2);
    }
}
