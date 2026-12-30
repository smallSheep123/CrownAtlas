package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** From the original spawn on foot. All tickets are bought at real desks.
 * No position, wallet, inventory, road, time or chunk-loading fixture. */
final class AtlasSmokeCoach implements AtlasSmokeRegional {
    private record Ticket(int from,int to,int fare,int cash){
        CoachMotion.Stop departure(){return CoachMotion.station(from,to);}
        CoachMotion.Stop arrival(){return CoachMotion.station(to,from);}
    }
    private static final List<Ticket> TRIP=List.of(new Ticket(0,1,2,6),new Ticket(1,2,1,4),new Ticket(2,1,1,3));
    @Override public List<String> frames(){
        return List.of("regional_coach_desk","regional_coach_road","regional_coach_birch",
                "regional_coach_north","regional_coach_city","regional_coach_left");
    }

    // Server evidence. Keep a reference to retired cars for this test only
    // so an orphan cannot hide by travelling out of the observation radius.
    private final List<CoachEntity> retired=new ArrayList<>();
    private CoachEntity coach;
    private Vec3 previous;
    private int rides,ticks,seated,pauses,retireAge;
    private double walked,total,peak;
    private float progress;
    private volatile int finished;
    private volatile boolean shift,guided;
    AtlasSmokeCoach(ServerPlayer p){
        previous=p.position();
        check(VoyageBook.get(p.serverLevel()).coins(p.getUUID())==6,"wrong starting purse");
        for(var ticket:TRIP)check(ticket.departure()!=null&&ticket.arrival()!=null&&
                Waystation.fare(ticket.from,ticket.to)==ticket.fare,"wrong coach quote "+ticket);
    }
    private void mounted(ServerPlayer p,CoachEntity car){
        if(coach==null){
            check(rides==finished&&rides<TRIP.size()&&!retired.contains(car),"unexpected coach");
            var ticket=TRIP.get(rides++);
            var stop=ticket.departure();
            check(car.from()==ticket.from&&car.to()==ticket.to&&car.travelled()<1&&
                    hypot(stop.x()-car.getX(),stop.z()-car.getZ())<1,"wrong departure "+ticket);
            progress=0;
            coach=car;
            log("COACH_DEPART from="+ticket.from+" to="+ticket.to+" feet="+p.position());
        }else{
            double stride=p.position().subtract(previous).horizontalDistance();
            peak=max(peak,stride);
            check(coach==car&&stride<=CoachMotion.STRIDE+.002,"car changed or jumped "+stride);
        }
        var ticket=TRIP.get(rides-1);
        float now=coach.travelled();
        var line=CoachMotion.route(ticket.from,ticket.to);
        var pose=line.at(ticket.from,now);
        check(now>=progress&&now-progress<=CoachMotion.STRIDE+.002&&
                hypot(pose.x()-coach.getX(),pose.z()-coach.getZ())<.002&&
                abs(coach.remaining()-(line.length()-now))<.51,"off the road "+now);
        check(car.getFirstPassenger()==p&&car.getPassengers().size()==1&&
                p.position().subtract(car.position()).horizontalDistance()<.01&&
                abs(p.getY()-car.getY()-.95)<.01&&!p.isInWall()&&!p.isInWater(),"unseated or obstructed "+p.position());
        if(car.waiting()){
            if(++pauses==1||pauses%40==0)log("COACH_WAIT feet="+car.position()+" progress="+now+" ticks="+pauses);
            check(now==progress,"waiting coach advanced");
        }else pauses=0;
        if(++seated%200==0)log("COACH_STEP leg="+rides+" at="+now+" remaining="+coach.remaining()+" feet="+p.position());
        total+=now-progress;
        progress=now;
    }
    private void left(ServerPlayer p){
        var t=TRIP.get(rides-1);
        var target=t.arrival();
        double drift=p.position().subtract(previous).horizontalDistance();
        check(drift<.65&&!p.isInWall()&&!p.isInWater(),"unsafe landing "+drift);
        if(rides<3)check(abs(progress-CoachMotion.metres(t.from,t.to))<.51&&
                hypot(p.getX()-target.x(),p.getZ()-target.z())<.1,"short trip "+t+" progress="+progress+" at="+p.position());
        else check(shift&&progress>=45&&progress<130,"return trip not ended by Shift "+progress);
        log("COACH_ALIGHT leg="+rides+" at="+progress+" shift="+shift+" feet="+p.position()+" drift="+drift);
        retired.add(coach);retireAge=0;
        coach=null;
        finished=rides;
    }
    @Override public void sample(ServerPlayer p){
        check(p.isAlive()&&!p.getAbilities().mayfly&&!p.getAbilities().flying,"invalid traveller");
        ticks++;
        if(p.getVehicle() instanceof CoachEntity car)mounted(p,car);
        else{
            check(!p.isPassenger(),"unexpected mount");
            if(coach!=null)left(p);
            else{
                double stride=p.position().subtract(previous).horizontalDistance();
                check(stride<5,"walking discontinuity "+stride);
                walked+=stride;
            }
            if(++retireAge==5)for(var gone:retired)check(gone.isRemoved(),"abandoned coach");
        }
        var book=VoyageBook.get(p.serverLevel());
        long purse=book.coins(p.getUUID());
        long expected=rides==0?6:TRIP.get(rides-1).cash-TRIP.get(rides-1).fare;
        check(purse==expected&&!book.charts(p.getUUID()).any()&&SurveyMap.pin(p)==null,
                "unexpected chart, pin or fare "+purse+" expected="+expected);
        previous=p.position();
    }
    @Override public void verify(ServerPlayer p){
        check(retired.size()==3&&rides==3&&finished==3&&guided&&shift&&!p.isPassenger()&&p.onGround()&&
                !p.isInWall()&&!p.isInWater()&&walked>410&&total>1210&&seated>=2400&&
                VoyageBook.get(p.serverLevel()).coins(p.getUUID())==2,"incomplete coach journey");
        for(var gone:retired)check(gone.isRemoved()&&p.serverLevel().getEntity(gone.getUUID())==null,"ghost coach");
        log("REGIONAL_COACH_OK rides=3 arrivals=2 shift=1 silver=2 walked="+walked+" driven="+total+
                " maxStride="+peak+" seated="+seated+" ticks="+ticks+" ghost=false");
    }

