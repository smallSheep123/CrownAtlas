package cn.crownatlas;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import java.util.function.BiPredicate;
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
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.RESUME;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** Read-only observation of the first paid escort. Never edit the voyage,
 * select a world from disk or request movement except by pressing RESUME. */
final class AtlasSmokeCoastalResume {
    private enum State { OUT, MENU, LOGIN, WAIT, GO }
    private record Approach(UUID hull,VesselCourse motion,long sailing){}
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final UUID owner;
    private volatile State state=State.OUT;
    private volatile Approach witness;
    private Approach disk;
    private Vec3 feet;
    private float yaw,pitch;
    private int age,opening,visible,waiting,lastB=-20;
    private volatile int idle;
    private volatile boolean sent;
    private boolean accepted,still,menu;

    AtlasSmokeCoastalResume(Minecraft mc,Path path,String name,long seed)throws IOException{
        this.seed=seed;scratch=name;save=path;owner=mc.player.getUUID();
        check(valid(mc.getSingleplayerServer()),"not this scratch server");
        marker=save.resolve(".atlas-coastal");token=scratch+" "+owner+" "+UUID.randomUUID();
        identity(mc,false);
        Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
    }
    private boolean valid(MinecraftServer server){
        return server!=null&&server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                server.getWorldData().getLevelName().equals(scratch)&&server.overworld().getSeed()==seed&&
                server.overworld().getChunkSource().getGenerator() instanceof MapGenerator;
    }
    private void identity(Minecraft mc,boolean marked)throws IOException{
        Path game=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                game.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                game.getParent().endsWith(".localbuild")&&game.toRealPath().equals(game)&&
                mc.getLevelSource().getBaseDir().toRealPath().equals(game.resolve("saves"))&&
                save.equals(game.resolve("saves").resolve(scratch))&&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&
                save.equals(save.toRealPath()),"wrong QA saves");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&
                Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"scratch marker lost");
    }
    private void read(Minecraft mc)throws IOException{
        identity(mc,true);
        try(var files=Files.walk(save)){
            check(files.noneMatch(Files::isSymbolicLink),"redirected save");
        }
        var level=save.resolve("level.dat");var manifest=save.resolve("data/crownatlas_voyages_v1.dat");
        for(var file:new Path[]{level,manifest})check(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&
                file.equals(file.toRealPath()),"redirected or missing save");
        var world=NbtIo.readCompressed(level.toFile()).getCompound("Data");
        var player=world.getCompound("Player");
        var pos=player.getList("Pos",Tag.TAG_DOUBLE);var look=player.getList("Rotation",Tag.TAG_FLOAT);
        check(scratch.equals(world.getString("LevelName"))&&world.getCompound("WorldGenSettings").getLong("seed")==seed&&
                owner.equals(player.getUUID("UUID"))&&pos.size()==3&&look.size()==2,"wrong save or owner");
        feet=new Vec3(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2));
        verifyLook(look.getFloat(0),look.getFloat(1));
        var ledger=NbtIo.readCompressed(manifest.toFile()).getCompound("data");
        var book=VoyageBook.read(ledger);
        var entries=ledger.getList("vessels",Tag.TAG_COMPOUND);
        var v=book.contract(owner);
        check(!book.locked()&&book.completed(owner)==0&&book.coins(owner)==6&&ledger.getInt("version")==5&&
                ledger.getInt("base")==1&&entries.size()==1&&v!=null&&v.id.equals(witness.hull)&&
                v.run==1&&v.job==ShipRecord.Job.WATCH&&v.heldApproach()&&v.guardingCoast()&&v.protectionPay()==0&&
                v.load==0&&v.delivered==0,"lost signed approach");
        var entry=entries.getCompound(0);
        double speed=entry.getDouble("coastSpeed");
        long gap=v.sailingTicks-witness.sailing;
        check(gap>=0&&gap<=5&&speed==.5&&entry.getBoolean("anchor")&&entry.getDouble("speed")==0&&
                entry.getInt("sail")==0&&v.course.progress()>=580&&v.course.progress()<=585,"unsafe stop "+entry);
        var expected=witness.motion;
        for(long i=0;i<gap;i++)expected=expected.tick();
        check(v.course.equals(expected.halt())&&abs(feet.y-67)<.02&&
                ShipFrame.of(expected.x(),expected.z(),expected.yaw()).covers(feet.x,feet.z,0),"changed course or feet");
        disk=new Approach(v.id,expected,v.sailingTicks);
        log("COASTAL_DISK hull="+v.id+" along="+along()+" gap="+gap+" sailing="+disk.sailing+
                " speed="+v.course.speed()+" heldSpeed="+speed+" feet="+feet);
    }
    private void verifyLook(float y,float x){
        check(abs(IEEEremainder(y-yaw,360))<.05&&abs(x-pitch)<.05,"changed camera on relog");
    }
    double along(){return disk.motion.progress();}
    boolean offline(){return state==State.MENU||state==State.LOGIN;}
    boolean reloading(Minecraft mc)throws IOException{
        var step=state;
        if(step==State.OUT||step==State.GO)return false;
        check(++age<2300,"coastal rejoin timeout "+step+" "+mc.screen);
        if(step==State.MENU){
            if(age<15||mc.level!=null||mc.player!=null||mc.getSingleplayerServer()!=null||mc.getOverlay()!=null)return true;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"unsafe rejoin");
            read(mc);state=State.LOGIN;
            mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
            return true;
        }
        if(step==State.LOGIN&&!accepted&&mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null&&
                mc.screen instanceof ConfirmScreen prompt&&prompt.getTitle().equals(
                        Component.translatable("selectWorld.backupQuestion.experimental"))){
            identity(mc,true);
            for(var item:prompt.children())if(item instanceof Button b&&b.visible&&b.active&&
                    b.getMessage().equals(CommonComponents.GUI_PROCEED)){accepted=true;b.onPress();break;}
        }
        return step==State.LOGIN||mc.player==null||mc.level==null||mc.getOverlay()!=null||
                !sent&&mc.screen!=null&&!(mc.screen instanceof SailClientPanel);
    }
    void login(ServerPlayer p){
        var server=p.serverLevel().getServer();
        check(state==State.LOGIN&&valid(server)&&server.isSingleplayerOwner(p.getGameProfile())&&
                owner.equals(p.getUUID())&&p.position().distanceToSqr(feet)<.0004,"wrong login");
        verifyLook(p.getYRot(),p.getXRot());
        state=State.WAIT;
    }
    private void parked(ServerPlayer p,ShipRecord v){
        check(v!=null&&v.id.equals(disk.hull)&&v.owns(p)&&v.heldApproach()&&v.guardingCoast()&&v.raidState==0&&
                v.sailingTicks==disk.sailing&&v.course.equals(disk.motion.halt())&&abs(p.getY()-67)<.02&&
                p.position().subtract(feet).horizontalDistance()<.35&&!p.isInWaterOrBubble(),"moved before RESUME");
        verifyLook(p.getYRot(),p.getXRot());
    }
    boolean waitingForDeck(ServerPlayer p,ShipRecord v){
        if(state!=State.WAIT||idle>0)return false;
        parked(p,v);
        return ++waiting<36;
    }
    void sample(ServerPlayer p,Windship ship,ShipRecord v){
        var c=v.course;
        if(state==State.OUT){
            if(c.progress()>580)witness=new Approach(v.id,c,v.sailingTicks);
            return;
        }
        if(state!=State.WAIT)return;
        if(c.anchor()){
            parked(p,v);
            check(ship.sail()==0&&hypot(ship.getX()-c.x(),ship.getZ()-c.z())<.001,"host drift");
            if(++idle==100)log("COASTAL_PARKED ticks="+idle+" speed="+c.speed()+" sail="+ship.sail()+
                    " heldSpeed="+v.write().getDouble("coastSpeed")+" along="+c.progress()+" sailing="+v.sailingTicks);
            return;
        }
        check(sent&&idle>=100&&c.equals(disk.motion.tick())&&v.sailingTicks==disk.sailing+1&&
                !v.heldApproach()&&v.raidState==0&&ship.sail()==1,"premature or incorrect first frame "+c);
        log("COASTAL_RESUMED still="+idle+" speed="+c.speed()+" sail="+ship.sail()+
                " along="+c.progress()+" sailing="+v.sailingTicks+" revision="+v.revision);
        state=State.GO;
    }
    boolean hold(Minecraft mc,UUID hull,BiPredicate<Minecraft,String> photo)throws IOException{
        var p=mc.player;
        if(state==State.GO)return false;
        if(state==State.OUT){
            var w=witness;
            if(w==null||w.motion.progress()<581)return false;
            identity(mc,true);
            check(valid(mc.getSingleplayerServer())&&mc.isLocalServer()&&mc.getCurrentServer()==null&&
                    p.getUUID().equals(owner)&&hull.equals(w.hull)&&mc.screen==null&&p.onGround()&&
                    abs(p.getY()-67)<.02&&w.motion.progress()<584&&w.motion.speed()==.5,"bad cutoff");
            yaw=p.getYRot();pitch=p.getXRot();
            log("COASTAL_QUIT along="+w.motion.progress()+" sailing="+w.sailing+" speed="+w.motion.speed()+
                    " hull="+hull+" feet="+p.position());
            state=State.MENU;
            mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
            return true;
        }
        if(state!=State.WAIT||sent)return true;
        verifyLook(p.getYRot(),p.getXRot());
        check(abs(p.getY()-67)<.02&&!p.isInWaterOrBubble()&&!p.getAbilities().flying&&
                p.position().subtract(feet).horizontalDistance()<.35,"client moved before confirmation");
        Windship ship=null;
        for(var entity:mc.level.entitiesForRendering())if(entity instanceof Windship body){
            check(ship==null&&hull.equals(body.getUUID()),"duplicate ship after relog");ship=body;
        }
        if(ship==null||!p.onGround()||!ship.aboard(p))return true;
        check(ship.sail()==0&&hypot(ship.getX()-disk.motion.x(),ship.getZ()-disk.motion.z())<.03,"client underway");
        if(++visible<100||idle<100)return true;
        if(!still){
            check(mc.screen==null,"menu opened before B");
            still=photo.test(mc,"coastal_resume_5_wait");
            return true;
        }
        if(mc.screen==null){
            opening=0;
            if(age-lastB>=15){lastB=age;AtlasSmokeMap.key(mc,GLFW_KEY_B);}
            return true;
        }
        var ui=mc.screen;
        check(ui instanceof SailClientPanel&&!mc.isPaused(),"wrong menu for RESUME");
        if(++opening<5)return true;
        var s=AtlasSmokeHooks.received();
        check(s!=null&&hull.equals(s.ship())&&s.owner()&&s.job()==ShipRecord.Job.WATCH&&s.balance()==6&&
                s.speed()==0&&s.sail()==0&&s.anchor()&&s.protection()&&s.guardingCoast()&&
                s.protectionPay()==0&&s.options()==RESUME.bit(),"wrong resume state "+s);
        for(var child:ui.children())if(child instanceof Button b&&b.active&&b.visible&&
                b.getMessage().getString().equals(SailText.action(RESUME).getString())){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            check(x>0&&x<ui.width&&y>0&&y<ui.height&&b.isMouseOver(x,y),"hidden RESUME");
            if(!photo.test(mc,"coastal_resume_6_confirm"))return true;
            menu=true;sent=true;
            check(ui.mouseClicked(x,y,0),"RESUME failed");ui.mouseReleased(x,y,0);
            if(mc.screen==ui)ui.keyPressed(GLFW_KEY_ESCAPE,0,0);
            log("COASTAL_CLICK RESUME idle="+idle+" visible="+visible+" revision="+s.revision());
            return true;
        }
        throw new IllegalStateException("missing RESUME");
    }
    void verify(){
        check(sent&&still&&menu&&idle>=100&&visible>=100&&state==State.GO,"incomplete coastal rejoin");
        log("COASTAL_RESUME_OK along="+along()+" frozen="+idle+" visible="+visible+" heldSpeed="+disk.motion.speed());
    }
}
