package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** The observer waits for the real herb trader, uses the real conversation,
 * walks the quay, opens M and right-clicks the post. Server is read-only. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRelay {
    private static volatile AtlasSmokeRelay run;
    static boolean matches(View v){return v.name().equals("rain_relay_white");}
    static boolean drive(Minecraft mc,Mark mark,Path save,String scratch,long seed){
        if(run==null){
            if(mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null
                    ||!mc.player.onGround()||mc.player.position().distanceToSqr(mark.position())>.01)return false;
            run=new AtlasSmokeRelay(mc,save,scratch,seed);
        }
        return run.step(mc);
    }
    static int arrive(ServerPlayer player){
        var r=run;run=null;
        if(r.failed!=null)throw r.failed;
        var b=VoyageBook.get(player.serverLevel());
        check(player.getUUID().equals(r.owner)&&r.items.equals(player.getInventory().save(new ListTag()))
                &&b.coins(r.owner)==r.before+1&&b.whiteSail.carried(r.owner)==null
                &&r.walked>75&&r.walked<95&&r.shots==5,"wrong final delivery");
        log("RELAY_PASS shots="+r.shots+" took="+r.first+" returned=true retook="+r.ticket+
                " distance="+r.walked+" maxStep="+r.maxStep+" silver="+r.before+"->"+b.coins(r.owner)+" items=unchanged");
        return r.shots;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void watch(TickEvent.ServerTickEvent e){
        var r=run;
        if(r==null||e.phase!=TickEvent.Phase.END||r.host!=e.getServer()||r.failed!=null)return;
        try{r.observe();}catch(RuntimeException failure){r.failed=failure;}
    }
    private enum Phase { WAIT, TALK, ASK, WEATHER, ACCEPT, UNDO, AGAIN, WALK, MAP, AIM, PAY }
    private record Read(long time,QuayRelay.Bag waiting,QuayRelay.Bag held,long money){}
    private final MinecraftServer host;
    private final UUID owner;
    private volatile Read latest;
    private volatile RuntimeException failed;
    private long before,first,ticket;
    private ListTag items;
    private Vec3 last;
    private double walked,maxStep;
    private Wayfarer vendor;
    private int frame,since,shots,stop,stalled,uses;
    private boolean mapped;
    private Phase phase=Phase.WAIT;
    private CompletableFuture<Boolean> picture;
    private static final int[][] PATH={{2310,52},{2313,52},{2313,40},{2339,40},{2339,65},{2350,65}};

    AtlasSmokeRelay(Minecraft mc,Path save,String scratch,long seed){
        host=mc.getSingleplayerServer();
        check(host!=null&&mc.isLocalServer()&&mc.getCurrentServer()==null
                &&host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)
                &&host.getWorldData().getLevelName().equals(scratch)&&host.overworld().getSeed()==seed,
                "wrong local world for White Sail");
        owner=mc.player.getUUID();
        log("RELAY_BEGIN at="+mc.player.position());
    }
    private void observe(){
        var p=host.getPlayerList().getPlayer(owner);
        check(p!=null&&p.isAlive()&&p.serverLevel()==host.overworld()&&!p.isPassenger()&&!p.getAbilities().flying
                &&p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE,"lost volunteer");
        var book=VoyageBook.get(p.serverLevel());
        var pos=p.position();
        if(last==null){
            items=p.getInventory().save(new ListTag());
            before=book.coins(owner);
            check(book.whiteSail.active()==0,"expected a fresh market");
        }else{
            var delta=pos.subtract(last);
            maxStep=max(maxStep,delta.horizontalDistance());
            walked+=delta.horizontalDistance();
            check(maxStep<.75&&abs(delta.y())<.7&&!p.isInWaterOrBubble(),"left quay at "+pos);
        }
        last=pos;
        latest=new Read(p.serverLevel().getGameTime(),book.whiteSail.waiting(),book.whiteSail.carried(owner),book.coins(owner));
    }
    private void go(Phase next){
        log("RELAY_PHASE "+phase+" -> "+next+" t="+latest.time()+" read="+latest);
        phase=next;since=frame;
    }
    private static void look(Minecraft mc,Vec3 target){
        var p=mc.player;
        var d=target.subtract(p.getEyePosition());
        p.setYRot((float)toDegrees(atan2(-d.x,d.z)));
        p.setYHeadRot(p.getYRot());
        p.setXRot((float)toDegrees(atan2(-d.y,d.horizontalDistance())));
    }
    private void request(Minecraft mc){
        if(mc.screen!=null||vendor==null)return;
        look(mc,vendor.getEyePosition());
        if(!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=vendor||!mc.player.hasLineOfSight(vendor))return;
        check(mc.gameMode.interact(mc.player,vendor,InteractionHand.MAIN_HAND).consumesAction(),"conversation refused");
        mc.player.swing(InteractionHand.MAIN_HAND);
        go(Phase.TALK);
    }
    private void click(Minecraft mc,String key){
        var ui=(TravellerClient.Conversation)mc.screen;
        var label=TravellerClient.text(key).getString();
        check(!label.startsWith("journey.")&&!ui.isPauseScreen()&&ui.getTitle().getString().equals(vendor.line("name").getString()),
                "bad dialog "+key);
        for(var child:ui.children()){
            if(!(child instanceof TravellerClient.Reply button)||!label.equals(button.getMessage().getString()))continue;
            int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
            check(button.active&&button.visible&&ui.mouseClicked(x,y,0),"inactive "+key);
            ui.mouseReleased(x,y,0);
            return;
        }
        throw new IllegalStateException("missing answer "+key);
    }
    private boolean photo(Minecraft mc,String label){
        if(picture==null){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=dir.resolve("atlas-relay-"+label+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"unexpected photo file");
            var writing=new CompletableFuture<Boolean>();picture=writing;
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    m->writing.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        if(!picture.isDone())return false;
        check(picture.join(),"missing relay image "+label);
        shots++;picture=null;
        return true;
    }
    private boolean step(Minecraft mc){
        if(failed!=null)throw failed;
        var r=latest;
        if(r==null)return false;
        int age=++frame-since;
        check(mc.getSingleplayerServer()==host&&mc.player!=null&&mc.level!=null&&owner.equals(mc.player.getUUID()),"lost relay player");
        check(age<(phase==Phase.WAIT?7600:phase==Phase.WALK?1000:260),"relay timeout "+phase+" at "+mc.player.position()+" "+r);
        var p=mc.player;
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.hideGui=false;
        if(phase!=Phase.PAY)check(before==r.money(),"premature reward");
        switch(phase){
            case WAIT -> {
                if(age%600==0)log("RELAY_WAIT t="+r.time()+" player="+p.position()+" offer="+r.waiting());
                if(r.waiting()==null)return false;
                check(r.waiting().source()==3&&WhiteSailClient.destination()==null,"wrong first arrival");
                for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&"herbs/1".equals(w.identity())
                        &&w.activity()==Wayfarer.Activity.SHELTER&&p.distanceToSqr(w)<2.9*2.9)vendor=w;
                request(mc);
            }
            case TALK -> {
                if(!(mc.screen instanceof TravellerClient.Conversation)||age<12)return false;
                if(uses==0){click(mc,"askJourney");go(Phase.ASK);}
                else if(uses==1){
                    if(!photo(mc,"return"))return false;
                    click(mc,"relay.returnHerbs");go(Phase.UNDO);
                }else{
                    click(mc,"relay.takeHerbs");go(Phase.ACCEPT);
                }
            }
            case ASK -> {
                if(age<10)return false;
                click(mc,"weatherTalk");go(Phase.WEATHER);
            }
            case WEATHER -> {
                if(age<14||!photo(mc,"offer"))return false;
                click(mc,"relay.takeHerbs");go(Phase.ACCEPT);
            }
            case ACCEPT -> {
                if(mc.screen!=null||age<10||r.held()==null||WhiteSailClient.destination()==null)return false;
                check(WhiteSailRelay.POST.equals(WhiteSailClient.destination())&&WhiteSailClient.objective()!=null
                        &&r.held().kind()==QuayRelay.Kind.HERBS&&r.waiting()==null,"goal mismatch");
                if(uses==0){first=r.held().serial();uses++;go(Phase.AGAIN);}
                else{
                    ticket=r.held().serial();
                    check(ticket>first,"stale transfer ticket");go(Phase.WALK);
                }
            }
            case UNDO -> {
                if(mc.screen!=null||age<8||r.held()!=null||WhiteSailClient.destination()!=null)return false;
                check(r.waiting()!=null&&r.waiting().serial()>first,"no reissued receipt");
                uses++;go(Phase.AGAIN);
            }
            case AGAIN -> {if(age>5)request(mc);}
            case WALK -> {
                check(r.held()!=null&&r.held().serial()==ticket,"missing receipt en route");
                if(!mapped&&stop==4){
                    if(!p.onGround()||p.getDeltaMovement().horizontalDistance()>.005
                            ||!ChartClient.known(WhiteSailRelay.POST.getX(),WhiteSailRelay.POST.getZ()))return false;
                    AtlasSmokeMap.key(mc,GLFW_KEY_M);go(Phase.MAP);return false;
                }
                if(stop==PATH.length){
                    if(!p.onGround()||p.getDeltaMovement().horizontalDistance()>.005)return false;
                    go(Phase.AIM);return false;
                }
                var next=PATH[stop];
                double dx=next[0]+.5-p.getX(),dz=next[1]+.5-p.getZ();
                if(hypot(dx,dz)<.40){stop++;stalled=0;return false;}
                stalled=p.horizontalCollision?stalled+1:0;
                check(stalled<50,"blocked on quay "+p.position());
                p.setYRot((float)toDegrees(atan2(-dx,dz)));p.setYHeadRot(p.getYRot());
                p.setXRot(5);mc.options.keyUp.setDown(true);
            }
            case MAP -> {
                if(!(mc.screen instanceof ChartScreen)||age<18||!photo(mc,"map"))return false;
                check(WhiteSailClient.destination()!=null&&ChartClient.pin()==null,"goal replaced personal pin");
                mapped=true;AtlasSmokeMap.key(mc,GLFW_KEY_M);go(Phase.WALK);
            }
            case AIM -> {
                if(mc.screen!=null)return false;
                look(mc,WhiteSailRelay.POST.getCenter());
                if(age<15||!(mc.hitResult instanceof BlockHitResult hit)||!hit.getBlockPos().equals(WhiteSailRelay.POST)
                        ||!photo(mc,"post"))return false;
                KeyMapping.click(mc.options.keyUse.getKey());go(Phase.PAY);
            }
            case PAY -> {
                if(age<14||r.held()!=null||WhiteSailClient.destination()!=null)return false;
                check(r.money()==before+1&&WhiteSailClient.objective()==null&&ChartClient.pin()==null,"wrong delivery settlement");
                return photo(mc,"paid");
            }
        }
        return false;
    }
}
