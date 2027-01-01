package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** Each service owns a different SavedData record. The live hull is
 * transient and always uses the saved UUID, independent of ocean contracts. */
final class LakeLaunch extends SavedData {
    static final String KEY="crownatlas_lake_launch";
    static final String SOUTH_KEY="crownatlas_south_packet";
    static final String SPAN_KEY="crownatlas_lake_span";
    enum State { BERTH, SAILING, STOPPED }
    record Foot(double x,double y,double z){}
    private record Deck(UUID who,double u,double y,double v){}
    private static final ShipFrame LOCAL=ShipFrame.of(0,0,0);
    private final UUID ship;
    private UUID visitor;
    private int tick;
    private final boolean river;
    private boolean convoy,upstream;
    private int guard=-1,raid=-1;
    // Only the opt-in armed passage from South Bay carries a bowman.
    // A missed berth or abandoned trip must not create a second claim.
    private int duel=-1;
    private RiverReach reach=RiverReach.BAY;
    private boolean originFar;
    private State state=State.BERTH;
    private Deck deck;
    // Ephemeral authority. Even a pause at the same tick, or reloading
    // the same v5 save, requires a fresh choice from the passenger.
    private Object restAnchor=new Object();
    private CompoundTag damaged;

    private LakeLaunch(UUID ship,boolean river){this.ship=ship;this.river=river;}
    static LakeLaunch fresh(){
        return fresh(false,false);
    }
    static LakeLaunch freshSouth(boolean fromVineyard){
        return fresh(true,fromVineyard);
    }
    static LakeLaunch freshSouth(double x,double z){
        RiverReach first=DeltaCourse.nearCape(x,z,112)?RiverReach.CAPE:
                DeltaCourse.nearFerry(x,z,112)?RiverReach.WEST:
                SpindleCourse.nearSpindle(x,z,112)?RiverReach.VINE:null;
        if(first==null)return freshSouth(SouthCourse.west(x));
        var boat=fresh(true,true);
        boat.reach=first;
        boat.originFar=true;
        return boat;
    }
    private static LakeLaunch fresh(boolean river,boolean fromVineyard){
        var launch=new LakeLaunch(UUID.randomUUID(),river);
        launch.upstream=fromVineyard;
        launch.setDirty();
        return launch;
    }
    static LakeLaunch freshSpan(boolean bay){
        var boat=fresh(false,false);
        boat.reach=RiverReach.SPAN;
        boat.originFar=boat.upstream=bay;
        return boat;
    }
    static LakeLaunch span(ServerLevel l){
        var world=l.getServer().overworld();
        return world.getDataStorage().computeIfAbsent(LakeLaunch::readSpan,()->{
            var file=world.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(SPAN_KEY+".dat");
            if(!Files.notExists(file,LinkOption.NOFOLLOW_LINKS))return readSpan(null);
            var passengers=world.players();
            return freshSpan(passengers.size()==1&&LakeSpanCourse.nearBay(
                    passengers.get(0).getX(),passengers.get(0).getZ(),112));
        },SPAN_KEY);
    }
    static LakeLaunch savedSpan(ServerLevel level){
        return level.getServer().overworld().getDataStorage().get(LakeLaunch::readSpan,SPAN_KEY);
    }
    static LakeLaunch get(ServerLevel level){
        return service(level,false);
    }
    static LakeLaunch south(ServerLevel level){
        return service(level,true);
    }
    static LakeLaunch savedSouth(ServerLevel level){
        return level.getServer().overworld().getDataStorage().get(LakeLaunch::readSouth,SOUTH_KEY);
    }
    private static LakeLaunch service(ServerLevel level,boolean south){
        var world=level.getServer().overworld();
        String key=south?SOUTH_KEY:KEY;
        return world.getDataStorage().computeIfAbsent(t->read(t,south),()->{
            // The vanilla loader also calls the factory on failed reads.
            // An unreadable launch must never create another hull.
            var file=world.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(key+".dat");
            if(!Files.notExists(file,LinkOption.NOFOLLOW_LINKS))return read(null,south);
            // Either bank may be visited first. Once created, keep the same
            // physical boat on the bank at which the passenger left it.
            if(south&&world.players().size()==1){
                var passenger=world.players().get(0);
                return freshSouth(passenger.getX(),passenger.getZ());
            }
            return fresh(south,false);
        },key);
    }
    boolean locked(){return damaged!=null;}
    UUID ship(){return ship;}
    UUID visitor(){return visitor;}
    State state(){return state;}
    boolean docked(){return !locked()&&state==State.BERTH;}
    boolean sailing(){return !locked()&&state==State.SAILING;}
    boolean owns(UUID who){return who!=null&&who.equals(visitor);}
    boolean hasFoot(){return deck!=null;}
    /** A quote belongs to this exact mooring. Reloading, departing or
     * accepting a different call invalidates it, even on a round trip. */
    Object pierToken(){return restAnchor;}
    boolean idlePacket(){return (river||span())&&docked()&&!convoy&&visitor==null&&deck==null;}
    LakeLaunch previewEmpty(Object token,PacketPier dest,PacketPier.Run quoted){
        if(token!=restAnchor||!idlePacket())return null;
        var copy=new LakeLaunch(ship,river);
        copy.reach=reach;copy.upstream=upstream;copy.tick=tick;
        return copy.callEmpty(copy.pierToken(),dest,quoted)?copy:null;
    }
    boolean callEmpty(Object token,PacketPier dest,PacketPier.Run quoted){
        if(token!=restAnchor||!idlePacket()||dest==null||quoted==null||
                !quoted.equals(dest.from(PacketPier.berth(this))))return false;
        reach=quoted.last();
        upstream=originFar=quoted.up();
        tick=length();
        restAnchor=new Object();
        setDirty();
        return true;
    }
    int tick(){return tick;}
    boolean convoy(){return convoy;}
    boolean offshore(){return convoy&&capeward();}
    boolean river(){return river;}
    boolean span(){return reach==RiverReach.SPAN;}
    boolean atSpanBay(){return span()&&docked()&&farBank();}
    boolean upstream(){return upstream;}
    RiverReach reach(){return reach;}
    boolean spindle(){return reach==RiverReach.VINE;}
    boolean delta(){return reach.delta();}
    boolean capeward(){return reach==RiverReach.CAPE;}
    boolean longReach(){return reach!=RiverReach.BAY;}
    // The far bank of the first reach is the near bank of the second.
    // A visitor can keep the same feet and UUID when changing reaches.
    private boolean farBank(){return tick==0?upstream:!upstream;}
    private boolean bank(String id){return river&&docked()&&reach.origin(farBank()).equals(id);}
    boolean atSpindle(){return bank("spindle");}
    boolean atVineyard(){return bank("vineyard");}
    boolean atFerry(){return bank("west");}
    boolean atCape(){return bank("cape");}
    int length(){
        if(offshore())return CapeConvoy.LAST;
        return river||span()?reach.last(upstream):convoy?LakeConvoy.LAST:LakeCourse.LAST;
    }
    LakeCourse.Pose at(int n){
        if(offshore())return CapeConvoy.at(n);
        return river||span()?reach.at(upstream,n):convoy?LakeConvoy.at(n):LakeCourse.at(n);
    }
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
        return depart(who,withWings,false);
    }
    boolean startSpindle(UUID who){
        return atVineyard()&&depart(who,false,true);
    }
    boolean startDownstream(UUID who){
        return (atVineyard()||atSpindle()||atFerry())&&depart(who,false,true);
    }
    // The closed circuit must never be accepted by the ordinary river
    // escort or downstream ticket. Both begin at different quays.
    int guard(){return guard;}
    int duel(){return duel;}
    int raid(){return raid;}
    boolean startRaid(UUID who){
        if(!startCape(who,false))return false;
        raid=0;setDirty();return true;
    }
    boolean repel(UUID who,int lane){
        if(!sailing()||!offshore()||!owns(who)||!CapeRaid.active(raid,lane,tick))return false;
        raid|=DeckArrow.bit(lane);setDirty();return true;
    }
    boolean atBay(){return bank("southbay");}
    boolean startDuel(UUID who){
        if(!atBay()||!start(who,true))return false;
        duel=0;setDirty();return true;
    }
    boolean wound(UUID who){
        if(!sailing()||!owns(who)||!RiverDuel.active(duel,tick))return false;
        duel++;setDirty();return true;
    }
    boolean intercept(UUID who,int lane){
        if(!sailing()||!offshore()||!owns(who)||guard<0||CapeGuard.board(guard,lane,tick)!=1)return false;
        guard|=DeckArrow.bit(lane);setDirty();return true;
    }
    boolean startCape(UUID who){return startCape(who,false);}
    boolean startCape(UUID who,boolean defend){
        if(!atCape()||!pose().equals(CapeConvoy.at(0))||!start(who))return false;
        convoy=true;guard=defend?0:-1;
        return true;
    }
    private boolean depart(UUID who,boolean withWings,boolean downstream){
        if(!docked()||!eligible(who)||deck!=null&&!who.equals(deck.who))return false;
        if(span()){
            if(withWings||downstream||!pose().equals(reach.at(farBank(),0)))return false;
            upstream=originFar=farBank();
            restAnchor=new Object();
        }else if(river){
            boolean bay=bank("southbay");
            if(withWings&&!bay)return false;
            RiverReach next=atCape()?RiverReach.CAPE:
                    atFerry()?(downstream?RiverReach.CAPE:RiverReach.WEST):
                    atSpindle()?(downstream?RiverReach.WEST:RiverReach.VINE):
                    atVineyard()&&downstream?RiverReach.VINE:RiverReach.BAY;
            boolean nextUp=!bay&&!downstream;
            if(!pose().equals(next.at(nextUp,0)))return false;
            reach=next;upstream=originFar=nextUp;
            restAnchor=new Object();
        }
        convoy=withWings;
        visitor=who;tick=0;state=State.SAILING;setDirty();return true;
    }
    boolean resume(UUID who){
        if(locked()||state!=State.STOPPED||!owns(who))return false;
        state=State.SAILING;setDirty();return true;
    }
    SpindleRestPlan restPlan(UUID who){
        if(locked()||!longReach()||convoy||state!=State.STOPPED||!owns(who)||deck==null||
                !deck.who.equals(who)||!onDeck(deck))return null;
        return SpindleRestPlan.offer(this,who,restAnchor);
    }
    /** Project the existing footprint for physical checks before committing. */
    Foot restFoot(UUID who,SpindleRestPlan plan){
        if(plan==null||!plan.valid(this,who))return null;
        var frame=plan.pose().frame();
        return new Foot(frame.wx(deck.u,deck.v),deck.y,frame.wz(deck.u,deck.v));
    }
    /** Only after the server has checked the hull, guest and destination.
     * No arrival, passenger transfer or restart is implied by resting. */
    boolean rest(UUID who,SpindleRestPlan plan){
        if(plan==null||!plan.valid(this,who))return false;
        tick=plan.to();
        restAnchor=new Object();
        setDirty();return true;
    }
    /** Commit exactly one clear physical step. The packet changes banks
     * only at the final tick, after checking the real landing. */
    boolean advance(UUID who){
        if(!sailing()||!owns(who))return false;
        if(++tick==length()){
            visitor=null;
            // Return to the exact departure state of the normal v6 packet.
            if(offshore()){tick=0;guard=raid=-1;}
            // The river escort waits clear of the landing. An ordinary return
            // ticket must remain readable by a solo-packet client.
            if(river){convoy=false;duel=-1;}
            if(longReach())originFar=upstream;
            state=State.BERTH;
        }
        setDirty();return true;
    }
    /** At the very last, physically clear pose only. An old or damaged
     * landing must neither open the rail nor maroon its passenger. Both
     * courses share the exact same heading and position at this point. */
    boolean missBerth(UUID who){
        if(offshore()||!(river||span())||!sailing()||!owns(who)||tick+1!=length()||
                !at(length()).equals(reach.at(!upstream,0)))return false;
        upstream=!upstream;
        convoy=false;duel=-1;
        tick=0;state=State.STOPPED;setDirty();return true;
    }
    /** Disconnect, or a blocked course. Keep the last local deck position. */
    boolean pause(UUID who){
        if(!sailing()||!owns(who))return false;
        if(longReach())restAnchor=new Object();
        state=State.STOPPED;setDirty();return true;
    }
    /** A swimmer can return to this same hull but has no deck login privilege. */
    boolean stop(UUID who){
        if(locked()||!owns(who)||state==State.STOPPED&&deck==null)return false;
        deck=null;state=State.STOPPED;setDirty();return true;
    }
    boolean abandon(UUID who){
        if(locked()||state!=State.STOPPED||!owns(who)||hasFoot())return false;
        visitor=null;duel=raid=-1;setDirty();return true;
    }
    /** Caller has verified that the empty hull is unloaded and out of sight. */
    boolean recall(){
        if(locked()||state!=State.STOPPED||visitor!=null||hasFoot())return false;
        // A rejected landing reverses the timetable, not the home pier.
        if(longReach())upstream=originFar;
        convoy=false;guard=duel=raid=-1;tick=0;state=State.BERTH;setDirty();return true;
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
        if(!spot.equals(deck)){
            if(longReach()&&state==State.STOPPED)restAnchor=new Object();
            deck=spot;setDirty();
        }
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

    // If the loader could not even decode the existing file, there may be
    // no tag to round-trip. Preserve that file even on an explicit save.
    @Override public void save(java.io.File file){if(!locked())super.save(file);}
    @Override public CompoundTag save(CompoundTag tag){
        if(locked())return damaged.copy();
        // Never reinterpret a longer excursion as the old track. An older
        // client must keep the record untouched, even before the first light.
        if(offshore()){
            tag.putInt("v",raid>=0?10:guard>=0?8:7);
            if(raid>=0)tag.putInt("raid",raid);
            if(guard>=0)tag.putInt("guard",guard);
            tag.putString("leg","cape-drill");tag.putInt("course",CapeConvoy.VERSION);
            tag.putString("origin","cape");
        }else if(longReach()){
            tag.putInt("v",span()?1:delta()?6:5);tag.putString("leg",reach.leg);tag.putInt("course",reach.version());
            tag.putString("origin",reach.origin(originFar));
            if(originFar!=upstream)tag.putBoolean("diverted",true);
        }else{
            tag.putInt("v",duel>=0?9:river?(convoy?4:3):convoy?2:1);
            if(duel>=0)tag.putInt("skirmish",duel);
            tag.putInt("course",river?SouthCourse.VERSION:convoy?2:LakeCourse.VERSION);
        }
        if(river||span())tag.putBoolean("upstream",upstream);
        if(river&&convoy)tag.putInt("wings",offshore()?CapeConvoy.count():SouthConvoy.count());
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
        return read(tag,false);
    }
    static LakeLaunch readSouth(CompoundTag tag){
        return read(tag,true);
    }
    static LakeLaunch readSpan(CompoundTag tag){return read(tag,false,true);}
    private static LakeLaunch read(CompoundTag tag,boolean river){return read(tag,river,false);}
    private static LakeLaunch read(CompoundTag tag,boolean river,boolean span){
        try{
            require(tag!=null&&tag.hasUUID("ship"));
            var l=new LakeLaunch(tag.getUUID("ship"),river);
            int version=tag.getInt("v");
            l.convoy=version==(river?4:2)||river&&version==9;
            if(span){
                l.reach=RiverReach.SPAN;
                require(version==1&&l.reach.leg.equals(tag.getString("leg"))&&
                        tag.getInt("course")==l.reach.version());
                l.upstream=tag.getBoolean("upstream");
                l.originFar=l.reach.far.equals(tag.getString("origin"));
            }else if(river){
                if(version==7||version==8||version==10){
                    l.reach=RiverReach.CAPE;
                    l.convoy=l.originFar=true;
                }else if(version==5||version==6){
                    String leg=tag.getString("leg");
                    l.reach=version==5?RiverReach.VINE:
                            "west".equals(leg)?RiverReach.WEST:RiverReach.CAPE;
                    require(l.reach.leg.equals(leg)&&tag.getInt("course")==l.reach.version());
                    l.originFar=l.reach.far.equals(tag.getString("origin"));
                }else require((version==3||l.convoy)&&tag.getInt("course")==SouthCourse.VERSION);
                l.upstream=tag.getBoolean("upstream");
                require(!l.convoy||l.offshore()==l.upstream);
            }else require(l.convoy?tag.getInt("course")==2:tag.getInt("v")==1&&tag.getInt("course")==LakeCourse.VERSION);
            l.tick=tag.getInt("tick");
            if(version==8){
                l.guard=tag.getInt("guard");
                require(l.offshore()&&CapeGuard.valid(l.guard,l.tick));
            }
            l.state=State.valueOf(tag.getString("state"));
            require(!river||!l.convoy||!l.docked());
            require(!l.longReach()||!l.docked()||l.originFar==l.upstream);
            if(tag.hasUUID("visitor"))l.visitor=tag.getUUID("visitor");
            if(version==10){
                l.raid=tag.getInt("raid");
                require(river&&l.offshore()&&l.visitor!=null&&CapeRaid.valid(l.raid,l.tick));
            }
            if(version==9){
                l.duel=tag.getInt("skirmish");
                require(river&&l.reach==RiverReach.BAY&&!l.upstream&&l.convoy&&!l.docked()
                        &&l.visitor!=null&&RiverDuel.valid(l.duel,l.tick));
            }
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
            var broken=new LakeLaunch(null,river);
            broken.damaged=tag==null?new CompoundTag():tag.copy();
            return broken;
        }
    }
}
