package cn.crownatlas;

import cn.crownatlas.combat.Duelist;
import cn.crownatlas.combat.Duelist.*;
import java.util.Optional;
import java.util.UUID;

/** No world or player references. A change of quarry during the committed
 * part of a cut cannot redirect it to somebody else. */
final class RoadMelee {
    static final double REACH=2.12,PURSUIT=19;
    // Distance to START the visible step, never an extension to the blade.
    private static final double STEP=3.48;
    static final int LOCK=5;
    final RoadReserve effort;
    private final Tactics tactics,stepTactics;
    private boolean stepping,answer;
    private int span;
    private final int preparation;
    private Duelist mind=Duelist.idle();
    private Pose pose=Pose.OPEN;
    private long end,attackAt,motion,observed=-1;
    private UUID quarry;
    record Act(Pose pose,Intent intent,boolean swing,boolean locked){}
    // A planted closing step. After the lock no part of the step samples
    // enemy coordinates again. Only the first three ticks can carry weight.
    record Plant(double x,double z,double u,double v,float yaw,double length) {
        static Plant plant(double x,double z,float yaw,double dx,double dz){
            double angle=Math.toRadians(yaw),u=-Math.sin(angle),v=Math.cos(angle);
            double forward=u*dx+v*dz;
            if(!(forward>1.70&&Math.hypot(dx,dz)<=STEP+.25&&Math.abs(dx*v-dz*u)<1.0))return null;
            return new Plant(x,z,u,v,yaw,Math.min(.78,forward-1.5));
        }
        double remaining(double atX,double atZ,int until){
            double dx=atX-x,dz=atZ-z,advance=dx*u+dz*v;
            // A shove can break form. Don't spend extra steps trying to
            // return to the point where the attack was originally aimed.
            if(until>LOCK||until<LOCK-2||!(advance>=-.06&&Math.abs(dx*v-dz*u)<.23))return 0;
            return Math.max(0,length-Math.max(0,advance));
        }
        static boolean waitForGround(int until,double height,double rise,int hurt){
            // Carry only the plan through a small hit reaction. Time keeps
            // running, even if there is no longer time for an actual step.
            return hurt>0&&until<=LOCK&&until>LOCK-2&&height>=-.001&&height<=.19&&
                    rise>=-.22&&rise<=.05;
        }
        // A short plant after a checked step. Only the existing grounded
        // input changes. There is no extra time, steering or forward impulse.
        double pace(double left,int hurt){
            return hurt>0&&left>.50?1.20:1.05;
        }
    }
    RoadMelee(int slot,RoadReserve reserve){
        effort=reserve;
        // Different tempos prevent identical squads trading synchronized hits.
        preparation=13+Math.floorMod(5*slot,4);
        tactics=new Tactics(3+Math.floorMod(slot*3,5),27,RoadEffort.RULES.swing(),RoadEffort.RULES.impact(),REACH,PURSUIT);
        stepTactics=new Tactics(tactics.reaction(),tactics.commitment(),tactics.strikeCost(),tactics.guardCost(),STEP,PURSUIT);
    }
    Pose pose(){return pose;}
    boolean tired(){return effort.tired();}
    void advance(long now,boolean drawing){
        effort.advance(now,drawing||pose==Pose.WINDUP||pose==Pose.GUARD);
    }
    long motion(){return motion;}
    int windupTicks(){return span;}
    boolean pressing(){return stepping;}
    int untilHit(long now){return pose==Pose.WINDUP?(int)Math.max(0,attackAt-now):0;}
    private void change(Pose next,long until){
        if(next!=pose)motion++;
        if(next!=Pose.WINDUP)stepping=answer=false;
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
        return tick(now,enemy,shield,false);
    }
    // RoadFooting still checks the actual next footfall before every order.
    // After lock, a dodge or a shove can turn this swing into a paid miss.
    boolean needsForward(long now,double distance){
        return distance>REACH||stepping&&attackAt-now>LOCK&&distance>1.35;
    }
    private Act step(long now,Sight enemy){
        if(!stepping||attackAt-now<=LOCK||!enemy.facing()||enemy.distance()>STEP+.25||
                enemy.distance()<=1.35||!enemy.ways().contains(Way.FORWARD))return waitForMove(now);
        return new Act(pose,Intent.CLOSE,false,false);
    }
    Act tick(long now,Sight enemy,boolean shield,boolean solo){
        return tick(now,enemy,shield,solo,false);
    }
    Act tick(long now,Sight enemy,boolean shield,boolean solo,boolean contact){
        if(now<=observed)return waitForMove(now);
        advance(now,false);
        if(now!=observed+1||enemy==null||enemy.distance()>PURSUIT||stepping&&(!(solo||contact||answer)||shield)||
                !enemy.cue().opponent().equals(quarry))disengage();
        observed=now;
        if(enemy==null||enemy.distance()>PURSUIT)return waitForMove(now);
        quarry=enemy.cue().opponent();
        boolean strike=pose==Pose.WINDUP&&now==attackAt;
        if(strike)change(Pose.RECOVERY,now+RoadReserve.RECOVERY);
        else if(now>=end)change(Pose.OPEN,0);
        boolean opening=(solo||contact)&&!shield&&pose==Pose.OPEN&&enemy.facing()&&
                enemy.distance()>REACH&&enemy.distance()<=STEP&&enemy.ways().contains(Way.FORWARD)&&
                enemy.cue().pose()!=Pose.GUARD;
        // A real frontal hit is one continuous threat. The attacker's
        // swinging / cooldown / ready animation may cycle faster than a
        // swordsman's reaction. Don't restart his recognition each frame.
        // Still honor a raised shield, visibility, guard costs and recovery.
        Sight read=enemy;
        if(contact&&!shield&&enemy.cue().pose()!=Pose.GUARD)
            read=new Sight(new Cue(quarry,Pose.RECOVERY,0),enemy.distance(),enemy.facing(),enemy.ways());
        var choice=mind.observe(now,opening?stepTactics:tactics,effort.points(),pose!=Pose.OPEN||effort.recovering(),Optional.of(read));
        mind=choice.after();
        if(strike)return new Act(pose,Intent.WAIT,effort.commit(false),true);
        if(pose!=Pose.OPEN)return step(now,enemy);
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
            // An opponent just seen striking can be answered without
            // replaying the longer opening. Keep the full lock and recovery.
            span=action==Intent.COUNTER||contact?10:preparation;
            attackAt=now+span;
            change(Pose.WINDUP,attackAt);
            // Staying mobile from *inside* sword distance matters when a
            // shove arrives during the visible wind-up. Stop before contact.
            stepping=opening||(solo||contact)&&!shield&&enemy.facing();
            answer=contact;
            if(stepping)return step(now,enemy);
        }
        return new Act(pose,action,false,false);
    }

    static boolean inArc(double dx,double dz,float yaw,double cosine){
        double n=Math.hypot(dx,dz),r=Math.toRadians(yaw);
        return n<.001||(dz*Math.cos(r)-dx*Math.sin(r))>=cosine*n;
    }
}
