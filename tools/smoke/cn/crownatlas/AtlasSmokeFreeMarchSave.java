package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** Reopen only the marked solo QA world. No editing of the ledger or
 * player data. Compare the HOME roster and the camp before and after login. */
final class AtlasSmokeFreeMarchSave {
    enum Stop { HOME, OUTSIDE, GREY_POST, GRAIN, SERVICE, BOWS, LAKE, ISLAND, MUSTER, WINGS, CAPTAIN, TRACKS, WARNING, RELAY, FIELD, SOUTH, PAY, POST, SOUTH_WINGS, SAND, HIRE, RESERVE, ABBEY, RANGE, BEACON, FEN, DETAIL, FEN_WATCH, QUARRY, QUARRY_HELM, CAMP_BREAK, CAMP_PASS, INTEL, RUG, AMBER, APPEAL, LED, SHEAF }
    private enum Step { STILL, TITLE, LOGIN, DONE }
    private final Path save,marker;
    private final String scratch,token;
    private final int quarry,campNight;
    private final boolean appeal,amber,rug,intel,detail,outside,grain,service,bows,lake,island,muster,wings,captain,tracks,relay,field,south,pay,post,sand,hire,reserve,abbey,range,beacon,fen,fenWatch;
    private CompoundTag warning;
    private final String label;
    private final long seed;
    private final UUID owner;
    private final Thread old;
    private final int stillTicks;
    private volatile Step step=Step.STILL;
    private int ticks,idle;
    private boolean accepted;
    private Vec3 feet;
    private Snapshot before;
    private CompletableFuture<Boolean> audit;

    AtlasSmokeFreeMarchSave(Minecraft mc,Path save,String scratch,long seed,boolean outside){
        this(mc,save,scratch,seed,outside?Stop.OUTSIDE:Stop.HOME);
    }
    AtlasSmokeFreeMarchSave(Minecraft mc,Path save,String scratch,long seed,Stop stop){
        this.save=save;this.scratch=scratch;this.seed=seed;
        this.outside=stop==Stop.OUTSIDE;
        grain=stop==Stop.GRAIN;
        tracks=stop==Stop.TRACKS||stop==Stop.WARNING;
        amber=stop==Stop.AMBER;
        island=stop==Stop.ISLAND||amber;
        beacon=stop==Stop.BEACON;
        wings=stop==Stop.WINGS||stop==Stop.SOUTH_WINGS;
        south=stop==Stop.SOUTH||stop==Stop.SOUTH_WINGS;
        lake=stop==Stop.LAKE||wings||south;
        relay=stop==Stop.RELAY;intel=stop==Stop.INTEL;
        bows=stop==Stop.BOWS;
        appeal=stop==Stop.APPEAL;
        muster=stop==Stop.MUSTER;
        captain=stop==Stop.CAPTAIN;
        field=stop==Stop.FIELD;
        pay=stop==Stop.PAY;
        post=stop==Stop.POST;
        reserve=stop==Stop.RESERVE;
        hire=stop==Stop.HIRE||reserve;
        range=stop==Stop.RANGE;
        abbey=stop==Stop.ABBEY||range;
        rug=stop==Stop.RUG;
        campNight=stop==Stop.CAMP_BREAK?1:stop==Stop.CAMP_PASS?2:0;
        quarry=stop==Stop.QUARRY?1:stop==Stop.QUARRY_HELM?3:0;
        fenWatch=stop==Stop.FEN_WATCH;
        fen=fenWatch||stop==Stop.FEN;
        sand=stop==Stop.SAND||hire||abbey;
        detail=stop==Stop.DETAIL;
        service=appeal||detail||stop==Stop.SERVICE||bows||muster||captain||field||pay||post;
        // At the live post, save as soon as we have stopped. Keep both
        // independent client/server position checks before disconnecting.
        stillTicks=stop==Stop.GREY_POST?2:8;
        label=stop==Stop.SHEAF?"SHEAF_":stop==Stop.LED?"LEAD_":appeal?"APPEAL_":amber?"AMBER_":rug?"RUG_":intel?"INTEL_":campNight==1?"BIV_BREAK_":campNight==2?"BIV_PASS_":quarry==1?"QUARRY_LOAD_":quarry==3?"QUARRY_HELM_":detail?"DETAIL_":fenWatch?"WATCH_":fen?"FEN_":beacon?"BEACON_":range?"RANGE_":abbey?"ABBEY_":reserve?"RESERVE_":hire?"HIRE_":sand?"SAND_":post?"POST_":south?"SOUTH_":stop==Stop.WARNING?"WARNING_":tracks?"TRACKS_":field?"FIELD_":captain?"CAPTAIN_":muster?"MUSTER_":island?"ISLE_":relay?"RELAY_":lake?"LAKE_":bows?"BOW_":service?"SERVICE_":grain?"GRAIN_":stop==Stop.GREY_POST?"HUNT_POST_":outside?"FREE_MARCH_OUTSIDE_":"FREE_MARCH_";
        var s=mc.getSingleplayerServer();
        check(Boolean.getBoolean("atlas.smoke")&&s!=null&&mc.player!=null&&mc.isLocalServer()
                &&mc.getCurrentServer()==null&&mc.player.isAlive(),"not a local QA trip");
        owner=mc.player.getUUID();
        old=s.getRunningThread();
        marker=save.resolve(stop==Stop.LED?".atlas-led":appeal?".atlas-appeal":amber?".atlas-amber":rug?".atlas-home-shop":intel?".atlas-intel":campNight==1?".atlas-biv-break":campNight==2?".atlas-biv-pass":quarry==1?".atlas-load":quarry==3?".atlas-helm":detail?".atlas-detail":fenWatch?".atlas-watch":fen?".atlas-fen":beacon?".atlas-beacon":range?".atlas-range":abbey?".atlas-abbey":reserve?".atlas-reserve":hire?".atlas-hire":sand?".atlas-sand":south?".atlas-south":stop==Stop.WARNING?".atlas-warning":tracks?".atlas-tracks":field?".atlas-field":captain?".atlas-captain":muster?".atlas-muster":island?".atlas-island":relay?".atlas-relay":lake?".atlas-lake":bows?".atlas-bows":service?".atlas-service":grain?".atlas-grain":stop==Stop.GREY_POST?".atlas-hunt-post":outside?".atlas-march-outside":".atlas-march-home");
        token=scratch+" "+owner+" "+UUID.randomUUID();
    }