    // The client steers the adventurer, never the carriage.
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private int leg,step,age,driver;
    private void next(){step++;age=0;}
    private boolean talk(Minecraft mc,Ticket ticket){
        String id=Waystation.id(ticket.from,ticket.to);
        for(var e:mc.level.entitiesForRendering()){
            if(!(e instanceof Wayfarer who)||!who.identity().equals(id))continue;
            if(mc.player.position().subtract(who.position()).horizontalDistance()>2.7){
                walk.go(mc,who.getX(),who.getZ(),2.32);
                return false;
            }
            if(!mc.player.onGround()||!walk.face(mc,who.getX(),who.getY()+1.24,who.getZ())||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=who)return false;
            driver=who.getId();
            check(mc.gameMode.interact(mc.player,who,InteractionHand.MAIN_HAND).consumesAction(),"driver refused");
            return true;
        }
        return false;
    }
    private boolean buy(Minecraft mc,Ticket ticket,BiPredicate<Minecraft,String> capture){
        if(!(mc.screen instanceof WaystationClient.Desk desk)||age<8)return false;
        var offer=desk.offer;
        check(offer.actor()==driver&&offer.from()==ticket.from&&offer.to()==ticket.to&&
                offer.cash()==ticket.cash&&offer.fare()==ticket.fare&&!offer.busy(),"unexpected fare "+offer);
        if(leg==1)check(guided&&ChartClient.guide()==null&&desk.board.here().to()==2&&
                desk.board.here().dir()==Routes.N&&desk.board.transfer().to()==0,"missed north stand");
        var button=desk.ride();
        check(button!=null&&button.visible&&button.active,"no coach ticket");
        int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
        check(button.getX()>=0&&button.getY()>=0&&button.getX()+button.getWidth()<=desk.width&&
                button.getY()+button.getHeight()<=desk.height&&desk.getChildAt(x,y).orElse(null)==button,"obscured ticket");
        if(leg==0&&!capture.test(mc,"regional_coach_desk"))return false;
        check(desk.mouseClicked(x,y,0),"ticket click ignored");
        desk.mouseReleased(x,y,0);
        log("COACH_TICKET from="+ticket.from+" to="+ticket.to+" price="+ticket.fare+" purse="+ticket.cash);
        return true;
    }
    // Both journeys begin in Greenfields. At the interchange actually ask
    // the return coachman, then use the other stop's row without buying.
    static void markChange(Minecraft mc,WaystationClient.Desk desk,int driver,int hub,int gate,int next){
        var offer=desk.offer;
        var local=desk.guideRow(0);
        var row=desk.guideRow(next);
        var route=desk.board.transfer();
        var reverse=Waystation.msg("coach.uiStop",Waystation.msg("roads."+RegionalRoads.direction(gate)));
        var serving=Waystation.msg("roads.stand",Waystation.town(0));
        var advice=hub==1?Waystation.msg("coach.nextNorth"):Waystation.msg("coach.crossWest",Waystation.town(next));
        check(offer.actor()==driver&&offer.from()==hub&&offer.to()==0&&offer.cash()==4&&offer.fare()==2&&
                !offer.owned()&&!offer.busy()&&desk.actor.identity().equals(Waystation.id(hub,0))&&
                desk.ride()!=null&&desk.ride().active&&desk.ride().getMessage().equals(
                Waystation.msg("coach.board",Waystation.town(0),2)),"return ticket mismatch "+offer);
        check(desk.getTitle().getString().contains(reverse.getString())&&desk.board.here().dir()==gate&&
                desk.board.here().to()==0&&CoachGuide.distance(desk.board.here())<7&&
                local!=null&&local.visible&&!local.active&&local.getMessage().getString().contains(serving.getString())&&
                advice.equals(desk.transfer),"wrong return stand or transfer text");
        check(route!=null&&route.from()==hub&&route.to()==next&&route.dir()==(gate+2)%4&&
                row!=null&&row.active&&row.visible&&local.getY()<row.getY()&&ChartClient.guide()==null&&
                ChartClient.pin()==null&&!ChartClient.roads().any(),"wrong transfer row");
        int gap=CoachGuide.distance(route);
        check(abs(gap-(hub==1?240:229))<=2&&row.getMessage().getString().contains(
                Waystation.msg("coach.setRow",Waystation.town(next),Waystation.fare(hub,next),gap).getString()),
                "wrong transfer direction or range "+gap);
        int x=row.getX()+row.getWidth()/2,y=row.getY()+row.getHeight()/2;
        check(desk.getChildAt(x,y).orElse(null)==row&&desk.mouseClicked(x,y,0),"transfer row covered");
        desk.mouseReleased(x,y,0);
        check(mc.screen==null&&ChartClient.guide()==route&&ChartClient.pin()==null&&!ChartClient.roads().any()&&
                !mc.player.isPassenger(),"guide did not close return desk or altered map");
        log("COACH_CHANGE from="+hub+" here=0 next="+next+" gap="+gap+" silver=4 guide=true"+
                " title="+desk.getTitle().getString()+" row="+local.getMessage().getString()+
                " onward="+row.getMessage().getString()+" advice="+desk.transfer.getString());
    }
    private static void view(Minecraft mc,float yaw,float pitch){
        var p=mc.player;
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,9));
        p.setYHeadRot(p.getYRot());
        p.setXRot(Mth.approachDegrees(p.getXRot(),pitch,5));
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        var ticket=TRIP.get(leg);
        var start=ticket.departure();
        walk.stop(mc);
        mc.options.keyShift.setDown(false);
        if(++age>(step==0||step==4||step==5?1900:420))throw new IllegalStateException("coach leg="+leg+" step="+step+
                " feet="+p.position()+" screen="+mc.screen+" vehicle="+p.getVehicle()+" aim="+mc.hitResult);
        switch(step){
            case 0->{
                if(age%300==0)log("COACH_WALK leg="+leg+" feet="+p.position());
                if(walk.go(mc,start.x(),start.z(),.32)&&p.onGround())next();
            }
            case 1->{if(age>=6&&talk(mc,ticket))next();}
            case 2->{if(buy(mc,ticket,photo))next();}
            case 3->{
                if(p.getVehicle() instanceof CoachEntity car&&mc.screen==null&&car.from()>=0){
                    check(car.from()==ticket.from&&car.to()==ticket.to,"wrong client itinerary");
                    mc.options.setCameraType(leg==0?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
                    next();
                }
            }
            case 4->{
                check(p.getVehicle() instanceof CoachEntity,"early dismount");
                var car=(CoachEntity)p.getVehicle();
                view(mc,car.heading(1)+(leg==0?53:0),leg==0?21:7);
                if(leg==2){
                    if(car.travelled()>=54){
                        shift=true;
                        mc.options.keyShift.setDown(true);
                        next();
                    }
                }else if((leg==0?car.travelled()>95:car.remaining()<95)&&
                        photo.test(mc,leg==0?"regional_coach_road":"regional_coach_north"))next();
            }
            case 5->{
                if(p.getVehicle() instanceof CoachEntity car){
                    if(leg==2)mc.options.keyShift.setDown(true);
                    else{
                        if(leg==0&&age>36)mc.options.setCameraType(CameraType.FIRST_PERSON);
                        view(mc,car.heading(1),6);
                    }
                }else if(finished==leg+1&&p.onGround()){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    next();
                }
            }
            case 6->{
                view(mc,leg==2?p.getYRot():ticket.arrival().yaw()+180,4);
                String label=switch(leg){
                    case 0 -> "regional_coach_birch";
                    case 1 -> "regional_coach_city";
                    default -> "regional_coach_left";
                };
                if(age>18&&photo.test(mc,label)){
                    if(leg==2)return true;
                    if(leg==0)next();
                    else{leg++;step=0;age=0;}
                }
            }
            case 7->{if(talk(mc,new Ticket(1,0,2,4)))next();}
            case 8->{
                if(age<8||!(mc.screen instanceof WaystationClient.Desk desk))break;
                markChange(mc,desk,driver,1,Routes.S,2);
                guided=true;leg=1;step=age=0;
            }
        }
        return false;
    }
}
