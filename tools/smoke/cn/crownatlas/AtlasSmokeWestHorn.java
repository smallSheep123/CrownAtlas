package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeMap.key;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** A later muster than WestBearing. The player must ride into live flags
 * before the signal and still be in the saddle when the order arrives. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestHorn implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeWestHorn> active=new WeakReference<>(null);
    private static final String ROUTE=AtlasSmokePreflight.WEST_HORN;
    private static final List<String> SHOTS=List.of("quiet","horn","paper","foot").stream().map(n->ROUTE+"_"+n).toList();
    private static final int SKIP=12000;
    private enum Step { MOUNT,SOUTH,EAST,WAIT,PAPER,WEST,DOWN,FOOT }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final ServerLevel level;
    private final Horse horse;
    private final UUID owner;
    private Vec3 last;
    private UUID ford,west;
    private long muster,call;
    private double road,after;
    private volatile long tick=-1,received,landed;
    private volatile boolean riding,watching;
    private volatile int notices,musters,seconds,distance;
    private volatile String problem;
    private volatile Step step=Step.MOUNT;
    private int age,frame;
    private boolean writing;

    AtlasSmokeWestHorn(ServerPlayer p,Path save,String scratch,long seed){
        // Only borrow the original guarded isolated purchase fixture. Never
        // run its K order, ride controller, movement sampling or clock checks.
        new AtlasSmokeWestRider(p,save,scratch,seed);
        level=p.serverLevel();owner=p.getUUID();last=p.position();
        var owned=VoyageBook.get(level).mounts.owned(owner);
        check(owned!=null&&level.getEntity(owned) instanceof Horse,"missing WestRider mount");
        horse=(Horse)level.getEntity(owned);
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return SHOTS;}
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void message(ClientChatReceivedEvent.System event){
        var a=active.get();
        if(a==null||event.isCanceled()||event.isOverlay()||
                !(event.getMessage().getContents() instanceof TranslatableContents msg))return;
        if(msg.getKey().equals("journey.crownatlas.sand.muster"))a.musters++;
        if(!msg.getKey().equals("journey.crownatlas.west.dawn.order"))return;
        var p=Minecraft.getInstance().player;
        if(p==null||!(p.getVehicle() instanceof Horse h)||!h.getUUID().equals(a.horse.getUUID())||
                !a.riding||!a.watching||a.tick<a.call||a.notices!=0||msg.getArgs().length!=2){
            a.problem="early, duplicate or unmounted order";return;
        }
        try{
            a.distance=Integer.parseInt(String.valueOf(msg.getArgs()[0]));
            a.seconds=Integer.parseInt(String.valueOf(msg.getArgs()[1]));
            a.notices++;
        }catch(NumberFormatException e){a.problem="bad order arguments";}
    }
    @Override public void sample(ServerPlayer p){
        var f=SandFront.get(level);var c=WestCampaign.get(level);var b=VoyageBook.get(level);
        long now=level.getGameTime();
        if(tick<0){
            check(now<400&&now==level.getDayTime()&&p.onGround()&&!p.isPassenger()&&
                    p.distanceToSqr(11721.5,71,8124.5)<.01&&f.batch()==null&&c.started()<0&&f.musterAt()==16000,
                    "not a fresh morning at Sandford");
            level.getServer().getWorldData().overworldData().setGameTime(now+SKIP);
            tick=level.getGameTime();
            check(tick==now+SKIP&&level.getDayTime()==now,"changed daylight");
            log("HORN_CLOCK horse="+horse.getUUID()+" sun="+now+" skip=12000 tick="+tick+" hires=2 called=false");
            return;
        }
        boolean mounted=p.getVehicle()==horse;
        double stride=p.position().subtract(last).horizontalDistance();
        var hires=b.escorts.live(owner);
        check(problem==null&&p.serverLevel()==level&&p.getUUID().equals(owner)&&p.isAlive()&&p.getHealth()==20&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&
                p.getInventory().isEmpty()&&!p.isInWall()&&!p.isInWaterOrBubble()&&now==tick+1&&now-level.getDayTime()==SKIP&&
                !f.locked()&&!c.locked()&&!b.locked()&&f.pledgedSide(owner)==0&&b.coins(owner)==6&&b.contract(owner)==null&&
                hires!=null&&!hires.active()&&hires.count()==2&&!b.march.free.travelling(owner)&&b.march.free.present()==0,
                "unexpected rider, clock or contract at "+now+" "+problem);
        check(horse.isAlive()&&horse.getHealth()==24&&horse.isSaddled()&&level.getEntity(horse.getUUID())==horse&&
                horse.getUUID().equals(b.mounts.owned(owner))&&SaddleYard.owned(owner,horse)&&
                (!p.isPassenger()||mounted&&horse.getControllingPassenger()==p)&&
                stride<(mounted==riding?1.4:mounted?3.4:2.4),"lost mount or jump "+last+" -> "+p.position());
        if(mounted&&riding){road+=stride;if(received>0)after+=stride;}
        if(riding&&!mounted){
            check(step==Step.DOWN&&received>0&&after>=16&&landed==0,"unexpected dismount");
            landed=now;
            log("HORN_DOWN at="+now+" ridden="+road+" after="+after+" orders="+notices);
        }
        riding=mounted;last=p.position();
        if(ford==null&&f.batch()!=null){
            ford=f.batch();muster=f.opened();call=muster+400;
            check(now==muster&&muster<13000&&mounted&&road>5,"missed mounted approach");
            log("HORN_MUSTER ford="+ford+" at="+now+" signal="+call+" riding=true");
        }
        if(ford!=null){
            check(ford.equals(f.batch())&&f.phase()==cn.crownatlas.conflict.Conflict.Phase.STANDOFF&&
                    f.alive(1)==12&&f.alive(2)==12,"different muster or casualty");
            watching=p.distanceToSqr(SandField.watch().x,p.getY(),SandField.watch().z)<4&&f.scene.active();
            if(now<call)check(c.fight()==null&&notices==0&&mounted,"premature order");
            else{
                check(c.started()==call&&c.phase()==WestCampaign.Phase.MARCH&&c.plan()==WestRoute.Plan.BATTLE&&
                        c.early()==null&&c.fight()!=null&&c.fight().opened()==muster+SandFront.MUSTER&&
                        c.fight().ally(owner)==0&&!c.met(owner),"not the live late dispatch");
                if(west==null){
                    check(now==call&&watching&&mounted&&road>98&&notices==0,"not waiting by the flags");
                    west=c.batch();
                    log("HORN_DISPATCH ford="+ford+" west="+west+" at="+now+" war="+c.fight().opened()+" riding=true");
                }
                check(west.equals(c.batch())&&notices<=1,"replaced dispatch");
                if(received==0&&notices==1){
                    received=now;
                    check(watching&&riding&&musters==0&&now>call&&now<=call+30&&seconds==50&&
                            distance==Math.round(p.position().subtract(WestRoute.CENTER).horizontalDistance()),"wrong field order");
                    log("HORN_HEARD west="+west+" at="+now+" metres="+distance+" seconds="+seconds+" riding=true");
                }
                check(received>0||now-call<31,"no mounted order");
            }
        }
        tick=now;
    }
    private void next(Step to){step=to;age=0;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,boolean ready){
        if(!ready&&!writing)return false;
        writing=!capture.test(mc,SHOTS.get(frame));
        if(!writing)frame++;
        return !writing;
    }
    private void bearing(Minecraft mc,DawnBearing.Mark mark,String view){
        check(mark!=null&&Math.abs(mark.metres()-distance)<=1&&
                (mark.edge()==null||mark.edge().x()<0&&mark.edge().y()<0)&&
                !ChartClient.known(11460,8024)&&ChartClient.pin()==null&&riding,"wrong destination, pin or fog");
        int pixels=AtlasSmokeWestBearing.amber(mc,ROUTE,SHOTS.get(frame-1),mark);
        log("HORN_BEARING view="+view+" at="+tick+" metres="+mark.metres()+" amber="+pixels+" fog=true");
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(tick<0||mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keySprint.setDown(false);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        check(++age<650&&problem==null&&(mc.screen==null||step==Step.PAPER)&&RoadPulse.meter()<0,
                "stalled horn "+step+" at="+tick+" feet="+p.position()+" "+problem);
        if(age%200==0)log("HORN_PROGRESS step="+step+" tick="+tick+" feet="+p.position()+" notices="+notices);
        if(notices==0)check(ChartClient.miniDawn()==null,"preemptive bearing");
        switch(step){
            case MOUNT->{
                if(p.getVehicle() instanceof Horse&&riding)next(Step.SOUTH);
                else if(!p.isPassenger()&&mc.level.getEntity(horse.getId()) instanceof Horse h&&h.getUUID().equals(horse.getUUID())&&
                        walk.face(mc,h.getX(),h.getY()+1.17,h.getZ())&&age%10==0&&
                        mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==h)
                    mc.gameMode.interact(p,h,InteractionHand.MAIN_HAND);
            }
            case SOUTH->{if(p.getZ()>=8208.8)next(Step.EAST);else walk.go(mc,11721.5,8215,.1);}
            case EAST->{if(p.getX()>=11741.8)next(Step.WAIT);else walk.go(mc,11742.5,8209.5,.2);}
            case WAIT->{
                boolean aimed=walk.face(mc,11765.5,69,8209.5);
                if(frame==0){
                    if(photo(mc,capture,aimed&&watching&&age>=10&&ChartClient.miniMode()==0)){
                        check(notices==0&&tick<call&&ChartClient.miniDawn()==null,"already received direction");
                        log("HORN_QUIET at="+tick+" signal="+call+" riding=true orders=0 hud=false");
                    }
                }else if(received>0&&photo(mc,capture,aimed&&ChartClient.miniDawn()!=null)){
                    bearing(mc,ChartClient.miniDawn(),"HUD");
                    key(mc,GLFW_KEY_M);next(Step.PAPER);
                }
            }
            case PAPER->{
                if(age>=6&&mc.screen instanceof ChartScreen ui&&ui.view()!=null&&photo(mc,capture,ui.dawn()!=null)){
                    check(ui.source.dawn()!=null&&ui.source.intel()==null,"no map order or remote intel");
                    bearing(mc,ui.dawn(),"MAP");
                    key(mc,GLFW_KEY_M);next(Step.WEST);
                }
            }
            case WEST->{
                // Leave on the paved strip. A full-width horse centred on
                // 8209.5 brushes the two-block bank at (11735,8210).
                if(p.getX()<=11722.1)next(Step.DOWN);
                else if(p.getX()>11739.4)walk.go(mc,11738.5,8207.75,.1);
                else walk.go(mc,11717,8208.15,.1);
            }
            case DOWN->{
                if(age>10&&p.isPassenger())mc.options.keyShift.setDown(true);
                if(!p.isPassenger()&&landed>0&&p.onGround())next(Step.FOOT);
            }
            case FOOT->{
                if(photo(mc,capture,walk.face(mc,11742.5,71,8209.5)&&p.onGround()&&tick-landed>=60&&musters==1))return true;
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        check(frame==SHOTS.size()&&step==Step.FOOT&&landed>received&&received>0&&tick-landed>=60&&
                !p.isPassenger()&&p.onGround()&&p.distanceToSqr(SandField.center())<68*68&&
                notices==1&&musters==1&&problem==null&&west!=null&&ford!=null,"incomplete dismount "+problem);
        log("REGIONAL_WEST_HORN_OK west="+west+" horse="+horse.getUUID()+" at="+tick+
                " orders=1 foot=1 silver=6 hires=2 called=false neutral=true");
    }
}
