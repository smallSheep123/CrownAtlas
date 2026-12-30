package cn.crownatlas;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Exercise vanilla integrated-server shutdown and reload twice. No fixtures
 * in the player's NBT, train clock, purse or contract. The run-specific marker
 * only authenticates the scratch path before opening it again. */
final class AtlasSmokePackResume {
    private enum Phase { RUN, MENU, LOGIN, PAIR, VISIBLE }
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final UUID owner;
    private volatile Phase phase=Phase.RUN;
    private PackRoad.Clock clock;
    private CompoundTag receipt;
    private Thread previous;
    private Vec3 feet;
    private float yaw,pitch;
    private boolean accepted;
    private int idle,wait,frames;
    private volatile int rounds;

    AtlasSmokePackResume(Minecraft mc,Path path,String name,long worldSeed)throws IOException{
        save=path;scratch=name;seed=worldSeed;owner=mc.player.getUUID();
        marker=save.resolve(".atlas-pack");token=scratch+" "+owner+" "+UUID.randomUUID();
        identity(mc,false);
        check(valid(mc.getSingleplayerServer()),"wrong scratch server");
        Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
    }
    private boolean valid(MinecraftServer s){
        return s!=null&&s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                s.getWorldData().getLevelName().equals(scratch)&&s.overworld().getSeed()==seed&&
                s.overworld().getChunkSource().getGenerator() instanceof MapGenerator;
    }
    private void identity(Minecraft mc,boolean marked)throws IOException{
        var game=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                game.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                game.getParent().endsWith(".localbuild")&&game.toRealPath().equals(game)&&
                mc.getLevelSource().getBaseDir().toRealPath().equals(game.resolve("saves"))&&
                save.equals(game.resolve("saves").resolve(scratch))&&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&
                save.equals(save.toRealPath()),"wrong QA path");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&
                Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"scratch marker lost");
    }
    boolean offline(){return phase==Phase.MENU||phase==Phase.LOGIN;}
    boolean awaitingPair(){return phase==Phase.PAIR;}
    boolean complete(){return rounds==3&&phase==Phase.RUN;}
    boolean holding(int left,boolean deferred,boolean paid){
        return phase==Phase.RUN&&(rounds==0&&left==36||rounds==1&&deferred||rounds==2&&paid);
    }
    void pause(Minecraft mc,Vec3 witness)throws IOException{
        var p=mc.player;
        if(!p.onGround()||p.getDeltaMovement().horizontalDistance()>.006){idle=0;return;}
        if(++idle<8)return;
        var s=mc.getSingleplayerServer();
        identity(mc,true);
        check(valid(s)&&mc.isLocalServer()&&mc.getCurrentServer()==null&&mc.screen==null&&
                p.getUUID().equals(owner)&&p.position().distanceToSqr(witness)<.04,"unsafe logout");
        previous=s.getRunningThread();feet=p.position();yaw=p.getYRot();pitch=p.getXRot();
        log("PACK_JOB_QUIT n="+(rounds+1)+" feet="+feet);
        accepted=false;idle=wait=frames=0;phase=Phase.MENU;
        mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
    }
    private CompoundTag disk(String name)throws IOException{
        var file=save.resolve(name);
        check(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.equals(file.toRealPath()),"missing "+name);
        return NbtIo.readCompressed(file.toFile());
    }
    private void read(Minecraft mc)throws IOException{
        identity(mc,true);
        try(var files=Files.walk(save)){
            check(files.noneMatch(Files::isSymbolicLink),"redirected save");
        }
        check(Files.isRegularFile(save.resolve("session.lock"),LinkOption.NOFOLLOW_LINKS)&&
                !DirectoryLock.isLocked(save),"old server still holds save");
        var world=disk("level.dat").getCompound("Data");
        var p=world.getCompound("Player");
        var pos=p.getList("Pos",Tag.TAG_DOUBLE);var look=p.getList("Rotation",Tag.TAG_FLOAT);
        check(scratch.equals(world.getString("LevelName"))&&world.getCompound("WorldGenSettings").getLong("seed")==seed&&
                owner.equals(p.getUUID("UUID"))&&pos.size()==3&&look.size()==2,"wrong save or owner");
        var diskFeet=new Vec3(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2));
        check(feet.distanceToSqr(diskFeet)<.04,"feet moved on quit");feet=diskFeet;
        facing(look.getFloat(0),look.getFloat(1));
        var train=disk("data/"+PackTrain.KEY+".dat").getCompound("data");
        clock=PackRoad.Clock.read(train);
        check(clock!=null&&clock.now().east()&&clock.now().grain()&&train.getLong("laps")==0&&
                Math.abs(world.getLong("Time")-train.getLong("time"))<8,"wrong road timetable");
        var book=disk("data/crownatlas_voyages_v1.dat").getCompound("data");
        receipt=book.getCompound(PackWork.KEY);verify(VoyageBook.read(book));
        log("PACK_JOB_DISK n="+(rounds+1)+" phase="+clock.phase+" feet="+feet+" task="+receipt);
    }
    private void facing(float y,float x){
        check(abs(IEEEremainder(y-yaw,360))<.05&&abs(x-pitch)<.05,"changed view on rejoin");
    }
    private void verify(VoyageBook book){
        var live=new CompoundTag();book.packWork.write(live);
        check(!book.locked()&&live.getCompound(PackWork.KEY).equals(receipt)&&!receipt.isEmpty()&&
                book.onFoot(owner)==0&&book.coins(owner)==(rounds<2?6:8),"changed purse or invalid task");
        if(rounds==0)check(owner.equals(book.packWork.helper())&&book.packWork.left()==36&&
                receipt.getInt("walked")>=3600&&receipt.getInt("walked")<4800&&
                receipt.getLong("leg")==1&&!receipt.getBoolean("warned"),"lost first half");
        else if(rounds==1){
            var claim=book.packWork.offer(owner,1,45000,true);
            check(book.packWork.helper()==null&&book.packWork.owes(owner)&&receipt.getInt("v")==2&&
                    receipt.getLong("closed")==1&&receipt.getLong("paid")==0&&claim!=null&&
                    claim.leg()==1&&claim.choice()==PackWork.Choice.CLAIM,"lost uncollected wage");
        }else check(book.packWork.helper()==null&&receipt.getLong("paid")==1&&
                book.packWork.offer(owner,1,45000,true)==null,"paid work offered twice");
    }
    boolean reloading(Minecraft mc)throws IOException{
        var state=phase;
        if(state==Phase.RUN)return false;
        check(++wait<2000,"pack reload timeout "+state+" "+mc.screen);
        if(state==Phase.MENU){
            if(wait<15||previous.isAlive()||mc.level!=null||mc.player!=null||mc.getSingleplayerServer()!=null||
                    mc.getOverlay()!=null)return true;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"unsafe rejoin");
            read(mc);phase=Phase.LOGIN;
            mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
            return true;
        }
        if(state==Phase.LOGIN&&!accepted&&mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null&&
                mc.screen instanceof ConfirmScreen prompt&&prompt.getTitle().equals(
                        Component.translatable("selectWorld.backupQuestion.experimental"))){
            identity(mc,true);
            for(var item:prompt.children())if(item instanceof Button b&&b.visible&&b.active&&
                    b.getMessage().equals(CommonComponents.GUI_PROCEED)){accepted=true;b.onPress();break;}
        }
        return state!=Phase.VISIBLE||mc.screen!=null;
    }
    void login(ServerPlayer p){
        var s=p.serverLevel().getServer();
        check(phase==Phase.LOGIN&&valid(s)&&s.getRunningThread()!=previous&&s.isSingleplayerOwner(p.getGameProfile())&&
                owner.equals(p.getUUID())&&p.position().distanceToSqr(feet)<.0004,"changed login");
        facing(p.getYRot(),p.getXRot());
        verify(VoyageBook.get(p.serverLevel()));
        phase=Phase.PAIR;
    }
    void pair(ServerPlayer p,Wayfarer guide,PackMule mule){
        check(phase==Phase.PAIR&&p.position().distanceToSqr(feet)<.04,"unexpected restart displacement");
        var level=p.serverLevel();var budget=PackTrain.budget(level);
        int people=0,animals=0;
        for(var e:level.getAllEntities()){
            if(e instanceof Wayfarer w&&PackRoad.GUIDE.equals(w.identity()))people++;
            if(e instanceof PackMule)animals++;
        }
        var a=clock.now().guide();var b=clock.now().mule();
        check(budget!=null&&budget.present()&&budget.phase()==clock.phase&&people==1&&animals==1&&
                hypot(a.x()-guide.getX(),a.z()-guide.getZ())<.03&&
                hypot(b.x()-mule.getX(),b.z()-mule.getZ())<.03,"moved or duplicate pair "+budget);
        log("PACK_JOB_REJOIN n="+(rounds+1)+" guide="+guide.getUUID()+" mule="+mule.getUUID()+
                " feet="+p.position()+" guideAt="+guide.position()+" muleAt="+mule.position()+" phase="+clock.phase);
        phase=Phase.VISIBLE;
    }
    String label(){return rounds==0?"resume":rounds==1?"owed":"receipt";}
    boolean shown(){return phase==Phase.VISIBLE;}
    boolean ready(Minecraft mc,Wayfarer a,PackMule b,UUID guide,UUID beast){
        var p=mc.player;
        check(owner.equals(p.getUUID())&&p.position().distanceToSqr(feet)<.04&&
                a.getUUID().equals(guide)&&
                b.getUUID().equals(beast),"client pair or feet changed");
        facing(p.getYRot(),p.getXRot());return ++frames>=8&&p.onGround();
    }
    void seen(){rounds++;phase=Phase.RUN;}
}
