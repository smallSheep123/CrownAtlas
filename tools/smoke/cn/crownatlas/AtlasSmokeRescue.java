package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.RESCUE;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** Walk on, go over the opposite side, swim back, then release all input.
 * The test cannot impart velocity or move the visitor or vessel. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRescue {
    private static volatile AtlasSmokeRescue active;
    static boolean matches(View view){return view.name().equals("rescue_salt")||view.name().equals("rescue_sailing")||
            view.name().equals("rescue_rail")||view.name().equals("rescue_fairway");}
    static boolean drive(Minecraft mc,Mark mark){
        if(mark.view().name().equals("rescue_sailing")||mark.view().name().equals("rescue_rail")||
                mark.view().name().equals("rescue_fairway"))
            return AtlasSmokeSeaRescue.drive(mc,mark);
        if(active==null){
            if(!mc.player.onGround()||mc.player.position().distanceToSqr(mark.position())>.04)return false;
            active=new AtlasSmokeRescue(mc);
        }
        try{
            boolean done=active.advance(mc);
            if(done)active.restore(mc);
            return done;
        }catch(RuntimeException e){
            active.restore(mc);
            throw e;
        }
    }
    static int arrive(ServerPlayer player){
        if(AtlasSmokeSeaRescue.active!=null)return AtlasSmokeSeaRescue.arrive(player);
        var test=active;
        active=null;
        return test.verify(player);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void server(TickEvent.ServerTickEvent event){
        AtlasSmokeSeaRescue.observe(event);
        var t=active;
        if(t==null||event.phase!=TickEvent.Phase.END||t.host!=event.getServer()||t.failure!=null)return;
        try{t.observe();}catch(RuntimeException error){t.failure=error;}
    }

    private enum Phase { PIER, CROSS, BOARD, RAIL, BACK, RUN, FALL, SWIM, REQUEST, LIFT, ABOARD }
    private Phase phase=Phase.PIER;
    private final MinecraftServer host;
    private final UUID player;
    private final int body;
    private final float health;
    private final InputConstants.Key original;
    private final boolean hidden;
    private volatile UUID shipId;
    private volatile RuntimeException failure;
    private volatile boolean dryAttempt,dryRejected,request,lifting,rescued;
    private int hull,wet,climb,stable,tick,changed,pictures;
    private int blocked;
    private boolean jumped;
    private boolean crossed,boarded;
    private long dryRevision;
    private double low=67,fromY=67,highest,vertical,sideways;
    private Vec3 clientLast,serverLast;
    private CompletableFuture<Boolean> image;
    private AtlasSmokeRescue(Minecraft mc){
        host=mc.getSingleplayerServer();player=mc.player.getUUID();body=mc.player.getId();
        health=mc.player.getHealth();clientLast=mc.player.position();
        hidden=mc.options.hideGui;
        original=SailClient.Keys.BOARD.getKey();
        SailClient.Keys.BOARD.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW_KEY_J));
        KeyMapping.resetMapping();
        log("RESCUE_START player="+player+" body="+body+" hp="+health+" at="+clientLast);
    }
    private void restore(Minecraft mc){
        mc.options.hideGui=hidden;
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keyDown.setDown(false);mc.options.keySprint.setDown(false);
        SailClient.Keys.BOARD.setKey(original);
        KeyMapping.resetMapping();
    }
    private void observe(){
        var p=host.getPlayerList().getPlayer(player);
        check(p!=null&&p.getId()==body&&p.isAlive()&&p.getHealth()>=health&&!p.isPassenger()&&!p.getAbilities().flying
                &&p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE&&p.level()==host.overworld(),"visitor changed or hurt");
        var level=p.serverLevel();
        if(shipId==null)return;
        var entity=level.getEntity(shipId);
        if(!(entity instanceof Windship ship))throw new IllegalStateException("lost ship");
        if(hull==0)hull=ship.getId();
        check(hull==ship.getId()&&level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(20)).size()==1,
                "missing, duplicated or replaced vessel");
        var record=VoyageBook.get(level).find(shipId);
        check(record!=null&&record.free()&&record.course.speed()==0&&ship.mooring(),"rescue ship left the pier");
        if(SeaBerth.gate(6).equals(p.blockPosition())&&p.onGround())crossed=true;
        boolean deck=ship.aboard(p)&&p.onGround()&&abs(p.getY()-SailingLane.DECK_Y)<.05;
        if(crossed&&deck&&!lifting)boarded=true;
        if(dryAttempt&&!dryRejected&&boarded&&deck){
            long before=record.revision;
            Voyages.order(p,ship,RESCUE,before,false);
            check(record.revision==before,"rescue accepted on dry deck");
            dryRevision=before;
            dryRejected=true;
            log("RESCUE_DRY rejected=true at="+p.position());
        }
        if(p.isInWater()){
            wet++;
            low=min(low,p.getY());
        }
        // Observe the server accepting the remapped client key. The only
        // direct order above is the negative test on dry land.
        if(request&&!lifting&&record.line.occupied()){
            check(boarded&&dryRejected&&wet>0&&!ship.aboard(p)&&p.getY()>61,"request did not originate in water "+p.position());
            fromY=p.getY();highest=fromY;
            check(record.revision==dryRevision+1,"unexpected rescue revision at "+p.position());
            lifting=true;
            log("RESCUE_PULL ship="+shipId+" hull="+hull+" at="+p.position()+" tick="+level.getGameTime());
        }
        if(lifting){
            check(record.revision==dryRevision+1,"duplicate rescue");
            highest=max(highest,p.getY());
            if(serverLast!=null&&p.getY()>serverLast.y+.015)climb++;
            if(deck&&!p.isInWater())stable++;else stable=0;
            if(stable>=15)rescued=true;
            if(level.getGameTime()%5==0)log("RESCUE_TRACE y="+p.getY()+" u="+ship.frame().u(p.getX(),p.getZ())+
                    " water="+p.isInWater()+" deck="+deck+" hp="+p.getHealth());
        }
        serverLast=p.position();
    }
    private void next(Phase phase){this.phase=phase;changed=tick;}
    private boolean photo(Minecraft mc,String name){
        if(image==null){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var path=dir.resolve("atlas-rescue_"+name+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(path,LinkOption.NOFOLLOW_LINKS),"rescue photo path "+path);
            var task=new CompletableFuture<Boolean>();image=task;
            Screenshot.grab(mc.gameDirectory,path.getFileName().toString(),mc.getMainRenderTarget(),
                    message->task.complete(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&path.toFile().length()>100));
        }
        if(!image.isDone())return false;
        check(image.join(),"missing rescue photo "+name);
        image=null;pictures++;
        log("RESCUE_SHOT "+name+" at="+mc.player.position()+" tick="+tick);
        return true;
    }
    private boolean advance(Minecraft mc){
        if(failure!=null)throw failure;
        mc.options.hideGui=false;
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keyDown.setDown(false);mc.options.keySprint.setDown(false);
        var p=mc.player;
        int age=++tick-changed;
        check(age<360&&p.getId()==body&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().flying,
                "lost control at "+phase+" "+p.position()+" wet="+p.isInWater());
        var delta=p.position().subtract(clientLast);
        vertical=max(vertical,abs(delta.y));sideways=max(sideways,delta.horizontalDistance());
        clientLast=p.position();
        check(vertical<1.35&&sideways<1.25,"nonphysical rescue step "+delta+" at "+clientLast);
        Windship ship=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship s&&s.distanceToSqr(p)<400){
            check(ship==null,"duplicate hull");ship=s;
        }
        if(ship==null){check(shipId==null,"lost client vessel");return false;}
        if(shipId==null)shipId=ship.getUUID();
        check(shipId.equals(ship.getUUID()),"client vessel swapped");
        double u=ship.frame().u(p.getX(),p.getZ());
        float yaw=phase.ordinal()<=Phase.FALL.ordinal()?-90:90;
        p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(phase==Phase.SWIM?-18:phase==Phase.RAIL||phase==Phase.FALL?30:0);
        switch(phase){
            case PIER -> {
                var gate=mc.level.getBlockState(SeaBerth.gate(6));
                if(age>=50&&gate.is(Blocks.SPRUCE_FENCE_GATE)&&gate.getValue(BlockStateProperties.OPEN))next(Phase.CROSS);
            }
            case CROSS -> {
                if(u<-.6)mc.options.keyUp.setDown(true);
                else next(Phase.BOARD);
            }
            case BOARD -> {
                if(age>=12&&p.onGround()&&ship.aboard(p))dryAttempt=true;
                if(dryRejected&&photo(mc,"aboard"))next(Phase.RAIL);
            }
            case RAIL -> {
                mc.options.keyUp.setDown(true);
                check(u<4.1&&p.onGround()&&ship.aboard(p),"walked through offshore line");
                blocked=p.horizontalCollision&&u>3.75?blocked+1:0;
                if(blocked>=16&&photo(mc,"rail")){
                    log("RESCUE_RAIL u="+u+" blockedTicks="+blocked);
                    next(Phase.BACK);
                }
            }
            case BACK -> {
                if(u>-.45)mc.options.keyDown.setDown(true);
                else next(Phase.RUN);
            }
            case RUN -> {
                mc.options.keyUp.setDown(true);mc.options.keySprint.setDown(true);
                if(u>=2.18&&p.onGround()&&p.isSprinting()){
                    check(u<2.80,"missed take-off point u="+u);
                    mc.options.keyJump.setDown(true);
                    log("RESCUE_LEAP u="+u+" sprint="+p.isSprinting());
                    next(Phase.FALL);
                }
            }
            case FALL -> {
                if(u<4.9){mc.options.keyUp.setDown(true);mc.options.keySprint.setDown(true);}
                if(p.getY()>68.08&&!p.onGround())jumped=true;
                if(p.isInWater()){check(jumped,"no jump over line");next(Phase.SWIM);}
            }
            case SWIM -> {
                if(u>4.92)mc.options.keyUp.setDown(true);
                mc.options.keyJump.setDown(p.isInWater()&&p.getY()<63.25);
                if(age>7&&u<=4.95&&p.isInWater()&&p.getY()>62.5&&SailClient.canRescue()&&photo(mc,"water"))
                    next(Phase.REQUEST);
            }
            case REQUEST -> {
                if(age>=2&&SailClient.canRescue()){
                    check(mc.screen==null,"rescue prompt opened without input");
                    request=true;
                    var keyboard=mc.keyboardHandler;
                    long window=mc.getWindow().getWindow();
                    int scan=glfwGetKeyScancode(GLFW_KEY_J);
                    keyboard.keyPress(window,GLFW_KEY_J,scan,GLFW_PRESS,0);
                    keyboard.keyPress(window,GLFW_KEY_J,scan,GLFW_RELEASE,0);
                    log("RESCUE_KEY use="+SailClient.Keys.BOARD.getTranslatedKeyMessage().getString());
                    next(Phase.LIFT);
                }
            }
            case LIFT -> {
                check(mc.screen==null,"rescue must not require a panel");
                if(lifting&&rescued&&p.onGround()&&ship.aboard(p))next(Phase.ABOARD);
            }
            case ABOARD -> {
                if(age>=15&&p.onGround()&&ship.aboard(p)&&!SailClient.canRescue()&&photo(mc,"returned"))return true;
            }
        }
        return false;
    }
    private int verify(ServerPlayer p){
        if(failure!=null)throw failure;
        boolean pass=crossed&&boarded&&dryRejected&&lifting&&rescued&&stable>=15&&wet>=4&&low<64
                &&highest-fromY>2.7&&climb>=4&&blocked>=16&&jumped&&pictures==4&&p.isAlive()&&p.getId()==body&&p.getHealth()>=health;
        log("RESCUE_END pass="+pass+" ship="+shipId+" body="+body+" gate="+crossed+" dryRejected="+dryRejected+
                " hp="+p.getHealth()+" wetTicks="+wet+" low="+low+" pull="+fromY+" top="+highest+
                " climbingTicks="+climb+" stable="+stable+" vertical="+vertical+" horizontal="+sideways+" at="+p.position());
        check(pass,"rescue incomplete");
        return pictures;
    }
}
