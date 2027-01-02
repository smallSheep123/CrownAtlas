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
    private long caughtAt=-1,pressureSince=-1;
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
        if(next!=Pose.GUARD)caughtAt=-1;
        pose=next;end=until;
    }
    void disengage(){
        quarry=null;pressureSince=-1;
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
        return tick(now,enemy,shield,solo,contact,false);
    }
    // The block event can run on either side of this tick's order. No
    // counter from a projectile, a glance off an empty bar or a bystander.
    void caught(long now,UUID source){
        if(pose==Pose.GUARD&&source.equals(quarry)&&caughtAt<0&&now>=observed&&now<=observed+1)
            caughtAt=now;
    }
    private Act cover(Sight enemy,boolean duel){
        boolean close=duel&&enemy.facing()&&enemy.distance()>REACH&&enemy.ways().contains(Way.FORWARD);
        return new Act(pose,close?Intent.CLOSE:Intent.GUARD,false,false);
    }
    Act tick(long now,Sight enemy,boolean shield,boolean solo,boolean contact,boolean duel){
        if(now<=observed)return waitForMove(now);
        advance(now,false);
        if(now!=observed+1||enemy==null||enemy.distance()>PURSUIT||stepping&&!answer&&(!(solo||contact)||shield)||
                !enemy.cue().opponent().equals(quarry))disengage();
        observed=now;
        if(enemy==null||enemy.distance()>PURSUIT)return waitForMove(now);
        quarry=enemy.cue().opponent();
        if(!duel||!shield||!contact||!enemy.facing()||enemy.cue().pose()==Pose.GUARD)pressureSince=-1;
        else if(pressureSince<0)pressureSince=now;
        boolean strike=pose==Pose.WINDUP&&now==attackAt;
        if(strike)change(Pose.RECOVERY,now+RoadReserve.RECOVERY);
        else if(now>=end)change(Pose.OPEN,0);
        // A sword can still advance once a shield comes down. The shove
        // must have really landed on this defender; no general rush order.
        boolean riposte=contact&&(!shield||duel);
        boolean mobile=riposte||solo&&!shield;
        boolean opening=mobile&&pose==Pose.OPEN&&enemy.facing()&&
                enemy.distance()>REACH&&enemy.distance()<=STEP&&enemy.ways().contains(Way.FORWARD)&&
                enemy.cue().pose()!=Pose.GUARD;
        // A real frontal hit is one continuous threat. The attacker's
        // swinging / cooldown / ready animation may cycle faster than a
        // swordsman's reaction. Don't restart his recognition each frame.
        // Still honor a raised shield, visibility, guard costs and recovery.
        Sight read=enemy;
        if(riposte&&enemy.cue().pose()!=Pose.GUARD)
            read=new Sight(new Cue(quarry,Pose.RECOVERY,0),enemy.distance(),enemy.facing(),enemy.ways());
        var choice=mind.observe(now,opening?stepTactics:tactics,effort.points(),pose!=Pose.OPEN||effort.recovering(),Optional.of(read));
        var action=choice.intent();
        // Only replace a legal, not yet committed counter. A guard uses its
        // own cooldown, so retain the old blade clock as for a normal guard.
        if(action==Intent.COUNTER&&effort.canRaise()&&RoadRiposte.sustained(now,pressureSince)){
            action=Intent.GUARD;
            mind=new Duelist(now,choice.after().memory(),mind.readyAt());
        }else mind=choice.after();
        if(strike)return new Act(pose,Intent.WAIT,effort.commit(false),true);
        boolean checked=false;
        if(pose==Pose.GUARD){
            if(!duel||!shield)return waitForMove(now);
            if(caughtAt<0||now-caughtAt<2||now-caughtAt>8||now<mind.readyAt()||
                    tired()||effort.recovering()||!enemy.facing()||enemy.distance()>REACH||
                    enemy.cue().pose()==Pose.GUARD)return cover(enemy,true);
            // A paid block buys a short opening, never an instant hit.
            action=Intent.COUNTER;
            checked=true;
            mind=new Duelist(now,mind.memory(),now+tactics.commitment());
        }else if(pose!=Pose.OPEN)return step(now,enemy);
        // Read the held weapon during a normal, legal closing step.
        // Strike reach and the five ticks of vanilla shield warmup stay intact.
        if(action==Intent.CLOSE&&duel&&shield&&effort.canRaise()&&enemy.distance()<=5.6&&
                enemy.cue().pose()==Pose.WINDUP&&now-mind.memory().orElseThrow().since()>=tactics.reaction())
            action=Intent.GUARD;
        if(action==Intent.GUARD){
            if(shield&&effort.canRaise()){
                effort.raise();
                change(Pose.GUARD,now+16);
                return cover(enemy,duel);
            }
            // An unshielded fighter must either give ground or risk trading blows.
            if(tired())return new Act(pose,enemy.ways().contains(Way.BACK)?Intent.RETREAT:Intent.WAIT,false,false);
            action=Intent.ATTACK;
        }
        if(action==Intent.ATTACK||action==Intent.COUNTER){
            // An opponent just seen striking can be answered without
            // replaying the longer opening. Keep the full lock and recovery.
            span=action==Intent.COUNTER||contact?10:preparation;
            // A shielded pursuer now covers the gap during the swing.
            // Leave time to see the tell and finish a vanilla shield raise.
            // A successful catch has already given the extra warning.
            if(duel&&shield&&!checked&&span==10)span=13;
            attackAt=now+span;
            change(Pose.WINDUP,attackAt);
            // Staying mobile from *inside* sword distance matters when a
            // shove arrives during the visible wind-up. Stop before contact.
            stepping=opening||(mobile||checked)&&enemy.facing();
            answer=contact||checked;
            if(stepping)return step(now,enemy);
        }
        return new Act(pose,action,false,false);
    }

    static boolean inArc(double dx,double dz,float yaw,double cosine){
        double n=Math.hypot(dx,dz),r=Math.toRadians(yaw);
        return n<.001||(dz*Math.cos(r)-dx*Math.sin(r))>=cosine*n;
    }
}
