package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.MarchDelivery.Kind.CANVAS;
import static java.lang.Math.abs;

/** One Greenfields world from the six-silver purse through two paid
 * coaches, the actual sender's counter, three islands and a change of ship.
 * Never create an order, move the player, or advance either clock here. */
final class AtlasSmokeCanvasSpan implements AtlasSmokeRegional {
    private enum Step { COACH,ARRIVAL,TALK,OFFER,RECEIPT,WALK,QUAY,START,SPAN }
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeEastCoach coach;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final List<String> frames;
    private volatile Step step=Step.COACH;
    private volatile AtlasSmokeLakeSpan span;
    private volatile MarchDelivery.Ticket quote;
    private volatile boolean offered,held,offCoach;
    private Vec3 previous;
    private long time=-1;
    private int age;
    private double walked;
    private Wayfarer sender;

    AtlasSmokeCanvasSpan(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();
        check(p.blockPosition().equals(FirstStop.MAIN.feet())&&p.getPersistentData().getBoolean(FirstStop.MAIN.seen())&&
                VoyageBook.get(p.serverLevel()).coins(owner)==6,"expected a new Greenfields traveller");
        coach=new AtlasSmokeEastCoach(p);
        var all=new ArrayList<>(coach.frames());
        all.addAll(List.of("regional_canvas_offer","regional_canvas_roll","regional_canvas_quay"));
        all.addAll(new AtlasSmokeSpanPlan(false).shots());
        frames=List.copyOf(all);
    }
    @Override public List<String> frames(){return frames;}

    @Override public void sample(ServerPlayer p){
        var crossing=span;
        if(crossing!=null){crossing.sample(p);return;}
        var state=step;
        var l=p.serverLevel();var b=VoyageBook.get(l);
        long now=l.getGameTime();
        check(owner.equals(p.getUUID())&&p.getInventory().isEmpty()&&p.isAlive()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&now==l.getDayTime()&&
                (time<0||now>=time&&now<=time+1)&&!b.locked()&&b.elapsed==0&&b.contract(owner)==null,
                "lost original traveller or land clock at "+state);
        time=now;
        if(!offCoach){
            check(!b.parcels.carrying(owner)&&RoadLoad.parcels(b,owner)==0,"cargo before White Sail");
            coach.sample(p);
            if(state==Step.ARRIVAL){
                coach.verify(p);
                previous=p.position();
                check(previous.distanceToSqr(2046.5,71,38.5)<.1&&b.coins(owner)==3,"missed west stand");
                offCoach=true;
            }
            return;
        }
        var pos=p.position();
        double stride=pos.subtract(previous).horizontalDistance();
        check(!p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&p.getHealth()==p.getMaxHealth()&&
                stride<1.4&&abs(pos.y-previous.y)<1.5&&abs(pos.z-38.5)<3.5&&
                b.coins(owner)==3&&b.onFoot(owner)==0&&SurveyMap.pin(p)==null,
                "unsafe west stand walk "+previous+" -> "+pos+" hp="+p.getHealth());
        previous=pos;walked+=stride;
        var ticket=b.parcels.ticket(owner);
        if(ticket==null){
            check(!held&&RoadLoad.parcels(b,owner)==0&&pos.distanceToSqr(2046.5,71,38.5)<12,
                    "unclaimed or lost roll at "+pos);
            return;
        }
        check(ticket.equals(quote)&&offered&&RoadLoad.parcels(b,owner)==4000,"replaced or misweighed canvas");
        if(!held){
            check(state==Step.RECEIPT&&pos.distanceToSqr(2046.5,71,38.5)<12,"remote pickup");
            log("CANVAS_TAKE world="+scratch+" owner="+owner+" silver=3 grams=4000 pay="+ticket.pay()+" feet="+pos);
            held=true;
        }
        if(state==Step.START){
            check(walked>=292&&walked<300&&pos.distanceToSqr(2339.5,66,38.5)<.5&&p.onGround(),
                    "missed the T-head "+walked+" "+pos);
            log("CANVAS_WALK silver=3 grams=4000 metres="+walked+" feet="+pos);
            span=AtlasSmokeLakeSpan.withCanvas(p,save,scratch,seed,ticket);
        }
    }

