package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.ShipRecord.Job.*;
import static cn.crownatlas.ShipRecord.Stage.*;

/** Exercise the actual ticket mutator, stale references and arrival
 * settlement. Route states forked here were sailed from their own berth.
 * No player, server command, or on-disk world is involved. */
public final class ProtectionContractCheck {
    private static final UUID OWNER=new UUID(180,1),OTHER=new UUID(180,2);
    private static int count,refusals,tickets,settled,premiums;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError("protection case "+tickets+" check "+count+" "+why);
        count++;
    }
    private static void refused(VoyageBook b,ShipRecord v,UUID actor,boolean active){
        var before=b.save(new CompoundTag());
        check(!b.protect(v,actor,active),"accepted stale, duplicate, or unauthorised order");
        check(before.equals(b.save(new CompoundTag())),"rejected order changed the ledger");refusals++;
    }
    private static void toggle(VoyageBook b,ShipRecord v,boolean active){
        long cash=b.coins(OWNER);
        check(b.protect(v,OWNER,active)&&v.protection==active&&v.stage==SIGNED,"toggle");
        check(v.protectionPay()==0&&b.coins(OWNER)==cash&&b.completed(OWNER)==0,"signing moved money");
        refused(b,v,OWNER,active);refused(b,v,OTHER,!active);
    }
    private static VoyageBook reload(VoyageBook b,ShipRecord v){
        var tag=b.save(new CompoundTag());
        var stored=tag.getList("vessels",Tag.TAG_COMPOUND).getCompound(0);
        check(stored.getBoolean("protection")==v.protection,"missing ticket flag");
        var copy=VoyageBook.read(tag.copy());var row=copy.find(v.id);
        check(!copy.locked()&&row!=null&&row.protection==v.protection&&row.raidState==v.raidState&&
                row.run==v.run&&row.job==v.job&&row.stage==v.stage&&row.revision==v.revision&&
                copy.completed(OWNER)==b.completed(OWNER)&&copy.coins(OWNER)==b.coins(OWNER),"lost contract");
        refused(copy,v,OWNER,!v.protection);
        return copy;
    }
    private static void test(int from,int to,ShipRecord.Job role,int result,VesselCourse mark,
                             long sight,VesselCourse dock,long arrival){
        tickets++;
        var b=new VoyageBook();var v=new ShipRecord(from);
        check(b.offer(v),"offer");refused(b,v,OWNER,true);
        check(b.bookPassage(v,OWNER,role,to)&&!v.protection,"plain booking");
        long money=role==PASSAGE?3:6;
        check(b.coins(OWNER)==money,"fare");
        refused(b,v,OTHER,true);refused(b,v,null,true);refused(b,v,OWNER,false);
        if(role!=WATCH&&role!=CAPTAIN){
            refused(b,v,OWNER,true);
            check(b.cancel(v,OWNER)&&b.coins(OWNER)==6,"ordinary cancellation");
            return;
        }
        toggle(b,v,true);
        b=reload(b,v);v=b.find(v.id);
        toggle(b,v,false);
        b=reload(b,v);v=b.find(v.id);
        toggle(b,v,true);
        check(b.cancel(v,OWNER)&&!v.protection&&b.completed(OWNER)==0&&b.coins(OWNER)==money,"cancel");
        refused(b,v,OWNER,true);
        check(b.bookPassage(v,OWNER,role,to)&&!v.protection&&v.run==2,"fresh ticket");
        toggle(b,v,true);
        v.stage=SAILING;v.course=mark;v.sailingTicks=sight;
        refused(b,v,OWNER,false);refused(b,v,OWNER,true);
        v.raidState=1;
        check(v.protectionPay()==0&&b.coins(OWNER)==money,"contact paid early");
        if(result==4){
            check(b.yieldCargo(v,OWNER)==2&&b.yieldCargo(v,OWNER)==-1,"surrender charged twice");
            money-=2;
        }else v.raidState=result;
        int award=result==2||result==3||result==5?6:0;
        check(v.protectionPay()==award&&v.wage()==0&&b.coins(OWNER)==money,"unsettled amount");
        check(!b.settle(v,OWNER)&&!b.cancel(v,OWNER)&&b.completed(OWNER)==0,"closed at sea");
        b=reload(b,v);v=b.find(v.id);
        check(v.protectionPay()==award&&b.coins(OWNER)==money,"reloaded amount");
        v.course=dock;v.stage=ARRIVAL;v.sailingTicks=arrival;
        b=reload(b,v);v=b.find(v.id);
        int due=(role==WATCH?5:6)+award;
        check(v.wage()==due&&!b.settle(v,OTHER),"wrong job premium");
        refused(b,v,OWNER,false);
        check(b.settle(v,OWNER)&&!b.settle(v,OWNER)&&b.completed(OWNER)==1&&
                b.coins(OWNER)==money+due&&!v.protection&&v.protectionPay()==0&&v.raidState==0,
                "paid twice or protection persisted");
        // Occupied voyages are durable; free berths materialize afresh.
        b=VoyageBook.read(b.save(new CompoundTag()));
        check(!b.locked()&&b.find(v.id)==null&&b.contract(OWNER)==null&&!b.settle(v,OWNER)&&
                b.completed(OWNER)==1&&b.coins(OWNER)==money+due,"stale paid berth");
        v=new ShipRecord(to);
        check(b.offer(v)&&b.bookPassage(v,OWNER,role,from)&&!v.protection,"plain return");
        v.stage=SAILING;
        for(int n=0;n<=6;n++){
            v.raidState=n;
            check(v.protectionPay()==0,"uncontracted bonus");
        }
        v.raidState=0;settled++;
        if(award>0)premiums++;
    }
    public static void main(String...args){
        for(int leg:new int[]{45,54,67,76,78,87}){
            int from=leg/10,to=leg%10;
            var c=VesselCourse.start(from,to).order(false,2,0,false);
            long time=0;
            while(c.progress()<OffingCourse.station(from,to,true)+300){c=c.tick();check(++time<5000,"approach");}
            var mark=c;long sight=time;
            while(!c.arrived()){c=c.tick();check(++time<80000,"arrival");}
            for(var role:ShipRecord.Job.values())for(int result:new int[]{0,2,3,4,5,6})
                test(from,to,role,result,mark,sight,c,time);
        }
        check(tickets==144&&settled==72&&premiums==36,"matrix");
        System.out.printf("ProtectionContractCheck tickets=%d rejected=%d settled=%d premiums=%d checks=%d%n",
                tickets,refusals,settled,premiums,count);
    }
}
