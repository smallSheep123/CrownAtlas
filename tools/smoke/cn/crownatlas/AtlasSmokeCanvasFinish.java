package cn.crownatlas;

import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.MarchDelivery.Kind.CANVAS;
import static cn.crownatlas.SpindleLanding.*;
import static java.lang.Math.*;

/** Last overland leg of one uninterrupted courier run. The caller hands
 * over the very same passenger on the dry end of the packet gangway. */
final class AtlasSmokeCanvasFinish implements AtlasSmokeRegional {
    private enum Step { QUAY,SLOPE,ROAD,FIND,DESK,SYNC,RIDE }
    private static final String PREFIX="regional_canvas_finish_";
    private static final List<String> FRAMES=List.of("quay","deliver","paid","board","ride","arrive")
            .stream().map(s->PREFIX+s).toList();
    static List<String> labels(){return FRAMES;}
    @Override public List<String> frames(){return labels();}
    private final AtlasSmokeCanvasSpan.Handoff trip;
    private final ServerLevel level;
    private final AtlasSmokeSpindleWalk slope=new AtlasSmokeSpindleWalk(false);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeMarchRide ride=new AtlasSmokeMarchRide(107,115,2372,1140,8,4,PREFIX,"CANVAS_FINISH_");
    private final CoachMotion.Stop stop=CoachMotion.station(107,115);
    private volatile Step step=Step.QUAY;
    private volatile boolean arrived,pressed,paid;
    private Vec3 previous;
    private long last=-1;
    private double metres;
    private int age;
    private Wayfarer actor;

