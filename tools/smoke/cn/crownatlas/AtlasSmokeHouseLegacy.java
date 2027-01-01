package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import net.minecraftforge.eventbus.api.EventPriority;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.HouseSite.*;

/** Simulated pre-deed home in an empty, marked disposable survival world.
 * All fixture writes precede the first logout. Both visits after that use
 * normal keys, vanilla menus and the real server's storage and repair rules. */
final class AtlasSmokeHouseLegacy implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_legacy_door","regional_legacy_pair",
            "regional_legacy_repair","regional_legacy_return","regional_legacy_again");
    private static final BlockPos SOUTH=CHEST.south(),RUG=new BlockPos(-16,83,46);
    private static final double[][] ROAD={{.5,47.5},{-10.15,47.5}};
    private static final double[][] ENTER={{-15.5,47.5},{-17.5,47.5},{-17.5,43.1}};
    private static final double[][] FIRE={{-17.5,49.5}},FRONT={{-17.5,47.5},{-15.5,47.5}};
    private static final double[][] RETURN={{-17.5,47.5},{-17.5,43.1}};
    private enum Step { ROAD,MARK,BEFORE,SAVE,TITLE,LOGIN,LOADED,POST,UNSOLD,ENTER,
        NORTH,FIRST,SOUTH,SECOND,FIRE,STOVE,HEARTH,FRONT,DOOR,REPAIRED,POST_AGAIN,REFUSED,
        RETURN,STORE,PUT,FINISH,CHECK,AGAIN,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final ItemStack north,south;
    private final Consumer<RightClickBlock> witness=this::request;
    private volatile Thread server;
    private volatile Step step=Step.ROAD;
    private volatile boolean prepared,stove,doorFixed,returned;
    private volatile Vec3 parked;
    private volatile int requests,menus,taken,joins;
    private volatile BlockPos target;
    private volatile boolean denied,badOffer;
    private Vec3 last;
    private ListTag savedBag;
    private int still,action,slotA=-1,slotB=-1,age,waypoint,issued,loads;
    private double distance;
    private boolean accepted;
    private ChestMenu current;

    AtlasSmokeHouseLegacy(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        server=p.serverLevel().getServer().getRunningThread();
        marker=save.resolve(".atlas-house-legacy");
        token=scratch+" "+owner+" "+UUID.randomUUID();
        north=tag(Items.PAPER);south=tag(Items.FLINT);
        last=p.position();host(p);
        check(FirstStop.MAIN.feet().equals(p.blockPosition())&&p.getInventory().isEmpty()&&
                p.getInventory().selected==0,"unexpected legacy origin");
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,true,RightClickBlock.class,witness);
    }
    @Override public List<String> frames(){return SHOTS;}
    private ItemStack tag(Item type){
        var item=new ItemStack(type);
        item.getOrCreateTag().putString("crownatlas:legacy_qa",token);
        return item;
    }
    private void host(ServerPlayer p){
        var l=p.serverLevel();var s=l.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&s.getRunningThread()==server&&
                s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1&&l==s.overworld()&&
                s.getWorldData().getLevelName().equals(scratch)&&l.getSeed()==seed&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                l.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.MAIN&&
                owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                l.getDifficulty()==Difficulty.NORMAL&&RoadCamp.single(l),"wrong house host");
    }
    private static ChestBlockEntity half(ServerLevel l,BlockPos pos){
        check(l.isPositionEntityTicking(pos)&&l.getBlockEntity(pos) instanceof ChestBlockEntity,
                "missing chest "+pos);
        return (ChestBlockEntity)l.getBlockEntity(pos);
    }
    private boolean pair(ServerLevel l){
        var a=l.getBlockState(CHEST);var b=l.getBlockState(SOUTH);
        return a.is(Blocks.CHEST)&&b.is(Blocks.CHEST)&&a.getValue(ChestBlock.FACING)==Direction.EAST&&
                b.getValue(ChestBlock.FACING)==Direction.EAST&&a.getValue(ChestBlock.TYPE)==ChestType.LEFT&&
                b.getValue(ChestBlock.TYPE)==ChestType.RIGHT&&l.getBlockState(RUG).is(Blocks.BLUE_CARPET);
    }
    private boolean intact(ServerLevel l){
        return pair(l)&&ItemStack.matches(half(l,CHEST).getItem(0),north)&&
                ItemStack.matches(half(l,SOUTH).getItem(0),south);
    }
    private static boolean entrance(ServerLevel l){
        var lo=l.getBlockState(door());var hi=l.getBlockState(door().above());
        return lo.is(Blocks.SPRUCE_DOOR)&&hi.is(Blocks.SPRUCE_DOOR)&&
                lo.getValue(DoorBlock.HALF)==DoubleBlockHalf.LOWER&&hi.getValue(DoorBlock.HALF)==DoubleBlockHalf.UPPER&&
                lo.getValue(DoorBlock.FACING)==Direction.EAST&&hi.getValue(DoorBlock.FACING)==Direction.EAST;
    }
    // Substitute one observed state in memory. These checks run before the
    // real double-chest fixture and make no writes, even in the scratch world.
    private static boolean survey(ServerLevel level,BlockPos at,BlockState replacement){
        return HouseSurvey.original(pos->pos.equals(at)?replacement:level.getBlockState(pos));
    }
    private static void survey(ServerLevel level){
        var stair=new BlockPos(-21,83,51);
        var candle=new BlockPos(-20,84,52);
        var slab=candle.below();
        var air=Blocks.AIR.defaultBlockState();
        check(HouseSurvey.original(level)
                &&!survey(level,door(),air)&&!survey(level,door().above(),air)&&!survey(level,STOVE,air)
                &&!survey(level,SOUTH,level.getBlockState(CHEST))
                &&!survey(level,RUG,Blocks.BLUE_CARPET.defaultBlockState())
                &&!survey(level,stair,level.getBlockState(stair).setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.SOUTH))
                &&!survey(level,candle,level.getBlockState(candle).setValue(BlockStateProperties.CANDLES,3))
                &&!survey(level,slab,level.getBlockState(slab).cycle(BlockStateProperties.SLAB_TYPE))
                &&survey(level,door(),level.getBlockState(door()).cycle(DoorBlock.OPEN))
                &&survey(level,STOVE,level.getBlockState(STOVE).cycle(BlockStateProperties.LIT))
                &&survey(level,candle,level.getBlockState(candle).cycle(BlockStateProperties.LIT)),
                "sale survey ignored an alteration or rejected ordinary use");
        log("LEGACY_SURVEY fixture=readOnly incompatible=8 ordinary=3");
    }
    private void fixture(ServerPlayer p){
        host(p);
        try{authenticate();}catch(IOException e){throw new UncheckedIOException(e);}
        var l=p.serverLevel();
        var chest=half(l,CHEST);
        var raw=chest.saveWithoutMetadata();
        survey(l);
        check(step==Step.BEFORE&&!prepared&&joins==0&&HouseSite.present(l)&&HouseOffer.local(p)&&
                p.getInventory().isEmpty()&&p.containerMenu==p.inventoryMenu&&p.inventoryMenu.getCarried().isEmpty()&&
                !raw.contains("LootTable")&&!raw.contains("Lock")&&chest.isEmpty()&&
                l.getBlockState(CHEST).getValue(ChestBlock.FACING)==Direction.EAST&&
                l.getBlockState(SOUTH).isAir()&&l.getBlockState(SOUTH.above()).isAir()&&
                l.getBlockState(RUG).is(Blocks.BROWN_CARPET)&&
                l.getBlockEntity(STOVE) instanceof FurnaceBlockEntity furnace&&furnace.isEmpty(),
                "unsafe old-home fixture");
        // Both halves face east. Suppress neighbour updates only for this
        // one pre-save fixture; never break a pre-existing inventory.
        int flags=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
        var state=l.getBlockState(CHEST);
        check(l.setBlock(SOUTH,state.setValue(ChestBlock.TYPE,ChestType.RIGHT),flags)&&
                l.setBlock(CHEST,state.setValue(ChestBlock.TYPE,ChestType.LEFT),flags)&&
                l.setBlock(door().above(),Blocks.AIR.defaultBlockState(),flags)&&
                l.setBlock(door(),Blocks.AIR.defaultBlockState(),flags)&&
                l.setBlock(STOVE,Blocks.AIR.defaultBlockState(),flags)&&
                l.setBlock(RUG,Blocks.BLUE_CARPET.defaultBlockState(),flags),"legacy fixture incomplete");
        chest.setItem(0,north.copy());half(l,SOUTH).setItem(0,south.copy());
        chest.setChanged();half(l,SOUTH).setChanged();
        p.getInventory().setItem(1,new ItemStack(Items.FURNACE));
        p.getInventory().setItem(2,new ItemStack(Items.SPRUCE_DOOR));
        p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
        check(intact(l)&&!HouseSite.present(l),"fixture did not conflict");
        log("LEGACY_FIXTURE localQA=true sold=false silver=6 pair=east paper=1 flint=1 door=missing stove=missing"+
                " carpet=blue supplies=furnace,door world="+scratch);
        prepared=true;
    }
    private void request(RightClickBlock e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!owner.equals(p.getUUID())||
                e.getHand()!=InteractionHand.MAIN_HAND||!e.getPos().equals(target))return;
        boolean sale=HouseOffer.local(p);
        log("LEGACY_USE n="+(requests+1)+" pos="+target+" cancelled="+e.isCanceled()+" offer="+sale);
        if(sale)badOffer=true;
        denied=e.isCanceled();target=null;requests++;
    }
    private static int count(Container c,ItemStack marker){
        int count=0;
        for(int i=0;i<c.getContainerSize();i++)if(ItemStack.matches(marker,c.getItem(i)))count++;
        return count;
    }
    private static int total(ServerPlayer p,ItemStack key){
        var l=p.serverLevel();
        return count(half(l,CHEST),key)+count(half(l,SOUTH),key)+count(p.getInventory(),key)+
                (ItemStack.matches(key,p.containerMenu.getCarried())?1:0);
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(phase==Step.TITLE||phase==Step.LOGIN||p.isRemoved())return;
        var l=p.serverLevel();var book=VoyageBook.get(l);
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&
                !p.isInWall()&&!book.locked()&&!book.house.sold()&&book.coins(owner)==6,
                "unexpected legacy sale, payment or player");
        var delta=p.position().subtract(last);
        check(delta.lengthSqr()<4,"legacy jump "+last+" -> "+p.position());
        distance+=delta.horizontalDistance();last=p.position();
        if(!prepared){
            if(phase==Step.BEFORE)fixture(p);
            return;
        }
        if(phase==Step.LOADED&&!l.isPositionEntityTicking(CHEST))return;
        check(pair(l)&&!HouseSite.present(l)&&total(p,north)==1&&total(p,south)==1,
                "lost, changed or duplicated legacy contents at "+phase);
        if(p.containerMenu instanceof ChestMenu c){
            if(c!=current){
                check(c.getRowCount()==6&&c.getContainer() instanceof CompoundContainer both&&
                        both.contains(half(l,CHEST))&&both.contains(half(l,SOUTH)),"wrong double chest");
                current=c;menus++;
                log("LEGACY_MENU n="+menus+" id="+c.containerId+" rows=6");
            }
            if(c.getCarried().isEmpty()){
                int markers=count(p.getInventory(),north)+count(p.getInventory(),south);
                if(markers>taken){taken=markers;log("LEGACY_TAKE count="+taken);}
                if(phase==Step.PUT&&taken==2&&markers==0&&intact(l))returned=true;
            }
        }else{
            current=null;
            check(p.containerMenu==p.inventoryMenu,"unexpected legacy menu");
        }
        stove=HouseStorage.intact(l,STOVE);
        doorFixed=entrance(l);
        if(phase==Step.SAVE&&parked==null){
            still=p.onGround()&&current==null&&delta.lengthSqr()<.00004?still+1:0;
            if(still>=10){
                host(p);
                check(intact(l)&&p.inventoryMenu.getCarried().isEmpty()&&
                        (joins==0?!doorFixed&&!stove:doorFixed&&stove&&returned),"unsafe legacy save");
                savedBag=p.getInventory().save(new ListTag());
                parked=last;
            }
        }
        if(phase==Step.LOADED&&parked!=null){
            host(p);
            check(parked.distanceToSqr(last)<.04&&savedBag.equals(p.getInventory().save(new ListTag()))&&
                    intact(l)&&(joins==0?l.getBlockState(STOVE).isAir()&&l.getBlockState(door()).isAir()&&
                    l.getBlockState(door().above()).isAir():stove&&doorFixed),"changed legacy reload");
            log("LEGACY_LOGIN n="+(joins+1)+" pair=true paper=1 flint=1 door="+doorFixed+" stove="+stove+
                    " sold=false silver=6 feet="+last);
            parked=null;joins++;
        }
    }

    private void authenticate()throws IOException{
        var home=save.getParent().getParent();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.resolve("saves").resolve(scratch).equals(save)&&
                save.equals(save.toRealPath())&&Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&
                marker.equals(marker.toRealPath())&&Files.size(marker)==token.length()&&
                Files.readString(marker).equals(token),"wrong house QA marker");
    }
    private void identify(Minecraft mc,boolean marked)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())&&
                home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())&&
                save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong house scratch folder");
        if(marked)authenticate();
    }
    private void reload(Minecraft mc)throws IOException{
        var s=mc.getSingleplayerServer();
        if(step==Step.SAVE){
            if(parked==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||!mc.player.onGround())return;
            check(s!=null&&s.getRunningThread()==server&&mc.level!=null&&mc.isLocalServer()&&
                    mc.getCurrentServer()==null&&parked.distanceToSqr(mc.player.position())<.04,"wrong house logout");
            identify(mc,true);
            next();mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        }else if(step==Step.TITLE){
            if(age<15||server.isAlive()||s!=null||mc.level!=null||mc.player!=null||mc.getOverlay()!=null)return;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"missing house title screen");
            identify(mc,true);
            try(var paths=Files.walk(save)){
                for(var file:(Iterable<Path>)paths::iterator)check(file.equals(file.toRealPath())&&
                        (Files.isDirectory(file,LinkOption.NOFOLLOW_LINKS)||Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)),
                        "redirected house path");
            }
            check(Files.isRegularFile(save.resolve("session.lock"),LinkOption.NOFOLLOW_LINKS)&&
                    !DirectoryLock.isLocked(save),"house still saving");
            var world=NbtIo.readCompressed(save.resolve("level.dat").toFile()).getCompound("Data");
            var player=world.getCompound("Player");var pos=player.getList("Pos",Tag.TAG_DOUBLE);
            check(world.getString("LevelName").equals(scratch)&&world.getCompound("WorldGenSettings").getLong("seed")==seed&&
                    owner.equals(player.getUUID("UUID"))&&player.getFloat("Health")>0&&pos.size()==3&&
                    parked.distanceToSqr(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2))<.04&&
                    savedBag.equals(player.getList("Inventory",Tag.TAG_COMPOUND)),"wrong house disk state");
            log("LEGACY_DISK n="+(++loads)+" world="+scratch+" supplies="+savedBag.size()+" feet="+parked);
            accepted=false;next();mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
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
            check(s.getRunningThread()!=server&&mc.isLocalServer()&&owner.equals(mc.player.getUUID())&&
                    parked.distanceToSqr(mc.player.position())<.04,"changed house client");
            server=s.getRunningThread();next();
        }
    }

    private void next(){age=waypoint=action=0;step=Step.values()[step.ordinal()+1];}
    private void go(Minecraft mc,double[][] path){
        var to=path[waypoint];
        if(walk.go(mc,to[0],to[1],.26)&&mc.player.onGround()&&++waypoint==path.length)next();
    }
    private boolean look(Minecraft mc,BlockPos pos){
        var shape=mc.level.getBlockState(pos).getShape(mc.level,pos);
        if(shape.isEmpty())return false;
        var c=shape.bounds().getCenter();
        return walk.face(mc,pos.getX()+c.x,pos.getY()+c.y,pos.getZ()+c.z)&&mc.player.onGround()&&
                mc.hitResult instanceof BlockHitResult hit&&hit.getType()==HitResult.Type.BLOCK&&
                pos.equals(hit.getBlockPos());
    }
    private void slot(ContainerScreen screen,int index){
        var slot=screen.getMenu().getSlot(index);
        int x=screen.getGuiLeft()+slot.x+8,y=screen.getGuiTop()+slot.y+8;
        check(x>=0&&x<screen.width&&y>=0&&y<screen.height&&screen.mouseClicked(x,y,0),"chest slot "+index);
        screen.mouseReleased(x,y,0);
    }
    private void use(Minecraft mc,BlockPos pos,int hotbar){
        if(mc.player.getInventory().selected!=hotbar){
            if(age%5==1)KeyMapping.click(mc.options.keyHotbarSlots[hotbar].getKey());
            return;
        }
        if(age<7||mc.screen!=null||!mc.player.onGround())return;
        if(hotbar==0){
            if(!mc.player.getMainHandItem().isEmpty()||!look(mc,pos))return;
        }else if(!mc.player.getMainHandItem().is(hotbar==1?Items.FURNACE:Items.SPRUCE_DOOR)||
                !walk.face(mc,pos.getX()+.5,pos.getY()+1,pos.getZ()+.5)||
                !(mc.hitResult instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK||
                !hit.getBlockPos().equals(pos)||hit.getDirection()!=Direction.UP)return;
        check(target==null&&issued==requests,"previous legacy request unresolved");
        issued++;denied=false;target=pos;
        log("LEGACY_CLICK n="+issued+" step="+step+" target="+pos+" feet="+mc.player.position());
        KeyMapping.click(mc.options.keyUse.getKey());next();
    }
    private static int find(ChestMenu menu,ItemStack item){
        for(int i=0;i<54;i++)if(ItemStack.matches(item,menu.getSlot(i).getItem()))return i;
        throw new IllegalStateException("missing legacy marker "+item.getItem());
    }
    private void cabinet(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(age<10||issued!=requests)return;
        if(denied&&mc.screen==null&&(step==Step.FIRST||step==Step.SECOND)){
            log("LEGACY_DENIED step="+step+" request="+requests);
            next();return; // Keep probing the other half and both repairs before failing.
        }
        check(age<160,"missing legacy chest response "+step+" denied="+denied);
        if(!(mc.screen instanceof ContainerScreen screen))return;
        var m=screen.getMenu();
        check(m.getRowCount()==6&&m.slots.size()==90,"not a double chest");
        if(step==Step.AGAIN){
            check(ItemStack.matches(m.getSlot(slotA).getItem(),north)&&
                    ItemStack.matches(m.getSlot(slotB).getItem(),south)&&m.getCarried().isEmpty()&&
                    mc.player.getInventory().isEmpty(),"wrong final legacy slots");
            if(menus==4&&photo.test(mc,SHOTS.get(4))){screen.onClose();next();}
            return;
        }
        if(step==Step.PUT){
            if(action==4){
                if(returned&&m.getCarried().isEmpty()&&mc.player.getInventory().isEmpty()&&
                        photo.test(mc,SHOTS.get(3))){screen.onClose();next();}
                return;
            }
            int src=action<2?54:55,dst=action<2?slotA:slotB;
            move(screen,src,dst,action<2?north:south);return;
        }
        if(action==0&&step==Step.FIRST){
            slotA=find(m,north);slotB=find(m,south);
            check(slotA/27!=slotB/27,"markers on same side");
            if(!photo.test(mc,SHOTS.get(1)))return;
        }
        if(action==0&&step==Step.SECOND&&slotB<0)slotB=find(m,south);
        int dst=step==Step.FIRST?54:55;
        var item=step==Step.FIRST?north:south;
        if(action<2){move(screen,step==Step.FIRST?slotA:slotB,dst,item);return;}
        if(ItemStack.matches(item,m.getSlot(dst).getItem())&&m.getCarried().isEmpty()&&
                taken>=(step==Step.FIRST||slotA<0?1:2)){screen.onClose();next();}
    }
    private void move(ContainerScreen screen,int from,int to,ItemStack item){
        var menu=screen.getMenu();
        boolean pick=action%2==0;
        if(pick){
            if(!menu.getCarried().isEmpty()||!ItemStack.matches(item,menu.getSlot(from).getItem()))return;
        }else if(!ItemStack.matches(item,menu.getCarried()))return;
        check(!menu.getSlot(to).hasItem(),"occupied legacy destination "+to);
        slot(screen,pick?from:to);action++;age=0;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        walk.stop(mc);mc.options.keyJump.setDown(false);
        check(!badOffer,"legacy conflict offered for sale");
        check(++age<600,"legacy timeout "+step+" client="+issued+" server="+requests+" target="+target);
        try{
            if(step==Step.SAVE||step==Step.TITLE||step==Step.LOGIN){reload(mc);return false;}
            if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
            check(!(mc.screen instanceof HouseOfferClient),"legacy house received a quote "+step);
            if(age%100==0)log("LEGACY_WAIT step="+step+" feet="+mc.player.position()+
                    " screen="+mc.screen+" hit="+mc.hitResult+" requests="+requests+" menus="+menus);
            switch(step){
                case ROAD->{if(age>=16)go(mc,ROAD);}
                case MARK->{
                    if(age<12||!look(mc,sign())||mc.player.getDeltaMovement().horizontalDistance()>.005)break;
                    check(mc.isLocalServer()&&mc.getCurrentServer()==null&&mc.getSingleplayerServer()!=null&&
                            mc.getSingleplayerServer().getRunningThread()==server,"not local legacy world");
                    identify(mc,false);Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
                    identify(mc,true);next();
                }
                case BEFORE->{
                    if(prepared&&mc.level.getBlockState(door()).isAir()&&age>=12&&
                            walk.face(mc,-13,84,47.5)&&photo.test(mc,SHOTS.get(0)))next();
                }
                case LOADED->{
                    if(parked==null&&joins==loads&&age>=8)step=joins==1?Step.POST:Step.CHECK;
                }
                case POST,POST_AGAIN->use(mc,sign(),0);
                case UNSOLD,REFUSED->{
                    if(requests==issued&&age>=18&&mc.screen==null){
                        log("LEGACY_REFUSED repaired="+(step==Step.REFUSED)+" quote=false");
                        next();
                    }
                }
                case ENTER->go(mc,ENTER);
                case NORTH,STORE->use(mc,CHEST,0);
                case SOUTH,CHECK->use(mc,SOUTH,0);
                case FIRST,SECOND,PUT,AGAIN->cabinet(mc,photo);
                case FIRE->go(mc,FIRE);
                case STOVE->use(mc,STOVE.below(),1);
                case HEARTH->{if(requests==issued&&age>=18)next();}
                case FRONT->go(mc,FRONT);
                case DOOR->use(mc,door().below(),2);
                case REPAIRED->{
                    if(requests!=issued||age<20)break;
                    String result=" taken="+taken+" menus="+menus+" stove="+stove+" door="+doorFixed;
                    if(taken!=2||menus!=2||!stove||!doorFixed){
                        log("LEGACY_BLOCKED"+result+" sold=false");
                        throw new IllegalStateException("legacy inventory or repair blocked"+result);
                    }
                    if(look(mc,door())&&photo.test(mc,SHOTS.get(2))){
                        log("LEGACY_REPAIR"+result);next();
                    }
                }
                case RETURN->go(mc,RETURN);
                case FINISH->{if(age>=10&&mc.screen==null)step=Step.SAVE;}
                case DONE->{return age>=12&&mc.screen==null;}
                default->throw new IllegalStateException("invalid legacy step");
            }
            return false;
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    @Override public void verify(ServerPlayer p){
        MinecraftForge.EVENT_BUS.unregister(witness);
        host(p);
        var l=p.serverLevel();var book=VoyageBook.get(l);
        check(step==Step.DONE&&prepared&&joins==2&&loads==2&&issued==8&&requests==8&&menus==4&&
                taken==2&&returned&&distance>50&&intact(l)&&entrance(l)&&HouseStorage.intact(l,STOVE)&&
                !HouseSite.present(l)&&!book.house.sold()&&book.coins(owner)==6&&p.getInventory().isEmpty()&&
                p.containerMenu==p.inventoryMenu&&p.inventoryMenu.getCarried().isEmpty(),"incomplete legacy test");
        log("REGIONAL_HOUSE_LEGACY_OK joins=2 opens=4 taken=2 restored=2 door=east stove=true"+
                " carpet=blue sold=false silver=6 clicks=8 walked="+distance);
    }
}
