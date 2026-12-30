package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** A traveller actually walks through the central open leaf, watches the
 * counter and interrupts the messenger in stride. No forced AI or relocation. */
final class AtlasSmokeInn implements AtlasSmokeRegional {
    private static final String HOUSE="household/green/1",KEY="journey.crownatlas.household.green.";
    private static final List<String> SHOTS=List.of("regional_inn_entry","regional_inn_work",
            "regional_inn_talk","regional_inn_resume","regional_inn_desk");
    private final HouseholdPlan plan=new HouseholdPlan(0);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID viewer,courier,seller;
    private final Vec3 counter;
    private Vec3 last,foot,rest;
    private double metres,distance,drift;
    private int lastWalk=-100,steps;
    private volatile int actor=-1,clerk=-1,stopped,served;
    private volatile boolean resumed,desk,released;
    private int phase,age;
    private boolean answer;

    AtlasSmokeInn(ServerPlayer p){
        var level=p.serverLevel();
        viewer=p.getUUID();
        courier=Wayfarer.stableId(level,HOUSE);
        seller=Wayfarer.stableId(level,Waystation.id(0,-1));
        var stop=plan.circuit.get(0);
        counter=new Vec3(stop.feet().x(),plan.floor,stop.feet().z());
        check(plan.id.equals(HOUSE)&&plan.x(0,plan.lot.b())==-10&&plan.lot.doorZ()==19&&
                stop.task()==HouseholdPlan.Task.COUNTER&&p.getInventory().isEmpty(),"wrong inn or traveller");
        last=p.position();
    }
    @Override public List<String> frames(){return SHOTS;}
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();
        check(p.isAlive()&&viewer.equals(p.getUUID())&&!p.isPassenger()&&!p.getAbilities().flying&&
                !p.isInWaterOrBubble()&&!p.isInWall(),"not an ordinary walk");
        double step=p.position().subtract(last).horizontalDistance();
        check(step<2.2,"unexpected player displacement "+step);
        metres+=step;last=p.position();
        if(l.getEntity(seller) instanceof Wayfarer s){
            clerk=s.getId();
            if(s.speakingTo(p))desk=true;
            else if(desk)released=true;
        }
        if(!(l.getEntity(courier) instanceof Wayfarer w)){
            check(actor==-1,"messenger vanished in range");
            return;
        }
        check(w.isAlive()&&w.identity().equals(HOUSE)&&plan.inside(w.getX(),w.getY(),w.getZ())&&
                (actor==-1||actor==w.getId()),"messenger replaced or outside the room "+w.position());
        actor=w.getId();
        var at=w.position();
        if(foot!=null){
            double d=at.distanceTo(foot);
            check(d<.5,"messenger snapped across room");
            distance+=d;
            if(w.activity()==Wayfarer.Activity.WALK&&d>.025){
                lastWalk=p.tickCount;
                steps++;
            }
        }
        foot=at;
        if(w.activity()==Wayfarer.Activity.WORK&&at.distanceToSqr(counter)<.25&&
                p.getX()<-17&&p.hasLineOfSight(w))served++;
        if(w.speakingTo(p)){
            check(w.activity()==Wayfarer.Activity.TALK&&p.getX()<-17&&p.hasLineOfSight(w),"conversation outside inn");
            if(stopped==0)check(p.tickCount-lastWalk<=8,"messenger already at rest");
            if(++stopped==7)rest=at;
            if(rest!=null){
                drift=max(drift,at.distanceTo(rest));
                check(drift<.045,"walked away during conversation "+drift);
            }
        }else if(rest!=null&&w.activity()==Wayfarer.Activity.WALK&&at.distanceToSqr(rest)>1.5*1.5)resumed=true;
    }
    private static Wayfarer find(Minecraft mc,int id){
        return mc.level.getEntity(id) instanceof Wayfarer w?w:null;
    }
    private boolean face(Minecraft mc,Wayfarer w){
        return walk.face(mc,w.getX(),w.getY()+1.28,w.getZ())&&mc.player.hasLineOfSight(w);
    }
    private boolean interact(Minecraft mc,Wayfarer w){
        if(!face(mc,w)||!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return false;
        check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"interaction refused");
        return true;
    }
    private static boolean local(Component text,String key){
        return text.getContents() instanceof TranslatableContents c&&key.equals(c.getKey())&&I18n.exists(key)&&
                !text.getString().isBlank()&&text.getString().equals(I18n.get(key));
    }
    private static void ask(TravellerClient.Conversation ui){
        check(local(ui.spoken(),KEY+"greet"),"wrong greeting "+ui.spoken());
        for(var widget:ui.children())if(widget instanceof TravellerClient.Reply b&&local(b.getMessage(),KEY+"question")){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            check(b.active&&b.visible&&ui.getChildAt(x,y).orElse(null)==b&&ui.mouseClicked(x,y,0),"covered route question");
            ui.mouseReleased(x,y,0);
            return;
        }
        throw new IllegalStateException("missing local route question");
    }
    private void next(){phase++;age=0;}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        var p=mc.player;
        var w=find(mc,actor);
        if(++age>(phase==4?950:530)||age%240==0){
            String state="inn phase="+phase+" feet="+p.position()+" clerk="+clerk+" screen="+mc.screen+
                    " worker="+(w==null?"absent":w.position()+"/"+w.activity())+" served="+served+" aim="+mc.hitResult;
            if(age>(phase==4?950:530))throw new IllegalStateException(state);
            log("INN_WALK "+state);
        }
        switch(phase){
            case 0->{if(walk.go(mc,.5,19.5,.31))next();}
            case 1->{if(walk.go(mc,-5.45,19.5,.29))next();}
            case 2->{
                if(walk.face(mc,-10,83.8,19.5)&&age>12&&photo.test(mc,SHOTS.get(0)))next();
            }
            case 3->{if(walk.go(mc,-19.75,19.5,.32)&&p.onGround())next();}
            case 4->{
                if(w==null)break;
                boolean visible=face(mc,w);
                if(visible&&served>5&&w.activity()==Wayfarer.Activity.WORK&&w.distanceToSqr(counter)<.4&&
                        photo.test(mc,SHOTS.get(1)))next();
            }
            case 5->{
                if(w==null)break;
                face(mc,w);
                if(w.activity()==Wayfarer.Activity.WALK&&w.getX()>counter.x+.55&&w.distanceToSqr(p)<7.7&&
                        interact(mc,w))next();
            }
            case 6->{
                if(mc.screen instanceof TravellerClient.Conversation ui&&w!=null&&ui.talkingTo(w)&&stopped>12){
                    ask(ui);next();
                }
            }
            case 7->{
                if(!(mc.screen instanceof TravellerClient.Conversation ui)||age<12||stopped<42)break;
                var text=ui.spoken();
                String words=text.getString();
                check(w!=null&&ui.talkingTo(w)&&local(text,KEY+"talk")&&
                        words.contains(Waystation.town(1).getString())&&words.contains(Waystation.town(2).getString())&&
                        Waystation.fare(0,1)==2&&Waystation.fare(1,2)==1&&Waystation.fare(0,2)==0,
                        "incorrect directions "+words);
                if(photo.test(mc,SHOTS.get(2))){
                    log("INN_ANSWER actor="+actor+" text="+words);
                    answer=true;ui.onClose();next();
                }
            }
            case 8->{
                if(w!=null&&face(mc,w)&&resumed&&w.activity()==Wayfarer.Activity.WALK&&photo.test(mc,SHOTS.get(3)))next();
            }
            case 9->{if(walk.go(mc,-5.45,19.5,.3))next();}
            case 10->{if(walk.go(mc,.5,19.5,.31))next();}
            case 11->{if(walk.go(mc,.5,45.5,.31))next();}
            case 12->{
                var seller=find(mc,clerk);
                if(seller==null)break;
                if(p.distanceToSqr(seller)>7.7)walk.go(mc,seller.getX(),seller.getZ(),2.1);
                else if(interact(mc,seller))next();
            }
            case 13->{
                if(!(mc.screen instanceof WaystationClient.Desk ui)||age<15||!desk)break;
                check(ui.offer.from()==0&&ui.offer.to()==-1&&ui.offer.actor()==clerk&&ui.offer.cash()==6&&
                        ui.map().active&&ui.ride()==null&&!ui.offer.owned(),"wrong Greenfields desk");
                if(photo.test(mc,SHOTS.get(4))){ui.onClose();next();}
            }
            case 14->{if(mc.screen==null&&released)return true;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        check(phase==14&&metres>108&&served>5&&steps>25&&distance>4&&stopped>=42&&
                drift<.045&&answer&&resumed&&desk&&released&&!b.locked()&&b.coins(viewer)==6&&!b.charts(viewer).bought(0),
                "incomplete inn walk "+metres+" worker="+distance+" steps="+steps+" stopped="+stopped);
        log("REGIONAL_INN_OK counter=true walking=true stopped=true answer=true resumed=true desk=true actor="+actor+
                " distance="+distance+" stoppedTicks="+stopped+" drift="+drift+" walked="+metres);
    }
}
