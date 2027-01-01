package cn.crownatlas;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** A village commission is a premium for two real receipts. The escort and
 * pack ledgers remain the sole owners of cargo, wages and market pressure. */
final class GrainOrders {
    private static final int VERSION=16;
    private static final String KEY="grainOrders",PREVIOUS="beforeGrainOrders";
    private static final long DAY=24_000;
    static final int LOADS=2;
    enum Stage {OPEN,ACTIVE,READY,PAID}
    enum Act {SIGN,CANCEL,CLAIM}
    enum Result {OK,STALE,FULL}
    enum Demand {
        PLENTY(2),NORMAL(4),SHORT(6);
        final int bonus;
        Demand(int bonus){this.bonus=bonus;}
    }
    record View(Stage stage,int done,int bonus){}
    record Quote(UUID owner,View view,Demand demand,long day){}
    private record Entry(long day,int escorted,int hauled,int bonus,boolean paid){
        View view(){
            int done=escorted+hauled;
            return new View(paid?Stage.PAID:done==LOADS?Stage.READY:Stage.ACTIVE,done,bonus);
        }
    }
    private final Map<UUID,Entry> ledger=new TreeMap<>();
    private static final View NONE=new View(Stage.OPEN,0,0);

    View view(UUID owner){
        var e=ledger.get(owner);
        return e==null?NONE:e.view();
    }

    private static Demand demand(VoyageBook book,long clock){
        int now=book.grainPrice(clock),next=book.tomorrowGrain(clock);
        var road=book.bridge.journey;
        var trip=road.trip();
        // Taking the trader's own sacks never unlocks the emergency rate.
        if(road.robbed())return Demand.NORMAL;
        if(now==3||next==3||trip!=null&&(trip.stolen()>0||trip.stage()==BridgeConsignment.Stage.LOST))
            return Demand.SHORT;
        return now==1||next==1?Demand.PLENTY:Demand.NORMAL;
    }

    Quote quote(VoyageBook book,UUID who,long clock){
        if(book==null||book.locked()||book.orders!=this||clock<0||!Freight.carrier(who)||
                book.mounts.issued(who))return null;
        var entry=ledger.get(who);
        long day=Math.max(book.escorts.day(clock),entry==null?0:entry.day);
        if(entry==null||entry.paid&&day>entry.day){
            var d=demand(book,clock);
            return new Quote(who,new View(Stage.OPEN,0,d.bonus),d,day);
        }
        // A signed price cannot be repriced by a dawn or by delivering grain.
        return new Quote(who,entry.view(),Demand.NORMAL,day);
    }

    Result act(VoyageBook book,UUID who,long clock,Quote seen,Act action){
        if(seen==null||action==null||!seen.equals(quote(book,who,clock)))return Result.STALE;
        var v=seen.view;
        switch(action){
            case SIGN->{
                if(v.stage!=Stage.OPEN)return Result.STALE;
                book.credit(who,0);
                ledger.put(who,new Entry(seen.day,0,0,v.bonus,false));
            }
            case CANCEL->{
                if(v.stage!=Stage.ACTIVE)return Result.STALE;
                ledger.remove(who);
                book.setDirty();
            }
            case CLAIM->{
                if(v.stage!=Stage.READY)return Result.STALE;
                if(book.coins(who)>Long.MAX_VALUE-v.bonus)return Result.FULL;
                var e=ledger.get(who);
                book.credit(who,v.bonus);
                ledger.put(who,new Entry(seen.day,e.escorted,e.hauled,e.bonus,true));
            }
        }
        return Result.OK;
    }

    // Invoked once inside the successful delivery transaction, never from
    // a UI event, a packet or a tick. A third receipt still pays its wage.
    void delivered(UUID owner,boolean escort){
        var e=ledger.get(owner);
        if(e==null||e.view().stage!=Stage.ACTIVE)return;
        ledger.put(owner,new Entry(e.day,e.escorted+(escort?1:0),e.hauled+(escort?0:1),e.bonus,false));
    }

    private static CompoundTag row(UUID id,Entry e){
        var t=new CompoundTag();
        t.putUUID("owner",id);
        t.putLong("day",e.day);
        t.putInt("escorted",e.escorted);
        t.putInt("hauled",e.hauled);
        t.putInt("bonus",e.bonus);
        t.putBoolean("paid",e.paid);
        return t;
    }

    void wrap(CompoundTag tag){
        if(ledger.isEmpty()){tag.remove(KEY);tag.remove(PREVIOUS);return;}
        var all=new ListTag();
        ledger.forEach((owner,e)->all.add(row(owner,e)));
        tag.putInt(PREVIOUS,tag.getInt("version"));
        tag.putInt("version",VERSION);
        tag.put(KEY,all);
    }
    int unwrap(CompoundTag tag,int version){
        if(version!=VERSION){
            if(tag.contains(KEY)||tag.contains(PREVIOUS))throw invalid();
            return version;
        }
        int previous=tag.getInt(PREVIOUS);
        var all=tag.getList(KEY,Tag.TAG_COMPOUND);
        if(all.isEmpty()||!tag.contains("version",Tag.TAG_INT)||!tag.contains(PREVIOUS,Tag.TAG_INT)||
                previous<1||previous>=VERSION)throw invalid();
        for(var item:all){
            var t=(CompoundTag)item;
            if(!t.hasUUID("owner"))throw invalid();
            var owner=t.getUUID("owner");
            var e=new Entry(t.getLong("day"),t.getInt("escorted"),t.getInt("hauled"),
                    t.getInt("bonus"),t.getBoolean("paid"));
            // Historical commitments are bounded independently of the live price table.
            if(!Freight.carrier(owner)||e.day<0||e.day>Long.MAX_VALUE/DAY||e.escorted<0||
                    e.hauled<0||(long)e.escorted+e.hauled>LOADS||e.paid&&e.escorted+e.hauled!=LOADS||
                    e.bonus<=0||e.bonus>64||!row(owner,e).equals(t)||ledger.putIfAbsent(owner,e)!=null)throw invalid();
        }
        return previous;
    }
    void verify(VoyageBook book){
        long hauled=0;
        for(var row:ledger.entrySet()){
            var id=row.getKey();
            var e=row.getValue();
            if(!book.account(id)||book.mounts.issued(id)||book.escorts.view(id).delivered<e.escorted)throw invalid();
            hauled+=e.hauled;
        }
        if(hauled>book.land.delivered())throw invalid();
    }
    void clear(){ledger.clear();}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid grain commission");}
}
