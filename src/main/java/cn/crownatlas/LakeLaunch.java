package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** One White Sail launch per world. The live hull is transient and always uses
 * this UUID. No passage ticket, cargo slot or trade ledger is involved. */
final class LakeLaunch extends SavedData {
    static final String KEY="crownatlas_lake_launch";
    enum State { BERTH, SAILING, STOPPED }
    record Foot(double x,double y,double z){}
    private record Deck(UUID who,double u,double y,double v){}
    private static final ShipFrame LOCAL=ShipFrame.of(0,0,0);
    private final UUID ship;
    private UUID visitor;
    private int tick;
    private boolean convoy;
    private State state=State.BERTH;
    private Deck deck;
    private CompoundTag damaged;

    private LakeLaunch(UUID ship){this.ship=ship;}
    static LakeLaunch fresh(){
        var launch=new LakeLaunch(UUID.randomUUID());
        launch.setDirty();
        return launch;
    }
    static LakeLaunch get(ServerLevel level){
        var world=level.getServer().overworld();
        return world.getDataStorage().computeIfAbsent(LakeLaunch::read,()->{
            // The vanilla loader also calls the factory on failed reads.
            // An unreadable launch must never create another hull.
            var file=world.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(KEY+".dat");
            return Files.notExists(file,LinkOption.NOFOLLOW_LINKS)?fresh():read(null);
        },KEY);
    }
    boolean locked(){return damaged!=null;}
    UUID ship(){return ship;}
    UUID visitor(){return visitor;}
    State state(){return state;}
    boolean docked(){return !locked()&&state==State.BERTH;}
    boolean sailing(){return !locked()&&state==State.SAILING;}
    boolean owns(UUID who){return who!=null&&who.equals(visitor);}
    boolean hasFoot(){return deck!=null;}
    int tick(){return tick;}
    boolean convoy(){return convoy;}
    int length(){return convoy?LakeConvoy.LAST:LakeCourse.LAST;}
    LakeCourse.Pose at(int n){return convoy?LakeConvoy.at(n):LakeCourse.at(n);}
    LakeCourse.Pose pose(){return at(tick);}

    private static boolean valid(UUID id){
        return id!=null&&(id.getLeastSignificantBits()|id.getMostSignificantBits())!=0;
    }
    private boolean eligible(UUID who){return valid(who)&&!who.equals(ship);}

    // Only the integrated server can establish physical presence on deck.
    // It calls start/resume after verifying the actor and the real hull.
    boolean start(UUID who){
        return start(who,false);
    }
    boolean start(UUID who,boolean withWings){
        if(!docked()||!eligible(who)||deck!=null&&!who.equals(deck.who))return false;
        convoy=withWings;
        visitor=who;tick=0;state=State.SAILING;setDirty();return true;
    }
    boolean resume(UUID who){
        if(locked()||state!=State.STOPPED||!owns(who))return false;
        state=State.SAILING;setDirty();return true;
    }
    /** Commit exactly one clear physical step. Both endpoints are the same berth. */
    boolean advance(UUID who){
        if(!sailing()||!owns(who))return false;
        if(++tick==length()){
            visitor=null;
            state=State.BERTH;
        }
        setDirty();return true;
    }
    /** Disconnect, or a blocked course. Keep the last local deck position. */
    boolean pause(UUID who){
        if(!sailing()||!owns(who))return false;
        state=State.STOPPED;setDirty();return true;
    }
    /** A swimmer can return to this same hull but has no deck login privilege. */
    boolean stop(UUID who){
        if(locked()||!owns(who)||state==State.STOPPED&&deck==null)return false;
        deck=null;state=State.STOPPED;setDirty();return true;
    }
    boolean abandon(UUID who){
        if(locked()||state!=State.STOPPED||!owns(who)||hasFoot())return false;
        visitor=null;setDirty();return true;
    }
    /** Caller has verified that the empty hull is unloaded and out of sight. */
    boolean recall(){
        if(locked()||state!=State.STOPPED||visitor!=null||hasFoot())return false;
        convoy=false;tick=0;state=State.BERTH;setDirty();return true;
    }

