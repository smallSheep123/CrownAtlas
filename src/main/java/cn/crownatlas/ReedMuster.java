package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import cn.crownatlas.recall.RecallOrder;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** The gate's third-dispute cycle, after explicit consent. A call has one rally,
 * one deadline and no reroutes. A player's response never signs them up
 * to fight. No proof of continuing freedom to act survives a reload. */
final class ReedMuster {
    static final int EVERY=3,MIN_NOTICE=1800,MIN_CHANGE=1200;
    enum Stage { NONE,UNSIGNED,FREE,MAJOR,CALLED,REFUSED,REPORTED,EXCUSED,SUSPENDED,VOLUNTARY }
    record View(Stage stage,int next,int reports){
        boolean held(){return stage==Stage.SUSPENDED;}
        boolean active(){return stage==Stage.CALLED||stage==Stage.REFUSED;}
        boolean canReport(){return active()||stage==Stage.VOLUNTARY;}
        void write(FriendlyByteBuf b){b.writeEnum(stage).writeByte(next);b.writeVarInt(reports);}
        static View read(FriendlyByteBuf b){return new View(b.readEnum(Stage.class),b.readUnsignedByte(),b.readVarInt());}
    }
    static final View NONE=new View(Stage.NONE,0,0),LEGACY=new View(Stage.UNSIGNED,0,0);
    private View view;
    private UUID batch;
    private long issued;
    // Evidence must reach the actual declaration tick, without a missing
    // tick, unloaded interval, save/reload or a new player entity.
    private long checked=-1;
    ReedMuster(int reports){view=new View(Stage.FREE,EVERY,reports);}
    View view(){return view;}
    void align(int next){
        if(next<0||next>EVERY)throw new IllegalArgumentException("gate cadence");
        change(view.held()?Stage.SUSPENDED:next==0?Stage.MAJOR:Stage.FREE,next);
    }
    private void change(Stage stage,int next){
        view=new View(stage,next,view.reports);
        batch=null;issued=0;checked=-1;
    }
    private static String flag(int side){return side==1?"red_ridge":"green_bay";}
    private static String post(int side){return "east_gate/"+side;}

    // pc-b #8 owns the exact reporting boundary. The final legal instant
    // is the last STANDOFF tick, not the first instant of open combat.
    private RecallOrder order(int side,long start){
        return RecallOrder.deliver(Optional.empty(),start+1,RecallOrder.Kind.MAJOR,flag(side),
                Optional.of(flag(side)),post(side),true,true,issued,
                start+ReedFront.MUSTER-1-issued,Set.of()).orElseThrow();
    }
    boolean deliver(UUID battle,long start,long now){
        if(view.stage!=Stage.MAJOR||now<start||now>start+ReedFront.MUSTER-MIN_NOTICE)return false;
        view=new View(Stage.CALLED,0,view.reports);
        batch=battle;issued=checked=now;
        return true;
    }
    // Loss of evidence ends the obligation, not the right to show up.
    // Keep the same signed receipt and the same absolute deadline.
    void excuse(){
        if(view.active())view=new View(Stage.VOLUNTARY,0,view.reports);
    }
    // Only an already excused soldier can surrender the option to report.
    // In particular the desk cannot clear an acknowledged refusal.
    boolean closeOptional(UUID battle,long now){
        if(view.stage!=Stage.VOLUNTARY||!battle.equals(batch)||now<issued||now<checked)return false;
        change(Stage.EXCUSED,0);
        return true;
    }
    boolean observe(long now,boolean available){
        if(!view.active())return false;
        if(available&&checked>=0&&(checked==now||checked==now-1)){
            checked=now;
            return false;
        }
        excuse();
        return true;
    }
    boolean report(int side,UUID battle,long start,long now){
        if(!view.canReport()||!battle.equals(batch)||now<issued||now<checked||view.reports==Integer.MAX_VALUE)return false;
        var order=order(side,start);
        var receipt=order.advance(order.id(),1,now,Set.of(),new RecallOrder.Report(post(side)));
        if(receipt.outcome()!=RecallOrder.Outcome.REPORTED)return false;
        view=new View(Stage.REPORTED,0,view.reports+1);
        issued=0;checked=-1;
        return true;
    }
    boolean decline(UUID battle,long start,long now){
        if(view.stage!=Stage.CALLED||!battle.equals(batch)||checked<0||now<checked||now-checked>1||
                now>start+ReedFront.MUSTER-MIN_CHANGE)return false;
        view=new View(Stage.REFUSED,0,view.reports);
        return true;
    }
    void finish(int side,long start,long now){
        if(view.stage!=Stage.MAJOR&&!view.canReport())return;
        if(view.stage==Stage.REFUSED&&now==start+ReedFront.MUSTER&&checked==now){
            var order=order(side,start);
            if(order.advance(order.id(),1,now,Set.of(),RecallOrder.Action.UPDATE).outcome()==RecallOrder.Outcome.DESERTED){
                change(Stage.SUSPENDED,0);
                return;
            }
        }
        // An unsigned, unread or unanswered summons never suspends benefits.
        change(Stage.EXCUSED,0);
    }
    boolean review(){
        if(!view.held())return false;
        change(view.next==0?Stage.EXCUSED:Stage.FREE,view.next);
        return true;
    }

    boolean validFor(UUID current,Phase phase,long opened){
        if(batch!=null&&!batch.equals(current))return false;
        if(view.stage==Stage.MAJOR||view.canReport())
            return phase==Phase.STANDOFF&&(!view.canReport()||issued>=opened&&
                    issued<=opened+ReedFront.MUSTER-MIN_NOTICE);
        return true;
    }
    CompoundTag save(int side){
        var t=new CompoundTag();
        t.putInt("v",1);t.putInt("banner",side);
        t.putString("state",view.stage.name());t.putInt("next",view.next);t.putInt("reports",view.reports);
        if(batch!=null)t.putUUID("battle",batch);
        if(view.canReport())t.putLong("issued",issued);
        return t;
    }
    static ReedMuster read(CompoundTag t,int side,boolean serving){
        var stage=Stage.valueOf(t.getString("state"));
        int reports=t.getInt("reports"),next=t.getInt("next");
        var duty=new ReedMuster(reports);
        duty.view=new View(stage,next,reports);
        if(duty.view.canReport()||stage==Stage.REPORTED)duty.batch=t.getUUID("battle");
        if(duty.view.canReport())duty.issued=t.getLong("issued");
        if(next<0||next>EVERY||reports<0||stage==Stage.NONE||stage==Stage.UNSIGNED||
                !serving&&(stage!=Stage.FREE||next!=EVERY)||
                stage==Stage.REPORTED&&reports==0||stage!=Stage.FREE&&next==EVERY||
                !duty.view.held()&&(stage==Stage.FREE)!=(next>0)||
                !duty.save(side).equals(t))throw new IllegalArgumentException("invalid muster receipt");
        return duty;
    }
}
