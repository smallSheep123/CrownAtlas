package qa.atlasproof;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.DirectoryLock;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.lwjgl.glfw.GLFW;
import static java.lang.Math.*;
import static qa.atlasproof.UpgradeRecord.*;

/** A packaged client opens only the private copy. Vanilla input, GUI hit
 * tests and read-only NBT samples. No CrownAtlas imports or commands. */
final class UpgradeProof {
    private UpgradeProof(){}
    private enum Step {
        LOGIN,OPEN_MAP,MAP,CLOSE_MAP,SETTLE,TO_ROAD,TO_FIRE,OPEN_ROLL,ROLL,CLOSE_ROLL,
        RETRACE,CENTRE,DESK,MARTIN,TRADE,GEAR,CLOSE_TRADE,SAVE,TITLE,REJOIN,END
    }
    private static final String TASK="journey.crownatlas.roadJob.",KIT="journey.crownatlas.kit.";
    private static final UUID MARTIN=UUID.nameUUIDFromBytes(
            "crownatlas/resident/minecraft:overworld/rye/merchant".getBytes(StandardCharsets.UTF_8));
    private static final String TARGET=System.getProperty("atlas.expectedVersion","");
    private static Path save,profile;
    private static UpgradeRecord state;
    private static Thread previousServer;
    private static Step step;
    private static int age,shots;
    private static boolean accepted;
    private static Vec3 desk,previous;
    private static float yaw,pitch;
    private static double walked;
    private static CompletableFuture<Void> audit;
    private static CompletableFuture<String> image;
    private static String file;

