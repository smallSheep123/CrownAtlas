package cn.crownatlas;

import cn.crownatlas.combat.Duelist;
import cn.crownatlas.combat.Duelist.*;
import java.util.Optional;
import java.util.UUID;

/** No world or player references. A change of quarry during the committed
 * part of a cut cannot redirect it to somebody else. */
final class RoadMelee {
    static final double REACH=2.12,PURSUIT=19;
    static final int LOCK=5;
    final RoadReserve effort;
    private final Tactics tactics;
    private final int preparation;
    private Duelist mind=Duelist.idle();
    private Pose pose=Pose.OPEN;
    private long end,attackAt,motion,observed=-1;
    private UUID quarry;
    record Act(Pose pose,Intent intent,boolean swing,boolean locked){}
    RoadMelee(int slot,RoadReserve reserve){
        effort=reserve;
        // Different tempos prevent identical squads trading synchronized hits.
        preparation=13+Math.floorMod(5*slot,4);
        tactics=new Tactics(3+Math.floorMod(slot*3,5),27,RoadEffort.RULES.swing(),RoadEffort.RULES.impact(),REACH,PURSUIT);
    }
    Pose pose(){return pose;}
    boolean tired(){return effort.tired();}
    void advance(long now,boolean drawing){
        effort.advance(now,drawing||pose==Pose.WINDUP||pose==Pose.GUARD);
    }
    long motion(){return motion;}
    int untilHit(long now){return pose==Pose.WINDUP?(int)Math.max(0,attackAt-now):0;}
    private void change(Pose next,long until){
        if(next!=pose)motion++;
        pose=next;end=until;
    }
    void disengage(){
        quarry=null;
        change(Pose.OPEN,0);
        mind=Duelist.idle();
    }
    private Act waitForMove(long now){
        return new Act(pose,Intent.WAIT,false,pose==Pose.WINDUP&&attackAt-now<=LOCK);
    }
    Act tick(long now,Sight enemy,boolean shield){
        if(now<=observed)return waitForMove(now);
        advance(now,false);
        if(now!=observed+1||enemy==null||enemy.distance()>PURSUIT||
                !enemy.cue().opponent().equals(quarry))disengage();
        observed=now;
        if(enemy==null||enemy.distance()>PURSUIT)return waitForMove(now);
        quarry=enemy.cue().opponent();
        boolean strike=pose==Pose.WINDUP&&now==attackAt;
        if(strike)change(Pose.RECOVERY,now+RoadReserve.RECOVERY);
        else if(now>=end)change(Pose.OPEN,0);
        var choice=mind.observe(now,tactics,effort.points(),pose!=Pose.OPEN||effort.recovering(),Optional.of(enemy));
        mind=choice.after();
        if(strike)return new Act(pose,Intent.WAIT,effort.commit(false),true);
        if(pose!=Pose.OPEN)return waitForMove(now);
        var action=choice.intent();
        if(action==Intent.GUARD){
            if(shield&&effort.canRaise()){
                effort.raise();
                change(Pose.GUARD,now+16);
                return new Act(pose,action,false,false);
            }
            // An unshielded fighter must either give ground or risk trading blows.
            if(tired())return new Act(pose,enemy.ways().contains(Way.BACK)?Intent.RETREAT:Intent.WAIT,false,false);
            action=Intent.ATTACK;
        }
        if(action==Intent.ATTACK||action==Intent.COUNTER){
            attackAt=now+(action==Intent.ATTACK?preparation:10);
            change(Pose.WINDUP,attackAt);
        }
        return new Act(pose,action,false,false);
    }

    static boolean inArc(double dx,double dz,float yaw,double cosine){
        double n=Math.hypot(dx,dz),r=Math.toRadians(yaw);
        return n<.001||(dz*Math.cos(r)-dx*Math.sin(r))>=cosine*n;
    }
}
