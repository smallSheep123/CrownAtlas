package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.conflict.Conflict.Phase.TRUCE;

/** Alternative to the shed sale. AtlasSmokeFleece owns the same bow, hunt,
 * walk home and first logout. No input determines which side wins. */
final class AtlasSmokeSandWagon {
    private static final String PREFIX="regional_sand_wagon_",TEXT="journey.crownatlas.sand.wagon.";
    private enum Step { START,WALK,RIDE,LAND,TALK,OFFER,PAY,SAVE,RETURN,CLOSED,FINISH }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.START;
    private volatile TranslatableContents destination,limit,paid;
    private volatile boolean sold;
    private int to,winner,price,fare,node,age;
    private Vec3 previous;
    private double distance;
    private double[][] road;
    private AtlasSmokeMarchRide trip;
    private AtlasSmokeFreeMarchSave reload;
    private Wayfarer driver;
    private UUID vendor;
    private boolean initiated;

    Stream<String> frames(){return Stream.of("board","ride","arrive","buyer","paid","closed").map(s->PREFIX+s);}
    int price(){return price;}
    int cash(){return 6-fare+price;}
    boolean saving(){return step==Step.SAVE;}
    private void go(Step state){age=0;step=state;}
    void message(TranslatableContents line){
        if(!line.getKey().startsWith(TEXT))return;
        switch(line.getKey().substring(TEXT.length())){
            case "wheat","copper","draw"->destination=line;
            case "tip"->limit=line;
            case "paid"->paid=line;
            default->throw new IllegalStateException("unexpected wool response "+line.getKey());
        }
    }
    private static int arg(TranslatableContents line,int i){
        var value=line.getArgs()[i];
        return Integer.parseInt(value instanceof Component c?c.getString():value.toString());
    }
    private boolean local(ServerPlayer p,int from,int end){
        var post=CoachMotion.station(from,end);
        return p.onGround()&&!p.isPassenger()&&p.distanceToSqr(post.x(),post.y(),post.z())<36;
    }
    boolean delivered(ServerPlayer p){
        return sold&&local(p,to,134)&&p.getInventory().selected==8&&p.getMainHandItem().isEmpty();
    }
    private void start(ServerPlayer p,VoyageBook b,SandFront f,long now){
        winner=f.owner();
        to=winner==1?135:123;
        fare=to==135?4:3;
        price=fare+(winner==0?3:4);
        String kind=winner==0?"draw":winner==1?"copper":"wheat";
        check(destination!=null&&destination.getKey().equals(TEXT+kind)&&arg(destination,0)==price&&
                arg(destination,1)==(winner==0?7:fare)&&limit!=null&&arg(limit,0)>0&&
                Math.abs(20L*arg(limit,0)-f.remaining(now))<400,"wrong price, road or truce "+destination);
        check(p.distanceToSqr(11737.5,70,8209.5)<1&&b.coins(p.getUUID())==6&&
                b.fleece.quote(b,f,p.getUUID(),now).price()==2&&Waystation.sandQuote(134,to,f,now)==fare,
                "counter already sold");
        var stop=CoachMotion.station(134,to);
        road=to==135?new double[][]{{11721.5,8209.5},{stop.x(),stop.z()}}:
                new double[][]{{11721.5,8209.5},{11721.5,7996.5},{stop.x(),stop.z()}};
        trip=new AtlasSmokeMarchRide(134,to,to==135?2641:2370,to==135?2230:1180,6,fare,PREFIX,"WAGON_");
        log("WAGON_CHOICE batch="+f.batch()+" winner="+winner+" to="+to+" fare="+fare+" price="+price+
                " camp=2 seconds="+arg(limit,0)+" silver=6 wool=1");
        previous=p.position();
        go(Step.WALK);
    }
    void sample(ServerPlayer p,VoyageBook b,SandFront f){
        var l=p.serverLevel();
        long t=l.getGameTime();
        var who=p.getUUID();
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.isAlive()&&!p.getAbilities().mayfly&&
                !p.isInWaterOrBubble()&&!p.isInWall()&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                l.getDayTime()==t&&f.phase()==TRUCE&&f.remaining(t)>0,"unsafe transfer or truce ended");
        var current=step;
        if(current==Step.START)start(p,b,f,t);
        else if(current==Step.RIDE)trip.sample(p);
        else if(current==Step.LAND){
            trip.verify(p);
            go(Step.TALK);
        }else if(current==Step.WALK){
            double stride=p.position().subtract(previous).horizontalDistance();
            check(!p.isPassenger()&&stride<1.4&&Math.abs(previous.y-p.getY())<1.65&&b.coins(who)==6,
                    "jump to departure");
            distance+=stride;
        }else{
            check(local(p,to,134)&&p.position().distanceToSqr(previous)<4,"lost receiving post");
            if(b.coins(who)==cash()&&!sold){
                check(current==Step.PAY&&initiated,"sale before confirmation");
                sold=true;
            }
            check(b.coins(who)==(sold?cash():6-fare),"wrong purse");
        }
        check(f.owner()==winner&&p.getInventory().countItem(Items.BROWN_WOOL)==(sold?0:1)&&b.fleece.filled(f)==sold&&
                (b.fleece.quote(b,f,who,t)==null)==sold&&(b.fleece.station(b,f,who,t,to,134)==null)==sold,
                "wrong wool or duplicated order");
        previous=p.position();
    }
    private void desk(WaystationClient.Desk ui,boolean after){
        var o=ui.offer;
        check(ui.actor==driver&&driver.identity().equals(Waystation.id(to,134))&&o.actor()==driver.getId()&&
                o.npc().equals(vendor)&&o.from()==to&&o.to()==134&&o.cash()==(after?cash():6-fare)&&o.fare()==fare&&
                o.wool()==(after?0:price)&&ui.newsButton().active&&ui.ride().active==(o.cash()>=fare)&&
                ui.parcelButton()==null&&(ui.woolButton()==null)==after,"wrong buyer "+o);
        if(!after)check(ui.woolButton().getX()+ui.woolButton().getWidth()<ui.newsButton().getX()&&
                ui.woolButton().getMessage().getContents() instanceof TranslatableContents text&&
                text.getKey().equals(TEXT+"sell")&&arg(text,0)==price,"bad sale button");
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture,Supplier<AtlasSmokeFreeMarchSave> save){
        if(step==Step.SAVE){
            if(reload==null)reload=save.get();
            if(reload.rejoin(mc))go(Step.RETURN);
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        check(++age<(step==Step.WALK?2600:step==Step.RIDE?7400:750),"wool journey stalled "+step+" at "+p.position());
        switch(step){
            case WALK->{
                var at=road[node];
                if(walk.go(mc,at[0],at[1],.4)&&p.onGround()){
                    if(++node==road.length)go(Step.RIDE);
                }else if(mc.options.keyUp.isDown()&&p.onGround()&&p.horizontalCollision)mc.options.keyJump.setDown(true);
            }
            case RIDE->{if(trip.drive(mc,capture))go(Step.LAND);}
            case TALK,RETURN->{
                if(age<14||mc.screen!=null)break;
                driver=AtlasSmokeMarchRide.approach(mc,walk,Waystation.id(to,134));
                if(driver==null)break;
                if(step==Step.TALK)vendor=driver.getUUID();
                go(step==Step.TALK?Step.OFFER:Step.CLOSED);
            }
            case OFFER,CLOSED->{
                if(age<9||!(mc.screen instanceof WaystationClient.Desk ui))break;
                boolean after=step==Step.CLOSED;
                desk(ui,after);
                if(!capture.test(mc,PREFIX+(after?"closed":"buyer")))break;
                if(after){ui.onClose();go(Step.FINISH);break;}
                initiated=true;go(Step.PAY);
                AtlasSmokeHunt.press(ui,ui.woolButton());
            }
            case PAY->{
                if(!sold||paid==null||mc.screen!=null||age<16||!p.onGround()||p.getInventory().countItem(Items.BROWN_WOOL)>0)break;
                check(arg(paid,0)==price,"wrong confirmation");
                if(!capture.test(mc,PREFIX+"paid"))break;
                log("WAGON_HANDOVER to="+to+" received="+price+" silver="+cash()+" wool=0");
                driver=null;
                go(Step.SAVE);
            }
            case FINISH->{return age>=10&&mc.screen==null;}
            default->{}
        }
        return false;
    }
    void verify(ServerPlayer p,UUID batch){
        check(step==Step.FINISH&&reload.done()&&initiated&&delivered(p)&&node==road.length&&
                (to==123?distance>320&&distance<385:distance>100&&distance<137),"incomplete transfer "+distance);
        log("REGIONAL_SAND_WAGON_OK batch="+batch+" winner="+winner+" to="+to+" silver="+cash()+
                " wool=0 camp=false post=false reloads=2 neutral=true fixture=false walked="+distance);
    }
}
