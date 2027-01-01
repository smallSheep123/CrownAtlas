package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static java.lang.Math.*;

/** The public desk sells one real seat. Check the opposite desk after walking
 * up to it on arrival, without buying the return or changing the purse. */
final class AtlasSmokeMarchRide implements AtlasSmokeRegional {
    private final int from,to,metres,pictureAt,before,fare,after;
    private final String family;
    private final CoachMotion.Line line;
    private final List<String> shots;
    AtlasSmokeMarchRide(boolean wheat){
        this(wheat?115:135,wheat?123:136,wheat?1573:1658,wheat?860:1440,6,3,
                wheat?"regional_wheat_":"regional_copper_","MARCH_");
    }
    AtlasSmokeMarchRide(int from,int to,int metres,int pictureAt,int before,int fare,String prefix,String family){
        this.from=from;this.to=to;this.metres=metres;this.pictureAt=pictureAt;
        this.before=before;this.fare=fare;this.after=before-fare;this.family=family;
        line=CoachMotion.route(from,to);
        check(line!=null&&round(line.length())==metres,"missing surveyed road "+from);
        shots=List.of(prefix+"board",prefix+"ride",prefix+"arrive");
    }
    @Override public List<String> frames(){return shots;}
    private String ticket(int cash){
        return " from="+from+" to="+to+" fare="+fare+" silver="+cash+" metres="+metres;
    }

    private UUID visitor;
    private Vec3 previous;
    private CoachEntity coach;
    private int ticks;
    private double progress,peak;
    private volatile boolean bought,arrived,returnSeen;
    private void sampleSeat(ServerPlayer p,CoachEntity car,double stride){
        if(coach==null){
            var start=CoachMotion.station(from,to);
            check(bought&&stride<6.1&&car.travelled()<1&&hypot(start.x()-car.getX(),start.z()-car.getZ())<1,
                    "skipped departure "+p.position());
            coach=car;
        }else{
            peak=max(peak,stride);
            check(stride<=CoachMotion.STRIDE+.002,"passenger jumped "+stride);
        }
        double d=car.travelled();
        var at=line.at(from,d);
        check(!arrived&&coach==car&&car.from()==from&&car.to()==to&&car.getFirstPassenger()==p&&
                car.getPassengers().size()==1&&p.position().subtract(car.position()).horizontalDistance()<.01&&
                abs(p.getY()-car.getY()-.95)<.01,"bad seat at "+d+" car="+car.position()+" feet="+p.position());
        check(d>=progress&&d-progress<=CoachMotion.STRIDE+.002&&(!car.waiting()||d==progress)&&
                hypot(car.getX()-at.x(),car.getZ()-at.z())<.002&&abs(car.remaining()-(line.length()-d))<.51,
                "left road at "+d+" feet="+p.position());
        if(++ticks%400==0||car.waiting()&&ticks%40==0)
            log(family+"STEP from="+from+" at="+d+" waiting="+car.waiting()+" feet="+p.position());
        progress=d;
    }
    @Override public void sample(ServerPlayer p){
        if(visitor==null){
            var start=CoachMotion.station(from,to);
            check(!p.isPassenger()&&hypot(start.x()-p.getX(),start.z()-p.getZ())<1,"missed departure");
            visitor=p.getUUID();previous=p.position();
        }
        check(visitor.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL,"unsafe journey "+p.position());
        double stride=p.position().subtract(previous).horizontalDistance();
        if(p.getVehicle() instanceof CoachEntity car)sampleSeat(p,car,stride);
        else{
            check(!p.isPassenger()&&stride<1.4,"unexpected mount or jump "+previous+" -> "+p.position());
            if(coach!=null&&!arrived){
                var stop=CoachMotion.station(to,from);
                check(stride<.7&&abs(progress-line.length())<.002&&hypot(p.getX()-stop.x(),p.getZ()-stop.z())<.1,
                        "short trip "+progress+" feet="+p.position());
                log(family+"DISTANCE"+ticket(after)+" ticks="+ticks+" peak="+peak+" feet="+p.position());
                arrived=true;
            }
        }
        var book=VoyageBook.get(p.serverLevel());
        check(!book.locked()&&book.coins(visitor)==(coach==null?before:after),"wrong purse "+book.coins(visitor));
        previous=p.position();
    }
    @Override public void verify(ServerPlayer p){
        check(bought&&arrived&&returnSeen&&ticks*CoachMotion.STRIDE>=line.length()&&peak>.45&&
                coach.isRemoved()&&p.serverLevel().getEntity(coach.getUUID())==null&&!p.isPassenger()&&p.onGround()&&
                VoyageBook.get(p.serverLevel()).coins(visitor)==after,"incomplete coach ride");
        log(family+"RIDE_OK"+ticket(after)+" active=false return="+(after>=fare)+" ghost=false fixture=false ticks="+ticks);
    }

