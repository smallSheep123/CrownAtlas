package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;


/** Disposable load, not a larger SandFront. The command, target scan and
 * dense formation belong to QA. Movement, equipment, arrows, melee, hurt
 * and death use the actual RoadFighter and its normal world callbacks. */
final class StressFormation implements LineCommand {
    static void check(boolean ok,String reason){if(!ok)throw new IllegalStateException(reason);}
    static final int STEP=20, WAR=640;
    private static final int RUN=10;
    private static final double RANGE=RoadMelee.PURSUIT*RoadMelee.PURSUIT;
    // Never overload the production slot range. Each group of up to 48 has
    // a private batch. Membership across groups is by the actual server body.
    private final IdentityHashMap<RoadFighter,Integer> index=new IdentityHashMap<>();
    private final RoadFighter[] units,foe;
    private final Vec3[] start,post,previous;
    private final int[] paths;
    private final float[] health;
    private boolean fighting;
    private int hits;
    private double damage;
    StressFormation(int size){
        if(size!=96&&size!=192)throw new IllegalArgumentException("unsupported load");
        units=new RoadFighter[size];foe=new RoadFighter[size];
        start=new Vec3[size];post=new Vec3[size];previous=new Vec3[size];
        paths=new int[size];health=new float[size];
    }
    static boolean wheat(int i){return SandFront.side(i%SandFront.MAX)==1;}
    private static int rank(int i){return switch(i%6){case 0,3->0;case 1,5->1;default->2;};}
    // Sixteen files across the measured sandstone, bows one block east of
    // the shields. The larger run has a second echelon, not extra copies
    // occupying the same space. A gap through each file admits the volley.
    static int x(int i){
        // The single extra metre between files 7 and 8 skirts the stone
        // at (11772,8198). The southern outcrop starts 27 m from centre.
        int file=(i/6)%16;
        return 11756+2*file+(file>=8?1:0)+(rank(i)==2?1:0);
    }
    static int z(int i,boolean rear){
        int depth=6+2*rank(i)+6*(i/96)+(rear?RUN:0);
        return 8209+(wheat(i)?-depth:depth);
    }
    private static Vec3 stand(ServerLevel level,int i,boolean rear){
        int x=x(i),z=z(i,rear);
        check(level.isPositionEntityTicking(new BlockPos(x,69,z)),"inactive file "+i);
        var v=StreetLifeGround.footing(level,x+.5,Atlas.at(x,z).y()+1,z+.5);
        check(v!=null,"blocked file "+i+" at "+x+","+z);
        return v;
    }
    private void stage(ServerPlayer p){
        var level=p.serverLevel();
        UUID batch=null;
        for(int i=0;i<units.length;i++){
            int local=i%SandFront.MAX;
            if(local==0)batch=UUID.randomUUID();
            start[i]=previous[i]=stand(level,i,true);
            post[i]=stand(level,i,false);
            var f=RoadFighter.spawnSand(level,batch,p.getUUID(),local,start[i],wheat(i)?0:180,
                    RoadFighter.HEALTH,null,this,0);
            check(f!=null,"could not stage "+i+" at "+start[i]);
            units[i]=f;index.put(f,i);
            if(rank(i)==0)f.gear(1);
            boolean bow=rank(i)==2;
            f.setCustomName(Component.translatable("journey.crownatlas.sand."+
                    (wheat(i)?"wheat":"copper")+(bow?"Bow":"Foot")));
            check(f.gateSide()==(wheat(i)?3:4)&&f.sandIndex()==local&&
                    f.getMainHandItem().is(Items.BOW)==bow&&f.getOffhandItem().is(Items.SHIELD)==(rank(i)==0)&&
                    f.getHealth()==RoadFighter.HEALTH&&level.getEntity(f.getUUID())==f,"bad loadout "+i);
            health[i]=f.getHealth();
        }
    }
    Map<UUID,Integer> roster(){
        Map<UUID,Integer> ids=new HashMap<>();
        for(int i=0;i<units.length;i++)ids.put(units[i].getUUID(),i);
        check(ids.size()==units.length&&index.size()==units.length,"duplicate stress fighter");
        return Map.copyOf(ids);
    }
    @Override public boolean inCompany(int local){return local>=0&&local<SandFront.MAX;}
    @Override public void inspect(ServerPlayer p,RoadFighter f){}
    @Override public boolean hostile(RoadFighter f,Entity enemy){
        return fighting&&enemy instanceof RoadFighter other&&other.gateSide()!=f.gateSide()&&
                index.containsKey(f)&&index.containsKey(other);
    }
    @Override public void report(RoadFighter f){
        var i=index.get(f);
        if(i==null)return;
        float hp=f.getHealth();
        if(hp<health[i]){
            hits++;damage+=health[i]-hp;health[i]=hp;
        }
    }
    private static boolean seen(ServerPlayer p,RoadFighter f,RoadFighter enemy){
        return RoadFooting.loaded(p.serverLevel(),f.position(),enemy.position(),1)&&f.hasLineOfSight(enemy);
    }
    private RoadFighter target(ServerPlayer p,int i,int age,boolean released,boolean bow){
        var f=units[i];var prior=foe[i];
        if(prior==null||!prior.isAlive()||f.distanceToSqr(prior)>RANGE)prior=null;
        else if(f.pose()==Pose.WINDUP||f.pose()==Pose.GUARD)return prior;
        if(f.getLastHurtByMob() instanceof RoadFighter striker&&striker.isAlive()&&
                f.tickCount-f.getLastHurtByMobTimestamp()<12&&f.distanceToSqr(striker)<3.5*3.5&&
                hostile(f,striker))return striker;
        // Same six-tick cadence as a reinforced field. Only this roster
        // participates, no loaded-world search, no artificial damage.
        if((age+i/6+i%6)%6!=0)return prior;
        RoadFighter pick=null;
        double best=released?RANGE:bow?6.25*6.25:16;
        for(var other:units){
            if(!other.isAlive()||other.gateSide()==f.gateSide())continue;
            double d=f.distanceToSqr(other);
            if(d>RANGE)continue;
            if(other==prior)d*=.8;
            if(d<best){best=d;pick=other;}
        }
        if(bow&&f.arrowsSpent()==0&&(pick==null||best>6.25*6.25)){
            var opposite=units[i%6==2?i+2:i-2];
            if(opposite.isAlive()&&f.distanceToSqr(opposite)<=RANGE&&seen(p,f,opposite))return opposite;
        }
        return pick!=null&&seen(p,f,pick)?pick:null;
    }
    void orders(ServerPlayer p,int age){
        if(age<0)return;
        if(age==0)stage(p);
        fighting=age>=WAR;
        for(int n=0;n<units.length;n++){
            int i=(age&1)==0?n:units.length-1-n;
            var f=units[i];
            if(!f.isAlive())continue;
            var goal=post[i];
            if(!fighting){
                if(age<STEP||f.position().subtract(goal).horizontalDistanceSqr()<.32*.32)
                    f.holdSand(wheat(i)?0:180);
                else f.order(p,goal,null,false);
                continue;
            }
            int elapsed=age-WAR;
            boolean bow=f.getMainHandItem().is(Items.BOW);
            boolean released=elapsed>=(rank(i)==0?82:102)+i/6*2;
            double depth=bow?7.2:released?0:rank(i)==0?4:6.5;
            if(i>=96&&!released)depth+=7;
            var point=new Vec3(goal.x,goal.y,SandField.center().z+(wheat(i)?-depth:depth));
            foe[i]=target(p,i,elapsed,released,bow);
            f.order(p,point,foe[i],false);
        }
    }
    record Count(int wheat,int copper,int moving,int advanced,int posted,int winding,int guards,
                 int shots,int hit,int hurt,double damage,int paths){
        int living(){return wheat+copper;}
        static final Count EMPTY=new Count(0,0,0,0,0,0,0,0,0,0,0,0);
    }
    Count count(ServerLevel level){
        int north=0,south=0,moving=0,advanced=0,posted=0,winding=0,guards=0,shots=0,hurt=0,probes=0;
        for(int i=0;i<units.length;i++){
            var f=units[i];var at=f.position();
            report(f);
            if(health[i]<RoadFighter.HEALTH)hurt++;
            shots+=f.arrowsSpent();
            int total=((RoadFooting)f.getMoveControl()).pathRequests();
            probes+=total-paths[i];paths[i]=total;
            if(health[i]<=0)continue;
            if(!f.isAlive()||f.isRemoved()||level.getEntity(f.getUUID())!=f||
                    !level.isPositionEntityTicking(f.blockPosition())||health[i]!=f.getHealth())
                throw new IllegalStateException("lost live stress fighter "+i+" "+at);
            if(wheat(i))north++;else south++;
            if(at.subtract(previous[i]).horizontalDistanceSqr()>.02*.02)moving++;
            previous[i]=at;
            if((at.z-start[i].z)*(wheat(i)?1:-1)>=RUN-2)advanced++;
            if(at.subtract(post[i]).horizontalDistanceSqr()<.6*.6)posted++;
            if(f.pose()==Pose.WINDUP)winding++;
            if(f.isBlocking())guards++;
        }
        return new Count(north,south,moving,advanced,posted,winding,guards,shots,hits,hurt,damage,probes);
    }
    void clear(){
        fighting=false;
        for(var f:units)if(f!=null){
            f.standDownBow();
            if(!f.isRemoved())f.discard();
        }
        index.clear();
    }
}
