package cn.crownatlas;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** A deed and its silver are a single journal entry. The vanilla horse owns
 * its position, inventory and health. An unloaded chunk never voids a deed. */
final class SaddleBook {
    static final int PRICE=12;
    private static final String PREVIOUS="beforeSaddles",KEY="saddleHorse";
    private static final int VERSION=11;
    private final Map<UUID,UUID> horses=new HashMap<>();

    UUID owned(UUID rider){return horses.get(rider);}
    boolean issued(UUID horse){return horse!=null&&horses.containsValue(horse);}
    void clear(){horses.clear();}

    // The chunk (or the rider's RootVehicle) can come from a different
    // backup than the account. Neither a tag nor a deed alone grants access.
    boolean matches(UUID rider,UUID branded,UUID vanilla,UUID horse){
        return rider!=null&&rider.equals(branded)&&rider.equals(vanilla)&&horse!=null&&horse.equals(owned(rider));
    }

    boolean buy(VoyageBook book,UUID rider,UUID horse,long quote){
        if(book.mounts!=this||book.locked()||!valid(rider,horse)||quote<PRICE||
                book.coins(rider)!=quote||owned(rider)!=null||issued(horse)||book.account(horse))return false;
        book.credit(rider,-PRICE);
        horses.put(rider,horse);
        return true;
    }
    boolean lost(VoyageBook book,UUID rider,UUID horse){
        if(book.mounts!=this||book.locked()||horse==null||!horse.equals(owned(rider)))return false;
        book.loseMountCargo(horse);
        horses.remove(rider);
        book.setDirty();
        return true;
    }
    private static boolean valid(UUID rider,UUID horse){
        return rider!=null&&horse!=null&&!rider.equals(horse)&&
                (rider.getLeastSignificantBits()|rider.getMostSignificantBits())!=0&&
                (horse.getLeastSignificantBits()|horse.getMostSignificantBits())!=0;
    }
    static int unwrap(CompoundTag tag){
        int version=tag.getInt("version");
        if((version==VERSION)!=tag.contains(PREVIOUS))throw new IllegalArgumentException("Unpaired stable book");
        if(version!=VERSION)return version;
        int previous=tag.getInt(PREVIOUS);
        if(!tag.contains(PREVIOUS,Tag.TAG_INT)||previous<1||previous>=VERSION)
            throw new IllegalArgumentException("Invalid stable book");
        return previous;
    }
    void read(CompoundTag row,UUID rider){
        if(!row.contains(KEY))return;
        if(!row.hasUUID(KEY))throw new IllegalArgumentException("Invalid mount key");
        UUID horse=row.getUUID(KEY);
        if(!valid(rider,horse)||horses.putIfAbsent(rider,horse)!=null)
            throw new IllegalArgumentException("Invalid or duplicate mount");
    }
    void verify(CompoundTag tag,Set<UUID> accounts){
        if((tag.getInt("version")==VERSION)==horses.isEmpty()||new HashSet<>(horses.values()).size()!=horses.size()||
                horses.values().stream().anyMatch(accounts::contains))
            throw new IllegalArgumentException("Missing stable records");
    }
    void write(CompoundTag row,UUID rider){
        var horse=owned(rider);
        if(horse!=null)row.putUUID(KEY,horse);
    }
    void wrap(CompoundTag tag){
        if(horses.isEmpty()){tag.remove(PREVIOUS);return;}
        tag.putInt(PREVIOUS,tag.getInt("version"));
        tag.putInt("version",VERSION);
    }
}
