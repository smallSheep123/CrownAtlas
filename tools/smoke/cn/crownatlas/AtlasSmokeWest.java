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

/** Spend the starting purse on the two westbound services, walking
 * between them. No player relocation, cash injection or clock change. */
final class AtlasSmokeWest implements AtlasSmokeRegional {
    private record Ticket(int from,int to,int cost,int purse){
        CoachMotion.Stop departure(){return CoachMotion.station(from,to);}
        CoachMotion.Stop arrival(){return CoachMotion.station(to,from);}
    }
    private static final List<Ticket> PLAN=List.of(new Ticket(0,5,2,6),new Ticket(5,78,4,4));
    private static final List<String> PHOTOS=List.of("regional_west_desk","regional_west_road","regional_west_stone",
            "regional_west_transfer","regional_west_highland","regional_west_wharf");
    @Override public List<String> frames(){return PHOTOS;}

    private final List<CoachEntity> retired=new ArrayList<>();
    private CoachEntity active;
    private Vec3 previous;
    private int ticks,rides,seated;
    private volatile int arrivals;
    private volatile boolean guided;
    private double progress,driven,walked,peak,summit;
    AtlasSmokeWest(ServerPlayer p){
        previous=p.position();
        check(VoyageBook.get(p.serverLevel()).coins(p.getUUID())==6,"starting purse");
        for(var t:PLAN)check(t.departure()!=null&&t.arrival()!=null&&Waystation.fare(t.from,t.to)==t.cost&&
                CoachMotion.direction(t.from,t.to)==Routes.W&&CoachMotion.direction(t.to,t.from)==Routes.E,"wrong road "+t);
    }
    @Override public void sample(ServerPlayer p){
        check(p.isAlive()&&!p.getAbilities().mayfly&&!p.getAbilities().flying&&!p.isInWater()&&!p.isInWall(),"unsafe feet "+p.position());
        ticks++;
        double stride=p.position().subtract(previous).horizontalDistance();
        if(p.getVehicle() instanceof CoachEntity car){
            if(active==null){
                check(rides==arrivals&&rides<2&&!retired.contains(car),"duplicate west coach");
                var start=PLAN.get(rides).departure();
                check(hypot(start.x()-car.getX(),start.z()-car.getZ())<1,"wrong boarding point");
                active=car;rides++;progress=0;
            }else{
                peak=max(peak,stride);
                check(stride<.502,"passenger jumped "+stride);
            }
            var t=PLAN.get(rides-1);
            var route=CoachMotion.route(t.from,t.to);
            double d=car.travelled();
            var mark=route.at(t.from,d);
            check(car==active&&car.from()==t.from&&car.to()==t.to&&car.getPassengers().size()==1&&
                    car.getFirstPassenger()==p&&p.position().subtract(car.position()).horizontalDistance()<.01&&
                    abs(p.getY()-car.getY()-.95)<.01,"wrong carriage");
            check(d>=progress&&d-progress<.502&&abs(car.remaining()-(route.length()-d))<.51&&
                    hypot(mark.x()-car.getX(),mark.z()-car.getZ())<.002,"off the west road "+d);
            driven+=d-progress;progress=d;summit=max(summit,car.getY());
            if(++seated%300==0||car.waiting()&&seated%40==0)
                log("COACH_WEST_STEP leg="+rides+" at="+d+" waiting="+car.waiting()+" feet="+p.position());
        }else{
            check(!p.isPassenger(),"unexpected mount");
            if(active!=null){
                var t=PLAN.get(rides-1);
                var stop=t.arrival();
                check(stride<.1&&abs(progress-CoachMotion.metres(t.from,t.to))<.51&&
                        hypot(stop.x()-p.getX(),stop.z()-p.getZ())<.1,"early dismount "+t+" at "+progress+" feet="+p.position());
                retired.add(active);active=null;
                log("COACH_WEST_STOP town="+t.to+" landed="+p.position()+" drift="+stride);
                arrivals=rides;
            }else{
                check(stride<5,"walking jump "+stride);
                walked+=stride;
            }
        }
        int balance=rides==0?6:rides==1?4:0;
        var book=VoyageBook.get(p.serverLevel());
        check(book.coins(p.getUUID())==balance&&!book.charts(p.getUUID()).any()&&SurveyMap.pin(p)==null,
                "unexpected chart, pin or fare "+balance);
        previous=p.position();
    }
    @Override public void verify(ServerPlayer p){
        check(rides==2&&arrivals==2&&guided&&retired.size()==2&&walked>415&&driven>2653&&seated>=5300&&summit>160&&
                !p.isPassenger()&&p.onGround()&&VoyageBook.get(p.serverLevel()).coins(p.getUUID())==0,"incomplete west route");
        for(var car:retired)check(car.isRemoved()&&p.serverLevel().getEntity(car.getUUID())==null,"abandoned coach");
        log("REGIONAL_WEST_OK rides=2 arrivals=2 silver=0 walked="+walked+" driven="+driven+
                " maxStride="+peak+" highest="+summit+" seated="+seated+" ticks="+ticks+" ghost=false");
    }

    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private int leg,step,age,actor,waypoint;
    private void next(){step++;age=0;}
    private boolean approach(Minecraft mc,Ticket t){
        // Take the market junction in Greenfields, then the actual bend
        // outside the second town. A chord would cut through the houses.
        if(leg==0&&waypoint==0){
            if(walk.go(mc,.5,.5,.35))waypoint++;
            return false;
        }
        if(leg==1&&waypoint<2){
            if(walk.go(mc,-933.5,waypoint==0?-104.5:-111.725,.35))waypoint++;
            return false;
        }
        var s=t.departure();
        return walk.go(mc,s.x(),s.z(),.32)&&mc.player.onGround();
    }
    private boolean talk(Minecraft mc,Ticket t){
        for(var e:mc.level.entitiesForRendering()){
            if(!(e instanceof Wayfarer w)||!w.identity().equals(Waystation.id(t.from,t.to)))continue;
            if(mc.player.position().subtract(w.position()).horizontalDistance()>2.7){
                walk.go(mc,w.getX(),w.getZ(),2.35);return false;
            }
            if(!mc.player.onGround()||!walk.face(mc,w.getX(),w.getY()+1.24,w.getZ())||
                    !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=w)return false;
            actor=w.getId();
            check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"driver unavailable");
            return true;
        }
        return false;
    }
    private boolean buy(Minecraft mc,Ticket t,BiPredicate<Minecraft,String> photo){
        if(!(mc.screen instanceof WaystationClient.Desk desk)||age<8)return false;
        var o=desk.offer;
        check(o.actor()==actor&&o.from()==t.from&&o.to()==t.to&&o.fare()==t.cost&&o.cash()==t.purse&&!o.busy(),
                "wrong westbound offer "+o);
        if(leg==1)check(guided&&ChartClient.guide()==null&&desk.board.here().to()==78&&
                desk.board.here().dir()==Routes.W&&desk.board.transfer().to()==0,"missed west stand");
        var b=desk.ride();
        check(b!=null&&b.active&&b.visible,"disabled ticket");
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(b.getX()>=0&&b.getY()>=0&&b.getX()+b.getWidth()<=desk.width&&
                b.getY()+b.getHeight()<=desk.height&&desk.getChildAt(x,y).orElse(null)==b,"covered ticket button");
        if(!photo.test(mc,PHOTOS.get(leg*3)))return false;
        check(desk.mouseClicked(x,y,0),"ticket ignored");desk.mouseReleased(x,y,0);
        log("COACH_WEST_TICKET from="+t.from+" to="+t.to+" price="+t.cost+" purse="+t.purse);
        return true;
    }
    private static void face(Minecraft mc,float yaw,float pitch){
        var p=mc.player;
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,10));
        p.setYHeadRot(p.getYRot());
        p.setXRot(Mth.approachDegrees(p.getXRot(),pitch,6));
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        var t=PLAN.get(leg);
        walk.stop(mc);
        if(++age>(step==0?1750:step==4||step==5?4700:420))
            throw new IllegalStateException("west leg="+leg+" step="+step+" waypoint="+waypoint+
                    " pos="+p.position()+" hit="+mc.hitResult+" menu="+mc.screen+" vehicle="+p.getVehicle());
        switch(step){
            case 0->{
                if(age%240==0)log("COACH_WEST_WALK leg="+leg+" waypoint="+waypoint+" feet="+p.position());
                if(approach(mc,t))next();
            }
            case 1->{if(age>5&&talk(mc,t))next();}
            case 2->{if(buy(mc,t,photo))next();}
            case 3->{
                if(p.getVehicle() instanceof CoachEntity c&&c.from()>=0&&mc.screen==null){
                    check(c.from()==t.from&&c.to()==t.to,"wrong client destination");
                    mc.options.setCameraType(leg==0?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
                    next();
                }
            }
            case 4->{
                check(p.getVehicle() instanceof CoachEntity,"early unseat");
                var c=(CoachEntity)p.getVehicle();
                face(mc,c.heading(1)+(leg==0?48:0),leg==0?26:3);
                boolean here=leg==0?c.travelled()>145:c.getY()>157||c.travelled()>1740;
                if(here&&photo.test(mc,PHOTOS.get(leg*3+1)))next();
            }
            case 5->{
                if(p.getVehicle() instanceof CoachEntity c){
                    if(leg==0&&age==40)mc.options.setCameraType(CameraType.FIRST_PERSON);
                    face(mc,c.heading(1),5);
                }else if(arrivals==leg+1&&p.onGround()){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);next();
                }
            }
            case 6->{
                face(mc,t.arrival().yaw()+180,2);
                if(age>20&&photo.test(mc,PHOTOS.get(leg*3+2))){
                    if(leg==1)return true;
                    next();
                }
            }
            case 7->{if(talk(mc,new Ticket(5,0,2,4)))next();}
            case 8->{
                if(age<8||!(mc.screen instanceof WaystationClient.Desk desk))break;
                AtlasSmokeCoach.markChange(mc,desk,actor,5,Routes.E,78);
                guided=true;leg=1;step=age=waypoint=0;
            }
        }
        return false;
    }
}
