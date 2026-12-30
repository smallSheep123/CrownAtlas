package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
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
import static cn.crownatlas.EscortLedger.*;

/** Reopen only the marked solo QA world. No editing of the ledger or
 * player data. Read all four equipped slots from disk before login. */
final class AtlasSmokeMailSave {
    private enum Step { STILL, TITLE, LOGIN, DONE }
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final UUID owner;
    private final Thread old;
    private volatile Step step=Step.STILL;
    private int ticks,idle;
    private boolean accepted;
    private Vec3 feet;
    private CompletableFuture<Boolean> audit;

    AtlasSmokeMailSave(Minecraft mc,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        var s=mc.getSingleplayerServer();
        check(Boolean.getBoolean("atlas.smoke")&&s!=null&&mc.player!=null&&mc.isLocalServer()
                &&mc.getCurrentServer()==null&&mc.player.isAlive(),"not a local QA trip");
        owner=mc.player.getUUID();
        old=s.getRunningThread();
        marker=save.resolve(".atlas-mail-paid");
        token=scratch+" "+owner+" "+UUID.randomUUID();
    }

    private void identify(Minecraft mc,boolean marked)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))
                &&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")
                &&home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())
                &&home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())
                &&save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())
                &&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong mail scratch location");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&marker.equals(marker.toRealPath())
                &&Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"wrong trip marker");
    }

    private ServerPlayer host(MinecraftServer s,boolean back){
        var p=s.getPlayerList().getPlayer(owner);
        check(p!=null&&p.isAlive()&&s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1
                &&p.serverLevel()==s.overworld()&&s.overworld().getChunkSource().getGenerator() instanceof MapGenerator g
                &&g.start==FirstStop.MAIN&&s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)
                &&s.getWorldData().getLevelName().equals(scratch)&&s.overworld().getSeed()==seed
                &&(s.getRunningThread()!=old)==back&&p.onGround()&&!p.isPassenger()&&!p.getAbilities().flying,"wrong mail host");
        return p;
    }
    private void ledger(VoyageBook b){
        var c=b.escorts.live(owner);
        check(!b.locked()&&b.coins(owner)==3&&c!=null&&c.stage==Stage.HOME&&c.last==Result.DELIVERED&&
                c.delivered==1&&c.failed==0&&c.count()==0&&c.run==null,"mail charged twice or missing delivery");
    }
    private boolean inspect(MinecraftServer s,boolean back){
        if(audit==null)audit=CompletableFuture.supplyAsync(()->{
            var p=host(s,back);
            ledger(VoyageBook.get(p.serverLevel()));
            check(p.position().distanceToSqr(feet)<.04&&AtlasSmokeRyeMail.wearing(p,true),"equipment lost on server");
            return true;
        },s);
        if(!audit.isDone())return false;
        audit.join();audit=null;return true;
    }
    private void read(Minecraft mc)throws IOException{
        identify(mc,true);
        Files.walkFileTree(save,new SimpleFileVisitor<>(){
            @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes a)throws IOException{
                check(dir.equals(dir.toRealPath()),"redirected mail directory");
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes a)throws IOException{
                check(a.isRegularFile()&&file.equals(file.toRealPath()),"redirected mail file");
                return FileVisitResult.CONTINUE;
            }
        });
        check(Files.isRegularFile(save.resolve("session.lock"),LinkOption.NOFOLLOW_LINKS)
                &&!DirectoryLock.isLocked(save),"trip still saving");
        var world=NbtIo.readCompressed(save.resolve("level.dat").toFile()).getCompound("Data");
        var player=world.getCompound("Player");
        var at=player.getList("Pos",Tag.TAG_DOUBLE);
        check(scratch.equals(world.getString("LevelName"))&&world.getCompound("WorldGenSettings").getLong("seed")==seed
                &&owner.equals(player.getUUID("UUID"))&&at.size()==3&&player.getFloat("Health")>0
                &&feet.distanceToSqr(at.getDouble(0),at.getDouble(1),at.getDouble(2))<.04,"wrong saved host");
        feet=new Vec3(at.getDouble(0),at.getDouble(1),at.getDouble(2));
        var raw=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
        ledger(VoyageBook.read(raw));
        int mask=0;
        var slots=player.getList("Inventory",Tag.TAG_COMPOUND);
        for(int i=0;i<slots.size();i++){
            var entry=slots.getCompound(i);
            int index=(entry.getByte("Slot")&255)-100;
            var stack=ItemStack.of(entry);
            if(index<0||index>3)continue;
            check((mask&(1<<index))==0&&AtlasSmokeRyeMail.piece(index,stack)&&stack.getDamageValue()==0,
                    "wrong saved iron item slot="+index);
            mask|=1<<index;
        }
        check(mask==15,"saved iron set incomplete");
        log("RYE_MAIL_DISK silver=3 slots=4 feet="+feet);
    }
    boolean rejoin(Minecraft mc){
        try{return tick(mc);}catch(IOException e){throw new UncheckedIOException(e);}
    }
    private boolean tick(Minecraft mc)throws IOException{
        check(++ticks<2000,"mail rejoin timeout "+step+" "+mc.screen);
        var s=mc.getSingleplayerServer();
        if(step==Step.TITLE){
            if(++idle<15||old.isAlive()||s!=null||mc.level!=null||mc.player!=null||mc.getOverlay()!=null)return false;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"not back at title");
            read(mc);step=Step.LOGIN;
            mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
            return false;
        }
        if(step==Step.LOGIN){
            if(!accepted&&s==null&&mc.getCurrentServer()==null&&mc.screen instanceof ConfirmScreen prompt
                    &&prompt.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))){
                identify(mc,true);
                for(var w:prompt.children())if(w instanceof Button b&&b.visible&&b.active
                        &&b.getMessage().equals(CommonComponents.GUI_PROCEED)){
                    accepted=true;b.onPress();return false;
                }
            }
            if(s==null||mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null)return false;
            identify(mc,true);
            check(s.getRunningThread()!=old&&owner.equals(mc.player.getUUID())&&
                    mc.player.position().distanceToSqr(feet)<.04&&mc.player.isAlive(),"mail owner or position changed");
            if(!mc.player.onGround()||mc.player.tickCount<12)return false;
            if(!AtlasSmokeRyeMail.wearing(mc.player,true)||!inspect(s,true))return false;
            log("RYE_MAIL_REJOIN silver=3 slots=4 armour=15 feet="+mc.player.position());
            step=Step.DONE;
            return true;
        }
        check(step==Step.STILL&&s!=null&&s.getRunningThread()==old&&mc.player!=null&&mc.level!=null,"lost mail server");
        var p=mc.player;
        if(mc.screen!=null||mc.getOverlay()!=null||!p.onGround()||p.getDeltaMovement().horizontalDistance()>.006){
            idle=0;return false;
        }
        if(++idle<8)return false;
        identify(mc,false);
        if(!AtlasSmokeRyeMail.wearing(p,true))return false;
        if(feet==null)feet=p.position();
        if(!inspect(s,false))return false;
        check(p.position().distanceToSqr(feet)<.04,"moved while checking iron");
        Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
        identify(mc,true);idle=0;step=Step.TITLE;
        mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        return false;
    }
    boolean done(){return step==Step.DONE;}
}
