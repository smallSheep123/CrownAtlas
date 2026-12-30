package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

/** No simulated delivery receipts or player state. The inputs are a balanced
 * physical consignment and the price already calculated by the player's ledger. */
public final class BridgeMarketCheck {
    private static int checks,loads,rejected;
    private static void check(boolean ok,String failure){
        if(!ok)throw new AssertionError(failure);
        checks++;
    }
    private static BridgeMarket reload(BridgeMarket m)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(m.save(),bytes);
        var t=NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        var copy=BridgeMarket.read(t);
        check(copy.save().equals(m.save()),"binary round trip");
        t.putLong("serial",-1);
        check(copy.serial()==m.serial(),"retained a live tag");
        return copy;
    }
    private static void reject(CompoundTag t){
        try{BridgeMarket.read(t);throw new AssertionError("accepted "+t);}
        catch(IllegalArgumentException expected){rejected++;}
    }
    private static void cargo(){
        var empty=BridgeMarket.open();
        for(int n=1;n<=64;n++)for(int stored=0;stored<=n;stored++)for(int lost=0;lost<=n-stored;lost++){
            int home=n-stored-lost;
            var m=empty.finish(1,23999,n,stored,lost,home);
            check(m!=empty&&m.serial()==1&&empty.serial()==0,"immutable batch");
            check(m.finish(1,24000,n,stored,lost,home)==m,"duplicate on new day");
            check(empty.finish(1,1,n,stored,lost,home+1)==empty,"extra bag");
            check(empty.finish(1,1,n,stored,lost,home-1)==empty,"missing bag");
            for(int base=1;base<=3;base++){
                int expected=stored>=lost+2?Math.max(1,base-1):lost>=stored+2?Math.min(3,base+1):base;
                check(m.quote(23999,base)==base&&m.tomorrow(23999,base)==expected,"early impact");
                check(m.quote(24000,base)==expected&&m.quote(47999,base)==expected,"wrong price");
                check(m.tomorrow(24000,base)==base&&m.quote(48000,base)==base,"price persisted");
            }
            loads++;
        }
        check(loads==47904,"cargo coverage");
    }
    private static void days()throws IOException{
        var m=reload(BridgeMarket.open());
        check(m.serial()==0&&m.quote(0,2)==2&&m.tomorrow(0,2)==2,"initial price");
        check(m.quote(0,Integer.MIN_VALUE)==2&&m.tomorrow(0,Integer.MAX_VALUE)==2,"default");
        for(long bad:new long[]{Long.MIN_VALUE,-1,0,2,Long.MAX_VALUE})
            check(m.finish(bad,10,4,4,0,0)==m,"wrong first serial");
        check(m.finish(1,-1,4,4,0,0)==m,"negative time");
        for(int[] bad:new int[][]{{0,0,0,0},{65,65,0,0},{4,-1,2,3},{4,2,-1,3},{4,2,3,-1},
                {4,Integer.MAX_VALUE,Integer.MAX_VALUE,6}})
            check(m.finish(1,1,bad[0],bad[1],bad[2],bad[3])==m,"invalid manifest");
        m=reload(m.finish(1,10,4,1,0,3));
        check(m.tomorrow(10,2)==2,"one bag");
        m=reload(m.finish(2,15,4,1,0,3));
        check(m.tomorrow(15,2)==1,"two small arrivals");
        m=reload(m.finish(3,15,4,0,2,2));
        check(m.tomorrow(15,2)==2,"opposite loads did not cancel");
        m=m.finish(4,35,4,4,0,0).finish(5,23999,4,0,0,4);
        check(m.serial()==5&&m.tomorrow(23999,2)==1,"turnaround changed supply");
        m=reload(m.finish(6,24000,4,0,4,0));
        check(m.quote(24000,2)==1&&m.tomorrow(24000,2)==3,"overlapping days");
        check(m.quote(0,2)==1&&m.tomorrow(0,2)==3,"reopened old board");
        check(m.finish(7,23999,4,4,0,0)==m&&m.finish(8,40000,4,4,0,0)==m,"rollback or gap");
        var before=m.save();
        check(m.quote(Long.MAX_VALUE,2)==2&&m.tomorrow(Long.MAX_VALUE,2)==2&&m.save().equals(before),
                "reading the board mutated it");
        m=reload(m.finish(7,48000,4,3,1,0));
        check(m.quote(48000,2)==3&&m.tomorrow(48000,2)==1,"partial arrival");
        check(m.finish(8,47999,4,0,4,0)==m,"old settlement after reload");
        m=reload(m.finish(8,96000,4,1,2,1));
        check(m.quote(96000,2)==2&&m.tomorrow(96000,2)==2,"old grain crossed a skipped day");
        check(m.finish(9,95999,4,4,0,0)==m,"backward clock");
        m=m.finish(9,97000,4,0,4,0);
        check(m.finish(10,96500,4,4,0,0)==m,"same-day rollback");
    }
    private static void damaged(){
        reject(null);reject(new CompoundTag());
        var original=BridgeMarket.open().finish(1,24_000,4,4,0,0).save();
        for(String key:original.getAllKeys()){
            var t=original.copy();t.remove(key);reject(t);
            t=original.copy();t.putDouble(key,original.getDouble(key));reject(t);
        }
        var t=original.copy();t.putInt("v",2);reject(t);
        t=original.copy();t.putLong("playerReceipts",1);reject(t);
        t=original.copy();t.putLong("clock",-1);reject(t);
        for(long serial:new long[]{0,-1,Long.MIN_VALUE}){
            t=original.copy();t.putLong("serial",serial);reject(t);
        }
        for(long balance:new long[]{-65,65,Long.MIN_VALUE,Long.MAX_VALUE}){
            t=original.copy();t.putLong("pending",balance);reject(t);
        }
        for(int today:new int[]{-2,-1,1,2}){
            t=original.copy();t.putInt("today",today);reject(t);
        }
        t=original.copy();t.putLong("serial",2);t.putInt("today",1);t.putLong("clock",23999);reject(t);
        t.putLong("clock",24000);t.putLong("pending",65);reject(t);
    }
    public static void main(String[] args)throws IOException{
        cargo();days();damaged();
        System.out.printf("BRIDGE_MARKET_OK loads=%d checks=%d badTags=%d prices=1..3 nbt=compressed%n",
                loads,checks,rejected);
    }
}
