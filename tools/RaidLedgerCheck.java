package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.ShipRecord.Job.*;
import static cn.crownatlas.ShipRecord.Stage.*;
import static cn.crownatlas.Freight.*;
import static cn.crownatlas.VoyageBook.LinePay.*;

/** Real in-memory NBT and accounts; no Minecraft server or world is started.
 * The routes are sailed once, then forked across account/hold edge cases. */
public final class RaidLedgerCheck {
    private static final UUID A=new UUID(188,1),B=new UUID(188,2);
    private static int cases,saves,rejected,assertions;
    private static void check(boolean ok){
        if(!ok)throw new AssertionError("case "+cases+" check "+assertions);
        assertions++;
    }
    private static void locked(CompoundTag sample){
        var saved=sample.copy();
        var b=VoyageBook.read(sample);
        check(b.locked()&&b.save(new CompoundTag()).equals(saved));rejected++;
    }
    private static CompoundTag entry(CompoundTag t){
        return t.getList("vessels",Tag.TAG_COMPOUND).getCompound(0);
    }
    private static void broken(CompoundTag receipt){
        var q=receipt.copy();q.remove("base");locked(q);
        q=receipt.copy();q.putInt("version",4);locked(q);
        for(int value:new int[]{-1,0,7}){
            q=receipt.copy();entry(q).putInt("pursuit",value);locked(q);
        }
        q=receipt.copy();entry(q).putLong("time",0);locked(q);
        q=receipt.copy();entry(q).putByte("pursuit",(byte)4);locked(q);
        q=receipt.copy();entry(q).remove("pursuit");locked(q);
        for(long count:new long[]{-1,0,Long.MAX_VALUE}){
            q=receipt.copy();q.getList("purses",Tag.TAG_COMPOUND).getCompound(0).putLong("passages",count);locked(q);
        }
        q=receipt.copy();q.getList("purses",Tag.TAG_COMPOUND).getCompound(0).remove("passages");locked(q);
    }
    private record Path(VesselCourse c,long t){
        static Path until(int a,int b,int distance){
            var c=VesselCourse.start(a,b).order(false,2,0,false);
            long t=0;
            while(!c.arrived()&&c.progress()<distance){c=c.tick();check(++t<80000);}
            return new Path(c,t);
        }
        void apply(ShipRecord v){
            check(v.course.from()==c.from()&&v.course.to()==c.to());
            v.stage=c.arrived()?ARRIVAL:SAILING;v.course=c;v.sailingTicks=t;
        }
    }
    private static void test(int a,int b,Path arrive,Path recover,Path intercept,Path dock,int schema,ShipRecord.Job role,int cargo,int result){
        cases++;
        var book=new VoyageBook();
        var v=new ShipRecord(b);
        check(book.offer(v)&&book.completed(A)==0&&book.completed(B)==0);
        check(book.bookPassage(v,A,PASSAGE,a)&&book.cancel(v,A)&&book.completed(A)==0&&book.coins(A)==6);
        check(book.bookPassage(v,A,HAND,a));
        arrive.apply(v);v.delivered=1;
        check(book.settle(v,A)&&!book.settle(v,A)&&book.completed(A)==1&&book.coins(A)==13);
        if(schema>=2){
            book.atMarket(0);
            check(book.trade(A,book.market().revision,6,Good.SALT,0,Cord.BLUE)==Result.BOUGHT);
            if(schema==3){
                var bale=book.market().pack(A).get(0);
                check(book.trade(A,book.market().revision,7,Good.SALT,bale.serial(),Cord.RED)==Result.SOLD);
            }
        }
        check(book.bookPassage(v,A,role,b));
        check(book.save(new CompoundTag()).getInt("version")==schema);
        var pack=book.market().pack(A);
        v.load=cargo;
        if(schema>1){
            recover.apply(v);
            check(book.recover(v,A,SeaEncounterRoute.sites(a,b).get(0))==PAID);
            check(book.save(new CompoundTag()).getInt("version")==4);
        }
        intercept.apply(v);
        check(book.yieldCargo(v,A)==-1);
        v.raidState=1;
        check(book.yieldCargo(v,B)==-1&&book.yieldCargo(v,null)==-1);
        boolean cede=result==4;
        long money=book.coins(A);
        if(cede&&schema==1&&cargo==0){
            // Zero and one silver must both be legal terminal outcomes.
            long keep=role==PASSAGE?3:role==WATCH?1:0;
            book.credit(A,keep-money);money=keep;
        }
        int charged=cede&&cargo==0?(int)Math.min(2,money):0;
        int left=cargo-(cede&&cargo>0?1:0);
        int receipts=v.salvaged;
        if(cede){
            long revision=v.revision;
            check(book.yieldCargo(v,A)==(cargo>0?3:charged)&&v.revision==revision+1);
        }else v.raidState=result;
        if(result!=1)for(int i=0;i<4;i++)check(book.yieldCargo(v,A)==-1);
        CompoundTag saved=book.save(new CompoundTag());
        check(saved.getInt("version")==5&&saved.getInt("base")==schema);
        if(cases==1)broken(saved);
        var copy=VoyageBook.read(saved);
        check(!copy.locked()&&copy.completed(A)==1&&copy.completed(B)==0);
        check(copy.yieldCargo(v,A)==-1);
        book=copy;v=copy.find(v.id);saves++;
        check(v!=null&&v.raidState==result&&v.load==left&&v.salvaged==receipts);
        check(book.market().pack(A).equals(pack)&&book.coins(A)==money-charged);
        check(!book.settle(v,A)&&!book.cancel(v,A));
        if(result==1){
            check(!v.raid.underway()&&v.course.anchor());
            v.raidState=6; // Simulate RaidRun.finish on missing transient attackers.
        }
        check(book.yieldCargo(v,A)==-1);
        dock.apply(v);
        if(left>0)check(!book.settle(v,A));
        v.delivered=left;v.load=0;
        int due=switch(role){case PASSAGE->0;case HAND->4+left*3;case CAPTAIN->6+left*2;case WATCH->5;};
        check(v.wage()==due);
        copy=VoyageBook.read(book.save(new CompoundTag()));saves++;
        v=copy.find(v.id);
        check(!copy.locked()&&copy.settle(v,A)&&!copy.settle(v,A));
        check(copy.completed(A)==2&&copy.coins(A)==money-charged+due&&v.raidState==0);
        var finalTag=copy.save(new CompoundTag());
        check(finalTag.getInt("version")==schema&&!finalTag.contains("base"));
        var done=VoyageBook.read(finalTag);saves++;
        check(!done.locked()&&done.completed(A)==2&&done.completed(B)==0&&done.coins(A)==money-charged+due);
    }
    public static void main(String...args){
        for(int leg:new int[]{45,54,67,76,78,87}){
            int a=leg/10,b=leg%10;
            var arrive=Path.until(b,a,Integer.MAX_VALUE);
            var recover=Path.until(a,b,SeaEncounterRoute.sites(a,b).get(0).along());
            var intercept=Path.until(a,b,OffingCourse.station(a,b));
            var dock=Path.until(a,b,Integer.MAX_VALUE);
            check(recover.t<intercept.t&&intercept.t<dock.t);
            for(int schema=1;schema<=3;schema++)for(var role:ShipRecord.Job.values()){
                int[] cargo=role==HAND?new int[]{1,6}:role==CAPTAIN?new int[]{0,1,6}:new int[]{0};
                for(int load:cargo)for(int result=1;result<=6;result++)
                    test(a,b,arrive,recover,intercept,dock,schema,role,load,result);
            }
        }
        System.out.printf("RaidLedgerCheck legs=6 cases=%d reloads=%d rejected=%d checks=%d%n",cases,saves,rejected,assertions);
    }
}
