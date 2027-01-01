package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.ReedVault.*;
import static java.lang.Math.*;

/** Fresh Reed Bay survival world. Walk in, use the actual crosshair, leave
 * by the side passage, quit and walk back in to try the same plinth again. */
final class AtlasSmokeReedVault implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_vault_entry","regional_vault_water",
            "regional_vault_first","regional_vault_second","regional_vault_reward",
            "regional_vault_exit","regional_vault_rejoin");
    private static final double[][] ROAD={{739.5,42.5},{739.5,95.5}};
    private static final double[][] DOWN={{739.5,100.5},{739.5,116.5},{739.5,118.5}};
    private static final double[][] RIM={{738.5,118.5},{738.5,122.5},{741.5,122.5}};
    private static final double[][] ALTAR={{741.5,126.5},{746.5,126.5}};
    private static final double[][] LATCH={{747.5,126.5},{747.5,120.5}};
    private static final double[][] OUT={{739.5,118.5},{739.5,100.5},{739.5,95.5}};
    private static final double[][] BACK={{739.5,100.5},{739.5,118.5},{747.5,118.5},{747.5,126.5},{746.5,126.5}};
    private enum Step { ROAD,ENTRY,DOWN,WET,WEST_USE,FIRST,RIM,EAST_USE,SECOND,ALTAR,TAKE,REWARD,
        LATCH,OPEN,EXIT,OUT,SAVE,TITLE,LOGIN,BACK,RETRY,REJOIN,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final Thread original;
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private volatile Step step=Step.ROAD;
    private volatile int clicks;
    private volatile boolean wet,first,dry,claimed,shortcut,exited,reopened,retried;
    private volatile Vec3 saved;
    private volatile Vec3 last;
    private int coastTicks;
    private ListTag inventory;
    private int still,after;
    private double distance;
    private boolean crossed,returned;
    private int age,waypoint,aimed;
    private boolean pending,accepted;

    private final Reverse guard;
    private final AtlasSmokeReedWatch watch;
    AtlasSmokeReedVault(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,false,false);
    }
    AtlasSmokeReedVault(ServerPlayer p,Path save,String scratch,long seed,boolean reverse,boolean duel){
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        original=p.serverLevel().getServer().getRunningThread();
        marker=save.resolve(".atlas-reed-vault");
        token=scratch+" "+owner+" "+UUID.randomUUID();
        check(FirstStop.REED.feet().equals(p.blockPosition())&&p.getInventory().isEmpty()&&
                p.serverLevel().getDayTime()==1500,"unexpected Reed Bay start");
        last=p.position();host(p,false);
        guard=reverse?new Reverse():null;
        watch=new AtlasSmokeReedWatch(p,duel);
    }
    AtlasSmokeReedVault testResponse(){
        watch.response=new AtlasSmokeReedReply();
        return this;
    }
    private static final String DRY_EXIT="regional_vault_dry_exit";
    @Override public List<String> frames(){
        var photos=new java.util.ArrayList<>(SHOTS);
        if(guard!=null)photos.add(3,DRY_EXIT);
        photos.add(photos.indexOf(SHOTS.get(4)),AtlasSmokeReedWatch.SEEN);
        if(watch.duel)photos.add(photos.indexOf(SHOTS.get(5)),AtlasSmokeReedWatch.DUEL);
        if(watch.response!=null)photos.add(photos.indexOf(SHOTS.get(5)),AtlasSmokeReedReply.ANSWER);
        photos.add(photos.indexOf(SHOTS.get(6)),AtlasSmokeReedWatch.BACK);
        return List.copyOf(photos);
    }
    private void host(ServerPlayer p,boolean back){
        var level=p.serverLevel();var s=level.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&(s.getRunningThread()!=original)==back&&
                s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1&&level==s.overworld()&&
                s.getWorldData().getLevelName().equals(scratch)&&level.getSeed()==seed&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.REED&&
                owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL,"wrong vault host");
    }
    static boolean hasSword(Player p){
        var sword=p.getInventory().getItem(0);
        return sword.is(Items.IRON_SWORD)&&sword.getCount()==1&&p.getInventory().countItem(Items.IRON_SWORD)==1&&
                sword.hasCustomHoverName()&&sword.getHoverName().getContents() instanceof TranslatableContents title&&
                title.getKey().equals("journey.crownatlas.reed.loot")&&sword.getTag()!=null&&
                sword.getTag().getString("crownatlas:relic").equals("reed_warden");
    }
    private static boolean lever(Level l,BlockPos at,boolean powered){
        var state=l.getBlockState(at);
        return state.is(Blocks.LEVER)&&state.getValue(LeverBlock.POWERED)==powered;
    }
    private static boolean loaded(Level level,BlockPos at){
        return level.getChunkSource().hasChunk(at.getX()>>4,at.getZ()>>4);
    }
    private static boolean all(Level l,List<BlockPos> points,Block type){
        for(var at:points)if(!loaded(l,at)||!l.getBlockState(at).is(type))return false;
        return !points.isEmpty();
    }
    private static boolean wetRoom(Level l,boolean west){
        return lever(l,WEST,west)&&lever(l,EAST,false)&&lever(l,RETURN,false)&&
                all(l,WATER,Blocks.WATER)&&all(l,GATE,Blocks.WAXED_OXIDIZED_CUT_COPPER)&&
                all(l,SHORTCUT,Blocks.WAXED_OXIDIZED_CUT_COPPER);
    }
    private static boolean openRoom(Level l,boolean side){
        return lever(l,WEST,true)&&lever(l,EAST,true)&&lever(l,RETURN,side)&&
                all(l,WATER,Blocks.MOSSY_STONE_BRICKS)&&all(l,GATE,Blocks.AIR)&&
                all(l,SHORTCUT,side?Blocks.AIR:Blocks.WAXED_OXIDIZED_CUT_COPPER);
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.TITLE||step==Step.LOGIN||p.isRemoved())return;
        var l=p.serverLevel();
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&
                !p.isInWaterOrBubble()&&!p.isInWall(),"unsafe vault walk "+p.position());
        var delta=p.position().subtract(last);
        check(delta.horizontalDistance()<1.4&&abs(delta.y)<1.4,"vault jump "+last+" -> "+p.position()+
                " serverTick="+p.tickCount+" step="+step);
        distance+=delta.horizontalDistance();last=p.position();
        if(!wet&&last.z<115)return;
        if(!loaded(l,RELIC)||!loaded(l,WEST))return;
        // Observe the generated room and the actual reward. No dependence
        // on how the server stores sluice progress or records claimants.
        boolean arrived=step.ordinal()>=Step.BACK.ordinal();
        if(!wet){
            check(clicks==0&&wetRoom(l,false)&&l.getBlockState(SIGNATURE).is(Blocks.CRYING_OBSIDIAN)&&
                    l.getBlockState(RELIC).is(Blocks.LODESTONE),"vault not pristine at first sight");
            wet=true;log("VAULT_WATER wet=true cells="+WATER.size()+" gate=closed at="+last);
        }
        if(dry){
            boolean leaving=guard!=null&&guard.probing&&!guard.escaped;
            if(leaving)guard.observeWest(p);
            // The ordinary noncombat route must never cross x=740. Only this
            // empty-handed retreat probe can enter, under its stricter checks.
            if(!leaving||last.x>=740)inventory=watch.sample(p,inventory,arrived);
        }
        if(guard!=null&&step==Step.WEST_USE){guard.sample(p);return;}
        if(!first&&clicks==1&&wetRoom(l,true)){
            first=true;log("VAULT_WEST wet=true gate=closed");
        }
        if(!dry&&all(l,GATE,Blocks.AIR)){
            check(first&&clicks==2&&openRoom(l,false),"wrong sluice order or undrained room");
            dry=true;log("VAULT_EAST dry=true gate=open");
        }
        if(!claimed&&!p.getInventory().isEmpty()){
            check(dry&&clicks==3&&hasSword(p),"wrong or premature vault reward");
            inventory=p.getInventory().save(new ListTag());
            check(inventory.size()==1,"unexpected extra reward");
            claimed=true;log("VAULT_REWARD id=reed_warden swords=1");
        }
        if(!shortcut&&all(l,SHORTCUT,Blocks.AIR)){
            check(claimed&&clicks==(guard==null?4:7)&&openRoom(l,true),"outside shortcut or unlatched too early");
            shortcut=true;log("VAULT_LATCH open=true inside="+last);
        }
        if(shortcut){
            check(openRoom(l,true)&&hasSword(p),"lost vault progress "+step);
            if(abs(last.x-745.5)<.46&&abs(last.z-118.5)<.47&&abs(last.y-60)<.25){
                if(arrived)returned=true;else crossed=true;
            }
            if(crossed&&!exited&&last.z<97&&last.y>69){
                exited=true;log("VAULT_OUTSIDE shortcut=true feet="+last);
            }
        }
        if(step==Step.SAVE&&saved==null){
            still=p.onGround()&&delta.lengthSqr()<.00004?still+1:0;
            if(still>=10){
                host(p,false);
                check(exited&&inventory.equals(p.getInventory().save(new ListTag())),"changed before exit");
                saved=last;
            }
        }
        if(arrived&&!reopened){
            host(p,true);
            check(shortcut&&saved.distanceToSqr(last)<.04&&inventory.equals(p.getInventory().save(new ListTag())),
                    "changed vault login");
            log("VAULT_LOGIN world="+scratch+" dry=true claimed=true shortcut=true swords=1 feet="+last);
            reopened=true;
        }
        if(clicks==(guard==null?5:8)&&(guard==null||guard.handled==8&&guard.notices==8)&&++after>=24&&!retried){
            check(returned&&reopened&&inventory.equals(p.getInventory().save(new ListTag()))&&
                    l.getBlockState(RELIC).is(Blocks.LODESTONE),"second visit changed loot");
            retried=true;
        }
    }

    // Only reopen the freshly marked disposable save. Read the exact
    // inventory on disk before a new server can reconstruct the level.
    private void identify(Minecraft mc,boolean marked)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())&&
                home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())&&
                save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong vault scratch folder");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&marker.equals(marker.toRealPath())&&
                Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"wrong vault marker");
    }
    private void reload(Minecraft mc)throws IOException{
        var s=mc.getSingleplayerServer();
        if(step==Step.SAVE){
            if(saved==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||!mc.player.onGround())return;
            check(s!=null&&s.getRunningThread()==original&&mc.level!=null&&mc.isLocalServer()&&
                    mc.getCurrentServer()==null&&saved.distanceToSqr(mc.player.position())<.04,"wrong vault logout");
            identify(mc,false);Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);identify(mc,true);
            next();mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        }else if(step==Step.TITLE){
            if(age<15||original.isAlive()||s!=null||mc.level!=null||mc.player!=null||mc.getOverlay()!=null)return;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"missing vault title screen");
            identify(mc,true);
            try(var paths=Files.walk(save)){
                for(var file:(Iterable<Path>)paths::iterator)check(file.equals(file.toRealPath())&&
                        (Files.isDirectory(file,LinkOption.NOFOLLOW_LINKS)||Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)),
                        "redirected vault path");
            }
            check(Files.isRegularFile(save.resolve("session.lock"),LinkOption.NOFOLLOW_LINKS)&&
                    !DirectoryLock.isLocked(save),"vault still saving");
            var world=NbtIo.readCompressed(save.resolve("level.dat").toFile()).getCompound("Data");
            var player=world.getCompound("Player");var pos=player.getList("Pos",Tag.TAG_DOUBLE);
            check(world.getString("LevelName").equals(scratch)&&world.getCompound("WorldGenSettings").getLong("seed")==seed&&
                    owner.equals(player.getUUID("UUID"))&&player.getFloat("Health")>0&&pos.size()==3&&
                    saved.distanceToSqr(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2))<.04&&
                    inventory.equals(player.getList("Inventory",Tag.TAG_COMPOUND)),"wrong vault disk state");
            watch.disk(save,player);
            log("VAULT_DISK world="+scratch+" swords=1 feet="+saved);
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
                    saved.distanceToSqr(mc.player.position())<.04&&hasSword(mc.player),"changed vault client");
            next();
        }
    }
    private void next(){
        age=aimed=waypoint=0;
        if(guard!=null&&step==Step.WEST_USE)guard.trial=Trial.values()[guard.trial.ordinal()+1];
        else step=Step.values()[step.ordinal()+1];
    }
    private void approach(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(waypoint==1&&!watch.seen)watch.look(mc,walk,capture);
        else go(mc,ALTAR);
    }
    private void go(Minecraft mc,double[][] route){
        var to=route[waypoint];
        if(walk.go(mc,to[0],to[1],.27)&&mc.player.onGround()&&++waypoint==route.length)next();
        else if(step==Step.ROAD&&mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
    }
    private void shot(Minecraft mc,BiPredicate<Minecraft,String> capture,int index,boolean ready){
        shot(mc,capture,SHOTS.get(index),ready);
    }
    private void shot(Minecraft mc,BiPredicate<Minecraft,String> capture,String label,boolean ready){
        if(!pending){
            aimed=ready?aimed+1:0;
            if(aimed<3)return;
        }
        pending=!capture.test(mc,label);
        if(!pending)next();
    }
    private boolean look(Minecraft mc,BlockPos pos){
        var shape=mc.level.getBlockState(pos).getShape(mc.level,pos);
        if(shape.isEmpty())return false;
        var c=shape.bounds().getCenter();
        return walk.face(mc,pos.getX()+c.x,pos.getY()+c.y,pos.getZ()+c.z);
    }
    private void use(Minecraft mc,BlockPos pos){
        if(!mc.player.getMainHandItem().isEmpty()&&!(guard!=null&&guard.trial==Trial.FULL&&
                pos.equals(RELIC)&&guard.fillers(mc.player,0)&&mc.player.getMainHandItem().is(Items.FLINT))){
            if(age%10==1)KeyMapping.click(mc.options.keyHotbarSlots[1].getKey());
            return;
        }
        if(!look(mc,pos)||!mc.player.onGround()||!(mc.hitResult instanceof BlockHitResult hit)||
                hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(pos))return;
        log("VAULT_USE index="+(++clicks)+" step="+step+(guard==null?"":"/"+guard.trial)+" at="+pos+" face="+hit.getDirection()+
                " feet="+mc.player.position());
        KeyMapping.click(mc.options.keyUse.getKey());next();
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(guard!=null&&guard.failure!=null){
            if(guard.trial==Trial.HOLD)mc.options.keyUse.setDown(false);
            throw new IllegalStateException(guard.failure);
        }
        check(++age<2200,"vault timeout "+step+" screen="+mc.screen);
        if(step==Step.SAVE||step==Step.TITLE||step==Step.LOGIN){
            try{reload(mc);}catch(IOException e){throw new UncheckedIOException(e);}
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        check(mc.screen==null,"unexpected vault menu "+mc.screen);
        if(age%200==0)log("VAULT_WAIT step="+step+(guard==null?"":"/"+guard.trial)+" waypoint="+waypoint+" at="+mc.player.position()+
                " hit="+mc.hitResult+" wet="+wet+" west="+first+" dry="+dry+" claimed="+claimed+
                " shortcut="+shortcut+" clicks="+clicks+" rejoined="+reopened);
        switch(step){
            case ROAD->go(mc,ROAD);
            case ENTRY->shot(mc,capture,0,walk.face(mc,739.5,71.9,101.5));
            case DOWN->go(mc,DOWN);
            case WET->shot(mc,capture,1,walk.face(mc,741.5,59.7,120)&&wet&&wetRoom(mc.level,false));
            case WEST_USE->{if(guard!=null)guard.drive(mc,capture);else use(mc,WEST);}
            case FIRST->shot(mc,capture,2,look(mc,WEST)&&first&&wetRoom(mc.level,true));
            case RIM->go(mc,RIM);
            case EAST_USE->use(mc,EAST);
            case SECOND->shot(mc,capture,3,walk.face(mc,741.5,61,125)&&dry&&openRoom(mc.level,false));
            case ALTAR->approach(mc,capture);
            case TAKE->use(mc,RELIC);
            case REWARD->shot(mc,capture,4,look(mc,RELIC)&&claimed&&hasSword(mc.player)&&age>=12);
            case LATCH->{if(watch.depart(mc,walk,capture))go(mc,LATCH);}
            case OPEN->use(mc,RETURN);
            case EXIT->{
                if(shortcut&&openRoom(mc.level,true)&&walk.go(mc,747.5,118.5,.27))
                    shot(mc,capture,5,walk.face(mc,745.5,61.2,118.5)&&hasSword(mc.player));
            }
            case OUT->go(mc,OUT);
            case BACK->{if(reopened)go(mc,BACK);}
            case RETRY->{if(watch.revisit(mc,walk,capture))use(mc,RELIC);}
            case REJOIN->shot(mc,capture,6,look(mc,RELIC)&&retried&&hasSword(mc.player)&&openRoom(mc.level,true));
            case DONE->{return age>=6;}
            default->throw new IllegalStateException("unexpected reload state");
        }
        // Only ease off the test driver's forward key when several walking
        // inputs are still ahead of the local server. Keep every END sample
        // and the original bounds, including any motion while coasting.
        if(watch.response==null&&mc.options.keyUp.isDown()&&mc.player.onGround()){
            Vec3 end=last;
            double lead=mc.player.position().subtract(end).horizontalDistance();
            if(lead>.75){
                mc.options.keyUp.setDown(false);
                mc.options.keyJump.setDown(false);
                if(++coastTicks<=5||coastTicks%40==0)
                    log("VAULT_COAST ticks="+coastTicks+" step="+step+" lead="+lead+
                            " client="+mc.player.position()+" server="+end);
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        host(p,true);
        check(step==Step.DONE&&!pending&&clicks==(guard==null?5:8)&&wet&&first&&dry&&claimed&&shortcut&&crossed&&exited&&
                reopened&&returned&&retried&&distance>155&&hasSword(p)&&inventory.equals(p.getInventory().save(new ListTag()))&&
                openRoom(p.serverLevel(),true),"incomplete vault walk "+distance);
        watch.verify(p,guard==null?3:5);
        if(guard!=null){guard.verify(p);return;}
        log((watch.duel?"REGIONAL_VAULT_WATCH_OK":"REGIONAL_VAULT_OK")+" wet=true dry=true claimed=true shortcut=true rejoin=true swords=1 clicks=5"+
                " retry=true walked="+distance+" feet="+last);
    }

    // Only the reverse route owns a full-pack fixture and lever listeners.
    private enum Trial { RIM,EAST,HOLD,FIRST,BACK,WEST,LOW,REOPEN,HIGH,SURFACE,LAND,REENTER,AT_WEST,
        RECLOSE,SECOND,CROSS,ALTAR,
        PACK,FULL,REFUSED,TAKE,PAID }
    private final class Reverse {
        private static final String MARK="crownatlas:qa_vault_guard";
        private final double[][] back={{738.5,122.5},{738.5,118.5},{739.5,118.5}};
        private final List<BlockPos> targets=List.of(EAST,WEST,WEST,WEST,RELIC,RELIC,RETURN,RELIC);
        private final int[] revision={0,1,2,3,4,4,5,6,6};
        private final Consumer<InteractionKeyMappingTriggered> held=this::key;
        private final Consumer<RightClickBlock> before=e->packet(e,false);
        private final Consumer<RightClickBlock> result=e->packet(e,true);
        private final Consumer<ClientChatReceivedEvent.System> feedback=this::message;
        private volatile Trial trial=Trial.RIM;
        private volatile int received,handled,notices;
        private volatile boolean drained,reflood,armed,packed,space;
        private volatile boolean probing,windup,escaped;
        private boolean recalled;
        private int body=-1,quiet;
        private long edge=-1;
        private volatile boolean dryExit,dryReturn;
        private int upRows,downRows;
        private volatile String failure;
        private int delay,presses,canceled;
        private RightClickBlock seen;
        private long lastTick=-1;

        Reverse(){
            var bus=MinecraftForge.EVENT_BUS;
            bus.addListener(EventPriority.LOWEST,true,InteractionKeyMappingTriggered.class,held);
            bus.addListener(EventPriority.HIGHEST,false,RightClickBlock.class,before);
            bus.addListener(EventPriority.LOWEST,true,RightClickBlock.class,result);
            bus.addListener(EventPriority.LOWEST,false,ClientChatReceivedEvent.System.class,feedback);
        }
        void close(){
            var bus=MinecraftForge.EVENT_BUS;
            bus.unregister(held);bus.unregister(before);bus.unregister(result);bus.unregister(feedback);
        }
        // Forge posts the real use input before this driver's client END tick.
        // The first press and four automatic repeats all aim at the east lever.
        private void key(InteractionKeyMappingTriggered e){
            if(trial!=Trial.HOLD||!e.isUseItem())return;
            var mc=Minecraft.getInstance();
            boolean repeat=age!=0;
            log("VAULT_GUARD_KEY tick="+(age+1)+" canceled="+e.isCanceled()+" swing="+e.shouldSwingHand());
            if(e.getHand()!=InteractionHand.MAIN_HAND||e.getKeyMapping()!=mc.options.keyUse||
                    !mc.options.keyUse.isDown()||!(mc.hitResult instanceof BlockHitResult hit)||
                    hit.getType()!=HitResult.Type.BLOCK||!EAST.equals(hit.getBlockPos())||
                    age!=4*(presses+canceled)||e.isCanceled()!=repeat||repeat&&e.shouldSwingHand()){
                failure="unexpected east lever input at "+(age+1);return;
            }
            if(e.isCanceled())canceled++;else presses++;
        }
        private void hold(Minecraft mc){
            if(age<=17){
                check(mc.options.keyUse.isDown(),"east lever released early");
                if(age==17)mc.options.keyUse.setDown(false);
                return;
            }
            check(!mc.options.keyUse.isDown()&&presses==1&&canceled==4,"unverified held use");
            if(!first||!eastOnly(mc.level))return;
            check(clicks==1&&received==1&&handled==1,"duplicate held lever request");
            log("VAULT_GUARD_HOLD ticks=17 presses="+presses+" canceled="+canceled+
                    " requests="+received+" handled="+handled+" released=true");
            next();
        }
        // One server-side event object must travel through the production HIGH
        // handler. A client click, an off-hand attempt or a timer cannot count.
        private void packet(RightClickBlock e,boolean end){
            if(!(e.getEntity() instanceof ServerPlayer p)||e.getHand()!=InteractionHand.MAIN_HAND||
                    !owner.equals(p.getUUID())||!targets.contains(e.getPos()))return;
            try{
                int n=handled+1;
                host(p,n==8);
                var l=p.serverLevel();
                check(n<=targets.size()&&n==clicks&&e.getLevel()==l&&targets.get(n-1).equals(e.getPos())&&
                        p.distanceToSqr(Vec3.atCenterOf(e.getPos()))<25,"unexpected main-hand event");
                var s=ReedChamberData.get(l).snapshot();
                int expected=revision[end?n:n-1];
                check(s!=null&&s.revision()==expected&&s.doorOpen()==(expected>=6)&&
                        s.lowWater()==(expected==2||expected>=4),"wrong revision, door or water");
                var saved=p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
                if(expected<5){
                    check(s.claimant()==null&&s.receipt()==0&&!saved.contains(ReedChamberData.MARK),
                            "premature world or player receipt");
                }else{
                    var stamp=saved.getCompound(ReedChamberData.MARK);
                    check(owner.equals(s.claimant())&&s.receipt()==5&&stamp.getLong("receipt")==5&&
                            owner.equals(stamp.getUUID("owner"))&&hasSword(p),"lost or duplicate sword receipt");
                }
                if(n==4)check(dryExit&&dryReturn,"redrained before high-water round trip");
                if(n==5)check(fillers(p,0)&&p.getInventory().getFreeSlot()<0,"not actually full");
                if(n==6&&!end)check(fillers(p,1)&&p.getInventory().getFreeSlot()==0,"not one free slot");
                if(n==8)check(inventory.equals(p.getInventory().save(new ListTag())),"changed retry inventory");
                if(!end){
                    check(!e.isCanceled()&&seen==null&&received==handled&&l.getGameTime()>lastTick,"duplicate packet");
                    lastTick=l.getGameTime();seen=e;received=n;
                }else{
                    check(e==seen&&e.isCanceled()&&e.getCancellationResult()==InteractionResult.SUCCESS,
                            "production did not consume this event");
                    seen=null;handled=n;
                }
                log("VAULT_GUARD_"+(end?"HANDLED":"REQUEST")+" index="+n+" t="+l.getGameTime()+
                        " target="+e.getPos()+" revision="+s.revision()+" receipt="+s.receipt()+
                        " free="+p.getInventory().getFreeSlot()+" swords="+p.getInventory().countItem(Items.IRON_SWORD));
            }catch(AssertionError|RuntimeException bad){failure=bad.toString();}
        }
        private void message(ClientChatReceivedEvent.System e){
            if(!e.isOverlay()||!(e.getMessage().getContents() instanceof TranslatableContents text))return;
            int expected=switch(text.getKey()){
                case "journey.crownatlas.reed.full"->5;
                case "journey.crownatlas.reed.taken"->6;
                case "journey.crownatlas.reed.empty"->8;
                default->0;
            };
            if(expected==0)return;
            if(clicks!=expected||notices!=(expected==5?0:expected==6?5:6))failure="unmatched notice "+text.getKey();
            notices=expected;
            log("VAULT_GUARD_NOTICE index="+expected+" key="+text.getKey());
        }
        private boolean fillers(Player p,int start){
            var bag=p.getInventory();
            if(bag.items.size()!=36||bag.countItem(Items.FLINT)!=36-start||
                    !p.getOffhandItem().isEmpty()||!p.containerMenu.getCarried().isEmpty())return false;
            for(int i=start;i<36;i++){
                var stack=bag.getItem(i);
                if(!stack.is(Items.FLINT)||stack.getCount()!=1||stack.getTag()==null||
                        !stack.getTag().getString(MARK).equals(token+" "+i))return false;
            }
            return true;
        }
        private void authorize(ServerPlayer p){
            host(p,false);
            try{
                var home=save.getParent().getParent();
                check(armed&&scratch.matches("AtlasQA-[a-f0-9-]{36}")&&
                        home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                        home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())&&
                        save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())&&
                        Files.notExists(marker,LinkOption.NOFOLLOW_LINKS)&&p.containerMenu==p.inventoryMenu&&
                        p.containerMenu.getCarried().isEmpty()&&p.distanceToSqr(Vec3.atCenterOf(RELIC))<16&&
                        p.onGround()&&p.getInventory().items.size()==36&&p.getInventory().selected==0,
                        "unsafe disposable inventory");
            }catch(IOException e){throw new UncheckedIOException(e);}
        }
        private void sync(ServerPlayer p){
            p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
        }
        private boolean eastOnly(Level l){
            return lever(l,WEST,false)&&lever(l,EAST,true)&&lever(l,RETURN,false)&&
                    all(l,WATER,Blocks.WATER)&&all(l,GATE,Blocks.WAXED_OXIDIZED_CUT_COPPER)&&
                    all(l,SHORTCUT,Blocks.WAXED_OXIDIZED_CUT_COPPER);
        }
        // After the westward photo, bring up a real attack and back out
        // facing it. Do not turn the camera 180 degrees inside the windup.
        private void withdraw(Minecraft mc){
            probing=true;
            // Aim at the guard, not at the spot underfoot. Coasting past a
            // short waypoint must not turn the camera away from his sword.
            if(!windup){walk.go(mc,737.5,126.5,2.30);return;}
            walk.face(mc,737.5,61.25,126.5);
            mc.options.keyDown.setDown(mc.player.getX()<741.32);
        }
        private void observeWest(ServerPlayer p){
            var l=p.serverLevel();
            var id=ReedWatch.id(l);
            var bodies=l.getEntitiesOfClass(RoadFighter.class,new net.minecraft.world.phys.AABB(736,59,115,751,66,131));
            var room=ReedChamberData.get(l).snapshot();
            check(trial==Trial.ALTAR&&handled==4&&room!=null&&room.revision()==4&&room.receipt()==0&&
                    room.lowWater()&&!room.doorOpen()&&p.getInventory().isEmpty()&&p.getX()>=737&&
                    p.getZ()>=125&&p.getZ()<128&&abs(p.getY()-60)<.1&&bodies.size()==1,"left unarmed probe");
            var f=bodies.get(0);
            if(body==-1)body=f.getId();
            check(l.getEntity(id)==f&&body==f.getId()&&owner.equals(f.owner())&&f.slot()==3&&f.isAlive()&&
                    f.getMainHandItem().is(Items.STONE_SWORD)&&f.getHealth()==20&&ReedWatch.health(l)==20&&
                    f.getX()<741&&!f.swinging,"guard changed, struck or pursued across the aisle");
            long t=l.getGameTime();
            if(!windup){
                if(p.getX()>=740||f.pose()!=cn.crownatlas.combat.Duelist.Pose.WINDUP)return;
                check(p.hasLineOfSight(f)&&f.hasLineOfSight(p),"unseen windup");
                log("VAULT_GUARD_WINDUP id="+id+" t="+t+" span="+f.windupTicks()+" guard="+f.position()+" feet="+last);
                windup=true;
            }
            if(edge<0){
                if(p.getX()<741)return;
                edge=t;
                log("VAULT_GUARD_RETREAT id="+id+" t="+t+" guard="+f.position()+" feet="+last);
            }
            if(f.retreating())recalled=true;
            if(t<=edge)return; // Level END can run after the player's crossing tick.
            check(p.getX()>=741&&f.pose()==cn.crownatlas.combat.Duelist.Pose.OPEN,"pursuit outside challenge");
            if(++quiet<41||f.retreating()||f.distanceToSqr(737.5,60,126.5)>.16)return;
            check(recalled,"no order to disengage");
            log("VAULT_GUARD_CLEAR id="+id+" t="+t+" quiet="+quiet+" recalled=true hp=20 guard="+f.position()+" feet="+last);
            escaped=true;
        }
        // Walk the same stair twice before the next lever click. Count the
        // eleven distinct stair rows under the server's measured path, not
        // the camera's aim or the number of client key presses.
        private void highWaterWalk(ServerPlayer p){
            var l=p.serverLevel();
            var s=ReedChamberData.get(l).snapshot();
            check(s!=null&&s.revision()==3&&!s.lowWater()&&!s.doorOpen()&&s.receipt()==0&&
                    s.claimant()==null&&!claimed&&!shortcut&&p.getInventory().isEmpty()&&eastOnly(l)&&
                    !p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains(ReedChamberData.MARK),
                    "high-water walk changed the room or inventory");
            int row=p.blockPosition().getZ()-105;
            if(row>=0&&row<11){
                int x=p.blockPosition().getX();
                check(x>=738&&x<=740&&l.getBlockState(new BlockPos(x,70-row,105+row))
                        .is(Blocks.STONE_BRICK_STAIRS),"left the dry vault stair");
                if(dryExit)downRows|=1<<row;else upRows|=1<<row;
            }
            if(!p.onGround()||abs(last.x-739.5)>.45)return;
            if(!dryExit&&abs(last.z-95.5)<.45&&abs(last.y-71)<.05){
                host(p,false);
                check(clicks==3&&upRows==0x7ff&&l.getBlockState(p.blockPosition().below()).is(Blocks.PACKED_MUD),
                        "incomplete high-water ascent");
                log("VAULT_GUARD_DRY_EXIT dryExit=true wet=true gate=closed shortcut=false claimed=false"+
                        " revision=3 receipt=0 clicks=3 stairs="+Integer.bitCount(upRows)+" feet="+last);
                dryExit=true;
            }else if(dryExit&&abs(last.z-118.5)<.45&&abs(last.y-60)<.05){
                host(p,false);
                check(clicks==3&&downRows==0x7ff,"incomplete high-water descent");
                log("VAULT_GUARD_DRY_RETURN dryReturn=true wet=true revision=3 clicks=3 stairs="+
                        Integer.bitCount(downRows)+" feet="+last);
                dryReturn=true;
            }
        }
        void sample(ServerPlayer p){
            var l=p.serverLevel();
            if(handled==1&&!first&&eastOnly(l)){
                first=true;log("VAULT_GUARD_EAST wet=true gate=closed");
            }
            if(handled==2&&first&&!drained&&openRoom(l,false)){
                drained=true;log("VAULT_GUARD_WEST dry=true gate=open");
            }
            if(handled==3&&drained&&!reflood&&eastOnly(l)){
                reflood=true;log("VAULT_GUARD_REFLOOD wet=true gate=closed");
            }
            if(handled==3&&reflood&&!dryReturn)highWaterWalk(p);
            if(handled==4&&reflood&&!dry&&openRoom(l,false)){
                dry=true;log("VAULT_GUARD_REDRAIN dry=true gate=open");
            }
            var bag=p.getInventory();
            if(armed&&!packed){
                authorize(p);
                check(dry&&handled==4&&bag.isEmpty()&&openRoom(l,false),"nonempty test inventory");
                for(int i=0;i<36;i++){
                    var piece=new ItemStack(Items.FLINT);
                    piece.getOrCreateTag().putString(MARK,token+" "+i);
                    bag.setItem(i,piece);
                }
                sync(p);check(fillers(p,0),"fixture not complete");
                log("VAULT_GUARD_PACK localQA=true original=0 flint=36 world="+scratch);
                packed=true;
            }
            if(handled==5&&notices==5&&!space&&++delay>=8){
                authorize(p);
                check(fillers(p,0)&&bag.getFreeSlot()<0&&ReedChamberData.get(l).snapshot().receipt()==0,
                        "full pack spent or changed");
                bag.setItem(0,ItemStack.EMPTY);sync(p);
                log("VAULT_GUARD_FULL refused=true receipt=0 freed=1 remaining=35");
                space=true;
            }
            if(handled==6&&notices==6&&!claimed){
                authorize(p);
                check(space&&hasSword(p)&&fillers(p,1),"one slot retry changed the wrong stacks");
                for(int i=1;i<36;i++)bag.setItem(i,ItemStack.EMPTY);
                sync(p);inventory=bag.save(new ListTag());
                check(inventory.size()==1&&hasSword(p),"leftover fixture");
                log("VAULT_GUARD_REWARD id=reed_warden swords=1 receipt=5 remaining=0");
                claimed=true;
            }
        }
        void drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
            switch(trial){
                case RIM->go(mc,RIM);
                case EAST->{
                    use(mc,EAST);
                    if(trial==Trial.HOLD)mc.options.keyUse.setDown(true);
                }
                case HOLD->hold(mc);
                case FIRST->shot(mc,capture,2,first&&eastOnly(mc.level)&&look(mc,EAST));
                case BACK->go(mc,back);
                case WEST->use(mc,WEST);
                case LOW->{if(age>=8&&drained&&openRoom(mc.level,false))next();}
                case REOPEN->use(mc,WEST);
                case HIGH->{if(age>=8&&reflood&&eastOnly(mc.level))next();}
                case SURFACE->go(mc,OUT);
                case LAND->shot(mc,capture,DRY_EXIT,dryExit&&mc.player.onGround()&&eastOnly(mc.level)&&
                        walk.face(mc,739.5,71.9,101.5));
                case REENTER->go(mc,DOWN);
                case AT_WEST->{if(dryReturn&&eastOnly(mc.level)&&look(mc,WEST))next();}
                case RECLOSE->use(mc,WEST);
                case SECOND->shot(mc,capture,3,dry&&openRoom(mc.level,false)&&walk.face(mc,741.5,61,125));
                case CROSS->go(mc,RIM);
                case ALTAR->{
                    if(watch.seen&&!escaped)withdraw(mc);
                    else {mc.options.keyDown.setDown(false);approach(mc,capture);}
                }
                case PACK->{
                    var p=mc.player;
                    if(!armed&&age>=12&&p.onGround()&&p.getDeltaMovement().horizontalDistance()<.005&&look(mc,RELIC)){
                        try{identify(mc,false);}catch(IOException e){throw new UncheckedIOException(e);}
                        check(mc.isLocalServer()&&mc.getCurrentServer()==null&&mc.getSingleplayerServer()!=null&&
                                mc.getSingleplayerServer().getRunningThread()==original&&owner.equals(p.getUUID())&&
                                p.getInventory().isEmpty()&&p.getInventory().selected==0,"wrong guard client");
                        armed=true;
                    }
                    if(packed&&fillers(p,0)&&p.getMainHandItem().is(Items.FLINT))next();
                }
                case FULL->use(mc,RELIC);
                case REFUSED->{if(space&&fillers(mc.player,1)&&mc.player.getMainHandItem().isEmpty())next();}
                case TAKE->use(mc,RELIC);
                case PAID->{
                    if(claimed&&hasSword(mc.player)&&mc.player.getInventory().countItem(Items.FLINT)==0){
                        age=0;step=Step.REWARD;
                    }
                }
            }
        }
        void verify(ServerPlayer p){
            close();
            var s=ReedChamberData.get(p.serverLevel()).snapshot();
            check(failure==null&&escaped&&received==8&&handled==8&&notices==8&&drained&&reflood&&dryExit&&dryReturn&&space&&
                    p.getInventory().countItem(Items.FLINT)==0&&s.revision()==6&&s.receipt()==5&&
                    owner.equals(s.claimant())&&s.doorOpen()&&s.lowWater(),"incomplete vault countertest "+failure);
            log("REGIONAL_VAULT_GUARD_OK wet=true dry=true claimed=true shortcut=true rejoin=true swords=1 clicks=8"+
                    " retry=true handled="+handled+" full=true reverse=true reflood=true receipt=5 revision=6 dryExit=true dryReturn=true"+
                    " walked="+distance+" feet="+last);
        }
    }
}
