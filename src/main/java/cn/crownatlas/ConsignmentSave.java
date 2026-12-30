package cn.crownatlas;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.zip.CRC32;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.Consignment.*;
import static cn.crownatlas.Freight.*;

/** A manifest is physical stock. A waybill gives the owner, timetable and
 * amount due. Both live in the same save transaction, and must agree. */
final class ConsignmentSave {
    static final String KEY="consignment";
    private ConsignmentSave(){}
    static void write(CompoundTag root,Consignment service){
        if(!service.used()){root.remove(KEY);return;}
        var tag=new CompoundTag();
        tag.putInt("v",1);tag.putLong("revision",service.revision());
        var active=new ListTag();var reports=new ListTag();
        for(var e:service.entries())active.add(row(e));
        for(var e:service.receipts())reports.add(row(e));
        tag.put("active",active);tag.put("reports",reports);
        // Catch damage even to an otherwise plausible sale amount or date.
        tag.putInt("check",check(tag));
        root.put(KEY,tag);
    }
    private static int check(CompoundTag tag){
        var crc=new CRC32();
        crc.update(tag.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return (int)crc.getValue();
    }
    private static CompoundTag row(Entry e){
        var tag=FreightSave.lot(e.bale());
        tag.putUUID("owner",e.owner());tag.putLong("number",e.number());tag.putLong("signed",e.signed());
        tag.putString("stage",e.stage().name());tag.putInt("price",e.price());tag.putBoolean("cancelled",e.cancelled());
        return tag;
    }
    private static Entry entry(CompoundTag t,Freight market){
        var e=new Entry(t.getUUID("owner"),t.getLong("number"),FreightSave.lot(t),t.getLong("signed"),
                Stage.valueOf(t.getString("stage")),t.getInt("price"),t.getBoolean("cancelled"));
        boolean sold=e.price()>0;
        int cost=e.bale().good().cost;
        if(!row(e).equals(t)||e.signed()<0||e.signed()>Long.MAX_VALUE-GRACE-2L*45356-1||
                e.number()<=e.bale().serial()||e.number()>market.revision||
                (sold||e.stage()==Stage.TAKEN)&&e.number()>=market.revision||
                e.price()!=0&&(e.price()<=cost||e.price()>cost+3)||
                e.cancelled()&&e.stage()!=Stage.READY&&e.stage()!=Stage.TAKEN)throw bad();
        boolean valid=switch(e.stage()){
            case OUT->!sold&&market.period<=e.arrival()/TURN;
            case BACK->true;
            case DUE,PAID->sold;
            case READY,TAKEN->!sold;
        };
        if(!valid)throw bad();
        return e;
    }
    static Consignment read(CompoundTag root,Freight market,HarbourGoods goods,Map<UUID,Long> purses){
        if(!root.contains(KEY)){
            if(!market.custody.isEmpty())throw bad();
            return new Consignment();
        }
        var tag=root.getCompound(KEY).copy();
        long revision=tag.getLong("revision");
        if(tag.size()!=5||!tag.contains("v",Tag.TAG_INT)||tag.getInt("v")!=1||
                !tag.contains("revision",Tag.TAG_LONG)||!tag.contains("check",Tag.TAG_INT))throw bad();
        int saved=tag.getInt("check");
        tag.remove("check");
        if(saved!=check(tag))throw bad();
        var pending=new HashMap<UUID,Entry>();var reports=new HashMap<UUID,Entry>();
        var numbers=new HashSet<Long>();var live=new HashMap<Long,Entry>();
        var goodsAtPier=new HashMap<Long,CompoundTag>();
        for(var job:goods.write().getList("jobs",Tag.TAG_COMPOUND))
            goodsAtPier.put(((CompoundTag)job).getLong("serial"),(CompoundTag)job);
        var held=new HashMap<UUID,Bale>();
        int room=0;
        for(String table:new String[]{"active","reports"}){
            boolean active=table.equals("active");
            if(!(tag.get(table) instanceof ListTag list)||list.size()>purses.size()||
                    !list.isEmpty()&&list.getElementType()!=Tag.TAG_COMPOUND)throw bad();
            for(Tag item:list){
                var e=entry((CompoundTag)item,market);
                if(!purses.containsKey(e.owner())||!numbers.add(e.number())||
                        active==(e.stage()==Stage.PAID||e.stage()==Stage.TAKEN)||
                        (active?pending:reports).put(e.owner(),e)!=null)throw bad();
                long serial=e.bale().serial();
                var unloading=goodsAtPier.get(serial);
                if(unloading!=null&&(!e.bale().good().name().equals(unloading.getString("goods"))||
                        !e.bale().cord().name().equals(unloading.getString("cord"))||
                        e.price()>0&&unloading.getLong("accepted")!=e.arrival()))throw bad();
                if(active){
                    if(live.put(serial,e)!=null)throw bad();
                    if(e.price()==0){
                        if(unloading!=null)throw bad();
                        held.put(e.owner(),e.bale());
                    }
                    room+=switch(e.stage()){case OUT->3;case BACK->2;default->1;};
                }else{
                    var newer=pending.get(e.owner());
                    if(newer!=null&&(newer.number()<=e.number()||newer.signed()<e.signed()))throw bad();
                    if(e.stage()==Stage.PAID&&live.put(serial,e)!=null)throw bad();
                }
            }
        }
        if(numbers.isEmpty()||revision<numbers.size()||revision>Long.MAX_VALUE-room||
                !market.custody.equals(held))throw bad();
        for(var bag:market.packs.values())for(var lot:bag)
            if(live.containsKey(lot.serial())||numbers.contains(lot.serial()))throw bad();
        for(var e:pending.values())if(numbers.contains(e.bale().serial()))throw bad();
        return new Consignment(revision,pending,reports);
    }
    private static IllegalArgumentException bad(){
        return new IllegalArgumentException("invalid consignment save");
    }
}