    private enum Step { FIND,DESK,BOARD,ROAD,ARRIVE,LAND,RETURN,QUOTE,CLOSE }
    private Step step=Step.FIND;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private int age,actor;
    // On long journeys Sandford can already be under truce. Let the test
    // supply the actual reverse tariff sampled by the server at this stop.
    private java.util.function.IntSupplier returnFare;
    void sandReturn(java.util.function.IntSupplier quote){
        check(to==134&&Waystation.sandLine(to,from),"not a Sandford return");
        returnFare=quote;
    }
    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    private boolean talk(Minecraft mc,int a,int b){
        var w=approach(mc,walk,Waystation.id(a,b));
        if(w==null)return false;
        actor=w.getId();
        return true;
    }
    static Wayfarer approach(Minecraft mc,AtlasSmokeTrailWalk walk,String id){
        for(var e:mc.level.entitiesForRendering()){
            if(!(e instanceof Wayfarer w)||!w.identity().equals(id))continue;
            if(mc.player.position().subtract(w.position()).horizontalDistance()>2.7){
                walk.go(mc,w.getX(),w.getZ(),2.32);return null;
            }
            if(!mc.player.onGround()||!walk.face(mc,w.getX(),w.getY()+1.24,w.getZ())||
                    !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=w)return null;
            check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"no reply at "+id);
            return w;
        }
        return null;
    }
    private void desk(WaystationClient.Desk ui,int a,int b,int cash){
        var o=ui.offer;
        int expected=a==to&&returnFare!=null?returnFare.getAsInt():fare;
        check(o.actor()==actor&&o.npc().equals(ui.actor.getUUID())&&ui.actor.identity().equals(Waystation.id(a,b))&&
                o.from()==a&&o.to()==b&&o.cash()==cash&&o.fare()==expected&&!o.owned()&&!o.busy()&&
                ui.board.here()!=null&&ui.board.here().dir()==CoachMotion.direction(a,b),"wrong offer "+o);
        var ride=ui.ride();
        check(ride!=null&&ride.active==(cash>=expected)&&ride.visible&&ride.getX()>=0&&ride.getY()>=0&&
                ride.getX()+ride.getWidth()<=ui.width&&ride.getY()+ride.getHeight()<=ui.height&&
                (!ride.active||ui.getChildAt(ride.getX()+ride.getWidth()/2,ride.getY()+ride.getHeight()/2).orElse(null)==ride),
                "covered ticket button");
    }
    private static void view(Minecraft mc,float yaw,float pitch){
        var p=mc.player;
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,10));p.setYHeadRot(p.getYRot());
        p.setXRot(Mth.approachDegrees(p.getXRot(),pitch,6));
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);
        int limit=step==Step.ROAD||step==Step.ARRIVE?(int)ceil(line.length()/CoachMotion.STRIDE)+1200:700;
        check(++age<limit,"coach timeout "+step+" feet="+p.position()+" hit="+mc.hitResult);
        var ui=age>=8&&mc.screen instanceof WaystationClient.Desk d?d:null;
        switch(step){
            case FIND->{if(age>5&&talk(mc,from,to))next();}
            case DESK->{
                if(ui==null)break;
                desk(ui,from,to,before);
                if(!photo.test(mc,shots.get(0)))break;
                bought=true;
                log(family+"TICKET"+ticket(before));
                press(ui,ui.ride());
                next();
            }
            case BOARD->{
                if(p.getVehicle() instanceof CoachEntity c&&c.from()>=0&&mc.screen==null){
                    check(c.from()==from&&c.to()==to,"wrong destination");
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    next();
                }
            }
            case ROAD->{
                check(p.getVehicle() instanceof CoachEntity,"early dismount");
                var c=(CoachEntity)p.getVehicle();
                view(mc,c.heading(1)+38,22);
                if(c.travelled()>=pictureAt&&photo.test(mc,shots.get(1)))next();
            }
            case ARRIVE->{
                if(p.getVehicle() instanceof CoachEntity c){
                    if(age==40)mc.options.setCameraType(CameraType.FIRST_PERSON);
                    view(mc,c.heading(1),5);
                }else if(arrived&&p.onGround()){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    next();
                }
            }
            case LAND->{
                var stop=CoachMotion.station(to,from);
                view(mc,stop.yaw()+180,3);
                if(age>=24&&photo.test(mc,shots.get(2))){
                    check(hypot(p.getX()-stop.x(),p.getZ()-stop.z())<.5,"missed arrival");
                    next();
                }
            }
            case RETURN->{if(talk(mc,to,from))next();}
            case QUOTE->{
                if(ui==null)break;
                desk(ui,to,from,after);
                ui.onClose();returnSeen=true;next();
            }
            case CLOSE->{return age>=12&&mc.screen==null&&!p.isPassenger();}
        }
        return false;
    }
}
