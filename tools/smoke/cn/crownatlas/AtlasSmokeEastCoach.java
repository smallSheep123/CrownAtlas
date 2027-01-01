package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.PostDirections.Place.*;
import static java.lang.Math.*;

/** Through journey or either paid leg. No cash, inventory or travel fixture. */
final class AtlasSmokeEastCoach implements AtlasSmokeRegional {
    private record Leg(int from,int to){
        CoachMotion.Stop start(){return CoachMotion.station(from,to);}
        CoachMotion.Stop end(){return CoachMotion.station(to,from);}
        CoachMotion.Line road(){return CoachMotion.route(from,to);}
    }
    private static final Leg[] PLAN={new Leg(0,3),new Leg(3,158)};
    private static final List<String> SHOTS=List.of("regional_east_desk","regional_east_road","regional_east_reed",
            "regional_east_change","regional_east_alley","regional_east_ticket","regional_east_coast","regional_east_harbour");
    static List<String> transferFrames(){return SHOTS.subList(0,5);}
    static List<String> gateFrames(){return SHOTS.subList(5,SHOTS.size());}
    private static final Leg WEST=new Leg(3,0);
    static List<String> postFrames(){return List.of("regional_post_ticket","regional_post_ride","regional_post_home");}
    @Override public List<String> frames(){return post?postFrames():transferOnly?transferFrames():first==1?gateFrames():SHOTS;}

