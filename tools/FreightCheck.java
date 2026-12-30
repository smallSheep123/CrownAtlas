package cn.crownatlas;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.Freight.*;
import static cn.crownatlas.Freight.Good.*;
import static cn.crownatlas.Freight.Cord.*;
import static cn.crownatlas.Freight.Result.*;

/** Counter changes, purse changes and reloaded parcel identity are checked together. */
public final class FreightCheck {
    private static final UUID USER=new UUID(11,1),SECOND=new UUID(11,2);
    private static void check(boolean value){if(!value)throw new AssertionError();}
    private static Freight reload(Freight f){
        var t=FreightSave.write(f);
        var same=FreightSave.read(t.copy());
        check(t.equals(FreightSave.write(same)));
        return same;
    }
    private static void bad(CompoundTag t){
        try{FreightSave.read(t);throw new AssertionError("accepted damaged cargo");}
        catch(IllegalArgumentException expected){}
    }
    private static long silver(Freight f,long cash){
        long result=cash;
        for(var g:GOODS)for(int p=FIRST;p<FIRST+PORTS;p++)result+=f.counter(g,p).coins();
        return result;
    }
    public static void main(String[] args){
        for(var g:GOODS)for(var knot:CORDS){
            Freight f=Freight.open();
            var shortCash=f.trade(USER,g.cost-1,0,g.home,g,0,knot);
            check(shortCash.after()==f&&shortCash.result()==POOR);
            var sale=f.trade(USER,6,0,g.home,g,0,knot);
            check(sale.result()==BOUGHT&&sale.cash()==6-g.cost);
            f=reload(sale.after());
            long id=f.pack(USER).get(0).serial();
            check(f.trade(SECOND,8,f.revision,g.buyer,g,id,knot).result()==STALE);
            check(f.trade(USER,8,0,g.home,g,0,knot).result()==STALE);
            check(f.trade(USER,8,f.revision,g.buyer,g,0,knot).result()==AWAY);
            check(f.trade(USER,8,f.revision,-1,g,id,knot).result()==AWAY);
            check(f.trade(USER,Long.MAX_VALUE,f.revision,g.buyer,g,id,knot).result()==WAIT);
            check(f.trade(USER,sale.cash(),f.revision,g.home,g,id,knot).cash()==5);
            check(f.receipt(USER,false)!=0&&Freight.worn(f.receipt(USER,false))==f.stamp(USER));
            check(Freight.worn(f.receipt(USER,true))==0&&Freight.note(f.receipt(USER,true),0)==g.cost+3);
            int mark=f.stamp(USER);check(kind(mark,0)==g&&cord(mark,0)==knot&&kind(mark,1)==null);
            var two=f.trade(USER,sale.cash(),f.revision,g.home,g,0,BLUE);
            check(two.result()==BOUGHT);
            f=reload(two.after());
            check(f.trade(USER,100,f.revision,g.home,g,0,RED).result()==FULL);
            check(kind(f.stamp(USER),1)==g&&cord(f.stamp(USER),1)==BLUE);
            long id2=f.pack(USER).get(1).serial();
            var a=f.trade(USER,two.cash(),f.revision,g.buyer,g,id,knot);
            check(a.result()==SOLD&&a.cash()==9-g.cost);
            f=reload(a.after());
            check(f.trade(USER,a.cash(),f.revision,g.buyer,g,id,knot).result()==STALE);
            var b=f.trade(USER,a.cash(),f.revision,g.buyer,g,id2,knot);
            check(b.cash()==11&&b.result()==SOLD&&b.after().stamp(USER)==0);
            f=reload(b.after());
            check(f.price(g,g.buyer)==g.cost+1);
            check(f.advance(TURN-1)==f&&f.advance(TURN).price(g,g.buyer)==g.cost+2);
            check(reload(f.advance(Long.MAX_VALUE)).price(g,g.buyer)==g.cost+3);
            var bad=FreightSave.write(two.after());
            bad.getList("carriers",10).getCompound(0).getList("lots",10).getCompound(1).putLong("serial",id);
            bad(bad);
            bad=FreightSave.write(a.after());bad.remove(g.name());bad(bad);
            bad=FreightSave.write(a.after());bad.remove("period");bad(bad);
        }
        Random rng=new Random(132);
        Freight f=Freight.open();long now=0;int accepted=0;
        long[] wallets=new long[32];Arrays.fill(wallets,215);
        for(int tick=0;tick<60000;tick++){
            int j=rng.nextInt(wallets.length);
            UUID user=new UUID(2,j);var bag=f.pack(user);
            boolean sell=!bag.isEmpty()&&rng.nextBoolean();
            var lot=sell?bag.get(rng.nextInt(bag.size())):null;
            Good g=sell?lot.good():GOODS[rng.nextInt(GOODS.length)];
            int p=sell?rng.nextInt(PORTS)+FIRST:g.home;
            var receipt=f.trade(user,wallets[j],f.revision,p,g,sell?lot.serial():0,RED);
            check(silver(f,wallets[j])==silver(receipt.after(),receipt.cash()));
            if(receipt.after()!=f){
                accepted++;
                check(receipt.after().trade(user,receipt.cash(),f.revision,p,g,sell?lot.serial():0,BLUE).result()==STALE);
            }
            f=receipt.after();wallets[j]=receipt.cash();
            now+=rng.nextInt(721);
            if(tick%19==0)f=reload(f.advance(now));
        }
        check(accepted>12000);
        System.out.println("FREIGHT_CHECK offers=60000 accepted="+accepted+" colours=18 wallet=conserved");
    }
}
