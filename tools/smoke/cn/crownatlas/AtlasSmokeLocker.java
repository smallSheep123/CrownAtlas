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
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;

/** Disposable QA inventory, no movement or NPC command. Every transfer goes
 * through the actual screen, network and player save in a survival world. */
final class AtlasSmokeLocker implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_locker_greet","regional_locker_heavy","regional_locker_stored",
            "regional_locker_directions","regional_locker_rejoin","regional_locker_full","regional_locker_returned");
    private static final String GREEN="crownatlas:inn_locker/green",REED="crownatlas:inn_locker/reed";
    private static final String MAP="regional_reed_locker_map";
    private enum Step { CROSSING,SELLER,PLACES,INN_MAP,TURN,STREET,DOOR,ENTER,TALK,GREET,HEAVY,STORED,ASK,DIRECTIONS,LEAVE,SAVE,TITLE,LOGIN,
        BACK,HELLO,OPEN,REFUSED,SPACE,TAKEN,FINISH,DONE,SPLIT,MERGE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner,keeper;
    private final Path save,marker;
    private final long seed;
    private final String scratch,token;
    private final Thread original;
    private final ItemStack gear;
    private final boolean reed,station;
    private final InnLocker.Site site;
    private final FirstStop start;
    private final String away;
    private final int ingots,lightGrams,fullGrams;
    private final List<String> shots;
    private CompoundTag legacy;
    private boolean guided;
    private volatile Step step=Step.STREET;
    private volatile Vec3 saved;
    private volatile boolean equipped,light,restored,refilled,released;
    private volatile int sessions;
    private int age,still;
    private boolean speaking,accepted;
    private ListTag inventory;
    private Vec3 last;
    private double distance;

    AtlasSmokeLocker(ServerPlayer p,Path save,String scratch,long seed,boolean reed){
        this(p,save,scratch,seed,reed?InnLocker.Site.REED:InnLocker.Site.GREEN);
    }
    AtlasSmokeLocker(ServerPlayer p,Path save,String scratch,long seed,InnLocker.Site site){
        this.site=site;reed=site==InnLocker.Site.REED;station=site.station();
        start=switch(site){
            case WHEAT->FirstStop.WHEAT;case COPPER->FirstStop.COPPER;
            case GREEN->FirstStop.MAIN;case REED->FirstStop.REED;
        };
        away=switch(site){
            case WHEAT->"crownatlas:inn_locker/copper";case COPPER->"crownatlas:inn_locker/wheat";
            default->GREEN;
        };
        ingots=reed||station?34:32;
        lightGrams=ingots*1000;
        fullGrams=reed||station?35600:41000;
        String prefix=switch(site){
            case WHEAT->"regional_capital_locker_";case COPPER->"regional_copper_locker_";
            case REED->"regional_reed_locker_";case GREEN->"regional_locker_";
        };
        shots=SHOTS.stream().map(s->s.replace("regional_locker_",prefix)).toList();
        if(reed)step=Step.CROSSING;
        if(station)step=Step.ENTER;
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        original=p.serverLevel().getServer().getRunningThread();
        keeper=Wayfarer.stableId(p.serverLevel(),site.actor);
        marker=save.resolve(station?".atlas-capital-locker":reed?".atlas-reed-locker":".atlas-green-locker");
        token=scratch+" "+owner+" "+UUID.randomUUID();
        last=p.position();
        host(p,false);
        check(start.feet().equals(p.blockPosition())&&p.getInventory().isEmpty()&&
                InnLocker.read(p,site).stream().allMatch(ItemStack::isEmpty),"wrong inn traveller");
        gear=new ItemStack(reed||station?Items.IRON_SWORD:Items.IRON_CHESTPLATE);
        gear.setDamageValue(17);
        gear.setHoverName(Component.literal(station?"Wayfarer 17":reed?"Reed Bay 17":"Greenfields 17"));
    }
    @Override public List<String> frames(){
        return reed?java.util.stream.Stream.concat(java.util.stream.Stream.of(MAP),shots.stream()).toList():shots;
    }
    private void host(ServerPlayer p,boolean back){
        var level=p.serverLevel();var s=level.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&(s.getRunningThread()!=original)==back&&
                s.isSingleplayer()&&!s.isPublished()&&s.isSingleplayerOwner(p.getGameProfile())&&
                s.getPlayerCount()==1&&level==s.overworld()&&scratch.startsWith("AtlasQA-")&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                s.getWorldData().getLevelName().equals(scratch)&&level.getSeed()==seed&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.containerMenu==p.inventoryMenu&&p.inventoryMenu.getCarried().isEmpty(),"wrong inn host");
    }
    // Independently construct the exact pre-Reed v1 record, including a marked
    // item in slot 0. Never seed or repair either key in an existing save.
    private CompoundTag v1(ItemStack only){
        var slots=new CompoundTag();
        slots.put("0",only.save(new CompoundTag()));
        var data=new CompoundTag();
        data.putInt("v",1);data.putUUID("owner",owner);data.put("slots",slots);
        return data;
    }
    private void seedAway(ServerPlayer p){
        var root=p.getPersistentData();
        var saved=root.getCompound(Player.PERSISTED_NBT_TAG);
        check(!saved.contains(GREEN)&&!saved.contains(REED)&&!saved.contains(away)&&!saved.contains(site.key)&&
                (!root.contains(Player.PERSISTED_NBT_TAG)||root.contains(Player.PERSISTED_NBT_TAG,Tag.TAG_COMPOUND))
                &&InnLocker.read(p,InnLocker.Site.GREEN).stream().allMatch(ItemStack::isEmpty),"existing inn record");
        var coat=new ItemStack(Items.IRON_CHESTPLATE);
        coat.setDamageValue(23);coat.setHoverName(Component.literal(station?"Far Gate 23":"Greenfields 23"));
        legacy=v1(coat);
        saved.put(away,legacy.copy());
        root.put(Player.PERSISTED_NBT_TAG,saved);
        check(ItemStack.matches(InnLocker.read(p,other()).get(0),coat),"other town's coat unreadable");
    }
    private InnLocker.Site other(){
        return !station?InnLocker.Site.GREEN:site==InnLocker.Site.WHEAT?InnLocker.Site.COPPER:InnLocker.Site.WHEAT;
    }
    private void unchangedAway(ServerPlayer p){
        var tag=p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        check(legacy.equals(tag.get(away))&&(!station||!tag.contains(GREEN)&&!tag.contains(REED))&&
                p.getInventory().countItem(Items.IRON_CHESTPLATE)==0,"other town's locker changed or paid out");
    }
    private void fixture(ServerPlayer p,boolean back){
        host(p,back);
        var bag=p.getInventory();
        if(!back){
            check(bag.isEmpty(),"non-empty fixture inventory");
            if(reed||station)seedAway(p);
            bag.setItem(9,gear.copy());
            bag.setItem(10,new ItemStack(Items.IRON_INGOT,ingots));
            log("LOCKER_FIXTURE localQA=true grams="+fullGrams+" damage=17 ingots="+ingots+
                    (station?" local="+site+" away="+other():reed?" green=1":""));
        }else{
            check(!refilled&&saved.distanceToSqr(p.position())<.04&&inventory.equals(bag.save(new ListTag()))&&
                    ItemStack.matches(gear,InnLocker.read(p,site).get(0))&&bag.getItem(10).is(Items.IRON_INGOT),
                    "changed inventory or locker on login");
            for(int i=0;i<36;i++)if(i!=10){
                check(bag.getItem(i).isEmpty(),"unexpected pack slot before full test");
                bag.setItem(i,new ItemStack(Items.COBBLESTONE,64));
            }
            log("LOCKER_LOGIN grams="+lightGrams+" stored=1 fillers=35 feet="+p.position());
        }
        bag.setChanged();p.inventoryMenu.broadcastChanges();
        if(back)refilled=true;else equipped=true;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.TITLE||step==Step.LOGIN||p.isRemoved())return;
        var delta=p.position().subtract(last);
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                !p.isInWaterOrBubble()&&!p.isInWall()&&delta.horizontalDistance()<1.5&&Math.abs(delta.y)<1.5,
                "unsafe inn walk "+p.position());
        distance+=delta.horizontalDistance();last=p.position();
        if(!equipped)fixture(p,false);
        if(step==Step.BACK&&!refilled)fixture(p,true);
        if(reed||station)unchangedAway(p);
        var box=InnLocker.read(p,site);var bag=p.getInventory();
        check(box!=null&&box.size()==9,"invalid inn inventory");
        int loose=box.stream().filter(i->i.is(Items.IRON_INGOT)).mapToInt(ItemStack::getCount).sum();
        check(loose<=(station?1:0)&&bag.countItem(Items.IRON_INGOT)+loose==ingots,"lost or duplicated ingot");
        boolean stored=ItemStack.matches(gear,box.get(0));
        check(bag.countItem(gear.getItem())+(stored?1:0)==1&&
                box.stream().filter(i->i.is(gear.getItem())).count()==(stored?1:0)&&
                (stored||bag.items.stream().anyMatch(i->ItemStack.matches(gear,i))),"lost or duplicated gear");
        if(refilled)check(bag.countItem(Items.COBBLESTONE)+box.stream().filter(i->i.is(Items.COBBLESTONE))
                .mapToInt(ItemStack::getCount).sum()==35*64,"changed count on retry");
        var b=VoyageBook.get(p.serverLevel());
        var load=RoadLoad.read(p,b);
        check(!b.locked()&&b.coins(owner)==6&&load.grams()==(stored?lightGrams:fullGrams)-1000*loose,"unexpected cost or weight");
        var mod=p.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(RoadLoad.ID);
        if(stored&&mod==null)light=true;
        if(refilled&&!stored&&mod!=null&&Math.abs(mod.getAmount()+(reed||station?.01:.06))<.00001)restored=true;
        if(p.serverLevel().getEntity(keeper) instanceof Wayfarer w){
            if(w.speakingTo(p)){
                if(!speaking){sessions++;speaking=true;released=false;}
                check(w.activity()==Wayfarer.Activity.TALK&&w.hasLineOfSight(p)&&w.distanceToSqr(p)<=25,
                        "lost innkeeper during the conversation");
            }else if(speaking){speaking=false;released=true;}
        }
        if(step==Step.SAVE&&saved==null){
            still=p.onGround()&&delta.lengthSqr()<.00004?still+1:0;
            if(still>=10){
                host(p,false);
                check(released&&sessions==1&&stored&&light,"lost goods or conversation when leaving");
                inventory=bag.save(new ListTag());saved=last;
            }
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
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong locker scratch folder");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&marker.equals(marker.toRealPath())&&
                Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"wrong locker marker");
    }
    private void reload(Minecraft mc)throws IOException{
        var s=mc.getSingleplayerServer();
        if(step==Step.SAVE){
            if(saved==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||!mc.player.onGround())return;
            check(s!=null&&s.getRunningThread()==original&&mc.level!=null&&mc.isLocalServer()&&
                    mc.getCurrentServer()==null&&saved.distanceToSqr(mc.player.position())<.04,"wrong locker logout");
            identify(mc,false);Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);identify(mc,true);
            next();mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        }else if(step==Step.TITLE){
            if(age<15||original.isAlive()||s!=null||mc.level!=null||mc.player!=null||mc.getOverlay()!=null)return;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"missing locker title screen");
            identify(mc,true);
            try(var paths=Files.walk(save)){
                for(var file:(Iterable<Path>)paths::iterator)check(file.equals(file.toRealPath())&&
                        (Files.isDirectory(file,LinkOption.NOFOLLOW_LINKS)||Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)),
                        "redirected locker path");
            }
            check(Files.isRegularFile(save.resolve("session.lock"),LinkOption.NOFOLLOW_LINKS)&&
                    !DirectoryLock.isLocked(save),"locker still saving");
            var world=NbtIo.readCompressed(save.resolve("level.dat").toFile()).getCompound("Data");
            var player=world.getCompound("Player");var pos=player.getList("Pos",Tag.TAG_DOUBLE);
            check(world.getString("LevelName").equals(scratch)&&world.getCompound("WorldGenSettings").getLong("seed")==seed&&
                    owner.equals(player.getUUID("UUID"))&&player.getFloat("Health")>0&&pos.size()==3&&
                    saved.distanceToSqr(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2))<.04&&
                    inventory.equals(player.getList("Inventory",Tag.TAG_COMPOUND)),"wrong locker disk state");
            if(reed||station){
                var stored=player.getCompound("ForgeData").getCompound(Player.PERSISTED_NBT_TAG);
                check(legacy.equals(stored.get(away))&&v1(gear).equals(stored.get(station?site.key:REED))&&
                        (!station||!stored.contains(GREEN)&&!stored.contains(REED)),"wrong inn tags on disk");
                log("LOCKER_DISK world="+scratch+" packSword=0 "+(station?"local="+site+" away="+other():"green=1 reed=1")+" feet="+saved);
            }else log("LOCKER_DISK world="+scratch+" packArmour=0 feet="+saved);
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
                    saved.distanceToSqr(mc.player.position())<.04&&mc.player.getInventory().countItem(gear.getItem())==0,"changed locker client");
            next();
        }
    }

    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    private void seller(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&Waystation.id(3,-1).equals(w.identity())){
            if(mc.player.position().subtract(w.position()).horizontalDistance()>2.7){
                walk.go(mc,w.getX(),w.getZ(),2.32);return;
            }
            if(!mc.player.onGround()||!walk.face(mc,w.getX(),w.getY()+1.24,w.getZ())||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return;
            check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"no Reed desk");
            next();return;
        }
    }
    private boolean inside(Minecraft mc){
        if(station){
            var spot=CoachMotion.station(site.town,site.to);
            return walk.go(mc,spot.x(),spot.z(),.35)&&mc.player.onGround();
        }
        return walk.go(mc,reed?818.5:-19.75,reed?15.6:19.5,.32)&&mc.player.onGround();
    }
    private boolean outside(Minecraft mc){
        if(station)return walk.go(mc,start.feet().getX()+.5,start.feet().getZ()+.5,.29)&&mc.player.onGround();
        return walk.go(mc,reed?818.5:-5.45,reed?31.5:19.5,.29)&&mc.player.onGround();
    }
    private void approach(Minecraft mc){
        if(station){
            var driver=AtlasSmokeMarchRide.approach(mc,walk,site.actor);
            if(driver!=null){check(keeper.equals(driver.getUUID()),"wrong driver");next();}
            return;
        }
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&keeper.equals(w.getUUID())){
            if(!walk.face(mc,w.getX(),w.getY()+1.28,w.getZ())||!mc.player.hasLineOfSight(w)||w.distanceToSqr(mc.player)>8||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return;
            check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"refused innkeeper");
            next();return;
        }
    }
    private static void click(Screen ui,int slot){click(ui,slot,0);}
    private static void click(Screen ui,int slot,int button){
        int x=InnPanel.centerX(ui.width,ui.height,slot),y=InnPanel.centerY(ui.width,ui.height,slot);
        check(ui.mouseClicked(x,y,button),"no usable inn slot "+slot);
        ui.mouseReleased(x,y,button);
    }
    private void stationDesk(WaystationClient.Desk d){
        check(d.offer.from()==site.town&&d.offer.to()==site.to&&d.offer.npc().equals(keeper)&&
                !d.offer.busy()&&!d.offer.owned()&&d.offer.cash()==6&&d.offer.fare()==3&&
                d.board.here()!=null&&d.board.here().to()==site.to,"wrong baggage station");
        for(var button:List.of(d.baggageButton(),d.ride(),d.map(),d.newsButton(),d.places())){
            int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
            check(button.visible&&button.active&&d.getChildAt(x,y).orElse(null)==button,"hidden station button");
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        walk.stop(mc);
        if(++age>=2200)throw new IllegalStateException("locker timeout "+step+" screen="+mc.screen);
        if(step==Step.SAVE||step==Step.TITLE||step==Step.LOGIN){
            try{reload(mc);}catch(IOException e){throw new UncheckedIOException(e);}
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var inn=mc.screen instanceof TravellerClient.Conversation c?c:null;
        var coach=station&&mc.screen instanceof WaystationClient.Desk d?d:null;
        Screen ui=station?coach:inn;
        var v=coach!=null?coach.locker.page():inn==null?null:inn.innView();
        if(age%250==0)log("LOCKER_WAIT step="+step+" feet="+mc.player.position()+" screen="+mc.screen+
                " visits="+sessions+" reply="+(v==null?"-":v.status()));
        if(ui!=null&&(age<8||(station?coach.locker.waiting():inn.innWaiting())))return false;
        switch(step){
            case CROSSING->{if(equipped&&walk.go(mc,800.5,42.5,.31)&&mc.player.onGround())next();}
            case SELLER->seller(mc);
            case PLACES->{
                if(!(mc.screen instanceof WaystationClient.Desk desk))break;
                check(desk.offer.from()==3&&desk.offer.to()==-1&&desk.offer.cash()==6&&ChartClient.asking()==null,
                        "wrong map seller or previous bearing");
                press(desk,desk.places());next();
            }
            case INN_MAP->{
                if(!(mc.screen instanceof WaystationClient.Desk desk))break;
                var place=desk.place(PostDirections.Place.REEDINN);
                check(place!=null&&place.visible&&place.active&&desk.place(PostDirections.Place.ALLEY)!=null&&
                        desk.place(PostDirections.Place.POST)!=null,"no Reed inn or existing directions");
                if(!capture.test(mc,MAP))break;
                press(desk,place);
                check(ChartClient.asking()==PostDirections.Place.REEDINN,"missing inn bearing");
                next();
            }
            case TURN->{if(walk.go(mc,800.5,38.5,.31)&&mc.player.onGround())next();}
            case STREET->{
                if(!equipped||!walk.go(mc,reed?818.5:.5,reed?38.5:19.5,.31))break;
                if(reed)check(ChartClient.asking()==PostDirections.Place.REEDINN,"lost inn bearing before turn");
                next();
            }
            case DOOR->{
                if(!outside(mc))break;
                if(reed){
                    if(ChartClient.asking()!=null)break;
                    check(PostDirections.Place.REEDINN.metres(mc.player.position())<4,"wrong inn entrance");
                    guided=true;
                    log("REED_LOCKER_GUIDE town=3 door=818,69,29 arrived=true feet="+mc.player.position());
                }
                next();
            }
            case ENTER->{if(inside(mc))next();}
            case TALK,HELLO->approach(mc);
            case GREET,OPEN->{
                if(ui==null)break;
                if(station)stationDesk(coach);
                var button=station?coach.baggageButton():inn.innButton();
                check(v==null&&button!=null,"no conversation before inn counter");
                if(step==Step.OPEN||capture.test(mc,shots.get(0))){press(ui,button);next();}
            }
            case HEAVY->{
                if(v==null)break;
                check(v.slots().size()==9&&v.slots().stream().allMatch(ItemStack::isEmpty)&&
                        v.grams()==fullGrams&&ItemStack.matches(v.pack().get(9),gear),"wrong initial gear");
                if(capture.test(mc,shots.get(1))){click(ui,9);next();}
            }
            case STORED->{
                if(v==null||!light)break;
                check(v.grams()==lightGrams&&v.pack().get(9).isEmpty()&&ItemStack.matches(v.slots().get(0),gear),
                        "wrong deposit or weight");
                if(!capture.test(mc,shots.get(2)))break;
                if(station){click(ui,10,1);age=0;step=Step.SPLIT;}
                else{click(ui,-2);next();}
            }
            case SPLIT->{
                if(v==null)break;
                check(station&&"ok".equals(v.status())&&v.grams()==33000&&v.pack().get(10).getCount()==33&&
                        v.slots().get(1).is(Items.IRON_INGOT)&&v.slots().get(1).getCount()==1,"right-click did not deposit one");
                click(ui,37,1);next();
            }
            case MERGE->{
                if(v==null)break;
                check(station&&"ok".equals(v.status())&&v.grams()==34000&&v.pack().get(10).getCount()==34&&
                        v.slots().get(1).isEmpty()&&ItemStack.matches(gear,v.slots().get(0)),"right-click did not return one");
                log("CAPITAL_SPLIT iron=34/33/34 grams=34000/33000/34000");
                check(ui.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE,0,0),"could not return to coach");
                age=0;step=Step.ASK;
            }
            case ASK->{
                if(ui==null||v!=null)break;
                check(sessions==1&&!released,"original conversation was closed");
                if(station)stationDesk(coach);
                press(ui,station?coach.places():inn.innDirections());next();
            }
            case DIRECTIONS->{
                if(ui==null)break;
                if(station){
                    var trade=coach.place(site==InnLocker.Site.WHEAT?PostDirections.Place.SEED:PostDirections.Place.PAD);
                    check(trade!=null&&trade.active&&trade.visible&&sessions==1&&!released,"lost local trader directions");
                    guided=true;
                }else check(inn.spoken().equals(Component.translatable(reed?"journey.crownatlas.household.reed.talk":"journey.crownatlas.household.green.talk"))&&
                        sessions==1&&!released,"wrong answer after storage "+inn.spoken());
                if(capture.test(mc,shots.get(3))){ui.onClose();next();}
            }
            case LEAVE->{if(released&&outside(mc))next();}
            case BACK->{if(refilled&&inside(mc))next();}
            case REFUSED->{
                if(v==null)break;
                check(v.grams()==lightGrams&&ItemStack.matches(v.slots().get(0),gear)&&
                        v.pack().size()==36&&v.pack().stream().noneMatch(ItemStack::isEmpty),"wrong full pack");
                if(capture.test(mc,shots.get(4))){click(ui,36);next();}
            }
            case SPACE->{
                if(v==null)break;
                check("full".equals(v.status())&&v.grams()==lightGrams&&ItemStack.matches(v.slots().get(0),gear)
                        &&v.pack().get(9).is(Items.COBBLESTONE),"failed refusal "+v.status());
                if(capture.test(mc,shots.get(5))){click(ui,9);next();}
            }
            case TAKEN->{
                if(v==null)break;
                check(v.pack().get(9).isEmpty()&&v.slots().get(1).getCount()==64,"no space made");
                click(ui,36);next();
            }
            case FINISH->{
                if(v==null||!restored)break;
                check(v.grams()==fullGrams&&v.slots().get(0).isEmpty()&&ItemStack.matches(v.pack().get(9),gear),
                        "missing gear after retry");
                if(capture.test(mc,shots.get(6))){click(ui,-2);ui.onClose();next();}
            }
            case DONE->{return mc.screen==null&&released&&age>=15;}
            default->throw new IllegalStateException("unknown inn step "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        host(p,true);
        check(step==Step.DONE&&restored&&light&&refilled&&sessions==2&&released&&distance>(station?12:reed?120:87)&&
                p.getInventory().countItem(gear.getItem())==1&&ItemStack.matches(p.getInventory().getItem(9),gear)
                &&InnLocker.read(p,site).stream().noneMatch(i->i.is(gear.getItem())),"incomplete inn proof");
        if(station){
            unchangedAway(p);
            check(guided&&InnLocker.read(p,other()).get(0).is(Items.IRON_CHESTPLATE)&&
                    p.getInventory().countItem(Items.IRON_INGOT)==34&&p.getInventory().getItem(9).getDamageValue()==17,
                    "wrong gate or damaged goods after pickup");
            log("REGIONAL_CAPITAL_LOCKER_OK local="+site+" away="+other()+
                    " grams=35600/34000/35600 directions=true rejoin=true full=true sword=1 silver=6 walked="+distance);
        }else if(reed){
            unchangedAway(p);
            check(guided&&InnLocker.read(p,InnLocker.Site.GREEN).get(0).is(Items.IRON_CHESTPLATE),"wrong town after pickup");
            log("REGIONAL_REED_LOCKER_OK grams=35600/34000/35600 directions=true rejoin=true full=true sword=1 green=1 silver=6 walked="+distance);
        }else log("REGIONAL_LOCKER_OK grams=41000/32000/41000 directions=true rejoin=true full=true armour=1 silver=6 walked="+distance);
    }
}
