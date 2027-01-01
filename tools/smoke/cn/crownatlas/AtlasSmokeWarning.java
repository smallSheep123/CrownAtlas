package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.Act.REPORT_TRACKS;

/** Continue the isolated east-road check with its actual observer and print.
 * No generated enemy, virtual report, ordered company or edit to the cargo.
 * Like regional_grain, change only the calendar after the first batch settles. */
final class AtlasSmokeWarning implements AtlasSmokeRegional {
    private static final List<String> MORE=List.of("regional_warning_offer","regional_warning_filed",
            "regional_warning_time","regional_warning_held","regional_warning_depart");
    private enum Step { EAST,CHECK,VERGE,WEST,TURN,POST,TALK,OFFER,DECLINE,ASK,SEND,FILED,
        CLEAR,SETTLED,RELOAD,DAWN,LOADED,POST2,ASK2,TIME,VERGE2,HELD,DEPART,END }
    private final AtlasSmokeRegional east;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner,farmer;
    private final Path save;
    private final String scratch;
    private final long seed;
    private volatile Step step=Step.EAST;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile boolean bound,freed,accepted,settled,dawn,loaded,parked,rolling,woods;
    private volatile int driver=-1,mule=-1;
    private volatile long remaining;
    private int age,still;
    private boolean takingPhoto;
    private long departure;
    private UUID oldBatch,batch;
    private FieldSigns.Report report;
    private CompoundTag receipt;
    private Vec3 last;
    private double walkBack;
    AtlasSmokeWarning(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeRegional east){
        this.east=east;this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();farmer=Wayfarer.stableId(p.serverLevel(),EscortMarch.FARM);
    }
    @Override public List<String> frames(){return Stream.concat(east.frames().stream(),MORE.stream()).toList();}

