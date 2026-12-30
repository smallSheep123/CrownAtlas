package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** Private QA world only. Try an unloaded landing and wake with B, then
 * obstruct the real berth and retry after restoration. Never change player,
 * vessel, purse or clocks. The one temporary ticket is for the fixture. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeBerthBlock {
    private static final TicketType<UUID> FIXTURE=TicketType.create("atlas_qa_berth_block",UUID::compareTo,900);
    private static volatile AtlasSmokeBerthBlock active;
    private enum Phase { PIER, SIGNED, COLD, PREPARE, BLOCKED, REJECTED, RETRY, LANDED }
    private final MinecraftServer host;
    private final UUID owner;
    private final VesselCourse end;
    private final BlockPos obstruction;
    private final ChunkPos lease;
    private volatile UUID hull;
    private volatile RuntimeException failure;
    private volatile Phase phase=Phase.PIER;
    private volatile boolean standing,woke;
    private volatile int cold;
    private volatile double along;
    private boolean ticket,stone;
    private int vessel=-1,blocked,moving,landed,waiting;
    private long epoch,origin,waitStart,sailStart,offset,leasedAt;
    private Vec3 last;
    private int step,age,opened,steady,photos;
    private CompletableFuture<Boolean> writing;

    private AtlasSmokeBerthBlock(Minecraft mc,Path save,String scratch,long seed)throws IOException{
        host=mc.getSingleplayerServer();owner=mc.player.getUUID();
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(Boolean.getBoolean("atlas.smoke")&&mc.isLocalServer()&&mc.getCurrentServer()==null&&host!=null&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&home.getParent().endsWith(".localbuild")&&
                home.equals(home.toRealPath())&&scratch.startsWith("AtlasQA-")&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&save.equals(home.resolve("saves").resolve(scratch))&&
                save.equals(save.toRealPath())&&save.equals(host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize())&&
                scratch.equals(host.getWorldData().getLevelName())&&host.overworld().getSeed()==seed&&
                host.overworld().getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.SALT&&
                mc.player.blockPosition().equals(SeaBerth.start())&&abs(mc.player.getYRot()+90)<.5,"wrong QA world");
        var lane=SailingLane.between(6,7);
        var at=lane.at(lane.length());
        end=new VesselCourse(6,7,lane.length(),at.x(),at.z(),at.yaw(),0,0,false,0,true);
        obstruction=BlockPos.containing(at.x(),68,at.z());
        lease=new ChunkPos(obstruction);
    }
    static boolean drive(Minecraft mc,Path save,String scratch,long seed){
        if(active!=null&&active.failure!=null)throw active.failure;
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        try{if(active==null)active=new AtlasSmokeBerthBlock(mc,save,scratch,seed);}
        catch(IOException ex){throw new UncheckedIOException(ex);}
        return active.client(mc);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void observe(TickEvent.ServerTickEvent e){
        var a=active;
        if(a==null||e.phase!=TickEvent.Phase.END||a.host!=e.getServer()||a.failure!=null)return;
        try{a.sample();}
        catch(RuntimeException bad){
            try{a.restore(a.host.overworld());}catch(RuntimeException ex){bad.addSuppressed(ex);}
            a.failure=bad;
        }
    }
    private void restore(ServerLevel l){
        if(stone){
            check(l.getChunkSource().getChunkNow(lease.x,lease.z)!=null&&l.getBlockState(obstruction).is(Blocks.CHISELED_STONE_BRICKS)
                    &&l.setBlock(obstruction,Blocks.AIR.defaultBlockState(),18),"fixture changed");
            stone=false;
        }
        if(ticket){l.getChunkSource().removeRegionTicket(FIXTURE,lease,3,owner);ticket=false;}
    }
    private void sample(){
        ServerPlayer p=host.getPlayerList().getPlayer(owner);
        var l=host.overworld();
        check(p!=null&&BerthPassage.privateTrip(p)&&p.isAlive()&&!p.getAbilities().flying&&!p.isPassenger()&&!p.isInWaterOrBubble(),
                "invalid local passenger");
        var b=VoyageBook.get(l);
        check(!b.locked()&&b.completed(owner)==0&&b.market().pack(owner).isEmpty()&&b.onFoot(owner)==0&&
                !b.consignment.used(),"unexpected freight");
        if(hull==null)return;
        var v=b.find(hull);
        check(v!=null&&l.getEntity(hull) instanceof Windship,"missing ship");
        var ship=(Windship)l.getEntity(hull);
        if(vessel<0)vessel=ship.getId();
        check(ship.getId()==vessel,"replaced hull");
        var frame=ship.frame();
        standing=ship.aboard(p)&&abs(p.getY()-67)<.02;
        if(v.free()){
            check(phase==Phase.PIER&&b.coins(owner)==6&&b.elapsed==0,"wrong initial ticket");
            return;
        }
        check(standing&&v.run==1&&v.owns(p)&&v.job==ShipRecord.Job.PASSAGE&&v.load==0&&v.wage()==0&&
                b.hold(v)==0&&b.coins(owner)==3&&b.contract(owner)==v&&v.course.from()==6&&v.course.to()==7,
                "changed passenger contract "+phase+" "+p.position());
        if(v.stage==ShipRecord.Stage.SIGNED){phase=Phase.SIGNED;return;}
        long now=l.getGameTime();
        if(phase==Phase.SIGNED){
            phase=Phase.COLD;epoch=l.getDayTime()-now;origin=now-v.sailingTicks;
            check(origin>=0&&b.elapsed==0,"bad departure clock");
        }
        check(!ticket||now-leasedAt<790,"fixture lifetime exceeded");
        check(abs(l.getDayTime()-now-epoch-b.elapsed)<=2,"incorrect calendar advance");
        if(phase!=Phase.LANDED)check(abs(v.sailingTicks-(now-origin+b.elapsed))<=1,"incorrect time aboard");
        if(b.elapsed>0){
            if(phase==Phase.RETRY){
                check(waiting>0&&v.course.arrived()&&v.port()==7&&v.stage==ShipRecord.Stage.ARRIVAL&&
                        abs(v.sailingTicks-sailStart-b.elapsed-(now-waitStart))<=1&&
                        BerthPassage.berth(frame.u(p.getX(),p.getZ()),frame.v(p.getX(),p.getZ()))&&
                        l.getBlockState(obstruction).isAir()&&!ticket&&!stone,"unexpected commit after retry");
                offset=b.elapsed;phase=Phase.LANDED;
                log("BERTH_BLOCK_CLEAR jumped="+offset+" sailTicks="+v.sailingTicks+" feet="+p.position());
            }
            check(phase==Phase.LANDED&&b.elapsed==offset&&v.course.arrived(),"jumped on a blocked landing");
            landed++;
            return;
        }
        var c=v.course;
        check(c.progress()>=along&&c.progress()-along<=.501&&(last==null||p.position().distanceTo(last)<1.85),
                "unexpected movement "+phase+" "+along+" -> "+c.progress()+" feet="+p.position());
        last=p.position();
        double delta=c.progress()-along;
        along=c.progress();
        boolean held=(b.rest.choices(p,ship,v,b)&WAKE.bit())!=0;
        if(held){
            if(waiting++==0){waitStart=now;sailStart=v.sailingTicks;}
            check(abs(delta)<1e-6&&v.sailingTicks-sailStart==now-waitStart,"motion or skipped time before validation");
            if(phase==Phase.COLD){
                check(PassageClearance.test(l,end)==PassageClearance.Status.UNLOADED&&
                        l.getChunkSource().getChunkNow(lease.x,lease.z)==null,"cold berth loaded before wake");
                cold++;
            }else if(phase==Phase.BLOCKED){
                check(stone&&ticket&&PassageClearance.test(l,end)==PassageClearance.Status.OBSTACLE,
                        "landing obstruction not detected");
                blocked++;
            }else check(phase==Phase.RETRY,"unplanned wait "+phase);
            return;
        }
        if(waiting!=0){
            waiting=0;
            if(phase==Phase.COLD){
                check(woke&&cold>=6&&cold<35&&delta>0,"cold wake failed");
                log("BERTH_BLOCK_COLD unloaded="+cold+" wake=B elapsed=0 cash=3");
                l.getChunkSource().addRegionTicket(FIXTURE,lease,3,owner);
                leasedAt=now;ticket=true;phase=Phase.PREPARE;
            }else{
                check(phase==Phase.BLOCKED&&blocked>=46&&blocked<120&&delta>0&&stone&&ticket&&
                        PassageClearance.test(l,end)==PassageClearance.Status.OBSTACLE,"wrong refusal "+blocked);
                phase=Phase.REJECTED;
                log("BERTH_BLOCK_REJECTED held="+blocked+" realTicks="+(now-waitStart)+" along="+along+" elapsed=0 cash=3");
            }
        }
        if(phase==Phase.PREPARE&&l.isPositionEntityTicking(obstruction)&&l.isPositionEntityTicking(SeaBerth.gate(7))&&
                PassageClearance.test(l,end)==PassageClearance.Status.CLEAR){
            check(l.getBlockState(obstruction).is(Blocks.AIR)&&
                    l.setBlock(obstruction,Blocks.CHISELED_STONE_BRICKS.defaultBlockState(),18),"expected air in the empty berth");
            stone=true;
            check(PassageClearance.test(l,end)==PassageClearance.Status.OBSTACLE,"marker not solid");
            log("BERTH_BLOCK_FIXTURE air->chiseled_stone_bricks at="+obstruction);
            phase=Phase.BLOCKED;
        }
        if(phase==Phase.REJECTED&&delta>0&&++moving>=12){
            restore(l);
            check(PassageClearance.test(l,end)==PassageClearance.Status.CLEAR,"berth still occupied");
            log("BERTH_BLOCK_RESTORED moving="+moving+" elapsed=0 air=true");
            phase=Phase.RETRY;
        }
    }

    private void next(){step++;age=opened=steady=0;}
    private boolean photo(Minecraft mc,String key){
        if(writing==null)writing=AtlasSmokePackTurn.capture(mc,"berth_block_"+key);
        if(!writing.isDone())return false;
        check(writing.join(),"missing frame "+key);
        photos++;writing=null;log("BERTH_BLOCK_SHOT "+key);
        return true;
    }
    private boolean button(Minecraft mc,SailOrder op,String key){
        if(mc.screen==null){
            opened=0;
            if(age%12==1&&SailClient.toggleReady())AtlasSmokeMap.key(mc,GLFW_KEY_B);
            return false;
        }
        var ui=mc.screen;
        check(ui instanceof SailClientPanel,"wrong panel "+ui);
        if(++opened<6)return false;
        var state=AtlasSmokeHooks.received();
        if(state==null||!state.ship().equals(hull)||!state.has(op))return false;
        check(state.balance()==(op==PASSAGE?6:3)&&!state.has(WAKE),"stale ticket");
        String label=SailText.action(op).getString();
        for(var child:ui.children())if(child instanceof AbstractWidget w&&w.visible&&w.active&&
                w.getMessage().getString().equals(label)){
            int x=w.getX()+w.getWidth()/2,y=w.getY()+w.getHeight()/2;
            check(ui.getChildAt(x,y).orElse(null)==w,"covered control "+op);
            if(!photo(mc,key))return false;
            check(ui.mouseClicked(x,y,0),"failed click "+op);
            ui.mouseReleased(x,y,0);
            if(mc.screen==ui)ui.keyPressed(GLFW_KEY_ESCAPE,0,0);
            log("BERTH_BLOCK_CLICK "+op+" attempt="+key);
            return true;
        }
        throw new IllegalStateException("missing button "+op);
    }
    private boolean walk(Minecraft mc,ShipFrame f,double u,double v){
        var p=mc.player;
        if(mc.screen!=null)return true;
        double dx=f.wx(u,v)-p.getX(),dz=f.wz(u,v)-p.getZ();
        if(hypot(dx,dz)<.34)return ++steady>8&&standing&&p.onGround();
        float yaw=(float)toDegrees(atan2(-dx,dz));
        p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(17);
        mc.options.keyUp.setDown(true);steady=0;
        return false;
    }
    private boolean client(Minecraft mc){
        var p=mc.player;
        check(mc.getSingleplayerServer()==host&&owner.equals(p.getUUID())&&!mc.isPaused()&&++age<1200,
                "berth block stalled step="+step+" phase="+phase+" feet="+p.position());
        mc.options.keyUp.setDown(false);
        Windship ship=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship w&&(hull==null||hull.equals(w.getUUID()))){
            check(ship==null,"duplicate ships");ship=w;
        }
        if(ship==null)return false;
        if(hull==null)hull=ship.getUUID();
        var f=ship.frame();
        switch(step){
            case 0->{
                var gate=mc.level.getBlockState(SeaBerth.gate(6));
                if(age<40||!gate.is(Blocks.SPRUCE_FENCE_GATE)||!gate.getValue(BlockStateProperties.OPEN))break;
                if(f.u(p.getX(),p.getZ())< -1.8)mc.options.keyUp.setDown(true);
                else if(standing&&++steady>=9)next();
            }
            case 1->{if(button(mc,PASSAGE,"book"))next();}
            case 2->{if(phase==Phase.SIGNED&&walk(mc,f,-1.75,-3.6))next();}
            case 3->{if(walk(mc,f,-2.7,-6.65))next();}
            case 4->{if(button(mc,CAST,"cast"))next();}
            case 5->{if(phase==Phase.COLD&&along>=27&&button(mc,REST_PORT,"cold"))next();}
            case 6->{
                var state=AtlasSmokeHooks.received();
                if(cold<7||state==null||!state.ship().equals(hull)||!state.has(WAKE)||
                        !SailClient.current(state)||!SailClient.toggleReady())break;
                check(mc.screen==null,"wake hidden");
                woke=true;AtlasSmokeMap.key(mc,GLFW_KEY_B);next();
            }
            case 7->{if(phase==Phase.BLOCKED&&walk(mc,f,-2.7,-6.65)&&button(mc,REST_PORT,"blocked"))next();}
            case 8->{if(phase==Phase.RETRY&&walk(mc,f,-2.7,-6.65)&&button(mc,REST_PORT,"retry"))next();}
            case 9->{
                if(phase!=Phase.LANDED||!ship.aboard(p)||!p.onGround()||abs(p.getY()-67)>.025||++steady<15)break;
                if(photo(mc,"landed"))next();
            }
            case 10->{return true;}
        }
        return false;
    }
    static int arrive(ServerPlayer p){
        var a=active;
        if(a.failure!=null)throw a.failure;
        var b=VoyageBook.get(p.serverLevel());
        check(a.phase==Phase.LANDED&&a.photos==6&&a.landed>=12&&a.woke&&a.cold>=6&&a.blocked>=46&&a.moving>=12&&
                !a.stone&&!a.ticket&&a.offset>0&&b.coins(a.owner)==3&&b.contract(a.owner).port()==7&&
                p.serverLevel().getBlockState(a.obstruction).isAir(),"incomplete obstruction test");
        log("BERTH_BLOCK_OK cold="+a.cold+" blocked="+a.blocked+" resumed="+a.moving+
                " elapsed="+a.offset+" restored=true silver=3 photos="+a.photos);
        active=null;
        return a.photos;
    }
}
