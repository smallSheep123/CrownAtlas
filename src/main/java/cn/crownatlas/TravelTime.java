package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Natural time remains vanilla's. A single-player berth can also advance the
 * calendar and commercial clock by the same measured, previously unplayed
 * interval. Do not alter gameTime, scheduled block updates, packet lifetimes,
 * receipt expiry or a combat cooldown.
 */
final class TravelTime {
    private TravelTime(){}
    private static final String BASE="beforePassage",OFFSET="passageElapsed",REV="consignmentRevision";
    private static final int VERSION=9;
    static long effective(long real,long offset){
        return Math.addExact(Math.max(0,real),offset);
    }
    static int unwrap(CompoundTag tag,VoyageBook book){
        return unwrap(tag,book,tag.getInt("version"));
    }
    static int unwrap(CompoundTag tag,VoyageBook book,int version){
        boolean updated=version==VERSION;
        if(updated!=tag.contains(BASE)||updated!=tag.contains(OFFSET)||updated!=tag.contains(REV)||
                !updated&&tag.contains(ConsignmentSave.KEY))
            throw new IllegalArgumentException("unpaired passage ledger");
        if(!updated)return version;
        int prev=tag.getInt(BASE);long elapsed=tag.getLong(OFFSET);
        if(!tag.contains(BASE,Tag.TAG_INT)||!tag.contains(OFFSET,Tag.TAG_LONG)||!tag.contains(REV,Tag.TAG_LONG)||
                prev<1||prev>=VERSION||elapsed<0||elapsed>Freight.LIMIT||
                elapsed==0&&!tag.contains(ConsignmentSave.KEY))
            throw new IllegalArgumentException("invalid passage time");
        book.elapsed=elapsed;
        return prev;
    }
    static void verify(CompoundTag tag,Consignment ledger){
        if(tag.getLong(REV)!=ledger.revision())throw new IllegalArgumentException("missing or mismatched consignment journal");
    }
    static void wrap(CompoundTag tag,VoyageBook book){
        if(book.consignment.used())ConsignmentSave.write(tag,book.consignment);
        else tag.remove(ConsignmentSave.KEY);
        if(book.elapsed==0&&!book.consignment.used()){
            tag.remove(BASE);tag.remove(OFFSET);tag.remove(REV);
            return;
        }
        tag.putInt(BASE,tag.getInt("version"));
        tag.putInt("version",VERSION);
        tag.putLong(OFFSET,book.elapsed);
        tag.putLong(REV,book.consignment.revision());
    }
}
