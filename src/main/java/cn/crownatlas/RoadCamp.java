package cn.crownatlas;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import static cn.crownatlas.EscortLedger.*;

/** One Greenfield picket per dimension, independent of contracts and purses.
 * A camp can lose men and arrows without anybody signing a freight receipt.
 * A wild victory may leave one authenticated find at the fire. The camp
 * cannot create money, battle credit, entity drops or delivery receipts. */
final class RoadCamp extends SavedData {
    private static final String KEY="crownatlas_green_picket";
    static final long PEACE=48_000;
    static final int LEGACY=-1,BROKEN=-2;
    private final float[] life={FULL,FULL,FULL};
    private static final long[] RESTED={RoadEffort.RULES.capacity(),0,0,0,0,0,0};
    private final long[][] effort=new long[life.length][];
    private final UUID[] effortFor=new UUID[life.length];
    private int spent;
    private long relief;
    private CompoundTag damaged;
    private UUID bypass;
    private RoadSpoils find;
    private GreenBounty.Band band=new GreenBounty.Band(UUID.randomUUID(),0);
    private boolean commissioned;
    private UUID strike;
    private int woundSlot;
    private float remaining;
    UUID strike(){return strike;}
    UUID witness(int slot){
        woundSlot=slot;remaining=hp(slot);
        strike=UUID.randomUUID();setDirty();
        return strike;
    }
    GreenBounty.Band band(){return band;}
    void rememberBand(){commissioned=true;setDirty();}
    static long reliefAfter(long now){return Math.min(Math.max(0,now),Long.MAX_VALUE-PEACE)+PEACE;}
    boolean clearedAt(long tick){return count()==0&&tick>=band.raised()&&relief==reliefAfter(tick);}
    PatrolBook patrol=new PatrolBook();

