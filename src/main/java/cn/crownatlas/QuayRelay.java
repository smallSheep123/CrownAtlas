package cn.crownatlas;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** One inland counter. The desk, the foot porter and each volunteer
 * transfer custody, never an item stack. No history or expiry clock. */
final class QuayRelay {
    static final String KEY="whiteSail";
    static final int PAYMENT=1;
    static final int CAPACITY=256;
    enum Kind { LETTER, HERBS }
    record Bag(long serial,int source) {
        Bag {
            if(serial<=0||source<0||source>=PilgrimWay.COUNT)throw new IllegalArgumentException("invalid dispatch");
        }
        Kind kind(){return (source&1)==0?Kind.LETTER:Kind.HERBS;}
        CompoundTag save(){
            var t=new CompoundTag();
            t.putLong("ticket",serial);
            t.putInt("source",source);
            return t;
        }
    }
    private long issued;
    private final ArrayDeque<Bag> desk=new ArrayDeque<>();
    private final HashMap<UUID,Bag> walking=new HashMap<>();
    private Bag porter;
    private Tag original;

    boolean locked(){return original!=null;}
    int active(){return desk.size()+walking.size()+(porter==null?0:1);}
    Bag waiting(){return desk.peek();}
    Bag carried(UUID who){return walking.get(who);}
    Bag withPorter(){return porter;}

    // New traffic is modelled only on an actual incoming stop. Leave an
    // existing offer in place and never accumulate an unattended backlog.
    boolean arrive(int source){
        if(locked()||!desk.isEmpty()||active()>=CAPACITY||issued==Long.MAX_VALUE
                ||source<0||source>=PilgrimWay.COUNT)return false;
        desk.add(new Bag(++issued,source));
        return true;
    }
    boolean depart(){
        if(locked()||porter!=null||desk.isEmpty())return false;
        porter=desk.remove();
        return true;
    }
    boolean unload(){
        if(locked()||porter==null)return false;
        porter=null;
        return true;
    }
    boolean take(UUID who,long ticket){
        if(locked()||who==null||walking.containsKey(who)||waiting()==null||waiting().serial()!=ticket)return false;
        walking.put(who,desk.remove());
        return true;
    }
    boolean giveBack(UUID who,long ticket){
        var bag=walking.get(who);
        if(locked()||bag==null||bag.serial()!=ticket)return false;
        walking.remove(who);
        // Return to the back of the queue with a fresh receipt. An old
        // button, including the returning player's own, cannot claim it.
        // At sequence exhaustion let the counter settle it off the books.
        if(issued!=Long.MAX_VALUE)desk.add(new Bag(++issued,bag.source()));
        return true;
    }
    boolean complete(UUID who,long ticket,Runnable credit){
        var bag=walking.get(who);
        if(locked()||bag==null||bag.serial()!=ticket)return false;
        walking.remove(who);
        try{credit.run();}
        catch(RuntimeException failed){
            walking.put(who,bag);
            throw failed;
        }
        return true;
    }

    /** The parent purse and this optional child share one SavedData write.
     * A future or malformed counter may not invalidate unrelated voyages. */
    static QuayRelay read(CompoundTag parent){
        var data=new QuayRelay();
        var raw=parent.get(KEY);
        if(raw==null)return data;
        try{
            if(!(raw instanceof CompoundTag t)||!t.contains("version",Tag.TAG_INT)||t.getInt("version")!=1
                    ||!t.contains("issued",Tag.TAG_LONG)||t.getLong("issued")<0
                    ||!(t.get("desk") instanceof ListTag shelf)||!(t.get("holders") instanceof ListTag held)
                    ||(long)shelf.size()+held.size()+(t.contains("porter")?1:0)>CAPACITY)
                throw new IllegalArgumentException("invalid White Sail counter");
            data.issued=t.getLong("issued");
            var seen=new HashSet<Long>();
            for(var entry:shelf)data.desk.add(data.parse(entry,seen,false));
            if(t.contains("porter"))data.porter=data.parse(t.get("porter"),seen,false);
            for(var entry:held){
                var bag=data.parse(entry,seen,true);
                var player=((CompoundTag)entry).getUUID("owner");
                if(data.walking.put(player,bag)!=null)throw new IllegalArgumentException("duplicate carrier");
            }
            return data;
        }catch(IllegalArgumentException malformed){
            var locked=new QuayRelay();
            locked.original=raw.copy();
            return locked;
        }
    }
    private Bag parse(Tag raw,HashSet<Long> seen,boolean held){
        if(!(raw instanceof CompoundTag t)||!t.contains("ticket",Tag.TAG_LONG)
                ||!t.contains("source",Tag.TAG_INT)||(held?!t.hasUUID("owner"):t.contains("owner")))
            throw new IllegalArgumentException("invalid carrier");
        var bag=new Bag(t.getLong("ticket"),t.getInt("source"));
        if(bag.serial()>issued||!seen.add(bag.serial()))throw new IllegalArgumentException("duplicate or unknown ticket");
        return bag;
    }
    void write(CompoundTag parent){
        if(locked()){parent.put(KEY,original.copy());return;}
        if(issued==0){parent.remove(KEY);return;}
        var t=new CompoundTag();
        t.putInt("version",1);
        t.putLong("issued",issued);
        var shelf=new ListTag();
        for(var bag:desk)shelf.add(bag.save());
        t.put("desk",shelf);
        if(porter!=null)t.put("porter",porter.save());
        var people=new ListTag();
        walking.forEach((who,bag)->{
            var entry=bag.save();
            entry.putUUID("owner",who);
            people.add(entry);
        });
        t.put("holders",people);
        parent.put(KEY,t);
    }
}