    private Path tripMarker(){
        if(westVolley!=null)return save.resolve(".atlas-west-volley"); // the sale already owns .atlas-sand
        if(sheaf!=null)return save.resolve(".atlas-sheaf-mount");
        if(guide!=null)return save.resolve(".atlas-west-guide");
        if(relief!=null&&reliefEnd)return save.resolve(".atlas-relief-truce");
        if(office!=null)return save.resolve(office.relief()?".atlas-birch-relief":".atlas-birch-office");
        // The qualification leg of this same world owns .atlas-south.
        if(bolts!=null)return save.resolve(".atlas-cape-bolts");
        return coverWear>0?save.resolve(".atlas-guard"):marker;
    }
    private void identify(Minecraft mc,boolean marked)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))
                &&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")
                &&home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())
                &&home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())
                &&save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())
                &&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong march scratch location");
        var current=tripMarker();
        if(marked)check(Files.isRegularFile(current,LinkOption.NOFOLLOW_LINKS)&&current.equals(current.toRealPath())
                &&Files.size(current)==token.length()&&Files.readString(current).equals(token),"wrong trip marker");
    }

    private ServerPlayer host(MinecraftServer s,boolean back){
        var p=s.getPlayerList().getPlayer(owner);
        check(p!=null&&p.isAlive()&&s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1
                &&p.serverLevel()==s.overworld()&&s.overworld().getChunkSource().getGenerator() instanceof MapGenerator g
                &&g.start==(amber?FirstStop.AMBERFORD:quarry>0?FirstStop.COPPER:beacon||offshore?FirstStop.CAPE:span!=null?span.preset():called!=null?FirstStop.VINEYARD:delta!=null?(delta.up()?FirstStop.CAPE:FirstStop.SPINDLE):
                    sand?FirstStop.SANDFORD:south?FirstStop.SOUTHBAY:(relay||intel||sheaf!=null)?FirstStop.WHEAT:service||fen?FirstStop.REED:FirstStop.MAIN)
                &&s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)
                &&s.getWorldData().getLevelName().equals(scratch)&&s.overworld().getSeed()==seed
                &&(s.getRunningThread()!=old)==back&&p.onGround()&&!p.isPassenger()&&!p.getAbilities().flying,"wrong march host");
        return p;
    }
    private AtlasSmokeSheafMount sheaf;
    static AtlasSmokeFreeMarchSave atGoldvale(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeSheafMount ride){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SHEAF);
        trip.sheaf=Objects.requireNonNull(ride);
        return trip;
    }
    private UUID mount;
    private AtlasSmokeStalk stalk;
    private AtlasSmokeFleece fleece;
    private AtlasSmokeWestPack westPack;
    private AtlasSmokeBend bend;
    static AtlasSmokeFreeMarchSave bend(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeBend test){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.bend=Objects.requireNonNull(test);
        return trip;
    }
    static AtlasSmokeFreeMarchSave westPack(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeWestPack test){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.westPack=Objects.requireNonNull(test);
        return trip;
    }
    private AtlasSmokeWestVolley westVolley;
    static AtlasSmokeFreeMarchSave westVolley(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeWestVolley test){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.westVolley=Objects.requireNonNull(test);
        return trip;
    }
    private AtlasSmokeBendAid bendAid;
    static AtlasSmokeFreeMarchSave bendAid(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeBendAid test){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.bendAid=Objects.requireNonNull(test);
        return trip;
    }
    private AtlasSmokeWestTrade westTrade;
    static AtlasSmokeFreeMarchSave westTrade(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeWestTrade test){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.westTrade=Objects.requireNonNull(test);
        return trip;
    }
    private AtlasSmokeEastEffort effort;
    static AtlasSmokeFreeMarchSave eastEffort(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeEastEffort test){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.TRACKS);
        trip.effort=Objects.requireNonNull(test);
        return trip;
    }
    private AtlasSmokeWestCamp westCamp;
    static AtlasSmokeFreeMarchSave westCamp(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeWestCamp test){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.westCamp=Objects.requireNonNull(test);
        return trip;
    }
    private AtlasSmokeWestRally westRally;
    static AtlasSmokeFreeMarchSave westRally(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeWestRally test){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.westRally=Objects.requireNonNull(test);
        return trip;
    }
    private AtlasSmokeWestRelay westRelay;
    static AtlasSmokeFreeMarchSave westRelay(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeWestRelay test){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.westRelay=Objects.requireNonNull(test);
        return trip;
    }
    private AtlasSmokeWestDetour detour;
    static AtlasSmokeFreeMarchSave detour(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeWestDetour test){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.detour=Objects.requireNonNull(test);
        return trip;
    }
    private boolean aid,marching;
    private AtlasSmokeSandRelief relief;
    private boolean reliefEnd;
    static AtlasSmokeFreeMarchSave relief(Minecraft mc,Path save,String scratch,long seed,
                                          AtlasSmokeSandRelief scenario,boolean end){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.relief=Objects.requireNonNull(scenario);trip.reliefEnd=end;
        return trip;
    }
    private SandIntel pact;
    static AtlasSmokeFreeMarchSave pact(Minecraft mc,Path save,String scratch,long seed,SandIntel note){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.pact=Objects.requireNonNull(note);return trip;
    }
    private AtlasSmokePatrolSupply fletch;
    static AtlasSmokeFreeMarchSave fletching(Minecraft mc,Path save,String scratch,long seed,AtlasSmokePatrolSupply route){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.DETAIL);
        trip.fletch=Objects.requireNonNull(route);return trip;
    }
    private AtlasSmokePatrolBow patrolBow;
    static AtlasSmokeFreeMarchSave bowDetail(Minecraft mc,Path save,String scratch,long seed,AtlasSmokePatrolBow route){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.DETAIL);
        trip.patrolBow=Objects.requireNonNull(route);return trip;
    }
    private AtlasSmokePatrolScout patrolScout;
    static AtlasSmokeFreeMarchSave scouting(Minecraft mc,Path save,String scratch,long seed,AtlasSmokePatrolScout route){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.DETAIL);
        trip.patrolScout=Objects.requireNonNull(route);return trip;
    }
    private AtlasSmokePatrolExit patrolExit;
    static AtlasSmokeFreeMarchSave exiting(Minecraft mc,Path save,String scratch,long seed,AtlasSmokePatrolExit route){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.DETAIL);
        trip.patrolExit=Objects.requireNonNull(route);return trip;
    }
    private AtlasSmokePatrolAdvance patrolAdvance;
    static AtlasSmokeFreeMarchSave advancing(Minecraft mc,Path save,String scratch,long seed,AtlasSmokePatrolAdvance route){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.DETAIL);
        trip.patrolAdvance=Objects.requireNonNull(route);return trip;
    }
    private AtlasSmokePatrolOrder patrolOrder;
    static AtlasSmokeFreeMarchSave patrol(Minecraft mc,Path save,String scratch,long seed,AtlasSmokePatrolOrder route){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.DETAIL);
        trip.patrolOrder=Objects.requireNonNull(route);return trip;
    }
    static AtlasSmokeFreeMarchSave marching(Minecraft mc,Path save,String scratch,long seed){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.marching=true;return trip;
    }
    static AtlasSmokeFreeMarchSave dressing(Minecraft mc,Path save,String scratch,long seed){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.aid=true;return trip;
    }
    private AtlasSmokeWestGuide guide;
    static AtlasSmokeFreeMarchSave guide(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeWestGuide route){
        var trip=dressing(mc,save,scratch,seed);
        trip.guide=Objects.requireNonNull(route);
        return trip;
    }
    static AtlasSmokeFreeMarchSave trade(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeFleece fleece){
        // The original hunt already owns this world's .atlas-abbey marker.
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SAND);
        trip.fleece=Objects.requireNonNull(fleece);
        return trip;
    }
    static AtlasSmokeFreeMarchSave hunting(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeStalk stalk){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.ABBEY);
        trip.stalk=Objects.requireNonNull(stalk);
        return trip;
    }
    private AtlasSmokeCompanionCache cache;
    private AtlasSmokeTrailLore wayfinder;
    static AtlasSmokeFreeMarchSave wayfinding(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeTrailLore route){
        var a=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);
        a.wayfinder=Objects.requireNonNull(route);return a;
    }
    static AtlasSmokeFreeMarchSave afterShearing(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeCompanionCache cache){
        var a=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);
        a.cache=Objects.requireNonNull(cache);return a;
    }
    private boolean holding,guiding;
    static AtlasSmokeFreeMarchSave guided(Minecraft mc,Path save,String scratch,long seed){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);
        trip.guiding=true;
        return trip;
    }
    static AtlasSmokeFreeMarchSave waiting(Minecraft mc,Path save,String scratch,long seed){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);
        trip.holding=true;
        return trip;
    }
    private AtlasSmokeDeltaPlan delta;
    private AtlasSmokeLakeSpan span;
    static AtlasSmokeFreeMarchSave atSpan(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeLakeSpan span){
        var a=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.LAKE);
        a.span=Objects.requireNonNull(span);
        return a;
    }
    private AtlasSmokeCapeBolts bolts;
    static AtlasSmokeFreeMarchSave atCapePrize(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeCapeBolts bolts){
        var a=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SOUTH);
        a.bolts=Objects.requireNonNull(bolts);
        a.offshore=!bolts.fromRiver();
        return a;
    }
    private AtlasSmokeRiverDuel duel;
    static AtlasSmokeFreeMarchSave atRiverPrize(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeRiverDuel duel){
        var a=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SOUTH);
        a.duel=Objects.requireNonNull(duel);
        return a;
    }
    private UUID called;
    static AtlasSmokeFreeMarchSave atPacketCall(Minecraft mc,Path save,String scratch,long seed,UUID hull){
        var a=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SOUTH);
        a.called=Objects.requireNonNull(hull);
        return a;
    }
    private long deltaElapsed;
    static AtlasSmokeFreeMarchSave atDelta(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeDeltaPlan plan){
        var a=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SOUTH);
        a.delta=plan;
        return a;
    }
    private boolean offshore;
    static AtlasSmokeFreeMarchSave atCapeWings(Minecraft mc,Path save,String scratch,long seed){
        var a=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.SOUTH_WINGS);
        a.offshore=true;
        return a;
    }
    private int capeWear,coverWear;
    static AtlasSmokeFreeMarchSave atGuard(Minecraft mc,Path save,String scratch,long seed,int used){
        var a=atCapeWings(mc,save,scratch,seed);
        check(used>=2&&used<12,"invalid practice bill");
        a.coverWear=used;
        return a;
    }
    static AtlasSmokeFreeMarchSave atCapeRange(Minecraft mc,Path save,String scratch,long seed,int used){
        var a=atCapeWings(mc,save,scratch,seed);
        check(used>0&&used<12,"invalid first leg");
        a.capeWear=used;
        return a;
    }
    private boolean riverLeg(LakeLaunch t){
        if(offshore)return t.offshore()&&t.upstream()&&t.tick()>=CapeConvoy.FORM&&t.tick()<CapeConvoy.BREAK;
        if(delta==null)return !south||!t.upstream();
        return t.delta()&&t.upstream()==delta.up()&&t.capeward()==delta.cape()&&t.tick()==delta.wake();
    }
    // A second, separately marked exit after the lesson. Never reuse or
    // overwrite the marker from the hunter's shelter.
    static AtlasSmokeFreeMarchSave afterWarning(Minecraft mc,Path save,String scratch,long seed,CompoundTag receipt){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.WARNING);
        trip.warning=Objects.requireNonNull(receipt).copy();
        return trip;
    }
    private AtlasSmokeBirchOffice office;
    private boolean belfry;
    static AtlasSmokeFreeMarchSave atBelfry(Minecraft mc,Path save,String scratch,long seed){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);
        trip.belfry=true;
        return trip;
    }
    static AtlasSmokeFreeMarchSave atBirch(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeBirchOffice office){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);
        trip.office=Objects.requireNonNull(office);
        return trip;
    }
    private UUID ledHorse;
    static AtlasSmokeFreeMarchSave afterCoach(Minecraft mc,Path save,String scratch,long seed,UUID horse){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,Stop.LED);
        trip.ledHorse=Objects.requireNonNull(horse);
        return trip;
    }
    static AtlasSmokeFreeMarchSave atStable(Minecraft mc,Path save,String scratch,long seed,UUID horse){
        var trip=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);
        trip.mount=Objects.requireNonNull(horse);
        return trip;
    }
    private record Snapshot(CompoundTag roster,long silver,CompoundTag camp,
                            List<Freight.Bale> hand,List<Freight.Bale> panniers){}
    private Snapshot heldAccount(VoyageBook b,Companion c){
        var tag=c.save(new CompoundTag());
        check(!b.locked()&&b.escorts.live(owner)==null&&b.coins(owner)==4&&!c.locked()&&
                c.pact().equals(new CompanionPact(owner,1))&&tag.getInt("version")==2&&tag.getBoolean("holding")&&
                c.lastFootprint(owner).equals(Companion.meeting()),"wrong waiting traveller, purse or footprint");
        return new Snapshot(tag,b.coins(owner),new CompoundTag(),List.of(),List.of());
    }
    private Snapshot relayAccount(VoyageBook b){
        AtlasSmokeSeedRelay.receipt(b,owner,7);
        var receipts=new CompoundTag();
        b.parcels.wrap(receipts);
        return new Snapshot(receipts,b.coins(owner),new CompoundTag(),List.of(),List.of());
    }
    private Snapshot observed(VoyageBook b,RoadCamp camp){
        var c=b.escorts.live(owner);
        if(tracks){
            check(!b.locked()&&c==null&&b.escorts.revision==0&&b.coins(owner)==6,"unexpected order or purchase");
            return new Snapshot(new CompoundTag(),b.coins(owner),camp.save(new CompoundTag()),List.of(),List.of());
        }
        if(grain){
            var road=b.bridge.journey;
            check(!b.locked()&&c==null&&b.escorts.revision==0&&b.coins(owner)==6&&camp.count()>=2&&
                    road.finished()&&!road.robbed()&&road.trip().stage()==BridgeConsignment.Stage.RETREATED,
                    "unexpected personal account or incomplete shipment");
            // A spectator has no escort roster. Compare the entire independent
            // shipment, including its grain board, before, on disk and after.
            var row=new CompoundTag();
            road.wrap(row);
            check(!row.getCompound("bridgeRoad").isEmpty(),"missing independent shipment");
            return new Snapshot(row.getCompound("bridgeRoad"),b.coins(owner),camp.save(new CompoundTag()),
                    List.of(),List.of());
        }
        check(!b.locked()&&c!=null&&c.stage==Stage.HOME&&c.run==null&&c.failed==0&&
                c.hp[MULE]==0&&camp.count()>=0,"unexpected active order or damaged camp");
        if(mount==null)check(c.last==Result.NONE&&c.delivered==0,"unexpected paid job");
        else check(c.last==Result.DELIVERED&&c.delivered==1&&c.count()==0&&b.coins(owner)==0&&
                mount.equals(b.mounts.owned(owner)),"missing delivery, charge or horse deed");
        var root=new CompoundTag();
        EscortSave.write(root,b.escorts);
        return new Snapshot(root.getCompound(EscortSave.KEY),b.coins(owner),camp.save(new CompoundTag()),
                mount==null?List.of():List.copyOf(b.market().pack(owner)),
                mount==null?List.of():List.copyOf(b.market().pack(mount)));
    }
    private Snapshot hireSnapshot(VoyageBook b,SandFront f,ItemStack blade,long now){
        if(reserve)AtlasSmokeSandReserve.checkpoint(b,f,owner,now);
        else AtlasSmokeSandHire.receipt(b,f,owner,now);
        check(blade.is(Items.IRON_SWORD)&&blade.getCount()==1&&blade.getDamageValue()>0,"missing worn weapon");
        return new Snapshot(f.save(new CompoundTag()),b.coins(owner),blade.save(new CompoundTag()),List.of(),List.of());
    }
    private boolean inspect(MinecraftServer s,boolean back){
        if(audit==null)audit=CompletableFuture.supplyAsync(()->{
            var p=host(s,back);
            var l=p.serverLevel();
            var b=VoyageBook.get(l);
            if(effort!=null){
                check(p.position().distanceToSqr(feet)<.04,"moved during bow check");
                effort.audit(p,back);
                if(!back)before=new Snapshot(new CompoundTag(),b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(sheaf!=null){
                check(p.position().distanceToSqr(feet)<.04,"rider moved from parking");
                sheaf.receipt(b,p);
                if(!back)before=new Snapshot(new CompoundTag(),b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(office!=null){
                check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty(),"moved from forge");
                var receipt=office.receipt(b,l.getDayTime());
                if(back)check(receipt.equals(before.roster()),"changed appointment or iron on rejoin");
                else before=new Snapshot(receipt,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(wayfinder!=null){
                check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty()&&!b.locked()&&
                        b.coins(owner)==6,"wayfarer moved or changed purse");
                var appearance=wayfinder.receipt(SurveyMap.get(p));
                if(back)check(appearance.equals(before.roster()),"different bearings on return");
                else before=new Snapshot(appearance,b.coins(owner),new CompoundTag(),List.of(),List.of());
            }else if(belfry){
                var seal=AtlasSmokeBelfry.receipt(p);
                check(feet.distanceToSqr(p.position())<.04&&p.getInventory().selected==1,"moved from niche");
                if(back)check(seal.equals(before.roster()),"changed priory receipt on login");
                else before=new Snapshot(seal,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(ledHorse!=null){
                check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty(),"moving after coach");
                AtlasSmokeFarrier.receipt(b,owner,ledHorse);
                if(!back)before=new Snapshot(new CompoundTag(),b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(intel){
                check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty()&&!b.locked()&&
                        b.coins(owner)==6,"coach stop or purse changed");
                var tag=AtlasSmokeSandIntel.receipt(SurveyMap.get(p));
                if(back)check(tag.equals(before.roster()),"different report on login");
                else before=new Snapshot(tag,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(cache!=null){
                check(p.position().distanceToSqr(feet)<.04,"moved at the fold");
                var receipt=cache.receipt(p);
                if(back)check(receipt.equals(before.roster()),"changed sheep, shears or wool on login");
                else before=new Snapshot(receipt,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(guiding){
                check(p.position().distanceToSqr(feet)<.04,"left woodland shelter");
                var tag=AtlasSmokeCompanionTrail.receipt(p);
                if(back)check(before.roster().equals(tag),"altered traveller or food on login");
                else before=new Snapshot(tag,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(fleece!=null){
                check(p.position().distanceToSqr(feet)<.04,"left the fletcher");
                var receipt=fleece.inventory(p);
                if(back)check(receipt.equals(before.roster()),"changed wool sale on login");
                else before=new Snapshot(receipt,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(rug){
                check(p.position().distanceToSqr(feet)<.04,"left furnished room on reload");
                AtlasSmokeHomeShop.restore(p);
                if(!back)before=new Snapshot(new CompoundTag(),0,new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(campNight>0){
                check(p.position().distanceToSqr(feet)<.04&&!b.locked()&&b.coins(owner)==6,"changed camp position or purse");
                AtlasSmokeCampNight.restore(p,campNight==2);
                if(!back)before=new Snapshot(new CompoundTag(),6,new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(quarry>0){
                check(p.position().distanceToSqr(feet)<.04&&!b.locked()&&b.coins(owner)==6,"changed quarry position or purse");
                AtlasSmokeQuarry.restore(p,quarry);
                if(!back)before=new Snapshot(new CompoundTag(),6,new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(fen){
                check(p.position().distanceToSqr(feet)<.04&&!b.locked()&&b.coins(owner)==6,"changed hut position or purse");
                if(fenWatch)AtlasSmokeFenWatch.supplies(p);
                else AtlasSmokeFenSkiff.supplies(p);
                if(!back)before=new Snapshot(new CompoundTag(),6,new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(abbey){
                check(p.position().distanceToSqr(feet)<.04,"walked away from the rack");
                var receipt=stalk!=null?stalk.inventory(p,back):range?AtlasSmokeRange.equipped(p):AtlasSmokeAbbey.equipped(p);
                if(back)check(receipt.equals(before.roster()),"abbey receipt changed on login");
                else before=new Snapshot(receipt,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(sand){
                if(bend!=null){
                    check(p.position().distanceToSqr(feet)<.04&&p.getHealth()==20&&p.getInventory().isEmpty()&&
                            !b.locked()&&b.coins(owner)==6,"changed observer or purse");
                    var proof=bend.snapshot(BendJourney.get(l),l.getGameTime(),l.getDayTime());
                    if(back)check(before.roster().equals(proof),"different bend outcome on login");
                    else before=new Snapshot(proof,b.coins(owner),new CompoundTag(),List.of(),List.of());
                    return true;
                }
                if(westPack!=null){
                    check(p.position().distanceToSqr(feet)<.04&&p.getHealth()==20&&p.getInventory().isEmpty(),
                            "changed west mule guide");
                    var proof=westPack.snapshot(b,WestCampaign.get(l),l.getGameTime(),l.getDayTime());
                    if(back)check(before.roster().equals(proof),"changed west pack tally at login");
                    else before=new Snapshot(proof,b.coins(owner),new CompoundTag(),List.of(),List.of());
                    return true;
                }
                if(bendAid!=null){
                    check(p.position().distanceToSqr(feet)<.04&&p.isAlive(),"changed position after withdrawal");
                    var proof=bendAid.snapshot(BendJourney.get(l),p.getPersistentData(),b,p.getMainHandItem(),
                            l.getGameTime(),l.getDayTime());
                    if(back)check(before.roster().equals(proof),"changed outcome after withdrawal");
                    else before=new Snapshot(proof,b.coins(owner),new CompoundTag(),List.of(),List.of());
                    return true;
                }
                if(westTrade!=null||westVolley!=null){
                    check(p.position().distanceToSqr(feet)<.04&&p.getHealth()==20&&p.getInventory().isEmpty(),
                            "changed west trader");
                    var proof=westVolley==null?westTrade.snapshot(b,WestCampaign.get(l),l.getGameTime(),l.getDayTime()):
                            westVolley.snapshot(b,WestCampaign.get(l),l.getGameTime(),l.getDayTime());
                    if(back)check(before.roster().equals(proof),"different receipt on login");
                    else before=new Snapshot(proof,b.coins(owner),new CompoundTag(),List.of(),List.of());
                    return true;
                }
                if(westRelay!=null){
                    check(p.position().distanceToSqr(feet)<.04&&p.getHealth()==20&&p.getInventory().isEmpty(),
                            "changed west messenger");
                    var tag=westRelay.snapshot(b,WestCampaign.get(l),p.getPersistentData(),l.getGameTime(),l.getDayTime());
                    if(back)check(before.roster().equals(tag),"changed report on login");
                    else before=new Snapshot(tag,b.coins(owner),new CompoundTag(),List.of(),List.of());
                    return true;
                }
                if(detour!=null||westRally!=null||westCamp!=null){
                    check(p.position().distanceToSqr(feet)<.04&&p.getHealth()==20&&p.getInventory().isEmpty(),
                            "changed west witness");
                    var tag=westCamp!=null?westCamp.snapshot(b,WestCampaign.get(l),l.getGameTime(),l.getDayTime()):
                            westRally!=null?westRally.snapshot(b,WestCampaign.get(l),l.getGameTime(),l.getDayTime()):
                            detour.snapshot(b,WestCampaign.get(l),l.getGameTime(),l.getDayTime());
                    if(back)check(before.roster().equals(tag),"different west column on login");
                    else before=new Snapshot(tag,b.coins(owner),new CompoundTag(),List.of(),List.of());
                    return true;
                }
                var f=SandFront.get(l);
                if(relief!=null){
                    check(p.position().distanceToSqr(feet)<.04,"left the relief lookout");
                    if(!back&&!reliefEnd&&!relief.approveExit())return false;
                    var tag=relief.inspect(p,b,f,reliefEnd,back);
                    if(!back)before=new Snapshot(tag,b.coins(owner),new CompoundTag(),List.of(),List.of());
                    return true;
                }
                if(pact!=null){
                    check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty()&&p.getHealth()==20&&
                            !b.locked()&&b.coins(owner)==6,"changed mediator");
                    AtlasSmokeSandPact.validate(f,SurveyMap.get(p),owner,l.getGameTime(),pact);
                    var tag=f.save(new CompoundTag());
                    if(back)check(before.roster().equals(tag),"changed ceasefire on login");
                    else before=new Snapshot(tag,b.coins(owner),new CompoundTag(),List.of(),List.of());
                    return true;
                }
                if(marching){
                    check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty()&&
                            p.distanceToSqr(SandField.watch())<1,"left the field lookout");
                    AtlasSmokeSandMarch.checkpoint(b,f,owner,l.getGameTime());
                    var tag=f.save(new CompoundTag());
                    if(back)check(before.roster().equals(tag),"changed marching ranks on login");
                    else before=new Snapshot(tag,b.coins(owner),new CompoundTag(),List.of(),List.of());
                    return true;
                }
                if(aid){
                    check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty(),"left the first aid lookout");
                    AtlasSmokeSandAid.account(b,f,owner,l.getGameTime());
                    var tag=f.save(new CompoundTag());
                    if(back)check(before.roster().equals(tag),"changed treatment on login");
                    else before=new Snapshot(tag,b.coins(owner),new CompoundTag(),List.of(),List.of());
                    return true;
                }
                if(hire){
                    var bag=p.getInventory();
                    check(p.position().distanceToSqr(feet)<.04&&p.isAlive()&&bag.selected==1&&
                            p.getMainHandItem().isEmpty()&&bag.countItem(Items.IRON_SWORD)==1,"wrong volunteer or sword");
                    var snapshot=hireSnapshot(b,f,bag.getItem(0),l.getGameTime());
                    if(back)check(snapshot.equals(before),"changed volunteer settlement on login");
                    else before=snapshot;
                    return true;
                }
                check(p.position().distanceToSqr(feet)<.04&&p.getHealth()==20&&p.getInventory().isEmpty()&&
                        !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&!f.locked()&&!f.scene.active()&&
                        f.phase()==cn.crownatlas.conflict.Conflict.Phase.TRUCE&&f.allegiance(owner)==0&&f.owner()!=0,
                        "unexpected truce, witness or purse");
                var data=f.save(new CompoundTag());
                if(back)check(data.equals(before.roster()),"changed Sandford battle on login");
                else before=new Snapshot(data,b.coins(owner),new CompoundTag(),List.of(),List.of());
            }else if(holding){
                check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty()&&
                        p.distanceToSqr(Companion.meeting())>100,"not away from the waiting companion");
                var now=heldAccount(b,Companion.get(l));
                if(back)check(before.equals(now),"changed companion on login");
                else before=now;
                return true;
            }
            if(relay){
                var stop=CoachMotion.station(134,123);
                check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty()&&
                        p.position().distanceToSqr(stop.x(),stop.y(),stop.z())<36&&
                        l.getEntitiesOfClass(CoachEntity.class,p.getBoundingBox().inflate(42)).isEmpty(),
                        "wrong interchange, passenger or abandoned coach");
                var snapshot=relayAccount(b);
                if(back)check(snapshot.equals(before),"receipt or wallet changed on login");
                else before=snapshot;
                return true;
            }
            if(span!=null){
                var data=span.anchored(p,feet);
                if(back)check(data.getUUID("ship").equals(before.roster().getUUID("ship"))&&
                        data.getInt("tick")==before.roster().getInt("tick"),"changed crossing on login");
                else before=new Snapshot(data,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(duel!=null||bolts!=null){
                var data=bolts==null?duel.receipt(p,feet):bolts.receipt(p,feet);
                if(back)check(data.equals(before.roster()),"changed mooring on return");
                else before=new Snapshot(data,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(called!=null){
                check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty(),"moved while waiting on shore");
                var trip=LakeLaunch.savedSouth(l);
                AtlasSmokePacketCall.receipt(trip,b,owner,called,feet,l.getGameTime(),l.getDayTime());
                var data=trip.save(new CompoundTag());
                if(back)check(data.equals(before.roster()),"called packet changed on login");
                else before=new Snapshot(data,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(lake){
                var trip=south?LakeLaunch.south(l):LakeLaunch.get(l);
                check(!trip.locked()&&trip.river()==south&&riverLeg(trip)&&trip.convoy()==wings&&
                        trip.state()==LakeLaunch.State.STOPPED&&trip.owns(owner)&&
                        l.getEntity(trip.ship()) instanceof Windship ship&&ship.lake()&&!ship.lakeUnderWay()&&
                        ship.aboard(p)&&p.position().distanceToSqr(feet)<.04&&!b.locked()&&b.contract(owner)==null,
                        "lost anchored launch or passenger");
                if(delta!=null){
                    check(b.coins(owner)==6&&b.elapsed>0&&l.getDayTime()==l.getGameTime()+b.elapsed&&
                            (!back||b.elapsed==deltaElapsed)&&trip.rejoin(owner,feet.x,feet.y,feet.z)!=null,
                            "lost delta clock or berth");
                    deltaElapsed=b.elapsed;
                }
                if(back)check(trip.ship().equals(before.roster().getUUID("ship"))&&
                        trip.tick()==before.roster().getInt("tick")&&b.coins(owner)==before.silver(),"launch changed during login");
                else before=new Snapshot(trip.save(new CompoundTag()),b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(island||beacon){
                check(p.position().distanceToSqr(feet)<.04&&p.getInventory().isEmpty()&&!b.locked()&&
                        b.escorts.live(owner)==null&&lookoutSheets(b)&&
                        (!back||b.coins(owner)==before.silver()),"lost lookout charts, cash or position");
                if(!back)before=new Snapshot(new CompoundTag(),b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            if(service){
                check(p.position().distanceToSqr(feet)<.04&&(fletch!=null?fletch.inventory(p):
                        patrolScout==null?p.getInventory().isEmpty():AtlasSmokePatrolScout.kit(p))&&
                        !b.locked()&&b.coins(owner)==(pay?12:post?9:6)&&
                        b.escorts.live(owner)==null,"unexpected soldier, escort or purse");
                // Survivors can still be leaving the arch when the player exits.
                // Only the front ledger persists. Do not treat the guards as a party.
                var data=ReedFront.get(l).save(new CompoundTag());
                if(patrolOrder!=null)patrolOrder.checkpoint(ReedFront.get(l),ReedPatrol.get(l));
                if(patrolAdvance!=null)patrolAdvance.checkpoint(ReedFront.get(l),ReedPatrol.get(l));
                if(patrolExit!=null)patrolExit.checkpoint(ReedFront.get(l),ReedPatrol.get(l));
                if(patrolScout!=null)patrolScout.checkpoint(ReedFront.get(l),ReedPatrol.get(l));
                if(patrolBow!=null)patrolBow.checkpoint(ReedFront.get(l),ReedPatrol.get(l));
                if(fletch!=null)fletch.checkpoint(ReedFront.get(l),ReedPatrol.get(l));
                if(pay)check(b.payments.paid(owner,ReedFront.get(l).batch()),"lost the earned gate receipt");
                if(post)AtlasSmokeFrontPost.receipt(b,ReedFront.get(l),owner);
                if(back&&bows)checkBows(ReedFront.read(data));
                else if(back&&muster)checkMuster(ReedFront.read(data));
                else if(back)check(data.equals(before.roster()),"soldier or battle changed on login");
                else before=new Snapshot(data,b.coins(owner),new CompoundTag(),List.of(),List.of());
                return true;
            }
            var held=l.getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(42),
                    a->a instanceof RoadMule||a instanceof RoadFighter f&&!f.raider());
            var free=b.march.free;
            check(p.position().distanceToSqr(feet)<.04,"unexpected displacement");
            if(outside&&!back){
                var c=b.escorts.live(owner);
                check(c!=null&&c.count()==1&&free.travelling(owner)&&free.gathered(p)==1&&held.size()==1&&
                        held.get(0) instanceof RoadFighter g&&owner.equals(g.owner())&&g.freelance()&&
                        g.getHealth()==c.hp[0]&&c.hp[0]>0&&c.hp[0]<FULL,"missing injured follower on logout");
            }else check(held.isEmpty()&&!free.travelling(owner)&&free.present()==0,"unexpected returning guard or mule");
            var snapshot=observed(b,RoadCamp.get(l));
            if(back)check(snapshot.equals(before),"roster, money or camp changed on login");
            else before=snapshot;
            return true;
        },s);
        if(!audit.isDone())return false;
        boolean approved=audit.join();audit=null;return approved;
    }
    private boolean lookoutSheets(VoyageBook book){
        var c=book.charts(owner);
        return amber?AtlasSmokeEastSkiff.sheets(c):beacon?AtlasSmokeCapeBeacon.sheets(c):AtlasSmokeSkiffIsland.sheets(c);
    }
    private void read(Minecraft mc)throws IOException{
        identify(mc,true);
        Files.walkFileTree(save,new SimpleFileVisitor<>(){
            @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes a)throws IOException{
                check(dir.equals(dir.toRealPath()),"redirected march directory");
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes a)throws IOException{
                check(a.isRegularFile()&&file.equals(file.toRealPath()),"redirected march file");
                return FileVisitResult.CONTINUE;
            }
        });
        check(Files.isRegularFile(save.resolve("session.lock"),LinkOption.NOFOLLOW_LINKS)
                &&!DirectoryLock.isLocked(save),"trip still saving");
        var world=NbtIo.readCompressed(save.resolve("level.dat").toFile()).getCompound("Data");
        var player=world.getCompound("Player");
        var at=player.getList("Pos",Tag.TAG_DOUBLE);
        check(scratch.equals(world.getString("LevelName"))&&world.getCompound("WorldGenSettings").getLong("seed")==seed
                &&owner.equals(player.getUUID("UUID"))&&at.size()==3&&player.getFloat("Health")>0
                &&feet.distanceToSqr(at.getDouble(0),at.getDouble(1),at.getDouble(2))<.04,"wrong saved host");
        feet=new Vec3(at.getDouble(0),at.getDouble(1),at.getDouble(2));
        if(wayfinder!=null){
            var file=save.resolve("data/crownatlas_chart_"+owner+".dat");
            var data=NbtIo.readCompressed(file.toFile()).getCompound("data");
            var chart=SurveyMap.read(data,owner,"minecraft:overworld");
            check(wayfinder.receipt(chart).equals(before.roster())&&player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),
                    "different bearings on disk");
            log("LORE_DISK world="+scratch+" pin="+chart.pin().asLong()+" gates=2");
            return;
        }
        if(intel){
            var file=save.resolve("data/crownatlas_chart_"+owner+".dat");
            var data=NbtIo.readCompressed(file.toFile()).getCompound("data");
            var chart=SurveyMap.read(data,owner,"minecraft:overworld");
            check(AtlasSmokeSandIntel.receipt(chart).equals(before.roster())&&
                    player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"different report on disk");
            log("INTEL_DISK world="+scratch+" heard="+chart.intel().heard()+" pin="+chart.pin().asLong());
        }else if(rug){
            AtlasSmokeHomeShop.disk(save,owner,world,player);
            log(label+"DISK world="+scratch+" owner="+owner+" cash=0 red=0 deed=true stock=sold feet="+feet);
            return;
        }
        if(belfry){
            var file=save.resolve("data/"+BelfrySeal.KEY+".dat");
            var record=NbtIo.readCompressed(file.toFile()).getCompound("data");
            check(record.equals(before.roster()),"niche record changed on disk");
            AtlasSmokeBelfry.disk(record,player,owner);
            log("BELFRY_DISK world="+scratch+" owner="+owner+" echo="+record.getInt("echo")+" axe=1");
            return;
        }
        if(campNight>0){
            var file=save.resolve("data/crownatlas_voyages_v1.dat");
            long offset=AtlasSmokeCampNight.disk(file,owner,world,player,campNight==2);
            log(label+"DISK world="+scratch+" owner="+owner+" elapsed="+offset+" respawn=false feet="+feet);
            return;
        }
        if(quarry>0){
            AtlasSmokeQuarry.disk(player,quarry);
            log(label+"DISK world="+scratch+" owner="+owner+" stage="+quarry+" helmet="+(quarry==3?1:0)+" feet="+feet);
            return;
        }
        if(fen){
            if(fenWatch){
                AtlasSmokeFenWatch.disk(player);
                log("WATCH_DISK world="+scratch+" owner="+owner+" spyglass=1 feet="+feet);
                return;
            }
            AtlasSmokeFenSkiff.disk(player);
            log("FEN_DISK world="+scratch+" owner="+owner+" rods=1 cod=1 feet="+feet);
            return;
        }
        if(sand){
            if(bend!=null){
                var rawBend=NbtIo.readCompressed(save.resolve("data/"+BendJourney.KEY+".dat").toFile()).getCompound("data");
                var proof=bend.snapshot(BendJourney.read(rawBend),world.getLong("Time"),world.getLong("DayTime"));
                check(player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty()&&player.getFloat("Health")==20&&
                        proof.equals(before.roster()),"different casualties or inventory on disk");
                log("BEND_DISK world="+scratch+" batch="+rawBend.getUUID("batch")+" result="+rawBend.getString("result"));
                return;
            }
            if(westPack!=null){
                var west=NbtIo.readCompressed(save.resolve("data/"+WestCampaign.KEY+".dat").toFile()).getCompound("data");
                var account=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                var proof=westPack.snapshot(VoyageBook.read(account),WestCampaign.read(west),world.getLong("Time"),world.getLong("DayTime"));
                check(player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty()&&player.getFloat("Health")==20&&
                        proof.equals(before.roster()),"changed west pack tally, inventory or health on disk");
                log("WEST_PACK_DISK world="+scratch+" west="+west.getUUID("batch")+" silver="+before.silver());
                return;
            }
            if(bendAid!=null){
                var data=NbtIo.readCompressed(save.resolve("data/"+BendJourney.KEY+".dat").toFile()).getCompound("data");
                var account=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                var proof=bendAid.disk(BendJourney.read(data),player,VoyageBook.read(account),world);
                check(proof.equals(before.roster()),"different caravan, gear or choice on disk");
                log("BEND_AID_DISK world="+scratch+" batch="+data.getUUID("batch")+" result="+data.getString("result")+
                        " choice=OUT wear=1 silver=6");
                return;
            }
            if(westTrade!=null||westVolley!=null){
                var west=NbtIo.readCompressed(save.resolve("data/"+WestCampaign.KEY+".dat").toFile()).getCompound("data");
                var account=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                var book=VoyageBook.read(account);var column=WestCampaign.read(west);
                long now=world.getLong("Time"),sun=world.getLong("DayTime");
                var proof=westVolley==null?westTrade.snapshot(book,column,now,sun):
                        westVolley.snapshot(book,column,now,sun);
                check(player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty()&&player.getFloat("Health")==20&&
                        proof.equals(before.roster()),"different receipt, arrows or health on disk");
                log((westVolley==null?"WEST_TRADE_DISK":"WEST_VOLLEY_DISK")+" world="+scratch+
                        " batch="+west.getUUID("batch")+" arrows=0 silver=9");
                return;
            }
            if(westRelay!=null){
                var west=NbtIo.readCompressed(save.resolve("data/"+WestCampaign.KEY+".dat").toFile()).getCompound("data");
                var account=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                var tag=westRelay.snapshot(VoyageBook.read(account),WestCampaign.read(west),player.getCompound("ForgeData"),
                        world.getLong("Time"),world.getLong("DayTime"));
                check(player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty()&&player.getFloat("Health")==20&&
                        tag.equals(before.roster()),"changed west report or messenger on disk");
                log("WEST_RELAY_DISK world="+scratch+" batch="+west.getUUID("batch")+" seen="+tag.getLong("seen")+
                        " west="+tag.getInt("west")+" filed=true silver=6");
                return;
            }
            if(detour!=null||westRally!=null||westCamp!=null){
                var file=save.resolve("data/"+WestCampaign.KEY+".dat");
                var west=NbtIo.readCompressed(file.toFile()).getCompound("data");
                var account=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                var order=westCamp!=null?westCamp.snapshot(VoyageBook.read(account),WestCampaign.read(west),world.getLong("Time"),world.getLong("DayTime")):
                        westRally!=null?westRally.snapshot(VoyageBook.read(account),WestCampaign.read(west),world.getLong("Time"),world.getLong("DayTime")):
                        detour.snapshot(VoyageBook.read(account),WestCampaign.read(west),world.getLong("Time"),world.getLong("DayTime"));
                check(player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty()&&player.getFloat("Health")==20&&
                        (westRally==null?order:WestCampaign.read(west).save(new CompoundTag())).equals(west)&&order.equals(before.roster()),"changed march or passenger on disk");
                if(westCamp!=null)log("WEST_CAMP_DISK world="+scratch+" prior="+west.getCompound("camp").getUUID("batch")+" batch="+west.getUUID("batch")+" at="+world.getLong("Time")+" v=5 silver=6");
                else if(westRally!=null)log("RALLY_DISK world="+scratch+" batch="+west.getUUID("batch")+" at="+world.getLong("Time")+" roster=24 silver=6");
                else log("DETOUR_DISK world="+scratch+" batch="+west.getUUID("batch")+" at="+world.getLong("Time")+" met=true silver=6");
                return;
            }
            if(abbey){
                var row=NbtIo.readCompressed(save.resolve("data/"+AbbeyClaim.KEY+".dat").toFile()).getCompound("data");
                check(row.equals(before.roster()),"abbey receipt changed on disk");
                if(stalk!=null){
                    stalk.disk(player,row);
                    return;
                }
                if(range){
                    int arrows=AtlasSmokeRange.disk(player,owner,row);
                    log("RANGE_DISK world="+scratch+" owner="+owner+" hits=3 arrows="+arrows);
                    return;
                }
                AtlasSmokeAbbey.disk(player,owner,row);
                log("ABBEY_DISK world="+scratch+" owner="+owner+" bow=1 arrows=12 left=64");
                return;
            }
            var data=NbtIo.readCompressed(save.resolve("data/crownatlas_sand_front.dat").toFile()).getCompound("data");
            var f=SandFront.read(data);
            if(relief!=null){
                var account=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                relief.disk(world,player,VoyageBook.read(account),f,before.roster(),reliefEnd);
                return;
            }
            if(pact!=null){
                var file=save.resolve("data/crownatlas_chart_"+owner+".dat");
                var chart=SurveyMap.read(NbtIo.readCompressed(file.toFile()).getCompound("data"),owner,"minecraft:overworld");
                check(data.equals(before.roster())&&player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),
                        "changed agreement on disk");
                AtlasSmokeSandPact.validate(f,chart,owner,world.getLong("Time"),pact);
                log("PACT_DISK world="+scratch+" batch="+f.batch()+" heard="+pact.heard()+" note=PACT");
                return;
            }
            if(marching){
                var account=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                check(data.equals(before.roster())&&player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),
                        "changed marching rows on disk");
                AtlasSmokeSandMarch.checkpoint(VoyageBook.read(account),f,owner,world.getLong("Time"));
                log("MARCH_DISK world="+scratch+" batch="+f.batch()+" feet=24 silver=6");
                return;
            }
            if(aid){
                var account=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                check(data.equals(before.roster())&&player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),
                        "changed first aid record or gear on disk");
                AtlasSmokeSandAid.account(VoyageBook.read(account),f,owner,world.getLong("Time"));
                if(guide!=null){
                    var west=NbtIo.readCompressed(save.resolve("data/"+WestCampaign.KEY+".dat").toFile()).getCompound("data");
                    guide.disk(west,data,world.getLong("Time"));
                    return;
                }
                log("AID_DISK world="+scratch+" batch="+f.batch()+" slot="+f.dressing().patient()+" silver="+before.silver());
                return;
            }
            if(fleece!=null){
                var coin=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                fleece.disk(player,coin,f,world.getLong("Time"),before.roster());
                return;
            }
            if(hire){
                var coin=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                var inv=player.getList("Inventory",Tag.TAG_COMPOUND);
                check(inv.size()==1&&inv.getCompound(0).getByte("Slot")==0&&player.getInt("SelectedItemSlot")==1,
                        "changed volunteer equipment on disk");
                var blade=ItemStack.of(inv.getCompound(0));
                check(data.equals(before.roster())&&hireSnapshot(VoyageBook.read(coin),f,blade,world.getLong("Time")).equals(before),
                        "changed volunteer settlement on disk");
                log(label+"DISK world="+scratch+" batch="+f.batch()+" silver="+before.silver()+" wear="+blade.getDamageValue());
                return;
            }
            check(data.equals(before.roster())&&!f.locked()&&f.phase()==cn.crownatlas.conflict.Conflict.Phase.TRUCE&&
                    f.owner()!=0&&f.allegiance(owner)==0,"changed Sandford battle on disk");
            log("SAND_DISK world="+scratch+" batch="+f.batch()+" owner="+f.owner()+
                    " wheat="+f.alive(1)+" copper="+f.alive(2));
            return;
        }
        if(tracks){
            // An untouched purse need not create a voyage file. Check the host's own receipt on disk.
            if(effort!=null){
                var data=NbtIo.readCompressed(save.resolve("data/crownatlas_green_picket.dat").toFile());
                check(player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"unexpected weapons");
                effort.onDisk(RoadCamp.read(data.getCompound("data")),world.getLong("Time"));
                return;
            }
            AtlasSmokeTracks.disk(player,owner);
            if(warning!=null){
                var filed=NbtIo.readCompressed(save.resolve("data/"+BridgeWarning.KEY+".dat").toFile()).getCompound("data");
                check(!warning.isEmpty()&&filed.equals(warning),"stored dispatch differs from signed receipt");
            }
            log(label+"DISK world="+scratch+" owner="+owner+" version=1 inventory=0 arrows=0 feet="+feet);
            return;
        }
        if(span!=null){
            span.disk(save,world,feet,before.roster());
            return;
        }
        if(lake){
            var data=NbtIo.readCompressed(save.resolve("data/"+(south?LakeLaunch.SOUTH_KEY:LakeLaunch.KEY)+".dat").toFile()).getCompound("data");
            var trip=south?LakeLaunch.readSouth(data):LakeLaunch.read(data);
            if(duel!=null||bolts!=null){
                check(data.equals(before.roster()),"changed mooring on disk");
                var account=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                if(bolts!=null)bolts.disk(player,data,account,feet,world.getLong("Time"),world.getLong("DayTime"));
                else duel.disk(player,data,account,feet,world.getLong("Time"),world.getLong("DayTime"));
                return;
            }
            if(called!=null){
                var raw=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                var b=VoyageBook.read(raw);
                AtlasSmokePacketCall.receipt(trip,b,owner,called,feet,world.getLong("Time"),world.getLong("DayTime"));
                check(data.equals(before.roster())&&player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"changed landing on disk");
                log("PACKET_CALL_DISK world="+scratch+" ship="+called+" tick="+trip.tick()+" elapsed="+b.elapsed+" silver="+b.coins(owner));
                return;
            }
            check(!trip.locked()&&trip.river()==south&&riverLeg(trip)&&trip.convoy()==wings&&
                    trip.state()==LakeLaunch.State.STOPPED&&trip.owns(owner)&&
                    data.getString("state").equals("STOPPED")&&trip.rejoin(owner,feet.x,feet.y,feet.z)!=null&&
                    trip.ship().equals(before.roster().getUUID("ship"))&&trip.tick()==before.roster().getInt("tick"),
                    "missing saved deck or wrong voyage");
            if(delta!=null){
                var raw=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                var b=VoyageBook.read(raw);
                check(data.getInt("v")==6&&data.equals(before.roster())&&owner.equals(data.getCompound("deck").getUUID("who"))&&
                        !b.locked()&&b.coins(owner)==6&&b.elapsed==deltaElapsed&&
                        world.getLong("DayTime")==world.getLong("Time")+deltaElapsed,"delta save changed");
                log("DELTA_DISK world="+scratch+" ship="+trip.ship()+" owner="+owner+" tick="+trip.tick()+
                        " elapsed="+deltaElapsed+" v=6 state=STOPPED");
                return;
            }
            if(offshore){
                if(capeWear!=0)AtlasSmokeCapeShoot.disk(player,owner,capeWear);
                if(coverWear>0)AtlasSmokeCapeGuard.disk(player,owner,coverWear,trip);
                int version=coverWear>0?8:7;
                check(data.getInt("v")==version&&data.getInt("wings")==3&&data.equals(before.roster())&&
                        owner.equals(data.getCompound("deck").getUUID("who"))&&world.getLong("DayTime")==world.getLong("Time"),
                        "changed cape drill in flight");
                log("SQUAD_FILE ship="+trip.ship()+" tick="+trip.tick()+" v="+version+" deck=true");
            }else if(south&&wings){
                check(data.getInt("v")==4&&data.getCompound("deck").equals(before.roster().getCompound("deck"))&&
                        owner.equals(data.getCompound("deck").getUUID("who")),"river convoy changed deck slot");
                log("FLOTILLA_FILE ship="+trip.ship()+" tick="+trip.tick()+" v=4 deck=true");
            }
            log(label+"DISK world="+scratch+" ship="+trip.ship()+" tick="+trip.tick()+" state=STOPPED feet="+feet);
            return;
        }
        if(service){
            var data=NbtIo.readCompressed(save.resolve("data/crownatlas_reed_front.dat").toFile()).getCompound("data");
            var f=ReedFront.read(data);
            var record=f.service(owner,1);
            if(detail){
                check(data.equals(before.roster())&&record.rank()==ReedService.Rank.CAPTAIN&&record.merit()==2,
                        "changed commission on disk");
                var raw=NbtIo.readCompressed(save.resolve("data/crownatlas_reed_patrol.dat").toFile()).getCompound("data");
                var r=ReedPatrol.read(raw);
                if(fletch!=null){fletch.disk(f,r,player);return;}
                if(patrolBow!=null){
                    patrolBow.checkpoint(f,r);
                    check(player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"patrol recovered arrows");
                    log("PBOW_DISK world="+scratch+" batch="+f.batch()+" run="+r.run()+" left="+r.arrows()+" rescue=ESCORT");
                    return;
                }
                if(patrolScout!=null){
                    patrolScout.checkpoint(f,r);
                    AtlasSmokePatrolScout.kit(player);
                    log("SCOUT_DISK world="+scratch+" batch="+f.batch()+" run="+r.run()+" waiting=2 raider=20 bread=2 arrows=4");
                    return;
                }
                if(patrolExit!=null){
                    patrolExit.checkpoint(f,r);
                    check(player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"new kit from a rescue");
                    log("EXIT_DISK world="+scratch+" batch="+f.batch()+" run="+r.run()+" west=true rescue=ESCORT raider=20");
                    return;
                }
                if(patrolAdvance!=null){
                    patrolAdvance.checkpoint(f,r);
                    check(player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"unexpected infantry kit");
                    log("ADVANCE_DISK world="+scratch+" batch="+f.batch()+" run="+r.run()+" marching=2 raider=20");
                    return;
                }
                if(patrolOrder!=null){
                    patrolOrder.checkpoint(f,r);
                    check(player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"unexpected patrol equipment");
                    log("ORDER_DISK world="+scratch+" batch="+f.batch()+" run="+r.run()+" sentries=2 raider=20");
                    return;
                }
                check(r.inService(f)&&owner.equals(r.owner())&&r.hp(3)==0&&r.hp(0)+r.hp(1)>0,
                        "missing file, revived sentry or empty patrol");
                log("DETAIL_DISK world="+scratch+" batch="+f.batch()+" run="+r.run()+" hp="+r.hp(0)+","+r.hp(1)+" raider=0");
                if(r.helping())log("RESCUE_DISK world="+scratch+" run="+r.run()+" state=ESCORT feet="+r.feet(2));
                return;
            }
            if(post){
                check(data.equals(before.roster()),"changed gate after the courier returned");
                var coin=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                AtlasSmokeFrontPost.receipt(VoyageBook.read(coin),f,owner);
                log("POST_DISK world="+scratch+" batch="+f.batch()+" silver=9 delivered=true order=OPEN");
                return;
            }
            if(field){
                check(data.equals(before.roster())&&!f.locked()&&f.phase()==cn.crownatlas.conflict.Conflict.Phase.TRUCE&&
                        f.field()&&!f.bows()&&f.allegiance(owner)==0&&record.rank()==ReedService.Rank.CIVILIAN&&
                        record.merit()==0&&record.banner()==0&&!record.pending()&&!record.won(),
                        "changed civilian, reinforcements or result on disk");
                log("FIELD_DISK world="+scratch+" batch="+f.batch()+" owner="+f.owner()+
                        " red="+f.red()+" bay="+f.bay()+" rank=CIVILIAN");
                return;
            }
            if(captain){
                check(data.equals(before.roster())&&!f.locked()&&f.phase()==cn.crownatlas.conflict.Conflict.Phase.STANDOFF&&
                        f.allegiance(owner)==-1&&f.orderSide()==1&&f.bows()&&f.red()==3&&f.bay()==3&&
                        f.arrows(1)==8&&f.arrows(2)==8&&record.rank()==ReedService.Rank.CAPTAIN&&
                        record.merit()==2&&!record.pending()&&!record.won(),"changed order or roster on disk");
                log("CAPTAIN_DISK world="+scratch+" batch="+f.batch()+" order=1 ranks=6 arrows=8,8 merit=2");
                return;
            }
            if(appeal){
                check(data.equals(before.roster())&&!f.locked()&&f.allegiance(owner)==0&&
                        f.phase()==cn.crownatlas.conflict.Conflict.Phase.TRUCE&&record.banner()==1&&
                        record.rank()==ReedService.Rank.REGULAR&&!record.pending()&&record.merit()==1&&
                        record.muster().stage()==ReedMuster.Stage.EXCUSED&&record.muster().reports()==0,
                        "appearance of an award or a suspended record on disk");
                log("APPEAL_DISK world="+scratch+" batch="+f.batch()+" rank=REGULAR held=false reports=0 merit=1");
                return;
            }
            if(muster){
                checkMuster(f);
                log("MUSTER_DISK world="+scratch+" batch="+f.batch()+" rank=RECRUIT reports=1 merit=0");
                return;
            }
            if(bows){
                checkBows(f);
                before=new Snapshot(data,before.silver(),new CompoundTag(),List.of(),List.of());
                log("BOW_DISK world="+scratch+" batch="+f.batch()+" spent="+f.spent(2)+","+f.spent(4)+
                        " rank=REGULAR merit=1");
                return;
            }
            check(data.equals(before.roster())&&!f.locked()&&f.owner()==1&&f.allegiance(owner)==0&&
                    record.rank()==ReedService.Rank.REGULAR&&record.merit()==1&&record.won()&&!record.pending(),
                    "missing promotion or duplicate merit in saved front");
            if(pay){
                var coin=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
                var disk=VoyageBook.read(coin);
                check(!disk.locked()&&disk.coins(owner)==12&&disk.payments.paid(owner,f.batch())&&
                        disk.payments.quote(disk,f,owner,1)==null,"missing silver or repeated award on disk");
                log("FRONT_PAY_DISK world="+scratch+" batch="+f.batch()+" silver=12 paid=true");
            }
            log("SERVICE_DISK world="+scratch+" batch="+f.batch()+" rank=REGULAR merit=1");
            return;
        }
        var raw=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
        if(sheaf!=null){
            sheaf.disk(VoyageBook.read(raw),player);
            return;
        }
        if(office!=null){
            check(office.receipt(VoyageBook.read(raw),world.getLong("DayTime")).equals(before.roster())&&
                    player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"forge differs on disk");
            if(office.relief())log("BIRCH_AID_DISK world="+scratch+" silver="+before.silver()+
                    " stock=2 distributed=2 cart=0 tomorrow=2");
            else log("OFFICE_DISK world="+scratch+" silver="+before.silver()+" stock=1 serving=true ready=true");
            return;
        }
        if(ledHorse!=null){
            AtlasSmokeFarrier.receipt(VoyageBook.read(raw),owner,ledHorse);
            check(!player.contains("RootVehicle")&&player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"coach saved as mount");
            log("LEAD_DISK world="+scratch+" horse="+ledHorse+" silver=4 feed=1");
            return;
        }
        if(cache!=null){
            var stored=NbtIo.readCompressed(save.resolve("data/"+Companion.KEY+".dat").toFile()).getCompound("data");
            cache.disk(player,Companion.load(stored),VoyageBook.read(raw));
            log("CACHE_DISK world="+scratch+" owner="+owner+" v=1 revision=1 silver=4");
            return;
        }
        if(guiding){
            var stored=NbtIo.readCompressed(save.resolve("data/"+Companion.KEY+".dat").toFile()).getCompound("data");
            AtlasSmokeCompanionTrail.disk(player,stored,before.roster(),VoyageBook.read(raw));
            log("TRAIL_DISK world="+scratch+" owner="+owner+" v=1 revision=1 silver=4");
            return;
        }
        if(holding){
            var stored=NbtIo.readCompressed(save.resolve("data/"+Companion.KEY+".dat").toFile()).getCompound("data");
            check(stored.equals(before.roster())&&heldAccount(VoyageBook.read(raw),Companion.load(stored)).equals(before)&&
                    player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"companion agreement changed on disk");
            log("HOLD_DISK world="+scratch+" owner="+owner+" v=2 revision=1 waiting=true silver=4");
            return;
        }
        if(island||beacon){
            var disk=VoyageBook.read(raw);
            check(!disk.locked()&&disk.coins(owner)==before.silver()&&lookoutSheets(disk),
                    "missing lookout road sheets in saved ledger");
            log(label+"DISK world="+scratch+" sheets="+(beacon?1:2)+" silver="+before.silver());
            return;
        }
        if(relay){
            check(relayAccount(VoyageBook.read(raw)).equals(before),"missing saved seed receipt or second fare");
            log("RELAY_DISK world="+scratch+" silver=7 grams=0 settled=true feet="+feet);
            return;
        }
        var file=save.resolve("data/crownatlas_green_picket.dat");
        var camp=Files.notExists(file)?new RoadCamp():RoadCamp.read(
                NbtIo.readCompressed(file.toFile()).getCompound("data"));
        var disk=observed(VoyageBook.read(raw),camp);
        check(disk.equals(before),"disk roster, camp or saddle cargo disagrees with server");
        if(!disk.panniers().isEmpty())log("BAGS_DISK hand="+disk.hand().size()+" horse="+disk.panniers().size()+
                " serial="+disk.panniers().get(0).serial());
        log((mount==null?label:"SADDLE_")+"DISK world="+scratch+" silver="+before.silver()+" sentries="+camp.count()+" feet="+feet);
    }
    // The battle clock keeps running through the last logout ticks and first login ticks.
    // Compare each boundary independently, including the actual tag read from disk.
    private void checkBows(ReedFront f){
        var prior=ReedFront.read(before.roster());
        check(!prior.locked()&&!f.locked()&&f.bows()&&prior.bows()&&prior.batch().equals(f.batch())&&
                f.phase()==cn.crownatlas.conflict.Conflict.Phase.WAR&&f.allegiance(owner)==-1&&
                f.service(owner,1).rank()==ReedService.Rank.REGULAR&&f.service(owner,1).merit()==1&&
                !f.service(owner,1).pending(),"wrong returning archer roster");
        for(int slot=0;slot<6;slot++)
            check(f.hp(slot)<=prior.hp(slot)&&f.spent(slot)>=prior.spent(slot)&&
                    (!ReedFront.bowSlot(slot)||f.spent(slot)>0),"wound or volley reset "+slot);
    }
    private void checkMuster(ReedFront current){
        var prior=ReedFront.read(before.roster());
        for(var f:List.of(prior,current)){
            var s=f.service(owner,1);
            var m=f.muster(owner);
            check(!f.locked()&&prior.batch()!=null&&prior.batch().equals(f.batch())&&
                    f.phase()==cn.crownatlas.conflict.Conflict.Phase.STANDOFF&&f.allegiance(owner)==0&&
                    s.rank()==ReedService.Rank.RECRUIT&&s.banner()==1&&s.merit()==0&&!s.pending()&&!s.won()&&
                    m.stage()==ReedMuster.Stage.REPORTED&&m.reports()==1&&!m.held(),"changed muster on disk or login");
        }
    }
    boolean rejoin(Minecraft mc){
        try{return tick(mc);}catch(IOException e){throw new UncheckedIOException(e);}
    }
    private boolean tick(Minecraft mc)throws IOException{
        check(++ticks<2000,"march rejoin timeout "+step+" "+mc.screen);
        var s=mc.getSingleplayerServer();
        if(step==Step.TITLE){
            if(++idle<15||old.isAlive()||s!=null||mc.level!=null||mc.player!=null||mc.getOverlay()!=null)return false;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"not back at title");
            read(mc);step=Step.LOGIN;
            mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
            return false;
        }
        if(step==Step.LOGIN){
            if(!accepted&&s==null&&mc.getCurrentServer()==null&&mc.screen instanceof ConfirmScreen prompt
                    &&prompt.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))){
                identify(mc,true);
                for(var w:prompt.children())if(w instanceof Button b&&b.visible&&b.active
                        &&b.getMessage().equals(CommonComponents.GUI_PROCEED)){
                    accepted=true;b.onPress();return false;
                }
            }
            if(s==null||mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null)return false;
            identify(mc,true);
            check(s.getRunningThread()!=old&&owner.equals(mc.player.getUUID())&&
                    mc.player.position().distanceToSqr(feet)<.04&&mc.player.isAlive(),"march owner or position changed");
            if(!mc.player.onGround()||mc.player.tickCount<12)return false;
            if(!inspect(s,true))return false;
            log((office!=null?(office.relief()?"BIRCH_AID_":"OFFICE_"):cache!=null?"CACHE_":guiding?"TRAIL_":holding?"HOLD_":mount==null?label:"SADDLE_")+"LOGIN world="+scratch+" silver="+before.silver()+" feet="+mc.player.position());
            step=Step.DONE;
            return true;
        }
        check(step==Step.STILL&&s!=null&&s.getRunningThread()==old&&mc.player!=null&&mc.level!=null,"lost march server");
        var p=mc.player;
        if(mc.screen!=null||mc.getOverlay()!=null||!p.onGround()||p.getDeltaMovement().horizontalDistance()>.006){
            idle=0;return false;
        }
        if(++idle<(effort!=null?2:stillTicks))return false;
        identify(mc,false);
        if(feet==null)feet=p.position();
        if(!inspect(s,false))return false;
        check(p.position().distanceToSqr(feet)<.04,"moved while checking party");
        Files.writeString(tripMarker(),token,StandardOpenOption.CREATE_NEW);
        identify(mc,true);idle=0;step=Step.TITLE;
        mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        return false;
    }
    boolean done(){return step==Step.DONE;}
}
