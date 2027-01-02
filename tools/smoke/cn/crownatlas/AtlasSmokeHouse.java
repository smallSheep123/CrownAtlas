package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.HouseSite.*;

/** The standard visit covers a single local balance fixture. The earned
 * visit uses only four paid woodland deliveries in a fresh survival world. */
final class AtlasSmokeHouse implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_house_poor","regional_house_offer",
            "regional_house_owned","regional_house_inside","regional_house_stored",
            "regional_house_return","regional_house_reopen");
    private static final BlockPos RUG=new BlockPos(-16,83,46),NEW=RUG.north();
    private static final double[][] ROAD={{.5,47.5},{-10.15,47.5}};
    private static final double[][] CABINET={{-15.5,47.5},{-19.5,47.5},{-19.5,44.5}};
    private enum Step { ROAD,POST,POOR,CREDIT,ASK,OFFER,CANCEL,BID,CONFIRM,PAID,OWNED,
        DOOR,CROSS,INSIDE,LIFT,PICK,LINE,PLACE,PLACED,LIFT_AGAIN,CARRY,HALL,OPEN,TAKE,PUT,
        STORED,SAVE,TITLE,LOGIN,RETURN,REOPEN,FINAL,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final AtlasSmokeHouseEarned earned;
    private final AtlasSmokeHouseDisplay display;
    private final Thread original;
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private volatile Step step=Step.ROAD;
    private volatile boolean credited,cancelled,sold,lifted,placed,collected,stored,rejoined,reopened;
    private volatile Vec3 parked;
    private Vec3 last,atPost;
    private int waitCredit,waitCancel,still;
    private double distance;
    private int age,waypoint,postClicks,finishMining;
    private boolean accepted,confirmed,pressed;

    AtlasSmokeHouse(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,false);
    }
    AtlasSmokeHouse(ServerPlayer p,Path save,String scratch,long seed,boolean natural){
        this(p,save,scratch,seed,natural,null);
    }
    AtlasSmokeHouse(ServerPlayer p,Path save,String scratch,long seed,boolean natural,AtlasSmokeHouseDisplay display){
        check(!natural||display==null,"display fixtures forbidden on earned route");
        this.display=display;
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();original=p.serverLevel().getServer().getRunningThread();
        marker=save.resolve(".atlas-house");
        token=scratch+" "+owner+" "+UUID.randomUUID();
        last=p.position();host(p,false);
        var book=VoyageBook.get(p.serverLevel());
        check(FirstStop.MAIN.feet().equals(p.blockPosition())&&p.getInventory().isEmpty()&&
                !book.locked()&&!book.house.sold()&&book.coins(owner)==6&&HousePurchase.PRICE==30&&
                book.escorts.live(owner)==null,"unexpected house start");
        earned=natural?new AtlasSmokeHouseEarned(p):null;
    }
    @Override public List<String> frames(){
        return display!=null?display.frames(SHOTS):earned==null?SHOTS:earned.frames(SHOTS);
    }

    private void host(ServerPlayer p,boolean back){
        var l=p.serverLevel();var s=l.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&(s.getRunningThread()!=original)==back&&
                s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1&&l==s.overworld()&&
                s.getWorldData().getLevelName().equals(scratch)&&l.getSeed()==seed&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                l.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.MAIN&&
                owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                l.getDifficulty()==Difficulty.NORMAL&&RoadCamp.single(l),"wrong house host");
    }
    private void fixture(ServerPlayer p,VoyageBook book){
        check(earned==null,"natural run forbids a balance fixture");
        host(p,false);
        try{authenticate();}catch(IOException e){throw new UncheckedIOException(e);}
        check(!credited&&step==Step.CREDIT&&postClicks==1&&HouseOffer.local(p)&&p.onGround()&&
                !book.house.sold()&&!book.locked()&&book.coins(owner)==6&&p.getInventory().isEmpty()&&
                book.escorts.live(owner)==null&&p.serverLevel().getBlockState(RUG).is(Blocks.BROWN_CARPET)&&
                p.serverLevel().getBlockState(NEW).isAir(),"unsafe house fixture");
        atPost=p.position();
        book.credit(owner,HousePurchase.PRICE-6L);
        check(book.coins(owner)==30,"wrong QA balance");
        log("HOUSE_CREDIT localQA=true from=6 delta=24 to=30 world="+scratch+" source=VoyageBook.credit");
        credited=true;
    }
    private static boolean inventory(Player p,int count){
        return p.getInventory().countItem(Items.BROWN_CARPET)==count&&p.getInventory().isEmpty()==(count==0);
    }
    private static boolean privateRug(ServerPlayer p){
        if(!HouseStorage.canOpen(p,CHEST)||!(p.serverLevel().getBlockEntity(CHEST) instanceof ChestBlockEntity box))
            return false;
        return box.getItem(0).is(Items.BROWN_CARPET)&&box.getItem(0).getCount()==1&&
                box.countItem(Items.BROWN_CARPET)==1;
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(phase==Step.TITLE||phase==Step.LOGIN||p.isRemoved())return;
        var l=p.serverLevel();
        var book=VoyageBook.get(l);
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&
                !p.isInWall()&&!book.locked(),"bad house walk");
        var delta=p.position().subtract(last);
        if(earned!=null&&!credited)earned.observe(p,last);
        check(delta.lengthSqr()<4,"house jump "+last+" -> "+p.position());
        distance+=delta.horizontalDistance();last=p.position();
        if(earned!=null)earned.clock(p);
        if(!credited){
            if(phase==Step.CREDIT&&earned!=null){
                if(earned.sample(p,book)){
                    host(p,false);
                    try{authenticate();}catch(IOException e){throw new UncheckedIOException(e);}
                    check(postClicks==1&&HouseSite.present(l),"wrong house after deliveries");
                    atPost=last;credited=true;
                }
                return;
            }
            check(book.coins(owner)==6&&!book.house.sold(),"paid before inspection");
            if(phase==Step.CREDIT&&++waitCredit>=6)fixture(p,book);
            return;
        }
        if(!sold){
            if(!book.house.sold()){
                check(book.coins(owner)==30&&last.distanceToSqr(atPost)<.04,"changed during offer");
                if(phase==Step.CANCEL&&!cancelled&&++waitCancel>=6){
                    check(HouseOffer.local(p),"cancelled out of reach");
                    log("HOUSE_CANCEL balance=30 sold=false feet="+last);cancelled=true;
                }
                return;
            }
            check(cancelled&&phase==Step.PAID&&HouseOffer.local(p)&&last.distanceToSqr(atPost)<.04,
                    "purchase without confirmation");
            log("HOUSE_PAID price=30 balance="+book.coins(owner)+" owner="+owner+" feet="+last);
            sold=true;
        }
        check(book.ownsHouse(owner)&&book.coins(owner)==0,"lost deed or incorrect payment");
        if(display!=null){
            if(phase==Step.RETURN&&!rejoined&&!l.isPositionEntityTicking(CHEST))return;
            if(display.pending()){
                host(p,false);
                try{authenticate();}catch(IOException e){throw new UncheckedIOException(e);}
                check(phase==Step.OPEN&&postClicks==4&&confirmed&&cancelled,"premature display fixture");
                display.supply(p);
            }
            display.sample(p);
        }else if(!lifted&&l.getBlockState(RUG).isAir()&&inventory(p,1)){
            log("HOUSE_LIFT carpet=1 feet="+last);lifted=true;
        }
        if(lifted&&!placed&&l.getBlockState(NEW).is(Blocks.BROWN_CARPET)&&inventory(p,0)){
            check(l.getBlockState(RUG).isAir(),"rug duplicated");
            log("HOUSE_DECOR from="+RUG+" to="+NEW+" carpet=1");placed=true;
        }
        if(placed&&!collected&&l.getBlockState(NEW).isAir()&&inventory(p,1))collected=true;
        if(collected&&!stored&&inventory(p,0)&&p.containerMenu instanceof ChestMenu chest&&
                chest.getCarried().isEmpty()&&privateRug(p)){
            log("HOUSE_STORED slot=0 count=1 feet="+last);stored=true;
        }
        if(phase==Step.SAVE&&parked==null){
            still=p.onGround()&&p.containerMenu==p.inventoryMenu&&delta.lengthSqr()<.00004?still+1:0;
            if(still>=10){
                host(p,display!=null&&display.returned());
                if(display!=null)display.depart(p);
                else check(stored&&privateRug(p)&&inventory(p,0),"missing rug before save");
                parked=last;
            }
        }
        if(phase==Step.RETURN&&!rejoined&&l.isPositionEntityTicking(CHEST)){
            host(p,true);
            check(last.distanceToSqr(parked)<.04,"house feet changed on login");
            if(display!=null)display.back(p);
            else{
                check(privateRug(p)&&inventory(p,0)&&l.getBlockState(RUG).isAir()&&l.getBlockState(NEW).isAir(),
                        "house changed on login");
                log("HOUSE_REJOIN owner=true balance=0 stored=1 same=true feet="+last);
            }
            rejoined=true;
        }
        if(display==null&&rejoined&&p.containerMenu instanceof ChestMenu&&privateRug(p))reopened=true;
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
    void displayClient(Minecraft mc)throws IOException{
        identify(mc,true);
        check(display!=null&&mc.isLocalServer()&&mc.getCurrentServer()==null&&mc.getSingleplayerServer()!=null&&
                mc.getSingleplayerServer().getRunningThread()==original&&owner.equals(mc.player.getUUID()),
                "wrong display client");
    }
    // The first open follows this check in the same client call. Keep four
    // unmodified files outside saves while the original server is stopped.
    private void archiveDisplay()throws IOException{
        identify(Minecraft.getInstance(),true);
        check(display!=null&&!display.returned()&&!original.isAlive()&&!DirectoryLock.isLocked(save),
                "active or repeated display archive");
        var folder=save.getParent().getParent().resolve("display-first");
        check(Files.notExists(folder,LinkOption.NOFOLLOW_LINKS),"refusing to replace display evidence");
        Files.createDirectory(folder);
        check(folder.equals(folder.toRealPath()),"redirected display archive");
        var region="r."+(CHEST.getX()>>9)+"."+(CHEST.getZ()>>9)+".mca";
        for(var file:List.of(save.resolve("level.dat"),save.resolve("playerdata/"+owner+".dat"),
                save.resolve("data/crownatlas_voyages_v1.dat"),save.resolve("region/"+region))){
            check(file.equals(file.toRealPath())&&Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&
                    Files.size(file)>0,"invalid display source "+file);
            var copy=folder.resolve(file.getFileName());
            Files.copy(file,copy,LinkOption.NOFOLLOW_LINKS);
            check(copy.equals(copy.toRealPath())&&Files.isRegularFile(copy,LinkOption.NOFOLLOW_LINKS)&&
                    Files.mismatch(file,copy)==-1,"display copy changed "+file);
        }
        check(!DirectoryLock.isLocked(save),"display save opened during extraction");
        log("HOUSE_ARCHIVE n=1 folder=display-first world="+scratch+" owner="+owner+" files=4");
    }
    // Optional furniture test hands off at the first interior view. It uses
    // the same four paid-visit clicks, scratch marker and real world reopen.
    boolean atBay(){return step==Step.LIFT;}
    void certifyBay(ServerPlayer p,boolean back){
        host(p,back);
        try{authenticate();}catch(IOException e){throw new UncheckedIOException(e);}
        var b=VoyageBook.get(p.serverLevel());
        check((back?step==Step.RETURN:atBay())&&earned==null&&display==null&&postClicks==4&&
                confirmed&&credited&&cancelled&&sold&&distance>31&&!b.locked()&&b.ownsHouse(owner)&&
                b.coins(owner)==0&&HouseSite.present(p.serverLevel()),"missing verified first house");
    }
    boolean seatedReopen(Minecraft mc,AtlasSmokeOakSeat chair){
        if(atBay()){
            check(chair.riding(mc.player),"lost seat before logout");
            parked=mc.player.position();age=0;step=Step.SAVE;
        }
        check(++age<1800,"seat reopen timeout "+step+" "+mc.screen);
        try{reload(mc,chair);}catch(IOException e){throw new UncheckedIOException(e);}
        return step==Step.RETURN;
    }
    private void reload(Minecraft mc,AtlasSmokeOakSeat chair)throws IOException{
        if(step==Step.SAVE&&parked==null)return;
        var previous=display==null?original:display.leaving();
        var s=mc.getSingleplayerServer();
        if(step==Step.SAVE){
            if(parked==null||previous==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||
                    !(chair==null?mc.player.onGround():chair.riding(mc.player)))return;
            check(s!=null&&s.getRunningThread()==previous&&mc.level!=null&&mc.isLocalServer()&&
                    mc.getCurrentServer()==null&&parked.distanceToSqr(mc.player.position())<.04,"wrong house logout");
            identify(mc,true);
            next();mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        }else if(step==Step.TITLE){
            if(age<15||previous.isAlive()||s!=null||mc.level!=null||mc.player!=null||mc.getOverlay()!=null)return;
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
                    (display!=null?display.disk(player):player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty()),
                    "wrong house disk state");
            var raw=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
            var book=VoyageBook.read(raw);
            check(!book.locked()&&book.ownsHouse(owner)&&book.coins(owner)==0,"wrong house deed on disk");
            if(chair!=null)chair.disk(player);
            if(earned!=null)earned.verify(book);
            log("HOUSE_DISK world="+scratch+" owner=true balance=0 feet="+parked);
            if(display!=null&&!display.returned())archiveDisplay();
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
                    !(chair==null?mc.player.onGround():chair.riding(mc.player))||mc.player.tickCount<15)return;
            identify(mc,true);
            check(s.getRunningThread()!=previous&&mc.isLocalServer()&&owner.equals(mc.player.getUUID())&&
                    parked.distanceToSqr(mc.player.position())<.04&&
                    (display!=null?display.clientPack(mc.player):inventory(mc.player,0)),"changed house client");
            next();
        }
    }

    private void next(){
        age=waypoint=0;pressed=false;
        step=display!=null&&step==Step.INSIDE?Step.HALL:Step.values()[step.ordinal()+1];
    }
    private void go(Minecraft mc,double[][] path){
        var to=path[waypoint];
        if(walk.go(mc,to[0],to[1],.26)&&mc.player.onGround()&&++waypoint==path.length)next();
    }
    boolean look(Minecraft mc,BlockPos pos){
        var shape=mc.level.getBlockState(pos).getShape(mc.level,pos);
        if(shape.isEmpty())return false;
        var c=shape.bounds().getCenter();
        return walk.face(mc,pos.getX()+c.x,pos.getY()+c.y,pos.getZ()+c.z)&&mc.player.onGround()&&
                mc.hitResult instanceof BlockHitResult hit&&hit.getType()==HitResult.Type.BLOCK&&
                pos.equals(hit.getBlockPos());
    }
    private void click(Minecraft mc,BlockPos pos){
        if(!look(mc,pos))return;
        if(pos.equals(sign()))postClicks++;
        log("HOUSE_USE step="+step+" at="+pos+" feet="+mc.player.position());
        KeyMapping.click(mc.options.keyUse.getKey());next();
    }
    private void lift(Minecraft mc,BlockPos pos){
        var state=mc.level.getBlockState(pos);
        if(state.isAir()){check(pressed&&finishMining<0,"unexpected carpet loss");next();return;}
        check(state.is(Blocks.BROWN_CARPET)&&mc.player.getMainHandItem().isEmpty(),
                "wrong furnishing or tool");
        check(age<160,"unable to lift "+pos+" pressed="+pressed+" finish="+finishMining);
        if(!look(mc,pos)){check(!pressed,"lost mining target");return;}
        // An unfocused window aborts held mouse actions every tick. In this
        // local survey, keep the ordinary survival target and duration. Let
        // the server decide the break, protection, drops and pickup.
        var face=((BlockHitResult)mc.hitResult).getDirection();
        if(!pressed){
            float progress=state.getDestroyProgress(mc.player,mc.level,pos);
            check(progress>0&&progress<1&&mc.player.distanceToSqr(Vec3.atCenterOf(pos))<16,
                    "invalid survival target");
            finishMining=age+(int)Math.ceil(1.0/progress)+2;
            log("HOUSE_MINE start="+age+" finish="+finishMining+" target="+pos+" face="+face);
            mc.player.connection.send(new ServerboundPlayerActionPacket(Action.START_DESTROY_BLOCK,pos,face));
            pressed=true;
        }else if(finishMining>0&&age>=finishMining){
            mc.player.connection.send(new ServerboundPlayerActionPacket(Action.STOP_DESTROY_BLOCK,pos,face));
            log("HOUSE_MINE stop="+age+" target="+pos+" face="+face);
            finishMining=-1;
        }
    }
    private void close(HouseOfferClient ui){
        check(ui.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE,0,0),"cannot close deed");
        next();
    }
    private void bill(Minecraft mc,HouseOfferClient ui,BiPredicate<Minecraft,String> photo)throws IOException{
        if(ui==null||age<10)return;
        var buy=ui.buy();
        String key=step==Step.POOR?"poor":step==Step.OWNED?"owned":"buy";
        check(buy!=null&&buy.visible&&buy.active==key.equals("buy")&&
                buy.getMessage().getString().equals(HouseOffer.msg(key).getString()),"incorrect offer "+step);
        if(step==Step.CONFIRM){
            int x=buy.getX()+buy.getWidth()/2,y=buy.getY()+buy.getHeight()/2;
            check(!confirmed&&ui.getChildAt(x,y).orElse(null)==buy,"unreachable buy button");
            confirmed=true;next();
            check(ui.mouseClicked(x,y,0),"purchase click failed");ui.mouseReleased(x,y,0);
            return;
        }
        if(!photo.test(mc,SHOTS.get(step==Step.POOR?0:step==Step.OFFER?1:2)))return;
        if(step==Step.POOR){
            check(mc.isLocalServer()&&mc.getCurrentServer()==null&&mc.getSingleplayerServer()!=null&&
                    mc.getSingleplayerServer().getRunningThread()==original,"not the local house client");
            identify(mc,false);
            Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
            identify(mc,true);
            log("HOUSE_POOR balance=6 price=30 active=false");
        }
        close(ui);
    }
    private void slot(ContainerScreen screen,int index){slot(screen,index,0);}
    static void slot(ContainerScreen screen,int index,int button){
        var slot=screen.getMenu().getSlot(index);
        int x=screen.getGuiLeft()+slot.x+8,y=screen.getGuiTop()+slot.y+8;
        check(x>=0&&x<screen.width&&y>=0&&y<screen.height&&screen.mouseClicked(x,y,button),"chest slot "+index);
        screen.mouseReleased(x,y,button);
    }
    private void cabinet(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(!(mc.screen instanceof ContainerScreen screen)||age<7)return;
        var menu=screen.getMenu();
        check(menu.getRowCount()==3,"not a single chest");
        if(step==Step.TAKE){
            check(menu.getCarried().isEmpty()&&!menu.getSlot(0).hasItem(),"occupied destination");
            for(int i=27;i<menu.slots.size();i++){
                if(menu.getSlot(i).getItem().is(Items.BROWN_CARPET)){
                    slot(screen,i);next();return;
                }
            }
        }else if(step==Step.PUT){
            if(menu.getCarried().is(Items.BROWN_CARPET)&&menu.getCarried().getCount()==1){
                slot(screen,0);next();
            }
        }else if((step==Step.STORED?stored:reopened)&&menu.getCarried().isEmpty()&&
                menu.getSlot(0).getItem().is(Items.BROWN_CARPET)&&menu.getSlot(0).getItem().getCount()==1&&
                inventory(mc.player,0)&&photo.test(mc,SHOTS.get(step==Step.STORED?4:6))){
            screen.onClose();next();
        }
    }

    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyAttack.setDown(false);
        check(++age<(earned!=null&&step==Step.CREDIT?20000:1800),"house timeout "+step+" screen="+mc.screen);
        try{
            if(step==Step.SAVE||step==Step.TITLE||step==Step.LOGIN){reload(mc,null);return false;}
            if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
            var p=mc.player;
            if(age%160==0)log("HOUSE_WAIT step="+step+" way="+waypoint+" feet="+p.position()+
                    " screen="+mc.screen+" hit="+mc.hitResult+" hand="+p.getMainHandItem());
            if(display!=null&&(step==Step.OPEN||step==Step.RETURN)){
                if(step==Step.RETURN&&!rejoined)return false;
                switch(display.drive(mc,this,photo)){
                    case SAVE->{age=still=0;parked=null;rejoined=accepted=false;step=Step.SAVE;}
                    case DONE->{age=0;step=Step.DONE;}
                    default->{}
                }
                return false;
            }
            switch(step){
                case ROAD->{if(age>=16)go(mc,ROAD);}
                case POST,ASK,BID->{if(age>=7)click(mc,sign());}
                case POOR,OFFER,CONFIRM,OWNED->bill(mc,mc.screen instanceof HouseOfferClient ui?ui:null,photo);
                case CREDIT->{
                    if(credited&&mc.screen==null)next();
                    else if(earned!=null)earned.drive(mc,photo);
                }
                case CANCEL->{if(cancelled&&mc.screen==null)next();}
                case PAID->{if(sold&&age>=10)click(mc,sign());}
                case DOOR->{
                    var state=mc.level.getBlockState(door());
                    if(state.getValue(DoorBlock.OPEN))next();
                    else if(!pressed&&look(mc,door())){KeyMapping.click(mc.options.keyUse.getKey());pressed=true;}
                }
                case CROSS->{
                    var box=mc.level.getBlockState(door()).getShape(mc.level,door()).bounds();
                    double z=box.getCenter().z<.5?47.6:47.4;
                    if(waypoint==0){
                        if(walk.go(mc,-13.6,z,.24))waypoint++;
                    }else if(walk.go(mc,-15.5,47.5,.27)&&p.onGround())next();
                }
                case INSIDE->{if(age>=10&&look(mc,RUG)&&photo.test(mc,SHOTS.get(3)))next();}
                case LIFT->lift(mc,RUG);
                case PICK->{if(walk.go(mc,-15.5,46.5,.28)&&lifted&&inventory(p,1))next();}
                case LINE->{if(walk.go(mc,-15.5,47.5,.28)&&p.onGround())next();}
                case PLACE->{
                    if(!p.getMainHandItem().is(Items.BROWN_CARPET)){
                        for(int i=0;i<9;i++)if(p.getInventory().getItem(i).is(Items.BROWN_CARPET))
                            KeyMapping.click(mc.options.keyHotbarSlots[i].getKey());
                    }else if(walk.face(mc,-15.5,83,45.5)&&mc.hitResult instanceof BlockHitResult hit&&
                            hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(NEW.below())&&
                            hit.getDirection()==Direction.UP){
                        KeyMapping.click(mc.options.keyUse.getKey());next();
                    }
                }
                case PLACED->{if(age>=10&&placed&&mc.level.getBlockState(NEW).is(Blocks.BROWN_CARPET)&&
                        p.getMainHandItem().isEmpty())next();}
                case LIFT_AGAIN->lift(mc,NEW);
                case CARRY->{if(walk.go(mc,-15.5,45.5,.28)&&collected&&inventory(p,1))next();}
                case HALL->go(mc,CABINET);
                case OPEN,REOPEN->{
                    if(!p.getMainHandItem().isEmpty()){
                        for(int i=0;i<9;i++)if(p.getInventory().getItem(i).isEmpty()){
                            KeyMapping.click(mc.options.keyHotbarSlots[i].getKey());break;
                        }
                    }else if(age>=8)click(mc,CHEST);
                }
                case TAKE,PUT,STORED,FINAL->cabinet(mc,photo);
                case RETURN->{if(rejoined&&age>=15&&look(mc,CHEST)&&photo.test(mc,SHOTS.get(5)))next();}
                case DONE->{return age>=10&&mc.screen==null;}
                default->throw new IllegalStateException("invalid house phase");
            }
            return false;
        }catch(IOException e){throw new UncheckedIOException(e);}
        finally{if(earned!=null&&!credited&&mc.player!=null)earned.steps.client(mc);}
    }

    @Override public void verify(ServerPlayer p){
        host(p,true);
        var book=VoyageBook.get(p.serverLevel());
        if(display!=null){
            check(step==Step.DONE&&postClicks==4&&confirmed&&credited&&cancelled&&sold&&rejoined&&
                    distance>34&&book.ownsHouse(owner)&&book.coins(owner)==0&&
                    p.position().distanceToSqr(parked)<.04&&HouseSite.present(p.serverLevel()),"incomplete display visit");
            display.verify(p);
            log("REGIONAL_HOUSE_DISPLAY_OK owner="+owner+" balance=0 price=30 localQA=24 swordQA=1 paperQA=36"+
                    " stored=1 refused=1 taken=1 empty=true opens=4 rejoined=2 swords=1 damage=37 posts=4"+
                    " walked="+distance+" feet="+p.position());
            return;
        }
        check(step==Step.DONE&&postClicks==4&&confirmed&&credited&&cancelled&&sold&&lifted&&placed&&
                collected&&stored&&rejoined&&reopened&&distance>34&&book.ownsHouse(owner)&&book.coins(owner)==0&&
                p.position().distanceToSqr(parked)<.04&&p.containerMenu==p.inventoryMenu&&inventory(p,0)&&
                privateRug(p)&&HouseSite.present(p.serverLevel()),"incomplete house route "+distance);
        if(earned!=null)earned.verify(book);
        log("REGIONAL_HOUSE_OK owner=true balance=0 stored=1 same=true price=30 "+
                (earned==null?"localQA=24":"localQA=0 earned=24 jobs=4")+
                " decor=true rejoin=true posts="+postClicks+" walked="+distance+" feet="+p.position());
    }
}
