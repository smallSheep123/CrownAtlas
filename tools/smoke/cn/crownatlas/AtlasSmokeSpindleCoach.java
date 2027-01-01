package cn.crownatlas;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SpindleLanding.*;
import static java.lang.Math.*;

/** A new traveller at the river quay takes the public footpath, buys a
 * single coach seat and asks which gate sells the next ticket. No chart
 * purchase, on-board teleport, through fare or synthetic inventory. */
final class AtlasSmokeSpindleCoach implements AtlasSmokeRegional {
    private static final String PREFIX="regional_spindle_coach_";
    private enum Step { EDGE,QUAY,HIKE,FORK,ROAD,COACH,ASK,DESK,GUIDE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeSpindleWalk slope=new AtlasSmokeSpindleWalk(false);
    private final AtlasSmokeMarchRide ride=new AtlasSmokeMarchRide(107,115,2372,1140,6,4,PREFIX,"SPINDLE_COACH_");
    private final CoachMotion.Stop stop=CoachMotion.station(107,115);
    private final UUID traveller;
    private final long start;
    private Vec3 previous;
    private double walked,road;
    private int mounted,age;
    private volatile Step step=Step.EDGE;
    private volatile UUID hull;
    private volatile boolean atStand,boardKey,pointed;

    AtlasSmokeSpindleCoach(ServerPlayer p){
        traveller=p.getUUID();previous=p.position();start=p.serverLevel().getGameTime();
        check(p.blockPosition().equals(FirstStop.SPINDLE.feet())&&p.getPersistentData().getBoolean(FirstStop.SPINDLE.seen())&&
                p.getInventory().isEmpty()&&VoyageBook.get(p.serverLevel()).coins(traveller)==6,
                "not a new Spindle traveller "+previous);
    }
    @Override public List<String> frames(){
        var r=ride.frames();
        return List.of(PREFIX+"quay",PREFIX+"fork",r.get(0),r.get(1),r.get(2),PREFIX+"desk",PREFIX+"guide");
    }
    private static String format(double d){return String.format(Locale.ROOT,"%.2f",d);}
    private static void post(ServerPlayer p,int from,int to){
        var stand=CoachStand.ALL.stream().filter(s->s.from()==from&&s.to()==to).findFirst().orElseThrow();
        var pos=new BlockPos(stand.x(),stand.y(),stand.z());
        var c=p.serverLevel().getChunkSource().getChunkNow(stand.x()>>4,stand.z()>>4);
        check(c!=null&&c.getBlockState(pos.below()).is(Surface.coachGround(stand))&&
                c.getBlockState(pos).isAir()&&c.getBlockState(pos.above()).isAir()&&c.getBlockState(pos.above(2)).isAir(),
                "obstructed coach sign "+pos);
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        var l=p.serverLevel();
        var book=VoyageBook.get(l);
        check(traveller.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                !book.locked()&&book.contract(traveller)==null&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                l.getDayTime()==l.getGameTime(),"unsafe traveller or clock "+p.position());
        if(phase!=Step.EDGE){
            // Do not initialise a service for the traveller. Its physical
            // hull may unload, but must never sail while the coach moves.
            var trip=LakeLaunch.savedSouth(l);
            if(hull==null&&phase==Step.QUAY&&trip!=null&&l.getEntity(trip.ship()) instanceof Windship boat){
                check(boat.river()&&boat.mooring()&&!boat.aboard(p)&&ready(l)&&
                        walked>18&&p.position().distanceToSqr(X+.5,Y,Z+.5)<.7,"wrong packet or jetty");
                hull=trip.ship();
                log("SPINDLE_COACH_QUAY ship="+hull+" walked="+format(walked)+" silver=6");
            }
            if(hull!=null)check(trip!=null&&trip.atSpindle()&&trip.tick()==0&&trip.visitor()==null&&
                    !trip.hasFoot()&&hull.equals(trip.ship()),"coach changed the river service");
        }
        if(!atStand){
            var pos=p.position();
            double d=pos.subtract(previous).horizontalDistance();
            check(!p.isPassenger()&&d<1.1&&abs(pos.y-previous.y)<1.1&&book.coins(traveller)==6,
                    "skipped approach "+previous+" -> "+pos);
            previous=pos;walked+=d;
            if(phase==Step.HIKE)slope.sample(p);
            if(phase!=Step.ROAD)return;
            road+=d;
            var c=Atlas.at(p.getBlockX(),p.getBlockZ());
            // Most of this last stretch is the paved western bridge apron.
            check(c.road()&&c.route()==Routes.KING&&(!c.water()||c.span()&&c.y()>63)&&
                    abs(p.getY()-c.y()-1-(c.step()?.5:0))<.81,"off the highway "+pos);
            if(!p.onGround()||hypot(p.getX()-stop.x(),p.getZ()-stop.z())>.64)return;
            check(road>38&&road<42&&walked>330&&walked<360&&abs(p.getY()-stop.y())<.51,
                    "incomplete road approach "+road+" total="+walked);
            post(p,107,115);
            log("SPINDLE_COACH_WALK signs=9 road="+format(road)+" total="+format(walked)+" feet="+pos);
            atStand=true;
        }
        ride.sample(p);
        if(p.getVehicle() instanceof CoachEntity)mounted++;
    }
    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        check(++age<(step==Step.COACH?8600:step==Step.HIKE?3100:800),"coach transfer timeout "+step+" feet="+p.position());
        switch(step){
            case EDGE->{if(walk.go(mc,X+.5,Z+.5,.29)&&p.onGround())next();}
            case QUAY->{
                boolean view=walk.face(mc,X+8.5,70,Z+.5);
                if(age>18&&view&&hull!=null&&mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(23))
                        .stream().anyMatch(w->hull.equals(w.getUUID())&&w.mooring()&&!w.aboard(p))&&
                        photo.test(mc,PREFIX+"quay"))next();
            }
            case HIKE->{if(slope.drive(mc))next();}
            case FORK->{
                boolean view=walk.face(mc,centre(8276)+3.5,85.5,8275.5);
                if(age>=20&&view&&photo.test(mc,PREFIX+"fork"))next();
            }
            case ROAD->{
                if(atStand)next();
                else walk.go(mc,stop.x(),stop.z(),.32);
            }
            case COACH->{
                if(!boardKey&&p.getVehicle() instanceof CoachEntity car&&car.travelled()>80){
                    KeyMapping.click(SailClient.Keys.BOARD.getKey());
                    boardKey=true;
                    log("SPINDLE_COACH_KEY passenger=true at="+format(car.travelled()));
                }
                if(ride.drive(mc,photo))next();
            }
            case ASK->{
                // The common seat test already looked at the return fare
                // and closed the window. Ask the same driver for directions.
                if(age>15&&AtlasSmokeMarchRide.approach(mc,walk,Waystation.id(115,107))!=null)next();
            }
            case DESK->{
                if(age<10||!(mc.screen instanceof WaystationClient.Desk ui))break;
                var next=ui.board.transfer();
                check(ui.offer.from()==115&&ui.offer.to()==107&&ui.offer.cash()==2&&ui.offer.fare()==4&&
                        !ui.ride().active&&ui.ride().getMessage().getString().contains(Waystation.coachName(107).getString())&&
                        ui.transfer!=null&&next!=null&&next.from()==115&&next.to()==123&&next.dir()==Routes.E&&
                        Waystation.fare(115,123)==3&&!ui.guideRow(107).active&&ui.guideRow(123).active&&
                        ChartClient.guide()==null,"missing independent gate quote");
                if(photo.test(mc,PREFIX+"desk")){
                    AtlasSmokeHunt.press(ui,ui.guideRow(123));next();
                }
            }
            case GUIDE->{
                if(age<20||mc.screen!=null)break;
                var route=ChartClient.guide();
                check(route!=null&&route.from()==115&&route.to()==123&&abs(CoachGuide.distance(route)-374)<=4&&
                        ChartClient.pin()==null&&!p.isPassenger()&&p.onGround(),"wrong onward guide "+route);
                if(photo.test(mc,PREFIX+"guide")){pointed=true;return true;}
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        post(p,115,107);
        ride.verify(p);
        var l=p.serverLevel();
        var trip=LakeLaunch.savedSouth(l);
        var book=VoyageBook.get(l);
        check(pointed&&boardKey&&atStand&&mounted>4740&&l.getGameTime()-start>=mounted&&
                trip!=null&&trip.atSpindle()&&hull.equals(trip.ship())&&trip.tick()==0&&
                book.coins(traveller)==2&&!book.charts(traveller).bought(115)&&!book.charts(traveller).bought(107),
                "incomplete pier-to-gate transfer");
        log("REGIONAL_SPINDLE_COACH_OK ship="+hull+" berth=107 posts=2 guide=115/123 nextFare=3 silver=2 natural=true mounted="+mounted);
    }
}
