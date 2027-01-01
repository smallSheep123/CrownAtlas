package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;

/** One food issue per encounter. Keep the receipt and the deduction in
 * the same file; an encounter can consult the receipt again after a reload. */
final class ReedPledge {
    static final int BAGS=3;
    private static final String KEY="reedSupplies",PREVIOUS="beforeReedSupplies";
    private static final int VERSION=17;
    private UUID batch,donor;
    private int side;
    private long revision;

    int side(UUID id){return id!=null&&id.equals(batch)?side:0;}
    static int side(ServerLevel level,UUID id){
        var book=VoyageBook.get(level);
        return book.locked()?0:book.pledge.side(id);
    }
    boolean send(VoyageBook book,ReedFront front,UUID player,UUID battle,int banner,long seen){
        if(book==null||book.locked()||book.pledge!=this||front==null||front.locked()||
                !Freight.carrier(player)||!Freight.carrier(battle)||banner<1||banner>2||side(battle)!=0||
                !battle.equals(front.batch())||front.phase()!=Phase.STANDOFF||front.supplied()!=0||
                !front.mayBack(player,banner)||front.allegiance(player)!=0||!book.account(player)||book.contract(player)!=null||
                player.equals(book.packWork.helper()))return false;
        var c=book.escorts.live(player);
        if(c==null||c.active()||c.revision!=seen||c.food<BAGS||!EscortCapacity.optional(book.escorts,c))return false;
        if(!front.supply(battle,banner))return false;
        c.food-=BAGS;
        c.change();book.escorts.revision++;
        batch=battle;side=banner;donor=player;revision=c.revision;
        book.setDirty();
        return true;
    }
    private CompoundTag row(){
        var data=new CompoundTag();
        data.putUUID("batch",batch);data.putUUID("donor",donor);
        data.putInt("side",side);data.putLong("revision",revision);
        return data;
    }
    void wrap(CompoundTag tag){
        if(batch==null){tag.remove(KEY);tag.remove(PREVIOUS);return;}
        tag.putInt(PREVIOUS,tag.getInt("version"));
        tag.putInt("version",VERSION);tag.put(KEY,row());
    }
    int unwrap(CompoundTag tag,int current){
        if(current!=VERSION){
            if(tag.contains(PREVIOUS)||tag.contains(KEY))throw invalid();
            return current;
        }
        int previous=tag.getInt(PREVIOUS);
        var t=tag.getCompound(KEY);
        if(!tag.contains("version",Tag.TAG_INT)||!tag.contains(PREVIOUS,Tag.TAG_INT)||
                previous<1||previous>=VERSION||!t.hasUUID("batch")||!t.hasUUID("donor"))throw invalid();
        batch=t.getUUID("batch");donor=t.getUUID("donor");
        side=t.getInt("side");revision=t.getLong("revision");
        if(!Freight.carrier(donor)||!Freight.carrier(batch)||side<1||side>2||revision<2||!row().equals(t))throw invalid();
        return previous;
    }
    void verify(VoyageBook b){
        if(batch==null)return;
        var c=b.escorts.live(donor);
        if(c==null||!b.account(donor)||c.revision<revision||c.revision==revision&&c.food>EscortLedger.CAP-BAGS)throw invalid();
    }
    void clear(){batch=donor=null;side=0;revision=0;}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid Reed gate delivery");}
}
