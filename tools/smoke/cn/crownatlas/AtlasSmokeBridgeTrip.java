package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** A bystander walks north, waits on the verge, then asks the passing drover
 * for directions. Only the actual bodies and ordinary dialogue are observed. */
final class AtlasSmokeBridgeTrip implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_bridge_pair","regional_bridge_look",
            "regional_bridge_talk","regional_bridge_resume");
    private static final String TRADER="journey.crownatlas.bridge.trader.";
    private enum Stage { NORTH,VERGE,WAIT,PAIR,LOOK,ASK,GREET,ANSWER,RESUME,END }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID viewer;
    private UUID trader,beast;
    private Vec3 feet,first,tail,last,lastMule,stand,park;
    private double walked,drift;
    private int steps,hooves,restarted,noticed;
    private volatile int actor=-1,mule=-1,looking,stopped;
    private volatile double before,after;
    private volatile boolean released;
    private Stage stage=Stage.NORTH;
    private boolean pending,answered;
    private int age,aimed;

    AtlasSmokeBridgeTrip(ServerPlayer p){
        viewer=p.getUUID();
        feet=p.position();
        check(p.serverLevel().getDayTime()==1500&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.getInventory().isEmpty(),"wrong bridge observer");
    }
    @Override public List<String> frames(){return SHOTS;}

    private static double error(Wayfarer w,Player p){
        double yaw=toDegrees(atan2(w.getX()-p.getX(),p.getZ()-w.getZ()));
        return abs(Mth.wrapDegrees((float)yaw-w.getYHeadRot()));
    }
    private static double advance(Vec3 a,Vec3 b){
        double moved=b.subtract(a).horizontalDistance();
        check(moved<.4&&abs(b.y-a.y)<.65,"discontinuous bridge stride "+a+" -> "+b);
        return moved;
    }
    private void find(ServerPlayer p){
        var level=p.serverLevel();
        var people=level.getEntitiesOfClass(Wayfarer.class,p.getBoundingBox().inflate(42,6,54),
                w->BridgeParty.is(w.identity()));
        if(people.isEmpty())return;
        check(people.size()==1,"duplicate bridge traders");
        var w=people.get(0);
        var animals=level.getEntitiesOfClass(PackMule.class,w.getBoundingBox().inflate(5),
                m->m.handler()==w.getId());
        check(animals.size()==1,"no unique beast for "+w.identity());
        var m=animals.get(0);
        trader=w.getUUID();beast=m.getUUID();
        first=last=w.position();tail=lastMule=m.position();
        check(trader.equals(Wayfarer.stableId(level,w.identity()))&&
                p.getLookAngle().dot(first.subtract(p.position()))<0&&
                p.getLookAngle().dot(tail.subtract(p.position()))<0,"pair did not enter behind observer");
        mule=m.getId();actor=w.getId();
        log("BRIDGE_PAIR actor="+actor+" mule="+mule+" identity="+w.identity()+" grain="+m.grain()+
                " behind=true tick="+level.getGameTime()+" player="+feet+" trader="+first+" beast="+tail);
    }
    @Override public void sample(ServerPlayer p){
        var level=p.serverLevel();
        check(viewer.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&!p.getAbilities().mayfly&&
                !p.isInWaterOrBubble()&&p.getInventory().isEmpty(),"unsafe observer "+p.position());
        double stride=feet.subtract(p.position()).horizontalDistance();
        check(stride<1.2,"observer jumped "+stride);
        walked+=stride;feet=p.position();
        if(trader==null){
            if(level.getGameTime()%4==0)find(p);
            if(trader==null)return;
        }
        if(!(level.getEntity(trader) instanceof Wayfarer w)||!(level.getEntity(beast) instanceof PackMule m))
            throw new IllegalStateException("bridge pair disappeared");
        check(actor==w.getId()&&mule==m.getId()&&w.isAlive()&&m.isAlive()&&BridgeParty.is(w.identity())&&
                m.handler()==actor&&m.grain()&&w.hauling()&&w.distanceToSqr(m)<16,"bridge cargo or handler changed");
        var a=w.position();var b=m.position();
        double step=advance(last,a),hoof=advance(lastMule,b);
        last=a;lastMule=b;
        if(w.speakingTo(p)){
            check(!released&&w.activity()==TALK&&p.hasLineOfSight(w),"stale conversation");
            if(stand==null){stand=a;park=b;}
            drift=max(drift,max(stand.distanceTo(a),park.distanceTo(b)));
            check(drift<.05,"pair walked through dialogue "+drift);
            stopped++;
        }else{
            check(!w.busy()&&w.activity()!=TALK,"wrong speaker");
            if(stand==null){
                if(w.activity()==WALK&&step>.005)steps++;
                if(hoof>.005)hooves++;
                before=min(first.z-a.z,tail.z-b.z);
                if(w.isNoticing(p)&&w.distanceToSqr(p)<36&&p.hasLineOfSight(w)&&error(w,p)<24){
                    noticed++;looking++;
                }else looking=0;
            }else{
                released=true;
                if(step>.005&&hoof>.005&&w.activity()==WALK)restarted++;
                after=min(stand.z-a.z,park.z-b.z);
            }
        }
    }

    private static boolean local(Component c,String key){
        return c.getContents() instanceof TranslatableContents t&&key.equals(t.getKey())&&
                I18n.exists(key)&&!c.getString().isBlank()&&I18n.get(key).equals(c.getString());
    }
    private static void click(TravellerClient.Conversation ui,String key){
        for(var child:ui.children())if(child instanceof TravellerClient.Reply b&&local(b.getMessage(),key)){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            check(b.visible&&b.active&&ui.getChildAt(x,y).orElse(null)==b&&ui.mouseClicked(x,y,0),
                    "covered bridge reply "+key);
            ui.mouseReleased(x,y,0);
            return;
        }
        throw new IllegalStateException("missing bridge reply "+key);
    }
    private void next(){stage=Stage.values()[stage.ordinal()+1];age=aimed=0;}
    private boolean shot(Minecraft mc,BiPredicate<Minecraft,String> capture,int i,boolean ready){
        if(!pending){
            aimed=ready?aimed+1:0;
            if(aimed<2)return false;
        }
        pending=!capture.test(mc,SHOTS.get(i));
        if(!pending)next();
        return !pending;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        var p=mc.player;
        var w=mc.level.getEntity(actor) instanceof Wayfarer body?body:null;
        var m=mc.level.getEntity(mule) instanceof PackMule load?load:null;
        if(++age%250==0){
            String state="stage="+stage+" player="+p.position()+" trader="+(w==null?"none":w.position()+"/"+
                    w.activity()+" error="+error(w,p))+" mule="+(m==null?"none":m.position())+
                    " before="+before+" looking="+looking+" stopped="+stopped+" after="+after+" screen="+mc.screen;
            log("BRIDGE_WAIT "+state);
            check(age<(stage==Stage.WAIT?2600:1000),state);
        }
        if(stage==Stage.NORTH){if(walk.go(mc,.5,26.5,.3))next();return false;}
        if(stage==Stage.VERGE){if(walk.go(mc,-1.35,26.5,.3)&&p.onGround())next();return false;}
        if(stage==Stage.WAIT){
            // Keep facing north until they have actually walked up behind us.
            if(walk.face(mc,p.getX(),p.getEyeY(),.5)&&before>1.5&&w!=null&&m!=null)next();
            return false;
        }
        if(w==null||m==null)return false;
        check(w.getUUID().equals(trader)&&m.getUUID().equals(beast)&&m.handler()==actor&&m.grain()&&w.hauling(),
                "client lost the loaded pair");
        switch(stage){
            case PAIR,RESUME->{
                boolean firstView=stage==Stage.PAIR;
                boolean view=walk.face(mc,(w.getX()+m.getX())*.5,w.getY()+1.1,(w.getZ()+m.getZ())*.5);
                shot(mc,capture,firstView?0:3,view&&p.hasLineOfSight(w)&&p.hasLineOfSight(m)&&
                        (firstView?before>3&&w.distanceToSqr(p)<8.5*8.5:released&&after>5&&m.getZ()<p.getZ()-1));
            }
            case LOOK->{
                boolean view=walk.face(mc,w.getX(),w.getY()+1.32,w.getZ());
                boolean seen=view&&looking>=2&&error(w,p)<24&&w.activity()!=TALK&&p.hasLineOfSight(w);
                if(!pending&&seen&&aimed==1)log("BRIDGE_GAZE actor="+actor+" menu=false ticks="+looking+
                        " gap="+p.distanceTo(w)+" headError="+error(w,p));
                shot(mc,capture,1,seen);
            }
            case ASK->{
                if(p.distanceToSqr(w)>2.8*2.8&&w.getZ()<p.getZ()+.75){
                    walk.go(mc,w.getX(),w.getZ()-.4,2.1);break;
                }
                if(walk.face(mc,w.getX(),w.getY()+1.22,w.getZ())&&p.distanceToSqr(w)<2.8*2.8&&
                        mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==w){
                    check(mc.gameMode.interact(p,w,InteractionHand.MAIN_HAND).consumesAction(),"trader refused");
                    next();
                }
            }
            case GREET->{
                if(mc.screen instanceof TravellerClient.Conversation ui&&stopped>=12){
                    check(ui.talkingTo(w)&&local(ui.spoken(),TRADER+"greet"),"wrong bridge greeting "+ui.spoken());
                    click(ui,TRADER+"question");next();
                }
            }
            case ANSWER->{
                if(!(mc.screen instanceof TravellerClient.Conversation ui))break;
                check(ui.talkingTo(w)&&local(ui.spoken(),TRADER+"talk"),"wrong bridge answer "+ui.spoken());
                if(shot(mc,capture,2,stopped>=42&&age>=12)){
                    log("BRIDGE_TALK actor="+actor+" mule="+mule+" stopped="+stopped+" text="+ui.spoken().getString());
                    answered=true;click(ui,"journey.crownatlas.stop");
                }
            }
            case END->{return age>=5&&mc.screen==null;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var level=p.serverLevel();var book=VoyageBook.get(level);
        check(stage==Stage.END&&!pending&&walked>37&&steps>=20&&hooves>=20&&before>5&&noticed>=2&&
                stopped>=42&&drift<.05&&answered&&released&&restarted>=20&&after>5&&
                level.getEntity(trader) instanceof Wayfarer w&&w.getId()==actor&&!w.busy()&&w.hauling()&&
                level.getEntity(beast) instanceof PackMule m&&m.getId()==mule&&m.handler()==actor&&m.grain()&&
                !book.locked()&&book.coins(viewer)==6&&!book.escorts.active(viewer),"incomplete bridge passage");
        log("REGIONAL_BRIDGE_OK moving=true notice=true talk=true stopped=true resumed=true grain=true same=true "+
                "actor="+actor+" mule="+mule+" before="+before+" gazeTicks="+noticed+" stoppedTicks="+stopped+
                " drift="+drift+" after="+after+" walked="+walked);
    }
}
