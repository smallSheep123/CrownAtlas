package cn.crownatlas;

import cn.crownatlas.conflict.Conflict;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import static cn.crownatlas.WestRoute.Plan;

/** Orders for the two companies on the Goldvale–Sandford road. An
 * off-screen march is one timestamp and one order, never chunk tickets.
 * The order is sealed at departure, even if news from the ford changes. */
final class WestCampaign extends SavedData {
    static final String KEY="crownatlas_west_column";
    static final int FIRST=2400,PERIOD=12000,COUNT=24;
    static final int CAMP=3600;
    enum Phase { IDLE,MARCH,REST }
    private final UUID world;
    private long started=-1;
    private UUID batch,contact;
    private Plan plan;
    private Phase phase=Phase.IDLE;
    private CompoundTag damaged;
    final WestColumn scene=new WestColumn(this);
    WestCampaign(UUID world){this.world=world;}
    static WestCampaign get(ServerLevel l){
        return l.getDataStorage().computeIfAbsent(WestCampaign::read,()->{
            var home=l.getServer().getWorldPath(LevelResource.ROOT);
            var file=DimensionType.getStorageFolder(l.dimension(),home).resolve("data").resolve(KEY+".dat");
            return Files.notExists(file,LinkOption.NOFOLLOW_LINKS)?new WestCampaign(UUID.randomUUID()):read(new CompoundTag());
        },KEY);
    }
    static Component msg(String key,Object...args){
        return Component.translatable("journey.crownatlas.west."+key,args);
    }
    static void notice(ServerPlayer p){
        var l=p.serverLevel();
        var c=get(l);if(c.locked())return;
        var now=l.getGameTime();
        long next=now<FIRST?FIRST:slot(now)+PERIOD;
        if(c.phase==Phase.MARCH)p.sendSystemMessage(c.plan==Plan.PASS?
                msg("leaving",Waystation.town(123),Waystation.town(134)):msg("avoid"));
        else if(c.phase==Phase.REST)p.sendSystemMessage(msg("stopped"));
        else if(next>now&&next-now<=3600)p.sendSystemMessage(msg("westDesk",Waystation.town(134),(next-now+1199)/1200));
        else p.sendSystemMessage(msg("quiet"));
    }
    static void tick(ServerLevel l){
        if(l.dimension()!=Level.OVERWORLD||!(l.getChunkSource().getGenerator() instanceof MapGenerator))return;
        var c=get(l);
        if(c.locked())return;
        var ford=SandFront.get(l);
        var p=RoadCamp.single(l)?l.players().get(0):null;
        if(p==null||p.isRemoved()||!p.isAlive()||p.isSpectator()||p.hasDisconnected()||
                VoyageBook.get(l).locked()||ford.locked()){
            c.scene.clear();return;
        }
        long now=l.getGameTime();
        c.step(now,ford);
        c.scene.update(l,p,now);
    }
    UUID batch(){return batch;}
    Plan plan(){return plan;}
    Phase phase(){return phase;}
    long started(){return started;}
    boolean locked(){return damaged!=null;}
    boolean met(UUID who){return who!=null&&who.equals(contact);}
    boolean meet(UUID who){
        if(!valid(who)||phase==Phase.IDLE||locked()||contact!=null&&!met(who))return false;
        if(contact==null){contact=who;setDirty();}
        return true;
    }
    private static boolean valid(UUID u){return u!=null&&(u.getMostSignificantBits()|u.getLeastSignificantBits())!=0;}
    private static long slot(long now){return now<FIRST?-1:FIRST+(now-FIRST)/PERIOD*PERIOD;}
    private UUID identity(){return UUID.nameUUIDFromBytes((world+"/west/"+started).getBytes(StandardCharsets.UTF_8));}
    static Plan orders(SandFront f,long at){
        if(f.agreed())return Plan.PASS;
        // Leave the road to reinforcements during active fighting and
        // in the final approach to the muster. A patrol has no mandate
        // to fight merely because another country shares the road.
        var phase=f.phase();
        if(phase==Conflict.Phase.STANDOFF||phase==Conflict.Phase.WAR)return Plan.DETOUR;
        long next=f.musterAt();
        return next>=at&&next-at<=2100?Plan.DETOUR:Plan.PASS;
    }
    void step(long now,SandFront f){
        if(locked()||now<FIRST||now<started||now>Long.MAX_VALUE-PERIOD||f==null||f.locked())return;
        long due=slot(now);
        if(started!=due){
            started=due;batch=identity();contact=null;plan=orders(f,due);
            phase=Phase.MARCH;setDirty();
        }
        long elapsed=now-started;
        if(phase==Phase.MARCH&&elapsed>=WestRoute.duration(plan)+80){phase=Phase.REST;setDirty();}
        if(phase==Phase.REST&&elapsed>=WestRoute.duration(plan)+80+CAMP){phase=Phase.IDLE;setDirty();}
    }
    @Override public CompoundTag save(CompoundTag tag){
        if(locked())return damaged.copy();
        tag.putInt("v",1);tag.putUUID("world",world);
        if(started<0)return tag;
        tag.putLong("started",started);tag.putUUID("batch",batch);
        tag.putString("order",plan.name());tag.putString("phase",phase.name());
        if(contact!=null)tag.putUUID("met",contact);
        return tag;
    }
    @Override public void save(java.io.File file){if(!locked())super.save(file);}
    static WestCampaign read(CompoundTag tag){
        try{
            var c=new WestCampaign(tag.getUUID("world"));
            if(!valid(c.world))throw new IllegalArgumentException();
            if(tag.contains("started")){
                c.started=tag.getLong("started");
                c.phase=Phase.valueOf(tag.getString("phase"));
                c.plan=Plan.valueOf(tag.getString("order"));
                if(c.started<FIRST||c.started>Long.MAX_VALUE-PERIOD||slot(c.started)!=c.started||
                        c.plan==Plan.BATTLE)throw new IllegalArgumentException();
                c.batch=c.identity();
                if(tag.contains("met")){
                    c.contact=tag.getUUID("met");
                    if(!valid(c.contact))throw new IllegalArgumentException();
                }
            }
            if(!tag.equals(c.save(new CompoundTag())))throw new IllegalArgumentException();
            return c;
        }catch(RuntimeException e){
            var c=new WestCampaign(null);
            c.damaged=tag==null?new CompoundTag():tag.copy();
            return c;
        }
    }
}
