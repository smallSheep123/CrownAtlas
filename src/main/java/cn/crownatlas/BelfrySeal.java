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

/** One physical niche in the western priory. The echo's side is fixed on
 * the first toll. The first successful handover also persists with the
 * recipient, independently of the world's copy of the seal. */
final class BelfrySeal extends SavedData {
    static final String KEY="crownatlas_priory",STAMP="crownatlas:priory_axe";
    enum Reply { ECHO, SILENT, DULL, FULL, OPEN, EMPTY, LOCKED }
    private static final UUID NONE=new UUID(0,0);
    private int side;
    private UUID claimant;
    private CompoundTag unknown;
    private boolean handing;
    static BelfrySeal get(ServerLevel l){
        return l.getDataStorage().computeIfAbsent(BelfrySeal::read,()->missing(
                l.getServer().getWorldPath(LevelResource.ROOT).resolve("data/"+KEY+".dat")),KEY);
    }
    static BelfrySeal missing(Path file){
        return Files.notExists(file,LinkOption.NOFOLLOW_LINKS)?new BelfrySeal():read(new CompoundTag());
    }
    static BelfrySeal read(CompoundTag raw){
        var seal=new BelfrySeal();
        seal.side=raw.getInt("echo");
        if(raw.hasUUID("taken"))seal.claimant=raw.getUUID("taken");
        if((seal.side!=-1&&seal.side!=1)||NONE.equals(seal.claimant)||!seal.save(new CompoundTag()).equals(raw)){
            seal=new BelfrySeal();
            seal.unknown=raw.copy();
        }
        return seal;
    }
    @Override public void save(File target){if(!locked())super.save(target);}
    @Override public CompoundTag save(CompoundTag tag){
        if(locked())return unknown.copy();
        tag.putInt("version",1);tag.putInt("echo",side);
        // A dropped UUID in a damaged, already-open file must not turn
        // into a valid waiting echo.
        tag.putBoolean("opened",claimant!=null);
        if(claimant!=null)tag.putUUID("taken",claimant);
        return tag;
    }
    boolean locked(){return unknown!=null;}
    UUID claimant(){return claimant;}
    int echo(){return claimant==null?side:0;}
    Reply ring(long seed){
        if(locked()||handing)return Reply.LOCKED;
        if(claimant!=null)return Reply.EMPTY;
        if(side==0){
            side=(Long.bitCount(seed)&1)==0?-1:1;
            setDirty();
        }
        return Reply.ECHO;
    }
    static boolean marked(CompoundTag root,UUID id){
        var data=root.getCompound(Player.PERSISTED_NBT_TAG);
        return data.hasUUID(STAMP)&&data.getUUID(STAMP).equals(id);
    }
    Reply press(int stone,UUID id,CompoundTag root,BooleanSupplier give){
        if(locked()||handing||id==null||NONE.equals(id)||root==null||stone!=-1&&stone!=1)return Reply.LOCKED;
        if(claimant!=null)return Reply.EMPTY;
        var key=Player.PERSISTED_NBT_TAG;
        if(root.contains(key)&&!(root.get(key) instanceof CompoundTag))return Reply.LOCKED;
        var data=root.getCompound(key);
        if(data.contains(STAMP)){
            if(!marked(root,id))return Reply.LOCKED;
            // A newer player file survived an older world snapshot.
            if(side==0)side=stone;
            claimant=id;setDirty();
            return Reply.EMPTY;
        }
        if(side==0)return Reply.SILENT;
        if(stone!=side)return Reply.DULL;
        handing=true;
        try{
            if(!give.getAsBoolean())return Reply.FULL;
            data.putUUID(STAMP,id);root.put(key,data);
            claimant=id;setDirty();
            return Reply.OPEN;
        }finally{handing=false;}
    }
}
