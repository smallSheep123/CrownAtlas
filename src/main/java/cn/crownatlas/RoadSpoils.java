package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import static cn.crownatlas.EscortLedger.*;

/** One optional salvage choice on one live run. The player receipt shares the
 * inventory save. An older copy of the world ledger cannot reopen that choice. */
record RoadSpoils(UUID owner,UUID run,long attempt) {
    private static final String KEY="crownatlas:road_spoils";
    static int remaining(Act act){
        return switch(act){
            case TAKE_BLADE->32;
            case TAKE_BOW->64;
            default->throw new IllegalArgumentException("not a salvage choice");
        };
    }
    static RoadSpoils offer(Company c,CompoundTag player){
        if(c==null||!c.spoils||!c.canRecover())return null;
        String base=Player.PERSISTED_NBT_TAG;
        if(player.contains(base)&&!player.contains(base,Tag.TAG_COMPOUND))return null;
        var saved=player.getCompound(base);
        long attempt=(long)c.delivered+c.failed+1;
        if(saved.contains(KEY)){
            var old=saved.getCompound(KEY);
            if(old.size()!=4||!old.contains("v",Tag.TAG_INT)||old.getInt("v")!=1||
                    !old.hasUUID("owner")||!c.owner.equals(old.getUUID("owner"))||
                    !old.hasUUID("run")||c.run.equals(old.getUUID("run"))||
                    !old.contains("attempt",Tag.TAG_LONG)||old.getLong("attempt")<1||
                    attempt<=old.getLong("attempt"))return null;
        }
        return new RoadSpoils(c.owner,c.run,attempt);
    }

    /** A one-use server quote has already authenticated the sender. Reserve a
     * real inventory slot before calling this, then hand over in the same tick. */
    static Answer take(VoyageBook b,UUID who,CompoundTag player,RoadSpoils shown,Place place,
                       Act act,int i,long revision,long cash,boolean near,boolean room){
        if(b.locked())return Answer.LOCKED;
        var c=b.escorts.live(who);
        if(c==null||shown==null||!shown.equals(offer(c,player))||place!=Place.FIELD||
                !act.salvage()||i!=0||c.revision!=revision||cash!=b.coins(who))return Answer.CHANGED;
        if(!EscortCapacity.optional(b.escorts,c))return Answer.CHANGED;
        if(!near)return Answer.DISTANT;
        if(!room)return Answer.PACK_FULL;
        var stamp=new CompoundTag();
        stamp.putInt("v",1);stamp.putUUID("owner",who);stamp.putUUID("run",c.run);
        stamp.putLong("attempt",shown.attempt);
        var saved=player.getCompound(Player.PERSISTED_NBT_TAG);
        saved.put(KEY,stamp);
        player.put(Player.PERSISTED_NBT_TAG,saved);
        c.spoils=false;c.change();b.escorts.revision++;b.setDirty();
        return Answer.OK;
    }
}
