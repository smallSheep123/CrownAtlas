package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.Routes.Point;

/** A single unmodified survival world. Get the fare from an actual seed delivery,
 * ask each arrival driver about the next gate and walk between the separate stands.
 * At the second change, audit both the disk receipt and the returning player. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSeedRelay implements AtlasSmokeRegional {
    private static volatile AtlasSmokeSeedRelay active;
    private enum Step { SEED, RECEIPT, DRIVER, GUIDE, CROSS, RIDE, ARRIVE, RELOAD, PLACES, INSIDE, STALL }
    private static final int[] TOWNS={115,123,134,135,136},CASH={10,7,3},RETURN={3,3,4};
    private static final PostDirections.Place PAD=PostDirections.Place.PAD;
    private static final String PREFIX="regional_relay_";
    // The first transfer follows a straight street. At the ferry turn south
    // at the crossing. Copper Bell's north approach bends around the water.
    private static final List<List<Point>> STREETS=List.of(
            List.of(new Point(9543.5,8926.5)),
            List.of(new Point(11721.5,7996.5),new Point(11721.5,8116.5)),
            List.of(new Point(12057.5,10679.5),new Point(12055.5,10685.5),
                    new Point(12052.5,10691.5),new Point(12046.5,10697.5),new Point(12040.5,10703.5),
                    new Point(12035.5,10709.5),new Point(12032.5,10715.5),new Point(12032.5,10721.5),
                    new Point(12031.5,10727.5),new Point(12030.5,10733.5),new Point(12026.5,10739.5),
                    new Point(12020.5,10745.5),new Point(12019.5,10751.5),new Point(12019.5,10803.5),
                    new Point(12025.5,10805.5),new Point(12025.5,10815.5),new Point(12029.5,10815.5),
                    new Point(12037.5,10815.5)));
    private final AtlasSmokeMarchParcel first;
    private final List<AtlasSmokeMarchRide> rides=List.of(
            new AtlasSmokeMarchRide(123,134,2370,1180,10,3,PREFIX+"east_","RELAY_"),
            new AtlasSmokeMarchRide(134,135,2641,2230,7,4,PREFIX+"south_","RELAY_"));
    private final List<String> shots;
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed,start;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.SEED;
    private volatile boolean landed;
    private AtlasSmokeFreeMarchSave reload;
    private CoachMotion.Service guide;
    private Wayfarer driver;
    private int leg,age,point;
    // Server tick only. Advance after checking each complete journey, never on a click.
    private int paid;
    private CoachEntity seated;
    private int boards,exits,blocked,acquired;
    private float rideDamage;
    private Vec3 previous;
    private final double[] walked=new double[3];

    AtlasSmokeSeedRelay(ServerPlayer p,Path save,String scratch,long seed){
        first=new AtlasSmokeMarchParcel(p,true);
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();previous=p.position();start=p.serverLevel().getGameTime();
        var list=new ArrayList<>(first.frames());
        list.add(PREFIX+"east_guide");list.addAll(rides.get(0).frames());
        list.add(PREFIX+"south_guide");list.addAll(rides.get(1).frames());
        list.add(PREFIX+"short");list.add(PREFIX+"ask");list.add(PREFIX+"stall");
        shots=List.copyOf(list);
        check(PAD.pos().equals(new BlockPos(12038,82,10813)),"felt counter moved "+PAD.pos());
        active=this;
    }
    @Override public List<String> frames(){return shots;}

    private static String type(Entity actor){
        return actor==null?"none":String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(actor.getType()));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void target(LivingChangeTargetEvent e){
        var t=active;
        if(t==null||!(e.getOriginalTarget() instanceof ServerPlayer p)||!t.owner.equals(p.getUUID())||
                !(p.getVehicle() instanceof CoachEntity)||!(e.getEntity() instanceof Mob mob)||!CoachTravel.wild(mob))return;
        if(e.isCanceled()||e.getNewTarget()!=p)t.blocked++;
        else{
            t.acquired++;
            log("COACH_TARGET mob="+type(mob)+" reason="+mob.getSpawnType()+" at="+p.position());
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var t=active;
        if(t==null||!(e.getEntity() instanceof ServerPlayer p)||!t.owner.equals(p.getUUID())||e.getAmount()<=0)return;
        var source=e.getSource();
        var mob=source.getEntity();
        var car=p.getVehicle() instanceof CoachEntity c?c:null;
        if(car!=null)t.rideDamage+=e.getAmount();
        log("COACH_DAMAGE day="+p.level().getDayTime()+" from="+(car==null?-1:car.from())+
                " metres="+(car==null?0:car.travelled())+" source="+source.getMsgId()+" by="+type(mob)+
                " spawn="+(mob instanceof Mob m?m.getSpawnType():"none")+" direct="+type(source.getDirectEntity())+
                " hp="+p.getHealth()+" loss="+e.getAmount()+" food="+p.getFoodData().getFoodLevel()+
                " wall="+p.isInWall()+" fall="+p.fallDistance+" feet="+p.position());
    }
    private void seat(ServerPlayer p){
        var car=p.getVehicle() instanceof CoachEntity c?c:null;
        if(car!=seated){
            check(car==null||seated==null,"changed carriage in transit");
            var ride=car==null?seated:car;
            if(car==null)exits++;else boards++;
            log("COACH_SEAT "+(car==null?"off":"on")+" from="+ride.from()+" to="+ride.to()+
                    " day="+p.level().getDayTime()+" hp="+p.getHealth()+" food="+p.getFoodData().getFoodLevel()+
                    " totalDamage="+rideDamage+" blocked="+blocked+" acquired="+acquired);
            seated=car;
        }
        check(acquired==0,"wild monster targeted a passenger");
        if(car!=null&&p.tickCount%40==0)
            for(var mob:p.serverLevel().getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(48),
                    m->m.getTarget()==p&&CoachTravel.wild(m)))
                check(false,"stale passenger target "+type(mob)+" at "+mob.position());
    }

    static void receipt(VoyageBook b,UUID owner,long cash){
        // Read the day-zero offer without emitting any request or writing to the ledger.
        var q=b.parcels.quote(b,owner,MarchDelivery.Kind.SEED.stall,true,0);
        check(!b.locked()&&b.coins(owner)==cash&&b.parcels.ticket(owner)==null&&RoadLoad.parcels(b,owner)==0&&
                !b.charts(owner).any()&&q!=null&&q.action()==MarchDelivery.Action.DONE&&q.revision()==4,
                "seed payment or custody changed "+q+" silver="+b.coins(owner));
    }
    @Override public void sample(ServerPlayer p){
        var current=step;
        if(current==Step.RELOAD)return; // FreeMarchSave separately checks logout, disk and login.
        var level=p.serverLevel();
        seat(p);
        check(level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&level.getDayTime()==level.getGameTime(),
                "substituted daylight clock");
        if(current==Step.SEED){
            first.sample(p);
        }else{
            check(p.getUUID().equals(owner)&&p.isAlive()&&p.getInventory().isEmpty()&&!p.getAbilities().mayfly&&
                    p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isInWall()&&!p.isInWaterOrBubble(),
                    "unsafe interchange "+p.position());
            var book=VoyageBook.get(level);
            if(current==Step.RIDE){
                check(!book.charts(owner).any()&&book.parcels.ticket(owner)==null&&RoadLoad.parcels(book,owner)==0,
                        "a change of coach created cargo or a map");
                rides.get(paid).sample(p);
            }else{
                if(current==Step.RECEIPT&&!landed){
                    first.verify(p);receipt(book,owner,10);landed=true;
                }else if(current==Step.ARRIVE&&!landed){
                    rides.get(paid).verify(p);paid++;
                    var at=p.blockPosition();
                    var pool=level.getChunkSource().getGenerator().getMobsAt(level.getBiome(at),
                            level.structureManager(),net.minecraft.world.entity.MobCategory.MONSTER,at);
                    check(level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)&&
                            level.getDifficulty()!=net.minecraft.world.Difficulty.PEACEFUL&&pool.unwrap().isEmpty(),
                            "arrival exposed to natural spawns or world spawning was switched off");
                    log("COACH_WATCH stop="+TOWNS[paid+1]+" day="+level.getDayTime()+
                            " damage="+(p.getMaxHealth()-p.getHealth())+" spawning=true monsters=0");
                    receipt(book,owner,CASH[paid]);landed=true;
                }
                double stride=p.position().subtract(previous).horizontalDistance();
                check(!p.isPassenger()&&stride<1.2&&Math.abs(previous.y-p.getY())<=1.2&&
                        !book.locked()&&book.coins(owner)==CASH[paid]&&!book.charts(owner).any()&&
                        book.parcels.ticket(owner)==null&&RoadLoad.parcels(book,owner)==0,
                        "unexpected fare, parcel or street jump "+previous+" -> "+p.position());
                if(current==Step.CROSS||current==Step.INSIDE)walked[paid]+=stride;
            }
        }
        previous=p.position();
    }
    private void go(Step next){age=point=0;step=next;}
    private boolean street(Minecraft mc){
        var points=STREETS.get(leg);
        var next=points.get(point);
        if(walk.go(mc,next.x(),next.z(),.44)&&mc.player.onGround())return ++point==points.size();
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return false;
    }
    private void desk(WaystationClient.Desk ui){
        var o=ui.offer;
        var transfer=ui.board.transfer();
        check(ui.actor==driver&&o.actor()==driver.getId()&&o.npc().equals(driver.getUUID())&&
                o.from()==TOWNS[leg+1]&&o.to()==TOWNS[leg]&&o.fare()==RETURN[leg]&&o.cash()==CASH[leg]&&
                !o.owned()&&!o.busy()&&o.parcel()==null&&ui.parcelButton()==null&&ui.ride()!=null&&
                ui.ride().visible&&ui.ride().active==(CASH[leg]>=RETURN[leg])&&
                ui.board.here()!=null&&ui.board.here().dir()==CoachMotion.direction(o.from(),o.to())&&
                transfer!=null&&transfer.from()==o.from()&&transfer.to()==TOWNS[leg+2]&&
                ui.guideRow(transfer.to())!=null&&ui.guideRow(transfer.to()).active&&ui.guideRow(transfer.to()).visible,
                "bad interchange offer "+o);
        guide=transfer;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.RELOAD){
            if(reload.rejoin(mc))go(Step.DRIVER);
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        if(step==Step.SEED){
            if(first.drive(mc,photo))go(Step.RECEIPT);
            return false;
        }
        if(step==Step.RIDE){
            if(rides.get(leg).drive(mc,photo))go(Step.ARRIVE);
            return false;
        }
        walk.stop(mc);mc.options.keyJump.setDown(false);
        var p=mc.player;
        check(++age<(step==Step.CROSS||step==Step.INSIDE?3300:740),
                "relay timeout "+step+" leg="+leg+" point="+point+" feet="+p.position()+" screen="+mc.screen);
        var ui=age>=8&&mc.screen instanceof WaystationClient.Desk d?d:null;
        switch(step){
            case RECEIPT->{if(landed)go(Step.DRIVER);}
            case DRIVER->{
                if(age<12||mc.screen!=null)break;
                driver=AtlasSmokeMarchRide.approach(mc,walk,Waystation.id(TOWNS[leg+1],TOWNS[leg]));
                if(driver!=null)go(Step.GUIDE);
            }
            case GUIDE->{
                if(ui==null)break;
                desk(ui);
                check(ChartClient.guide()==null&&ChartClient.asking()==null&&!ChartClient.roads().any()&&
                        FreightClient.parcel(p)==null,"leftover city directions or parcel");
                if(leg==2){
                    check(ui.board.here().dir()==Routes.N&&ui.places()!=null,"missing north gate directions");
                    if(!photo.test(mc,PREFIX+"short"))break;
                    log("RELAY_SHORT from=135 to=134 fare=4 silver=3 ride=false guide=136");
                    press(ui,ui.places());go(Step.PLACES);
                }else{
                    if(!photo.test(mc,PREFIX+(leg==0?"east_guide":"south_guide")))break;
                    press(ui,ui.guideRow(guide.to()));
                    check(mc.screen==null&&guide.equals(ChartClient.guide())&&ChartClient.asking()==null,
                            "interchange guide did not start");
                    log("RELAY_GUIDE from="+guide.from()+" to="+guide.to()+" silver="+CASH[leg]+" map=false");
                    go(Step.CROSS);
                }
            }
            case CROSS->{
                var stop=guide.stop();
                check(guide.equals(ChartClient.guide())||p.distanceToSqr(stop.x(),stop.y(),stop.z())<49,
                        "lost station guide early "+p.position());
                if(street(mc)){
                    check(ChartClient.guide()==null&&!ChartClient.roads().any()&&
                            p.distanceToSqr(stop.x(),stop.y(),stop.z())<1,"missed departure stand "+p.position());
                    log("RELAY_CROSS from="+guide.from()+" to="+guide.to()+" silver="+CASH[leg]+" feet="+p.position());
                    landed=false;go(Step.RIDE);
                }
            }
            case ARRIVE->{
                if(!landed)break;
                leg++;
                if(leg==1){
                    reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.RELAY);
                    go(Step.RELOAD);
                }else go(Step.DRIVER);
            }
            case PLACES->{
                if(ui==null||!photo.test(mc,PREFIX+"ask"))break;
                press(ui,ui.place(PAD));
                check(mc.screen==null&&ChartClient.asking()==PAD&&ChartClient.guide()==null&&
                        !ChartClient.roads().any(),"missing free directions to the felt counter");
                log("RELAY_PAD silver=3 map=false target="+PAD.pos());
                go(Step.INSIDE);
            }
            case INSIDE->{
                check(ChartClient.asking()==PAD||PAD.square(p.position())<42,"lost stall directions early");
                if(street(mc)){
                    check(ChartClient.asking()==null&&PAD.square(p.position())<=16,"missed felt counter");
                    go(Step.STALL);
                }
            }
            case STALL->{
                var pos=PAD.pos();
                return age>=10&&p.onGround()&&walk.face(mc,pos.getX()+.5,pos.getY()+1.2,pos.getZ()+.5)&&
                        photo.test(mc,PREFIX+"stall");
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var level=p.serverLevel();
        receipt(VoyageBook.get(level),owner,3);
        check(boards==3&&exits==3&&seated==null&&acquired==0,"missing passenger observations");
        check(step==Step.STALL&&paid==2&&leg==2&&reload!=null&&reload.done()&&landed&&
                walked[0]>225&&walked[1]>225&&walked[2]>160&&p.onGround()&&!p.isPassenger()&&
                PAD.square(p.position())<=16&&level.getDayTime()==level.getGameTime()&&
                level.getGameTime()-start>13000,"incomplete relay "+java.util.Arrays.toString(walked));
        log("REGIONAL_SEED_RELAY_OK legs=3 metres=6584 paid=10 earned=7 silver=3 grams=0 reload=true"+
                " map=false fixture=false natural=true walked="+java.util.Arrays.toString(walked)+
                " dayTime="+level.getDayTime()+" feet="+p.position());
    }
}
