package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;
import java.util.UUID;

/** One local exchange. Losing the opponent, a retreat or a new body
 * discards it. No damage, i-frame, cooldown, equipment or speed changes.
 * See docs/road-riposte.md for the attack timing and knockback references. */
final class RoadRiposte {
    private static final int MEMORY=24;
    private UUID rival;
    private long contact=-1, planted=-1;

    void clear(){
        rival=null;
        planted=contact=-1;
    }
    boolean pressured(long now,UUID opponent){
        return rival!=null&&rival.equals(opponent)&&now>=contact&&now-contact<=MEMORY;
    }
    // A single blow can produce at most MEMORY + 1 consecutive samples.
    // A longer uninterrupted run means another real hit renewed the threat.
    static boolean sustained(long now,long since){
        return since>=0&&now-since>MEMORY;
    }
    // Called only for a real hit. Canceled damage, sweeps on bystanders and
    // arrows must never prime the next defence.
    void hit(long now,UUID opponent,boolean held){
        if(now<0||opponent==null||now<contact)return;
        if(!pressured(now,opponent))planted=-1;
        rival=opponent;
        contact=now;
        if(held)planted=now;
    }
    // A first blow still moves a committed attacker. The next quick blow
    // against the same planted front foot has less leverage. Never brace
    // through a third consecutive hit, a recovery, a flank or an empty bar.
    double leverage(long now,UUID opponent,Pose pose,boolean advancing,boolean balanced){
        if(!balanced||opponent==null||now<0||pose==Pose.RECOVERY||pose==Pose.GUARD)return 1;
        if(pressured(now,opponent)){
            if(now==contact||planted>=0&&now-planted<MEMORY)return 1;
            double interval=(now-contact)/(double)MEMORY;
            return .18+.35*interval*interval;
        }
        return pose==Pose.WINDUP&&advancing?.52:1;
    }
}
