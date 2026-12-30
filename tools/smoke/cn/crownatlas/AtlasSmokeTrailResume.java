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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** Client tick helper for a fork stop or a paused convoy after the battle. No route dispatch, placement,
 * save editing or retained server/player reference across the title screen. */
final class AtlasSmokeTrailResume {
    private enum Step { STILL, QUIT, TITLE, LOGIN, PARTY, DONE }
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final UUID owner;
    private final Thread old;
    private final AtlasSmokeRyeLoot loot;
    private volatile Step step=Step.STILL;
    private int ticks,idle,stable;
    private boolean accepted;
    private CompletableFuture<Snapshot> reading;
    private Snapshot before,disk,after;
    private Vec3 feet;

    AtlasSmokeTrailResume(Minecraft mc,Path save,String scratch,long seed){
        this(mc,save,scratch,seed,null);
    }
    AtlasSmokeTrailResume(Minecraft mc,Path save,String scratch,long seed,AtlasSmokeRyeLoot loot){
        this.loot=loot;
        this.save=save;this.scratch=scratch;this.seed=seed;
        var s=mc.getSingleplayerServer();
        check(Boolean.getBoolean("atlas.smoke")&&s!=null&&mc.player!=null&&mc.isLocalServer()
                &&mc.getCurrentServer()==null&&mc.player.isAlive(),"not a local QA trip");
        owner=mc.player.getUUID();
        old=s.getRunningThread();
        marker=save.resolve(loot==null?".atlas-trail-fork":".atlas-trail-loot");
        token=scratch+" "+owner+" "+UUID.randomUUID();
    }
    boolean done(){return step==Step.DONE;}

