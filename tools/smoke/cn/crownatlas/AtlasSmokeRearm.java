package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** Watch the actual saved game and the first live orders. Do not suspend
 * the march, replace its roster, edit a save, or inject a weapon or hit. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRearm {
    private enum Step { FIGHT, TITLE, LOGIN, DONE }
    private static volatile AtlasSmokeRearm active;
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final UUID owner;
    private final Thread old;
    private volatile RuntimeException fault;
    private volatile Step step=Step.FIGHT;
    private volatile Evidence last,disk;
    private volatile boolean login,restored,again;
    private long liveAt;
    private int ticks,idle;
    private boolean accepted;
    private Vec3 feet;

    AtlasSmokeRearm(ServerPlayer p,Path save,String scratch,long seed){
        check(Boolean.getBoolean("atlas.smoke")&&p.serverLevel().getServer().isSingleplayer(),"not a local test");
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();old=p.serverLevel().getServer().getRunningThread();
        marker=save.resolve(".atlas-rearm");
        token=scratch+" "+owner+" "+UUID.randomUUID();
        active=this;
    }
    private record Evidence(CompoundTag player,CompoundTag company){
        int waitLeft(){return company.getLongArray("effort4")[4]>0?(int)company.getLongArray("effort4")[4]:0;}
        String trace(){
            return "run="+company.getUUID("run")+" arrows=1 player="+player.getInt("points")+"/"+
                    player.getInt("delay")+"/"+player.getLong("seq")+"/"+player.getInt("steps")+
                    " slot3="+Arrays.toString(company.getLongArray("effort3"))+
                    " slot4="+Arrays.toString(company.getLongArray("effort4"))+
                    " slot5="+Arrays.toString(company.getLongArray("effort5"))+" empty=0,1,2";
        }
    }
    private Evidence evidence(VoyageBook b,CompoundTag forge){
        var c=b.escorts.live(owner);
        check(!b.locked()&&b.coins(owner)==0&&c!=null&&c.stage==Stage.FIGHT&&c.run!=null&&
                c.count()==0&&c.hp[MULE]>0&&c.arrowsSpent==1&&!c.woods&&c.failed==0&&c.delivered==0,"lost ambush");
        var profile=RoadEffort.profile(forge,owner,false);
        check(profile!=null,"missing player effort");
        var hand=profile.getCompound("fight");
        check(hand.hasUUID("run")&&c.run.equals(hand.getUUID("run"))&&hand.contains("points",Tag.TAG_INT)&&
                hand.contains("seq",Tag.TAG_LONG)&&hand.contains("steps",Tag.TAG_INT)&&hand.contains("delay",Tag.TAG_INT),
                "missing player receipt");
        var root=new CompoundTag();
        EscortSave.write(root,b.escorts);
        var rows=root.getCompound(EscortSave.KEY).getList("records",Tag.TAG_COMPOUND);
        check(rows.size()==1,"expected one contract");
        var row=rows.getCompound(0);
        for(int i=0;i<MULE;i++){
            boolean assigned=i>=GUARDS;
            check((c.hp[i]>0)==assigned&&(c.effort[i]!=null)==assigned&&
                    (assigned?row.getLongArray("effort"+i).length==7:!row.contains("effort"+i)),"lost slot "+i);
        }
        return new Evidence(hand.copy(),row);
    }
    // Observe the final natural server tick, not an earlier client HUD value.
    // The first live tick after load may occur before the client can render.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void level(TickEvent.LevelTickEvent event){
        var a=active;
        if(a==null||a.fault!=null||a.restored||event.phase!=TickEvent.Phase.END||
                !(event.level instanceof ServerLevel l)||l!=l.getServer().overworld())return;
        var p=l.getServer().getPlayerList().getPlayer(a.owner);
        if(p==null||p.isRemoved()||p.hasDisconnected()||p.serverLevel()!=l)return;
        try{a.observe(p);}catch(RuntimeException|AssertionError err){a.fault=new IllegalStateException("rearm tick",err);}
    }
    private void observe(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);var c=b.escorts.live(owner);
        boolean back=l.getServer().getRunningThread()!=old;
        if(!back&&(c==null||c.stage!=Stage.FIGHT||c.arrowsSpent!=1))return;
        if(back&&!login)return;
        var evidence=evidence(b,p.getPersistentData());
        if(!back){last=evidence;return;}
        for(int i=0;i<MULE;i++){
            var actor=l.getEntity(RoadFighter.id(l,c.run,i));
            if(c.hp[i]==0){check(actor==null,"unhired fighter "+i);continue;}
            if(actor==null)return; // production waits for the real chunks
            check(actor instanceof RoadFighter,"wrong fighter type");
            var f=(RoadFighter)actor;
            if(f.effort()!=c.effort[i])return; // roster not yet issued orders
            check(f.isAlive()&&f.slot()==i&&owner.equals(f.owner())&&c.run.equals(f.run())&&
                    Arrays.equals(f.effort().save(),disk.company.getLongArray("effort"+i))&&
                    f.arrowsSpent()==(i==BOWMAN?1:0)&&!f.isUsingItem(),"rearm changed actor "+i+" "+evidence.trace());
        }
        check(l.getEntity(RoadMule.id(l,c.run)) instanceof RoadMule&&
                l.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(32)).size()==3&&
                l.getEntitiesOfClass(Arrow.class,p.getBoundingBox().inflate(32)).isEmpty(),"duplicate actors or flight");
        liveAt=l.getGameTime();restored=true;
        log("REARM_ACTORS "+evidence.trace()+" at="+liveAt);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void join(PlayerEvent.PlayerLoggedInEvent e){
        var a=active;
        if(a==null||a.step!=Step.LOGIN||!(e.getEntity() instanceof ServerPlayer p))return;
        try{
            var l=p.serverLevel();var s=l.getServer();
            check(s.isSingleplayerOwner(p.getGameProfile())&&s.getRunningThread()!=a.old&&p.isAlive()&&
                    p.getUUID().equals(a.owner)&&p.position().distanceToSqr(a.feet)<.04&&
                    s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(a.save)&&
                    s.getWorldData().getLevelName().equals(a.scratch)&&s.overworld()==l&&l.getSeed()==a.seed,
                    "wrong host on rejoin");
            var observed=a.evidence(VoyageBook.get(l),p.getPersistentData());
            check(observed.equals(a.disk),"player or roster reset before first order "+observed.trace());
            log("REARM_LOGIN "+observed.trace());
            a.login=true;
        }catch(RuntimeException|AssertionError err){a.fault=new IllegalStateException("rearm login",err);}
    }
    boolean resume(Minecraft mc){
        if(fault!=null)throw fault;
        try{return step==Step.DONE||tick(mc);}catch(IOException e){throw new UncheckedIOException(e);}
    }
    void released(RoadFighter archer,Arrow arrow,int ordinal,int draw){
        if(ordinal==1)return;
        long since=archer.level().getGameTime()-liveAt;
        if(ordinal!=2||!restored||draw<22||since<disk.waitLeft()+6+22||
                archer.arrowsSpent()!=1||!archer.run().equals(disk.company.getUUID("run"))){
            fault=new IllegalStateException("stale or extra release "+ordinal+" since="+since+" draw="+draw);
            return;
        }
        log("REARM_AGAIN run="+archer.run()+" arrow="+arrow.getUUID()+" waited="+since+
                " remaining="+disk.waitLeft()+" draw="+draw);
    }
    void continued(Company c,int flights){
        if(restored&&flights==2&&c.arrowsSpent==2)again=true;
    }
    boolean ready(){return again;}
    void finish(Company c){
        if(fault!=null)throw fault;
        check(step==Step.DONE&&again&&restored&&c.last==Result.FLED&&c.arrowsSpent==0&&
                Arrays.stream(c.effort).allMatch(v->v==null),"old battle retained");
        log("REARM_OK run="+disk.company.getUUID("run")+" spent=2 result=FLED silver=0");
        active=null;
    }

    private void identify(Minecraft mc,boolean marked)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))
                &&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")
                &&home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())
                &&home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())
                &&save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())
                &&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong rearm scratch location");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&marker.equals(marker.toRealPath())
                &&Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"wrong trip marker");
    }

    private void read(Minecraft mc)throws IOException{
        identify(mc,true);
        Files.walkFileTree(save,new SimpleFileVisitor<>(){
            @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes a)throws IOException{
                check(dir.equals(dir.toRealPath()),"redirected rearm directory");
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes a)throws IOException{
                check(a.isRegularFile()&&file.equals(file.toRealPath()),"redirected rearm file");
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
        var expected=last;
        disk=evidence(VoyageBook.read(raw),player.getCompound("ForgeData"));
        check(expected!=null&&expected.player.getInt("points")<100&&expected.waitLeft()>0&&
                expected.company.getLongArray("effort4")[2]>0,"exited outside first recovery");
        log("REARM_QUIT "+expected.trace());
        log("REARM_DISK "+disk.trace());
        check(expected.equals(disk),"saved data differs from final live tick");
    }
    private boolean tick(Minecraft mc)throws IOException{
        check(++ticks<2000,"rearm timeout "+step+" "+mc.screen);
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
            check(s.getRunningThread()!=old&&owner.equals(mc.player.getUUID())&&mc.player.isAlive(),"lost hero");
            if(!restored)return false;
            step=Step.DONE;
            return true;
        }
        check(s!=null&&s.getRunningThread()==old&&mc.player!=null&&mc.level!=null&&mc.isLocalServer()&&
                mc.getCurrentServer()==null&&mc.player.isAlive(),"lost rearm server");
        if(last==null||mc.screen!=null||mc.getOverlay()!=null)return false;
        identify(mc,false);feet=mc.player.position();
        Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
        identify(mc,true);idle=0;step=Step.TITLE;
        mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        return false;
    }
}
