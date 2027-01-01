package cn.crownatlas;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import cn.crownatlas.combat.Duelist.Pose;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Two unarmed approaches from the north. Hold S on the actual HUD warning
 * the first time, and only on seeing the blade lift the second time. No
 * battle fixtures, reload, artificial clock or inventory mutations. */
final class AtlasSmokeCompanionWatch implements AtlasSmokeRegional {
    private static final String PREFIX="regional_companion_watch_";
    private static final List<String> FRAMES=List.of("desk","road","birch","invite","ridge","hold","alert",
            "miss","follow","blade","safe").stream().map(s->PREFIX+s).toList();
    // Surveyed on Hold79a + North67a. Keep away from the shelter, reach
    // the guard's own northern approach outside his ten-block alert ring.
    private static final double[][] PATH={
            {-87.5,-784.5},{-87.5,-731.5},{-68.5,-731.5},{-58.5,-721.5},{-52.5,-721.5},
            {-45.5,-710.5},{-10.5,-675.5},{29.5,-675.5},{44.5,-660.5},{45.5,-653.5},
            {56.5,-642.5},{67.5,-636.5},{69.5,-636.5},{76.5,-629.5},{79.5,-629.5},
            {79.5,-624.5},{81.5,-624.5},{95.5,-626.5},{105.5,-626.5},{118.5,-613.5},
            {117.4,-611.5},{117.4,-608.6}};
    private static final Vec3 POST=new Vec3(119.5,93,-597.5);
    private enum Step {COACH,INVITE,WALK,LOOK,SIGNAL,LINE,FACE,TEST,RETREAT,REST,DONE}
    private volatile Step step=Step.COACH;
    private final UUID owner,guest,foe;
    private volatile AtlasSmokeCompanionHold first;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile int actor=-1,enemy=-1,signals,round,raised,cuts,stable;
    private volatile boolean holding,low,close,home;
    private volatile double gap;
    private volatile long tick;
    private int age,index,frames,warnings;
    private volatile boolean sent;
    private boolean back,writing;
    private Component alarm;
    private final Field message,ttl;
    private Vec3 start,leader,helper,guard,anchor;
    private long open;
    private int reserve;
    private double walked,followed;

