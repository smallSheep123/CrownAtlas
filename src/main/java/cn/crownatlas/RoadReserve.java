package cn.crownatlas;

import cn.crownatlas.combat.CombatStamina;
import cn.crownatlas.combat.CombatStamina.*;
import java.util.HashMap;
import java.util.UUID;
import static cn.crownatlas.RoadEffort.RULES;

/** A signed run and its non-replaceable slot identify exactly one combatant.
 * Shared by that slot's sword, bow and shield. No entity or world references. */
final class RoadReserve {
    static final int RELOAD=23, BLADE=40, BRACE=60, RECOVERY=13;
    private static final long MAX_RECEIPT=Long.MAX_VALUE/2;
    private CombatStamina bar;
    private final HashMap<UUID,Boolean> contacts=new HashMap<>();
    private boolean attached;
    private long committed=-1;
    private int guard, reload, blade, recovery;

    RoadReserve(UUID run,int slot){this(run,slot,false);}
    static RoadReserve gate(UUID run,int slot){return new RoadReserve(run,slot,true);}
    private RoadReserve(UUID run,int slot,boolean gate){
        if(slot<0||slot>=(gate?ReedField.LIMIT:EscortLedger.MULE))throw new IllegalArgumentException("combat slot");
        bar=CombatStamina.start(run,slot+1,RULES,0);
    }
    int points(){return bar.points();}
    boolean tired(){return points()<RULES.swing();}
    boolean canRaise(){return guard==0;}
    boolean matches(int slot,UUID run){
        return bar.life()==slot+1&&(run==null||bar.actor().equals(run));
    }
    boolean canDraw(){return bar.processed()<MAX_RECEIPT&&reload==0&&!keepBlade()&&!recovering()&&!tired();}
    boolean keepBlade(){return blade>0;}
    boolean recovering(){return recovery>0;}
    void raise(){guard=BRACE;}
    void changeWeapon(){blade=BLADE;}

    // Tick order can put an arrow impact before the bearer's own order.
    // Settle that interval only once. Reattach without credit for elapsed time.
    void advance(long now,boolean busy){
        if(!attached){
            bar=new CombatStamina(bar.actor(),bar.life(),RULES,now,bar.processed(),points(),bar.delayLeft());
            attached=true;
            return;
        }
        if(now<=bar.tick())return;
        contacts.clear();
        // Six ticks of arm swing. The remaining recovery prevents an attack,
        // but is eligible for the same delayed rest as the player's idle hand.
        boolean working=busy||recovery>RECOVERY-6||now-bar.tick()>1;
        bar=bar.advance(now,working?Activity.BUSY:Activity.REST);
        if(guard>0)guard--;
        if(reload>0)reload--;
        if(blade>0)blade--;
        if(recovery>0)recovery--;
    }
    private boolean pay(Use use){
        // Even a failed attempt needs a receipt the next save can read.
        if(bar.processed()>=MAX_RECEIPT)return false;
        var result=bar.attempt(new Attempt(bar.actor(),bar.life(),bar.processed()+1,bar.tick(),use));
        bar=result.after();
        return result.result()==Result.PAID;
    }
    // The AI waits rather than attempting a weak attack. Interruptions before
    // this point cost nothing. A real miss has already spent the swing.
    boolean commit(boolean arrow){
        if(!attached||committed==bar.tick()||(arrow?!canDraw():recovering())||!pay(Use.SWING))return false;
        committed=bar.tick();
        if(arrow)reload=RELOAD;
        else recovery=RECOVERY;
        return true;
    }
    float shield(long now,UUID source,float blocked){
        advance(now,true);
        boolean paid=contacts.computeIfAbsent(source,id->pay(Use.SHIELD_IMPACT));
        return blocked*(paid?1f:.40f);
    }

    // Store only relative cooldowns and the B-model receipt. A prepared shot
    // or a half-completed windup is intentionally not a resume instruction.
    long[] save(){
        return new long[]{points(),bar.delayLeft(),bar.processed(),guard,reload,blade,recovery};
    }
    static RoadReserve restore(UUID run,int slot,long[] data){
        return restore(run,slot,data,false,slot==EscortLedger.BOWMAN);
    }
    // Only the explicitly issued second regular can carry a bow here.
    // Keep slot 1 of ordinary escorts subject to the original sword rules.
    static RoadReserve restorePatrolBow(UUID run,long[] data){
        return restore(run,ReedPatrol.REAR,data,false,true);
    }
    static RoadReserve restoreGate(UUID run,int slot,long[] data){
        return restore(run,slot,data,true,slot==2||slot==4);
    }
    private static RoadReserve restore(UUID run,int slot,long[] data,boolean gate,boolean archer){
        if(data.length!=7||data[0]<0||data[0]>RULES.capacity()||data[1]<0||data[1]>RULES.delay()||
                data[2]<0||data[2]>MAX_RECEIPT||data[3]<0||data[3]>BRACE||
                data[4]<0||data[4]>RELOAD||data[5]<0||data[5]>BLADE||data[6]<0||data[6]>RECOVERY||
                !archer&&(data[4]!=0||data[5]!=0))
            throw new IllegalArgumentException("invalid road effort");
        var value=new RoadReserve(run,slot,gate);
        value.bar=new CombatStamina(run,slot+1,RULES,0,data[2],(int)data[0],(int)data[1]);
        value.guard=(int)data[3];value.reload=(int)data[4];
        value.blade=(int)data[5];value.recovery=(int)data[6];
        return value;
    }
}