    static RoadCamp get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(RoadCamp::read,()->{
            var root=level.getServer().getWorldPath(LevelResource.ROOT);
            return missing(DimensionType.getStorageFolder(level.dimension(),root).resolve("data").resolve(KEY+".dat"));
        },KEY);
    }
    // Vanilla also calls the factory after a read error. Only a confirmed
    // absence is a new post. Preserve unreadable files and unknown formats
    // even if a patrol subsequently dirties the shared SavedData.
    static RoadCamp missing(Path file){
        var camp=new RoadCamp();
        if(!Files.notExists(file,LinkOption.NOFOLLOW_LINKS))camp.damaged=new CompoundTag();
        return camp;
    }
    @Override public void save(File file){
        if(damaged==null)super.save(file);
    }
    static boolean single(ServerLevel level){
        var players=level.players();
        return players.size()==1&&BerthPassage.privateTrip(players.get(0));
    }
    /** Public sessions keep the original, owner-isolated encounters. */
    static int state(ServerLevel level){
        return single(level)?get(level).count():LEGACY;
    }
    int count(){
        if(damaged!=null)return BROKEN;
        int n=0;
        for(float h:life)if(h>0)n++;
        return n;
    }
    float hp(int slot){return life[slot-GUARDS];}
    int arrows(){return spent;}
    // A free picket has no persistent run. Carry the paid actions and relative
    // timers with the survivor, never the old clock, target or projectile.
    RoadReserve effort(UUID run,int slot){
        if(damaged!=null||slot<GUARDS||slot>=MULE||hp(slot)<=0)return null;
        var saved=effort[slot-GUARDS];
        return saved==null?null:RoadReserve.restore(run,slot,saved);
    }
    void remember(int slot,RoadReserve live){remember(slot,live,null);}
    void remember(int slot,RoadReserve live,UUID fight){
        if(damaged!=null||slot<GUARDS||slot>=MULE||hp(slot)<=0||live==null)return;
        if(!live.matches(slot,fight)||fight!=null&&!Freight.carrier(fight))return;
        var row=live.save();
        if(slot!=BOWMAN&&(row[4]!=0||row[5]!=0)||row[4]>0&&spent==0)return;
        if(Arrays.equals(row,RESTED)){row=null;fight=null;}
        int j=slot-GUARDS;
        if(Arrays.equals(effort[j],row)&&java.util.Objects.equals(effortFor[j],fight))return;
        effort[j]=row;effortFor[j]=fight;
        setDirty();
    }
    RoadSpoils find(){return damaged==null?find:null;}
    boolean leaveFind(UUID owner,UUID run){
        if(count()!=0||relief<PEACE||find!=null||owner==null||run==null)return false;
        find=new RoadSpoils(owner,run,relief);setDirty();return true;
    }
    void collect(){
        find=null;setDirty();
    }
    void report(int slot,float health,int used,long now){
        if(damaged!=null||slot<GUARDS||slot>=MULE||!Float.isFinite(health)||health<0||health>FULL||
                used<0||used>QUIVER||slot!=BOWMAN&&used!=0)return;
        int index=slot-GUARDS;
        float h=Math.min(health,life[index]);
        int n=slot==BOWMAN?(h==0?0:Math.max(spent,used)):spent;
        if(h==life[index]&&n==spent)return;
        life[index]=h;spent=n;
        if(h==0){effort[index]=null;effortFor[index]=null;}
        if(count()==0){
            bypass=null;
            relief=reliefAfter(now);
        }
        setDirty();
    }
    // Never repopulate within sight or during a run. Time alone does not
    // refill a single survivor or replace one dead member of a living gang.
    boolean returnIfAway(long now,boolean away,boolean active){
        if(count()!=0||!away||active||now<relief||relief==Long.MAX_VALUE)return false;
        band=new GreenBounty.Band(band.site(),now);strike=null;
        Arrays.fill(life,FULL);
        Arrays.fill(effort,null);Arrays.fill(effortFor,null);
        relief=0;spent=0;find=null;setDirty();
        return true;
    }
    boolean deploy(Company c,boolean ready){
        if(c==null||c.stage!=Stage.DIRECT||c.run==null||c.woods||c.hp[MULE]<=0)
            throw new IllegalArgumentException("not a direct delivery");
        // Only the run that actually passed an obstructed post gets the
        // exception. A stale file from a previous trip is not a safe pass.
        if(count()>0){bypass=ready?null:c.run;setDirty();}
        if(!ready||count()<=0){
            // The camp can be unreadable or one save behind. The manifest
            // itself must distinguish passage from a defeated post.
            c.passed=true;
            c.advance(Stage.CLEAR);
            return false;
        }
        for(int i=GUARDS;i<MULE;i++)c.hp[i]=hp(i);
        c.arrowsSpent=spent;
        c.advance(Stage.FIGHT);
        return true;
    }
    // A pre-camp save with a fight in progress has exactly its saved roster
    // (including its absent third slot). Split saves converge conservatively:
    // adopt the lower health / higher ammunition expenditure, never revive.
    void resume(Company c,long now){
        if(damaged!=null||c==null||c.woods||c.publicFight||c.passed)return;
        if(c.stage!=Stage.FIGHT){
            if((c.stage==Stage.CLEAR||c.stage==Stage.ARRIVED)&&count()>0&&!c.run.equals(bypass))
                for(int i=GUARDS;i<MULE;i++)report(i,0,0,now);
            return;
        }
        int used=spent;
        for(int i=GUARDS;i<MULE;i++){
            boolean wounded=hp(i)<c.hp[i];
            report(i,c.hp[i],i==BOWMAN?c.arrowsSpent:0,now);
            if(hp(i)==0){c.drop(i);continue;}
            c.hp[i]=hp(i);
            // Only the same fight and slot can prove a newer action. A hit
            // can force a weapon switch without paying for an attack. For
            // equal receipts only strictly lower health proves a later row.
            int j=i-GUARDS;
            if(!c.run.equals(effortFor[j])||i==BOWMAN&&used<c.arrowsSpent)continue;
            long prior=c.effort[i]==null?-1:c.effort[i].save()[2];
            if(effort[j][2]>prior||wounded&&effort[j][2]==prior)c.effort[i]=effort(c.run,i);
        }
        c.arrowsSpent=spent;
    }
    @Override public CompoundTag save(CompoundTag out){
        if(damaged!=null)return damaged.copy();
        var guard=patrol.save();
        // Keep the current format. Untouched posts need no effort fields.
        out.putInt("format",commissioned?3:guard==null?1:2);
        if(commissioned){
            out.putUUID("site",band.site());out.putLong("raised",band.raised());
        }else{out.remove("site");out.remove("raised");}
        if(strike!=null){
            out.putUUID("strike",strike);out.putInt("woundSlot",woundSlot);out.putFloat("remaining",remaining);
        }else{out.remove("strike");out.remove("woundSlot");out.remove("remaining");}
        if(guard!=null)out.put("watch",guard);
        else out.remove("watch");
        for(int i=0;i<life.length;i++){
            out.putFloat("guard"+i,life[i]);
            String key="effort"+(GUARDS+i);
            if(effort[i]!=null)out.putLongArray(key,effort[i].clone());
            else out.remove(key);
            String run="effortFor"+(GUARDS+i);
            if(effortFor[i]!=null)out.putUUID(run,effortFor[i]);
            else out.remove(run);
        }
        out.putInt("spent",spent);out.putLong("relief",relief);
        if(bypass!=null)out.putUUID("bypass",bypass);
        if(find!=null){
            out.putUUID("scout",find.owner());out.putUUID("cleared",find.run());
        }
        return out;
    }
    static RoadCamp read(CompoundTag in){
        var data=new RoadCamp();
        if(in.getInt("format")==3){
            try{
                data.band=new GreenBounty.Band(in.getUUID("site"),in.getLong("raised"));
                data.commissioned=true;
            }catch(RuntimeException invalid){data.damaged=in.copy();return data;}
        }
        if(in.contains("watch")){
            try{data.patrol=PatrolBook.read(in.getCompound("watch"));}
            catch(RuntimeException invalid){data.damaged=in.copy();return data;}
        }
        if(in.hasUUID("bypass"))data.bypass=in.getUUID("bypass");
        boolean valid=true;
        for(int i=0;i<data.life.length;i++){
            float h=data.life[i]=in.getFloat("guard"+i);
            if(!Float.isFinite(h)||h<0||h>FULL)valid=false;
        }
        if(data.commissioned&&in.hasUUID("strike")){
            data.strike=in.getUUID("strike");
            int slot=data.woundSlot=in.getInt("woundSlot");
            float h=data.remaining=in.getFloat("remaining");
            if(!Freight.carrier(data.strike)||slot<GUARDS||slot>=MULE||!(h<FULL&&h>=data.hp(slot)))valid=false;
        }
        data.spent=in.getInt("spent");data.relief=in.getLong("relief");
        for(int i=GUARDS;i<MULE;i++){
            String key="effort"+i;
            if(!in.contains(key))continue;
            try{
                var row=in.getLongArray(key);
                // Validate using the same slot rules as an active convoy.
                RoadReserve.restore(data.band.site(),i,row);
                if(data.hp(i)<=0||Arrays.equals(row,RESTED)||row[4]>0&&data.spent==0)valid=false;
                else data.effort[i-GUARDS]=row.clone();
                String run="effortFor"+i;
                if(in.hasUUID(run)&&Freight.carrier(in.getUUID(run)))data.effortFor[i-GUARDS]=in.getUUID(run);
            }catch(IllegalArgumentException malformed){valid=false;}
        }
        if(in.hasUUID("scout")&&in.hasUUID("cleared")){
            if(data.count()!=0)valid=false;
            data.find=new RoadSpoils(in.getUUID("scout"),in.getUUID("cleared"),data.relief);
        }
        if(!valid||data.spent<0||data.spent>QUIVER||data.spent>0&&data.hp(BOWMAN)==0||
                (data.count()==0?data.relief<reliefAfter(data.band.raised())||data.bypass!=null:data.relief!=0)||
                !data.save(new CompoundTag()).equals(in))
            data.damaged=in.copy();
        return data;
    }
}
