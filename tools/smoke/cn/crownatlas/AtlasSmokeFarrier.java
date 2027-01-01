package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Full, original-starter earnings and a real lead on two tickets. The
 * passenger never edits the horse, freight, road, daylight or purse. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeFarrier implements AtlasSmokeRegional {
    private enum Step { EARN,CHECK,MANIFEST,LOAD,PACKED,SIDE,POST,TALK,TICKET,BOARD,RIDE,ARRIVE,
        SAVE,READ,CHECK_LOAD,RETURN_DESK,RETURN_HINT,APPROACH,MOUNT,PITCH,HALT,DOWN,LEAVE,WAIT }
    private final AtlasSmokeSaddle start;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private static final List<String> SHOTS=List.of("wages","grain","choice","road","arrive","rejoin","cargo",
            "wrong","position","south","return","stop").stream().map(name->"regional_lead_"+name).toList();
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final long clock;
    private final CoachMotion.Stop birch=CoachMotion.station(1,0);
    private static volatile AtlasSmokeFarrier active;
    private volatile Step step=Step.EARN;
    private volatile int actor,stops,tickets,notices,charges;
    private volatile boolean loaded,verified,ridden,parked,left;
    private volatile UUID id;
    private volatile Vec3 last;
    private float life;
    private double progress,hooves,first,feet;
    private int strides;
    private UUID carriage;
    private Vec3 saved,alighted;
    private int age,driver=-1,shot;
    private boolean back,wrong;
    private AtlasSmokeFreeMarchSave reload;
    private CameraType camera;

    AtlasSmokeFarrier(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        start=new AtlasSmokeSaddle(p,save,scratch,seed,new AtlasSmokeLandTrade(true));
        owner=p.getUUID();clock=p.serverLevel().getGameTime();
        active=this;
    }
    @Override public List<String> frames(){
        var result=new ArrayList<>(start.frames());result.addAll(SHOTS);return List.copyOf(result);
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System event){
        var run=active;
        if(run==null||!(event.getMessage().getContents() instanceof TranslatableContents text))return;
        switch(text.getKey()){
            case "journey.crownatlas.coach.receipt"->run.charges++;
            case "journey.crownatlas.coach.horseHere"->run.notices|=1;
            case "journey.crownatlas.coach.horseHalt"->run.notices|=2;
        }
    }
    static void receipt(VoyageBook b,UUID owner,UUID id){
        check(!b.locked()&&id.equals(b.mounts.owned(owner))&&b.coins(owner)==4&&
                b.market().pack(id).isEmpty()&&b.market().pack(owner).isEmpty()&&b.land.carryingFeed(id)&&
                b.land.count(id)==1&&b.land.supplied()==1&&b.land.delivered()==1,"changed cargo or coach charge");
    }
    private Horse horse(ServerPlayer p){
        var l=p.serverLevel();
        check(l.getEntity(id) instanceof Horse,"missing vanilla mount "+id);
        var h=(Horse)l.getEntity(id);
        check(h.isAlive()&&!h.isRemoved()&&!h.isInWaterOrBubble()&&!h.isInWall()&&SaddleYard.owned(owner,h)&&
                !h.isPassenger()&&h.isSaddled()&&h.isTamed()&&(h.isVehicle()||h.shouldBeSaved())&&p.distanceToSqr(h)<144,
                "unsafe horse "+h.position());
        return h;
    }
    private void checkCar(ServerPlayer p,Horse h,CoachEntity car,double d){
        if(tickets==stops){
            check(tickets<2&&car.from()==tickets&&car.to()==1-tickets&&car.travelled()<1.01&&loaded&&
                    !car.getUUID().equals(carriage)&&!h.isVehicle(),"wrong coach departure");
            carriage=car.getUUID();
            progress=hooves=0;
            log("LEAD_START from="+tickets+" to="+(1-tickets)+" silver="+(tickets==0?4:1)+
                    " horse="+id+" feet="+h.position());
            tickets++;
        }
        double now=car.travelled(),gap=h.position().subtract(car.position()).horizontalDistance();
        check(car.getUUID().equals(carriage)&&car.getPassengers().size()==1&&car.getFirstPassenger()==p&&
                p.position().subtract(car.position()).horizontalDistance()<.01&&
                now>=progress&&now-progress<.502&&gap>=2.4&&gap<=7.1&&!h.isVehicle()&&d<.9&&h.fallDistance<=.61f,
                "hitch separated "+gap+" at "+now+" stride="+d+" fall="+h.fallDistance+
                        " passenger="+p.position()+" horse="+h.position());
        if(now>8){
            var track=CoachMotion.route(car.from(),car.to());
            double nearest=Double.POSITIVE_INFINITY;
            for(double i=2.5;i<=6.7;i+=.125){
                var m=track.at(car.from(),now-i);
                nearest=min(nearest,hypot(h.getX()-m.x(),h.getZ()-m.z()));
            }
            check(nearest<.2,"horse left the wheel trail "+nearest);
            if(d>.1)strides++;
        }
        progress=now;hooves+=d;
        if(car.waiting()&&p.tickCount%20==0)log("LEAD_PAUSE progress="+now+" feet="+h.position());
    }
    private void stopped(ServerPlayer p,Horse h){
        if(stops==0){
            check(abs(progress-CoachMotion.metres(0,1))<.51&&hypot(p.getX()-birch.x(),p.getZ()-birch.z())<.1&&
                    hooves>602&&hooves<610&&!left,"short north trip "+progress+" hoof metres="+hooves);
            first=hooves;
        }else check(left&&progress>52&&progress<110&&abs(hooves-progress)<2,"missed voluntary stop "+progress);
        alighted=h.position();
        log("LEAD_STOP leg="+(++stops)+" left="+left+" horse="+id+" coach="+progress+" hoof="+hooves+
                " feet="+h.position());
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        if(step==Step.EARN){start.sample(p);return;}
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(p.getUUID().equals(owner)&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.getAbilities().mayfly&&p.isAlive()&&p.getInventory().isEmpty()&&!p.isInWall()&&!p.isInWater()&&
                !b.locked()&&l.getDayTime()==l.getGameTime(),"wrong traveller, clock or save");
        if(id==null){
            start.verify(p);id=b.mounts.owned(owner);
            var h=horse(p);
            last=h.position();actor=h.getId();life=h.getHealth();
            log("LEAD_EARNED silver=7 horse="+id+" feet="+last);
        }
        if(step==Step.READ&&!verified&&l.getEntity(id)==null)return;
        var h=horse(p);actor=h.getId();
        check(h.getHealth()==life&&b.market().pack(id).isEmpty()&&b.market().pack(owner).isEmpty(),"hurt or traded");
        double d=last.subtract(h.position()).horizontalDistance();
        check(d<1.45,"mount jumped "+last+" to "+h.position());
        if(step==Step.READ&&!verified){
            receipt(b,owner,id);
            check(reload.done()&&h.position().distanceToSqr(saved)<.04&&l.getSeed()==seed&&
                    !p.isPassenger()&&!h.isVehicle()&&unique(p),"replaced, moved or duplicated horse");
            verified=true;log("LEAD_REJOIN horse="+id+" feed=1 silver=4 feet="+h.position());
        }
        if(!loaded&&b.land.carryingFeed(id)){
            check(step==Step.PACKED&&b.coins(owner)==7&&LandTradeWire.station(p.position(),h.position())==
                    LandLedger.Stop.NORTH,"cargo appeared away from the station");
            loaded=true;log("LEAD_LOAD horse="+id+" feed=1 silver=7");
        }
        check(b.land.count(id)==(loaded?1:0)&&b.land.carryingFeed(id)==loaded,"cargo changed");
        if(p.getVehicle() instanceof CoachEntity coach)checkCar(p,h,coach,d);
        else if(tickets>stops)stopped(p,h);
        else if(p.getVehicle()==h){
            check(verified&&stops==1&&h.getControllingPassenger()==p,"unearned remount");
            ridden=true;feet+=d;
        }else if(ridden&&stops==1&&step==Step.DOWN&&!parked){
            check(feet>5&&feet<13&&CoachLead.Hitch.at(1,0,h.position())!=null,"return position "+h.position());
            parked=true;
        }
        check(b.coins(owner)==7-3*tickets,"wrong ticket debit "+b.coins(owner));
        last=h.position();
    }
    private boolean unique(ServerPlayer p){
        var group=p.serverLevel().getEntitiesOfClass(Horse.class,p.getBoundingBox().inflate(48),
                h->h.isAlive()&&owner.equals(h.getOwnerUUID()));
        return group.size()==1&&id.equals(group.get(0).getUUID());
    }
    @Override public void verify(ServerPlayer p){
        var h=horse(p);var b=VoyageBook.get(p.serverLevel());
        check(step==Step.WAIT&&shot==SHOTS.size()&&stops==2&&tickets==2&&notices==3&&charges==2&&
                feet>5&&wrong&&ridden&&verified&&parked&&loaded&&left&&strides>1210&&
                b.coins(owner)==1&&b.land.carryingFeed(id)&&b.land.count(id)==1&&p.onGround()&&!p.isPassenger()&&
                h.onGround()&&!h.isVehicle()&&h.position().distanceToSqr(alighted)<.25&&
                p.serverLevel().getEntity(carriage)==null&&unique(p),"incomplete lead, notices="+notices+" charges="+charges);
        active=null;
        log("REGIONAL_COACH_HORSE_OK horse="+id+" paid=6 silver=1 feed=1 arrival=true rejoin=true reverse=true"+
                " left=true duplicate=false fixture=false north="+first+" south="+hooves+" steps="+strides+
                " ticks="+(p.serverLevel().getGameTime()-clock));
    }

    private void next(Step target){age=0;step=target;}
    private boolean take(Minecraft mc,BiPredicate<Minecraft,String> write){
        if(!write.test(mc,SHOTS.get(shot)))return false;
        shot++;return true;
    }
    private Horse horse(Minecraft mc){
        if(mc.level.getEntity(actor) instanceof Horse h&&h.getUUID().equals(id))return h;
        return null;
    }
    private boolean face(Minecraft mc,Horse h){
        return h!=null&&walk.face(mc,h.getX(),h.getY()+1.2,h.getZ());
    }
    private void load(Minecraft mc,Horse h,BiPredicate<Minecraft,String> write){
        var p=mc.player;
        if(mc.screen==null){
            if(h==null)return;
            if(p.distanceToSqr(h)>8){walk.go(mc,h.getX(),h.getZ(),2.35);return;}
            mc.options.keyShift.setDown(true);
            if(face(mc,h)&&age%15==7&&p.isShiftKeyDown())start.talk(mc,actor);
            return;
        }
        if(!(mc.screen instanceof SaddleFreightClient ui)||ui.waiting())return;
        var v=ui.snapshot();
        check(v.owner().equals(owner)&&v.horse().equals(id)&&v.actor()==actor&&v.used()==(verified?1:0)&&
                v.feed()==(verified?1:0),"wrong visible pannier "+v);
        if(!verified){start.press(ui,ui.roadButton());next(Step.LOAD);}
        else if(age>25&&take(mc,write)){ui.onClose();next(Step.RETURN_DESK);}
    }
    private boolean talk(Minecraft mc,int from){
        String key=Waystation.id(from,1-from);
        for(var actor:mc.level.entitiesForRendering())if(actor instanceof Wayfarer w&&w.identity().equals(key)){
            if(w.distanceToSqr(mc.player)>8){walk.go(mc,w.getX(),w.getZ(),2.32);return false;}
            if(!mc.player.onGround()||!walk.face(mc,w.getX(),w.getY()+1.17,w.getZ()))return false;
            driver=w.getId();return start.talk(mc,driver);
        }
        return false;
    }
    private void offer(Minecraft mc,WaystationClient.Desk desk,BiPredicate<Minecraft,String> write,boolean ready){
        var quote=desk.offer;
        var lead=desk.leadButton();
        int from=verified?1:0;
        check(quote.actor()==driver&&quote.from()==from&&quote.to()==1-from&&quote.fare()==2&&
                quote.cash()==(from==0?7:4)&&!quote.busy()&&desk.ride().active&&lead!=null&&lead.visible&&
                lead.active==ready&&lead.getMessage().equals(Waystation.msg("coach.withHorse",3))&&
                quote.horse()==(ready?CoachLead.Offer.READY:CoachLead.Offer.PARK),
                "wrong passenger and lead tickets "+quote+" horse="+last);
        if(!take(mc,write))return;
        if(!ready){
            desk.onClose();wrong=true;
            log("LEAD_PARK regular=true lead=false silver=4");next(Step.APPROACH);
        }else{
            next(Step.BOARD);
            start.press(desk,lead);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> write){
        if(step==Step.EARN){
            if(start.drive(mc,write))next(Step.CHECK);
            return false;
        }
        if(step==Step.SAVE){
            if(reload.rejoin(mc))next(Step.READ);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyShift.setDown(false);
        var h=horse(mc);
        if(++age%250==0)log("LEAD_WAIT step="+step+" at="+p.position()+" horse="+last+" screen="+mc.screen);
        check(age<(step==Step.RIDE?2200:520),"coach horse stuck "+step+" at="+p.position()+" horse="+last);
        var stop=CoachMotion.station(back?1:0,back?0:1);
        switch(step){
            case CHECK->{
                if(id!=null&&age>20&&face(mc,h)&&take(mc,write))next(Step.MANIFEST);
            }
            case MANIFEST,CHECK_LOAD->load(mc,h,write);
            case LOAD->{
                if(mc.screen instanceof LandTradeClient ui&&!ui.waiting()&&age>10){
                    check(ui.snapshot().horse().equals(id)&&ui.snapshot().revision()==4&&ui.cash()==7,"repeat booking");
                    next(Step.PACKED);start.press(ui,ui.action(LandLedger.Action.ACCEPT));
                }
            }
            case PACKED->{
                if(loaded&&mc.screen instanceof LandTradeClient ui&&!ui.waiting()&&age>15&&
                        ui.snapshot().feed()==1&&ui.cash()==7&&take(mc,write)){
                    ui.onClose();next(Step.SIDE);
                }
            }
            case SIDE->{
                if(h==null)break;
                var a=toRadians(stop.yaw());
                double x=h.getX(),z=h.getZ();
                // Walk around the parked animal rather than pushing it up to the coach.
                double side=copySign(1.75,(p.getX()-x)*cos(a)+(p.getZ()-z)*sin(a));
                if(walk.go(mc,x+side*cos(a)-sin(a)*1.5,z+side*sin(a)+cos(a)*1.5,.32))next(Step.POST);
            }
            case POST->{if(walk.go(mc,stop.x(),stop.z(),.32)&&p.onGround())next(Step.TALK);}
            case TALK->{if(talk(mc,back?1:0))next(Step.TICKET);}
            case TICKET->{if(age>13&&mc.screen instanceof WaystationClient.Desk desk)offer(mc,desk,write,true);}
            case BOARD->{
                if(p.getVehicle() instanceof CoachEntity&&tickets==(back?2:1)){
                    camera=mc.options.getCameraType();mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    next(Step.RIDE);
                }
            }
            case RIDE->{
                if(p.getVehicle() instanceof CoachEntity coach){
                    p.setYRot(coach.heading(1)+124);p.setYHeadRot(p.getYRot());p.setXRot(23);
                    if(shot==(back?10:3)&&coach.travelled()>(back?22:215)&&h!=null)take(mc,write);
                    if(back&&shot==11&&coach.travelled()>62){
                        left=true;mc.options.keyShift.setDown(true);
                    }
                }else if(stops==tickets&&p.onGround()){
                    check(shot==(back?11:4),"missed live team");
                    mc.options.setCameraType(camera);
                    next(back?Step.WAIT:Step.ARRIVE);
                }
            }
            case ARRIVE->{
                if(notices==1&&age>22&&face(mc,h)&&take(mc,write)){
                    saved=last;
                    reload=AtlasSmokeFreeMarchSave.afterCoach(mc,save,scratch,seed,id);
                    next(Step.SAVE);
                }
            }
            case READ->{if(verified&&age>20&&face(mc,h)&&take(mc,write))next(Step.CHECK_LOAD);}
            case RETURN_DESK->{
                if(walk.go(mc,birch.x(),birch.z(),.32)&&p.onGround())next(Step.RETURN_HINT);
            }
            case RETURN_HINT->{
                if(mc.screen==null){if(age>10&&age%6==0)talk(mc,1);}
                else if(mc.screen instanceof WaystationClient.Desk desk&&age>25)offer(mc,desk,write,false);
            }
            case APPROACH->{
                if(h!=null&&walk.go(mc,h.getX(),h.getZ(),2.1)&&p.onGround())next(Step.MOUNT);
            }
            case MOUNT->{
                if(p.getVehicle() instanceof Horse&&ridden)next(Step.PITCH);
                else if(!p.isPassenger()&&face(mc,h)&&age%10==0)start.talk(mc,actor);
            }
            case PITCH->{
                var a=toRadians(birch.yaw());
                if(walk.go(mc,birch.x()+4.35*sin(a),birch.z()-4.35*cos(a),.52))next(Step.HALT);
            }
            case HALT->{if(age>22)next(Step.DOWN);}
            case DOWN->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(p.onGround()&&parked&&face(mc,h)&&take(mc,write)){back=true;next(Step.SIDE);}
            }
            case WAIT->{if(age>28&&notices==3&&face(mc,h)&&take(mc,write))return true;}
            default->throw new IllegalStateException("bad lead phase "+step);
        }
        return false;
    }
}
