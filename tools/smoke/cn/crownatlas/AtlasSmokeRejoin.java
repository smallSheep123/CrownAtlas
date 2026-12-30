package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** One normal disconnect and one normal load of the exact, newly created
 * scratch world. No selection from the saves list, no path argument from
 * the test table, no player placement or support corrections after reload. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRejoin {
    private static volatile AtlasSmokeRejoin active;
    static boolean matches(View v){
        if(AtlasSmokeMooring.matches(v.name())||AtlasSmokeOffing.matches(v.name()))return true;
        if(v.name().equals("sailmaker_market")||v.name().equals("sailmaker_home")||v.name().equals("sailmaker_round"))return true;
        if(v.name().equals("freight_delivery")||v.name().equals("freight_pair")||v.name().equals("freight_salt")||v.name().equals("guest_market")||v.name().equals("guest_round"))return true;
        return v.name().equals("guest_home")||v.name().equals("guest_landing")||v.name().equals("hook_return")||v.name().equals("rejoin_salt")||v.name().equals("voyage_death")||
                v.name().equals("map_voyage")||v.name().equals("crew_rejoin")||
                AtlasSmokeDeckStudy.matches(v.name())||AtlasSmokeArrival.destination(v.name())!=0;
    }
    static boolean drive(Minecraft mc,Mark mark,Path save,String scratch,long seed){
        try{
            if(active==null){
                if(mc.player==null||mc.level==null||mc.screen!=null||!mc.player.onGround()||
                        mc.player.position().distanceToSqr(mark.position())>.04)return false;
                active=new AtlasSmokeRejoin(mc,save,scratch,seed,mark.view().name());
            }
            return active.advance(mc);
        }catch(IOException failure){throw new UncheckedIOException(failure);}
    }
    static int arrive(ServerPlayer p){
        var r=active;
        active=null;
        return r.verify(p);
    }
    private enum Phase { PIER, BOARD, ROUTE, SIGN, LOAD, CAST, OUT, QUIT, MENU, REOPEN, RETURNED }
    private final Path save,marker;
    private final AtlasSmokeArrival arrival;
    private final AtlasSmokeMooring mooring;
    private volatile AtlasSmokeOffing offing;
    private final boolean crate;
    private volatile AtlasSmokeDeckStudy study;
    private CompletableFuture<Void> firstWindow;
    private final AtlasSmokeDeath death;
    private final AtlasSmokeMapVoyage chart;
    private final AtlasSmokeCrew work;
    private final AtlasSmokeHookReturn hook;
    private final AtlasSmokeHaulLanding haul;
    private final ShipWatchProbe crewProbe;
    private final GuestProbe guest;
    private final AtlasSmokeFreight freight;
    private final AtlasSmokeReturnCargo pair;
    private volatile int firstSalePhotos;
    private CompletableFuture<Void> paidSale;
    private final DeckFootProbe bindings=new DeckFootProbe();
    private CompletableFuture<Void> trade;
    private final AtlasSmokeChandler market;
    private CompletableFuture<Void> shore;
    private final AtlasSmokeChandlerReturn round;
    private CompletableFuture<Void> returnTrip;
    private final boolean home;
    private int clearFrames;
    private final int from,to;
    private final String scratch,token;
    private final long seed;
    private final UUID owner;
    private final float hp;
    private int original;
    private volatile MinecraftServer host;
    private volatile RuntimeException failed;
    private volatile Phase phase=Phase.PIER;
    private volatile UUID shipId;
    private volatile SailOrder order;
    private volatile double progress;
    private int tick,changed,photos;
    private boolean crossed;
    private volatile boolean aboard;
    private CompletableFuture<Boolean> picture;
    private long money,run,sailing;
    private double savedProgress;
    private Vec3 savedPlayer;
    private float leaveYaw,leavePitch;
    private int samples,firstShip=-1,firstGround=-1,clientFrames,firstClientShip=-1;
    private int lostSupport,clientFalls,firstClientSupport=-1;
    private double lowest=67,clientLow=67,clientStep;
    private Vec3 lastFeet;
    private volatile boolean resumed;
    private boolean acceptedPreset;

    private AtlasSmokeRejoin(Minecraft mc,Path save,String scratch,long seed,String test) throws IOException{
        boolean north=test.startsWith("sailmaker_");
        var craft=north?GuestRoute.SAILMAKER:GuestRoute.CHANDLER;
        home=test.equals("guest_home")||test.equals("sailmaker_home");
        mooring=AtlasSmokeMooring.matches(test)?new AtlasSmokeMooring(test):null;
        offing=AtlasSmokeOffing.matches(test)?new AtlasSmokeOffing(test):null;
        crate=test.equals("offing_crate");
        round=test.equals("guest_round")||test.equals("sailmaker_round")?new AtlasSmokeChandlerReturn(craft):null;
        market=round!=null||test.equals("guest_market")||test.equals("sailmaker_market")?new AtlasSmokeChandler(craft):null;
        guest=home||test.equals("guest_landing")||market!=null?new GuestProbe(home,craft):null;
        pair=test.equals("freight_pair")?new AtlasSmokeReturnCargo():null;
        boolean follow=test.equals("freight_delivery");
        freight=follow||pair!=null||test.equals("freight_salt")||crate?new AtlasSmokeFreight(follow,crate):null;
        int endpoint=guest==null&&freight==null?AtlasSmokeArrival.destination(test):home?craft.home:craft.market;
        hook=test.equals("hook_return")?new AtlasSmokeHookReturn():null;
        haul=test.equals("haul_landing")?new AtlasSmokeHaulLanding():null;
        death=test.equals("voyage_death")?new AtlasSmokeDeath():null;
        chart=test.equals("map_voyage")?new AtlasSmokeMapVoyage():null;
        work=test.equals("crew_rejoin")||test.equals("crew_landing")?new AtlasSmokeCrew():null;
        crewProbe=work==null?null:new ShipWatchProbe();
        arrival=guest!=null||freight!=null?new AtlasSmokeArrival(craft.other(endpoint),endpoint,false,null,crate):
                endpoint==0?null:new AtlasSmokeArrival(endpoint,work!=null,haul);
        study=AtlasSmokeDeckStudy.matches(test)?new AtlasSmokeDeckStudy(test):null;
        from=study!=null||home?craft.market:arrival==null||guest!=null||freight!=null?craft.home:AtlasSmokeArrival.origin(endpoint);
        to=study!=null?8:arrival==null?7:endpoint;
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=mc.player.getUUID();hp=mc.player.getHealth();
        host=mc.getSingleplayerServer();
        original=System.identityHashCode(host);
        check(scratch.startsWith("AtlasQA-")&&("AtlasQA-"+UUID.fromString(scratch.substring(8))).equals(scratch),
                "invalid QA scratch name");
        check(valid(host)&&mc.isLocalServer()&&mc.getCurrentServer()==null,"not the fresh QA host");
        marker=save.resolve(study!=null?".atlas-"+test:death!=null?".atlas-death":arrival==null?".atlas-rejoin":".atlas-arrival-"+to);
        token=scratch+" "+owner+" "+UUID.randomUUID();
        directory(mc);
        Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
        log("REJOIN_BEGIN world="+scratch+" owner="+owner);
    }
    private boolean valid(MinecraftServer server){
        return server!=null&&server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)
                &&server.getWorldData().getLevelName().equals(scratch)&&server.overworld().getSeed()==seed
                &&server.overworld().getChunkSource().getGenerator() instanceof MapGenerator;
    }
    private void directory(Minecraft mc) throws IOException{
        Path game=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(game.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                game.getParent().endsWith(".localbuild")&&game.toRealPath().equals(game)&&
                mc.getLevelSource().getBaseDir().toRealPath().equals(game.resolve("saves"))&&
                save.equals(game.resolve("saves").resolve(scratch))&&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)
                &&save.equals(save.toRealPath()),"refusing external save");
    }
    private void identity(Minecraft mc) throws IOException{
        directory(mc);
        check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&Files.size(marker)==token.length()
                &&Files.readString(marker).equals(token),"lost this run's scratch marker");
    }
    private void fixtureTag(Minecraft mc,Path path,net.minecraft.nbt.CompoundTag tag) throws IOException{
        identity(mc);
        check((offing!=null||mooring!=null||study!=null||arrival!=null||hook!=null&&hook.endpoint())&&host==null&&mc.getSingleplayerServer()==null&&mc.player==null&&mc.level==null&&
                mc.getCurrentServer()==null&&mc.screen instanceof TitleScreen,"live world cannot be staged");
        check((path.equals(save.resolve("level.dat"))||path.equals(save.resolve("data/crownatlas_voyages_v1.dat")))&&
                Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&path.toRealPath().equals(path),"invalid fixture path");
        Path tmp=Files.createTempFile(path.getParent(),".atlas-test-",".tmp");
        check(Files.isRegularFile(tmp,LinkOption.NOFOLLOW_LINKS)&&tmp.toRealPath().equals(tmp),"redirected fixture");
        NbtIo.writeCompressed(tag,tmp.toFile());
        check(NbtIo.readCompressed(tmp.toFile()).equals(tag),"invalid fixture round trip");
        Files.move(tmp,path,java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
    private void checkDisk(Minecraft mc) throws IOException{
        identity(mc);
        try(var entries=Files.walk(save)){
            check(entries.noneMatch(Files::isSymbolicLink),"redirected entry in scratch world");
        }
        var file=save.resolve("level.dat");
        var data=save.resolve("data/crownatlas_voyages_v1.dat");
        for(var path:new Path[]{file,data})check(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)
                &&path.toRealPath().equals(path),"missing or redirected "+path);
        var worldTag=NbtIo.readCompressed(file.toFile());
        if(chart!=null)chart.verifyDisk(save,owner);
        var world=worldTag.getCompound("Data");
        check(scratch.equals(world.getString("LevelName"))&&world.getCompound("WorldGenSettings").getLong("seed")==seed,
                "wrong world on disk");
        var player=world.getCompound("Player");
        var pos=player.getList("Pos",Tag.TAG_DOUBLE);
        check(pos.size()==3&&player.getUUID("UUID").equals(owner),"missing saved local owner");
        savedPlayer=new Vec3(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2));
        var rotation=player.getList("Rotation",Tag.TAG_FLOAT);
        check(rotation.size()==2,"missing saved camera");
        verifyLook(rotation.getFloat(0),rotation.getFloat(1),"disk");
        var ledgerTag=NbtIo.readCompressed(data.toFile());
        var ledger=ledgerTag.getCompound("data");
        var vessels=ledger.getList("vessels",Tag.TAG_COMPOUND);
        if(freight!=null)freight.disk(ledger,owner);
        boolean ceded=crate&&offing==null;
        boolean duel=offing!=null&&offing.interrupted();
        check(ledger.getInt("version")== (duel||ceded?5:freight==null?1:2)&&vessels.size()==1,"missing or duplicate voyage on disk");
        var entry=vessels.getCompound(0);
        if(ceded){
            var book=VoyageBook.read(ledger);
            check(ledger.getInt("base")==2&&!book.locked()&&book.completed(owner)==1&&entry.getInt("pursuit")==4&&
                    entry.getInt("delivered")==0&&entry.getLong("run")==run&&entry.getLong("time")>=sailing,
                    "public levy or passage history lost on disk");
            log("CRATE_DISK version=5 base=2 pursuit=4 load="+entry.getInt("load")+" cash="+book.coins(owner));
        }
        if(work!=null)work.disk(entry);
        savedProgress=entry.getDouble("along");
        check(shipId.equals(entry.getUUID("ship"))&&owner.equals(entry.getUUID("crew"))
                &&entry.getString("job").equals(offing!=null?offing.sign.name():hook!=null?"WATCH":study!=null?"PASSAGE":"HAND")&&entry.getString("stage").equals("SAILING")
                &&entry.getInt("load")==(offing!=null?offing.cargo:ceded||study!=null||hook!=null?0:1)&&savedProgress>=(arrival==null&&study==null?130:4)&&abs(savedProgress-progress)<5
                &&abs(savedPlayer.y-67)<.02,"wrong saved voyage "+entry);
        if(hook!=null)hook.disk(ledger,entry,player);
        if(guest!=null)check(GuestWalk.fromSeat(entry.getInt(GuestRoute.at(from).seat(from)))!=null,
                "missing real passenger seat");
        if(duel)offing.resume.disk(ledger,entry,owner,run);
        else if(offing!=null||mooring!=null||arrival!=null||study!=null||hook!=null&&hook.endpoint()){
            if(offing!=null)offing.prepare(ledger,entry,player,owner,money);
            else if(mooring!=null)mooring.prepare(entry,player);
            else if(study!=null)study.prepare(entry,player);
            else if(arrival!=null)arrival.prepare(entry,player);
            fixtureTag(mc,data,ledgerTag);
            fixtureTag(mc,file,worldTag);
            savedPlayer=new Vec3(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2));
            savedProgress=entry.getDouble("along");
        }
        run=entry.getLong("run");sailing=entry.getLong("time");
        log("REJOIN_DISK ship="+shipId+" feet="+savedPlayer+" cargo="+entry.getInt("load")+" along="+savedProgress+" run="+run+
                " sailingTicks="+sailing+" yaw="+rotation.getFloat(0)+" pitch="+rotation.getFloat(1));
    }
    private void verifyLook(float yaw,float pitch,String side){
        check(abs(net.minecraft.util.Mth.wrapDegrees(yaw-leaveYaw))<.05&&abs(pitch-leavePitch)<.05,
                "view changed at "+side+" expected="+leaveYaw+","+leavePitch+" actual="+yaw+","+pitch);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST,receiveCanceled=true)
    public static void input(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered e){
        var r=active;
        if(r!=null&&r.hook!=null&&e.isUseItem()&&e.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND)r.hook.use();
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void respawn(PlayerEvent.PlayerRespawnEvent e){
        var r=active;
        if(r!=null&&r.death!=null&&!e.isEndConquered()&&e.getEntity() instanceof ServerPlayer p&&
                p.serverLevel().getServer()==r.host)r.death.respawn(p);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent e){
        var r=active;
        if(r==null||r.phase!=Phase.REOPEN||!(e.getEntity() instanceof ServerPlayer p))return;
        try{
            var h=p.serverLevel().getServer();
            check(System.identityHashCode(h)!=r.original&&r.valid(h)&&r.owner.equals(p.getUUID())&&
                    h.isSingleplayerOwner(p.getGameProfile()),"unrelated login");
            check(p.position().distanceToSqr(r.savedPlayer)<.0004,"saved feet changed at login");
            r.host=h;
            if(r.study!=null)r.study.attach(p,r.shipId);
            r.trace(p,"LOGIN");
        }catch(RuntimeException problem){r.failed=problem;}
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforePhysics(TickEvent.PlayerTickEvent e){
        var r=active;
        if(r==null||r.failed!=null||e.phase!=TickEvent.Phase.START||!(e.player instanceof ServerPlayer p)
                ||p.serverLevel().getServer()!=r.host||!r.reloading())return;
        try{r.trace(p,"START");}catch(RuntimeException problem){r.failed=problem;}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent e){
        var r=active;
        if(r==null||r.failed!=null||e.phase!=TickEvent.Phase.END||e.getServer()!=r.host||
                r.phase==Phase.QUIT||r.phase==Phase.MENU)return;
        try{r.observe();}catch(RuntimeException problem){r.failed=problem;}
    }
    private boolean reloading(){return phase==Phase.REOPEN||phase==Phase.RETURNED;}
    private boolean healthy(ServerPlayer p){
        return p.getHealth()>=hp-(offing==null?0:offing.damageBudget());
    }
    private void trace(ServerPlayer p,String label){
        if(arrival!=null&&arrival.paid()||hook!=null&&hook.paid())return;
        if((arrival==null&&study==null&&hook==null&&mooring==null&&offing==null)||
                samples<36&&(offing==null||!offing.retargeted()))verifyLook(p.getYRot(),p.getXRot(),label);
        var entity=p.serverLevel().getEntity(shipId);
        boolean deck=entity instanceof Windship ship&&ship.aboard(p);
        boolean support=deck&&!p.level().getEntityCollisions(p,p.getBoundingBox().move(0,-.035,0)).isEmpty();
        lowest=min(lowest,p.getY());
        if(entity!=null&&firstShip<0)firstShip=samples;
        if(support&&firstGround<0)firstGround=samples;
        if(p.isInWaterOrBubble()||abs(p.getY()-67)>.02||!healthy(p)||p.fallDistance>.03)lostSupport++;
        if(samples<28||samples%50==0)log("REJOIN_"+label+" i="+samples+" feet="+p.position()+" dy="+p.getDeltaMovement().y+
                " ship="+(entity!=null)+" support="+support+" ground="+p.onGround()+" fall="+p.fallDistance+" hp="+p.getHealth());
    }
    private void observe(){
        if(death!=null&&death.pending()){death.sample(host,owner,shipId,money);return;}
        var p=host.getPlayerList().getPlayer(owner);
        check(p!=null&&p.isAlive()&&p.level()==host.overworld()&&host.getPlayerCount()==1&&
                p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE&&!p.getAbilities().flying&&!p.isPassenger(),
                "invalid QA traveller");
        var level=p.serverLevel();
        if(firstSalePhotos>0){pair.sample(p);return;}
        if(freight!=null){
            freight.sample(p);
            if(freight.selling())return;
        }
        if(round!=null&&round.active()){round.sample(p);return;}
        if(market!=null&&market.active()){market.sample(p);return;}
        if(death!=null)death.prepare(p);
        if(chart!=null)chart.sample(p);
        if(shipId==null)return;
        if(reloading()){
            trace(p,"END");
            samples++;
            check(lostSupport==0&&(samples<Voyages.DECK_WAIT||firstGround>=0),
                    "support lost after login minY="+lowest+" firstHull="+firstShip);
        }else if(SeaBerth.gate(from).equals(p.blockPosition())&&p.onGround())crossed=true;
        var entity=level.getEntity(shipId);
        if(reloading()&&entity==null&&firstShip<0&&samples<Voyages.DECK_WAIT){
            var pending=VoyageBook.get(level).find(shipId);
            check(pending!=null&&pending.course.progress()==savedProgress&&
                    p.getDeltaMovement().y>=-.09,"invalid waiting deck "+samples+" dy="+p.getDeltaMovement().y);
            if(samples==36)log("REJOIN_COLD_CHUNK ticking="+level.isPositionEntityTicking(
                    net.minecraft.core.BlockPos.containing(pending.course.x(),67,pending.course.z())));
            return;
        }
        check(entity instanceof Windship,"missing original vessel "+shipId);
        var ship=(Windship)entity;
        var book=VoyageBook.get(level);
        var v=book.find(shipId);
        check(v!=null,"no voyage");
        if(freight!=null)freight.watch(p,ship,v,book,reloading());
        bindings.server(p,ship,v);
        if(guest!=null)guest.sample(p,ship,v,reloading());
        if(haul!=null&&!reloading())money=haul.departure(p,ship,v,book);
        if(hook!=null){
            hook.sample(p,ship,v,book,reloading(),samples);
            if(reloading()){
                progress=v.course.progress();
                if(v.onDuty()&&v.run==run&&v.sailingTicks>=sailing&&progress>=savedProgress+36&&
                        ship.aboard(p)&&abs(v.course.speed())>0&&p.onGround())resumed=true;
                return;
            }
        }
        if(work!=null){
            if(!reloading())crewProbe.sample(v,ship,level.getEntitiesOfClass(
                    Wayfarer.class,ship.getBoundingBox().inflate(16),w->!GuestProbe.guest(w)&&ship.aboard(w)));
            work.sample(p,ship,v,book,reloading());
        }
        if(reloading()&&arrival!=null&&offing==null){
            arrival.sample(p,ship,v,book,money);
            if(arrival.paid()||!v.onDuty())return;
        }
        check(v.course.from()==from&&(v.course.to()==to||!reloading()&&from==7&&v.free()),
                "route or owner changed");
        boolean deck=ship.aboard(p)&&abs(p.getY()-67)<.02;
        if(freight!=null&&!reloading())deck|=freight.parcelWalk(p,ship);
        if(reloading()){
            if(offing!=null){
                progress=v.course.progress();
                check(v.run==run&&v.sailingTicks>=sailing&&progress>=savedProgress-.001,"changed offing voyage");
                offing.sample(p,ship,v,book,money);
                if(deck&&progress>=savedProgress+36&&v.course.speed()>0&&p.onGround())resumed=true;
                return;
            }
            if(mooring!=null)mooring.sample(p,ship,v,book.coins(owner),money);
            int load=study!=null||crate?0:1;
            check(v.onDuty()&&v.owns(p)&&v.job==(study!=null?ShipRecord.Job.PASSAGE:ShipRecord.Job.HAND)&&v.load==load&&v.run==run&&
                    v.sailingTicks>=sailing&&book.coins(owner)==money+(mooring==null?0:mooring.earned())&&
                    v.course.progress()>=savedProgress-.001,
                    "stale or altered voyage");
            if(study!=null)study.sample(p,ship,v);
            if(deck&&v.course.progress()>=savedProgress+36&&ship.cargo()==load&&abs(v.course.speed())>0&&p.onGround())resumed=true;
        }else{
            if(crossed&&deck&&p.onGround())aboard=true;
            check(!p.isInWaterOrBubble()&&(!aboard||deck),"left deck before logout "+p.position());
            var action=order;
            if(action!=null){
                check(deck&&aboard,"not aboard");
                long rev=v.revision;
                Voyages.order(p,ship,action,rev,false);
                check(v.revision==rev+1,"rejected "+action);
                money=book.coins(owner);
                log("REJOIN_ORDER "+action+" actor="+shipId+" cargo="+v.load);
                order=null;
            }
        }
        progress=v.course.progress();
    }
    private void next(Phase value){phase=value;changed=tick;}
    private boolean photo(Minecraft mc,String name){
        if(death!=null)name="loss_"+name;
        if(arrival!=null)name="arrival"+to+"_"+name;
        if(picture==null){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=dir.resolve("atlas-rejoin_"+name+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"unsafe rejoin photo");
            var result=new CompletableFuture<Boolean>();picture=result;
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    message->result.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        if(!picture.isDone())return false;
        check(picture.join(),"missing rejoin screenshot");
        picture=null;photos++;
        return true;
    }
    private boolean bendWindow(Minecraft mc) throws IOException{
        if(firstWindow==null){
            if(!study.client(mc,shipId,this::photo))return false;
            if(!study.nextWindow())return true;
            var h=host;
            firstWindow=h.submit(()->{
                var rider=h.getPlayerList().getPlayer(owner);
                check(rider!=null&&h.getPlayerCount()==1&&rider.isAlive()&&
                        rider.serverLevel().getEntity(shipId) instanceof Windship ship&&ship.aboard(rider)&&
                        lostSupport==0&&resumed,"partial first bend");
                study.verify(rider);
            });
            return false;
        }
        if(!firstWindow.isDone())return false;
        firstWindow.join();
        identity(mc);
        check(valid(host)&&mc.isLocalServer()&&mc.getSingleplayerServer()==host&&mc.getCurrentServer()==null&&
                mc.player.getUUID().equals(owner)&&mc.player.onGround()&&progress>=5550&&progress<5600&&
                clientFalls==0&&clientStep<1.55,"unsafe second disconnect");
        leaveYaw=mc.player.getYRot();leavePitch=mc.player.getXRot();
        return reloadAgain(mc);
    }
    private boolean offingWindow(Minecraft mc) throws IOException{
        if(offing.leaveNow()){
            identity(mc);
            check(valid(host)&&mc.isLocalServer()&&mc.getSingleplayerServer()==host&&mc.getCurrentServer()==null&&
                    mc.player.getUUID().equals(owner)&&mc.player.onGround()&&clientFalls==0&&lostSupport==0&&
                    resumed&&crossed&&progress>savedProgress+35&&clientStep<1.55&&firstClientSupport>=0,
                    "unsafe fight disconnect");
            leaveYaw=mc.player.getYRot();leavePitch=mc.player.getXRot();
            return reloadAgain(mc);
        }
        if(firstWindow==null){
            if(!offing.client(mc,shipId,resumed,this::photo))return false;
            if(!crate)return true;
            var h=host;
            firstWindow=h.submit(()->{
                var p=h.getPlayerList().getPlayer(owner);
                check(p!=null&&h.getPlayerCount()==1&&p.isAlive()&&healthy(p)&&resumed&&crossed&&lostSupport==0&&
                        progress>savedProgress+35&&p.serverLevel().getEntity(shipId) instanceof Windship w&&
                        w.aboard(p)&&w.cargo()==0&&w.parcelMask()==1,"unsafe post-levy logout");
                offing.verify(p,money);
            });
            return false;
        }
        if(!firstWindow.isDone())return false;
        firstWindow.join();
        identity(mc);
        check(valid(host)&&mc.isLocalServer()&&mc.getSingleplayerServer()==host&&mc.getCurrentServer()==null&&
                mc.player.getUUID().equals(owner)&&mc.player.onGround()&&clientFalls==0&&lostSupport==0&&
                clientStep<1.55&&firstClientSupport>=0,"unsafe crate disconnect");
        leaveYaw=mc.player.getYRot();leavePitch=mc.player.getXRot();
        return reloadAgain(mc);
    }
    private boolean reloadAgain(Minecraft mc){
        original=System.identityHashCode(host);
        log("DECK_STAGE_NEXT sameWorld="+scratch+" at="+progress+" ship="+shipId+" owner="+owner);
        next(Phase.QUIT);
        mc.level.disconnect();
        mc.clearLevel();
        mc.setScreen(new TitleScreen());
        host=null;
        if(crate)offing=null;
        else if(hook!=null)hook.stage();
        else if(study!=null)study=study.following();
        else check(offing!=null&&offing.interrupted(),"unknown rejoin");
        firstWindow=null;
        resumed=acceptedPreset=false;
        samples=clientFrames=lostSupport=clientFalls=0;
        firstGround=firstShip=firstClientShip=firstClientSupport=-1;
        lastFeet=null;
        next(Phase.MENU);
        return false;
    }
    private boolean advance(Minecraft mc) throws IOException{
        if(failed!=null)throw failed;
        bindings.client(mc);
        int age=++tick-changed;
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.hideGui=chart==null&&work==null&&hook==null&&haul==null&&mooring==null&&offing==null;
        if(trade!=null){
            if(!trade.isDone())return false;
            trade.join();
            if(paidSale!=null){
                if(!paidSale.isDone())return false;
                paidSale.join();
                return pair.client(mc,this::photo);
            }
            if(!freight.sell(mc,this::photo))return false;
            if(pair==null)return true;
            int before=photos;
            paidSale=host.submit(()->{
                var visitor=host.getPlayerList().getPlayer(owner);
                firstSalePhotos=freight.verify(visitor,before);
            });
            return false;
        }
        if(freight!=null&&(freight.front()||freight.inspect())){
            check(age<2500,"timed out reaching the trading desk and gangway");
            if(mc.level==null||mc.player==null)return false;
            Windship deck=null;
            for(var body:mc.level.entitiesForRendering())if(body instanceof Windship hull&&
                    hull.distanceToSqr(SailingLane.berth(6).x(),67,SailingLane.berth(6).z())<1){
                check(deck==null,"duplicate departure hull");deck=hull;
            }
            if(shipId==null){
                if(deck==null)return false;
                shipId=deck.getUUID();
            }
            if(deck!=null)check(shipId.equals(deck.getUUID()),"hull changed in conversation");
            if(freight.front()){freight.depart(mc,this::photo);return false;}
            if(deck!=null&&freight.checkHold(mc,deck,this::photo))next(Phase.LOAD);
            return false;
        }
        if(shore!=null){
            if(!shore.isDone())return false;
            shore.join();
            if(returnTrip!=null){
                if(!returnTrip.isDone())return false;
                returnTrip.join();
                return round.client(mc,this::photo);
            }
            if(!market.client(mc,this::photo))return false;
            if(round==null)return true;
            identity(mc);
            check(valid(host),"not the scratch visit");
            returnTrip=host.submit(()->{
                var visitor=host.getPlayerList().getPlayer(owner);
                int firstPhotos=market.verify(visitor,photos);
                round.start(visitor,guest.ashore(),firstPhotos,shipId);
            });
            return false;
        }
        check(age<(hook!=null&&phase==Phase.OUT?3800:2400),"rejoin timeout "+phase+" screen="+mc.screen+" progress="+progress);
        if(death!=null&&death.pending())return death.client(mc,this::photo);
        if(phase==Phase.QUIT)return false;
        if(phase==Phase.MENU){
            if(age<15||mc.getSingleplayerServer()!=null||mc.level!=null||mc.player!=null||mc.getOverlay()!=null)return false;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"unexpected screen after save");
            checkDisk(mc);
            next(Phase.REOPEN);
            mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
            return false;
        }
        if(reloading()){
            // Forge may warn once on reopening a custom preset. Only the
            // exact experimental-preset prompt for this marked scratch save
            // can be acknowledged; other screens are never accepted here.
            if(phase==Phase.REOPEN&&!acceptedPreset&&mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null
                    &&mc.screen instanceof ConfirmScreen prompt&&prompt.getTitle().equals(
                            Component.translatable("selectWorld.backupQuestion.experimental"))){
                identity(mc);
                for(var child:prompt.children())if(child instanceof Button b&&b.active&&b.visible
                        &&b.getMessage().equals(CommonComponents.GUI_PROCEED)){
                    acceptedPreset=true;
                    b.onPress();
                    return false;
                }
            }
            if((arrival==null||!arrival.paid())&&(hook==null||!hook.paid())&&mc.player!=null&&mc.level!=null&&owner.equals(mc.player.getUUID())&&
                    mc.player.position().subtract(savedPlayer).horizontalDistance()<(offing!=null?1100:mooring!=null?mooring.range():study==null?60:250)){
                var p=mc.player;
                if((arrival==null&&study==null&&hook==null&&mooring==null&&offing==null)||
                        clientFrames<36&&(offing==null||!offing.retargeted()))verifyLook(p.getYRot(),p.getXRot(),"client");
                if(clientFrames==0)log("REJOIN_VIEW yaw="+p.getYRot()+" pitch="+p.getXRot());
                Windship body=null;
                for(var e:mc.level.entitiesForRendering())if(e instanceof Windship ship&&e.getUUID().equals(shipId))body=ship;
                if(body!=null&&firstClientShip<0)firstClientShip=clientFrames;
                boolean support=body!=null&&body.aboard(p)&&!mc.level.getEntityCollisions(
                        p,p.getBoundingBox().move(0,-.035,0)).isEmpty();
                if(support&&firstClientSupport<0)firstClientSupport=clientFrames;
                clientStep=max(clientStep,p.position().distanceTo(lastFeet==null?savedPlayer:lastFeet));
                lastFeet=p.position();
                clientLow=min(clientLow,p.getY());
                if(abs(p.getY()-67)>.02||p.isInWaterOrBubble()||p.fallDistance>.03||
                        p.isPassenger()||p.getAbilities().flying||p.isNoGravity())clientFalls++;
                if(clientFrames<28)log("REJOIN_CLIENT i="+clientFrames+" feet="+p.position()+" dy="+p.getDeltaMovement().y+
                        " ship="+(body!=null)+" support="+support+" ground="+p.onGround()+" fall="+p.fallDistance+" hp="+p.getHealth());
                clientFrames++;
            }
            if(age%100==0)log("REJOIN_WAIT "+phase+" screen="+mc.screen+" frames="+clientFrames+" server="+samples);
            if(mc.screen!=null&&!(chart!=null&&phase==Phase.RETURNED&&mc.screen instanceof ChartScreen)
                    &&!((offing!=null||hook!=null||haul!=null)&&phase==Phase.RETURNED&&mc.screen instanceof SailClientPanel))return false;
            if(mc.player==null||mc.level==null||mc.getOverlay()!=null||host==null)return false;
            if(phase==Phase.REOPEN){
                identity(mc);
                check(mc.getSingleplayerServer()==host&&valid(host),"world changed during rejoin");
                next(Phase.RETURNED);
            }
            check(clientFalls==0&&(clientFrames<Voyages.DECK_WAIT||firstClientSupport>=0),
                    "client unsupported minY="+clientLow);
            if(study!=null)return samples>38&&clientFrames>38&&bendWindow(mc);
            // The 20-tick grace is shorter than a normal camera survey.
            // React as soon as the loaded hull supports the local player.
            if(offing!=null)return firstClientSupport>=0&&(offing.interrupted()||samples>40&&clientFrames>=50)&&offingWindow(mc);
            if(!resumed||clientFrames<50)return false;
            if(mooring!=null)return mooring.client(mc,shipId,progress,this::photo);
            if(hook!=null){
                if(hook.endpoint())return hook.landing(mc,shipId,this::photo);
                if(!hook.after(mc,shipId,this::photo))return false;
                identity(mc);
                check(valid(host)&&mc.isLocalServer()&&mc.getSingleplayerServer()==host&&mc.getCurrentServer()==null&&
                        mc.player.getUUID().equals(owner)&&mc.player.onGround()&&clientFalls==0&&lostSupport==0&&
                        clientStep<1.55&&firstClientSupport>=0,"unsafe post-drill disconnect");
                leaveYaw=mc.player.getYRot();leavePitch=mc.player.getXRot();
                return reloadAgain(mc);
            }
            if(chart!=null&&!chart.advance(mc,shipId,progress,true,this::photo))return false;
            if(guest!=null&&arrival.paid()){
                if(!guest.atExit())return false;
                if(photos==3){photo(mc,"guest_exit");return false;}
                if(!guest.landed())return false;
            }
            if(market!=null){
                if(arrival.client(mc,this::photo))shore=host.submit(()->{
                    var visitor=host.getPlayerList().getPlayer(owner);
                    int originalPhotos=verify(visitor);
                    market.start(visitor,guest.ashore(),originalPhotos);
                });
                return false;
            }
            if(freight!=null){
                if(arrival.client(mc,this::photo))trade=host.submit(()->{
                    var visitor=host.getPlayerList().getPlayer(owner);
                    freight.beginSale(visitor,verify(visitor));
                });
                return false;
            }
            return arrival==null?photo(mc,"after"):arrival.client(mc,this::photo);
        }
        if(chart!=null&&phase==Phase.OUT&&order==null&&!chart.advance(mc,shipId,progress,false,this::photo))
            return false;
        if(mc.screen!=null&&!((hook!=null||haul!=null)&&phase==Phase.OUT&&mc.screen instanceof SailClientPanel)
                ||mc.player==null||mc.level==null||order!=null)return false;
        var p=mc.player;
        Windship vessel=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship s&&p.distanceToSqr(s)<400){
            check(vessel==null,"duplicate vessel before rejoin");vessel=s;
        }
        if(vessel==null)return false;
        if(shipId==null)shipId=vessel.getUUID();
        check(vessel.getUUID().equals(shipId),"hull changed before disconnect");
        if(phase==Phase.PIER||phase==Phase.BOARD){
            float yaw=SailingLane.gangway(from).yaw();
            if(arrival==null&&study==null)check(abs(p.getYRot()-yaw)<.5,"unexpected natural boarding yaw="+p.getYRot());
            else{p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(6);}
        }else if(hook==null){
            float yaw=SailingLane.berth(from).yaw()+10;
            p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(-7);
        }
        switch(phase){
            case PIER -> {
                if(guest!=null&&!home){
                    if(age>=47&&photos==0)photo(mc,"guest_pier");
                    if(age<103||photos==0)break;
                }
                var gate=mc.level.getBlockState(SeaBerth.gate(from));
                if(age>45&&gate.is(Blocks.SPRUCE_FENCE_GATE)&&gate.getValue(BlockStateProperties.OPEN)){
                    if(arrival!=null)AtlasSmokeArrival.gates(mc.level,from,true);
                    next(Phase.BOARD);
                }
            }
            case BOARD -> {
                double side=from%2==0?-1:1;
                if(side*vessel.frame().u(p.getX(),p.getZ())>1.8)mc.options.keyUp.setDown(true);
                else if(aboard&&p.onGround())next(hook!=null||haul!=null?Phase.OUT:to==8?Phase.ROUTE:Phase.SIGN);
            }
            case ROUTE -> {if(age>8){order=SailOrder.TO8;next(Phase.SIGN);}}
            case SIGN -> {if(age>12){
                order=offing!=null?offing.sign:study==null?SailOrder.HAND:SailOrder.PASSAGE;
                next(study!=null||offing!=null&&offing.cargo==0?Phase.CAST:Phase.LOAD);
            }}
            case LOAD -> {
                if(home){
                    float view=-SailingLane.gangway(from).yaw();
                    p.setYRot(view);p.setYHeadRot(view);p.setXRot(7);
                    if(age>=71&&photos==0)photo(mc,"guest_return");
                    if(age<154||photos==0)break;
                }
                if(age>8){order=SailOrder.LOAD;next(Phase.CAST);}
            }
            case CAST -> {if(age>8&&vessel.cargo()==(offing!=null?offing.cargo:study==null?1:0)){order=SailOrder.CAST;next(Phase.OUT);}}
            case OUT -> {
                if(haul!=null&&!haul.launch(mc,vessel))return false;
                if(work!=null&&(!work.drive(mc,vessel,from,this::photo)||++clearFrames<12))return false;
                if(hook!=null){if(!hook.first(mc,vessel,this::photo))return false;}
                else if(progress<(chart!=null?265:arrival==null&&study==null?150:5)||!photo(mc,"before"))return false;
                if(arrival!=null)AtlasSmokeArrival.gates(mc.level,from,false);
                identity(mc);
                check(mc.isLocalServer()&&mc.getCurrentServer()==null&&valid(host)&&mc.getSingleplayerServer()==host&&
                        p.getUUID().equals(owner)&&p.onGround()&&vessel.aboard(p),"unsafe disconnect");
                if(death!=null){death.start();return false;}
                leaveYaw=p.getYRot();leavePitch=p.getXRot();
                log("REJOIN_LEAVE at="+p.position()+" progress="+progress+" vessel="+shipId+
                        " yaw="+leaveYaw+" pitch="+leavePitch);
                next(Phase.QUIT);
                mc.level.disconnect();
                mc.clearLevel();
                mc.setScreen(new TitleScreen());
                host=null;
                next(Phase.MENU);
            }
            default -> {}
        }
        return false;
    }
    private int verify(ServerPlayer p){
        if(failed!=null)throw failed;
        bindings.report("END");
        if(firstSalePhotos>0)return firstSalePhotos+pair.verify(p,photos-firstSalePhotos);
        if(freight!=null&&freight.selling())return freight.verify(p,photos);
        if(round!=null&&round.active())return round.verify(p,photos);
        if(market!=null&&market.active())return market.verify(p,photos);
        if(death!=null)return death.verify(p,photos);
        if(hook!=null){
            check(lostSupport==0&&clientFalls==0&&firstClientSupport>=0&&clientStep<1.55&&
                    resumed&&crossed&&p.getUUID().equals(owner)&&p.isAlive()&&p.getHealth()>=hp,"partial guard rejoin");
            hook.verify(p,shipId,photos);
            return photos;
        }
        if(chart!=null)chart.verify(p);
        if(work!=null){work.verify(true);crewProbe.verify(false,false,false);}
        if(study!=null)study.verify(p);
        if(mooring!=null)mooring.verify(p,money);
        if(offing!=null)offing.verify(p,money);
        var level=p.serverLevel();
        if(arrival!=null){
            check(level.getEntity(shipId) instanceof Windship,"lost arriving vessel");
            arrival.verify(p,(Windship)level.getEntity(shipId));
            if(guest!=null)guest.verify(true);
        }
        check(level.getEntity(shipId) instanceof Windship vessel&&(arrival!=null||vessel.aboard(p))&&
                level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(32)).size()==1&&
                level.getEntitiesOfClass(Wayfarer.class,p.getBoundingBox().inflate(24),
                        w->!GuestProbe.guest(w)&&vessel.aboard(w)).size()==4,
                "reloaded vessel or crew mismatch");
        log("REJOIN_END ship="+shipId+" before="+savedProgress+" after="+progress+" money="+money+
                " serverY="+lowest+" clientY="+clientLow+" firstShip="+firstShip+" support="+firstGround+
                " firstClientShip="+firstClientShip+" firstClientSupport="+firstClientSupport+
                " maxClientStep="+clientStep+" sampleTicks="+samples+" hp="+p.getHealth());
        int expected=(chart!=null?4:study!=null&&study.paired()?3:arrival==null?2:3)+(work==null?0:AtlasSmokeCrew.SHOTS)
                +(haul==null?0:3)+(guest==null?0:2)+(freight==null?0:5)+(mooring==null?0:mooring.shots()-1)
                +(crate?AtlasSmokeOffing.SHOTS:offing==null?0:AtlasSmokeOffing.SHOTS-1)
                +(offing!=null&&offing.interrupted()?1:0);
        check(photos==expected&&lostSupport==0&&clientFalls==0&&firstClientSupport>=0&&clientStep<1.55&&
                resumed&&crossed&&p.getUUID().equals(owner)&&
                progress>savedProgress+35&&p.isAlive()&&healthy(p),"partial rejoin");
        return photos;
    }
}
