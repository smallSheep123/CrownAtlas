package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.MarchDelivery.*;
import static cn.crownatlas.MarchDelivery.Kind.SEED;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Two entry points, one live handover. A real westbound return quote is
 * dismissed by the preceding route. Reopen that desk and walk the bearings
 * the player actually gets. No new fixture, NPC movement or clock setting. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRally implements AtlasSmokeRegional {
    private static final String ROOT="journey.crownatlas.",PREFIX="regional_rally_";
    private static final PostDirections.Place STALL=PostDirections.Place.SEED;
    private static final Ticket BAG=new Ticket(SEED,7);
    private static volatile AtlasSmokeRally active;
    private enum Step { CONNECT,JOIN,WEST,BUDGET,ASK,MARKET,FIND,TAKE,LOAD,EAST,FIRST,LAND,
        DRIVER,DELIVER,PAID,REOPEN,CHANGE,CROSS,SECOND,FORD,SCOUT,NEWS,ANSWER,AGAIN,
        SOUTH,TURN,FARE,QUOTE,ROAD,HILL,WATCH }
    private final AtlasSmokeRegional approach;
    private final AtlasSmokeMarchRide seed=new AtlasSmokeMarchRide(115,123,1573,860,4,3,PREFIX+"seed_","RALLY_SEED_");
    private final AtlasSmokeMarchRide ford=new AtlasSmokeMarchRide(123,134,2370,1180,8,3,PREFIX+"ford_","RALLY_FORD_");
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final ChartTrail trail=new ChartTrail();
    private final boolean through;
    private final UUID owner;
    private final List<String> shots;
    private final List<String> tips=new ArrayList<>();
    private volatile Step step=Step.CONNECT;
    private volatile int clicks,ack,west,south;
    private ServerLevel level;
    private Vec3 previous;
    private double walked;
    private long started,clock,elapsed,paid;
    private int age,shown;
    private Wayfarer actor;
    private CoachMotion.Service change;
    private TranslatableContents answer,cost;
    AtlasSmokeRally(ServerPlayer p,Path save,String scratch,long seed,boolean through){
        this.through=through;owner=p.getUUID();
        approach=through?new AtlasSmokeCanvasRelay(p,save,scratch,seed):new AtlasSmokeCanvas(p,true);
        ford.sandReturn(()->west);
        var list=new ArrayList<>(approach.frames());
        for(String tag:List.of("west","ask","take","east"))list.add(PREFIX+tag);
        list.addAll(this.seed.frames());
        list.add(PREFIX+"deliver");list.add(PREFIX+"change");list.addAll(ford.frames());
        for(String tag:List.of("news","south","watch"))list.add(PREFIX+tag);
        shots=List.copyOf(list);active=this;
    }
    @Override public List<String> frames(){return shots;}

    @SubscribeEvent public static void chat(ClientChatReceivedEvent.System e){
        var a=active;
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        String key=t.getKey();
        if(key.startsWith(ROOT+"rally."))a.tips.add(key.substring((ROOT+"rally.").length()));
        if(a.step!=Step.ANSWER||!key.startsWith(ROOT+"sand.news."))return;
        if(key.equals(ROOT+"sand.news.fare"))a.cost=t;else a.answer=t;
    }
    private static int arg(TranslatableContents t,int i){
        var v=t.getArgs()[i];return Integer.parseInt(v instanceof Component c?c.getString():v.toString());
    }
    private static void phrase(Component c,String key,int a,int b){
        check(c!=null&&c.getContents() instanceof TranslatableContents t&&t.getKey().equals(ROOT+"rally."+key)&&
                t.getArgs().length==2&&arg(t,0)==a&&arg(t,1)==b,"wrong "+key+" "+c);
    }
    private void go(Step next){age=0;step=next;}
    private void handoff(ServerPlayer p){
        approach.verify(p);
        level=p.serverLevel();started=clock=level.getGameTime();previous=p.position();
        var b=VoyageBook.get(level);elapsed=b.elapsed;
        var q=b.parcels.quote(b,owner,SEED.stall,true,level.getDayTime());
        var s=CoachMotion.station(115,107);
        check(through==(elapsed>0)&&b.coins(owner)==4&&owner.equals(p.getUUID())&&!b.parcels.carrying(owner)&&
                q!=null&&q.revision()==2&&q.action()==Action.TAKE&&previous.distanceToSqr(s.x(),s.y(),s.z())<2&&
                level.getDayTime()==started+elapsed,"not the same canvas passenger "+q);
        log("RALLY_START through="+through+" owner="+owner+" revision=2 silver=4 elapsed="+elapsed+" tick="+started);
        go(Step.WEST);
    }
    private void weigh(ServerPlayer p,VoyageBook b){
        int n=ack;
        var t=b.parcels.ticket(owner);
        check((t==null||BAG.equals(t))&&RoadLoad.parcels(b,owner)==(t==null?0:6000)&&
                SaddleFreight.handSlots(b,owner)==(t==null?2:1),"foreign cargo "+t);
        if((t!=null)==(n==1))return;
        n++;
        check(n==clicks&&n<=2,"unrequested parcel change "+n);
        if(n==1){
            check(STALL.square(p.position())<100&&b.coins(owner)==4,"unpaid seed was charged");
            log("RALLY_TAKE silver=4 grams=6000 day="+level.getDayTime());
        }else{
            var at=CoachMotion.station(123,115);paid=level.getDayTime();
            var q=b.parcels.quote(b,owner,SEED.stall,true,paid);
            check(p.position().distanceToSqr(at.x(),at.y(),at.z())<36&&b.coins(owner)==8&&
                    q!=null&&q.action()==Action.DONE&&q.revision()==4&&b.parcels.quote(b,owner,SEED.driver,true,paid)==null,
                    "misplaced delivery or double payment "+q);
            log("RALLY_PAID at=123 silver=8 grams=0 revision=4 duplicate=false");
        }
        ack=n;
    }
    @Override public void sample(ServerPlayer p){
        var s=step;
        if(s==Step.CONNECT||s==Step.JOIN){
            approach.sample(p);
            if(s==Step.JOIN)handoff(p);
            return;
        }
        var b=VoyageBook.get(level);long now=level.getGameTime();
        check(p.serverLevel()==level&&owner.equals(p.getUUID())&&p.isAlive()&&p.getInventory().isEmpty()&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!b.locked()&&!b.charts(owner).any()&&
                SurveyMap.pin(p)==null&&level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                now>=clock&&now<=clock+1&&b.elapsed==elapsed&&level.getDayTime()==now+elapsed,
                "altered passenger or calendar "+s+" "+p.position());
        clock=now;
        weigh(p,b);
        if(s.ordinal()>=Step.SECOND.ordinal()){
            var f=SandFront.get(level);
            check(!f.locked()&&f.allegiance(owner)==0,"involuntary allegiance");
            west=Waystation.sandQuote(134,123,f,now);south=Waystation.sandQuote(134,135,f,now);
        }
        if(s==Step.FIRST||s==Step.SECOND){
            check(ack==(s==Step.FIRST?1:2),"unexpected cargo in transit");
            (s==Step.FIRST?seed:ford).sample(p);
        }else{
            double d=previous.subtract(p.position()).horizontalDistance();
            check(!p.isPassenger()&&d<1.4&&abs(previous.y-p.getY())<1.4,"skipped walk "+s+" "+p.position());
            walked+=d;
            long cash=s.ordinal()<Step.FIRST.ordinal()?4:s.ordinal()>=Step.FORD.ordinal()?5:ack==1?1:8;
            check(b.coins(owner)==cash,"unexpected cash "+b.coins(owner)+" in "+s);
            if(s==Step.LAND){seed.verify(p);go(Step.DRIVER);}
            if(s==Step.FORD){ford.verify(p);go(Step.SCOUT);}
        }
        previous=p.position();
    }

    private boolean move(Minecraft mc,double x,double z){
        var p=mc.player;
        if(walk.go(mc,x,z,.45)&&p.onGround())return true;
        if(mc.options.keyUp.isDown()&&p.onGround()&&p.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean aim(Minecraft mc,BlockPos point){
        check(point!=null,"lost directions at "+mc.player.position());
        return move(mc,point.getX()+.5,point.getZ()+.5);
    }
    private boolean speak(Minecraft mc,String id){
        if(age<12||mc.screen!=null)return false;
        actor=AtlasSmokeMarchRide.approach(mc,walk,id);
        return actor!=null;
    }
    private void desk(WaystationClient.Desk ui,int a,int b,int money,int fare){
        var o=ui.offer;
        check(actor==ui.actor&&o.npc().equals(actor.getUUID())&&o.actor()==actor.getId()&&
                o.from()==a&&o.to()==b&&o.cash()==money&&o.fare()==fare&&!o.owned()&&!o.busy()&&
                ui.ride().active==(money>=fare),"bad desk "+o);
    }
    private void ask(Minecraft mc,WaystationClient.Desk ui,int to){
        change=ui.board.transfer();
        check(change!=null&&change.to()==to&&ui.parcelButton()==null&&ui.guideRow(to).active,"bad change "+to);
        press(ui,ui.guideRow(to));
        check(mc.screen==null&&change.equals(ChartClient.guide()),"no onward directions");
    }
    private boolean cross(Minecraft mc){
        var p=mc.player;var at=change.stop();
        if(ChartClient.guide()==null){
            check(p.distanceToSqr(at.x(),at.y(),at.z())<49,"early guide dismissal "+change);
            return move(mc,at.x(),at.z());
        }
        check(change.equals(ChartClient.guide()),"switched stand");
        var bend=RallyRoad.turn(change,null,p.getBlockX(),p.getBlockZ());
        if(change.from()==134)check(bend!=null,"no corner at Sandford");
        if(bend==null)move(mc,at.x(),at.z());else aim(mc,bend);
        return false;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.CONNECT){
            if(approach.drive(mc,photo))go(Step.JOIN);
            return false;
        }
        if(step==Step.JOIN||mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        var p=mc.player;
        check(++age<(switch(step){
            case FIRST,SECOND->7200;
            case MARKET,EAST,CROSS,TURN->2600;
            case ROAD->1100;
            default->500;
        }),"rally timeout "+step+" feet="+p.position()+" screen="+mc.screen+" hit="+mc.hitResult);
        var ui=age>=8&&mc.screen instanceof WaystationClient.Desk d?d:null;
        switch(step){
            case WEST->{if(speak(mc,Waystation.id(115,107)))go(Step.BUDGET);}
            case BUDGET->{
                if(ui==null)break;
                desk(ui,115,107,4,4);
                phrase(ui.budget,"budget",6,2);phrase(ui.grain,"grain",7,6);
                check(ui.guideRow(123).active&&ui.places().active&&tips.equals(List.of("west")),"no west choice "+tips);
                if(!photo.test(mc,PREFIX+"west"))break;
                log("RALLY_CHOICE at=115 silver=4 onward=6 short=2 pay=7 kg=6 east=true market=true");
                press(ui,ui.places());go(Step.ASK);
            }
            case ASK->{
                if(ui==null||!photo.test(mc,PREFIX+"ask"))break;
                press(ui,ui.place(STALL));
                check(ChartClient.asking()==STALL&&mc.screen==null,"cannot ask for grain");
                go(Step.MARKET);
            }
            case MARKET->{
                if(ChartClient.asking()==STALL)aim(mc,RallyRoad.turn(null,STALL,p.getBlockX(),p.getBlockZ()));
                else{
                    check(STALL.square(p.position())<49,"lost the stall");
                    if(move(mc,STALL.pos().getX()-1.5,STALL.pos().getZ()+.5))go(Step.FIND);
                }
            }
            case FIND->{if(speak(mc,SEED.stall))go(Step.TAKE);}
            case TAKE->{
                if(age<8||!(mc.screen instanceof TravellerClient.Conversation shop))break;
                var button=shop.parcelButton();
                check(button!=null&&button.active&&button.getMessage().getContents() instanceof TranslatableContents t&&
                        t.getKey().equals(ROOT+"march.take"),"seed unavailable, daytime="+mc.level.getDayTime());
                if(!photo.test(mc,PREFIX+"take"))break;
                clicks++;press(shop,button);go(Step.LOAD);
            }
            case LOAD->{
                if(ack!=1||mc.screen!=null||!BAG.equals(FreightClient.parcel(p))||age<12)break;
                if(photo.test(mc,PREFIX+"east"))go(Step.EAST);
            }
            case EAST->{
                var stop=CoachMotion.station(115,123);
                check(BAG.equals(FreightClient.parcel(p))&&ChartClient.pin()==null,"lost cargo or hidden pin");
                var s=trail.delivery(SEED,p.getBlockX(),p.getBlockZ());
                check(s!=null&&s.next()==123,"lost the carrier route "+p.position());
                if(p.distanceToSqr(stop.x(),stop.y(),stop.z())>36)aim(mc,s.pointer());
                else if(move(mc,stop.x(),stop.z()))go(Step.FIRST);
            }
            case FIRST->{if(seed.drive(mc,photo))go(Step.LAND);}
            case LAND,FORD->{} // Verify the ride on the server before asking the next driver.
            case DRIVER->{if(speak(mc,SEED.driver))go(Step.DELIVER);}
            case DELIVER->{
                if(ui==null)break;
                desk(ui,123,115,1,3);
                var o=ui.offer.parcel();
                check(o!=null&&o.action()==Action.DELIVER&&BAG.equals(o.ticket())&&ui.parcelButton().active&&
                        BAG.equals(FreightClient.parcel(p)),"not the passenger's seed");
                if(!photo.test(mc,PREFIX+"deliver"))break;
                clicks++;press(ui,ui.parcelButton());go(Step.PAID);
            }
            case PAID->{if(ack==2&&mc.screen==null&&FreightClient.parcel(p)==null)go(Step.REOPEN);}
            case REOPEN->{if(speak(mc,SEED.driver))go(Step.CHANGE);}
            case CHANGE->{
                if(ui==null)break;
                desk(ui,123,115,8,3);
                if(!photo.test(mc,PREFIX+"change"))break;
                ask(mc,ui,134);go(Step.CROSS);
            }
            case CROSS->{if(cross(mc))go(Step.SECOND);}
            case SECOND->{if(ford.drive(mc,photo))go(Step.FORD);}
            case SCOUT->{if(speak(mc,Waystation.id(134,123)))go(Step.NEWS);}
            case NEWS->{
                if(ui==null)break;
                desk(ui,134,123,5,west);
                check(ui.newsButton()!=null&&ui.newsButton().active,"no army news");
                go(Step.ANSWER);press(ui,ui.newsButton());
            }
            case ANSWER->{
                if(mc.screen!=null||answer==null||age<10)break;
                if(answer.getKey().endsWith(".unknown")&&cost==null){
                    answer=null;go(Step.SCOUT);break;
                }
                if(cost==null)break;
                check(cost.getArgs().length==2&&arg(cost,0)==west&&arg(cost,1)==south,
                        "invented fares "+cost+" actual="+west+"/"+south);
                if(!photo.test(mc,PREFIX+"news"))break;
                log("RALLY_NEWS silver=5 west="+west+" south="+south+" key="+answer.getKey());
                go(Step.AGAIN);
            }
            case AGAIN->{if(speak(mc,Waystation.id(134,123)))go(Step.SOUTH);}
            case SOUTH->{
                if(ui==null)break;
                desk(ui,134,123,5,west);
                ask(mc,ui,135);go(Step.TURN);
            }
            case TURN->{if(cross(mc))go(Step.FARE);}
            case FARE->{if(speak(mc,Waystation.id(134,135)))go(Step.QUOTE);}
            case QUOTE->{
                if(ui==null)break;
                desk(ui,134,135,5,south);
                if(!photo.test(mc,PREFIX+"south"))break;
                shown=ui.offer.fare();
                log("RALLY_SOUTH to=135 silver=5 fare="+shown+" canRide=true bought=false");
                ui.onClose();go(Step.ROAD);
            }
            case ROAD->{if(move(mc,11721.5,SandField.watch().z))go(Step.HILL);}
            case HILL->{if(move(mc,SandField.watch().x,SandField.watch().z))go(Step.WATCH);}
            case WATCH->{
                var c=SandField.center();
                if(!walk.face(mc,c.x,c.y+1,c.z)||age<15)break;
                check(tips.equals(List.of("west","east","gold","ford")),"missing or repeated guidance "+tips);
                return photo.test(mc,PREFIX+"watch");
            }
            default->throw new IllegalStateException("rally "+step);
        }
        return false;
    }

    @Override public void verify(ServerPlayer p){
        active=null;
        var b=VoyageBook.get(level);
        var q=b.parcels.quote(b,owner,SEED.stall,true,paid);
        check(step==Step.WATCH&&walked>940&&p.onGround()&&!p.isPassenger()&&
                p.position().distanceToSqr(SandField.watch())<1&&p.getUUID().equals(owner)&&
                b.coins(owner)==5&&ack==2&&clicks==2&&q!=null&&q.revision()==4&&q.action()==Action.DONE&&
                !b.parcels.carrying(owner)&&SandFront.get(level).allegiance(owner)==0&&shown>=3&&shown<=4,
                "incomplete rally "+step+" walked="+walked+" ticket="+q+" feet="+p.position());
        for(int side:new int[]{1,2}){
            var pos=SandField.flag(side);
            check(level.isPositionEntityTicking(pos)&&
                    level.getBlockState(pos).is(side==1?MOSSY_STONE_BRICKS:CUT_RED_SANDSTONE)&&
                    level.getBlockState(pos.above()).is(STRIPPED_DARK_OAK_LOG)&&
                    level.getBlockState(pos.offset(1,5,0)).is(side==1?LIME_WOOL:ORANGE_WOOL),"missing banner "+side);
        }
        log("REGIONAL_RALLY_OK through="+through+" owner="+owner+" silver=5 grams=0 revision=4 flags=2 civilian=true"+
                " walked="+walked+" elapsed="+elapsed+" ticks="+(clock-started)+" time="+clock);
    }
}