    private static boolean deckHeight(double y){
        return y>=LakeCourse.DECK_Y-.08&&y<LakeCourse.DECK_Y+2.85;
    }
    private boolean onDeck(Deck d){
        return eligible(d.who)&&(docked()||owns(d.who))&&Double.isFinite(d.u)&&Double.isFinite(d.v)&&
                deckHeight(d.y)&&LOCAL.covers(d.u,d.v,.08);
    }
    /** Call with authoritative feet after the hull has moved. At berth,
     * remembering an observer grants neither a reservation nor a departure. */
    boolean remember(UUID who,double wx,double y,double wz){
        if(locked())return false;
        var frame=pose().frame();
        var spot=new Deck(who,frame.u(wx,wz),y,frame.v(wx,wz));
        if(!onDeck(spot))return false;
        if(!spot.equals(deck)){deck=spot;setDirty();}
        return true;
    }
    boolean clear(UUID who){
        if(!hasFoot()||!deck.who.equals(who))return false;
        deck=null;setDirty();return true;
    }
    /** A short, local login check in the same spirit as DeckReturn. Never
     * move a player from shore, override a respawn or start the ship here. */
    Foot rejoin(UUID who,double wx,double y,double wz){
        if(locked()||sailing()||!hasFoot()||!deck.who.equals(who))return null;
        var frame=pose().frame();
        double x=frame.wx(deck.u,deck.v),z=frame.wz(deck.u,deck.v);
        if(!deckHeight(y)||Math.abs(y-deck.y)>.09||!frame.covers(wx,wz,.08)||
                Math.hypot(Math.hypot(x-wx,z-wz),y-deck.y)>1)return null;
        return new Foot(x,deck.y,z);
    }

    @Override public CompoundTag save(CompoundTag tag){
        if(locked())return damaged.copy();
        // Never reinterpret a longer excursion as the old track. An older
        // client must keep the record untouched, even before the first light.
        tag.putInt("v",convoy?2:1);tag.putInt("course",convoy?2:LakeCourse.VERSION);
        tag.putUUID("ship",ship);tag.putInt("tick",tick);tag.putString("state",state.name());
        if(visitor!=null)tag.putUUID("visitor",visitor);
        if(deck!=null){
            var d=new CompoundTag();
            d.putUUID("who",deck.who);d.putDouble("u",deck.u);d.putDouble("y",deck.y);d.putDouble("v",deck.v);
            tag.put("deck",d);
        }
        return tag;
    }
    private static void require(boolean ok){
        if(!ok)throw new IllegalArgumentException("invalid lake launch");
    }
    static LakeLaunch read(CompoundTag tag){
        try{
            require(tag!=null&&tag.hasUUID("ship"));
            var l=new LakeLaunch(tag.getUUID("ship"));
            l.convoy=tag.getInt("v")==2;
            require(l.convoy?tag.getInt("course")==2:tag.getInt("v")==1&&tag.getInt("course")==LakeCourse.VERSION);
            l.tick=tag.getInt("tick");
            l.state=State.valueOf(tag.getString("state"));
            if(tag.hasUUID("visitor"))l.visitor=tag.getUUID("visitor");
            require(valid(l.ship)&&l.tick>=0&&l.tick<=l.length()&&
                    (l.visitor==null||l.eligible(l.visitor)));
            if(l.docked())require(l.visitor==null&&((!l.convoy&&l.tick==0)||l.tick==l.length()));
            else require(l.tick<l.length()&&(!l.sailing()||l.visitor!=null));
            if(tag.contains("deck")){
                var d=tag.getCompound("deck");
                require(d.hasUUID("who"));
                l.deck=new Deck(d.getUUID("who"),d.getDouble("u"),d.getDouble("y"),d.getDouble("v"));
                require(l.onDeck(l.deck));
            }
            // Also reject non-canonical numeric types, partial IDs and unknown
            // fields before turning an in-flight autosave into a paused boat.
            require(tag.equals(l.save(new CompoundTag())));
            if(l.sailing())l.pause(l.visitor);
            return l;
        }catch(RuntimeException malformed){
            var broken=new LakeLaunch(null);
            broken.damaged=tag==null?new CompoundTag():tag.copy();
            return broken;
        }
    }
}
