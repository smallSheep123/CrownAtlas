package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Walk the public coach road with a real consignment, buy the horse now in
 * front of us, ride out towards Sandford and rejoin beside the same animal.
 * Both the solo and the optional East Post shopping tests start at six silver. */
final class AtlasSmokeSheafMount implements AtlasSmokeRegional {
    private static final String LABEL="regional_sheaf_mount_";
    static List<String> prefix(){
        return List.of("ask","take","return","loaded","gate","road","west","deliver","receipt")
                .stream().map(k->LABEL+k).toList();
    }

    /** The road line supplies headings only. Every step, including the two
     * bends at the bridge, comes from W and ordinary collision handling. */
    static final class Walk implements AtlasSmokeRegional {
        private final CoachMotion.Line road=CoachMotion.route(115,123);
        private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
        private int age,shot;
        private double target=4;
        private Vec3 last;
        private double walked;
        private int ticks,floor;
        @Override public List<String> frames(){return List.of("gate","road","west");}
        @Override public void sample(ServerPlayer p){
            var b=VoyageBook.get(p.serverLevel());
            check(!p.isPassenger()&&b.coins(p.getUUID())==6&&RoadLoad.parcels(b,p.getUUID())==6000,
                    "seed missing, fare or passenger on foot");
            if(last==null){
                var start=road.stop(115);
                check(p.distanceToSqr(start.x(),start.y(),start.z())<2,"wrong gate");
            }else{
                var d=p.position().subtract(last);
                check(d.horizontalDistance()<1.2&&abs(d.y)<1.2,"courier skipped a step "+last+" -> "+p.position());
                walked+=d.horizontalDistance();
            }
            last=p.position();ticks++;if(p.onGround())floor++;
        }
        @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
            var p=mc.player;walk.stop(mc);mc.options.keyJump.setDown(false);
            check(++age<13200&&mc.screen==null,"walk timeout at "+target+" feet="+p.position());
            if(shot==0||shot==1&&target>road.length()/2){
                if(age>5&&p.onGround()&&photo.test(mc,frames().get(shot)))shot++;
                return false;
            }
            if(shot==3)return true;
            var mark=road.at(115,target);
            while(target<road.length()&&hypot(mark.x()-p.getX(),mark.z()-p.getZ())<2.4){
                target=min(road.length(),target+2);
                mark=road.at(115,target);
            }
            if(go(mc,walk,mark.x(),mark.z(),.44)&&target==road.length()&&shot==2&&photo.test(mc,"west"))shot++;
            return false;
        }
        @Override public void verify(ServerPlayer p){
            var end=road.stop(123);
            check(shot==3&&round(road.length())==1573&&p.distanceToSqr(end.x(),end.y(),end.z())<2&&
                    walked>=1560&&walked<1650&&ticks>4250&&floor*10>=ticks*8,"short walk "+walked+" steps="+ticks);
            log("SHEAF_ROAD from=115 to=123 fare=0 metres=1573 silver=6 grams=6000 walked="+walked+
                    " ticks="+ticks+" grounded="+floor+" feet="+p.position());
        }
    }

    private enum Step { SEED, CHECK, STREET, EAST, YARD, ASK, BILL, CANCEL, BUY, SOLD, SHOP, CHECKOUT,
        MOUNT, ROAD, RIDE, STOP, DOWN, PARK, SAVE, BACK }
    private final AtlasSmokeMarchParcel seedTrip;
    private final AtlasSmokeRegional shopping;
    private final List<String> shots;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed,start;
    private final int cash;
    private final int arrows;
    private volatile Step step=Step.SEED;
    private volatile Vec3 pitch;
    private volatile UUID horse;
    private volatile int actor;
    private volatile boolean checked,cancelled,bought,paid,riding,down,restored;
    private Vec3 last,parked,previousHorse;
    private double crossed,travel;
    private int ticks,age,waiting;
    private CameraType camera;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeSheafMount(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeRegional shopping){
        this.save=save;this.scratch=scratch;this.seed=seed;this.shopping=shopping;
        cash=shopping==null?1:0;arrows=shopping==null?0:12;
        start=p.serverLevel().getGameTime();owner=p.getUUID();
        seedTrip=new AtlasSmokeMarchParcel(p,true,true);
        var list=new ArrayList<>(seedTrip.frames());
        for(String suffix:List.of("east","quote","sold"))list.add(LABEL+suffix);
        if(shopping!=null)list.addAll(shopping.frames());
        for(String suffix:List.of("ride","park","back"))list.add(LABEL+suffix);
        shots=List.copyOf(list);
    }
    @Override public List<String> frames(){return shots;}

    private void ledger(VoyageBook b){
        AtlasSmokeSeedRelay.receipt(b,owner,cash);
        check(horse!=null&&horse.equals(b.mounts.owned(owner))&&b.market().pack(horse).isEmpty()&&
                b.market().pack(owner).isEmpty()&&!b.land.carryingFeed(horse),"wrong deed, cargo or ticket");
    }
    void receipt(VoyageBook b,ServerPlayer p){
        ledger(b);
        check(owner.equals(p.getUUID())&&p.getInventory().countItem(Items.ARROW)==arrows&&
                p.getMainHandItem().isEmpty()&&!p.isPassenger()&&p.position().distanceToSqr(parked)<25,
                "unexpected passenger or equipment");
    }
    void disk(VoyageBook b,CompoundTag player){
        ledger(b);
        var items=player.getList("Inventory",Tag.TAG_COMPOUND);
        check(!player.contains("RootVehicle")&&(arrows==0?items.isEmpty():items.size()==1&&
                items.getCompound(0).getString("id").equals("minecraft:arrow")&&
                items.getCompound(0).getByte("Count")==arrows),"wrong inventory on disk");
        log("SHEAF_DISK horse="+horse+" silver="+cash+" arrows="+arrows+" parked="+parked);
    }

    @Override public void sample(ServerPlayer p){
        var now=step;
        if(now==Step.SAVE)return; // FreeMarchSave checks both hosts and the closed save.
        var l=p.serverLevel();
        check(l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime(),
                "courier clock changed");
        if(now==Step.SEED){seedTrip.sample(p);return;}
        var b=VoyageBook.get(l);
        check(p.isAlive()&&!p.isInWall()&&!p.isInWaterOrBubble()&&p.getUUID().equals(owner)&&
                !p.getAbilities().mayfly&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!b.locked()&&
                b.parcels.ticket(owner)==null&&RoadLoad.parcels(b,owner)==0,"unsafe or unpaid trip");
        if(!checked){
            check(now==Step.CHECK,"missed parcel receipt");seedTrip.verify(p);
            AtlasSmokeSeedRelay.receipt(b,owner,13);
            last=p.position();checked=true;
        }
        if(now==Step.STREET||now==Step.EAST){
            var d=p.position().subtract(last);
            check(!p.isPassenger()&&d.horizontalDistance()<1.2&&abs(d.y)<1.2,"skipped street "+last);
            crossed+=d.horizontalDistance();
        }
        last=p.position();
        var stock=SaddleYard.stock(l);
        var deed=b.mounts.owned(owner);
        if(deed==null){
            check(!bought&&b.coins(owner)==13&&!p.isPassenger()&&p.getInventory().isEmpty(),"unpaid horse or fare");
            if(stock!=null){
                if(horse==null){horse=stock.getUUID();actor=stock.getId();pitch=stock.position();}
                check(horse.equals(stock.getUUID())&&actor==stock.getId()&&!stock.isTamed()&&!stock.isSaddled()&&
                        !stock.shouldBeSaved()&&SaddleYard.gold(pitch)&&stock.position().distanceToSqr(pitch)<.04,
                        "wrong market, changed or already owned stock");
                if(now==Step.CANCEL)cancelled=true;
            }
            return;
        }
        check(deed.equals(horse)&&stock==null&&cancelled,"lost horse or duplicate display");
        var e=l.getEntity(deed);
        // The local player may join before the entity section has loaded.
        // Allow only this brief initial absence. No recreating the horse,
        // no changing the deed, no exemption once we have seen it again.
        if(now==Step.BACK&&!restored&&e==null&&++waiting<=120){
            receipt(b,p);
            return;
        }
        check(e instanceof Horse,"horse missing "+now);
        var h=(Horse)e;
        check(h.isAlive()&&h.isSaddled()&&SaddleYard.owned(owner,h)&&!h.isInWall()&&!h.isInWaterOrBubble(),
                "lost owner, saddle or footing");
        if(!bought){
            check(now==Step.SOLD&&h.getId()==actor&&pitch.distanceToSqr(h.position())<.04&&b.coins(owner)==1&&
                    !p.isPassenger()&&p.getInventory().isEmpty(),"horse replaced or charged incorrectly");
            log("SHEAF_SOLD horse="+horse+" cost=12 silver=1 cancelled=true same=true feet="+pitch);
            bought=true;
        }
        if(now==Step.SHOP){shopping.sample(p);return;}
        if(now==Step.CHECKOUT&&!paid){
            shopping.verify(p);
            check(!p.isPassenger()&&p.distanceToSqr(h)<16,"did not come back to the purchased horse");
            paid=true;
        }
        check(b.coins(owner)==(now==Step.SOLD?1:cash),"second payment or unexpected refund");
        if(now==Step.BACK){
            check(!p.isPassenger()&&!h.isVehicle()&&parked.distanceToSqr(h.position())<.25,
                    "horse moved or remounted on login");
            receipt(b,p);
            if(!restored)log("SHEAF_ENTITY horse="+deed+" delayed="+waiting+" parked="+h.position());
            actor=h.getId();restored=true;return;
        }
        if(p.isPassenger()){
            check(!down&&p.getVehicle()==h&&h.getControllingPassenger()==p&&h.getPassengers().size()==1,
                    "wrong controlled mount");
            if(previousHorse!=null){
                var d=h.position().subtract(previousHorse);
                check(d.horizontalDistance()<2.0&&abs(d.y)<1.5,"horse skipped road "+previousHorse);
                travel+=d.horizontalDistance();
            }
            previousHorse=h.position();ticks++;riding=true;
        }else if(riding){
            check((now==Step.DOWN||now==Step.PARK)&&!h.isVehicle()&&p.distanceToSqr(h)<25,"unexpected dismount");
            down=true;parked=h.position();
        }
    }
    private static boolean go(Minecraft mc,AtlasSmokeTrailWalk walk,double x,double z,double radius){
        if(walk.go(mc,x,z,radius)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return false;
    }
    private void next(Step s){age=0;step=s;}
    private boolean face(Minecraft mc,boolean interact){
        if(!(mc.level.getEntity(actor) instanceof Horse h)||!h.isAlive()||!h.getUUID().equals(horse)||
                !walk.face(mc,h.getX(),h.getY()+1.15,h.getZ()))return false;
        if(!interact)return h.isSaddled();
        return mc.player.getMainHandItem().isEmpty()&&mc.hitResult instanceof EntityHitResult hit&&
                hit.getEntity()==h&&mc.gameMode.interact(mc.player,h,InteractionHand.MAIN_HAND).consumesAction();
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))next(Step.BACK);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(step==Step.SEED){
            if(seedTrip.drive(mc,photo))next(Step.CHECK);
            return false;
        }
        if(step==Step.SHOP){
            if(shopping.drive(mc,photo))next(Step.CHECKOUT);
            return false;
        }
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        var p=mc.player;
        check(++age<(step==Step.STREET?2600:1000),"market timeout "+step+" feet="+p.position()+" pitch="+pitch+
                " view="+mc.screen+" hit="+mc.hitResult);
        var bill=mc.screen instanceof SaddleClient sale?sale:null;
        switch(step){
            case CHECK->{
                if(!checked)break;
                var guide=ChartClient.guide();
                check(guide!=null&&guide.from()==123&&guide.to()==134,"missing East Post guide");
                next(Step.STREET);
            }
            case STREET->{
                var east=CoachMotion.station(123,134);
                if(go(mc,walk,east.x(),east.z(),.44))next(Step.EAST);
            }
            case EAST->{
                if(age<10||pitch==null||!walk.face(mc,pitch.x,pitch.y+1.15,pitch.z))break;
                check(ChartClient.guide()==null&&!ChartClient.roads().any(),"street guide or map changed");
                if(photo.test(mc,LABEL+"east"))next(Step.YARD);
            }
            case YARD->{if(go(mc,walk,pitch.x,pitch.z-3,.34))next(Step.ASK);}
            case ASK->{if(age>8&&face(mc,true))next(Step.BILL);}
            case BILL->{
                if(bill==null||age<9)break;
                check(bill.buy().active&&bill.getTitle().getContents() instanceof TranslatableContents t&&
                        t.getKey().equals(SaddleWire.PREFIX+"gold.title"),"wrong local price or market");
                if(photo.test(mc,LABEL+"quote")){bill.onClose();next(Step.CANCEL);}
            }
            case CANCEL->{if(cancelled&&age>12&&mc.screen==null&&face(mc,true))next(Step.BUY);}
            case BUY->{
                if(bill!=null&&age>9){next(Step.SOLD);AtlasSmokeHunt.press(bill,bill.buy());}
            }
            case SOLD->{
                if(bought&&age>10&&face(mc,false)&&photo.test(mc,LABEL+"sold"))
                    next(shopping==null?Step.MOUNT:Step.SHOP);
            }
            case CHECKOUT->{if(paid)next(Step.MOUNT);}
            case MOUNT->{
                if(p.getVehicle() instanceof Horse&&riding){
                    camera=mc.options.getCameraType();next(Step.ROAD);
                }else if(!p.isPassenger()&&age%20==1)face(mc,true);
                else if(!p.isPassenger())face(mc,false);
            }
            case ROAD->{
                if(p.getZ()<8927.1){next(Step.RIDE);break;}
                walk.go(mc,9544.5,8925.7,.48);
            }
            case RIDE->{
                if(p.getX()>=9664){next(Step.STOP);break;}
                walk.go(mc,9675.5,8924.2,.5);
            }
            case STOP->{
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                if(age>=18&&photo.test(mc,LABEL+"ride")){
                    mc.options.setCameraType(camera);next(Step.DOWN);
                }
            }
            case DOWN->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(p.onGround()&&down)next(Step.PARK);
            }
            case PARK->{
                if(age>=26&&face(mc,false)&&photo.test(mc,LABEL+"park")){
                    reload=AtlasSmokeFreeMarchSave.atGoldvale(mc,save,scratch,seed,this);next(Step.SAVE);
                }
            }
            case BACK->{return restored&&age>22&&face(mc,false)&&photo.test(mc,LABEL+"back");}
            default->throw new IllegalStateException("market step "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);
        var bodies=l.getEntitiesOfClass(Horse.class,p.getBoundingBox().inflate(52),
                h->h.isAlive()&&owner.equals(h.getOwnerUUID()));
        receipt(b,p);
        check(step==Step.BACK&&crossed>232&&crossed<258&&cancelled&&bought&&riding&&down&&restored&&reload.done()&&
                (shopping==null||paid)&&ticks>160&&travel>115&&travel<155&&parked.x>9663&&abs(parked.z-8925)<3&&
                bodies.size()==1&&bodies.get(0).getUUID().equals(horse)&&SaddleYard.stock(l)==null&&p.onGround(),
                "incomplete mount trip "+crossed+" "+travel+" "+parked);
        log("REGIONAL_SHEAF_MOUNT_OK horse="+horse+" silver="+cash+" arrows="+arrows+" east="+crossed+
                " ridden="+travel+" mounted="+ticks+" elapsed="+(l.getGameTime()-start)+
                " reload=true natural=true fixture=false duplicate=false feet="+p.position());
    }
}