    private void sunrise(ServerPlayer p){
        var l=p.serverLevel();var s=l.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&s.isSingleplayerOwner(p.getGameProfile())&&
                s.getPlayerCount()==1&&l==s.overworld()&&l.getSeed()==seed&&RoadCamp.single(l)&&
                scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                save.getFileName().toString().equals(scratch)&&s.getWorldData().getLevelName().equals(scratch)&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                settled&&reload!=null&&reload.done()&&!dawn&&l.getDayTime()<24000,"unsafe warning clock");
        var b=VoyageBook.get(l);
        var booked=BridgeWarning.get(l).waiting(b.bridge.journey,l.getGameTime(),l.getDayTime());
        check(b.march.signs.last(owner)==null&&b.bridge.journey.finished()&&booked!=null&&
                booked.batch().equals(batch)&&booked.departure()==0,"notice or transient print survived incorrectly");
        l.setDayTime(25500);
        log("WARNING_CLOCK localQA=true time=25500 rejoin=true transientCleared=true tick="+l.getGameTime());
        dawn=true;
    }
    private void loading(ServerPlayer p,BridgeRoad road){
        var trip=road.journey.trip();var l=p.serverLevel();long now=l.getGameTime();
        if(oldBatch.equals(trip.plan().batch()))return;
        check(trip.plan().batch().equals(batch)&&trip.stage()==BridgeConsignment.Stage.ROAD&&
                trip.ledger().cart().units()==BridgeJourney.SACKS&&trip.stolen()==0,"different cart or cargo");
        if(!loaded){
            departure=trip.plan().departure();woods=trip.plan().woods();
            check(departure-now==BridgeJourney.LEAD+BridgeWarning.DELAY,"missed or repeated hold");
            log("WARNING_LOAD hold=1200 lead=300 woods="+woods+" batch="+batch+" now="+now+" departure="+departure);
            loaded=true;
        }
        check(trip.plan().departure()==departure&&trip.plan().woods()==woods,"changed departure or route");
        remaining=departure-now;
        var w=road.party.merchant();var m=road.party.mule();
        boolean pair=w!=null&&m!=null&&w.isAlive()&&m.isAlive()&&w.hauling()&&m.grain()&&m.handler()==w.getId();
        if(now<=departure){
            check(trip.progress()==0&&trip.time()==departure,"left before promised time");
            if(pair&&now>departure-BridgeWarning.DELAY&&
                    Math.hypot(w.getX()-.5,w.getZ()-43.02)<.25&&Math.hypot(m.getX()-.5,m.getZ()-45.5)<.25){
                if(still==0){driver=w.getId();mule=m.getId();}
                check(driver==w.getId()&&mule==m.getId(),"swapped crew at depot");
                still++;
                if(still>=80)parked=true;
            }
        }else{
            check(parked&&pair&&w.getId()==driver&&m.getId()==mule,"crew disappeared at departure");
            if(trip.progress()>=8&&w.getZ()<42.5&&m.getZ()<45&&w.activity()==Wayfarer.Activity.WALK)
                rolling=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.EAST){east.sample(p);return;}
        if(p.isRemoved()||step==Step.RELOAD)return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var j=b.bridge.journey;
        var desk=BridgeWarning.get(l);var who=p.getUUID();long now=l.getGameTime();
        if(!bound){
            east.verify(p);
            report=b.march.signs.last(who);
            check(report!=null&&report.observer().equals(who)&&!who.equals(report.body())&&
                    report.made()>j.trip().plan().departure()&&FieldSigns.learned(p.getPersistentData(),who),
                    "no fresh actual observation");
            oldBatch=j.trip().plan().batch();last=p.position();
            log("WARNING_PRINT made="+report.made()+" examined="+report.examined()+" heading="+report.heading()+
                    " old="+oldBatch+" feet="+last);
            bound=true;
        }
        check(owner.equals(who)&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getInventory().isEmpty()&&
                !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&
                FieldSigns.learned(p.getPersistentData(),owner),"private inventory, escort or identity changed");
        double stride=last.subtract(p.position()).horizontalDistance();
        check(stride<1.5,"nonwalking handoff "+last+" -> "+p.position());
        walkBack+=stride;last=p.position();
        if(step==Step.DECLINE&&l.getEntity(farmer) instanceof Wayfarer w&&!w.busy())freed=true;
        if(!accepted){
            check(report.equals(b.march.signs.last(owner))&&j.trip().plan().batch().equals(oldBatch),"lost report before hand-in");
            var stored=desk.save(new CompoundTag());
            if(!stored.isEmpty()){
                // Network work may run before the world's tick or at its tail.
                long filed=stored.getLong("filed");
                check(step==Step.FILED&&freed&&filed-report.made()<=BridgeWarning.FRESH&&
                        stored.getLong("made")==report.made()&&now>=filed&&now-filed<=1&&
                        stored.getLong("morning")==1&&!oldBatch.equals(stored.getUUID("batch")),"automatic or late acceptance");
                batch=stored.getUUID("batch");receipt=stored.copy();
                log("WARNING_FILED declined=true morning=1 oldUnaffected=true age="+(filed-report.made())+" batch="+batch);
                accepted=true;
            }
        }
        if(!accepted)return;
        check(receipt.equals(desk.save(new CompoundTag())),"receipt changed or extension repeated");
        if(!dawn){
            check(oldBatch.equals(j.trip().plan().batch()),"changed a started load");
            if(j.finished()&&RoadCamp.get(l).patrol.done())settled=true;
            if(step==Step.DAWN)sunrise(p);
        }else loading(p,b.bridge);
    }
    private boolean ask(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&farmer.equals(w.getUUID())&&
                walk.face(mc,w.getX(),w.getY()+1.22,w.getZ())&&mc.hitResult instanceof EntityHitResult hit&&
                hit.getEntity()==w&&mc.player.hasLineOfSight(w))
            return mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction();
        return false;
    }
    private void counter(EscortClient.Panel ui,boolean canSend,String line){
        var view=ui.offer;
        var button=ui.button(REPORT_TRACKS,0);
        check(view.place()==EscortLedger.Place.FARM&&farmer.equals(view.npc())&&view.cash()==6&&
                view.tracks()==canSend&&(canSend?button!=null&&button.active&&button.visible:button==null),
                "wrong Martin offer or replay");
        if(line==null)return;
        check(view.message()!=null&&view.message().getContents() instanceof TranslatableContents t&&
                t.getKey().equals("journey.crownatlas.roadJob."+line),"wrong dispatch line "+view.message());
        if(line.equals("signWait")){
            var args=((TranslatableContents)view.message().getContents()).getArgs();
            check(args.length==2,"wrong wait arguments");
            int seconds=Integer.parseInt(args[1] instanceof Component c?c.getString():String.valueOf(args[1]));
            check(seconds>0&&seconds<=75&&Math.abs(20L*seconds-remaining)<100&&
                    args[0] instanceof Component route&&route.getString().equals(EscortWire.msg(woods?"signWoods":"signMain").getString()),
                    "wrong route or time reported");
        }
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,int frame){
        if(!takingPhoto){
            if(!(mc.level.getEntity(driver) instanceof Wayfarer w)||!(mc.level.getEntity(mule) instanceof PackMule m)||
                    !walk.face(mc,(w.getX()+m.getX())*.5,w.getY()+1.2,(w.getZ()+m.getZ())*.5))return false;
            if(!mc.player.hasLineOfSight(w)||!mc.player.hasLineOfSight(m)||!w.hauling()||!m.grain()||
                    m.handler()!=driver||frame==4&&w.activity()!=Wayfarer.Activity.WALK)return false;
            takingPhoto=true;
        }
        if(!capture.test(mc,MORE.get(frame)))return false;
        takingPhoto=false;
        log("WARNING_PAIR frame="+frame+" driver="+driver+" mule="+mule+" remaining="+remaining);
        return true;
    }
    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.EAST){if(east.drive(mc,capture))next();return false;}
        if(step==Step.RELOAD){if(reload.rejoin(mc))next();return false;}
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyShift.setDown(false);
        var ui=mc.screen instanceof EscortClient.Panel c?c:null;
        if(++age%350==0)log("WARNING_WAIT step="+step+" age="+age+" feet="+mc.player.position()+" left="+remaining);
        check(age<(step==Step.SETTLED?6800:2200),"warning timeout "+step+" "+mc.player.position()+" "+mc.screen);
        switch(step){
            case CHECK->{if(bound&&mc.screen==null)next();}
            case VERGE->{if(walk.go(mc,55,1.9,.4))next();}
            case WEST->{if(walk.go(mc,5.5,.5,.44))next();}
            case TURN->{if(walk.go(mc,1,4.8,.45))next();}
            case POST,POST2->{if(walk.go(mc,2.62,46.84,.26)&&mc.player.onGround())next();}
            case TALK,ASK,ASK2->{if(age>8&&ask(mc))next();}
            case OFFER,SEND->{
                if(ui==null||age<10)break;
                counter(ui,true,null);
                if(step==Step.OFFER){
                    if(!capture.test(mc,MORE.get(0)))break;
                    ui.onClose();next();
                }else{
                    var button=ui.button(REPORT_TRACKS,0);
                    next();
                    AtlasSmokeHunt.press(ui,button);
                }
            }
            case DECLINE->{if(freed&&mc.screen==null&&age>=12)next();}
            case FILED->{
                if(ui==null||!accepted||age<10||ui.offer.tracks())break;
                counter(ui,false,"signNext");
                if(capture.test(mc,MORE.get(1))){ui.onClose();next();}
            }
            case CLEAR,VERGE2->{if(walk.go(mc,2.65,36.5,.25)&&mc.player.onGround())next();}
            case SETTLED->{
                if(!walk.face(mc,mc.player.getX(),mc.player.getEyeY(),.5)||!settled)break;
                reload=AtlasSmokeFreeMarchSave.afterWarning(mc,save,scratch,seed,receipt);
                next();
            }
            case DAWN->{if(dawn)next();}
            case LOADED->{if(loaded&&age>=80)next();}
            case TIME->{
                if(ui==null||age<10)break;
                counter(ui,false,"signWait");
                if(capture.test(mc,MORE.get(2))){ui.onClose();next();}
            }
            case HELD->{if(parked&&remaining>0&&photo(mc,capture,3))next();}
            case DEPART->{if(rolling&&photo(mc,capture,4))next();}
            case END->{return age>=10;}
            default->throw new IllegalStateException("unexpected warning step "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(step==Step.END&&accepted&&dawn&&loaded&&rolling&&parked&&reload.done()&&
                still>=800&&walkBack>100&&remaining<0&&VoyageBook.get(p.serverLevel()).coins(owner)==6,"missing departure");
        log("REGIONAL_WARNING_OK choice=true hold=1200 rejoin=true silver=6 inventory=0 samePair=true walked="+walkBack+
                " parked="+still+" batch="+batch);
    }
}
