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
 * Only an accepted rendezvous can change the captain's route, and only
 * while the two paths still coincide. New battle news cannot redirect it. */
final class WestCampaign extends SavedData {
    static final String KEY="crownatlas_west_column";
    static final int FIRST=2400,PERIOD=12000,COUNT=24;
    static final int CAMP=3600;
    private static final int SIGNAL=SandFront.MUSTER-WestClash.MUSTER;
    enum Phase { IDLE,MARCH,REST,WAR }
    private WestClash clash;
    // A single consignment travels past ordinary timetable slots; the
    // next actual field order retires it, even if one save was rolled back.
    private WestArrows.Receipt pending;
    WestArrows.Receipt pending(){return pending;}
    void ship(WestArrows.Receipt receipt){pending=receipt;setDirty();}
    WestClash fight(){return clash;}
    // Only the initial muster can send a field order before the regular
    // road timetable begins. Keep its origin with the order and its receipt.
    record Early(UUID origin,UUID ford){
        static boolean validFor(Early order,long start){
            return start>=FIRST?order==null:start>=SIGNAL&&order!=null&&valid(order.origin)&&
                    SandFront.battleId(order.origin,start-SIGNAL).equals(order.ford);
        }
        void write(CompoundTag t){t.putUUID("early",origin);t.putUUID("ford",ford);}
        static Early read(CompoundTag t,long start){
            if(start>=FIRST)return null;
            if(!t.hasUUID("early")||!t.hasUUID("ford"))throw new IllegalArgumentException("missing muster origin");
            return new Early(t.getUUID("early"),t.getUUID("ford"));
        }
    }
    private Early early;
    Early early(){return early;}
    boolean sameFord(SandFront f){return early==null||early.ford.equals(f.batch());}
    private WestGuide guide;
    private final WestRelay relay=new WestRelay();
    WestGuide guide(){return guide;}
    boolean north(WestGuide.Offer offer,UUID who,int captain,long now){
        if(guide==null||!guide.confirm(this,offer,who,captain,now))return false;
        plan=Plan.DETOUR;setDirty();return true;
    }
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
    // A dispatch belongs to this local muster, including when the rider
    // dismounts or crosses the edge twice. It is not a saved scout report.
    private UUID heard;
    boolean orderAvailable(SandFront f,long now){
        if(locked()||f==null||f.locked()||f.batch()==null||f.batch().equals(heard)||
                f.phase()!=Conflict.Phase.STANDOFF||f.agreed()||now<f.opened()||f.remaining(now)==0)return false;
        long call=f.opened()+SIGNAL;
        // In the first minutes the ford has the road to itself. Later a
        // patrol may still be passing, so wait for the actual field order.
        if(call<FIRST&&now<=call&&started<0)return true;
        return started==call&&now>=call&&phase==Phase.MARCH&&plan==Plan.BATTLE&&sameFord(f)&&
                clash!=null&&clash.opened()==f.opened()+SandFront.MUSTER&&clash.ended()==0;
    }
    static void dawnNotice(ServerPlayer p,SandFront f,long now){
        var c=get(p.serverLevel());
        if(!c.orderAvailable(f,now))return;
        if(p.isPassenger()&&(!(p.getVehicle() instanceof net.minecraft.world.entity.animal.horse.Horse h)||
                h.getControllingPassenger()!=p||!SaddleYard.owned(p.getUUID(),h)))return;
        c.heard=f.batch();
        long steps=Math.round(p.position().subtract(WestRoute.CENTER).horizontalDistance());
        p.sendSystemMessage(msg("dawn.order",steps,(f.remaining(now)+19)/20));
    }
    static void notice(ServerPlayer p){
        var l=p.serverLevel();
        var c=get(l);if(c.locked())return;
        var now=l.getGameTime();
        WestGuide.notice(p,c,now);
        long next=now<FIRST?FIRST:slot(now)+PERIOD;
        if(c.clash!=null&&c.phase!=Phase.IDLE){
            if(c.phase==Phase.MARCH)p.sendSystemMessage(msg("notice"));
            else if(c.phase==Phase.WAR)p.sendSystemMessage(msg("live"));
            else p.sendSystemMessage(c.result());
            int passing=WestBypass.age(c,now);
            if(c.phase!=Phase.REST&&passing>=0&&passing<WestRoute.roadEnd(Plan.DETOUR))
                p.sendSystemMessage(msg("bypass.hint"));
            WestArrows.hint(p,c,now);
            return;
        }
        if(c.phase==Phase.MARCH)p.sendSystemMessage(c.plan==Plan.PASS?
                msg("leaving",Waystation.town(123),Waystation.town(134)):msg("avoid"));
        else if(c.phase==Phase.REST)p.sendSystemMessage(msg("stopped"));
        else if(next>now&&next-now<=3600)p.sendSystemMessage(msg("westDesk",Waystation.town(134),(next-now+1199)/1200));
        else p.sendSystemMessage(msg("quiet"));
    }
    Component result(){
        if(clash==null||clash.ended()==0)return msg("quiet");
        if(clash.pact())return msg("peace");
        return clash.winner()==0?msg("tie",clash.alive(1),clash.alive(2)):
                msg("win",SandColors.name(clash.winner()),clash.alive(1),clash.alive(2));
    }
    static void tick(ServerLevel l){
        if(l.dimension()!=Level.OVERWORLD||!(l.getChunkSource().getGenerator() instanceof MapGenerator))return;
        var c=get(l);
        if(c.locked())return;
        var ford=SandFront.get(l);
        var p=RoadCamp.single(l)?l.players().get(0):null;
        if(p!=null&&!p.isAlive()&&c.clash!=null&&c.clash.withdraw(p.getUUID()))c.setDirty();
        if(p==null||p.isRemoved()||!p.isAlive()||p.isSpectator()||p.hasDisconnected()||
                VoyageBook.get(l).locked()||ford.locked()){
            c.scene.clear();return;
        }
        long now=l.getGameTime();
        var previous=c.fight();
        c.step(now,ford,VoyageBook.get(l));
        if(previous!=c.fight()&&c.fight()!=null)WestTransfer.hint(p,ford,c);
        c.scene.update(l,p,now);
        if(now%WestRelay.PERIOD==0)c.relay.observe(p,c,now);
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
    UUID world(){return world;}
    static UUID battleId(UUID world,long started){
        return UUID.nameUUIDFromBytes((world+"/west/"+started).getBytes(StandardCharsets.UTF_8));
    }
    private UUID identity(){return battleId(world,started);}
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
    private void move(long at,Plan order){
        started=at;batch=identity();contact=null;plan=order;guide=null;early=null;
        clash=plan==Plan.BATTLE?new WestClash(batch,at):null;
        phase=Phase.MARCH;setDirty();
    }
    void step(long now,SandFront f){step(now,f,null);}
    void step(long now,SandFront f,VoyageBook book){
        if(locked()||now<0||now<started||now>Long.MAX_VALUE-PERIOD||f==null||f.locked())return;
        long due=slot(now);
        // Orders leave the ford only after a real muster has begun. A
        // patrol currently crossing the road finishes its existing job.
        // A witnessed ordinary camp may stand down in place. No live
        // clash, recovery action or hospital escort can be handed over.
        if(f.phase()==Conflict.Phase.STANDOFF&&!f.agreed()){
            long called=f.opened()+SIGNAL;
            // Accept an early order at the actual signal tick only. Loading
            // an old game later must never invent a second force retroactively.
            boolean first=called<FIRST&&started<0&&now==called;
            if((first||called>=FIRST&&started<called&&now>=called&&now<called+200)&&
                    phase!=Phase.MARCH&&phase!=Phase.WAR&&scene.available(called)){
                move(called,Plan.BATTLE);
                WestArrows.issue(book,this,pending);
                pending=null;
                if(first)early=new Early(f.world(),f.batch());
            }
        }
        if(clash!=null){
            long was=clash.ended();
            if(now>=clash.opened()){
                if(phase==Phase.MARCH){phase=Phase.WAR;setDirty();}
                boolean treaty=!sameFord(f)||f.agreed()&&f.opened()+SandFront.MUSTER==clash.opened();
                if(clash.advance(now,scene.attended(batch),treaty))setDirty();
                if(was==0&&clash.ended()!=0){phase=Phase.REST;setDirty();}
                if(phase==Phase.REST&&now>=clash.ended()+CAMP){phase=Phase.IDLE;setDirty();}
            }
            if(phase!=Phase.IDLE||due<clash.ended()+CAMP)return;
        }
        if(due<0)return;
        if(started<due){
            move(due,orders(f,due));
            // One ordinary departure only. Never redirect a standing
            // detour or interfere with a dispatch to the battlefield.
            if(plan==Plan.PASS&&f.dressing()!=null&&due==WestGuide.departure(f.tick()))
                guide=WestGuide.survivor(f);
        }
        long elapsed=now-started;
        if(phase==Phase.MARCH&&elapsed>=WestRoute.duration(plan)+80){phase=Phase.REST;setDirty();}
        if(phase==Phase.REST&&elapsed>=WestRoute.duration(plan)+80+CAMP){phase=Phase.IDLE;setDirty();}
    }
    @Override public CompoundTag save(CompoundTag tag){
        if(locked())return damaged.copy();
        boolean retained=scene.camp.count()>0;
        tag.putInt("v",retained?5:early!=null?4:guide!=null?3:clash==null?1:2);tag.putUUID("world",world);
        if(retained)tag.put("camp",scene.camp.save());
        if(started<0)return tag;
        tag.putLong("started",started);tag.putUUID("batch",batch);
        tag.putString("order",plan.name());tag.putString("phase",phase.name());
        if(contact!=null)tag.putUUID("met",contact);
        if(clash!=null)tag.put("clash",clash.save());
        if(early!=null)early.write(tag);
        if(guide!=null)tag.put("guide",guide.save());
        if(pending!=null)tag.put("bundle",pending.write());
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
                c.early=Early.read(tag,c.started);
                if(!Early.validFor(c.early,c.started)||c.started>Long.MAX_VALUE-PERIOD||
                        c.early!=null&&c.plan!=Plan.BATTLE)throw new IllegalArgumentException();
                c.batch=c.identity();
                if(c.plan==Plan.BATTLE){
                    c.clash=WestClash.read(c.batch,c.started,tag.getCompound("clash"));
                    if((c.phase==Phase.MARCH||c.phase==Phase.WAR)!=(c.clash.ended()==0))throw new IllegalArgumentException();
                    if(c.phase==Phase.MARCH&&(c.clash.rounds()!=0||c.clash.startedFighting()))
                        throw new IllegalArgumentException();
                }else if(slot(c.started)!=c.started||c.phase==Phase.WAR)throw new IllegalArgumentException();
                if(tag.contains("met")){
                    c.contact=tag.getUUID("met");
                    if(!valid(c.contact))throw new IllegalArgumentException();
                }
                if(tag.contains("bundle")){
                    var r=WestArrows.Receipt.read(tag.getCompound("bundle"));
                    if(!r.field().equals(c.world)||r.start()>c.started||
                            (c.clash==null?c.started<=r.paid():!r.batch().equals(c.batch)||
                             !java.util.Objects.equals(r.early(),c.early)||r.end()!=c.clash.ended()||
                             c.clash.pact()||r.side()!=c.clash.winner()||c.clash.hp(r.index())<=0))
                        throw new IllegalArgumentException("wrong arrow consignment");
                    c.pending=r;
                }
                if(tag.contains("guide"))c.guide=WestGuide.read(tag.getCompound("guide"),c);
                if(tag.contains("camp"))c.scene.camp.read(tag.getCompound("camp"));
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
