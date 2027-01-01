package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.conflict.Conflict.Phase.TRUCE;

/** One requisition per battle, whether filled at the camp or by a
 * coachman on the losing side. One receipt is saved with the purse. */
final class FleeceOrder {
    static final int PRICE=2;
    private static final String KEY="sandFleece",PREVIOUS="beforeSandFleece";
    private static final int VERSION=22;
    private Receipt last;

    record Receipt(UUID owner,UUID field,UUID batch,long opened,long ceased,long paid,int silver){
        Receipt {
            if(!Freight.carrier(owner)||!Freight.carrier(field)||!Freight.carrier(batch)||
                    opened<0||opened>=Long.MAX_VALUE-SandFront.MUSTER-SandFront.BATTLE-SandFront.REST||
                    !batch.equals(SandFront.battleId(field,opened))||ceased<opened+SandFront.MUSTER||
                    ceased>opened+SandFront.MUSTER+SandFront.BATTLE||paid<ceased||paid>=ceased+SandFront.REST||
                    silver<1||silver>1_000_000)throw invalid();
        }
        CompoundTag write(){
            var t=new CompoundTag();
            t.putUUID("owner",owner);t.putUUID("field",field);t.putUUID("batch",batch);
            t.putLong("opened",opened);t.putLong("ceased",ceased);t.putLong("paid",paid);t.putInt("silver",silver);
            return t;
        }
        static Receipt read(CompoundTag t){
            var r=new Receipt(t.getUUID("owner"),t.getUUID("field"),t.getUUID("batch"),
                    t.getLong("opened"),t.getLong("ceased"),t.getLong("paid"),t.getInt("silver"));
            if(!r.write().equals(t))throw invalid();
            return r;
        }
    }

    record Offer(UUID who,UUID batch,long silver,int price){}
    boolean filled(SandFront front){
        return front.supply.queued()!=null||last!=null&&(last.batch.equals(front.batch())||last.opened>=front.opened());
    }
    Offer quote(VoyageBook b,SandFront f,UUID who,long now){
        if(b==null||b.fleece!=this||b.locked()||!Freight.carrier(who)||b.mounts.issued(who)||
                f==null||f.locked()||f.phase()!=TRUCE||f.tick()>now||f.remaining(now)<=0||
                filled(f)||b.coins(who)>Long.MAX_VALUE-PRICE)return null;
        return new Offer(who,f.batch(),b.coins(who),PRICE);
    }
    /** Takes place synchronously after verifying the exact piece of
     * ordinary fleece still occupies the quoted inventory slot. */
    boolean pay(VoyageBook b,SandFront f,UUID who,long now,Offer seen){
        if(seen==null||!seen.equals(quote(b,f,who,now)))return false;
        return credit(b,f,who,now,seen,0);
    }
    // Only the driver facing Sandford at each destination buys. A draw
    // divides demand between the two posts, never the number of orders.
    record Bid(int post,Offer offer){}
    Bid station(VoyageBook b,SandFront f,UUID who,long now,int from,int to){
        if(to!=134||from!=123&&from!=135)return null;
        var offer=quote(b,f,who,now);
        if(offer==null||f.owner()==(from==123?1:2))return null;
        int price=(from==123?6:7)+(f.owner()==0?0:1);
        if(offer.silver()>Long.MAX_VALUE-price)return null;
        return new Bid(from,new Offer(who,offer.batch(),offer.silver(),price));
    }
    boolean deliver(VoyageBook b,SandFront f,UUID who,long now,int from,int to,Bid seen){
        if(seen==null||!seen.equals(station(b,f,who,now,from,to)))return false;
        return credit(b,f,who,now,seen.offer,from);
    }
    private boolean credit(VoyageBook b,SandFront f,UUID who,long now,Offer seen,int post){
        var receipt=new Receipt(who,f.world(),f.batch(),f.opened(),f.tick(),now,seen.price);
        if(post!=0&&!f.supply.send(post,receipt))return false;
        b.credit(who,seen.price);
        last=receipt;
        return true;
    }
    void wrap(CompoundTag t){
        if(last==null){t.remove(KEY);t.remove(PREVIOUS);return;}
        t.putInt(PREVIOUS,t.getInt("version"));t.putInt("version",VERSION);
        t.put(KEY,last.write());
    }
    int unwrap(CompoundTag t,int version){
        if(version!=VERSION){
            if(t.contains(KEY)||t.contains(PREVIOUS))throw invalid();
            return version;
        }
        int old=t.getInt(PREVIOUS);
        if(!t.contains("version",Tag.TAG_INT)||!t.contains(PREVIOUS,Tag.TAG_INT)||old<1||old>=VERSION||
                !t.contains(KEY,Tag.TAG_COMPOUND))throw invalid();
        last=Receipt.read(t.getCompound(KEY));
        return old;
    }
    void verify(VoyageBook b){
        if(last!=null&&(!b.account(last.owner)||b.mounts.issued(last.owner)))throw invalid();
    }
    void clear(){last=null;}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid fleece receipt");}
}
