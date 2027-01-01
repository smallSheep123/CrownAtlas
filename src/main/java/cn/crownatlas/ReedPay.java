package cn.crownatlas;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** The front already records each soldier's victories. Only the purse
 * records payment, alongside the silver, keyed by soldier and encounter.
 * Re-enlisting or changing banners cannot mint a new receipt. */
final class ReedPay {
    static final int AWARD=6;
    private static final int VERSION=19;
    private static final String KEY="reedPayments",PREVIOUS="beforeReedPayments";
    record View(int unpaid,int amount,long silver){
        boolean fits(){return unpaid>0&&amount>0&&silver>=0&&silver<=Long.MAX_VALUE-amount;}
    }
    record Offer(UUID who,UUID batch,int side,UUID victory,View view){}
    private record Receipt(int side,int amount){}
    private final Map<UUID,Map<UUID,Receipt>> rows=new TreeMap<>();

    boolean paid(UUID who,UUID battle){
        return who!=null&&battle!=null&&rows.getOrDefault(who,Map.of()).containsKey(battle);
    }
    Offer quote(VoyageBook b,ReedFront f,UUID who,int side){
        if(b==null||b.payments!=this||b.locked()||f==null||!Freight.carrier(who)||b.mounts.issued(who)||
                b.escorts.active(who)||b.contract(who)!=null||who.equals(b.packWork.helper()))return null;
        var history=f.payroll(who,side);
        if(history.isEmpty())return null;
        var claimed=rows.getOrDefault(who,Map.of());
        // A gate restored from a different backup may lack paid battles.
        // Don't infer a new entitlement from an inconsistent victory total.
        for(var entry:claimed.entrySet())
            if(history.getOrDefault(entry.getKey(),0)!=entry.getValue().side)return null;
        UUID first=null;
        int count=0;
        for(var entry:history.entrySet()){
            var id=entry.getKey();
            if(entry.getValue()!=side||claimed.containsKey(id))continue;
            if(first==null)first=id;
            count++;
        }
        return first==null?null:new Offer(who,f.batch(),side,first,new View(count,AWARD,b.coins(who)));
    }
    boolean collect(VoyageBook b,ReedFront f,UUID who,int side,Offer seen){
        if(seen==null||!seen.view.fits()||!seen.equals(quote(b,f,who,side)))return false;
        b.credit(who,seen.view.amount);
        rows.computeIfAbsent(who,k->new TreeMap<>()).put(seen.victory,new Receipt(side,seen.view.amount));
        return true;
    }

    private static CompoundTag row(UUID who,UUID battle,Receipt r){
        var t=new CompoundTag();
        t.putUUID("player",who);t.putUUID("battle",battle);
        t.putInt("side",r.side);t.putInt("amount",r.amount);
        return t;
    }
    void wrap(CompoundTag t){
        if(rows.isEmpty()){t.remove(KEY);t.remove(PREVIOUS);return;}
        var payments=new ListTag();
        rows.forEach((who,list)->list.forEach((battle,r)->payments.add(row(who,battle,r))));
        t.putInt(PREVIOUS,t.getInt("version"));t.putInt("version",VERSION);t.put(KEY,payments);
    }
    int unwrap(CompoundTag t,int current){
        if(current!=VERSION){
            if(t.contains(KEY)||t.contains(PREVIOUS))throw invalid();
            return current;
        }
        int before=t.getInt(PREVIOUS);
        var list=t.getList(KEY,Tag.TAG_COMPOUND);
        if(!t.contains("version",Tag.TAG_INT)||!t.contains(PREVIOUS,Tag.TAG_INT)||
                before<1||before>=VERSION||list.isEmpty())throw invalid();
        for(Tag item:list){
            var entry=(CompoundTag)item;
            var who=entry.getUUID("player");
            var battle=entry.getUUID("battle");
            var receipt=new Receipt(entry.getInt("side"),entry.getInt("amount"));
            // Prices are tunable. A historical payment has its own amount.
            if(!Freight.carrier(who)||!Freight.carrier(battle)||receipt.side<1||receipt.side>2||
                    receipt.amount<=0||receipt.amount>1_000_000||!row(who,battle,receipt).equals(entry)||
                    rows.computeIfAbsent(who,k->new TreeMap<>()).putIfAbsent(battle,receipt)!=null)throw invalid();
        }
        return before;
    }
    void verify(VoyageBook b){
        for(var who:rows.keySet())if(!b.account(who)||b.mounts.issued(who))throw invalid();
    }
    void clear(){rows.clear();}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid Reed pay receipt");}
}
