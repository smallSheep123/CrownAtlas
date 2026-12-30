package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.BirchWorks.Act.*;
import cn.crownatlas.BirchWorks.Mode;

/** Disposable survival world only. The two fixtures are savings (+30) and two
 * clock advances. Travel, conversation, deed, production and payment use play code. */
final class AtlasSmokeWorks implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_works_forge","regional_works_quote",
            "regional_works_cancel","regional_works_bought","regional_works_arms","regional_works_rejoin",
            "regional_works_earned","regional_works_paid","regional_works_pause",
            "regional_works_transfer","regional_works_sold");
    private static final List<Routes.Point> ROAD=RegionalRoads.at(0,Routes.N).line().stream()
            .takeWhile(p->p.z()>-750).toList();
    private static final double[][] FORGE={{-87.5,-752.5},{-87.5,-784.5},{-108.5,-784.5},{-108.5,-783.5}};
    private enum Step { ROAD,ENTER,WORK,ASK,MENU,BUYING,QUOTE,CANCEL,CONFIRM,BOUGHT,ARMS,SAVE,TITLE,LOGIN,
        ASK_AGAIN,MENU_AGAIN,REJOIN,DAY,ASK_DAY,MENU_DAY,EARNED,PAID,PAUSE,REST,ASK_REST,MENU_REST,PAUSED,
        CHECK_SALE,DECLINE_SALE,CONFIRM_SALE,TRANSFERRED,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner,smith;
    private final Thread original;
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private volatile Step step=Step.ROAD;
    private volatile boolean funded,rejoined;
    private volatile Vec3 saved;
    private volatile int days;
    private UUID settled;
    private long receiptDay=-1,balance,purchaseNet;
    private volatile int purchaseIron=-1;
    private final int[] stock={2,0,0},grain={2,0,0};
    private Vec3 last;
    private double distance;
    private int still,clocks,delay;
    private boolean accepted,checked;
    private int age,index,visits;
    private long previous;

    AtlasSmokeWorks(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        smith=Wayfarer.stableId(p.serverLevel(),HouseholdPlan.SMITH);
        original=p.serverLevel().getServer().getRunningThread();
        marker=save.resolve(".atlas-works");
        token=scratch+" "+owner+" "+UUID.randomUUID();
        check(FirstStop.MAIN.feet().equals(p.blockPosition())&&p.getInventory().isEmpty()&&
                p.serverLevel().getDayTime()==1500,"unexpected works spawn");
        last=p.position();host(p,false);
    }
    @Override public List<String> frames(){return SHOTS;}
    private void host(ServerPlayer p,boolean back){
        var level=p.serverLevel();var s=level.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&(s.getRunningThread()!=original)==back&&
                s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1&&level==s.overworld()&&
                s.getWorldData().getLevelName().equals(scratch)&&level.getSeed()==seed&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.MAIN&&
                owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL,"wrong works host");
    }

    private void state(BirchWorks.View v,long silver,int revision,Mode mode,int stock,int till,long cash){
        check(v.revision()==revision&&v.mode()==mode&&v.stock()==stock&&v.till()==till&&v.price()==36&&
                v.made()==(revision<3?0:1)&&v.supplied()==0&&silver==cash&&
                (revision==0?v.owner()==null:owner.equals(v.owner())),"works mismatch "+v+" silver="+silver);
    }
    private void ledger(VoyageBook book,long clock,int revision,Mode mode,int stock,int till,long cash){
        check(!book.locked(),"works ledger locked");
        state(book.works.view(owner,clock,book.ironSupply(),book.grainPrice(clock)),book.coins(owner),
                revision,mode,stock,till,cash);
    }
    // Derive tomorrow's iron from the actual outcome of each public shipment.
    // Only count a finished batch once, including across the menu reload.
    private void observe(VoyageBook book,long clock){
        var journey=book.bridge.journey;
        if(!journey.finished())return;
        var trip=journey.trip();
        if(trip.plan().batch().equals(settled))return;
        settled=trip.plan().batch();
        if(receiptDay!=clock/24000){receiptDay=clock/24000;balance=0;}
        balance+=trip.stolen()-trip.sold();
        log("WORKS_SHIPMENT day="+receiptDay+" batch="+settled+" stage="+trip.stage()+
                " lost="+trip.stolen()+" stored="+trip.sold()+" balance="+balance);
    }
    private long recordedBalance(VoyageBook book,long clock){
        var entry=new CompoundTag();book.bridge.journey.wrap(entry);
        var prices=entry.getCompound("bridgeRoad").getCompound("price");
        long day=clock/24000,net=receiptDay==day?balance:0;
        long recorded=prices.getLong("clock")/24000==day?prices.getLong("pending"):0;
        check(net==recorded&&book.escorts.live(owner)==null&&book.land.delivered()==0&&book.ironSupply()==0,
                "unexpected works supply observed="+net+" recorded="+recorded);
        return net;
    }
    private void predict(VoyageBook book,long clock,int target){
        long net=recordedBalance(book,clock);
        grain[target]=net>=2?3:net<=-2?1:2;
        stock[target]=(target==1?0:stock[target-1])+(grain[target]==3?0:1);
        log("WORKS_FORECAST day="+target+" net="+net+" grain="+grain[target]+" stock="+stock[target]);
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(phase==Step.TITLE||phase==Step.LOGIN||p.isRemoved())return;
        var l=p.serverLevel();
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&
                !p.isInWaterOrBubble()&&!p.isInWall()&&p.getInventory().isEmpty(),"unsafe works walk "+p.position());
        var delta=p.position().subtract(last);
        check(delta.horizontalDistance()<1.4&&Math.abs(delta.y)<1.4,"works jump "+last+" -> "+p.position());
        distance+=delta.horizontalDistance();last=p.position();
        var book=VoyageBook.get(l);long clock=l.getDayTime();
        observe(book,clock);
        if(funded&&purchaseIron<0&&owner.equals(book.works.owner())){
            // Freeze the sale-time estimate. A further delivery before dawn
            // could change settlement, which is checked independently below.
            purchaseNet=recordedBalance(book,clock);
            purchaseIron=purchaseNet>=2?0:1;
        }
        if(phase==Step.ROAD||phase==Step.ENTER)return;
        if(!funded){
            host(p,false);
            check(phase==Step.WORK&&distance>840&&l.getBlockState(new BlockPos(-106,114,-783)).is(Blocks.CHIPPED_ANVIL)&&
                    l.getBlockState(new BlockPos(-111,114,-787)).is(Blocks.BLAST_FURNACE),"wrong works site");
            if(!(l.getEntity(smith) instanceof Wayfarer w)||!HouseholdPlan.SMITH.equals(w.identity())||
                    !w.isAlive()||!p.hasLineOfSight(w))return;
            ledger(book,clock,0,Mode.TOOLS,2,0,6);
            book.credit(owner,30);
            ledger(book,clock,0,Mode.TOOLS,2,0,36);
            log("WORKS_FIXTURE source=localQA start=6 credit=30 silver=36 smith="+smith+" walked="+distance);
            funded=true;
        }
        if(phase==Step.CANCEL)ledger(book,clock,0,Mode.TOOLS,2,0,36);
        if(phase==Step.SAVE&&saved==null){
            if(!p.onGround()||delta.lengthSqr()>.000001){still=0;return;}
            if(++still<10)return;
            host(p,false);ledger(book,clock,2,Mode.ARMS,2,0,0);
            saved=last;
        }
        if(phase==Step.ASK_AGAIN&&!rejoined){
            host(p,true);ledger(book,clock,2,Mode.ARMS,2,0,0);
            check(saved.distanceToSqr(last)<.04&&smith.equals(Wayfarer.stableId(l,HouseholdPlan.SMITH)),"wrong works rejoin");
            log("WORKS_LOGIN silver=0 arms=true made=0 stock=2 feet="+last);
            rejoined=true;
        }
        if(phase==Step.DAY||phase==Step.REST){
            int target=phase==Step.DAY?1:2;
            if(days==target)return;
            if(clocks<target){
                host(p,true);
                if(target==1)ledger(book,clock,2,Mode.ARMS,2,0,0);
                else ledger(book,clock,5,Mode.PAUSE,stock[1],0,5);
                predict(book,clock,target);
                l.setDayTime(clock+24000);
                log("WORKS_CLOCK localQA=true before="+clock+" after="+l.getDayTime()+" day="+target);
                delay=0;clocks++;return;
            }
            if(++delay<40)return;
            // The preview projects missing periods; require a real, persisted tick settlement too.
            var raw=new CompoundTag();book.works.wrap(raw);
            check(raw.getCompound("birchWorks").getLong("days")==target,"unsettled works day "+target);
            check(book.grainPrice(clock)==grain[target],"unexplained grain price "+book.grainPrice(clock));
            if(target==1)ledger(book,clock,3,Mode.ARMS,stock[1],5,0);
            else ledger(book,clock,6,Mode.PAUSE,stock[2],0,5);
            days=target;
        }
    }
    private void identify(Minecraft mc,boolean marked)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())&&
                home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())&&
                save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong works scratch folder");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&marker.equals(marker.toRealPath())&&
                Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"wrong works marker");
    }
    private void reload(Minecraft mc)throws IOException{
        var s=mc.getSingleplayerServer();
        if(step==Step.SAVE){
            if(saved==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||!mc.player.onGround())return;
            check(s!=null&&s.getRunningThread()==original&&mc.level!=null&&mc.isLocalServer()&&
                    mc.getCurrentServer()==null&&saved.distanceToSqr(mc.player.position())<.04,"wrong works logout");
            identify(mc,false);Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);identify(mc,true);
            next();mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        }else if(step==Step.TITLE){
            if(age<15||original.isAlive()||s!=null||mc.level!=null||mc.player!=null||mc.getOverlay()!=null)return;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"missing works title screen");
            identify(mc,true);
            try(var paths=Files.walk(save)){
                for(var file:(Iterable<Path>)paths::iterator)check(file.equals(file.toRealPath())&&
                        (Files.isDirectory(file,LinkOption.NOFOLLOW_LINKS)||Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)),
                        "redirected works path");
            }
            check(Files.isRegularFile(save.resolve("session.lock"),LinkOption.NOFOLLOW_LINKS)&&
                    !DirectoryLock.isLocked(save),"works still saving");
            var world=NbtIo.readCompressed(save.resolve("level.dat").toFile()).getCompound("Data");
            var player=world.getCompound("Player");var pos=player.getList("Pos",Tag.TAG_DOUBLE);
            check(world.getString("LevelName").equals(scratch)&&world.getCompound("WorldGenSettings").getLong("seed")==seed&&
                    owner.equals(player.getUUID("UUID"))&&player.getFloat("Health")>0&&pos.size()==3&&
                    saved.distanceToSqr(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2))<.04&&
                    player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),"wrong works disk state");
            var disk=VoyageBook.read(NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile())
                    .getCompound("data"));
            ledger(disk,world.getLong("DayTime"),2,Mode.ARMS,2,0,0);
            log("WORKS_DISK world="+scratch+" silver=0 arms=true made=0 stock=2 feet="+saved);
            next();mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
        }else{
            if(!accepted&&s==null&&mc.getCurrentServer()==null&&mc.screen instanceof ConfirmScreen prompt&&
                    prompt.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))){
                identify(mc,true);
                for(var child:prompt.children())if(child instanceof Button b&&b.visible&&b.active&&
                        b.getMessage().equals(CommonComponents.GUI_PROCEED)){
                    accepted=true;b.onPress();return;
                }
            }
            if(s==null||mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||
                    !mc.player.onGround()||mc.player.tickCount<15)return;
            identify(mc,true);
            check(s.getRunningThread()!=original&&mc.isLocalServer()&&owner.equals(mc.player.getUUID())&&
                    saved.distanceToSqr(mc.player.position())<.04&&mc.player.getInventory().isEmpty(),"changed works client");
            next();
        }
    }
    private void next(){age=index=0;step=Step.values()[step.ordinal()+1];}
    private boolean move(Minecraft mc,double x,double z,boolean sprint){
        boolean close=walk.go(mc,x,z,sprint?.52:.32);
        if(mc.options.keyUp.isDown()){
            mc.options.keySprint.setDown(sprint);
            mc.options.keyJump.setDown(mc.player.onGround()&&mc.player.horizontalCollision);
        }
        return close&&mc.player.onGround();
    }
    private Wayfarer find(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&smith.equals(w.getUUID()))return w;
        return null;
    }
    private boolean aim(Minecraft mc,Wayfarer w){
        return w!=null&&mc.player.hasLineOfSight(w)&&walk.face(mc,w.getX(),w.getY()+1.28,w.getZ());
    }
    private void open(Minecraft mc,Wayfarer w){
        if(!aim(mc,w)||age<6||!mc.player.onGround()||w.distanceToSqr(mc.player)>8.3||
                !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return;
        check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"refused smith");
        visits++;next();
    }
    private void click(BirchWorksClient ui,BirchWorks.Act action){
        previous=ui.token();press(ui,ui.action(action));next();
    }
    private void shop(Minecraft mc,BirchWorksClient ui,BiPredicate<Minecraft,String> photo){
        if(ui.waiting()||age<10)return;
        var v=ui.snapshot();
        switch(step){
            case BUYING->{
                state(v,ui.cash(),0,Mode.TOOLS,2,0,36);
                check(!ui.confirming(),"skipped offer");click(ui,BUY);
            }
            case QUOTE->{
                check(ui.confirming()&&ui.token()==previous,"premature purchase");
                if(photo.test(mc,SHOTS.get(1))){press(ui,ui.cancel());next();}
            }
            case CANCEL->{
                check(!ui.confirming()&&ui.token()==previous,"cancel failed");
                state(v,ui.cash(),0,Mode.TOOLS,2,0,36);
                if(photo.test(mc,SHOTS.get(2))){
                    log("WORKS_CANCEL silver=36 revision=0 owner=none");click(ui,BUY);
                }
            }
            case CONFIRM->{
                check(ui.confirming()&&ui.token()==previous,"missing second confirmation");click(ui,BUY);
            }
            case BOUGHT->{
                if(purchaseIron<0)return;
                check(ui.token()!=previous,"stale deed");state(v,ui.cash(),1,Mode.TOOLS,2,0,0);
                check(ui.tomorrow()==purchaseIron,"wrong iron forecast at sale "+ui.tomorrow()+" vs "+purchaseIron);
                if(photo.test(mc,SHOTS.get(3))){
                    log("WORKS_PREVIEW sold=true expected="+purchaseIron+" displayed="+ui.tomorrow()+" net="+purchaseNet);
                    click(ui,ARMS);
                }
            }
            case ARMS,REJOIN->{
                check(ui.token()!=previous,"stale policy");state(v,ui.cash(),2,Mode.ARMS,2,0,0);
                if(photo.test(mc,SHOTS.get(step==Step.ARMS?4:5))){ui.onClose();next();}
            }
            case EARNED->{
                state(v,ui.cash(),3,Mode.ARMS,stock[1],5,0);
                if(photo.test(mc,SHOTS.get(6)))click(ui,COLLECT);
            }
            case PAID->{
                check(ui.token()!=previous&&!ui.action(COLLECT).active,"duplicate claim");
                state(v,ui.cash(),4,Mode.ARMS,stock[1],0,5);
                if(photo.test(mc,SHOTS.get(7)))click(ui,PAUSE);
            }
            case PAUSE->{
                check(ui.token()!=previous,"stale pause");state(v,ui.cash(),5,Mode.PAUSE,stock[1],0,5);
                ui.onClose();next();
            }
            case PAUSED->{
                check(!ui.action(COLLECT).active,"unearned silver");state(v,ui.cash(),6,Mode.PAUSE,stock[2],0,5);
                if(photo.test(mc,SHOTS.get(8)))click(ui,SELL);
            }
            case CHECK_SALE->{
                check(ui.confirming()&&ui.token()==previous,"unexpected transfer");
                state(v,ui.cash(),6,Mode.PAUSE,stock[2],0,5);
                if(photo.test(mc,SHOTS.get(9))){press(ui,ui.cancel());next();}
            }
            case DECLINE_SALE->{
                check(!ui.confirming()&&ui.token()==previous,"unexpected sale after cancellation");
                state(v,ui.cash(),6,Mode.PAUSE,stock[2],0,5);
                log("WORKS_KEEP owner=true silver=5");click(ui,SELL);
            }
            case CONFIRM_SALE->{
                check(ui.confirming()&&ui.token()==previous,"expected sale confirmation");click(ui,SELL);
            }
            case TRANSFERRED->{
                check(ui.token()!=previous&&!ui.confirming()&&v.owner()==null&&v.revision()==7&&ui.cash()==29&&
                        v.mode()==Mode.TOOLS&&v.made()==0&&v.till()==0&&v.stock()==2&&!ui.action(BUY).active,
                        "closing balance "+ui.cash()+" "+v);
                if(photo.test(mc,SHOTS.get(10))){ui.onClose();next();}
            }
            default->throw new IllegalStateException("unexpected works shop "+step);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        check(++age<(step==Step.ROAD?6500:1800),"works timeout "+step+" screen="+mc.screen);
        if(step==Step.SAVE||step==Step.TITLE||step==Step.LOGIN){
            try{reload(mc);}catch(IOException e){throw new UncheckedIOException(e);}
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        if(!checked){
            try{identify(mc,false);}catch(IOException e){throw new UncheckedIOException(e);}
            checked=true;
        }
        var w=step==Step.ROAD?null:find(mc);
        if(age%250==0)log("WORKS_WALK step="+step+" node="+index+" feet="+mc.player.position()+
                " smith="+(w==null?"absent":w.position()+"/"+w.activity())+" screen="+mc.screen);
        switch(step){
            case ROAD->{
                var pt=ROAD.get(index);
                if(move(mc,pt.x()+.5,pt.z()+.5,pt.z()>-480)&&++index==ROAD.size())next();
            }
            case ENTER->{
                var pt=FORGE[index];
                if(move(mc,pt[0],pt[1],false)&&++index==FORGE.length)next();
            }
            case WORK->{
                if(funded&&aim(mc,w)&&w.activity()==Wayfarer.Activity.WORK&&capture.test(mc,SHOTS.get(0)))next();
            }
            case ASK,ASK_AGAIN,ASK_DAY,ASK_REST->{if(step!=Step.ASK_AGAIN||rejoined)open(mc,w);}
            case MENU,MENU_AGAIN,MENU_DAY,MENU_REST->{
                if(age>8&&mc.screen instanceof TravellerClient.Conversation ui&&w!=null&&ui.talkingTo(w)){
                    press(ui,ui.worksButton());next();
                }
            }
            case DAY,REST->{if(days==(step==Step.DAY?1:2)&&mc.screen==null)next();}
            case DONE->{return mc.screen==null&&age>8;}
            default->{if(mc.screen instanceof BirchWorksClient ui)shop(mc,ui,capture);}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        host(p,true);
        check(step==Step.DONE&&funded&&rejoined&&visits==4&&clocks==2&&days==2&&distance>840,"incomplete works");
        var book=VoyageBook.get(p.serverLevel());
        check(!book.locked()&&book.works.owner()==null&&book.coins(owner)==29,"seller not paid");
        log("REGIONAL_WORKS_OK cost=36 earned=5 silver=29 made=1 arms=true paused=true rejoin=true duplicate=false sold=24"+
                " walked="+distance+" visits="+visits+" stock="+stock[2]+" clockAdvances="+clocks+" fixture=30");
    }
}
