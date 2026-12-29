package cn.crownatlas;

import java.util.ArrayDeque;
import java.util.HashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import static cn.crownatlas.Freight.*;

/**
 * The port has already bought the goods. These lines reserve a subset of
 * that stock for the walk to the workshops. Only a successful hand-off
 * removes the reservation. No second purse, sale or duplicate ownership.
 */
final class HarbourGoods {
    static final String KEY="quayside";
    static final long ABSENT=2600,GRACE=240;
    record Lot(long serial,Good good,Cord cord,long accepted){
        Lot{
            if(accepted<0||serial<1||serial>LIMIT||good==null||cord==null)
                throw new IllegalArgumentException("unknown dock consignment");
        }
    }
    private static final class Pier {
        final ArrayDeque<Lot> lots=new ArrayDeque<>();
        final int[] reserved=new int[GOODS.length];
        long away=-1;
        void receive(Lot lot){
            lots.addLast(lot);
            reserved[lot.good.ordinal()]++;
        }
        boolean finish(long serial){
            var head=lots.peekFirst();
            if(head==null||head.serial!=serial)return false;
            lots.removeFirst();
            reserved[head.good.ordinal()]--;
            if(lots.isEmpty())away=-1;
            return true;
        }
    }
    private final Pier[] piers=new Pier[PORTS];
    private int total;
    HarbourGoods(){
        for(int i=0;i<piers.length;i++)piers[i]=new Pier();
    }
    boolean empty(){return total==0;}
    int size(){return total;}
    Lot first(int port){return Freight.port(port)?piers[port-FIRST].lots.peekFirst():null;}
    int held(Good good,int port){return piers[port-FIRST].reserved[good.ordinal()];}
    void accept(int port,Bale bale,long now){
        if(port!=bale.good().buyer||now<0)throw new IllegalArgumentException("wrong workshop");
        piers[port-FIRST].receive(new Lot(bale.serial(),bale.good(),bale.cord(),now));total++;
    }
    boolean complete(int port,long serial){
        if(!Freight.port(port)||!piers[port-FIRST].finish(serial))return false;
        total--;
        return true;
    }
    static Lot pending(ServerLevel level,int port){
        var book=VoyageBook.get(level);
        return book.locked()?null:book.goods.first(port);
    }
    static boolean deliver(ServerLevel level,int port,long serial){
        var book=VoyageBook.get(level);
        if(book.locked()||!book.goods.complete(port,serial))return false;
        book.setDirty();
        return true;
    }
    static boolean clear(HarbourPlan h,double x,double z){
        double a=x-h.x-.5,b=z-h.z-.5;
        double u=a*h.ux+b*h.uz,v=a*h.vx+b*h.vz;
        double du=Math.max(0,Math.max(-50-u,u-31)),dv=Math.max(0,Math.max(135-v,v-206));
        return du*du+dv*dv>=120*120;
    }
    /** No block lookups, tickets, entity placement or scans outside a pending port.
     * A newly loaded level always gets a grace interval before resolving a job. */
    boolean tick(ServerLevel level,long now){
        if(empty()||now%40!=0)return false;
        boolean updated=false;
        for(int p=FIRST;p<FIRST+PORTS;p++){
            if(first(p)==null)continue;
            boolean absent=true;
            for(var viewer:level.players())if(!clear(HarbourPlan.ALL[p],viewer.getX(),viewer.getZ())){
                absent=false;break;
            }
            if(absent&&level.getEntity(Wayfarer.stableId(level,"harbour/"+p))!=null)absent=false;
            updated|=distant(p,now,absent);
        }
        return updated;
    }
    boolean distant(int port,long now,boolean absent){
        var pier=piers[port-FIRST];var first=pier.lots.peekFirst();
        if(!absent||first==null){pier.away=-1;return false;}
        if(pier.away<0||pier.away>now)pier.away=now;
        if(now-pier.away<GRACE||now-first.accepted<ABSENT)return false;
        if(!complete(port,first.serial))return false;
        if(!pier.lots.isEmpty())pier.away=now;
        return true;
    }
    CompoundTag write(){
        var root=new CompoundTag();
        root.putInt("v",1);
        var jobs=new ListTag();
        for(var pier:piers)for(var lot:pier.lots){
            var t=new CompoundTag();
            t.putLong("serial",lot.serial);t.putString("goods",lot.good.name());
            t.putString("cord",lot.cord.name());t.putLong("accepted",lot.accepted);
            jobs.add(t);
        }
        root.put("jobs",jobs);return root;
    }
    static HarbourGoods read(CompoundTag t,Freight freight){
        if(!t.contains("v",Tag.TAG_INT)||t.getInt("v")!=1||
                !(t.get("jobs") instanceof ListTag rows)||rows.getElementType()!=Tag.TAG_COMPOUND||
                rows.isEmpty()||rows.size()>GOODS.length*QUANTITY)throw new IllegalArgumentException("unknown dock queues");
        var ids=new HashSet<Long>();
        for(var bag:freight.packs.values())for(var b:bag)ids.add(b.serial());
        var result=new HarbourGoods();
        for(var row:rows){
            var entry=(CompoundTag)row;
            if(!entry.contains("serial",Tag.TAG_LONG)||!entry.contains("accepted",Tag.TAG_LONG))
                throw new IllegalArgumentException("missing port entry");
            var lot=new Lot(entry.getLong("serial"),Good.valueOf(entry.getString("goods")),
                    Cord.valueOf(entry.getString("cord")),entry.getLong("accepted"));
            int port=lot.good.buyer;
            if(lot.serial>=freight.revision||!ids.add(lot.serial)||
                    result.held(lot.good,port)>=freight.counter(lot.good,port).units())
                throw new IllegalArgumentException("dock sale not accounted for");
            result.piers[port-FIRST].receive(lot);
            result.total++;
        }
        return result;
    }
}
