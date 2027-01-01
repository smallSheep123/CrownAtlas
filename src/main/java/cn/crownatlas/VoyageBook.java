package cn.crownatlas;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** A small level ledger owns the ship. Unattended passages drop all physical
 * bodies and stop the voyage clock. A harbour is reserved before departure. */
final class VoyageBook extends SavedData {
    private static final String KEY="crownatlas_voyages_v1";
    static final int FARE=3;
    private final ArrayList<ShipRecord> ships=new ArrayList<>();
    private final Map<UUID,Long> purses=new HashMap<>();
    private final Map<UUID,RoadCharts> roadCharts=new HashMap<>();
    final SaddleBook mounts=new SaddleBook();
    final BirchWorks works=new BirchWorks();
    final BridgeRoad bridge=new BridgeRoad(works.office);
    final LandLedger land=new LandLedger();
    final HousePurchase house=new HousePurchase();
    final GrainOrders orders=new GrainOrders();
    final ReedPledge pledge=new ReedPledge();
    final MarchDelivery parcels=new MarchDelivery();
    final ReedPay payments=new ReedPay();
    final ReedPost post=new ReedPost();
    final SandWages wages=new SandWages();
    final FleeceOrder fleece=new FleeceOrder();
    final GreenBounty bounty=new GreenBounty();
    final WestArrows westArrows=new WestArrows();
    final WestPack westPack=new WestPack();
    private final Map<UUID,Long> passages=new HashMap<>();
    long completed(UUID who){return passages.getOrDefault(who,0L);}
    private Freight freight=Freight.open();
    Rations rations=new Rations();
    HarbourGoods goods=new HarbourGoods();
    private long marketTime;
    long elapsed;
    Consignment consignment=new Consignment();
    private final ArrayList<Consignment.Entry> mail=new ArrayList<>();
    private boolean locked;
    private CompoundTag unsupported;
    QuayRelay whiteSail=new QuayRelay();
    PackWork packWork=new PackWork();
    EscortLedger escorts=new EscortLedger();
    final EscortMarch march=new EscortMarch();
    final BerthPassage rest=new BerthPassage();
    GuestPresence visitor=new GuestPresence();
    GuestPresence sailmaker=new GuestPresence(GuestRoute.SAILMAKER);
    GuestPresence guest(int port){
        return switch(port){case 4,5 -> sailmaker;case 6,7 -> visitor;default -> null;};
    }
    VoyageBook(){}
    static VoyageBook get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(VoyageBook::read,()->{
            var root=level.getServer().getWorldPath(LevelResource.ROOT);
            return missing(DimensionType.getStorageFolder(level.dimension(),root).resolve("data").resolve(KEY+".dat"));
        },KEY);
    }
    // Vanilla also invokes the factory after an unreadable file. In that
    // case never replace a player's purse and receipts with a fresh account.
    static VoyageBook missing(Path file){
        var book=new VoyageBook();
        if(!Files.notExists(file,LinkOption.NOFOLLOW_LINKS)){
            book.locked=true;
            book.unsupported=new CompoundTag();
        }
        return book;
    }
    @Override public void save(File file){
        if(!locked)super.save(file);
    }
    static VoyageBook read(CompoundTag t){
        var book=new VoyageBook();
        book.whiteSail=QuayRelay.read(t);
        book.packWork=PackWork.read(t);
        try{
            int freightLeg=book.westPack.unwrap(t,t.getInt("version"));
            int west=book.westArrows.unwrap(t,freightLeg);
            int bounty=book.bounty.unwrap(t,west);
            int fleece=book.fleece.unwrap(t,bounty);
            int wages=book.wages.unwrap(t,fleece);
            int letters=book.post.unwrap(t,wages);
            int payroll=book.payments.unwrap(t,letters);
            int regional=book.parcels.unwrap(t,payroll);
            int village=book.pledge.unwrap(t,regional);
            int civic=book.orders.unwrap(t,village);
            int housing=book.works.unwrap(t,civic);
            int cargo=HousePurchase.unwrap(t,housing);
            int bridge=book.land.unwrap(t,cargo);
            int stable=book.bridge.journey.unwrap(t,bridge);
            int outer=SaddleBook.unwrap(t,stable);
            if((outer==10)!=t.contains("beforeRoadSheets")||outer==10&&
                    (!t.contains("beforeRoadSheets",Tag.TAG_INT)||t.getInt("beforeRoadSheets")<1||
                     t.getInt("beforeRoadSheets")>9))throw new IllegalArgumentException("Unpaired road sheets");
            int version=EscortSave.unwrap(t,TravelTime.unwrap(t,book,outer==10?t.getInt("beforeRoadSheets"):outer));
            // Version 7 wraps, rather than replacing, voyage versions 1..6.
            // A build that predates provisions will lock and preserve the ledger.
            boolean provisioned=version==7;
            if(provisioned!=t.contains(Rations.KEY)||provisioned!=t.contains("shipping"))
                throw new IllegalArgumentException("unpaired provisions");
            if(provisioned){
                version=t.getInt("shipping");
                if(!t.contains("shipping",Tag.TAG_INT)||version<1||version>6)
                    throw new IllegalArgumentException("unrecognised shipping revision");
            }
            boolean extended=version>=4&&version<=6;
            int base=extended?t.getInt("base"):version;
            if(!t.contains("version",Tag.TAG_INT)||base<1||base>3||
                    extended!=t.contains("base")||t.contains("base")&&!t.contains("base",Tag.TAG_INT)||
                    !t.contains("purses",Tag.TAG_LIST)||!t.contains("vessels",Tag.TAG_LIST))
                throw new IllegalArgumentException("unknown shipping ledger");
            var coins=(ListTag)t.get("purses");
            var vessels=(ListTag)t.get("vessels");
            if(!coins.isEmpty()&&coins.getElementType()!=Tag.TAG_COMPOUND||
                    !vessels.isEmpty()&&vessels.getElementType()!=Tag.TAG_COMPOUND)
                throw new IllegalArgumentException("invalid ledger elements");
            for(Tag a:coins){
                var entry=(CompoundTag)a;
                if(!entry.hasUUID("player")||!entry.contains("silver",Tag.TAG_LONG))throw new IllegalArgumentException("invalid account");
                if(entry.contains("passages")){
                    long count=entry.getLong("passages");
                    if(!entry.contains("passages",Tag.TAG_LONG)||count<1||count>Long.MAX_VALUE/2)
                        throw new IllegalArgumentException("passage count");
                    book.passages.put(entry.getUUID("player"),count);
                }
                long balance=entry.getLong("silver");
                book.mounts.read(entry,entry.getUUID("player"));
                if(entry.contains("roadSheets")){
                    if(outer!=10||!entry.contains("roadSheets",Tag.TAG_INT_ARRAY))
                        throw new IllegalArgumentException("Unrecognised road sheets");
                    var charts=RoadCharts.restore(entry.getIntArray("roadSheets"));
                    if(!charts.any())throw new IllegalArgumentException("Empty road purchase");
                    book.roadCharts.put(entry.getUUID("player"),charts);
                }
                if(balance<0||book.purses.put(entry.getUUID("player"),balance)!=null)
                    throw new IllegalArgumentException("bad account");
            }
            book.mounts.verify(stable,book.purses.keySet());
            book.house.read(t,housing);
            if(outer==10&&book.roadCharts.isEmpty())throw new IllegalArgumentException("Missing road purchases");
            for(Tag a:vessels){
                var v=new ShipRecord((CompoundTag)a);
                if(v.free()||v.job==ShipRecord.Job.PASSAGE&&!book.purses.containsKey(v.customer)||
                        book.ships.size()>=5||book.ships.stream().anyMatch(b->b.id.equals(v.id)||
                        b.reserved(v.stage==ShipRecord.Stage.SAILING?v.course.to():v.port())||
                        v.stage==ShipRecord.Stage.SIGNED&&b.reserved(v.course.to())||
                        b.customer!=null&&b.customer.equals(v.customer)))
                    throw new IllegalArgumentException("duplicate itinerary");
                book.ships.add(v);
            }
            if(version!=book.ledgerVersion(base))
                throw new IllegalArgumentException("inconsistent ship receipts");
            if(book.ships.stream().anyMatch(v->v.raidState!=0&&!v.protection&&book.completed(v.customer)==0))
                throw new IllegalArgumentException("inconsistent passage history");
            if(book.ships.stream().anyMatch(v->v.salvaged!=0&&!book.purses.containsKey(v.customer)))
                throw new IllegalArgumentException("inconsistent line receipts");
            if(base<3&&t.contains(HarbourGoods.KEY))
                throw new IllegalArgumentException("unexpected dock jobs");
            if(base>=2){
                var manifest=FreightSave.read(t.getCompound(FreightSave.KEY));
                if(manifest.revision==0)throw new IllegalArgumentException("uncommitted ship market");
                for(var row:manifest.packs.entrySet()){
                    if(manifest.mounted.contains(row.getKey())){
                        if(!book.mounts.issued(row.getKey()))throw new IllegalArgumentException("unclaimed pack horse");
                        continue;
                    }
                    var vessel=book.contract(row.getKey());
                    if(!book.purses.containsKey(row.getKey())||vessel!=null&&
                            row.getValue().size()>allowance(vessel.job))throw new IllegalArgumentException("unclaimed goods");
                }
                if(base==3)
                    book.goods=HarbourGoods.read(t.getCompound(HarbourGoods.KEY),manifest);
                book.freight=manifest;
            }else if(t.contains(FreightSave.KEY))throw new IllegalArgumentException("ambiguous freight");
            if(provisioned)book.rations=Rations.read(t,book,book.purses);
            book.escorts=EscortSave.read(t,book,book.purses);
            book.consignment=ConsignmentSave.read(t,book.freight,book.goods,book.purses);
            TravelTime.verify(t,book.consignment);
            book.land.verify(book);
            book.works.verify(book);
            book.orders.verify(book);
            book.pledge.verify(book);
            book.parcels.verify(book);
            book.payments.verify(book);
            book.post.verify(book);
            book.wages.verify(book);
            book.fleece.verify(book);
            book.bounty.verify(book);
            book.westArrows.verify(book);
            book.westPack.verify(book);
            if(t.contains(ConsignmentSave.KEY)!=book.consignment.used())
                throw new IllegalArgumentException("invalid carrier receipts");
        }catch(RuntimeException invalid){
            book.ships.clear();book.purses.clear();book.passages.clear();book.roadCharts.clear();book.mounts.clear();
            book.land.clear();
            book.works.clear();
            book.orders.clear();
            book.pledge.clear();
            book.parcels.clear();
            book.payments.clear();
            book.post.clear();
            book.wages.clear();
            book.fleece.clear();
            book.bounty.clear();
            book.westArrows.clear();
            book.westPack.clear();
            book.locked=true;book.unsupported=t.copy();
            com.mojang.logging.LogUtils.getLogger().error("Cannot safely resume shipping. Leaving the original ledger untouched.",invalid);
        }
        if(!book.locked&&t.contains(GuestPresence.KEY)){
            book.visitor=GuestPresence.read(t.getCompound(GuestPresence.KEY));
            if(book.visitor!=null)book.visitor.reconcile(book);
        }
        if(!book.locked&&t.contains(GuestPresence.NORTH_KEY)){
            book.sailmaker=GuestPresence.read(t.getCompound(GuestPresence.NORTH_KEY),GuestRoute.SAILMAKER);
            if(book.sailmaker!=null)book.sailmaker.reconcile(book);
        }
        return book;
    }
    // An older build must hold this ledger intact while a sounding wage
    // is due. Use its native version again after the last affected voyage.
    private int ledgerVersion(int base){
        if(ships.stream().anyMatch(v->v.sounding.pay()!=0))return 6;
        if(ships.stream().anyMatch(v->v.raidState!=0||v.protection))return 5;
        if(ships.stream().anyMatch(v->v.salvaged!=0))return 4;
        return base;
    }
    @Override public CompoundTag save(CompoundTag t){
        if(locked)return unsupported.copy();
        var vessels=new ListTag();
        for(var v:ships)if(!v.free())vessels.add(v.write());
        var balances=new ListTag();
        purses.forEach((player,money)->{
            var account=new CompoundTag();
            account.putUUID("player",player);account.putLong("silver",money);
            if(roadCharts.containsKey(player))account.putIntArray("roadSheets",roadCharts.get(player).ids());
            mounts.write(account,player);
            house.write(account,player);
            if(completed(player)>0)account.putLong("passages",completed(player));
            balances.add(account);
        });
        whiteSail.write(t);
        packWork.write(t);
        if(visitor!=null)t.put(GuestPresence.KEY,visitor.write());
        else t.put(GuestPresence.KEY,new CompoundTag());
        t.put(GuestPresence.NORTH_KEY,sailmaker==null?new CompoundTag():sailmaker.write());
        // Mark the first cargo transaction as a format change. An older build
        // will preserve this ledger instead of erasing the player's goods.
        if(freight.revision>0)t.put(FreightSave.KEY,FreightSave.write(freight));
        else t.remove(FreightSave.KEY);
        if(goods.empty())t.remove(HarbourGoods.KEY);
        else t.put(HarbourGoods.KEY,goods.write());
        int base=goods.empty()?(freight.revision>0?2:1):3;
        int version=ledgerVersion(base);
        if(rations.revision()>0){
            rations.write(t);t.putInt("shipping",version);t.putInt("version",7);
        }else{
            t.remove(Rations.KEY);t.remove("shipping");t.putInt("version",version);
        }
        if(version!=base)t.putInt("base",base);else t.remove("base");
        t.put("vessels",vessels);t.put("purses",balances);
        EscortSave.write(t,escorts);
        TravelTime.wrap(t,this);
        if(!roadCharts.isEmpty()){
            t.putInt("beforeRoadSheets",t.getInt("version"));t.putInt("version",10);
        }else t.remove("beforeRoadSheets");
        mounts.wrap(t);
        bridge.journey.wrap(t);
        land.wrap(t);
        house.wrap(t);
        works.wrap(t);
        orders.wrap(t);
        pledge.wrap(t);
        parcels.wrap(t);
        payments.wrap(t);
        post.wrap(t);
        wages.wrap(t);
        fleece.wrap(t);
        bounty.wrap(t);
        westArrows.wrap(t);
        westPack.wrap(t);
        return t;
    }
    boolean ownsHouse(UUID who){return !locked&&house.owns(who);}
    boolean allowsHouse(UUID who,Collection<HouseDeed.Cell> affected){
        return !locked&&house.allows(who,affected);
    }
    RoadCharts charts(UUID who){
        var sheets=roadCharts.get(who);
        return sheets==null?RoadCharts.empty():sheets;
    }
    // Same account, same SavedData write. A sale must survive or roll back
    // together with its debit, even across an interrupted world save.
    boolean buyChart(UUID who,int town,long priceSeen){
        if(locked||who==null||!RoadCharts.valid(town)||coins(who)!=priceSeen||priceSeen<RoadCharts.PRICE)return false;
        var before=charts(who);
        var after=before.add(town);
        if(after==before)return false;
        credit(who,-RoadCharts.PRICE);
        roadCharts.put(who,after);
        return true;
    }
    // The lookout and the carter use the same chart ownership bits. A repeat
    // visit cannot issue coins, replacement items or extra exploration marks.
    int copyIsleCharts(UUID who){
        var west=Inland.ports[0];var south=Inland.ports[3];
        int a=RoadCharts.centre(west.x(),west.z()),b=RoadCharts.centre(south.x(),south.z());
        return a==b?-1:copySheets(who,a,b);
    }
    int copyCapeChart(UUID who){return copySheets(who,DeltaLanding.FERRY_TOWN);}
    int copyEastCharts(UUID who){return copySheets(who,EastQuay.PORT,EastQuay.KEEP);}
    private int copySheets(UUID who,int... towns){
        if(locked||who==null)return -1;
        var before=charts(who);
        var after=before;
        for(int id:towns){
            if(!RoadCharts.valid(id))return -1;
            after=after.add(id);
        }
        if(before==after)return 0;
        purses.putIfAbsent(who,coins(who));
        roadCharts.put(who,after);
        setDirty();
        return after.ids().length-before.ids().length;
    }
    boolean locked(){return locked;}
    boolean account(UUID who){return purses.containsKey(who);}
    long coins(UUID player){return purses.getOrDefault(player,6L);}
    void credit(UUID player,long amount){
        if(locked||player==null)throw new IllegalStateException("shipping disabled");
        long balance=Math.addExact(coins(player),amount);
        if(balance<0)throw new IllegalStateException("insufficient fare");
        purses.put(player,balance);
        setDirty();
    }
    static int allowance(ShipRecord.Job job){return job==ShipRecord.Job.PASSAGE?2:1;}
    Freight market(){return freight;}
    long ironSupply(){return land.supplied();}
    void settleWorks(long clock){
        if(!locked&&works.settle(clock,ironSupply(),grainPrice(clock)))setDirty();
    }
    int grainPrice(long clock){
        return land.quote(clock,bridge.journey.quote(clock,escorts.quote(clock)));
    }
    int tomorrowGrain(long clock){
        return land.tomorrow(clock,bridge.journey.tomorrow(clock,escorts.tomorrow(clock)));
    }
    // Called only after the server has checked the actual horse and customer.
    // Recheck the deed, live manifest and both slot counts before committing.
    SaddleFreight.Result moveMountCargo(UUID rider,UUID horse,long expected,long serial,boolean load){
        if(locked||rider==null||contract(rider)!=null)return SaddleFreight.Result.LOCKED;
        if(horse==null||!horse.equals(mounts.owned(rider)))return SaddleFreight.Result.AWAY;
        UUID from=load?rider:horse,to=load?horse:rider;
        if(freight.revision!=expected||serial<1||freight.pack(from).stream().noneMatch(b->b.serial()==serial))
            return SaddleFreight.Result.STALE;
        int slots=SaddleFreight.handSlots(this,rider);
        if(freight.pack(to).size()>=(load?2-land.count(horse):slots))return SaddleFreight.Result.FULL;
        var after=freight.shift(rider,horse,serial,load,slots);
        if(after==freight)return SaddleFreight.Result.LOCKED;
        freight=after;
        setDirty();
        return SaddleFreight.Result.MOVED;
    }
    // SaddleBook.lost confirms permanent death and clears the matching deed
    // in this same SavedData commit. Unloading or dismounting never calls it.
    void loseMountCargo(UUID horse){
        land.lost(horse);
        freight=freight.loseHorse(horse);
    }
    long travelTime(long real){return TravelTime.effective(real,elapsed);}
    /** One commit point for the unplayed part of a verified one-player journey.
     * The raw server tick never moves and is never supplied by a network packet. */
    void advancePassage(ServerLevel level,int ticks){
        if(ticks<1||ticks>96000||locked||VoyageBook.get(level)!=this||
                elapsed>Freight.LIMIT-ticks||level.getDayTime()>Long.MAX_VALUE-ticks||
                level.getGameTime()>Long.MAX_VALUE-elapsed-ticks)
            throw new IllegalStateException("invalid passage time");
        long start=travelTime(level.getGameTime());
        elapsed+=ticks;
        level.setDayTime(level.getDayTime()+ticks);
        passageMarket(level.getGameTime(),start,p->HarbourGoods.unattended(level,p));
        if(escorts.revision!=0)escorts.dawn(level.getDayTime());
        settleWorks(level.getDayTime());
        setDirty();
    }
    /** Match goods.tick then due at each affected time. A return and a
     * later bid can cross in one rest. No simulated world ticks or entities. */
    void passageMarket(long real,long start,java.util.function.IntPredicate unattended){
        long end=travelTime(real);
        if(locked||end<=start)return;
        if(consignment.next()>end){
            goods.passage(start,end,unattended);
        }else{
            var stops=new java.util.TreeSet<Long>();
            for(var e:consignment.entries()){
                boolean out=e.stage()==Consignment.Stage.OUT;
                if(out&&e.arrival()>start&&e.arrival()<=end)stops.add(e.arrival());
                if((out||e.stage()==Consignment.Stage.BACK)&&e.back()>start&&e.back()<=end)stops.add(e.back());
            }
            // Only a port with work is queried, at most once in this tick.
            var vacancy=new java.util.HashMap<Integer,Boolean>();
            java.util.function.IntPredicate vacant=p->vacancy.computeIfAbsent(p,unattended::test);
            for(long at:stops){
                goods.passage(start,at,vacant);
                due(at);
                start=at;
            }
            goods.passage(start,end,vacant);
        }
        atMarket(real);
    }
    /** Always receive the raw server clock here. Settle any crossed sale/return
     * before looking at today's price, including a trip ending while off site. */
    private void due(long now){
        if(locked||now<consignment.next())return;
        long before=consignment.revision();
        var next=consignment.advance(this,freight,now,mail::add);
        if(next!=freight||before!=consignment.revision()){
            freight=next;
            setDirty();
        }
    }
    boolean consign(UUID who,int port,CarrierDesk.Action action,long item,long revision,long now){
        if(locked||mounts.issued(who)||contract(who)!=null)return false;
        var prior=consignment.revision();
        if(revision!=prior)return false;
        freight=switch(action){
            case SIGN -> consignment.sign(this,freight,who,port,item,revision,now);
            case CANCEL -> consignment.cancel(this,freight,who,port,item,revision,now);
            case TAKE -> consignment.claim(this,freight,who,port,item,revision,now);
            default -> freight;
        };
        if(prior==consignment.revision())return false;
        setDirty();
        return true;
    }
    Freight atMarket(long real){
        if(locked)return freight;
        long gameTime=travelTime(real);
        due(gameTime);
        marketTime=gameTime;
        if(freight.revision==0){
            freight=freight.atOpening(gameTime);
            return freight;
        }
        var next=freight.advance(gameTime,goods::held);
        if(next!=freight){freight=next;setDirty();}
        return freight;
    }
    enum LinePay { REJECTED, FULL, PAID }
    LinePay recover(ShipRecord v,UUID actor,SeaEncounterRoute.Site mark){
        if(locked||v==null||actor==null||mark==null||!v.onDuty()||find(v.id)!=v||
                !actor.equals(v.customer)||mark!=MooringPass.at(v.course))return LinePay.REJECTED;
        int flag=1<<mark.index();
        if((v.salvaged&flag)!=0)return LinePay.REJECTED;
        // Keep headroom for all wages, earned independently at the pier.
        boolean full=coins(actor)>Long.MAX_VALUE-1024;
        if(!full)credit(actor,1);
        v.salvaged|=flag;
        v.revision++;
        setDirty();
        return full?LinePay.FULL:LinePay.PAID;
    }
    int hold(ShipRecord v){return v.customer==null?0:freight.stamp(v.customer);}
    int onFoot(UUID player){return contract(player)==null?freight.stamp(player):0;}
    Freight.Result trade(UUID who,long quote,int port,Freight.Good good,long serial,Freight.Cord cord){
        if(locked||!Freight.carrier(who)||mounts.issued(who)||contract(who)!=null)return Freight.Result.AWAY;
        if(serial==0&&SaddleFreight.handSlots(this,who)<2&&!freight.pack(who).isEmpty())return Freight.Result.FULL;
        var deal=freight.trade(who,coins(who),quote,port,good,serial,cord);
        if(deal.after()!=freight){
            if(deal.result()==Freight.Result.SOLD&&good.buyer==port){
                for(var bale:freight.pack(who))if(bale.serial()==serial){
                    goods.accept(port,bale,marketTime);
                    break;
                }
            }
            purses.put(who,deal.cash());
            freight=deal.after();
            setDirty();
        }
        return deal.result();
    }
    boolean offer(ShipRecord v){
        if(locked||v==null||!v.free()||v.customer!=null||ships.size()>=5||
                occupied(v.port())||find(v.id)!=null)return false;
        ships.add(v);
        return true;
    }
    boolean bookPassage(ShipRecord v,UUID who,ShipRecord.Job job,int destination){
        if(locked||who==null||mounts.issued(who)||escorts.active(who)||parcels.carrying(who)||
                job==null||v==null||find(v.id)!=v||!v.free()||
                freight.pack(who).size()>allowance(job)||
                SailingLane.between(v.port(),destination)==null||occupied(destination))return false;
        for(var other:ships)if(who.equals(other.customer))return false;
        if(job==ShipRecord.Job.PASSAGE){
            if(coins(who)<FARE)return false;
            credit(who,-FARE);
        }
        v.commission(who,job,destination);
        setDirty();
        return true;
    }
    boolean protect(ShipRecord v,UUID who,boolean active){
        if(locked||who==null||v==null||find(v.id)!=v||!who.equals(v.customer)||
                v.stage!=ShipRecord.Stage.SIGNED||!v.eligibleProtection()||v.protection==active)return false;
        v.protection=active;
        setDirty();
        return true;
    }
    private boolean close(ShipRecord v,UUID who,ShipRecord.Stage stage){
        if(locked||who==null||v==null||find(v.id)!=v||!who.equals(v.customer)||v.stage!=stage||
                stage==ShipRecord.Stage.ARRIVAL&&v.load!=0)return false;
        int amount=stage==ShipRecord.Stage.ARRIVAL?v.wage():v.job==ShipRecord.Job.PASSAGE?FARE:0;
        if(amount>Long.MAX_VALUE-coins(who))return false;
        if(amount!=0)credit(who,amount);
        if(stage==ShipRecord.Stage.ARRIVAL){
            purses.putIfAbsent(who,coins(who));
            passages.put(who,Math.min(Long.MAX_VALUE/2,completed(who)+1));
        }
        v.release();
        v.crew.guest.remember(v);
        var guest=guest(v.port());
        if(guest!=null&&guest.ramp!=null&&guest.ramp.hull().equals(v.id))guest.landCanceled(v);
        setDirty();
        return true;
    }
    // Terminal state and the single affected holding change in one server turn.
    // The caller alone may clear the transient opponents after this commits.
    int yieldCargo(ShipRecord v,UUID who){
        if(locked||v==null||v.raidState!=1||!v.onDuty()||find(v.id)!=v||
                who==null||!who.equals(v.customer))return -1;
        int loss;
        if(v.load>0){v.load--;loss=3;}
        else{
            loss=(int)Math.min(coins(who),2);
            if(loss>0)credit(who,-loss);
        }
        v.raidState=4;
        v.revision++;
        setDirty();
        return loss;
    }
    boolean cancel(ShipRecord v,UUID who){return close(v,who,ShipRecord.Stage.SIGNED);}
    boolean settle(ShipRecord v,UUID who){return close(v,who,ShipRecord.Stage.ARRIVAL);}
    ShipRecord find(UUID id){
        for(var v:ships)if(v.id.equals(id))return v;
        return null;
    }
    ShipRecord contract(UUID who){
        if(who!=null)for(var v:ships)if(who.equals(v.customer))return v;
        return null;
    }
    ShipRecord dockedJob(ServerLevel level,int port){
        for(var v:ships)if(v.customer!=null&&v.docked()&&v.port()==port){
            var p=level.getServer().getPlayerList().getPlayer(v.customer);
            if(p!=null&&p.level()==level&&!p.isRemoved())return v;
        }
        return null;
    }
    boolean assigned(ServerPlayer p){return contract(p.getUUID())!=null;}

    // This mutates the manifest once. A fare already used at sea or wages
    // for unfinished work cannot be reclaimed by losing or replaying an order.
    boolean forfeit(ShipRecord v,UUID who){
        if(locked||v==null||who==null||contract(who)!=v||find(v.id)!=v||
                v.stage!=ShipRecord.Stage.SAILING&&v.stage!=ShipRecord.Stage.ARRIVAL)return false;
        boolean underway=v.onDuty();
        if(underway){
            ships.remove(v);
            var guest=guest(v.course.from());
            if(guest!=null)guest.abandon(v.id,v.run);
        }
        v.release();
        v.crew.guest.remember(v);
        var guest=guest(v.port());
        if(guest!=null&&guest.ramp!=null&&guest.ramp.hull().equals(v.id))guest.landCanceled(v);
        v.revision++;
        setDirty();
        return true;
    }
    private static boolean protectedDeck(ServerLevel level,ShipRecord old){
        if(!old.onDuty())return false;
        if(old.line.occupied())return true;
        for(var other:level.players())
            if(!old.owns(other)&&other.isAlive()&&aboveDeck(other,old.course))return true;
        return false;
    }
    boolean canForfeit(ServerPlayer p){
        var v=contract(p.getUUID());
        return v!=null&&(v.onDuty()||v.stage==ShipRecord.Stage.ARRIVAL)&&
                distant(p,p.serverLevel(),v.course)&&!protectedDeck(p.serverLevel(),v);
    }
    boolean endLostTrip(ServerLevel level,UUID who){
        var v=contract(who);
        if(v==null||protectedDeck(level,v))return false;
        boolean underway=v.onDuty();
        if(!forfeit(v,who))return false;
        // A docked hull is still serving the public. Only the detached
        // offshore hull can disappear, and only when no one relies on it.
        if(underway)remove(level,v,level.getEntity(v.id));
        return true;
    }
    boolean occupied(int port){return occupied(port,null);}
    boolean occupied(int port,ShipRecord ignore){
        for(var v:ships)if(v!=ignore&&v.reserved(port))return true;
        return false;
    }
    private boolean departureAt(int port,double x,double z){
        for(var v:ships)if(v.onDuty()&&v.course.from()==port&&Math.hypot(v.course.x()-x,v.course.z()-z)<112)return true;
        return false;
    }
    private static boolean aboveDeck(ServerPlayer p,VesselCourse c){
        if(p.getY()<66.98||p.getY()>69.55||p.isSpectator()||p.isPassenger()||p.getAbilities().flying)return false;
        return ShipFrame.of(c.x(),c.z(),c.yaw()).covers(p.getX(),p.getZ(),.08);
    }
    private static final String FREE_DECK="crownatlas:harbour_deck";
    // A cold remote chunk can take longer than player login. Mirror DeckReturn
    // on the server until the real hull is tracked. Never load a chunk, move
    // the player, change abilities, or let this bridge follow a new position.
    private record PendingDeck(UUID ship,net.minecraft.world.phys.Vec3 feet,long start) {}
    private final Map<UUID,PendingDeck> waiting=new HashMap<>();
    private ShipRecord expectDeck(ServerPlayer p,ShipRecord v){
        waiting.put(p.getUUID(),new PendingDeck(v.id,p.position(),p.serverLevel().getGameTime()));
        return v;
    }
    private boolean releaseDeck(ServerLevel level,UUID id,PendingDeck pending){
        long age=level.getGameTime()-pending.start;
        if(age<0||age>=Voyages.DECK_WAIT||level.getEntity(pending.ship)!=null)return true;
        var p=level.getServer().getPlayerList().getPlayer(id);
        var v=find(pending.ship);
        if(p==null||p.level()!=level||!p.isAlive()||p.isRemoved()||v==null||!aboveDeck(p,v.course)||
                p.position().distanceToSqr(pending.feet)>1||Math.abs(p.getY()-pending.feet.y)>.09)return true;
        var speed=p.getDeltaMovement();
        if(speed.y<0)p.setDeltaMovement(speed.x,0,speed.z);
        p.resetFallDistance();
        return false;
    }
    void leaving(ServerPlayer p){
        rest.disconnect(p);
        waiting.remove(p.getUUID());
        var data=p.getPersistentData();
        data.remove(FREE_DECK);
        if(locked||!p.isAlive())return;
        var trip=contract(p.getUUID());
        if(trip!=null)trip.sounding.clear();
        if(trip!=null&&trip.raidState==1){
            trip.raid.suspend(trip);trip.course=trip.course.halt();trip.revision++;setDirty();
        }else if(trip!=null&&trip.parkApproach()){trip.revision++;setDirty();}
        for(var v:ships)
            if(v.free()&&aboveDeck(p,v.course)&&p.serverLevel().getEntity(v.id) instanceof Windship body&&body.aboard(p)){
                data.putInt(FREE_DECK,v.port());
                break;
            }
    }
    ShipRecord returning(ServerPlayer p){
        var data=p.getPersistentData();
        int loggedPort=data.getInt(FREE_DECK);
        data.remove(FREE_DECK);
        if(locked||!p.isAlive())return null;
        for(var v:ships)if(aboveDeck(p,v.course))return expectDeck(p,v);
        // Free ships are deliberately not persisted. A player who signs out
        // while inspecting one still needs the same physical deck on return.
        for(var h:Tidewater.cities){
            int port=h.style();
            var b=SailingLane.berth(port);
            if(port!=loggedPort||p.distanceToSqr(b.x(),67,b.z())>15*15||occupied(port)||departureAt(port,b.x(),b.z()))continue;
            var v=new ShipRecord(port);
            if(aboveDeck(p,v.course)&&offer(v))return expectDeck(p,v);
        }
        return null;
    }
    private static boolean distant(ServerPlayer owner,ServerLevel level,VesselCourse c){
        return owner.level()!=level||owner.distanceToSqr(c.x(),67,c.z())>104*104;
    }
    private static boolean near(ServerLevel level,double x,double z,int radius){
        for(var p:NearbyPlayers.around(level,x,z))if(p.distanceToSqr(x,67,z)<radius*radius)return true;
        return false;
    }
    static boolean gate(ServerLevel level,int port,boolean open){
        var g=SeaBerth.gate(port);
        if(!level.isPositionEntityTicking(g)||!level.isPositionEntityTicking(g.north())||
                !level.isPositionEntityTicking(g.south())||!level.getBlockState(g).is(Blocks.SPRUCE_FENCE_GATE))
            return false;
        // A three-wide opening lines up with the clear span in the hull.
        // Earlier survey worlds have a single centre gate. Never remove
        // a post, pier or player-built block to convert them.
        for(int i=-1;i<=1;i++){
            var pos=g.offset(0,0,i);
            var state=level.getBlockState(pos);
            if(!state.is(Blocks.SPRUCE_FENCE_GATE))continue;
            if(state.getValue(BlockStateProperties.OPEN)!=open&&
                    !level.setBlock(pos,state.setValue(BlockStateProperties.OPEN,open),3))return false;
        }
        return true;
    }
    private static void remove(ServerLevel level,ShipRecord v,Entity entity){
        v.sounding.clear();
        v.raid.suspend(v);v.mooring.dismiss();v.fairway.dismiss();
        v.escort.dismiss();v.guard.stop(entity instanceof Windship hull?hull:null);
        v.line.release();
        v.assist.clear(v.crew);
        v.crew.dismiss(level);
        if(entity instanceof Windship)entity.discard();
    }
    void tick(ServerLevel level){
        if(locked)return;
        rest.validate(level);
        long now=level.getGameTime();
        if(!waiting.isEmpty())waiting.entrySet().removeIf(e->releaseDeck(level,e.getKey(),e.getValue()));
        long travel=travelTime(now);
        if(goods.tick(level,travel))setDirty();
        due(travel);
        if(!mail.isEmpty()){
            for(var entry:mail)CarrierDesk.notify(level,entry);
            mail.clear();
        }
        if(escorts.revision!=0&&escorts.dawn(level.getDayTime()))setDirty();
        if(now%20==0)settleWorks(level.getDayTime());
        if(now%10==0&&!level.players().isEmpty()){
            for(var h:Tidewater.cities){
                int port=h.style();
                var d=SailingLane.berth(port);
                if(!near(level,d.x(),d.z(),82)||occupied(port)||departureAt(port,d.x(),d.z()))continue;
                // Old worlds without a service gangway continue to work on land.
                if(gate(level,port,false))offer(new ShipRecord(port));
            }
        }
        ShipRecord ferry=null,north=null;
        var it=ships.iterator();
        while(it.hasNext()){
            var v=it.next();
            var c=v.course;
            var actor=level.getEntity(v.id);
            // A traveller who walks away from a signed, unlaunched sailing
            // releases both berths and gets their fare back. Keep offline holds.
            if(v.stage==ShipRecord.Stage.SIGNED&&now%20==0&&
                    level.getServer().getPlayerList().getPlayer(v.customer)!=null&&
                    distant(level.getServer().getPlayerList().getPlayer(v.customer),level,c)&&cancel(v,v.customer)){
                v.revision++;
                c=v.course;
            }
            if(!near(level,c.x(),c.z(),104)||!level.isPositionEntityTicking(BlockPos.containing(c.x(),67,c.z()))){
                if(actor!=null||v.crew.present()||v.line.occupied()||v.mooring.visible()||v.raid.course()!=null||v.fairway.active()){
                    remove(level,v,actor);
                    if(v.docked())gate(level,v.port(),false);
                }
                if(v.free()&&!near(level,c.x(),c.z(),82))it.remove();
                else if(v.onDuty()&&(c.speed()!=0||!c.anchor())){
                    v.park();v.revision++;setDirty();
                }
                continue;
            }
            if(actor==null){
                var ship=new Windship(Voyages.SHIP.get(),level);
                ship.setUUID(v.id);ship.present(c,v.load,v.docked(),v.training(),hold(v));
                if(!level.addFreshEntity(ship))continue;
                actor=ship;
            }
            if(!(actor instanceof Windship ship))continue;
            if(v.line.occupied())v.line.tick(level,ship);
            else if(v.onDuty()&&!rest.tick(level,ship,v,this)&&!v.raid.paused(level,ship,v,this))sail(level,ship,v);
            ship.present(v.course,v.load,v.docked(),v.training(),hold(v));
            if(v.docked()&&(v.idle++==0||now%20==0))gate(level,v.port(),true);
            v.crew.tick(level,ship,v);
            v.escort.tick(level,ship,v);
            v.guard.tick(level,ship,v,this);
            v.assist.tick(level,this,ship,v);
            v.mooring.tick(level,ship,v,this);
            v.raid.tick(level,ship,v,this);
            v.fairway.tick(level,ship,v,this);
            v.sounding.tick(level,ship,v);
            Voyages.presence(this,ship,v);
            if(v.docked()&&v.port()==7)ferry=v;
            if(v.docked()&&v.port()==5)north=v;
        }
        visit(level,visitor,ferry);
        visit(level,sailmaker,north);
    }
    private void visit(ServerLevel level,GuestPresence visitor,ShipRecord ferry){
        if(visitor!=null&&visitor.ramp!=null&&visitor.landCanceled(find(visitor.ramp.hull())))setDirty();
        if(visitor!=null&&visitor.visit!=null&&visitor.visit.tick(level,visitor.arrivedTick(),ferry))setDirty();
    }
    private void sail(ServerLevel level,Windship ship,ShipRecord v){
        if(!(level.getEntity(v.customer) instanceof ServerPlayer passenger)||!ship.aboard(passenger)||
                v.heldApproach()&&(!passenger.isAlive()||passenger.isRemoved()||passenger.isSpectator())){
            if(v.course.speed()!=0||!v.course.anchor()){
                v.park();v.revision++;setDirty();
            }
            return;
        }
        // Both eligible jobs have an explicit RESUME button on this leg.
        if(v.heldApproach()&&v.course.anchor())return;
        // A relog, or a non-captain who climbs back aboard, must not be stuck
        // with an anchor that their job has no permission to raise.
        if(v.course.anchor()&&v.job!=ShipRecord.Job.CAPTAIN&&v.clearance==PassageClearance.Status.CLEAR){
            v.course=v.course.order(false,2,0,false);
            v.revision++;
            setDirty();
        }
        v.sailingTicks++;
        var c=v.course;
        if(c.manual()){
            var f=ship.frame();
            if(Math.hypot(f.u(passenger.getX(),passenger.getZ()),f.v(passenger.getX(),passenger.getZ())+8)>3.6){
                c=c.handover(false);
                v.course=c;v.revision++;
            }else if(c.speed()>.05&&!c.pilotage()&&v.atWheel<4800)v.atWheel++;
        }
        if(v.wait>0){v.wait--;return;}
        var next=v.proposedMotion();
        if(next==c)return;
        var clear=PassageClearance.test(level,next);
        if(!v.heldApproach()&&(clear==PassageClearance.Status.GROUND||clear==PassageClearance.Status.OBSTACLE)){
            var recovery=PassageClearance.release(level,c,next);
            if(recovery!=null){
                next=recovery;
                clear=PassageClearance.Status.CLEAR;
            }
        }
        if(v.awaitClearance(clear)){
            setDirty();
            return;
        }
        // A skiff may have no loaded water into which it can yield. Wait
        // without overriding the helm, then accelerate normally once clear.
        if(!v.mooring.clear(next)){
            if(c.speed()!=0){v.course=c.halt().order(c.manual(),c.sail(),c.rudder(),c.anchor());setDirty();}
            return;
        }
        v.moved(next);
        if(next.arrived()){
            v.stage=ShipRecord.Stage.ARRIVAL;
            v.revision++;v.stopDrill();v.idle=0;
            passenger.displayClientMessage(SailText.get("landed"),true);
        }
        setDirty();
    }
}
