package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.EscortLedger.*;

/** Attached to the road camp, never to a player's escort or reward record.
 * The bridge scheduler offers only its current shipment. Keep the previous
 * identity too, so a late handoff cannot reissue yesterday's patrol. */
final class PatrolBook {
    private static final int CONTACT=140,DEPART=540,INTERVAL=50;
    private static final int ROUNDS=(DEPART-CONTACT)/INTERVAL;
    private UUID batch,previous;
    private long sent;
    private int rounds;
    private float[] life=new float[0];
    private boolean done=true;

    boolean deploy(UUID id,long now,boolean two){
        if(!done||!Freight.carrier(id)||id.equals(batch)||id.equals(previous)||
                now<sent||now>Long.MAX_VALUE-DEPART)return false;
        previous=batch;
        batch=id;
        sent=now;
        rounds=0;
        life=two?new float[]{FULL,FULL}:new float[]{FULL};
        done=false;
        return true;
    }
    UUID batch(){return batch;}
    int size(){return life.length;}
    float hp(int index){return life[index];}
    long age(long now){return batch==null||now<=sent?0:now-sent;}
    boolean done(){return done;}
    boolean finish(){
        if(done)return false;
        done=true;
        return true;
    }
    boolean fighting(long now){
        long age=age(now);
        return !done&&age>=CONTACT&&age<DEPART;
    }
    boolean report(int index,float h){
        if(done||index<0||index>=size()||!Float.isFinite(h)||h<0||h>=life[index])return false;
        life[index]=h;
        if(life[0]==0&&(size()==1||life[1]==0))finish();
        return true;
    }

    // Each round is a simultaneous exchange. Neither side is a new spawn:
    // use surviving ranks and the current camp health, even after a handoff.
    private void clash(RoadCamp camp,long when){
        int bandits=camp.count();
        if(bandits<=0)return;
        int lead=life[0]>0?0:1;
        int guards=lead==0&&size()==2&&life[1]>0?2:1;
        int target=GUARDS;
        while(camp.hp(target)==0)target++;
        camp.report(target,Math.max(0,camp.hp(target)-3*guards),target==BOWMAN?camp.arrows():0,when);
        report(lead,Math.max(0,life[lead]-2*bandits));
    }
    boolean update(long now,RoadCamp camp,boolean local){
        if(done||camp==null||camp.count()==RoadCamp.BROKEN)return false;
        long age=age(now);
        if(age<CONTACT)return false;
        int due=age>=DEPART?ROUNDS:1+(int)(age-CONTACT)/INTERVAL;
        int before=rounds;
        // A visible encounter consumes these same rounds without remote
        // damage. Save the cursor even when neither fighter landed a hit.
        while(!done&&rounds<due){
            long when=sent+CONTACT+INTERVAL*rounds++;
            if(!local)clash(camp,when);
        }
        if(age>=DEPART&&finish())return true;
        return rounds!=before;
    }

    CompoundTag save(){
        if(batch==null)return null;
        var t=new CompoundTag();
        t.putInt("v",1);
        t.putUUID("batch",batch);
        if(previous!=null)t.putUUID("previous",previous);
        t.putLong("sent",sent);
        t.putInt("rounds",rounds);
        t.putInt("size",size());
        for(int i=0;i<size();i++)t.putFloat("hp"+i,life[i]);
        t.putBoolean("done",done);
        return t;
    }
    static PatrolBook read(CompoundTag t){
        if(t==null||!t.hasUUID("batch"))throw invalid();
        var p=new PatrolBook();
        p.batch=t.getUUID("batch");
        if(t.hasUUID("previous"))p.previous=t.getUUID("previous");
        p.sent=t.getLong("sent");
        p.rounds=t.getInt("rounds");
        p.done=t.getBoolean("done");
        int n=t.getInt("size");
        if(!Freight.carrier(p.batch)||p.previous!=null&&(!Freight.carrier(p.previous)||p.batch.equals(p.previous))||
                p.sent<0||p.sent>Long.MAX_VALUE-DEPART||p.rounds<0||p.rounds>ROUNDS||n<1||n>2)throw invalid();
        p.life=new float[n];
        boolean living=false;
        for(int i=0;i<n;i++){
            float value=p.life[i]=t.getFloat("hp"+i);
            if(!Float.isFinite(value)||value<0||value>FULL)throw invalid();
            living|=value>0;
        }
        if(!p.done&&!living||!p.save().equals(t))throw invalid();
        return p;
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid bridge patrol");}
}
