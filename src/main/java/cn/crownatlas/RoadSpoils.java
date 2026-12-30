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
    private static final String FIELD="crownatlas:picket_spoils";
    static final int RECEIPTS=512;
    static int remaining(Act act){
        return switch(act){
            case TAKE_BLADE->32;
            case TAKE_BOW->64;
            default->throw new IllegalArgumentException("not a salvage choice");
        };
    }
    static RoadSpoils offer(Company c,CompoundTag player){
        if(c==null||!c.spoils||!c.canRecover())return null;
        var claim=new RoadSpoils(c.owner,c.run,(long)c.delivered+c.failed+1);
        return claim.available(player,KEY)?claim:null;
    }
    private boolean available(CompoundTag player,String key){
        String base=Player.PERSISTED_NBT_TAG;
        if(player.contains(base)&&!player.contains(base,Tag.TAG_COMPOUND))return false;
        var saved=player.getCompound(base);
        if(saved.contains(key)){
            var old=saved.getCompound(key);
            if(old.size()!=4||!old.contains("v",Tag.TAG_INT)||old.getInt("v")!=1||
                    !old.hasUUID("owner")||!owner.equals(old.getUUID("owner"))||
                    !old.hasUUID("run")||run.equals(old.getUUID("run"))||
                    !old.contains("attempt",Tag.TAG_LONG)||old.getLong("attempt")<1||
                    attempt<=old.getLong("attempt"))return false;
        }
        return true;
    }
    static RoadSpoils wild(RoadCamp camp,Company c,CompoundTag player){
        var grant=camp==null?null:camp.find();
        if(grant==null||c.active()||!grant.owner.equals(c.owner)||grant.attempt<=c.lastField||
                c.recovered.containsKey(grant.run)||!grant.available(player,FIELD))return null;
        return grant;
    }
    static Answer collect(VoyageBook b,UUID who,CompoundTag player,RoadSpoils shown,RoadCamp camp,
                          Place place,Act act,int i,long revision,long cash,boolean near,boolean room){
        if(b.locked())return Answer.LOCKED;
        var c=b.escorts.view(who);
        if(shown==null||!shown.equals(wild(camp,c,player))||place!=Place.FIELD||!act.salvage()||
                i!=0||c.revision!=revision||cash!=b.coins(who)||!EscortCapacity.optional(b.escorts,c))return Answer.CHANGED;
        if(!near)return Answer.DISTANT;
        if(!room)return Answer.PACK_FULL;
        // The camp, world purse and inventory carry independent evidence.
        // Restoring any single older file cannot mint a second piece.
        b.credit(who,0);
        b.escorts.people.putIfAbsent(who,c);
        c.lastField=shown.attempt;c.finds++;camp.collect();
        shown.issue(b,c,player,FIELD,act);
        return Answer.OK;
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
        c.spoils=false;
        shown.issue(b,c,player,KEY,act);
        return Answer.OK;
    }
    private void issue(VoyageBook b,Company c,CompoundTag player,String key,Act act){
        var stamp=new CompoundTag();
        stamp.putInt("v",1);stamp.putUUID("owner",owner);stamp.putUUID("run",run);
        stamp.putLong("attempt",attempt);
        var saved=player.getCompound(Player.PERSISTED_NBT_TAG);
        saved.put(key,stamp);
        player.put(Player.PERSISTED_NBT_TAG,saved);
        // Lost, discarded and worn-out gear must not grow the world save forever.
        if(c.recovered.size()>=RECEIPTS)c.recovered.remove(c.recovered.keySet().iterator().next());
        c.recovered.put(run,act==Act.TAKE_BLADE?1:2);
        c.change();b.escorts.revision++;b.setDirty();
    }
}