    AtlasSmokeCompanionWatch(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();guest=Wayfarer.stableId(p.serverLevel(),Companion.ID);
        foe=WoodlandWatch.id(p.serverLevel(),p);
        first=new AtlasSmokeCompanionHold(p,save,scratch,seed);
        try{
            message=Gui.class.getDeclaredField("overlayMessageString");
            ttl=Gui.class.getDeclaredField("overlayMessageTime");
            check(message.trySetAccessible()&&ttl.trySetAccessible(),"action bar unavailable");
        }catch(ReflectiveOperationException e){throw new IllegalStateException("action bar",e);}
    }
    @Override public List<String> frames(){return FRAMES;}
    private Component overlay(Minecraft mc){
        try{return ttl.getInt(mc.gui)>0?(Component)message.get(mc.gui):null;}
        catch(ReflectiveOperationException e){throw new IllegalStateException("action bar",e);}
    }
    private static boolean key(Component c,String id){
        return c!=null&&c.getContents() instanceof TranslatableContents t&&
                t.getKey().equals("journey.crownatlas.companion."+id);
    }
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();var data=Companion.get(l);
        if(step==Step.COACH||step==Step.INVITE){
            var approach=first;
            if(approach!=null)approach.sample(p);
            if(!owner.equals(data.pact().owner()))return;
        }
        var b=VoyageBook.get(l);
        check(p.getUUID().equals(owner)&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.isPassenger()&&!p.getAbilities().mayfly&&p.getInventory().isEmpty()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.getHealth()==20&&p.getAbsorptionAmount()==0&&!p.isBlocking()&&!p.swinging&&!p.isUsingItem()&&
                !b.locked()&&b.coins(owner)==4&&b.escorts.live(owner)==null&&!data.locked()&&
                data.pact().equals(new CompanionPact(owner,1))&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                l.getDayTime()==l.getGameTime()&&l.getGameTime()>=tick,"changed watch party, kit, clock or health at "+p.position());
        tick=l.getGameTime();low=p.isShiftKeyDown();
        var w=(Wayfarer)l.getEntity(guest);
        check(w!=null&&data.present(w)&&w.isAlive()&&!w.isInWall()&&Companion.ID.equals(w.identity())&&
                (actor<0||actor==w.getId()),"missing inn companion");
        actor=w.getId();gap=w.distanceTo(p);
        close=w.onGround()&&p.onGround()&&!w.busy()&&p.hasLineOfSight(w)&&w.hasLineOfSight(p);
        if(leader!=null){
            double d=leader.subtract(p.position()).horizontalDistance();
            var delta=w.position().subtract(helper);
            check(d<(signals==0?5:.54)&&delta.horizontalDistance()<.8&&abs(delta.y)<1.16,
                    "irregular approach at "+leader+" stride="+d+" follower="+delta);
            walked+=d;followed+=delta.horizontalDistance();
            stable=close&&d<.004&&delta.lengthSqr()<.00001?stable+1:0;
        }
        leader=p.position();helper=w.position();
        boolean next=data.onWatch(owner);
        if(next!=holding){
            check(step==Step.SIGNAL&&sent&&low&&close&&gap<=3.05&&signals==round&&next==(round==0),
                    "unexpected wait order");
            var saved=data.save(new CompoundTag());
            check(saved.getInt("version")== (next?2:1)&&saved.getBoolean("holding")==next&&
                    Companion.load(saved).onWatch(owner)==next,"wrong hold receipt");
            if(next)anchor=helper;
            holding=next;signals++;
            log("WATCH_ORDER n="+signals+" held="+next+" actor="+guest+" feet="+helper+" player="+leader);
        }
        if(holding)check(helper.distanceToSqr(anchor)<.0001,"left assigned spot");
        if(!(l.getEntity(foe) instanceof RoadFighter f)){
            check(enemy<0,"sentry despawned");return;
        }
        check(f.isAlive()&&f.onWatch()&&f.visibleEnemy()&&f.getHealth()==RoadFighter.HEALTH&&
                RoadCompany.hostile(f,p)&&!WoodlandWatch.cleared(p)&&(enemy<0||enemy==f.getId()),"changed sentry");
        enemy=f.getId();guard=f.position();
        home=guard.distanceToSqr(POST)<1&&f.onGround()&&!f.swinging&&f.pose()==Pose.OPEN&&!f.effort().recovering();
        if(f.pressing()&&raised==cuts){
            var battle=RoadEngagement.current(p,b,null);
            check(battle!=null&&battle.site()==RoadEngagement.Site.SENTRY&&
                    battle.member(f.gateSide(),f.sandIndex(),f.run()),"missing woodland engagement");
            var direction=CompanionWatch.direction(leader,helper,guard,
                    ()->close&&w.hasLineOfSight(f)&&p.hasLineOfSight(f));
            // Local action-bar delivery can beat this server-END observation.
            check((step==Step.TEST||step==Step.RETREAT)&&round==cuts&&round<2&&signals==round+1&&holding==(round==0)&&
                    f.windupTicks()==16&&"s".equals(direction)&&abs(leader.x-119.5)<.55&&abs(leader.z+606.9)<.7&&
                    !low&&w.isAlive()&&!w.isInWaterOrBubble()&&!w.busy(),"not the visible southern lunge at "+leader+
                    " witness="+helper+" foe="+guard+" direction="+direction+" stage="+step);
            open=tick;start=leader;reserve=f.effort().points();raised++;
            log("WATCH_LIFT n="+raised+" tick="+open+" foe="+foe+" id="+enemy+
                    " hold="+holding+" dir=s span=16 player="+leader+" witness="+helper+" enemy="+guard);
        }
        if(raised==cuts)return;
        if(tick-open<16){
            check(f.pressing()&&!f.swinging,"early strike or lost target");return;
        }
        double d=p.distanceTo(f),retreat=start.z-leader.z;
        check(tick==open+16&&f.swinging&&f.pose()==Pose.RECOVERY&&f.effort().points()<reserve&&
                d>RoadMelee.REACH+.22&&retreat>1&&abs(start.x-leader.x)<.35&&p.getHealth()==20,
                "did not dodge the committed blade "+d+" retreat="+retreat+" pose="+f.pose());
        cuts++;
        log("WATCH_MISS n="+cuts+" tick="+tick+" gap="+d+" back="+retreat+" health=20 spent="+(reserve-f.effort().points()));
    }
    private void next(Step s){age=0;sent=false;step=s;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,String name,boolean ready){
        if(!writing&&!ready)return false;
        check(FRAMES.get(frames).equals(PREFIX+name),"unexpected watch frame "+name);
        writing=!capture.test(mc,PREFIX+name);
        if(!writing)frames++;
        return !writing;
    }
    private boolean go(Minecraft mc,double x,double z){
        if(gap>6.5)return false;
        boolean there=walk.go(mc,x,z,.28);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private boolean face(Minecraft mc,Wayfarer w){
        return w!=null&&walk.face(mc,w.getX(),w.getY()+1.2,w.getZ());
    }
    private void signal(Minecraft mc,Wayfarer w,Component hud,BiPredicate<Minecraft,String> capture){
        var p=mc.player;
        if(age<10||w==null||mc.screen!=null)return;
        if(!sent&&p.distanceTo(w)>2.91){walk.go(mc,w.getX(),w.getZ(),2.55);return;}
        mc.options.keyShift.setDown(true);
        if(!face(mc,w)||!low||!p.isShiftKeyDown()||stable<5)return;
        if(!sent){
            if(!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w||!p.hasLineOfSight(w))return;
            sent=true;
            check(p.getMainHandItem().isEmpty()&&p.getOffhandItem().isEmpty()&&
                    mc.gameMode.interact(p,w,InteractionHand.MAIN_HAND).consumesAction(),"wait gesture not received");
            return;
        }
        if(signals!=round+1||!key(hud,round==0?"holding":"following"))return;
        if(!photo(mc,capture,round==0?"hold":"follow",true))return;
        mc.options.keyShift.setDown(false);
        next(Step.LINE);
    }

    private void onHud(Component hud){
        if(!key(hud,"warning")||hud==alarm)return;
        var words=(TranslatableContents)hud.getContents();
        check(round==0&&holding&&step==Step.TEST&&warnings==0&&words.getArgs().length==1&&
                words.getArgs()[0] instanceof Component c&&key(c,"s")&&
                hud.getString().equals(CompanionWire.msg("warning",CompanionWire.msg("s")).getString()),
                "wrong or repeated direction "+hud);
        alarm=hud;warnings++;
    }
    private void test(Minecraft mc,Component hud,BiPredicate<Minecraft,String> capture){
        var p=mc.player;
        check(mc.level.getEntity(enemy) instanceof RoadFighter f&&f.getUUID().equals(foe)&&
                f.isAlive()&&p.hasLineOfSight(f)&&p.getLookAngle().z>.98,"sentry no longer ahead");
        var f=(RoadFighter)mc.level.getEntity(enemy);
        if(step==Step.TEST){
            // Input comes from the action bar on trial one, and the real
            // replicated wind-up on trial two. No server clock predicts it.
            boolean react=round==0?key(hud,"warning"):f.pressing();
            if(!react){
                if(p.getZ()< -607.22)mc.options.keyUp.setDown(true);
                return;
            }
            check(warnings==1&&holding==(round==0)&&p.getZ()>-607.5&&p.getZ()<-606.3,"early or missing cue");
            log("WATCH_INPUT n="+(round+1)+" key=S from="+(round==0?"alert":"blade")+" hud="+key(hud,"warning")+
                    " at="+p.position());
            next(Step.RETREAT);back=true;
        }
        if(p.getZ()<=-613.62)back=false;
        mc.options.keyDown.setDown(back);
        int required=round==0?7:10;
        if(frames<required)photo(mc,capture,round==0?"alert":"blade",age>=2&&f.pressing()&&RoadPulse.meter()==100&&
                key(hud,"warning")==(round==0));
        if(!back&&frames==required&&cuts==round+1)next(Step.REST);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.COACH){
            first.drive(mc,(client,label)->{
                String name=label.substring("regional_companion_hold_".length());
                boolean written=photo(client,capture,name,true);
                if(written&&name.equals("invite"))next(Step.INVITE);
                return written;
            });
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        mc.options.keyShift.setDown(false);mc.options.keyDown.setDown(false);
        Wayfarer w=mc.level.getEntity(actor) instanceof Wayfarer v&&guest.equals(v.getUUID())?v:null;
        var hud=step==Step.WALK||step==Step.INVITE?null:overlay(mc);
        onHud(hud);
        if(++age%140==0)log("WATCH_WAIT step="+step+" index="+index+" player="+p.position()+" guest="+
                (w==null?null:w.position())+" foe="+guard+" hold="+holding+" HUD="+hud+" stable="+stable);
        check(age<(step==Step.WALK?1800:440),"watch timeout "+step+" at "+p.position()+" guest="+helper);
        switch(step){
            case INVITE->{
                if(w!=null&&stable>10&&age>25&&mc.screen==null){next(Step.WALK);first=null;}
            }
            case WALK->{
                var at=PATH[index];
                if(go(mc,at[0],at[1])){
                    index++;
                    if(index==12)next(Step.LOOK);
                    else if(index==PATH.length)next(Step.SIGNAL);
                }
            }
            case LOOK->{
                // Catch a breath and turn back to our companion. The sentry
                // must have entered the real world out of view before combat.
                if(face(mc,w)&&photo(mc,capture,"ridge",enemy>=0&&stable>=10&&age>20))next(Step.WALK);
            }
            case SIGNAL->signal(mc,w,hud,capture);
            case LINE->{if(!low&&!p.isShiftKeyDown()&&go(mc,119.5,-608.6))next(Step.FACE);}
            case FACE->{
                if(walk.face(mc,p.getX(),94.35,-597.5)&&age>18&&stable>6&&home&&
                        mc.level.getEntity(enemy) instanceof RoadFighter f&&p.hasLineOfSight(f))next(Step.TEST);
            }
            case TEST,RETREAT->test(mc,hud,capture);
            case REST->{
                check(!key(hud,"warning")||round==0,"warning despite release");
                if(!photo(mc,capture,round==0?"miss":"safe",age>135&&home&&p.getZ()< -613.5&&
                        !key(hud,"warning")&&mc.level.getEntity(enemy) instanceof RoadFighter f&&p.hasLineOfSight(f)))break;
                check(RoadPulse.meter()<0,"sentry strength remained visible after the dodge");
                log("SENTRY_WOOD n="+(round+1)+" shown=100 hidden=true");
                log("WATCH_RESET n="+(round+1)+" same="+foe+" held="+holding+" warnings="+warnings+" feet="+p.position());
                round++;
                if(round==2){next(Step.DONE);return true;}
                next(Step.SIGNAL);
            }
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(step==Step.DONE&&raised==2&&cuts==2&&signals==2&&!holding&&warnings==1&&frames==FRAMES.size()&&
                p.getInventory().isEmpty()&&p.getHealth()==20&&home&&walked>320&&followed>300&&
                p.serverLevel().getEntity(guest) instanceof Wayfarer w&&w.getId()==actor&&
                p.serverLevel().getEntity(foe) instanceof RoadFighter f&&f.getId()==enemy&&
                Companion.get(p.serverLevel()).pact().equals(new CompanionPact(owner,1))&&
                VoyageBook.get(p.serverLevel()).coins(owner)==4,"missing twin lunge or same party");
        log("REGIONAL_COMPANION_WATCH_OK guest="+guest+" foe="+foe+" signals=2 warnings=1 dodges=2 health=20"+
                " silver=4 unarmed=true waited=false walked="+walked+" followed="+followed);
    }
}
