package cn.crownatlas;

import cn.crownatlas.trade.TradeLedger;
import cn.crownatlas.trade.TradeLedger.Account;
import cn.crownatlas.trade.TradeLedger.Key;
import cn.crownatlas.trade.TradeLedger.Quote;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import static cn.crownatlas.BridgeConsignment.*;
import static cn.crownatlas.trade.TradeLedger.Side.BUY_AT_SOURCE;

/** One immutable consignment snapshot. The opening receipt is needed for
 * validation. Only the current ledger is spendable. No ticket is persisted. */
final class BridgeCargoTag {
    private static final int MAX_CREW=16;
    private BridgeCargoTag(){}

    static CompoundTag write(BridgeConsignment trip){
        if(trip==null||trip.crew().size()>MAX_CREW)throw invalid();
        var s=trip.snapshot();
        var plan=s.plan();
        var t=new CompoundTag();
        t.putInt("v",s.version());
        t.putUUID("world",plan.world());
        t.putUUID("batch",plan.batch());
        t.putUUID("owner",plan.owner());
        t.putBoolean("woods",plan.woods());
        t.putLong("departure",plan.departure());
        t.putLong("intercept",plan.intercept());
        t.putLong("arrival",plan.arrival());
        // Keep the original order independent of the surviving crew:
        // restore can then detect a missing slot or replaced traveller.
        t.put("initialCrew",crew(plan.crew()));
        t.put("crew",crew(s.crew()));
        // The quote, receipt and ledger must all have the same key.
        // A plan only admits a purchase at the source.
        var q=plan.load();
        var buy=new CompoundTag();
        buy.putString("source",q.key().source());
        buy.putString("cart",q.key().cart());
        buy.putString("destination",q.key().destination());
        buy.putString("good",q.key().good());
        buy.putLong("event",q.event());
        buy.putLong("revision",q.revision());
        buy.putLong("units",q.units());
        buy.putLong("unitPrice",q.unitPrice());
        t.put("buy",buy);
        t.putLong("sellPrice",plan.sellPrice());
        t.put("opening",ledger(s.opening()));
        t.put("ledger",ledger(s.ledger()));
        t.putString("side",s.side().name());
        t.putString("stage",s.stage().name());
        t.putLong("revision",s.revision());
        t.putLong("time",s.time());
        t.putLong("progress",s.progress());
        t.putLong("stolen",s.stolen());
        if(s.distributed()!=0)t.putLong("distributed",s.distributed());
        return t;
    }

    static BridgeConsignment read(UUID world,CompoundTag t){
        if(world==null||t==null||!world.equals(id(t,"world")))throw invalid();
        var initial=crew(t.getList("initialCrew",Tag.TAG_COMPOUND));
        var current=crew(t.getList("crew",Tag.TAG_COMPOUND));
        var buy=t.getCompound("buy");
        var key=new Key(buy.getString("source"),buy.getString("cart"),buy.getString("destination"),buy.getString("good"));
        var quote=new Quote(key,buy.getLong("event"),buy.getLong("revision"),BUY_AT_SOURCE,
                buy.getLong("units"),buy.getLong("unitPrice"));
        var plan=new Plan(world,id(t,"batch"),id(t,"owner"),t.getBoolean("woods"),
                t.getLong("departure"),t.getLong("intercept"),t.getLong("arrival"),initial,quote,t.getLong("sellPrice"));
        var save=new Snapshot(t.getInt("v"),plan,ledger(key,t.getCompound("opening")),ledger(key,t.getCompound("ledger")),
                Side.valueOf(t.getString("side")),Stage.valueOf(t.getString("stage")),
                t.getLong("revision"),t.getLong("time"),t.getLong("progress"),current,t.getLong("stolen"),
                t.getLong("distributed"));
        var trip=BridgeConsignment.restore(world,save);
        // Getters permit missing zeroes and numeric coercion. Require the
        // canonical form, including exact nested types and no extra fields.
        if(!write(trip).equals(t))throw invalid();
        return trip;
    }

    private static UUID id(CompoundTag tag,String key){
        if(!tag.hasUUID(key))throw invalid();
        return tag.getUUID(key);
    }
    private static ListTag crew(List<Member> members){
        var slots=new ListTag();
        for(var member:members){
            var slot=new CompoundTag();
            slot.putUUID("id",member.id());
            slot.putFloat("hp",member.hp());
            slots.add(slot);
        }
        return slots;
    }
    private static List<Member> crew(ListTag slots){
        if(slots.isEmpty()||slots.size()>MAX_CREW)throw invalid();
        var members=new ArrayList<Member>(slots.size());
        for(int i=0;i<slots.size();i++){
            var slot=slots.getCompound(i);
            members.add(new Member(id(slot,"id"),slot.getFloat("hp")));
        }
        return members;
    }
    private static CompoundTag ledger(TradeLedger ledger){
        var t=new CompoundTag();
        t.putLong("revision",ledger.revision());
        t.putLong("lastEvent",ledger.lastEvent());
        t.put("source",account(ledger.source()));
        t.put("cart",account(ledger.cart()));
        t.put("destination",account(ledger.destination()));
        return t;
    }
    private static TradeLedger ledger(Key key,CompoundTag t){
        return new TradeLedger(key,t.getLong("revision"),t.getLong("lastEvent"),
                account(t.getCompound("source")),account(t.getCompound("cart")),account(t.getCompound("destination")));
    }
    private static CompoundTag account(Account account){
        var t=new CompoundTag();
        t.putLong("units",account.units());
        t.putLong("capacity",account.capacity());
        t.putLong("coins",account.coins());
        return t;
    }
    private static Account account(CompoundTag t){
        return new Account(t.getLong("units"),t.getLong("capacity"),t.getLong("coins"));
    }
    private static IllegalArgumentException invalid(){
        return new IllegalArgumentException("invalid bridge cargo snapshot");
    }
}
