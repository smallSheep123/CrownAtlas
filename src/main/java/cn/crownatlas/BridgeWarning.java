package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** One optional warning handed to the Greenfields grain seller. The sighting
 * stays in this session. Only a decision for one identifiable load survives. */
final class BridgeWarning extends SavedData {
    static final String KEY="crownatlas_bridge_warning";
    static final int FRESH=3000,DELAY=1200;
    // departure==0 is a reservation for the next morning, not an active plan.
    record Target(UUID world,UUID batch,long morning,long departure){}
    record Offer(Target target,FieldSigns.Report print){}
    private record Receipt(UUID world,UUID batch,long morning,long made,long filed){
        boolean valid(){
            return known(world)&&known(batch)&&morning>=0&&morning<=Long.MAX_VALUE/24_000&&
                    made>=0&&made<=filed&&filed-made<=FRESH;
        }
    }
    private Receipt latest;
    private CompoundTag unsupported;

    static BridgeWarning get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(BridgeWarning::read,()->{
            var root=level.getServer().getWorldPath(LevelResource.ROOT);
            var file=DimensionType.getStorageFolder(level.dimension(),root).resolve("data").resolve(KEY+".dat");
            var data=new BridgeWarning();
            // The storage loader also signals "absent" for an unreadable
            // file. Leave it untouched and run ordinary departures instead.
            if(!Files.notExists(file,LinkOption.NOFOLLOW_LINKS))data.unsupported=new CompoundTag();
            return data;
        },KEY);
    }
    private static boolean known(UUID id){
        return id!=null&&(id.getMostSignificantBits()|id.getLeastSignificantBits())!=0;
    }
    Offer offer(BridgeJourney run,UUID who,FieldSigns.Report print,long now,long clock){
        if(unsupported!=null||!known(who)||print==null||!who.equals(print.observer())||
                !known(print.body())||who.equals(print.body())||print.heading()==null||
                print.made()<0||print.made()>print.examined()||print.examined()>now||now-print.made()>FRESH)
            return null;
        var target=run.nextLoad(now,clock);
        if(target==null||!run.covers(target,print.made(),now))return null;
        if(latest!=null){
            if(!latest.world.equals(target.world)||latest.made>=print.made()||now<latest.filed)return null;
            // A private escort can occupy the whole morning. The serial of
            // the unmade load then stays put. Only a NEW print may reserve
            // another morning; an already loaded cart can never be held twice.
            if(latest.batch.equals(target.batch)&&(target.departure>0||target.morning<latest.morning||
                    target.morning==latest.morning&&now-latest.filed<=24_000))return null;
        }
        return new Offer(target,print);
    }
    boolean accept(Offer seen,BridgeJourney run,UUID who,FieldSigns.Report current,long now,long clock){
        // Rebuild the offer, including the batch, after any rollover, newer
        // observation or delay spent in the conversation. Never retarget it.
        if(seen==null||!seen.equals(offer(run,who,current,now,clock)))return false;
        var target=seen.target;
        if(target.departure>0&&!run.hold(target,now))return false;
        latest=new Receipt(target.world,target.batch,target.morning,current.made(),now);
        setDirty();
        return true;
    }
    // Only the selected morning is valid. Sleeping advances the calendar
    // without manufacturing travel ticks. A missed day cannot bind a later load.
    boolean onLoad(UUID world,UUID batch,long morning,long now){
        if(latest==null||!latest.world.equals(world)||!latest.batch.equals(batch))return false;
        if(now<latest.filed)return false;
        if(latest.morning==morning&&now-latest.filed<=24_000)return true;
        // A skipped or late morning can still have the same market serial.
        // Do not announce a hold on the ordinary load, or block a fresh report.
        latest=null;
        setDirty();
        return false;
    }
    Target waiting(BridgeJourney run,long now,long clock){
        if(latest==null)return null;
        var target=run.nextLoad(now,clock);
        if(target==null||!latest.world.equals(target.world)||!latest.batch.equals(target.batch)||
                latest.morning!=target.morning||now<latest.filed)return null;
        // The deadline applies when loading, not halfway through a hold
        // already written into the cart's own durable travel plan.
        return target.departure>0||now-latest.filed<=24_000?target:null;
    }
    @Override public CompoundTag save(CompoundTag tag){
        if(unsupported!=null)return unsupported.copy();
        if(latest!=null){
            tag.putInt("v",1);tag.putUUID("world",latest.world);tag.putUUID("batch",latest.batch);
            tag.putLong("morning",latest.morning);tag.putLong("made",latest.made);tag.putLong("filed",latest.filed);
        }
        return tag;
    }
    static BridgeWarning read(CompoundTag tag){
        var data=new BridgeWarning();
        if(tag.isEmpty())return data;
        if(tag.hasUUID("world")&&tag.hasUUID("batch")){
            var saved=new Receipt(tag.getUUID("world"),tag.getUUID("batch"),
                    tag.getLong("morning"),tag.getLong("made"),tag.getLong("filed"));
            if(saved.valid()){
                data.latest=saved;
                if(tag.equals(data.save(new CompoundTag())))return data;
                data.latest=null;
            }
        }
        data.unsupported=tag.copy();
        return data;
    }
}
