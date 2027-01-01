package cn.crownatlas;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Local provisions, paid in the same transaction as the passenger's purse.
 * The carry is a personal receipt, never an item that can drop or duplicate.
 * Keep the original purchase day, so returning an older order cannot stock
 * the new batch. A completed trip counts on the day of actual handover. */
final class Rations {
    static final String KEY="provisions",DESTINATION="harbour/7";
    static final int PRICE=1,PAY=3,STOCK=4,TURN=24000;
    private static final int SHIFT=17,MASK=3<<SHIFT;
    enum Kind {
        APPLE("stall/39/1","apple"),BREAD("stall/39/2","bread");
        final String seller,key;
        Kind(String id,String key){this.seller=id;this.key=key;}
        int bit(){return 1<<ordinal();}
        static Kind from(String id){return APPLE.seller.equals(id)?APPLE:BREAD.seller.equals(id)?BREAD:null;}
    }
    enum Action {
        BUY("buy"),RETURN("return"),GIVE("give"),CARRY("carrying"),CLOSED("closed"),
        EMPTY("soldOut"),DONE("done"),POOR("poor"),FULL("full"),ABOARD("aboard"),
        STALE("stale"),LOCKED("locked"),OVERFLOW("overflow");
        final String key;
        Action(String key){this.key=key;}
        boolean enabled(){return this==BUY||this==RETURN||this==GIVE;}
        int delta(){return switch(this){case BUY->-PRICE;case RETURN->PRICE;case GIVE->PAY;default->0;};}
    }
    record Ticket(Kind kind,long serial,long batch){}
    record Offer(Kind kind,Action action,long cash,int left,long token){}
    private final Map<UUID,Ticket> carrying=new HashMap<>();
    // Bits 0/1 count deliveries today, 2/3 identify those bought today.
    private final Map<UUID,Integer> served=new HashMap<>();
    private final int[] sales=new int[2];
    private long revision,batch;
    long revision(){return revision;}
    Ticket ticket(UUID who){return carrying.get(who);}
    static Kind parcel(int packed){return switch(packed&MASK){
        case 1<<SHIFT->Kind.APPLE;case 2<<SHIFT->Kind.BREAD;default->null;
    };}
    static int visible(int code){return Freight.worn(code)|(code&MASK);}
    static int freight(int code){return code&~MASK;}
    int emblem(UUID who){
        var t=ticket(who);
        return t==null?0:t.kind.bit()<<SHIFT;
    }
    long day(long time){return Math.max(batch,time/TURN);}
    int left(Kind kind,long time){return day(time)>batch?STOCK:STOCK-sales[kind.ordinal()];}
    boolean served(UUID who,Kind kind,long time){
        return day(time)==batch&&(served.getOrDefault(who,0)&kind.bit())!=0;
    }
    // Only after the wire has consumed this player's one-shot reply. An
    // unrelated sale may have advanced the ledger. The same physical meal
    // is still returnable, and unchanged stock at a different stall is valid.
    long currentQuote(UUID who,Offer offer,Ticket quoted,long revisionAtQuote,long time){
        var held=ticket(who);
        if(held!=null)return held.equals(quoted)?revision:revisionAtQuote;
        return quoted==null&&offer.action==Action.BUY&&left(offer.kind,time)==offer.left?revision:revisionAtQuote;
    }
    Action check(VoyageBook book,UUID who,String place,boolean open,long time){
        if(book.locked()||revision==Long.MAX_VALUE)return Action.LOCKED;
        var t=ticket(who);
        var seller=Kind.from(place);
        boolean destination=DESTINATION.equals(place);
        if(!destination&&seller==null)return Action.STALE;
        if(!open)return Action.CLOSED;
        long cash=book.coins(who);
        if(t!=null){
            if(destination)return cash<=Long.MAX_VALUE-PAY?Action.GIVE:Action.OVERFLOW;
            if(t.kind==seller)return cash<=Long.MAX_VALUE-PRICE?Action.RETURN:Action.OVERFLOW;
            return Action.CARRY;
        }
        if(destination)return Action.STALE;
        if(book.contract(who)!=null)return Action.ABOARD;
        if(served(who,seller,time))return Action.DONE;
        if(left(seller,time)==0)return Action.EMPTY;
        if(book.parcels.carrying(who)||book.market().pack(who).size()>=2)return Action.FULL;
        // Never sell the final serial if it leaves no headroom for
        // someone already carrying a valid return or delivery.
        if(revision>Long.MAX_VALUE-carrying.size()-2L)return Action.LOCKED;
        if(cash<PRICE)return Action.POOR;
        return Action.BUY;
    }
    // Called on the server thread. Verify the exact quote again before
    // touching money, inventory or stock, even on a local integrated server.
    Action commit(VoyageBook book,UUID who,String place,boolean open,long time,
                  Action expected,long quote,long expectedDay,long expectedCash){
        if(book.rations!=this||who==null||place==null||time<0||expected==null||!expected.enabled())
            return Action.STALE;
        if(book.locked()||revision==Long.MAX_VALUE)return Action.LOCKED;
        if(revision!=quote||expected==Action.BUY&&expectedDay!=day(time)||expectedCash!=book.coins(who))return Action.STALE;
        var action=check(book,who,place,open,time);
        if(action!=expected)return action.enabled()?Action.STALE:action;
        book.credit(who,action.delta());
        if(day(time)>batch){
            batch=day(time);sales[0]=sales[1]=0;served.clear();
        }
        revision++;
        if(action==Action.BUY){
            var kind=Kind.from(place);
            carrying.put(who,new Ticket(kind,revision,batch));
            sales[kind.ordinal()]++;
        }else {
            var t=carrying.remove(who);
            if(action==Action.RETURN){
                if(t.batch==batch)sales[t.kind.ordinal()]--;
            }else{
                int flags=t.kind.bit();
                if(t.batch==batch)flags|=flags<<2;
                served.merge(who,flags,(a,b)->a|b);
            }
        }
        return action;
    }
    void write(CompoundTag root){
        var tag=new CompoundTag();
        tag.putLong("revision",revision);tag.putLong("batch",batch);
        var bags=new ListTag();
        carrying.forEach((id,t)->{
            var e=new CompoundTag();
            e.putUUID("owner",id);e.putString("kind",t.kind.key);
            e.putLong("serial",t.serial);e.putLong("batch",t.batch);
            bags.add(e);
        });
        tag.put("bags",bags);
        var visits=new ListTag();
        served.forEach((id,flags)->{
            var e=new CompoundTag();
            e.putUUID("owner",id);e.putInt("flags",flags);visits.add(e);
        });
        tag.put("visits",visits);
        root.put(KEY,tag);
    }
    private static void require(boolean valid){
        if(!valid)throw new IllegalArgumentException("invalid provisions ledger");
    }
    private static ListTag records(CompoundTag t,String name){
        require(t.get(name) instanceof ListTag);
        ListTag list=(ListTag)t.get(name);
        require(list.isEmpty()||list.getElementType()==Tag.TAG_COMPOUND);
        return list;
    }
    static Rations read(CompoundTag root,VoyageBook book,Map<UUID,Long> purses){
        require(root.contains(KEY,Tag.TAG_COMPOUND));
        var data=root.getCompound(KEY);
        var r=new Rations();
        r.revision=data.getLong("revision");r.batch=data.getLong("batch");
        require(data.contains("revision",Tag.TAG_LONG)&&r.revision>0&&
                data.contains("batch",Tag.TAG_LONG)&&r.batch>=0&&r.batch<=Long.MAX_VALUE/TURN);
        long minimum=0;
        var ids=new HashSet<Long>();
        for(var row:records(data,"bags")){
            var e=(CompoundTag)row;
            UUID who=e.getUUID("owner");
            String name=e.getString("kind");
            Kind kind=name.equals("apple")?Kind.APPLE:name.equals("bread")?Kind.BREAD:null;
            var t=new Ticket(kind,e.getLong("serial"),e.getLong("batch"));
            require(e.contains("serial",Tag.TAG_LONG)&&e.contains("batch",Tag.TAG_LONG)&&
                    t.serial>0&&t.serial<=r.revision&&t.batch>=0&&t.batch<=r.batch&&kind!=null&&
                    purses.containsKey(who)&&book.market().pack(who).size()<2&&
                    ids.add(t.serial)&&r.carrying.put(who,t)==null);
            if(t.batch==r.batch)r.sales[kind.ordinal()]++;
            minimum++;
        }
        for(var row:records(data,"visits")){
            var e=(CompoundTag)row;
            UUID who=e.getUUID("owner");
            int f=e.getInt("flags"),done=f&3,paid=f>>>2;
            require(e.contains("flags",Tag.TAG_INT)&&done!=0&&(paid&~done)==0&&purses.containsKey(who)
                    &&r.served.put(who,f)==null);
            var bag=r.ticket(who);
            require(bag==null||(bag.kind.bit()&done)==0);
            for(Kind k:Kind.values())if((paid&k.bit())!=0)r.sales[k.ordinal()]++;
            minimum+=2L*Integer.bitCount(done);
        }
        require(r.revision>=minimum&&r.revision<=Long.MAX_VALUE-r.carrying.size()&&
                ((r.revision-r.carrying.size())&1)==0&&r.sales[0]<=STOCK&&r.sales[1]<=STOCK);
        return r;
    }
}
