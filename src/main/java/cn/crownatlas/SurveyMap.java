package cn.crownatlas;

import cn.crownatlas.exploration.ExplorationLedger;
import cn.crownatlas.exploration.ExplorationLedger.Key;
import cn.crownatlas.exploration.ExplorationLedger.Visit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/** One map per player per dimension in that level's own data storage.
 * Keep unknown or damaged input intact. Opening the map is never a visit. */
final class SurveyMap extends SavedData {
    static final int FORMAT=1;
    final SurveySheet sheet=new SurveySheet();
    final SurveyWake wake=new SurveyWake();
    private final UUID owner;
    private final String dimension;
    private ExplorationLedger visits=new ExplorationLedger();
    private CompoundTag preserved;
    private SandIntel intel;
    private Tag unreadNote;
    private TrailLore lore=TrailLore.EMPTY;
    private Tag unreadLore;
    private BlockPos pin;
    // Keep public landmarks separate from the v1 "pin" tag. An old reader
    // must never mistake an unvisited city for a corrupt terrain sample.
    private int destination=-1;
    SurveyMap(UUID owner,String dimension){
        this.owner=owner; this.dimension=dimension;
    }
    static boolean available(ServerPlayer p){
        return p!=null && p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator;
    }
    static SurveyMap get(ServerPlayer p){
        var level=p.serverLevel();
        UUID who=p.getUUID();
        String key=level.dimension().location().toString();
        return level.getDataStorage().computeIfAbsent(tag->read(tag,who,key),
                ()->new SurveyMap(who,key),"crownatlas_chart_"+who);
    }
    static boolean known(ServerPlayer p,int x,int z){
        return available(p)&&get(p).sheet.known(x,z);
    }
    static BlockPos pin(ServerPlayer p){
        return available(p)?get(p).pin:null;
    }
    BlockPos pin(){return pin;}
    SandIntel intel(){return intel;}
    TrailLore lore(){return lore;}
    boolean study(TrailLore.Bearing b){
        if(locked()||lore==null||b==null||!lore.needs(b.town())||!sheet.known(b.x(),b.z())||!b.valid())return false;
        lore=lore.add(b);
        setDirty();
        return true;
    }
    boolean learn(SandIntel next){
        if(locked()||unreadNote!=null||next==null||next.equals(intel)||intel!=null&&intel.heard()>next.heard())return false;
        intel=next;
        setDirty();
        return true;
    }
    boolean locked(){return preserved!=null;}
    boolean mark(BlockPos at){
        if(locked()||at!=null&&(at.getY()!=0||!sheet.known(at.getX(),at.getZ())))return false;
        if(destination<0&&java.util.Objects.equals(pin,at))return true;
        destination=-1;
        pin=at==null?null:at.immutable();
        setDirty();
        return true;
    }
    boolean mark(BlockPos at,RoadCharts roads){
        if(at==null||sheet.known(at.getX(),at.getZ()))return mark(at);
        if(locked()||at.getY()!=0||!roads.allows(at.getX(),at.getZ()))return false;
        if(!at.equals(pin)){
            destination=RoadCharts.centre(at.getX(),at.getZ());
            pin=at.immutable();setDirty();
        }
        return true;
    }
    void reconcile(RoadCharts roads){
        if(locked()||destination<0)return;
        if(sheet.known(pin.getX(),pin.getZ()))mark(pin);
        else if(!roads.lists(destination))mark(null);
    }
    boolean visit(SurveySites.Site site,long tick){
        if(locked()||!sheet.known(site.x(),site.z()))return false;
        if(!visits.arrive(new Key(owner,dimension,site.id()),tick))return false;
        setDirty();
        return true;
    }
    void knownSites(Consumer<SurveySites.Site> out){
        for(var visit:visits.snapshot().visits()){
            var s=SurveySites.ALL.get(visit.key().placeId());
            if(s!=null&&sheet.known(s.x(),s.z()))out.accept(s);
        }
    }
    private static void require(boolean ok){
        if(!ok)throw new IllegalArgumentException("Bad chart");
    }
    private static ListTag list(CompoundTag t,String key){
        require(t.get(key) instanceof ListTag);
        var entries=(ListTag)t.get(key);
        require(entries.isEmpty()||entries.getElementType()==Tag.TAG_COMPOUND);
        return entries;
    }
    static SurveyMap read(CompoundTag tag,UUID who,String dimension){
        try {
            require(tag.contains("format",Tag.TAG_INT)&&tag.getInt("format")==FORMAT&&
                    tag.hasUUID("owner")&&tag.getUUID("owner").equals(who)&&
                    tag.getString("world").equals(dimension));
            SurveyMap m=new SurveyMap(who,dimension);
            // An unknown annotation must not lock the chart, hide a pin or
            // be rewritten by ordinary exploration on this version.
            if(tag.contains("sandNote")){
                var raw=tag.get("sandNote");
                m.intel=SandIntel.read(raw);
                if(m.intel==null)m.unreadNote=raw.copy();
            }
            for(var value:list(tag,"pages")){
                CompoundTag t=(CompoundTag)value;
                require(t.contains("page",Tag.TAG_INT)&&t.contains("swatches",Tag.TAG_INT_ARRAY));
                m.sheet.restore(t.getInt("page"),t.getIntArray("swatches"));
            }
            if(tag.contains("trailLore")){
                var raw=tag.get("trailLore");
                m.lore=TrailLore.read(raw);
                if(m.lore==null||!m.lore.supported(m.sheet)){
                    m.unreadLore=raw.copy();
                    m.lore=null;
                }
            }
            if(tag.contains("wake")){
                require(tag.contains("wake",Tag.TAG_INT_ARRAY));
                m.wake.restore(tag.getIntArray("wake"),m.sheet);
            }
            if(tag.contains("pin")){
                require(tag.contains("pin",Tag.TAG_LONG));
                m.pin=BlockPos.of(tag.getLong("pin"));
                require(m.pin.getY()==0&&m.sheet.known(m.pin.getX(),m.pin.getZ()));
            }
            if(tag.contains("destination")){
                require(m.pin==null&&tag.contains("destination",Tag.TAG_INT));
                m.destination=tag.getInt("destination");
                require(RoadCharts.valid(m.destination));
                var town=RoadCharts.town(m.destination);
                m.pin=new BlockPos(town.x(),0,town.z());
            }
            var history=new ArrayList<Visit>();
            for(var e:list(tag,"visits")){
                var t=(CompoundTag)e;
                require(t.contains("place",Tag.TAG_STRING)&&t.contains("first",Tag.TAG_LONG));
                history.add(new Visit(new Key(who,dimension,t.getString("place")),t.getLong("first")));
            }
            require(tag.contains("ledger",Tag.TAG_INT));
            m.visits=ExplorationLedger.restore(new ExplorationLedger.Snapshot(tag.getInt("ledger"),history));
            return m;
        }catch(RuntimeException malformed){
            var locked=new SurveyMap(who,dimension);
            locked.preserved=tag.copy();
            return locked;
        }
    }
    @Override public CompoundTag save(CompoundTag t){
        if(locked())return preserved.copy();
        t.putInt("format",FORMAT);
        t.putUUID("owner",owner);t.putString("world",dimension);
        if(intel!=null)t.put("sandNote",intel.save());
        else if(unreadNote!=null)t.put("sandNote",unreadNote.copy());
        else t.remove("sandNote");
        if(unreadLore!=null)t.put("trailLore",unreadLore.copy());
        else if(!lore.bearings().isEmpty())t.put("trailLore",lore.write());
        else t.remove("trailLore");
        if(!wake.empty())t.putIntArray("wake",wake.snapshot());
        t.remove("destination");t.remove("pin");
        if(destination>=0)t.putInt("destination",destination);
        else if(pin!=null)t.putLong("pin",pin.asLong());
        var pages=new ListTag();
        for(var e:sheet.pages.entrySet()){
            var entry=new CompoundTag();
            entry.putInt("page",e.getKey());
            // The IO worker may compress the returned tag on another thread.
            entry.putIntArray("swatches",e.getValue().cells.clone());
            pages.add(entry);
        }
        t.put("pages",pages);
        var log=visits.snapshot();
        t.putInt("ledger",log.version());
        var records=new ListTag();
        for(var v:log.visits()){
            var entry=new CompoundTag();
            entry.putString("place",v.key().placeId());entry.putLong("first",v.firstTick());
            records.add(entry);
        }
        t.put("visits",records);
        return t;
    }
}