    private static void check(boolean ok,String reason){
        if(!ok)throw new IllegalStateException("upgrade "+step+": "+reason);
    }
    private static void next(Step to){step=to;age=0;}
    private static String verifyCopy(Minecraft mc)throws IOException{
        check(profile.equals(mc.gameDirectory.toPath().toAbsolutePath().normalize())&&
                profile.getParent().endsWith(".localbuild")&&profile.getFileName().toString().matches("forge-proof-[0-9]{1,3}")&&
                save.equals(save.toRealPath())&&save.getParent().equals(mc.getLevelSource().getBaseDir().toRealPath()),
                "not a private profile");
        var proof=Files.readString(profile.resolve("upgrade-copy.txt")).split("\n",2);
        check(proof.length==2&&supported(proof[0])&&proof[1].startsWith(save.getFileName()+" "+DEV+" ")&&
                proof[1].equals(Files.readString(save.resolve(".atlas-road-day"))),"not a survey copy");
        try(var paths=Files.walk(save)){
            for(var path:(Iterable<Path>)paths::iterator)check(path.equals(path.toRealPath())&&
                    (Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS)||Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)),
                    "linked save entry "+path);
        }
        return proof[0];
    }
    static void open(Minecraft mc,Path root,String world)throws IOException{
        check(world.startsWith("AtlasQA-")&&world.equals("AtlasQA-"+UUID.fromString(world.substring(8))),
                "not a survey name");
        profile=root;save=root.resolve("saves").resolve(world);
        String source=verifyCopy(mc);
        check(!Files.exists(save.resolve("session.lock"))&&mc.getUser().getName().equals("Dev"),"reused profile");
        var installed=ModList.get().getModContainerById("crownatlas").orElseThrow().getModInfo().getVersion().toString();
        check(installed.equals(TARGET)&&canUpgrade(source,TARGET)&&
                mc.options.renderDistance().get()==6&&mc.options.simulationDistance().get()==6,"map build or view distance");
        state=UpgradeRecord.read(save,source,null);
        enter(mc);
    }
    private static void enter(Minecraft mc){
        check(mc.screen instanceof TitleScreen&&mc.getOverlay()==null&&mc.level==null&&mc.player==null&&
                mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null,"not at title screen");
        accepted=false;
        next(Step.LOGIN);
        mc.createWorldOpenFlows().loadLevel(mc.screen,save.getFileName().toString());
    }
    private static void pose(Vec3 actual,float facing,float tilt,Vec3 target,float head,float look){
        check(actual.distanceToSqr(target)<.0025&&abs(Mth.wrapDegrees(facing-head))<.4&&abs(tilt-look)<.4,
                "wrong position or camera "+actual+" / "+facing+" / "+tilt);
    }
    private static void kit(Player p){
        var blade=p.getMainHandItem();
        check(DEV.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&
                !p.isInWaterOrBubble()&&!p.isInWall()&&blade.is(Items.IRON_SWORD)&&blade.getDamageValue()==state.wear()&&
                p.getInventory().countItem(Items.IRON_SWORD)==1&&p.getInventory().countItem(Items.BOW)==0&&
                p.getInventory().countItem(Items.ARROW)==0,"unexpected player or kit");
    }
    private static CompoundTag live(ServerLevel level,String key){
        SavedData data=level.getDataStorage().get(tag->{
            throw new IllegalStateException("not loaded by game: "+key);
        },key);
        check(data!=null,"missing live ledger "+key);
        return data.save(new CompoundTag());
    }
    private static void noEscort(Iterable<Entity> entities){
        for(var e:entities)if(e.isAlive())switch(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString()){
            case "crownatlas:road_fighter","crownatlas:road_mule","crownatlas:coach"->
                    throw new IllegalStateException("unexpected party or enemy: "+e);
        }
    }
    private static void inspect(Minecraft mc,String report){
        var host=mc.getSingleplayerServer();
        var point=mc.player.position();
        float head=mc.player.getYRot(),look=mc.player.getXRot();
        check(host!=null&&mc.isLocalServer()&&!host.isPublished()&&mc.getCurrentServer()==null&&
                host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save),"wrong integrated server");
        noEscort(mc.level.entitiesForRendering());
        var snapshot=state;
        audit=CompletableFuture.runAsync(()->{
            var level=host.overworld();var p=host.getPlayerList().getPlayer(DEV);
            check(host.getPlayerCount()==1&&p!=null&&host.isSingleplayerOwner(p.getGameProfile())&&
                    p.serverLevel()==level&&p.onGround()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                    level.getDifficulty()==Difficulty.NORMAL&&level.getSeed()==143748L&&
                    level.getSharedSpawnPos().equals(new BlockPos(0,84,64))&&
                    level.getChunkSource().getGenerator().getClass().getName().equals("cn.crownatlas.MapGenerator"),
                    "wrong world, owner, mode or seed");
            kit(p);
            pose(p.position(),p.getYRot(),p.getXRot(),point,head,look);
            check(stamp(p.getPersistentData()).equals(snapshot.receipt()),"lost recovery identity");
            noEscort(level.getAllEntities());
            snapshot.account(live(level,BOOK),live(level,CAMP),level.getGameTime());
            int known=snapshot.exploration(live(level,MAP));
            if(report.startsWith("merchant")){
                var clerk=level.getEntity(MARTIN);
                check(clerk!=null&&p.distanceToSqr(clerk)<=25&&p.hasLineOfSight(clerk),"not at Martin");
            }
            System.out.println("ATLAS_PROOF UPGRADE "+report+" feet="+point+" yaw="+head+" pitch="+look+
                    " cells="+known+" cooldown="+(snapshot.relief()-level.getGameTime()));
        },host);
    }
    private static void login(Minecraft mc)throws IOException{
        var server=mc.getSingleplayerServer();
        if(!accepted&&server==null&&mc.getCurrentServer()==null&&mc.screen instanceof ConfirmScreen prompt&&
                prompt.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))){
            verifyCopy(mc);
            for(var child:prompt.children())if(child instanceof AbstractButton b&&b.visible&&b.active&&
                    b.getMessage().equals(CommonComponents.GUI_PROCEED)){
                accepted=true;b.onPress();return;
            }
        }
        if(server==null||mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||
                mc.player.tickCount<40||!mc.player.onGround()||mc.levelRenderer.countRenderedChunks()<6)return;
        check(server.getRunningThread()!=previousServer&&save.getFileName().toString().equals(server.getWorldData().getLevelName()),
                "stale server or wrong world");
        var p=mc.player;
        kit(p);pose(p.position(),p.getYRot(),p.getXRot(),state.feet(),state.yaw(),state.pitch());
        boolean first=previousServer==null;
        inspect(mc,"login="+(first?1:2)+" silver=1 wear="+state.wear());
        if(first){
            shot(mc,"start");next(Step.OPEN_MAP);
        }else{
            press(GLFW.GLFW_KEY_K);next(Step.REJOIN);
        }
    }
    private static void reload(Minecraft mc)throws IOException{
        if(age<15||previousServer.isAlive()||mc.getSingleplayerServer()!=null||mc.level!=null||mc.player!=null||
                mc.getOverlay()!=null||!(mc.screen instanceof TitleScreen))return;
        verifyCopy(mc);
        check(Files.isRegularFile(save.resolve("session.lock"))&&!DirectoryLock.isLocked(save),"incomplete save");
        state=UpgradeRecord.read(save,TARGET,state);
        pose(state.feet(),state.yaw(),state.pitch(),desk,yaw,pitch);
        enter(mc);
    }
    private static void shot(Minecraft mc,String label){
        file="upgrade_"+label+".png";
        var task=new CompletableFuture<String>();image=task;
        Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),msg->task.complete(msg.getString()));
    }
    private static boolean pending(Minecraft mc)throws IOException{
        if(audit!=null){
            if(!audit.isDone())return true;
            audit.join();audit=null;
        }
        if(image!=null){
            if(!image.isDone())return true;
            var path=profile.resolve("screenshots").resolve(file);
            check(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&Files.size(path)>=23000,"screenshot "+image.join());
            image=null;shots++;
        }
        return false;
    }
    private static void press(int key){KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(key));}
    private static boolean named(Component text,String name){
        return text!=null&&text.getContents() instanceof TranslatableContents t&&t.getKey().equals(name);
    }
    private static boolean menu(Minecraft mc){
        return mc.screen!=null&&named(mc.screen.getTitle(),TASK+"title")&&!mc.screen.isPauseScreen();
    }
    private static AbstractButton button(Minecraft mc,String key){
        for(var child:mc.screen.children())if(child instanceof AbstractButton b&&b.visible&&named(b.getMessage(),key))
            return b;
        return null;
    }
    private static void gear(Minecraft mc){
        var b=button(mc,KIT+"open");
        check(b!=null&&b.active&&button(mc,TASK+"hire")!=null,"not a farm offer");
        var screen=mc.screen;
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(screen.getChildAt(x,y).orElse(null)==b&&screen.mouseClicked(x,y,0),"equipment row covered");
        screen.mouseReleased(x,y,0);
    }
    private static void emptyParty(Minecraft mc){
        check(menu(mc)&&button(mc,TASK+"close")!=null&&button(mc,KIT+"salvage")==null&&
                button(mc,"journey.crownatlas.party.setOut")==null&&button(mc,"journey.crownatlas.party.standDown")==null&&
                button(mc,TASK+"hire")==null&&button(mc,KIT+"open")==null,"camp claim or old party became available");
    }
    private static boolean look(Player p,double x,double y,double z){
        double dx=x-p.getX(),dz=z-p.getZ();
        float head=(float)toDegrees(atan2(-dx,dz));
        float tilt=(float)-toDegrees(atan2(y-p.getEyeY(),hypot(dx,dz)));
        p.turn(Mth.clamp(Mth.wrapDegrees(head-p.getYRot()),-12f,12f)/.15,
                Mth.clamp(tilt-p.getXRot(),-8f,8f)/.15);
        return abs(Mth.wrapDegrees(head-p.getYRot()))<3&&abs(tilt-p.getXRot())<4;
    }
    private static Entity merchant(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(MARTIN.equals(e.getUUID())){
            check(e.isAlive()&&named(e.getCustomName(),TASK+"hirer")&&
                    BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals("crownatlas:wayfarer"),
                    "not the grain seller");
            return e;
        }
        return null;
    }
    private static boolean walk(Minecraft mc,double x,double z){
        var p=mc.player;
        check(mc.screen==null&&!p.isSprinting(),"interrupted walk");
        var delta=p.position().subtract(previous);previous=p.position();
        check(delta.horizontalDistance()<.65&&abs(delta.y)<.86,"unexpected movement "+delta);
        walked+=delta.horizontalDistance();
        double remaining=hypot(x-p.getX(),z-p.getZ());
        if(remaining<=.33)return p.onGround()&&p.getDeltaMovement().horizontalDistance()<.01;
        if(look(p,x,p.getEyeY()-.09*remaining,z)){
            mc.options.keyUp.setDown(true);
            mc.options.keyJump.setDown(p.horizontalCollision&&p.onGround());
        }
        return false;
    }
    static String tick(Minecraft mc)throws IOException{
        if(++age%200==0)System.out.println("ATLAS_PROOF COPY step="+step+" age="+age+
                " pos="+(mc.player==null?"-":mc.player.position())+
                " screen="+(mc.screen==null?"-":mc.screen.getTitle().getString()));
        check(age<1600,"timeout");
        if(pending(mc))return null;
        if(step==Step.TITLE){reload(mc);return null;}
        if(step==Step.LOGIN){login(mc);return null;}
        check(mc.level!=null&&mc.player!=null&&mc.getSingleplayerServer()!=null,"left local server");
        var p=mc.player;
        kit(p);
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
        if(step.ordinal()<=Step.SETTLE.ordinal())
            pose(p.position(),p.getYRot(),p.getXRot(),state.feet(),state.yaw(),state.pitch());
        switch(step){
            case OPEN_MAP->{press(GLFW.GLFW_KEY_M);next(Step.MAP);}
            case MAP->{
                if(mc.screen==null||age<12)break;
                check(mc.screen.getTitle().getString().equals("Travel Map")&&!mc.screen.isPauseScreen(),"M closed or wrong screen");
                shot(mc,"map");next(Step.CLOSE_MAP);
            }
            case CLOSE_MAP->{
                check(mc.screen.keyPressed(GLFW.GLFW_KEY_M,0,0),"M could not close map");
                next(Step.SETTLE);
            }
            case SETTLE->{
                check(mc.screen==null&&p.onGround(),"map reopened");
                if(age<12)break;
                System.out.println("ATLAS_PROOF UPGRADE map=true stationary=true");
                previous=p.position();next(Step.TO_ROAD);
            }
            case TO_ROAD->{if(walk(mc,96.5,1.5))next(Step.TO_FIRE);}
            case TO_FIRE->{if(walk(mc,96.5,9.35))next(Step.OPEN_ROLL);}
            case OPEN_ROLL->{
                if(!look(p,96.5,85.2,12.5)||age<14)break;
                check(p.distanceToSqr(96.5,85,12.5)<16,"too far from the fire");
                press(GLFW.GLFW_KEY_K);next(Step.ROLL);
            }
            case ROLL->{
                if(!menu(mc)||age<12)break;
                emptyParty(mc);
                inspect(mc,"cleared=3 claim=false followers=0");
                shot(mc,"camp");next(Step.CLOSE_ROLL);
            }
            case CLOSE_ROLL->{
                check(mc.screen.keyPressed(GLFW.GLFW_KEY_K,0,0),"K did not close roster");next(Step.RETRACE);
            }
            case RETRACE->{if(walk(mc,96.5,1.5))next(Step.CENTRE);}
            case CENTRE->{if(walk(mc,.5,.5))next(Step.DESK);}
            case DESK->{
                if(!walk(mc,2.34,47.35))break;
                check(walked>180&&walked<202,"wrong travel distance "+walked);
                next(Step.MARTIN);
            }
            case MARTIN->{
                var clerk=merchant(mc);
                if(clerk==null||!look(p,clerk.getX(),clerk.getY()+1.17,clerk.getZ())||age<12||
                        !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=clerk)break;
                check(p.distanceToSqr(clerk)<16&&p.hasLineOfSight(clerk),"shop out of reach");
                KeyMapping.click(mc.options.keyUse.getKey());next(Step.TRADE);
            }
            case TRADE->{
                if(!menu(mc)||age<10)break;
                gear(mc);next(Step.GEAR);
            }
            case GEAR->{
                if(!menu(mc)||age<8)break;
                check(button(mc,KIT+"back")!=null&&button(mc,KIT+"bow")!=null&&button(mc,KIT+"sell")==null,
                        "sold bow offered for sale again");
                inspect(mc,"merchant=Martin resale=false");
                shot(mc,"merchant");next(Step.CLOSE_TRADE);
            }
            case CLOSE_TRADE->{
                check(mc.screen.keyPressed(GLFW.GLFW_KEY_K,0,0),"K did not close shop");next(Step.SAVE);
            }
            case SAVE->{
                if(age<15||mc.screen!=null||mc.getOverlay()!=null||!p.onGround()||p.getDeltaMovement().horizontalDistance()>.006)break;
                desk=p.position();yaw=p.getYRot();pitch=p.getXRot();
                previousServer=mc.getSingleplayerServer().getRunningThread();
                next(Step.TITLE);
                mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
            }
            case REJOIN->{
                if(!menu(mc)||age<14)break;
                pose(p.position(),p.getYRot(),p.getXRot(),desk,yaw,pitch);
                emptyParty(mc);shot(mc,"rejoin");next(Step.END);
            }
            case END->{
                if(age<38)break;
                emptyParty(mc);noEscort(mc.level.entitiesForRendering());
                check(shots==5&&mc.screen.keyPressed(GLFW.GLFW_KEY_K,0,0),"last roster");
                return "upgrade=true silver=1 wear="+state.wear()+" bows=0 fighters=0 claim=false resale=false rejoin=true shots=5"+
                        " metres="+walked+" world="+save.getFileName();
            }
            default->throw new IllegalStateException("unexpected "+step);
        }
        return null;
    }
}