    // Sample on the integrated server, including the ticks while a desk is open.
    private final UUID player;
    private final boolean transferOnly,post;
    private final int initial,first;
    private final CoachEntity[] cars=new CoachEntity[2];
    private Vec3 previous;
    private int rides,seated,cash;
    private double progress,driven,walked,peak;
    private volatile int arrivals,quote;
    private volatile boolean guided,alley,cleared,leftSpawn;
    private enum Trip { THROUGH, PROVISIONS, REGULAR, POST }
    private Leg route(int i){return post?WEST:PLAN[i];}
    private String frame(int i){return post?postFrames().get(i):SHOTS.get(leg==0?i:5+i);}
    AtlasSmokeEastCoach(ServerPlayer p){this(p,Trip.THROUGH);}
    /** The provisions journey walks on from the second stand without buying a second ticket. */
    static AtlasSmokeEastCoach withProvisions(ServerPlayer p){return new AtlasSmokeEastCoach(p,Trip.PROVISIONS);}
    static AtlasSmokeEastCoach withRank(ServerPlayer p){return new AtlasSmokeEastCoach(p,Trip.REGULAR);}
    static AtlasSmokeEastCoach westbound(ServerPlayer p){return new AtlasSmokeEastCoach(p,Trip.POST);}
    private AtlasSmokeEastCoach(ServerPlayer p,Trip trip){
        player=p.getUUID();previous=p.position();
        transferOnly=trip==Trip.PROVISIONS;
        post=trip==Trip.POST;
        first=leg=trip==Trip.REGULAR||post?1:0;
        if(first==1){
            var start=route(1).start();
            check(!p.isPassenger()&&p.onGround()&&hypot(p.getX()-start.x(),p.getZ()-start.z())<1,
                    "did not walk back to Reed Bay");
            step=Step.TALK;
        }
        initial=cash=transferOnly?4:6;
        var book=VoyageBook.get(p.serverLevel());
        check(p.getInventory().isEmpty()&&book.coins(player)==initial,"wrong starting purse");
        if(transferOnly)check(book.escorts.live(player)!=null&&book.escorts.live(player).food==3,"missing provisions");
        for(var t:PLAN)check(t.start()!=null&&t.end()!=null&&CoachMotion.direction(t.from,t.to)==Routes.E&&
                CoachMotion.direction(t.to,t.from)==Routes.W,"missing east coach "+t);
    }
    private void ride(ServerPlayer p,CoachEntity car,double stride){
        if(rides==arrivals){
            check(first+rides<PLAN.length&&car!=cars[0]&&stride<6.1&&car.travelled()<1,"unexpected boarding "+p.position());
            var start=route(first+rides).start();
            check(hypot(start.x()-car.getX(),start.z()-car.getZ())<1,"coach skipped departure");
            check(rides==0?quote==1:quote>=2&&quote<=4&&guided&&alley&&cleared,"wrong ticket price or change");
            cash-=quote;
            cars[rides++]=car;progress=0;
        }else{
            peak=max(peak,stride);
            check(stride<=CoachMotion.STRIDE+.002,"passenger jumped "+stride);
        }
        var t=route(first+rides-1);
        double d=car.travelled();
        var at=t.road().at(t.from,d);
        check(cars[rides-1]==car&&car.from()==t.from&&car.to()==t.to&&car.getFirstPassenger()==p&&
                car.getPassengers().size()==1&&p.position().subtract(car.position()).horizontalDistance()<.01&&
                abs(p.getY()-car.getY()-.95)<.01,"unexpected passenger position at "+d+
                " car="+car.position()+" passenger="+p.position()+" delta="+p.position().subtract(car.position())+
                " seats="+car.getPassengers().size()+" driver="+(car.getFirstPassenger()==p)+
                " endpoints="+car.from()+"/"+car.to()+" wait="+car.waiting()+" health="+p.getHealth());
        check(d>=progress&&d-progress<=CoachMotion.STRIDE+.002&&(!car.waiting()||d==progress)&&
                hypot(car.getX()-at.x(),car.getZ()-at.z())<.002&&
                abs(car.remaining()-(t.road().length()-d))<.51,"left road at "+d);
        if(++seated%300==0||car.waiting()&&seated%40==0)
            log("EAST_STEP leg="+rides+" at="+d+" waiting="+car.waiting()+" feet="+p.position());
        driven+=d-progress;progress=d;
    }
    @Override public void sample(ServerPlayer p){
        double stride=p.position().subtract(previous).horizontalDistance();
        check(player.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL,"unsafe east journey "+p.position());
        if(p.getVehicle() instanceof CoachEntity car)ride(p,car,stride);
        else{
            check(!p.isPassenger(),"unexpected mount");
            if(arrivals<rides){
                var t=route(first+arrivals);var stop=t.end();
                check(stride<.7&&abs(progress-t.road().length())<.002&&
                        hypot(p.getX()-stop.x(),p.getZ()-stop.z())<.1,"short trip "+t+" at "+p.position());
                log("EAST_LAND town="+t.to+" silver="+cash+" metres="+progress+" feet="+p.position());
                arrivals++;
            }else{
                check(stride<1.4,"walking discontinuity "+previous+" -> "+p.position());
                walked+=stride;
            }
        }
        var book=VoyageBook.get(p.serverLevel());
        check(!book.locked()&&book.coins(player)==cash&&!book.charts(player).any()&&SurveyMap.pin(p)==null,
                "unexpected chart, flag or purse "+book.coins(player)+" expected="+cash);
        previous=p.position();
    }
    @Override public void verify(ServerPlayer p){
        if(first==1){
            check(rides==1&&arrivals==1&&leftSpawn&&cash==5&&quote==1&&
                    VoyageBook.get(p.serverLevel()).coins(player)==cash&&!p.isPassenger()&&p.onGround()&&
                    abs(driven-route(1).road().length())<.005&&seated*CoachMotion.STRIDE>=driven&&
                    cars[1]==null&&cars[0].isRemoved()&&p.serverLevel().getEntity(cars[0].getUUID())==null,
                    "incomplete gate journey");
            log((post?"POST_SEAT":"FRONT_SEAT")+" rides=1 arrivals=1 silver="+cash+" fare="+quote+" ghost=false driven="+driven+
                    " maxStride="+peak+" seated="+seated);
            return;
        }
        if(transferOnly){
            check(rides==1&&arrivals==1&&guided&&alley&&cleared&&leftSpawn&&cash==3&&quote==1&&
                    VoyageBook.get(p.serverLevel()).coins(player)==cash&&!p.isPassenger()&&p.onGround()&&
                    walked>300&&abs(driven-PLAN[0].road().length())<.005&&seated*CoachMotion.STRIDE>=driven&&
                    cars[1]==null&&cars[0].isRemoved()&&p.serverLevel().getEntity(cars[0].getUUID())==null&&
                    hypot(p.getX()-PLAN[1].start().x(),p.getZ()-PLAN[1].start().z())<1,"short east transfer");
            log("FRONT_TRANSFER rides=1 arrivals=1 silver=3 fare=1 guide=true alley=true walked="+walked+
                    " driven="+driven+" maxStride="+peak+" seated="+seated);
            return;
        }
        check(rides==2&&arrivals==2&&guided&&alley&&cleared&&leftSpawn&&cash==5-quote&&
                VoyageBook.get(p.serverLevel()).coins(player)==cash&&!p.isPassenger()&&p.onGround()&&
                walked>300&&abs(driven-PLAN[0].road().length()-PLAN[1].road().length())<.005&&
                seated*CoachMotion.STRIDE>=driven,"incomplete eastern itinerary");
        for(var car:cars)check(car.isRemoved()&&p.serverLevel().getEntity(car.getUUID())==null,"abandoned coach");
        log("REGIONAL_EAST_COACH_OK rides=2 arrivals=2 silver="+cash+" fares=1,"+quote+
                " guide=true alley=true fixture=false ghost=false reset=false walked="+walked+" driven="+driven+
                " maxStride="+peak+" seated="+seated);
    }

