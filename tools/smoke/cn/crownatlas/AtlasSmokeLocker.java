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
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
    private enum Step { STREET,DOOR,ENTER,TALK,GREET,HEAVY,STORED,ASK,DIRECTIONS,LEAVE,SAVE,TITLE,LOGIN,
        BACK,HELLO,OPEN,REFUSED,SPACE,TAKEN,FINISH,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner,henry;
    private final Path save,marker;
    private final long seed;
    private final String scratch,token;
    private final Thread original;
    private final ItemStack armour;
    private volatile Step step=Step.STREET;
    private volatile Vec3 saved;
    private volatile boolean equipped,light,restored,refilled,released;
    private volatile int sessions;
    private int age,still;
    private boolean speaking,accepted;
    private ListTag inventory;
    private Vec3 last;
    private double distance;

    AtlasSmokeLocker(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        original=p.serverLevel().getServer().getRunningThread();
        henry=Wayfarer.stableId(p.serverLevel(),"household/green/1");
        marker=save.resolve(".atlas-green-locker");
        token=scratch+" "+owner+" "+UUID.randomUUID();
        last=p.position();
        host(p,false);
        check(FirstStop.MAIN.feet().equals(p.blockPosition())&&p.getInventory().isEmpty()&&
                InnLocker.read(p).stream().allMatch(ItemStack::isEmpty),"wrong inn traveller");
        armour=new ItemStack(Items.IRON_CHESTPLATE);
        armour.setDamageValue(17);
        armour.setHoverName(Component.literal("Greenfields 17"));
    }
    @Override public List<String> frames(){return SHOTS;}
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
    private void fixture(ServerPlayer p,boolean back){
        host(p,back);
        var bag=p.getInventory();
        if(!back){
            check(bag.isEmpty(),"non-empty fixture inventory");
            bag.setItem(9,armour.copy());
            bag.setItem(10,new ItemStack(Items.IRON_INGOT,32));
            log("LOCKER_FIXTURE localQA=true grams=41000 damage=17 ingots=32");
        }else{
            check(!refilled&&saved.distanceToSqr(p.position())<.04&&inventory.equals(bag.save(new ListTag()))&&
                    ItemStack.matches(armour,InnLocker.read(p).get(0))&&bag.getItem(10).is(Items.IRON_INGOT),
                    "changed inventory or locker on login");
            for(int i=0;i<36;i++)if(i!=10){
                check(bag.getItem(i).isEmpty(),"unexpected pack slot before full test");
                bag.setItem(i,new ItemStack(Items.COBBLESTONE,64));
            }
            log("LOCKER_LOGIN grams=32000 stored=1 fillers=35 feet="+p.position());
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
        var box=InnLocker.read(p);var bag=p.getInventory();
        check(box!=null&&box.size()==9&&bag.countItem(Items.IRON_INGOT)==32,"invalid inn inventory");
        boolean stored=ItemStack.matches(armour,box.get(0));
        check(bag.countItem(Items.IRON_CHESTPLATE)+(stored?1:0)==1&&
                box.stream().filter(i->i.is(Items.IRON_CHESTPLATE)).count()==(stored?1:0)&&
                (stored||bag.items.stream().anyMatch(i->ItemStack.matches(armour,i))),"lost or duplicated armour");
        if(refilled)check(bag.countItem(Items.COBBLESTONE)+box.stream().filter(i->i.is(Items.COBBLESTONE))
                .mapToInt(ItemStack::getCount).sum()==35*64,"changed count on retry");
        var b=VoyageBook.get(p.serverLevel());
        var load=RoadLoad.read(p,b);
        check(!b.locked()&&b.coins(owner)==6&&load.grams()==(stored?32000:41000),"unexpected cost or weight");
        var mod=p.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(RoadLoad.ID);
        if(stored&&mod==null)light=true;
        if(refilled&&!stored&&mod!=null&&Math.abs(mod.getAmount()+.06)<.00001)restored=true;
        if(p.serverLevel().getEntity(henry) instanceof Wayfarer w){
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
            log("LOCKER_DISK world="+scratch+" packArmour=0 feet="+saved);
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
                    saved.distanceToSqr(mc.player.position())<.04&&mc.player.getInventory().countItem(Items.IRON_CHESTPLATE)==0,"changed locker client");
            next();
        }
    }

    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    private void approach(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&henry.equals(w.getUUID())){
            if(!walk.face(mc,w.getX(),w.getY()+1.28,w.getZ())||!mc.player.hasLineOfSight(w)||w.distanceToSqr(mc.player)>8||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return;
            check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"refused Henry");
            next();return;
        }
    }
    private static void click(TravellerClient.Conversation ui,int slot){
        int x=InnPanel.centerX(ui.width,ui.height,slot),y=InnPanel.centerY(ui.width,ui.height,slot);
        check(ui.mouseClicked(x,y,0),"no usable inn slot "+slot);
        ui.mouseReleased(x,y,0);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        walk.stop(mc);
        if(++age>=2200)throw new IllegalStateException("locker timeout "+step+" screen="+mc.screen);
        if(step==Step.SAVE||step==Step.TITLE||step==Step.LOGIN){
            try{reload(mc);}catch(IOException e){throw new UncheckedIOException(e);}
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var ui=mc.screen instanceof TravellerClient.Conversation c?c:null;
        var v=ui==null?null:ui.innView();
        if(age%250==0)log("LOCKER_WAIT step="+step+" feet="+mc.player.position()+" screen="+mc.screen+
                " visits="+sessions+" reply="+(v==null?"-":v.status()));
        if(ui!=null&&(ui.innWaiting()||age<8))return false;
        switch(step){
            case STREET->{if(equipped&&walk.go(mc,.5,19.5,.31))next();}
            case DOOR->{if(walk.go(mc,-5.45,19.5,.29))next();}
            case ENTER->{if(walk.go(mc,-19.75,19.5,.32)&&mc.player.onGround())next();}
            case TALK,HELLO->approach(mc);
            case GREET,OPEN->{
                if(ui==null)break;
                check(v==null&&ui.innButton()!=null,"no conversation before inn counter");
                if(step==Step.OPEN||capture.test(mc,SHOTS.get(0))){press(ui,ui.innButton());next();}
            }
            case HEAVY->{
                if(v==null)break;
                check(v.slots().size()==9&&v.slots().stream().allMatch(ItemStack::isEmpty)&&
                        v.grams()==41000&&ItemStack.matches(v.pack().get(9),armour),"wrong initial chestplate");
                if(capture.test(mc,SHOTS.get(1))){click(ui,9);next();}
            }
            case STORED->{
                if(v==null||!light)break;
                check(v.grams()==32000&&v.pack().get(9).isEmpty()&&ItemStack.matches(v.slots().get(0),armour),
                        "wrong deposit or weight");
                if(capture.test(mc,SHOTS.get(2))){click(ui,-2);next();}
            }
            case ASK->{
                if(ui==null||v!=null)break;
                check(sessions==1&&!released,"original conversation was closed");
                press(ui,ui.innDirections());next();
            }
            case DIRECTIONS->{
                if(ui==null)break;
                check(ui.spoken().equals(Component.translatable("journey.crownatlas.household.green.talk"))&&
                        sessions==1&&!released,"wrong answer after storage "+ui.spoken());
                if(capture.test(mc,SHOTS.get(3))){ui.onClose();next();}
            }
            case LEAVE->{if(released&&walk.go(mc,-5.45,19.5,.3)&&mc.player.onGround())next();}
            case BACK->{if(refilled&&walk.go(mc,-19.75,19.5,.32)&&mc.player.onGround())next();}
            case REFUSED->{
                if(v==null)break;
                check(v.grams()==32000&&ItemStack.matches(v.slots().get(0),armour)&&
                        v.pack().size()==36&&v.pack().stream().noneMatch(ItemStack::isEmpty),"wrong full pack");
                if(capture.test(mc,SHOTS.get(4))){click(ui,36);next();}
            }
            case SPACE->{
                if(v==null)break;
                check("full".equals(v.status())&&v.grams()==32000&&ItemStack.matches(v.slots().get(0),armour)
                        &&v.pack().get(9).is(Items.COBBLESTONE),"failed refusal "+v.status());
                if(capture.test(mc,SHOTS.get(5))){click(ui,9);next();}
            }
            case TAKEN->{
                if(v==null)break;
                check(v.pack().get(9).isEmpty()&&v.slots().get(1).getCount()==64,"no space made");
                click(ui,36);next();
            }
            case FINISH->{
                if(v==null||!restored)break;
                check(v.grams()==41000&&v.slots().get(0).isEmpty()&&ItemStack.matches(v.pack().get(9),armour),
                        "missing chestplate after retry");
                if(capture.test(mc,SHOTS.get(6))){click(ui,-2);ui.onClose();next();}
            }
            case DONE->{return mc.screen==null&&released&&age>=15;}
            default->throw new IllegalStateException("unknown inn step "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        host(p,true);
        check(step==Step.DONE&&restored&&light&&refilled&&sessions==2&&released&&distance>87&&
                p.getInventory().countItem(Items.IRON_CHESTPLATE)==1&&ItemStack.matches(p.getInventory().getItem(9),armour)
                &&InnLocker.read(p).stream().noneMatch(i->i.is(Items.IRON_CHESTPLATE)),"incomplete inn proof");
        log("REGIONAL_LOCKER_OK grams=41000/32000/41000 directions=true rejoin=true full=true armour=1 silver=6 walked="+distance);
    }
}
