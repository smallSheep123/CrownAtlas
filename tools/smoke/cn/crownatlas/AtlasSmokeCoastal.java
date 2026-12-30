package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** Fresh Salt Cliff world, real W, B, menu clicks and G. Server callbacks
 * observe only. Optional real relog. No fixture, time change or repositioning. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCoastal {
    private static volatile AtlasSmokeCoastal active;
    private static final SailOrder[] ORDERS={WATCH,PROTECT,PLAIN,PROTECT,CAST};
    private final AtlasSmokeOffing chase=new AtlasSmokeOffing("coastal_watch");
    private volatile MinecraftServer server;
    private final AtlasSmokeCoastalResume resume;
    private final AtlasSmokeCoastalPay pay;
    private final UUID owner;
    private final float health;
    private volatile UUID hull;
    private volatile RuntimeException failure;
    private volatile int phase;
    private volatile boolean supported;
    private int tick,lastB=-40,sent,actionTick,opening,photos,atSea;
    private long initial=-1,day,revision=-1;
    private double progress,step;
    private boolean acted,walked;
    private Vec3 last;
    private CompletableFuture<Boolean> saving;

    static boolean matches(AtlasSmokeViews.View view){
        return view.name().equals("coastal_watch")||view.name().equals("coastal_resume")||AtlasSmokeCoastalPay.matches(view);
    }
    private AtlasSmokeCoastal(Minecraft mc,AtlasSmokeViews.View view,Path save,String scratch,long seed)throws IOException{
        check(mc.isLocalServer()&&mc.getSingleplayerServer()!=null&&mc.getCurrentServer()==null,"not isolated");
        server=mc.getSingleplayerServer();owner=mc.player.getUUID();health=mc.player.getHealth();
        check(mc.player.blockPosition().equals(SeaBerth.start())&&abs(mc.player.getYRot()+90)<.5,"salt start");
        check(!mc.options.hideGui,"HUD required");
        resume=view.name().equals("coastal_resume")?new AtlasSmokeCoastalResume(mc,save,scratch,seed):null;
        pay=AtlasSmokeCoastalPay.matches(view)?new AtlasSmokeCoastalPay():null;
    }
    static boolean drive(Minecraft mc,AtlasSmokeViews.View view,Path save,String scratch,long seed){
        try{
            if(active!=null&&active.failure!=null)throw active.failure;
            if(active!=null&&active.resume!=null&&active.resume.reloading(mc))return false;
            if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
            if(active==null)active=new AtlasSmokeCoastal(mc,view,save,scratch,seed);
            return active.client(mc);
        }catch(IOException bad){throw new UncheckedIOException(bad);}
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event){
        var r=active;
        if(r==null||r.resume==null||!(event.getEntity() instanceof ServerPlayer p))return;
        try{
            var next=p.serverLevel().getServer();
            check(next!=r.server,"old host reused");
            r.resume.login(p);
            r.progress=r.resume.along();
            r.last=p.position();
            r.server=next;
        }catch(RuntimeException bad){r.failure=bad;}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void observe(TickEvent.ServerTickEvent event){
        var run=active;
        if(run==null||run.server!=event.getServer()||event.phase!=TickEvent.Phase.END||run.failure!=null)return;
        if(run.resume!=null&&run.resume.offline())return;
        try{run.sample();}catch(RuntimeException bad){run.failure=bad;}
    }
    private void sample(){
        var p=server.getPlayerList().getPlayer(owner);
        var level=server.overworld();
        check(p!=null&&p.serverLevel()==level&&p.isAlive()&&p.getHealth()>=health&&
                !p.isInWaterOrBubble()&&p.getY()>=65.95&&!p.getAbilities().flying,"left ship or world");
        if(initial<0){initial=level.getGameTime();day=level.getDayTime();}
        check(level.getGameTime()-initial==level.getDayTime()-day,"daylight skipped");
        if(last!=null){
            double delta=p.position().distanceTo(last);
            check(delta<1.85,"non-walking displacement "+delta);step=max(step,delta);
        }
        last=p.position();
        var b=VoyageBook.get(level);
        if(pay!=null&&pay.running&&pay.sample(p,b,hull,progress,atSea))return;
        check(!b.locked()&&b.completed(owner)==0&&b.coins(owner)==6,"history or cash changed");
        if(hull==null)return;
        var v=b.find(hull);
        if(resume!=null&&level.getEntity(hull)==null&&resume.waitingForDeck(p,v))return;
        check(v!=null&&level.getEntity(hull) instanceof Windship,"ship disappeared");
        var ship=(Windship)level.getEntity(hull);
        supported=ship.aboard(p)&&abs(p.getY()-67)<.02;
        if(v.free()){check(phase==0&&!v.protection&&!v.onDuty(),"signed job abandoned");return;}
        check(v.owns(p)&&v.run==1&&v.job==ShipRecord.Job.WATCH&&v.load==0&&
                v.course.from()==6&&v.course.to()==7&&supported,"wrong voyage or support");
        if(v.stage==ShipRecord.Stage.SIGNED){
            check(v.raidState==0&&v.protectionPay()==0&&v.course.progress()==0,"premature reward or motion");
            if(phase==0||v.protection!=(phase==2||phase==4)){
                int n=phase+1;
                check(n<=4&&v.protection==(n==2||n==4)&&v.revision>revision,"unexpected toggle");
                revision=v.revision;
                log("COASTAL_ACK "+ORDERS[n-1]+" revision="+revision+" protected="+v.protection+" cash=6");
                phase=n;
            }
            return;
        }
        check(v.onDuty()&&v.protection&&phase>=4&&phase<=5,"wrong departure");
        if(phase==4){
            check(v.revision>revision&&v.course.progress()<1,"skipped cast");
            log("COASTAL_ACK CAST prior=0 revision="+v.revision+" protected=true cash=6");
            chase.watch(hull);phase=5;
        }
        double along=v.course.progress();
        if(resume!=null)resume.sample(p,ship,v);
        check(along>=progress&&along-progress<=.501&&!v.course.manual(),"skipped progress "+progress+"->"+along);
        check(v.protectionPay()==(v.raidState==3?6:0)&&v.wage()==0,"unearned or missing premium");
        if(progress<600&&along>=600){
            check(v.raidState==1&&along<600.5&&v.sailingTicks>=1200,"missing 600m trigger");
            log("COASTAL_SIGHT along="+along+" sailingTicks="+v.sailingTicks+" clock="+(level.getGameTime()-initial));
        }
        progress=along;atSea++;
        chase.sample(p,ship,v,b,6);
    }
    private boolean photo(Minecraft mc,String name){
        if(resume!=null)name=name.replace("coastal_watch","coastal_resume");
        if(pay!=null)name=name.replace("coastal_watch","coastal_pay");
        if(saving==null){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=dir.resolve("atlas-"+name+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"unsafe photo");
            var result=new CompletableFuture<Boolean>();saving=result;
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    msg->result.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        if(!saving.isDone())return false;
        check(saving.join(),"screenshot failed");saving=null;photos++;return true;
    }
    private boolean client(Minecraft mc)throws IOException{
        if(failure!=null)throw failure;
        check(mc.getSingleplayerServer()==server&&owner.equals(mc.player.getUUID())&&
                !mc.isPaused()&&++tick<(pay!=null?72000:6400),"lost server or timed out");
        mc.options.keyUp.setDown(false);
        if(sent==ORDERS.length&&phase==5){
            if(pay!=null&&pay.running)return pay.client(mc,hull,this::photo);
            if(resume!=null&&resume.hold(mc,hull,this::photo))return false;
            if(mc.screen instanceof SailClientPanel){mc.screen.onClose();return false;}
            check(mc.screen==null,"unexpected UI at sea");
            if(!chase.client(mc,hull,true,this::photo))return false;
            if(pay==null)return true;
            check(photos==ORDERS.length+AtlasSmokeOffing.SHOTS,"incomplete offing photos");
            pay.running=true;
            return false;
        }
        var p=mc.player;
        Windship ship=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship s&&(hull==null||hull.equals(s.getUUID()))){
            check(ship==null,"multiple candidates");ship=s;
        }
        if(ship==null){check(tick<350,"missing dock");return false;}
        if(hull==null)hull=ship.getUUID();
        if(!acted){
            check(abs(p.getYRot()+90)<.5&&tick<420,"boarding failed");
            var gate=mc.level.getBlockState(SeaBerth.gate(6));
            if(tick<45||!gate.is(Blocks.SPRUCE_FENCE_GATE)||!gate.getValue(BlockStateProperties.OPEN))return false;
            if(ship.frame().u(p.getX(),p.getZ())< -1.80){walked=true;mc.options.keyUp.setDown(true);return false;}
            if(!supported||!ship.aboard(p)||!p.onGround())return false;
            check(walked,"no boarding walk");acted=true;actionTick=tick;
            log("COASTAL_BOARD feet="+p.position()+" t="+tick);
        }
        check(tick-actionTick<180,"order timeout sent="+sent+" ack="+phase);
        if(sent!=phase||tick-actionTick<10||sent>=ORDERS.length)return false;
        if(mc.screen==null){
            opening=0;
            if(tick-lastB>=15){lastB=tick;AtlasSmokeMap.key(mc,GLFW_KEY_B);}
            return false;
        }
        check(mc.screen instanceof SailClientPanel,"not the vessel menu");
        if(++opening<5)return false;
        var state=AtlasSmokeHooks.received();
        var order=ORDERS[sent];
        check(state!=null&&state.ship().equals(hull)&&state.balance()==6&&state.has(order),"wrong client order "+order);
        if(sent>0){
            boolean task=sent==2||sent==4;
            check(state.stage()==ShipRecord.Stage.SIGNED&&state.job()==ShipRecord.Job.WATCH&&state.owner()&&
                    state.protection()==task&&state.has(PLAIN)==task&&state.has(PROTECT)!=task&&state.has(CAST),
                    "ambiguous protection controls");
        }
        var ui=mc.screen;
        for(var w:ui.children())if(w instanceof AbstractWidget b&&b.active&&b.visible&&
                b.getMessage().getString().equals(SailText.action(order).getString())){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            check(x>0&&x<ui.width&&y>0&&y<ui.height&&b.isMouseOver(x,y),"offscreen action");
            if(!photo(mc,"coastal_watch_"+sent+"_"+order.name().toLowerCase(java.util.Locale.ROOT)))return false;
            check(ui.mouseClicked(x,y,0),"button not clickable");ui.mouseReleased(x,y,0);
            if(mc.screen==ui)ui.keyPressed(GLFW_KEY_ESCAPE,0,0);
            log("COASTAL_CLICK "+order+" t="+tick+" revision="+state.revision());
            sent++;actionTick=tick;return false;
        }
        throw new IllegalStateException("missing button "+order);
    }
    static int arrive(ServerPlayer p){
        var r=active;active=null;
        if(r.failure!=null)throw r.failure;
        if(r.pay!=null){
            r.chase.verify(p,6);
            r.pay.verify(p,r.hull,r.atSea,r.photos-ORDERS.length-AtlasSmokeOffing.SHOTS);
            return r.photos;
        }
        var b=VoyageBook.get(p.serverLevel());var v=b.find(r.hull);
        check(v!=null&&v.onDuty()&&v.raidState==3&&v.protection&&v.protectionPay()==6&&
                b.completed(r.owner)==0&&b.coins(r.owner)==6&&r.atSea>=1700&&r.sent==ORDERS.length&&
                r.photos==ORDERS.length+AtlasSmokeOffing.SHOTS+(r.resume==null?0:2),"incomplete protected crossing");
        if(r.resume!=null)r.resume.verify();
        r.chase.verify(p,6);
        log("COASTAL_OK clipped=1 due=6 wallet=6 completed=0 travelTicks="+r.atSea+
                " along="+r.progress+" maxStep="+r.step+" photos="+r.photos);
        return r.photos;
    }
}