    AtlasSmokeCanvasFinish(ServerPlayer p,AtlasSmokeCanvasSpan.Handoff trip){
        level=p.serverLevel();this.trip=trip;previous=trip.feet();
        var b=VoyageBook.get(level);
        check(level.getServer().isSameThread()&&level.getChunkSource().getGenerator() instanceof MapGenerator g&&
                g.start==FirstStop.MAIN&&p.getUUID().equals(trip.owner())&&trip.gameTime()==level.getGameTime()&&
                previous.distanceToSqr(p.position())<.001&&previous.distanceToSqr(X+.5,Y,Z+.5)<.7&&
                p.onGround()&&!p.isPassenger()&&ready(level)&&!trip.packet().equals(trip.crossing())&&
                level.getEntity(trip.packet()) instanceof Windship ship&&ship.river()&&ship.mooring()&&!ship.aboard(p)&&
                trip.silver()==3&&trip.ticket().kind()==CANVAS&&trip.ticket().pay()==5&&
                trip.ticket().equals(b.parcels.ticket(trip.owner()))&&b.coins(trip.owner())==3&&
                b.elapsed==trip.elapsed()&&RoadLoad.parcels(b,trip.owner())==4000,"not the original landed courier");
        moorings();
        var q=b.parcels.quote(b,trip.owner(),CANVAS.driver,true,level.getDayTime());
        check(q!=null&&q.action()==MarchDelivery.Action.DELIVER&&q.revision()==1&&q.ticket().equals(trip.ticket()),
                "original roll not due");
        log("CANVAS_FINISH_START "+ids()+" silver=3 grams=4000 revision=1 elapsed="+trip.elapsed()+" time="+trip.gameTime());
    }
    private String ids(){return "packet="+trip.packet()+" owner="+trip.owner()+" crossing="+trip.crossing();}
    private void moorings(){
        // Saved data only. No request to load either port once we leave.
        var packet=LakeLaunch.savedSouth(level);var span=LakeLaunch.savedSpan(level);
        check(packet!=null&&packet.ship().equals(trip.packet())&&packet.spindle()&&packet.atSpindle()&&
                packet.tick()==packet.length()&&packet.visitor()==null&&!packet.hasFoot()&&
                span!=null&&span.ship().equals(trip.crossing())&&span.atSpanBay()&&!span.hasFoot(),
                "packet or lake crossing moved after disembarkation");
    }
    private double gap(Vec3 pos){return hypot(pos.x-stop.x(),pos.z-stop.z());}
    @Override public void sample(ServerPlayer p){
        var state=step;
        var owner=trip.owner();var b=VoyageBook.get(level);long now=level.getGameTime();
        check(level==p.serverLevel()&&owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.getInventory().isEmpty()&&!b.locked()&&b.contract(owner)==null&&b.onFoot(owner)==0&&
                b.elapsed==trip.elapsed()&&level.getDayTime()==now+trip.elapsed()&&level.getDayTime()==b.travelTime(now)&&
                level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&(last<0||now>=last&&now-last<=1),
                "lost passenger or advanced the post-voyage clock");
        last=now;
        if(state==Step.RIDE){
            check(paid&&!b.parcels.carrying(owner)&&RoadLoad.parcels(b,owner)==0,"cargo returned during ride");
            ride.sample(p);return;
        }
        var pos=p.position();
        double stride=pos.subtract(previous).horizontalDistance();
        check(!p.isPassenger()&&stride<1.4&&abs(pos.y-previous.y)<1.4,"skipped final walk "+previous+" -> "+pos);
        metres+=stride;previous=pos;
        if(state==Step.SLOPE)slope.sample(p);
        if(!arrived&&state==Step.ROAD&&gap(pos)<.55&&p.onGround()){
            check(metres>310&&metres<340&&abs(pos.y-stop.y())<.51,"wrong final walk "+metres);
            log("CANVAS_FINISH_DESK metres="+metres+" signs=9 silver=3 grams=4000");
            arrived=true;
        }
        var ticket=b.parcels.ticket(owner);
        if(ticket!=null){
            check(!paid&&ticket.equals(trip.ticket())&&RoadLoad.parcels(b,owner)==4000&&b.coins(owner)==3,
                    "changed roll or early payment");
            return;
        }
        check(pressed&&arrived&&state==Step.SYNC&&gap(pos)<4&&b.coins(owner)==8&&RoadLoad.parcels(b,owner)==0,
                "missing parcel or payment outside East Quay");
        if(!paid){
            var q=b.parcels.quote(b,owner,CANVAS.stall,true,level.getDayTime());
            check(q!=null&&q.revision()==2&&q.action()==MarchDelivery.Action.DONE&&
                    b.parcels.quote(b,owner,CANVAS.driver,true,level.getDayTime())==null,"duplicate payment available");
            log("CANVAS_FINISH_PAID actor=coach/107/115 silver=8 grams=0 pay=5 revision=2");
            paid=true;
        }
    }
    private void go(Step next){age=0;step=next;}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(step==Step.RIDE)return ride.drive(mc,photo);
        var p=mc.player;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        check(++age<(step==Step.SLOPE?3200:700),"last approach timeout "+step+" at "+p.position());
        switch(step){
            case QUAY->{
                if(trip.ticket().equals(FreightClient.parcel(p))&&walk.face(mc,ROOT+.5,Y+1,Z+.5)&&age>15&&
                        photo.test(mc,FRAMES.get(0)))go(Step.SLOPE);
            }
            case SLOPE->{if(slope.drive(mc))go(Step.ROAD);}
            case ROAD->{if(arrived)go(Step.FIND);else walk.go(mc,stop.x(),stop.z(),.25);}
            case FIND->{
                if(age>8&&mc.screen==null){
                    actor=AtlasSmokeMarchRide.approach(mc,walk,CANVAS.driver);
                    if(actor!=null)go(Step.DESK);
                }
            }
            case DESK->{
                if(age<8||!(mc.screen instanceof WaystationClient.Desk ui))break;
                var o=ui.offer;var button=ui.parcelButton();
                check(actor==ui.actor&&o.actor()==actor.getId()&&o.npc().equals(actor.getUUID())&&
                        o.from()==107&&o.to()==115&&o.fare()==4&&o.cash()==3&&!ui.ride().active&&
                        o.parcel()!=null&&o.parcel().action()==MarchDelivery.Action.DELIVER&&
                        o.parcel().ticket().equals(trip.ticket())&&button!=null&&button.active&&button.visible&&
                        ui.getChildAt(button.getX()+button.getWidth()/2,button.getY()+button.getHeight()/2).orElse(null)==button,
                        "no valid receipt at East Quay");
                if(photo.test(mc,FRAMES.get(1))){
                    pressed=true;go(Step.SYNC);press(ui,button);
                }
            }
            case SYNC->{
                if(paid&&age>=12&&mc.screen==null&&FreightClient.parcel(p)==null&&photo.test(mc,FRAMES.get(2)))
                    go(Step.RIDE);
            }
            default->throw new IllegalStateException("unexpected last coach state");
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        ride.verify(p);
        moorings();
        var b=VoyageBook.get(level);var who=trip.owner();long now=level.getGameTime();
        var q=b.parcels.quote(b,who,CANVAS.stall,true,level.getDayTime());
        check(pressed&&paid&&step==Step.RIDE&&level==p.serverLevel()&&who.equals(p.getUUID())&&
                q!=null&&q.revision()==2&&b.coins(who)==4&&!b.parcels.carrying(who)&&
                b.elapsed==trip.elapsed()&&now>trip.gameTime()&&level.getDayTime()==b.travelTime(now),
                "parcel returned, double payment or new customer");
        log("REGIONAL_CANVAS_FINISH_OK "+ids()+" grams=0 silver=4 revision=2 elapsed="+trip.elapsed()+
                " time="+now+" fixture=false");
    }
}