    private void identify(Minecraft mc,boolean marked)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))
                &&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")
                &&home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())
                &&home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())
                &&save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())
                &&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong trail scratch location");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&marker.equals(marker.toRealPath())
                &&Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"wrong trip marker");
    }

    // At a fork no marching, meal or order can advance. Only in-world
    // separation and head turns may still change the last feet snapshots.
    private record Snapshot(CompoundTag record,long silver,Set<UUID> party,Set<UUID> picket){}
    private Snapshot snapshot(VoyageBook b,ServerPlayer p){
        var c=b.escorts.live(owner);
        check(!b.locked()&&c!=null&&c.run!=null&&c.ate&&c.ticks==MEAL
                &&c.hp[MULE]>0&&c.absent==0,"missing caravan or meal");
        if(loot==null)check(c.stage==Stage.FORK&&c.count()>0,"missing fork");
        else loot.audit(c,p);
        var root=new CompoundTag();
        EscortSave.write(root,b.escorts);
        var rows=root.getCompound(EscortSave.KEY).getList("records",Tag.TAG_COMPOUND);
        check(rows.size()==1&&rows.getCompound(0).getUUID("owner").equals(owner),"not the host contract");
        var row=rows.getCompound(0);
        var party=new HashSet<UUID>();
        for(int i=0;i<=MULE;i++){
            if(c.hp[i]<=0)continue;
            check(c.feet[i]!=null,"unsaved actor "+i);
            row.remove("at"+i);
            if(p==null)continue;
            var level=p.serverLevel();
            UUID id=i==MULE?RoadMule.id(level,c.run):RoadFighter.id(level,c.run,i);
            var actor=level.getEntity(id);
            if(actor==null)return null;
            check(actor instanceof LivingEntity a&&a.isAlive()&&a.getHealth()==c.hp[i]&&a.distanceToSqr(p)<32*32
                    &&(i==MULE?a instanceof RoadMule m&&owner.equals(m.owner())&&c.run.equals(m.run())
                    :a instanceof RoadFighter f&&i==f.slot()&&c.run.equals(f.run())&&owner.equals(f.owner())
                    &&f.gear()==(c.kit(i)?1:0)),"different road actor "+i);
            party.add(id);
        }
        Set<UUID> picket=Set.of();
        if(p!=null){
            int nearby=p.serverLevel().getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(32),
                    a->a instanceof RoadMule||a instanceof RoadFighter f&&!f.raider()).size();
            check(nearby==party.size()&&nearby==c.count()+1,"duplicate guards or mule "+nearby);
            if(loot==null){
                picket=AtlasSmokeCamp.picket(p,c);
                if(picket==null)return null;
            }
        }
        return new Snapshot(row,b.coins(owner),Set.copyOf(party),picket);
    }
    private Snapshot sample(MinecraftServer s,boolean back){
        var p=s.getPlayerList().getPlayer(owner);
        check(p!=null&&p.isAlive()&&s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1
                &&p.serverLevel()==s.overworld()&&s.overworld().getChunkSource().getGenerator() instanceof MapGenerator
                &&s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)
                &&s.getWorldData().getLevelName().equals(scratch)&&s.overworld().getSeed()==seed
                &&(s.getRunningThread()!=old)==back&&p.position().distanceToSqr(feet)<.04,"wrong fork server or feet");
        return snapshot(VoyageBook.get(p.serverLevel()),p);
    }
    private void read(Minecraft mc)throws IOException{
        identify(mc,true);
        Files.walkFileTree(save,new SimpleFileVisitor<>(){
            @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes a)throws IOException{
                check(dir.equals(dir.toRealPath()),"redirected trail directory");
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes a)throws IOException{
                check(a.isRegularFile()&&file.equals(file.toRealPath()),"redirected trail file");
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
        disk=snapshot(VoyageBook.read(raw),null);
        if(loot!=null){
            var camp=NbtIo.readCompressed(save.resolve("data/crownatlas_green_picket.dat").toFile()).getCompound("data");
            loot.disk(player,camp,world.getLong("Time"));
        }
        check(before.record.equals(disk.record)&&before.silver==disk.silver,"changed escort on disk "+disk);
        report("DISK",disk);
    }
    private void report(String where,Snapshot sample){
        var r=sample.record;
        log("TRAIL_"+where+" world="+scratch+" owner="+owner+" run="+r.getUUID("run")
                +" metres="+r.getDouble("metres")+" food="+r.getInt("food")+" ate="+r.getBoolean("ate")
                +" morale="+r.getInt("morale")+" silver="+sample.silver+" feet="+feet+" party="+sample.party);
    }
    boolean drive(Minecraft mc){
        try{return tick(mc);}catch(IOException e){throw new UncheckedIOException(e);}
    }
    private boolean tick(Minecraft mc)throws IOException{
        if(done())return true;
        check(++ticks<2000,"escort rejoin timeout "+step+" "+mc.screen);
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
            identify(mc,true);step=Step.PARTY;
        }
        var p=mc.player;
        check(mc.isLocalServer()&&s!=null&&mc.getCurrentServer()==null&&p!=null&&mc.level!=null
                &&owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().flying,"lost escort host");
        if(step==Step.STILL){
            if(mc.screen!=null||mc.getOverlay()!=null||!p.onGround()||p.getDeltaMovement().horizontalDistance()>.006){
                idle=0;return false;
            }
            if(++idle<8)return false;
            identify(mc,false);feet=p.position();
            step=Step.QUIT;
        }
        check(p.position().distanceToSqr(feet)<.04,"changed fork position "+p.position());
        if(after==null){
            if(reading==null){
                boolean back=step==Step.PARTY;
                reading=CompletableFuture.supplyAsync(()->sample(s,back),s);
            }
            if(!reading.isDone())return false;
            var roster=reading.join();reading=null;
            if(roster==null)return false;
            if(step==Step.QUIT){
                before=roster;
                check(mc.screen==null&&!mc.isPaused()&&p.onGround(),"unsafe fork exit");
                Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
                identify(mc,true);report("QUIT",before);idle=0;step=Step.TITLE;
                mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
                return false;
            }
            check(before.equals(roster),"changed company after login "+roster);
            after=roster;
        }
        var expected=new HashSet<>(after.party);
        expected.addAll(after.picket);
        var visible=new HashSet<UUID>();
        for(var e:mc.level.entitiesForRendering())if(e instanceof RoadFighter||e instanceof RoadMule)
            check(e.isAlive()&&expected.contains(e.getUUID())&&visible.add(e.getUUID()),"unexpected road client actor");
        stable=visible.equals(expected)&&p.onGround()&&mc.screen==null&&mc.getOverlay()==null?stable+1:0;
        if(stable<8)return false;
        report("REJOIN",after);
        log("PICKET_REJOIN party="+after.party+" picket="+after.picket+" matched="+visible.size());
        step=Step.DONE;
        return true;
    }
}
