package cn.crownatlas;

import cn.crownatlas.combat.LastSight;
import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.GUARDS;

/** No preset beyond the main spawn. Follow the east road, pass the first
 * picket on the south verge, rise once, then crouch again in plain sight.
 * Observe after RoadWatch.tick. The three read-only fields keep probes out
 * of the production classes and distinguish live focus from old sightings. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRoadQuiet implements AtlasSmokeRegional {
    private static final Field WATCH=field(EscortMarch.class,"watch"),ALARM=field(RoadWatch.class,"alarm"),
            SIGHT=field(RoadFighter.class,"sight");
    private static Field field(Class<?> type,String name){
        try{var f=type.getDeclaredField(name);f.setAccessible(true);return f;}
        catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
    }
    private static final List<String> SHOTS=List.of("regional_quiet_hint","regional_quiet_down",
            "regional_quiet_side","regional_quiet_past","regional_quiet_alert","regional_quiet_chase");
    private static final AABB CAMP=new AABB(56,64,-31,137,107,42);
    private enum Step { LANE,FORK,HINT,EAST,SOUTH,DOWN,SNEAK,SIDE,PASS,PAST,RISE,CHASE,DONE }
    private static volatile AtlasSmokeRoadQuiet active;
    private volatile Step step=Step.LANE;
    private final RoadWatch watch;
    private final UUID owner;
    private final RoadFighter[] men=new RoadFighter[3];
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile int hints,settled,quiet,open,hold,again;
    private volatile boolean raised,chased;
    private Vec3 prev,still,post;
    private long now=-1,lastQuiet=-1,contact=-1;
    private double distance,nearest=100,first,closed;
    private int age,shot,above,firstMask;
    private boolean writing,side;

    AtlasSmokeRoadQuiet(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);
        owner=p.getUUID();prev=p.position();
        check(p.blockPosition().equals(FirstStop.MAIN.feet())&&l.getDifficulty()==Difficulty.NORMAL&&
                RoadCamp.state(l)==3&&l.getGameTime()==l.getDayTime()&&b.escorts.live(owner)==null,
                "quiet approach must begin in a new normal village");
        try{watch=(RoadWatch)WATCH.get(b.march);}
        catch(IllegalAccessException e){throw new IllegalStateException(e);}
        active=this;
        log("QUIET_START green=true normal=true clock=natural cargo=0 silver=6");
    }
    @Override public List<String> frames(){return SHOTS;}
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active;
        if(a!=null&&e.getMessage().getContents() instanceof TranslatableContents t&&
                t.getKey().equals("journey.crownatlas.camp.quiet"))a.hints++;
    }
    private static boolean seen(RoadFighter f,UUID who,long now)throws IllegalAccessException{
        var s=(LastSight)SIGHT.get(f);
        if(s==null||s.mark().isEmpty())return false;
        var mark=s.mark().get();
        check(who.equals(mark.sighting().target().id()),"third party contact at "+f.slot());
        return mark.seenAt()==now;
    }
    private static boolean crouched(ServerPlayer p){
        return p.isShiftKeyDown()&&p.isCrouching()&&p.onGround()&&!p.swinging&&!p.isUsingItem()&&
                !p.isSprinting()&&!p.isInWaterOrBubble()&&!p.isInLava()&&!p.isFallFlying();
    }
    private void watch(ServerPlayer p,Step leg)throws IllegalAccessException{
        var l=p.serverLevel();
        if(p.getX()<64)return;
        int focus=0,visible=0;
        for(int i=0;i<men.length;i++){
            var f=watch.tracked(i);
            check(f!=null&&f.onWatch()&&f.isAlive()&&f.getHealth()==20&&owner.equals(f.owner())&&
                    f.slot()==GUARDS+i&&l.getEntity(f.getUUID())==f&&
                    (men[i]==null||men[i]==f),"missing or replaced east post "+i);
            if(i>0)check(f.run().equals(men[0].run()),"mixed picket");
            men[i]=f;
            if(seen(f,owner,now))focus|=1<<i;
            if(f.hasLineOfSight(p)&&p.hasLineOfSight(f)&&!f.isInvisibleTo(p)&&
                    RoadFooting.loaded(l,f.position(),p.position(),1))visible|=1<<i;
        }
        if(now%10==0)check(l.getEntitiesOfClass(RoadFighter.class,CAMP,f->f.onWatch()&&
                f.isAlive()&&men[0].run().equals(f.run())).size()==3,"duplicate posted bodies");
        boolean alert=ALARM.getLong(watch)>now;
        var f=men[0];
        var at=p.position();
        double gap=f.distanceTo(p);
        boolean lane=RoadWatch.exposed(p.getX(),p.getZ());
        if(leg==Step.DOWN&&crouched(p)&&p.getDeltaMovement().horizontalDistance()<.02)settled++;
        if(!raised){
            if(!lane){
                check(!alert&&focus==0&&quiet==0,"unexpected contact before entry");
                return;
            }
            check(settled>=10&&at.z>19.2&&at.z<20.2&&p.onGround()&&p.getHealth()==20,
                    "bad shoulder "+at+" phase="+leg+" ticks="+settled);
            if(p.isShiftKeyDown()){
                check(crouched(p)&&!alert&&focus==0&&RoadCamp.get(l).arrows()==0,"discovered when low "+at+" gap="+gap);
                for(var body:men)nearest=Math.min(nearest,body.distanceTo(p));
                check(nearest>12,"quiet route entered close range "+nearest);
                quiet++;
                if((visible&1)!=0&&gap>12&&gap<19)open++;
                if(leg==Step.SIDE&&(visible&1)!=0&&gap>12&&gap<16)side=true;
                if(leg==Step.PAST){
                    check((visible&1)!=0&&gap>14&&gap<16&&at.x>f.getX()+4,"blocked final view "+at+" gap="+gap);
                    if(still==null||still.distanceToSqr(at)>.0001){still=at;hold=0;}
                    else hold++;
                }
                lastQuiet=now;
                return;
            }
            check(leg==Step.RISE&&lastQuiet==now-1&&hold>=12&&still.distanceToSqr(at)<.001&&side&&
                    open>=25&&quiet>=125&&gap>14&&gap<16&&(visible&1)!=0&&(focus&1)!=0&&alert,
                    "release failed "+leg+" gap="+gap+" hold="+hold+" open="+open+" focus="+focus+" t="+now);
            contact=now;first=gap;post=f.position();firstMask=focus;
            log("QUIET_RISE tick="+now+" prior="+lastQuiet+" target="+f.getUUID()+" distance="+gap+
                    " focus="+focus+" still=true clear=true delay=0");
            raised=true;
            return;
        }
        if(chased)return;
        check(p.position().distanceToSqr(still)<.001&&alert&&(focus&1)!=0&&(visible&1)!=0,
                "lost pursuit at "+now+" target="+focus+" gap="+gap+" step="+leg);
        if(!crouched(p)){
            check(again==0,"second release");return;
        }
        again++;
        if(gap>12)above++;
        closed=first-gap;
        if(again>=12&&above>0&&closed>.35&&f.position().distanceToSqr(post)>.36){
            log("QUIET_CHASE tick="+now+" target="+f.getUUID()+" recrouched="+again+" outside12="+above+
                    " moved="+f.position().distanceTo(post)+" closer="+closed+" still=true");
            chased=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(RoadCamp.single(l)&&owner.equals(p.getUUID())&&p.isAlive()&&p.getInventory().isEmpty()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isInWall()&&!p.isPassenger()&&
                !p.getAbilities().mayfly&&b.escorts.live(owner)==null&&!b.march.free.travelling(owner)&&
                !b.locked()&&b.coins(owner)==6&&b.elapsed==0&&l.getDayTime()==l.getGameTime()&&
                (now<0||now+1==l.getGameTime()),"changed player, clock or purse at "+p.position()+" tick="+l.getGameTime());
        now=l.getGameTime();
        double d=prev.subtract(p.position()).horizontalDistance();
        check(d<1,"travel discontinuity "+prev+" -> "+p.position());
        prev=p.position();distance+=d;
        try{watch(p,step);}catch(IllegalAccessException e){throw new IllegalStateException(e);}
    }

    private boolean go(Minecraft mc,double x,double z,boolean jumping){
        boolean there=walk.go(mc,x,z,jumping?.26:.12);
        if(jumping&&mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    private boolean post(Minecraft mc){
        if(!walk.face(mc,89.5,85.35,5.5)||men[0]==null)return false;
        var e=mc.level.getEntity(men[0].getId());
        return e instanceof RoadFighter f&&f.getUUID().equals(men[0].getUUID())&&f.isAlive()&&
                f.slot()==GUARDS&&mc.player.hasLineOfSight(f);
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> write,boolean ready){
        if(!writing&&!ready)return false;
        writing=!write.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> write){
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        boolean low=switch(step){
            case DOWN,SNEAK,SIDE,PASS,PAST,CHASE->true;
            case RISE->raised;
            default->false;
        };
        mc.options.keyShift.setDown(low);
        if(++age%135==0)log("QUIET_WALK stage="+step+" feet="+p.position()+" crouch="+p.isCrouching()+
                " hint="+hints+" still="+settled+" lane="+quiet+" detected="+raised+" follow="+again);
        check(age<610,"quiet route timeout "+step+" "+p.position());
        switch(step){
            case LANE->{if(age>12&&go(mc,.5,.5,true))next();}
            case FORK->{if(go(mc,69,2.1,true))next();}
            case HINT->{
                if(photo(mc,write,post(mc)&&age>13&&hints==1)){
                    log("QUIET_VIEW hint=1 posts=3 target="+men[0].getUUID()+" visible=true");
                    next();
                }
            }
            case EAST->{if(go(mc,81.5,2.1,true))next();}
            case SOUTH->{if(go(mc,81.5,19.70,true))next();}
            case DOWN->{
                if(photo(mc,write,walk.face(mc,95.5,85.3,19.7)&&p.isCrouching()&&settled>=12)){
                    log("QUIET_DOWN held="+settled+" feet="+p.position());next();
                }
            }
            case SNEAK->{if(go(mc,89.5,19.70,false))next();}
            case SIDE->{if(photo(mc,write,post(mc)&&side&&age>=12&&p.isCrouching()))next();}
            case PASS->{if(go(mc,94.2,19.70,false))next();}
            case PAST->{
                if(photo(mc,write,post(mc)&&hold>=15&&p.isCrouching()&&p.getX()>93.5)){
                    log("QUIET_PASS ticks="+quiet+" visible="+open+" nearest="+nearest+
                            " hold="+hold+" cross=true alarm=false feet="+p.position());next();
                }
            }
            case RISE->{
                if(photo(mc,write,raised&&post(mc)))next();
            }
            case CHASE->{
                if(photo(mc,write,chased&&p.isCrouching()&&post(mc)))next();
            }
            case DONE->{mc.options.keyShift.setDown(false);return true;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        check(shot==SHOTS.size()&&hints==1&&contact==lastQuiet+1&&quiet>=125&&open>=25&&nearest>12&&
                first>14&&first<16&&chased&&above>0&&again>=12&&closed>.35&&side&&
                distance>168&&distance<196&&RoadCamp.state(p.serverLevel())==3&&
                (firstMask&1)!=0&&p.isAlive()&&p.getInventory().isEmpty(),"missing quiet proof "+distance);
        log("REGIONAL_QUIET_OK green=true unchanged=3 warm=true rise=1 chased=true silver=6 walked="+distance);
    }
}
