package cn.crownatlas;

import cn.crownatlas.trade.TradeLedger.Account;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import static cn.crownatlas.Freight.*;

/** Stored in the voyage file so cash, ownership and the materialised hold
 * are recovered from one snapshot. No second copy in the player inventory. */
final class FreightSave {
    static final String KEY="handCargo";
    private FreightSave(){}
    static CompoundTag write(Freight f){
        CompoundTag t=new CompoundTag();
        // Keep the original format when no buyer is awaiting a new order.
        // Older readers must preserve an unfamiliar live order, not erase it.
        t.putInt("version",f.orders.isEmpty()?1:2);t.putLong("revision",f.revision);t.putLong("period",f.period);
        if(!f.orders.isEmpty()){
            var orders=new ListTag();
            for(var g:GOODS){
                var order=f.orders.get(g);
                if(order==null)continue;
                var row=new CompoundTag();
                row.putString("good",g.name());row.putLong("opened",order.opened());
                row.putBoolean("cleared",order.cleared());
                orders.add(row);
            }
            t.put("orders",orders);
        }
        for(var g:GOODS){
            long[] data=new long[2*PORTS];
            for(int i=0;i<PORTS;i++){
                var a=f.counter(g,i+FIRST);
                data[2*i]=a.units();data[2*i+1]=a.coins();
            }
            t.putLongArray(g.name(),data);
        }
        var owners=new ListTag();
        for(var e:f.packs.entrySet()){
            var owner=new CompoundTag();
            owner.putUUID("player",e.getKey());
            ListTag lots=new ListTag();
            for(var b:e.getValue()){
                var lot=new CompoundTag();
                lot.putLong("serial",b.serial());
                lot.putString("good",b.good().name());
                lot.putString("cord",b.cord().name());
                lot.putInt("rumour",b.rumour());
                lots.add(lot);
            }
            owner.put("lots",lots);owners.add(owner);
        }
        t.put("carriers",owners);
        return t;
    }
    private static ListTag list(CompoundTag tag,String key){
        if(!(tag.get(key) instanceof ListTag items)||!items.isEmpty()&&items.getElementType()!=Tag.TAG_COMPOUND)
            throw new IllegalArgumentException("bad "+key);
        return items;
    }
    static Freight read(CompoundTag t){
        int version=t.getInt("version");
        if(!t.contains("version",Tag.TAG_INT)||(version!=1&&version!=2)||
                !t.contains("revision",Tag.TAG_LONG)||!t.contains("period",Tag.TAG_LONG)||
                t.contains("orders")!=(version==2))throw new IllegalArgumentException("unknown freight record");
        var orders=new EnumMap<Good,Order>(Good.class);
        if(version==2){
            var rows=list(t,"orders");
            if(rows.isEmpty()||rows.size()>GOODS.length)throw new IllegalArgumentException("order count");
            for(var row:rows){
                var entry=(CompoundTag)row;
                if(!entry.contains("opened",Tag.TAG_LONG)||!entry.contains("cleared",Tag.TAG_BYTE)||
                        (entry.getByte("cleared")&~1)!=0)throw new IllegalArgumentException("buyer order");
                var g=Good.valueOf(entry.getString("good"));
                if(orders.put(g,new Order(entry.getLong("opened"),entry.getBoolean("cleared")))!=null)
                    throw new IllegalArgumentException("duplicate buyer order");
            }
        }
        var tally=new Account[GOODS.length*PORTS];
        var people=new HashMap<UUID,List<Bale>>();
        for(var g:GOODS){
            long[] data=t.getLongArray(g.name());
            if(data.length!=2*PORTS)throw new IllegalArgumentException("port accounts");
            for(int i=0;i<PORTS;i++)tally[g.ordinal()*PORTS+i]=new Account(data[2*i],QUANTITY,data[2*i+1]);
        }
        var carriers=list(t,"carriers");
        if(carriers.size()>GOODS.length*QUANTITY)throw new IllegalArgumentException("too many parcels");
        for(var entry:carriers){
            var owner=(CompoundTag)entry;
            var lots=list(owner,"lots");
            var goods=new ArrayList<Bale>(2);
            if(!owner.hasUUID("player")||lots.size()<1||lots.size()>2)throw new IllegalArgumentException("carrier");
            for(var part:lots){
                var item=(CompoundTag)part;
                if(!item.contains("serial",Tag.TAG_LONG)||!item.contains("rumour",Tag.TAG_INT))throw new IllegalArgumentException("serial");
                goods.add(new Bale(item.getLong("serial"),Good.valueOf(item.getString("good")),
                        Cord.valueOf(item.getString("cord")),item.getInt("rumour")));
            }
            if(people.put(owner.getUUID("player"),goods)!=null)throw new IllegalArgumentException("duplicate owner");
        }
        return Freight.restore(t.getLong("revision"),t.getLong("period"),tally,people,orders);
    }
}
