package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.BridgeConsignment.Stage.*;

/** Compares the same picket resolved every tick, in coarse updates and
 * across a save. No entities, time commands or player rewards are involved. */
public final class PatrolBookCheck {
    private static final UUID A=new UUID(48,1),B=new UUID(48,2);
    private static final long T=1_000;
    private static int checks,reads,rejected;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag compressed(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);
        reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static PatrolBook renew(PatrolBook p)throws IOException{
        var after=PatrolBook.read(compressed(p.save()));
        check(after.save().equals(p.save()),"patrol round trip");
        return after;
    }
    private static void deployment()throws IOException{
        var p=new PatrolBook();
        check(p.done()&&p.batch()==null&&p.size()==0&&p.save()==null&&!p.finish(),"idle");
        check(!p.deploy(null,T,false)&&!p.deploy(new UUID(0,0),T,false)&&
                !p.deploy(A,-1,true)&&!p.deploy(A,Long.MAX_VALUE,true),"invalid order");
        check(p.deploy(A,T,false)&&!p.deploy(B,T+1,true)&&A.equals(p.batch())&&
                p.size()==1&&p.hp(0)==20&&p.age(T-1)==0&&p.age(T+1)==1,"first patrol");
        check(!p.fighting(T+139)&&p.fighting(T+140)&&p.fighting(T+539)&&!p.fighting(T+540),"combat window");
        check(!p.report(-1,0)&&!p.report(1,0)&&!p.report(0,-1)&&!p.report(0,Float.NaN)&&
                p.report(0,6.5f)&&!p.report(0,16)&&!p.report(0,6.5f),"health only falls");
        p=renew(p);
        check(p.hp(0)==6.5f&&p.report(0,0)&&p.done()&&!p.report(0,20)&&!p.finish(),"dead patrol");
        check(!p.deploy(A,T+800,true)&&p.deploy(B,T+800,true)&&p.size()==2,"one dispatch per batch");
        check(p.report(0,0)&&!p.done()&&p.hp(1)==20&&p.finish()&&!p.finish(),"one survivor can leave");
        p=renew(p);
        check(!p.deploy(A,T+900,false)&&!p.deploy(B,T+900,true)&&!p.report(1,0),"stale batch or body");
    }
    private static void local()throws IOException{
        var p=new PatrolBook();
        var camp=new RoadCamp();
        check(p.deploy(A,T,true)&&!p.update(T+139,camp,false),"approach");
        check(p.update(T+140,camp,false)&&camp.hp(3)==14&&p.hp(0)==14,"first exchange");
        check(!p.update(T+140,camp,false)&&!p.update(T+139,camp,false),"no replay after rewind");
        check(p.update(T+339,camp,true)&&camp.hp(3)==14&&p.hp(0)==14,"nearby consumes missed rounds");
        camp.report(3,5,0,T+339);
        check(p.report(0,0)&&p.report(1,15.5f),"actual damage");
        p=renew(p);
        camp=RoadCamp.read(compressed(camp.save(new CompoundTag())));
        check(!p.update(T+339,camp,false)&&camp.hp(3)==5&&p.hp(1)==15.5f,"no backfill on departure");
        check(p.update(T+340,camp,false)&&camp.hp(3)==2&&p.hp(1)==9.5f,"one surviving guard");
        check(p.update(T+540,camp,true)&&p.done()&&camp.hp(3)==2&&p.hp(1)==9.5f,"no hidden final strike");
        check(!renew(p).update(T+900,camp,false),"finished after reload");
        p=new PatrolBook();camp=new RoadCamp();
        check(p.deploy(B,T,false)&&p.update(T+700,camp,true)&&p.done()&&
                p.hp(0)==20&&camp.hp(3)==20,"first sample local after entire window");
    }
    private static RoadCamp picket(int mask){
        var c=new RoadCamp();
        for(int i=GUARDS;i<MULE;i++)c.report(i,(mask&(1<<(i-GUARDS)))==0?0:FULL,i==BOWMAN?4:0,T-1);
        return c;
    }
    private static void cadence()throws IOException{
        for(int mask=1;mask<8;mask++)for(boolean two:new boolean[]{false,true}){
            var slow=picket(mask);var fast=picket(mask);
            var p=new PatrolBook();var q=new PatrolBook();
            check(p.deploy(A,T,two)&&q.deploy(A,T,two),"cadence");
            for(int i=0;i<=540;i++){
                p.update(T+i,slow,false);
                if(i==190||i==389)p=renew(p);
            }
            check(q.update(T+9_000,fast,false)&&q.done()&&p.save().equals(q.save()),"same patrol on a time jump");
            check(fast.save(new CompoundTag()).equals(slow.save(new CompoundTag()))&&fast.find()==null,
                    "same camp, timestamps and no personal find");
            if(Integer.bitCount(mask)==1){
                long last=T+140+(two?3:6)*50;
                check(fast.count()==0&&!fast.returnIfAway(last+RoadCamp.PEACE-1,true,false)&&
                        fast.returnIfAway(last+RoadCamp.PEACE,true,false),"relief measured from final blow");
            }
        }
    }
    private static void bridge()throws IOException{
        var j=new BridgeJourney();
        var camp=new RoadCamp();
        var p=camp.patrol;
        check(camp.save(new CompoundTag()).getInt("format")==1,"untouched legacy camp");
        check(j.schedule(540,1100,3,false),"first caravan");
        var plan=j.trip().plan();
        long gate=plan.departure()+plan.intercept();
        check(j.tick(gate,gate,camp.count(),false,false)&&j.trip().stage()==INTERCEPTED&&
                p.deploy(plan.batch(),gate,false),"intercepted on the direct road");
        check(p.update(gate+190,camp,false)&&camp.hp(3)==14&&p.hp(0)==8,"two exchanges");
        var snapshot=compressed(camp.save(new CompoundTag()));
        camp=RoadCamp.read(snapshot);
        p=camp.patrol;
        check(snapshot.getInt("format")==2&&snapshot.equals(camp.save(new CompoundTag()))&&
                !p.update(gate+190,camp,false)&&p.hp(0)==8&&camp.hp(3)==14,"single camp commit, no duplicate hits");
        var broken=snapshot.copy();
        broken.getCompound("watch").putInt("rounds",-1);
        var locked=RoadCamp.read(compressed(broken));
        check(locked.count()==RoadCamp.BROKEN&&locked.save(new CompoundTag()).equals(broken),"preserve damaged camp");
        check(p.update(gate+540,camp,false)&&p.done()&&p.hp(0)==0&&camp.count()==3&&camp.hp(3)==8,
                "a guard wounds the picket but cannot clear three");
        j.tick(gate+BridgeJourney.WAIT,gate+BridgeJourney.WAIT,camp.count(),false,false);
        j.tick(gate+4_000,gate+4_000,camp.count(),false,false);
        check(j.trip().stage()==RETREATED&&j.trip().stolen()==2&&j.tomorrow(8_000,2)==3,"shortage still possible");
        camp=RoadCamp.read(compressed(camp.save(new CompoundTag())));
        p=camp.patrol;
        check(j.schedule(24_540,25_100,camp.count(),false)&&j.trip().plan().woods()&&
                p.deploy(j.trip().plan().batch(),25_000,true)&&p.size()==2,"detour patrol");
        check(p.update(25_600,camp,false)&&camp.count()<3&&camp.find()==null,"patrol uses yesterday's wounds");
    }
    private static void bad(CompoundTag data,Consumer<CompoundTag> edit)throws IOException{
        var t=data.copy();edit.accept(t);
        try{PatrolBook.read(compressed(t));throw new AssertionError("accepted corrupt patrol");}
        catch(IllegalArgumentException expected){rejected++;}
    }
    private static void corrupt()throws IOException{
        var p=new PatrolBook();p.deploy(A,T,false);var t=p.save();
        bad(t,a->a.putInt("v",2));
        bad(t,a->a.putLong("sent",-1));
        bad(t,a->a.putLong("sent",Long.MAX_VALUE));
        bad(t,a->a.putUUID("previous",A));
        bad(t,a->a.remove("batch"));
        bad(t,a->a.putInt("rounds",9));
        bad(t,a->a.putInt("size",2));
        bad(t,a->a.putInt("hp0",20));
        bad(t,a->a.putFloat("hp0",Float.NaN));
        bad(t,a->a.putFloat("hp0",0));
        bad(t,a->a.putFloat("hp0",21));
        bad(t,a->a.putLong("purse",100));
    }
    public static void main(String[] args)throws IOException{
        check(RoadWatch.local(76*76,false)&&!RoadWatch.local(76*76+1,false),"arrival threshold");
        check(!RoadWatch.local(84*84,false)&&RoadWatch.local(84*84,true),"scene owns outward journey");
        check(RoadWatch.local(96*96,true)&&!RoadWatch.local(96*96+1,true),"distant authority");
        deployment();local();cadence();bridge();corrupt();
        System.out.printf("PATROL_BOOK_OK checks=%d compressed=%d rejected=%d%n",checks,reads,rejected);
    }
}
