package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.CompletableFuture;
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

/** Reopen only the marked solo QA world. No editing of the ledger or
 * player data. The single commercial time advance occurs before exit. */
final class AtlasSmokeBillSave {
    private enum Step { STILL, TITLE, LOGIN, DONE }
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final UUID owner;
    private final Thread old;
    private Step step=Step.STILL;
    private int ticks,idle;
    private boolean accepted;
    private Vec3 feet;
    private Consignment.Entry paid;
    private final AtlasSmokeBerthSave berth;

    AtlasSmokeBillSave(Minecraft mc,Path save,String scratch,long seed){
        this(mc,save,scratch,seed,null);
    }
    AtlasSmokeBillSave(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeBerthSave berth){
        this.berth=berth;
        this.save=save;this.scratch=scratch;this.seed=seed;
        var s=mc.getSingleplayerServer();
        check(Boolean.getBoolean("atlas.smoke")&&s!=null&&mc.player!=null&&mc.isLocalServer()
                &&mc.getCurrentServer()==null&&mc.player.isAlive(),"not a local QA trip");
        owner=mc.player.getUUID();
        old=s.getRunningThread();
        marker=save.resolve(berth==null?".atlas-bill-paid":".atlas-berth-passenger");
        token=scratch+" "+owner+" "+UUID.randomUUID();
    }

    private void identify(Minecraft mc,boolean marked)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))
                &&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")
                &&home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())
                &&home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())
                &&save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())
                &&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong bill scratch location");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&marker.equals(marker.toRealPath())
                &&Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"wrong trip marker");
    }

    private ServerPlayer host(MinecraftServer s,boolean back){
        var p=s.getPlayerList().getPlayer(owner);
        check(p!=null&&p.isAlive()&&s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1
                &&p.serverLevel()==s.overworld()&&s.overworld().getChunkSource().getGenerator() instanceof MapGenerator g
                &&g.start==FirstStop.SALT&&s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)
                &&s.getWorldData().getLevelName().equals(scratch)&&s.overworld().getSeed()==seed
                &&(s.getRunningThread()!=old)==back&&p.onGround()&&!p.isPassenger()&&!p.getAbilities().flying,"wrong bill host");
        return p;
    }
    private long ledger(VoyageBook b){
        check(paid!=null&&!b.locked()&&b.contract(owner)==null&&b.consignment.active(owner)==null&&
                paid.equals(b.consignment.report(owner))&&b.market().pack(owner).isEmpty()&&b.onFoot(owner)==0&&
                b.coins(owner)==4+paid.payout(),"repeated settlement or incorrect receipt");
        return b.coins(owner);
    }
    CompletableFuture<Long> audit(Minecraft mc,Vec3 desk,long serial,long number,boolean advance){
        try{identify(mc,step==Step.DONE);}catch(IOException e){throw new UncheckedIOException(e);}
        var s=mc.getSingleplayerServer();
        check(s!=null&&mc.isLocalServer()&&mc.getCurrentServer()==null,"not in the bill world");
        return CompletableFuture.supplyAsync(()->{
            var p=host(s,step==Step.DONE);
            var level=p.serverLevel();
            var b=VoyageBook.get(level);
            var now=level.getGameTime();
            check(p.position().distanceToSqr(desk)>64,"still at the counter");
            if(advance){
                var entry=b.consignment.active(owner);
                long clock=b.travelTime(now);
                check(paid==null&&step==Step.STILL&&entry!=null&&entry.number()==number&&entry.owner().equals(owner)
                        &&entry.stage()==Consignment.Stage.OUT&&entry.bale().serial()==serial&&entry.bale().good()==Freight.Good.SALT
                        &&entry.bale().cord()==Freight.Cord.BLUE&&entry.back()>clock&&entry.back()<=clock+65000&&
                        !b.locked()&&b.coins(owner)==4&&b.contract(owner)==null&&b.market().pack(owner).isEmpty()
                        &&b.onFoot(owner)==0,"wrong outgoing custody");
                log("BILL_OUT order="+number+" serial="+serial+" silver=4 distance="+Math.sqrt(p.position().distanceToSqr(desk)));
                b.advancePassage(level,65000);
                check(level.getGameTime()==now&&b.travelTime(now)==clock+65000,"wrong passage advance");
                paid=b.consignment.report(owner);
                check(paid!=null&&paid.number()==number&&paid.bale().equals(entry.bale())&&paid.stage()==Consignment.Stage.PAID
                        &&!paid.cancelled()&&paid.price()==5&&paid.fee()==1&&paid.loss()>=0&&paid.loss()<=1,"wrong payout "+paid);
                log("BILL_ROUND_TRIP simulated=65000 payout="+paid.payout()+" silver="+ledger(b));
            }
            long cash=ledger(b);
            b.atMarket(now);b.atMarket(now);
            check(ledger(b)==cash,"duplicate turnover");
            return cash;
        },s);
    }

    private void read(Minecraft mc)throws IOException{
        identify(mc,true);
        Files.walkFileTree(save,new SimpleFileVisitor<>(){
            @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes a)throws IOException{
                check(dir.equals(dir.toRealPath()),"redirected bill directory");
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes a)throws IOException{
                check(a.isRegularFile()&&file.equals(file.toRealPath()),"redirected bill file");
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
                &&(berth!=null||feet.distanceToSqr(at.getDouble(0),at.getDouble(1),at.getDouble(2))<.04),"wrong saved host");
        feet=new Vec3(at.getDouble(0),at.getDouble(1),at.getDouble(2));
        var raw=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
        if(berth!=null){berth.disk(world,raw,feet);return;}
        log("BILL_DISK order="+paid.number()+" silver="+ledger(VoyageBook.read(raw))+" feet="+feet);
    }
    boolean rejoin(Minecraft mc){
        try{return tick(mc);}catch(IOException e){throw new UncheckedIOException(e);}
    }
    private boolean tick(Minecraft mc)throws IOException{
        check(++ticks<2000,"bill rejoin timeout "+step+" "+mc.screen);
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
            if(berth!=null){
                check(s.getRunningThread()!=old,"same passenger host");
                if(!berth.tracked(mc,s,feet))return false;
                step=Step.DONE;
                return true;
            }
            check(s.getRunningThread()!=old&&owner.equals(mc.player.getUUID())&&
                    mc.player.position().distanceToSqr(feet)<.04&&mc.player.isAlive(),"bill owner or position changed");
            if(!mc.player.onGround()||mc.player.tickCount<12)return false;
            log("BILL_REJOIN order="+paid.number()+" feet="+mc.player.position());
            step=Step.DONE;
            return true;
        }
        check(step==Step.STILL&&s!=null&&s.getRunningThread()==old&&mc.player!=null&&mc.level!=null,"lost bill server");
        var p=mc.player;
        if(mc.screen!=null||mc.getOverlay()!=null||!p.onGround()||p.getDeltaMovement().horizontalDistance()>.006){
            idle=0;return false;
        }
        if(++idle<8)return false;
        identify(mc,false);
        feet=p.position();
        Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
        identify(mc,true);idle=0;step=Step.TITLE;
        if(berth!=null)berth.depart(feet);
        mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        return false;
    }
    long verified(ServerPlayer p){
        check(step==Step.DONE&&host(p.serverLevel().getServer(),true)==p&&p.position().distanceToSqr(feet)<.04,
                "not the same host after real rejoin");
        return ledger(VoyageBook.get(p.serverLevel()));
    }
}
