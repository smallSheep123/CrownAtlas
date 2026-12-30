package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** QA only. The real mapping and screen consume all inputs. Server-side
 * observations are read-only and run at the end of every simulation tick. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeMap {
    private static volatile AtlasSmokeMap active;
    static boolean matches(View view){return view.name().equals("map_ground")||view.name().equals("map_other");}
    static boolean drive(Minecraft mc,Mark mark,Path save,String scratch,long seed){
        if(active==null){
            if(mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||
                    !mc.player.onGround()||mc.player.position().distanceToSqr(mark.position())>.01)return false;
            active=new AtlasSmokeMap(mc,save,scratch,seed,mark.view().name().equals("map_other"));
        }
        return active.advance(mc);
    }
    static int arrive(ServerPlayer p){
        var r=active;
        active=null;
        return r.verify(p);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void observe(TickEvent.ServerTickEvent e){
        var r=active;
        if(r==null||e.phase!=TickEvent.Phase.END||r.host!=e.getServer()||r.failed!=null)return;
        try{r.sample();}catch(RuntimeException failure){r.failed=failure;}
    }
    private record Reading(long tick,boolean near,boolean distant,BlockPos pin){}
    private enum Phase { HUD, OPEN, PAN, HOME, FAR, UNKNOWN, CLOSE_IN, PIN, CLOSE, REOPEN, REPLACE, DELETE, ESCAPE }
    private final MinecraftServer host;
    private final boolean ordinary;
    private final UUID owner;
    private final Vec3 start;
    private final float yaw,pitch;
    private final BlockPos near,second,distant;
    private volatile RuntimeException failed;
    private volatile Reading reading;
    private double serverMax,clientMax;
    private long clock;
    private int frames,since,shots,zoomed,requests;
    private boolean seenPin;
    private Phase phase=Phase.HUD;
    private CompletableFuture<Boolean> picture;

    AtlasSmokeMap(Minecraft mc,Path save,String scratch,long seed,boolean ordinary){
        this.ordinary=ordinary;
        host=mc.getSingleplayerServer();
        check(host!=null&&mc.isLocalServer()&&mc.getCurrentServer()==null&&
                host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                host.getWorldData().getLevelName().equals(scratch)&&host.overworld().getSeed()==seed,
                "not the requested local QA world");
        var p=mc.player;
        owner=p.getUUID();start=p.position();yaw=p.getYRot();pitch=p.getXRot();
        near=new BlockPos(p.getBlockX()+6,0,p.getBlockZ()+4);
        second=near.offset(-44,0,18);
        distant=near.offset(1024,0,0);
        // The observed Frost Sail route passes north of the mainland bounds.
        if(!ordinary)check(SurveySheet.inside(-6783,-17267),"chart clips the north passage");
        log("MAP_BEGIN feet="+start+" yaw="+yaw+" pitch="+pitch+" near="+near+" unknown="+distant);
    }
    private void sample(){
        var p=host.getPlayerList().getPlayer(owner);
        check(p!=null&&p.serverLevel()==host.overworld()&&p.isAlive()&&p.onGround()&&!p.isPassenger()&&
                !p.getAbilities().flying&&p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE,
                "lost stationary adventurer");
        serverMax=max(serverMax,start.distanceTo(p.position()));
        check(serverMax<.001&&sameLook(p.getYRot(),p.getXRot()),"chart moved server actor "+p.position());
        if(ordinary){
            check(!SurveyMap.available(p)&&SurveyMap.pin(p)==null&&!SurveyMap.known(p,near.getX(),near.getZ()),
                    "map data accessible outside the campaign");
            reading=new Reading(p.serverLevel().getGameTime(),false,false,null);
            return;
        }
        reading=new Reading(p.serverLevel().getGameTime(),SurveyMap.known(p,near.getX(),near.getZ()),
                SurveyMap.known(p,distant.getX(),distant.getZ()),SurveyMap.pin(p));
    }
    private boolean sameLook(float y,float x){
        return abs(Mth.wrapDegrees(y-yaw))<.1&&abs(x-pitch)<.1;
    }
    static void key(Minecraft mc,int code){
        long window=mc.getWindow().getWindow();
        int scan=glfwGetKeyScancode(code);
        if(mc.screen instanceof ChartScreen ui){
            check(ui.keyPressed(code,scan,0),"chart rejected key "+code);
            ui.keyReleased(code,scan,0);
            return;
        }
        mc.keyboardHandler.keyPress(window,code,scan,GLFW_PRESS,0);
        mc.keyboardHandler.keyPress(window,code,scan,GLFW_RELEASE,0);
    }
    static void click(ChartScreen ui,BlockPos point,int button){
        var v=ui.view();
        double x=v.screenX(point.getX()+.5),y=v.screenY(point.getZ()+.5);
        check(v.contains(x,y)&&floor(v.worldX(x))==point.getX()&&floor(v.worldZ(y))==point.getZ(),
                "point outside current chart "+point+" "+v);
        ui.mouseClicked(x,y,button);
        ui.mouseReleased(x,y,button);
        log("MAP_CLICK button="+button+" world="+point+" gui="+x+","+y+" scale="+v.scale());
    }
    private void change(Phase to){phase=to;since=frames;}
    // The earlier overlay accepted a pin near the player but then hid the
    // complete red flag under the heading arrow. Inspect the actual saved
    // frame, allowing the pole to move aside and lead back to its foot.
    private static boolean visible(Path file,ChartView view,BlockPos pin,int width,int height){
        try(var stream=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){
            var shot=javax.imageio.ImageIO.read(stream);
            check(shot!=null,"unreadable map photo");
            double sx=(double)shot.getWidth()/width,sy=(double)shot.getHeight()/height;
            int x=(int)round(view.screenX(pin.getX()+.5)*sx),y=(int)round(view.screenY(pin.getZ()+.5)*sy);
            int rx=(int)ceil(18*sx),ry=(int)ceil(18*sy),red=0;
            for(int i=max(0,x-rx);i<min(shot.getWidth(),x+rx);i++)
                for(int j=max(0,y-ry);j<min(shot.getHeight(),y+ry);j++){
                    int rgb=shot.getRGB(i,j);
                    if(abs((rgb>>16&255)-166)<5&&abs((rgb>>8&255)-61)<5&&abs((rgb&255)-47)<5)red++;
                }
            log("MAP_FLAG pin="+pin+" image="+x+","+y+" redPixels="+red);
            check(red>=8*sx*sy,"marker hidden in "+file);
            return true;
        }catch(java.io.IOException error){throw new java.io.UncheckedIOException(error);}
    }
    private boolean photo(Minecraft mc,String name){
        if(picture==null){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=dir.resolve("atlas-map_"+name+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"unsafe map screenshot");
            var task=new CompletableFuture<Boolean>();picture=task;
            if(name.equals("marked")||name.equals("replaced")){
                var ui=chart(mc);
                var view=ui.view();
                int w=ui.width,h=ui.height;
                var point=name.equals("marked")?near:second;
                picture=task.thenApplyAsync(ok->ok&&visible(file,view,point,w,h));
            }
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    message->task.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        if(!picture.isDone())return false;
        check(picture.join(),"failed map screenshot "+name);
        shots++;picture=null;
        return true;
    }
    private ChartScreen chart(Minecraft mc){
        check(mc.screen instanceof ChartScreen,"chart lost in "+phase+" screen="+mc.screen);
        var ui=(ChartScreen)mc.screen;
        check(!ui.isPauseScreen()&&ui.view()!=null,"missing or pausing map");
        return ui;
    }
    private boolean centered(ChartView v){return hypot(v.centerX()-start.x,v.centerZ()-start.z)<.01;}
    private void zoom(ChartScreen ui,int wheel){
        var v=ui.view();
        ui.mouseScrolled(v.screenX(v.centerX()),v.screenY(v.centerZ()),wheel);
        int expected=wheel<0?2*v.scale():v.scale()/2;
        check(ui.view().scale()==expected&&centered(ui.view()),"bad scroll "+v+" -> "+ui.view());
        zoomed++;
    }
    private boolean advance(Minecraft mc){
        if(failed!=null)throw failed;
        int age=++frames-since;
        check(age<220,"map timeout phase="+phase+" screen="+mc.screen+" seen="+reading);
        check(mc.player!=null&&mc.level!=null&&mc.player.getUUID().equals(owner)&&mc.getSingleplayerServer()==host,
                "lost client player");
        var p=mc.player;
        clientMax=max(clientMax,start.distanceTo(p.position()));
        check(clientMax<.001&&sameLook(p.getYRot(),p.getXRot())&&p.onGround()&&!p.isPassenger(),
                "map moved client actor to "+p.position()+" yaw="+p.getYRot()+" pitch="+p.getXRot());
        var r=reading;
        if(r==null)return false;
        mc.options.hideGui=false;
        if(ordinary){
            check(mc.screen==null&&ChartClient.pin()==null&&!ChartClient.known(near.getX(),near.getZ()),
                    "travel map leaked into vanilla world");
            if(phase==Phase.HUD&&age>=20){
                clock=r.tick;
                key(mc,GLFW_KEY_M);
                change(Phase.ESCAPE);
            }
            return phase==Phase.ESCAPE&&age>=45&&frames-since>=40&&photo(mc,"vanilla");
        }
        if(phase.ordinal()<Phase.PIN.ordinal())check(r.pin==null&&ChartClient.pin()==null,"unexpected marker "+r);
        switch(phase){
            case HUD -> {
                if(age<16||!r.near||!ChartClient.known(near.getX(),near.getZ()))return false;
                check(mc.screen==null&&!r.distant&&!ChartClient.known(distant.getX(),distant.getZ()),"incorrect initial fog");
                if(photo(mc,"hud")){clock=r.tick;key(mc,GLFW_KEY_M);change(Phase.OPEN);}
            }
            case OPEN -> {
                if(age<12||mc.screen==null)return false;
                var ui=chart(mc);
                check(centered(ui.view())&&ui.view().scale()==1,"map not centered on foot "+ui.view());
                if(!photo(mc,"ground"))return false;
                log("MAP_OPEN view="+ui.view()+" time="+r.tick);
                zoom(ui,-1);change(Phase.PAN);
            }
            case PAN -> {
                var ui=chart(mc);
                var v=ui.view();
                double x=v.screenX(start.x),y=v.screenY(start.z);
                ui.mouseClicked(x,y,0);
                ui.mouseDragged(x+10,y-7,0,10,-7);
                ui.mouseReleased(x+10,y-7,0);
                check(abs(ui.view().centerX()-start.x+20)<.01&&abs(ui.view().centerZ()-start.z-14)<.01,
                        "drag did not pan "+ui.view());
                change(Phase.HOME);
            }
            case HOME -> {
                if(age<6)return false;
                key(mc,GLFW_KEY_HOME);change(Phase.FAR);
            }
            case FAR -> {
                var ui=chart(mc);
                check(centered(ui.view()),"Home did not recenter");
                if(ui.view().scale()<16){zoom(ui,-1);return false;}
                click(ui,distant,0);
                change(Phase.UNKNOWN);
            }
            case UNKNOWN -> {
                if(age<12)return false;
                check(r.tick>clock+12&&!r.distant&&!ChartClient.known(distant.getX(),distant.getZ()),
                        "map paused world or revealed unknown land");
                change(Phase.CLOSE_IN);
            }
            case CLOSE_IN -> {
                var ui=chart(mc);
                if(ui.view().scale()>1){zoom(ui,1);return false;}
                if(age<12)return false;
                click(ui,near,0);requests++;
                change(Phase.PIN);
            }
            case PIN -> {
                chart(mc);
                if(age<10||!near.equals(r.pin)||!near.equals(ChartClient.pin())||!photo(mc,"marked"))return false;
                seenPin=true;
                key(mc,GLFW_KEY_M);change(Phase.CLOSE);
            }
            case CLOSE -> {
                if(age<12)return false;
                check(mc.screen==null&&near.equals(r.pin)&&near.equals(ChartClient.pin()),"M did not close cleanly");
                key(mc,GLFW_KEY_M);change(Phase.REOPEN);
            }
            case REOPEN -> {
                if(age<10||mc.screen==null)return false;
                var ui=chart(mc);
                check(near.equals(r.pin)&&near.equals(ChartClient.pin()),"marker missing after M");
                check(ChartClient.known(second.getX(),second.getZ()),"missing explored harbour");
                click(ui,second,0);requests++;
                change(Phase.REPLACE);
            }
            case REPLACE -> {
                var ui=chart(mc);
                if(age<10||!second.equals(r.pin)||!second.equals(ChartClient.pin())||!photo(mc,"replaced"))return false;
                click(ui,second,1);requests++;
                change(Phase.DELETE);
            }
            case DELETE -> {
                chart(mc);
                if(age<10||r.pin!=null||ChartClient.pin()!=null)return false;
                key(mc,GLFW_KEY_ESCAPE);change(Phase.ESCAPE);
            }
            case ESCAPE -> {
                if(age<16)return false;
                check(mc.screen==null&&r.pin==null&&ChartClient.pin()==null,"map reopened or marker returned");
                return true;
            }
        }
        return false;
    }
    private int verify(ServerPlayer p){
        if(failed!=null)throw failed;
        sample();
        var r=reading;
        if(ordinary){
            check(phase==Phase.ESCAPE&&p.getUUID().equals(owner)&&r.tick-clock>12&&shots==1,"incomplete normal world");
            log("MAP_OTHER_END pass=true generator="+p.serverLevel().getChunkSource().getGenerator().getClass().getSimpleName()+
                    " serverDrift="+serverMax+" clientDrift="+clientMax+" chartOpen=false");
            return shots;
        }
        boolean pass=p.getUUID().equals(owner)&&r.near&&!r.distant&&r.pin==null&&seenPin&&
                requests==3&&zoomed>=8&&shots==4&&r.tick>clock+60&&phase==Phase.ESCAPE;
        log("MAP_END pass="+pass+" frames="+frames+" serverTicks="+(r.tick-clock)+" serverDrift="+serverMax+
                " clientDrift="+clientMax+" zooms="+zoomed+" unknownRejected="+!r.distant+
                " marked="+seenPin+" finalPin="+r.pin+" shots="+shots);
        check(pass,"incomplete land map regression");
        return shots;
    }
}