    private void go(Step next){age=0;step=next;}
    private void offer(WaystationClient.Desk desk,BiPredicate<Minecraft,String> capture,Minecraft mc){
        var o=desk.offer;var line=o.parcel();var button=desk.parcelButton();
        check(desk.actor==sender&&o.actor()==sender.getId()&&sender.getUUID().equals(o.npc())&&
                CANVAS.stall.equals(sender.identity())&&o.from()==158&&o.to()==3&&o.cash()==3&&
                o.fare()==2&&!o.busy()&&desk.ride()!=null&&desk.ride().active&&
                line!=null&&line.action()==MarchDelivery.Action.TAKE&&line.ticket().kind()==CANVAS&&
                line.ticket().pay()==5&&button!=null&&button.active&&button.visible&&
                button.getMessage().getContents() instanceof TranslatableContents t&&
                t.getKey().equals("journey.crownatlas.march.take")&&
                desk.getChildAt(button.getX()+button.getWidth()/2,button.getY()+button.getHeight()/2)
                        .orElse(null)==button,"missing canvas offer or overlapping return ticket");
        if(!capture.test(mc,"regional_canvas_offer"))return;
        quote=line.ticket();offered=true;
        log("CANVAS_OFFER actor="+sender.identity()+" owner="+owner+" destination="+quote.kind().destination+
                " silver="+o.cash()+" pay="+quote.pay());
        go(Step.RECEIPT);
        AtlasSmokeHunt.press(desk,button);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.COACH){
            if(coach.drive(mc,capture))go(Step.ARRIVAL);
            return false;
        }
        if(step==Step.SPAN){
            if(!span.drive(mc,capture))return false;
            check(quote.equals(FreightClient.parcel(mc.player)),"client lost the canvas after the crossing");
            return true;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        check(!mc.options.hideGui&&++age<(step==Step.WALK?2200:360),
                "canvas timeout "+step+" at "+p.position()+" screen="+mc.screen+" hit="+mc.hitResult);
        switch(step){
            case ARRIVAL->{if(offCoach)go(Step.TALK);}
            case TALK->{
                sender=AtlasSmokeMarchRide.approach(mc,walk,CANVAS.stall);
                if(sender!=null)go(Step.OFFER);
            }
            case OFFER->{
                if(mc.screen instanceof WaystationClient.Desk desk&&age>=8)offer(desk,capture,mc);
            }
            case RECEIPT->{
                if(mc.screen==null&&held&&quote.equals(FreightClient.parcel(p))&&age>=12&&
                        capture.test(mc,"regional_canvas_roll"))go(Step.WALK);
            }
            case WALK->{
                check(quote.equals(FreightClient.parcel(p)),"lost the roll on the street");
                boolean there=walk.go(mc,2339.5,38.5,.26);
                if(mc.options.keyUp.isDown()&&p.onGround()&&p.horizontalCollision)mc.options.keyJump.setDown(true);
                if(there&&p.onGround())go(Step.QUAY);
            }
            case QUAY->{
                if(walk.face(mc,2340,68,11)&&age>=18&&capture.test(mc,"regional_canvas_quay"))go(Step.START);
            }
            case START->{if(span!=null)go(Step.SPAN);}
            default->throw new IllegalStateException("wrong transfer phase "+step);
        }
        return false;
    }

    /** For a longer run call this on the server once drive returns true.
     * Continue from this passenger's exact feet without another world load. */
    record Handoff(UUID owner,UUID packet,UUID crossing,MarchDelivery.Ticket ticket,long silver,
                   long elapsed,long gameTime,Vec3 feet){
        void inTransit(ServerPlayer p,long skipped){
            var l=p.serverLevel();var b=VoyageBook.get(l);
            var span=LakeLaunch.savedSpan(l);var ship=LakeLaunch.savedSouth(l);
            check(owner.equals(p.getUUID())&&l.getChunkSource().getGenerator() instanceof MapGenerator g&&
                    g.start==FirstStop.MAIN&&span!=null&&!span.locked()&&span.atSpanBay()&&span.docked()&&
                    crossing.equals(span.ship())&&span.visitor()==null&&!span.hasFoot()&&
                    ship!=null&&!ship.locked()&&packet.equals(ship.ship())&&!ship.convoy()&&
                    !b.locked()&&silver==3&&b.coins(owner)==silver&&b.contract(owner)==null&&b.onFoot(owner)==0&&
                    ticket.equals(b.parcels.ticket(owner))&&ticket.kind()==CANVAS&&ticket.pay()==5&&
                    RoadLoad.parcels(b,owner)==4000&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                    l.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE)&&l.getGameTime()>=gameTime&&
                    b.elapsed==elapsed+skipped&&l.getDayTime()==l.getGameTime()+b.elapsed,
                    "changed charter, cargo, calendar or passenger after South Bay");
        }
        Handoff ashore(ServerPlayer p,long skipped){
            inTransit(p,skipped);
            var level=p.serverLevel();var ship=LakeLaunch.savedSouth(level);
            check(ship.docked()&&!ship.hasFoot()&&ship.visitor()==null&&p.onGround()&&
                    level.getEntity(packet) instanceof Windship s&&s.mooring()&&!s.aboard(p),"still aboard the packet");
            return new Handoff(owner,packet,crossing,ticket,silver,elapsed+skipped,level.getGameTime(),p.position());
        }
    }
    Handoff handoff(ServerPlayer p){
        check(step==Step.SPAN&&offCoach&&held&&owner.equals(p.getUUID()),"incomplete canvas journey");
        span.verify(p);
        var l=p.serverLevel();var b=VoyageBook.get(l);
        var packet=LakeLaunch.savedSouth(l);var crossing=LakeLaunch.savedSpan(l);
        check(packet!=null&&packet.docked()&&packet.tick()==0&&!packet.atVineyard()&&
                packet.hasFoot()&&packet.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null&&
                crossing!=null&&crossing.atSpanBay()&&!crossing.hasFoot()&&
                b.coins(owner)==3&&quote.equals(b.parcels.ticket(owner))&&RoadLoad.parcels(b,owner)==4000&&
                l.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.MAIN,
                "cargo, payment or packet changed at South Bay");
        log("REGIONAL_CANVAS_SPAN_OK world="+scratch+" owner="+owner+" crossing="+crossing.ship()+
                " packet="+packet.ship()+" tick=0 silver="+b.coins(owner)+" grams=4000 pay="+quote.pay()+
                " paid=false elapsed="+b.elapsed+" feet="+p.position());
        return new Handoff(owner,packet.ship(),crossing.ship(),quote,b.coins(owner),b.elapsed,l.getGameTime(),p.position());
    }
    @Override public void verify(ServerPlayer p){handoff(p);}
}
