package cn.crownatlas;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** The rack is unique in the overworld. A second receipt travels with the
 * inventory through death, even if only the world file was rolled back. */
final class AbbeyClaim extends SavedData {
    static final String KEY="crownatlas_abbey_bow",STAMP="crownatlas:abbey_bow";
    enum Result { INSPECT, TAKE, FULL, FOUND, CLAIMED, LOCKED }
    private UUID owner;
    private CompoundTag unsupported;
    private boolean busy;

    static AbbeyClaim get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(AbbeyClaim::read,()->missing(
                level.getServer().getWorldPath(LevelResource.ROOT).resolve("data/"+KEY+".dat")),KEY);
    }
    static AbbeyClaim missing(Path file){
        return Files.notExists(file,LinkOption.NOFOLLOW_LINKS)?new AbbeyClaim():read(new CompoundTag());
    }
    static AbbeyClaim read(CompoundTag tag){
        var row=new AbbeyClaim();
        if(tag.hasUUID("who"))row.owner=tag.getUUID("who");
        // No file is ever written for an unclaimed rack. A missing field
        // in an existing file is damage, not permission to grant again.
        if(row.owner==null||!row.save(new CompoundTag()).equals(tag)||new UUID(0,0).equals(row.owner)){
            row.owner=null;
            row.unsupported=tag.copy();
        }
        return row;
    }
    @Override public void save(File file){if(!locked())super.save(file);}
    @Override public CompoundTag save(CompoundTag tag){
        if(locked())return unsupported.copy();
        tag.putInt("version",1);
        if(owner!=null)tag.putUUID("who",owner);
        return tag;
    }
    boolean locked(){return unsupported!=null;}
    UUID owner(){return owner;}
    static boolean stamped(CompoundTag root,UUID who){
        var data=root.getCompound(Player.PERSISTED_NBT_TAG);
        return data.hasUUID(STAMP)&&data.getUUID(STAMP).equals(who);
    }
    Result use(UUID who,CompoundTag root,boolean crouch,long now,Long seen,BooleanSupplier handOver){
        if(locked()||busy||who==null||who.equals(new UUID(0,0))||root==null||now<0)return Result.LOCKED;
        if(owner!=null)return Result.CLAIMED;
        String key=Player.PERSISTED_NBT_TAG;
        if(root.contains(key)&&!(root.get(key) instanceof CompoundTag))return Result.LOCKED;
        var data=root.getCompound(key);
        if(data.contains(STAMP)){
            if(!stamped(root,who))return Result.LOCKED;
            owner=who;setDirty();
            return Result.CLAIMED;
        }
        if(!crouch)return Result.INSPECT;
        if(seen==null||seen<0||now<=seen||now-seen>200)return Result.TAKE;
        busy=true;
        try{
            if(!handOver.getAsBoolean())return Result.FULL;
            data.putUUID(STAMP,who);
            root.put(key,data);
            owner=who;
            setDirty();
            return Result.FOUND;
        }finally{busy=false;}
    }
}