    private enum Step { CROSS,FORK,WOODS,STAND,TALK,DESK,BOARD,ROAD,ARRIVE,LAND,
        RETURN,CHANGE,CENTRE,SELLER,ASK,ALLEY_MENU,STREET }
    private Step step=Step.CROSS;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private int age,leg,actor;
    private double path=EscortTrail.route(true).fork();
    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    private boolean go(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.32);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private boolean talk(Minecraft mc,int from,int to){
        for(var e:mc.level.entitiesForRendering()){
            if(!(e instanceof Wayfarer w)||!w.identity().equals(Waystation.id(from,to)))continue;
            if(mc.player.position().subtract(w.position()).horizontalDistance()>2.7){
                walk.go(mc,w.getX(),w.getZ(),2.32);return false;
            }
            if(!mc.player.onGround()||!walk.face(mc,w.getX(),w.getY()+1.24,w.getZ())||
                    !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=w)return false;
            actor=w.getId();
            check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"no station response");
            return true;
        }
        return false;
    }
    private void desk(WaystationClient.Desk ui,int from,int to){
        var o=ui.offer;
        check(o.actor()==actor&&o.npc().equals(ui.actor.getUUID())&&ui.actor.identity().equals(Waystation.id(from,to))&&
                o.from()==from&&o.to()==to&&o.cash()==(from==0||first==1?initial:initial-1)&&!o.owned()&&!o.busy(),"wrong desk "+o);
    }
    private static void visible(WaystationClient.Desk ui,Button b){
        check(b!=null&&b.active&&b.visible&&b.getX()>=0&&b.getY()>=0&&b.getX()+b.getWidth()<=ui.width&&
                b.getY()+b.getHeight()<=ui.height&&ui.getChildAt(b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2)
                .orElse(null)==b,"covered desk option");
    }
    private void buy(Minecraft mc,WaystationClient.Desk ui,Leg t,BiPredicate<Minecraft,String> photo){
        desk(ui,t.from,t.to);
        var o=ui.offer;
        check(ui.board.here()!=null&&ui.board.here().dir()==(post?Routes.W:Routes.E)&&ChartClient.guide()==null&&
                (post?o.fare()==1&&!o.gateFare():
                leg==0?o.fare()==1:first==1?o.fare()==1&&o.gateFare():o.fare()>=2&&o.fare()<=4&&cleared),
                "wrong east stand or fare "+o);
        visible(ui,ui.ride());
        if(first==1)check(Waystation.fare(t.from,t.to)==(post?1:2)&&
                ui.ride().getMessage().equals(Waystation.msg("coach.board",Waystation.town(t.to),1)),
                "wrong price on the actual ticket button");
        if(!photo.test(mc,frame(0)))return;
        quote=o.fare(); // Bind the actual server quotation before sending the click.
        press(ui,ui.ride());
        log("EAST_TICKET from="+t.from+" to="+t.to+" price="+quote+" purse="+o.cash());
        next();
    }
    private void change(Minecraft mc,WaystationClient.Desk ui,BiPredicate<Minecraft,String> photo){
        desk(ui,3,0);
        var onward=ui.board.transfer();
        check(ui.board.here()!=null&&ui.board.here().dir()==Routes.W&&ui.offer.fare()==1&&
                ui.guideRow(0)!=null&&!ui.guideRow(0).active&&onward!=null&&onward.from()==3&&
                onward.to()==158&&onward.dir()==Routes.E&&ui.transfer!=null,"missing opposite stand");
        var row=ui.guideRow(158);
        visible(ui,row);
        if(!photo.test(mc,SHOTS.get(3)))return;
        press(ui,row);
        check(mc.screen==null&&ChartClient.guide()==onward&&!mc.player.isPassenger(),"transfer did not guide on foot");
        log("EAST_CHANGE from=3 to=158 silver="+ui.offer.cash()+" guide=true gap="+CoachGuide.distance(onward));
        guided=true;next();
    }
    private void observe(Minecraft mc){
        // A client-only snap to the original spawn can be corrected before
        // landing and would be invisible to both end-point checks.
        if(mc.player.getX()>60)leftSpawn=true;
        check(!leftSpawn||hypot(mc.player.getX()-.5,mc.player.getZ()-64.5)>8,"client flashed back to spawn");
        var goal=ChartClient.guide();
        check(ChartClient.asking()==null&&ChartClient.pin()==null&&!ChartClient.roads().any(),"unexpected map change");
        if(!guided||cleared){check(goal==null,"unexpected coach marker");return;}
        var next=PLAN[1].start();
        double d=mc.player.position().distanceTo(new Vec3(next.x(),next.y(),next.z()));
        if(goal==null){
            check(alley&&d<6.85,"guide lost away from stand "+d);
            cleared=true;
        }else check(goal.from()==3&&goal.to()==158&&d>6.1,"wrong coach mark");
    }
    private static void view(Minecraft mc,float yaw,float pitch){
        var p=mc.player;
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,10));p.setYHeadRot(p.getYRot());
        p.setXRot(Mth.approachDegrees(p.getXRot(),pitch,6));
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;var t=route(leg);
        walk.stop(mc);mc.options.keyJump.setDown(false);
        observe(mc);
        if(++age%300==0)log("EAST_WAIT leg="+leg+" step="+step+" feet="+p.position()+" menu="+mc.screen);
        int limit=switch(step){
            case ROAD,ARRIVE->(int)ceil(t.road().length()/CoachMotion.STRIDE)+1000;
            case STAND,CENTRE->1800;
            default->600;
        };
        check(age<limit,"east coach timeout "+leg+" "+step+" feet="+p.position()+" hit="+mc.hitResult);
        var ui=age>=8&&mc.screen instanceof WaystationClient.Desk d?d:null;
        switch(step){
            case CROSS->{if(go(mc,.5,.5))next();}
            case FORK->{if(go(mc,73.5,.5))next();}
            case WOODS->{
                var trail=EscortTrail.route(true);
                path=trail.project(p.getX(),p.getZ(),path);
                var aim=trail.at(min(path+2.4,trail.merge()));
                if(go(mc,aim.x(),aim.z())&&path>=trail.merge()-.5)next();
            }
            case STAND->{if(go(mc,t.start().x(),t.start().z())){
                if(transferOnly&&leg==1)return cleared&&p.getDeltaMovement().horizontalDistance()<.015;
                next();
            }}
            case TALK->{if(age>5&&talk(mc,t.from,t.to))next();}
            case DESK->{if(ui!=null)buy(mc,ui,t,photo);}
            case BOARD->{
                if(p.getVehicle() instanceof CoachEntity c&&c.from()>=0&&mc.screen==null){
                    check(c.from()==t.from&&c.to()==t.to,"wrong client destination");
                    mc.options.setCameraType(leg==0?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
                    next();
                }
            }
            case ROAD->{
                check(p.getVehicle() instanceof CoachEntity,"early dismount");
                var c=(CoachEntity)p.getVehicle();
                view(mc,c.heading(1)+(leg==0?45:0),leg==0?25:4);
                if(c.travelled()>t.road().length()*(post?.5:leg==0?.24:.86)&&photo.test(mc,frame(1)))next();
            }
            case ARRIVE->{
                if(p.getVehicle() instanceof CoachEntity c){
                    if(leg==0&&age==40)mc.options.setCameraType(CameraType.FIRST_PERSON);
                    view(mc,c.heading(1),5);
                }else if(arrivals==leg-first+1&&p.onGround()){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);next();
                }
            }
            case LAND->{
                view(mc,t.end().yaw()+180,3);
                if(age>20&&photo.test(mc,frame(2))){
                    check(hypot(t.end().x()-p.getX(),t.end().z()-p.getZ())<.5,"client returned to wrong town");
                    if(leg==1)return true;
                    next();
                }
            }
            case RETURN->{if(talk(mc,3,0))next();}
            case CHANGE->{if(ui!=null)change(mc,ui,photo);}
            case CENTRE->{if(go(mc,800.5,38.5))next();}
            case SELLER->{if(talk(mc,3,-1))next();}
            case ASK->{
                if(ui==null)break;
                desk(ui,3,-1);
                visible(ui,ui.places());press(ui,ui.places());next();
            }
            case ALLEY_MENU->{
                if(ui==null)break;
                visible(ui,ui.place(ALLEY));visible(ui,ui.place(POST));
                if(photo.test(mc,SHOTS.get(4))){
                    ui.onClose();
                    log("EAST_ALLEY town=3 alley=true post=true selected=false silver="+ui.offer.cash());
                    alley=true;next();
                }
            }
            case STREET->{if(go(mc,800.5,38.5)){leg=1;age=0;step=Step.STAND;}}
        }
        return false;
    }
}
