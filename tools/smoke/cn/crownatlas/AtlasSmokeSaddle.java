package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** Fresh survival world. The rider earns the missing six silver, declines
 * once and buys the actual animal. Only regional_saddlebags adds two test
 * parcels after purchase. The land route uses the public station contract. */
final class AtlasSmokeSaddle implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_saddle_paid","regional_saddle_quote",
            "regional_saddle_bought","regional_saddle_ride","regional_saddle_park","regional_saddle_rejoin");
    private enum Step { START,ASK,SIGN,ROAD,FORK,WOODS,ARRIVE,TALK,GIVE,PAID,RETURN,CROSS,NORTH,
        PREVIEW,QUOTE,CANCEL,CONFIRM,SOLD,LOAD,MOUNT,ROAD_OUT,RIDE,STOP,DOWN,PARK,SAVE,REJOIN,UNLOAD,LAND }
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeSaddlebags bags;
    private final AtlasSmokeLandTrade land;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(true);
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.START;
    private volatile Stage stage=Stage.HOME;
    private volatile int merchant=-1,keeper=-1,actor=-1;
    private volatile UUID horse;
    private volatile double metres;
    private volatile boolean delivered,bought,cancelled,riding,down,resumed;
    private volatile boolean canCompareCamp;
    private Vec3 previous,parked,stock;
    private UUID job;
    private int age,mountedTicks;
    private double ridden,walked,back=EscortTrail.route(true).length();
    private CameraType camera;

    AtlasSmokeSaddle(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,null,null);
    }
    AtlasSmokeSaddle(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeSaddlebags bags){
        this(p,save,scratch,seed,bags,null);
    }
    AtlasSmokeSaddle(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeLandTrade land){
        this(p,save,scratch,seed,null,land);
    }
    private AtlasSmokeSaddle(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeSaddlebags bags,AtlasSmokeLandTrade land){
        this.bags=bags;this.land=land;
        owner=p.getUUID();this.save=save;this.scratch=scratch;this.seed=seed;
        previous=p.position();
        var book=VoyageBook.get(p.serverLevel());
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.serverLevel().getDifficulty()==Difficulty.NORMAL&&
                !book.locked()&&book.coins(owner)==6&&book.escorts.live(owner)==null&&
                book.mounts.owned(owner)==null&&p.getInventory().isEmpty()&&SaddleBook.PRICE==12,"wrong saddle start");
    }
    @Override public List<String> frames(){return land!=null?land.frames(SHOTS):bags==null?SHOTS:bags.frames(SHOTS);}

    @Override public void sample(ServerPlayer p){
        var gate=reload;
        if(gate!=null&&!gate.done()||p.isRemoved())return;
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!b.locked()&&
                !p.isInWall()&&p.getInventory().isEmpty(),"unexpected rider or free inventory");
        if(!bought&&!p.isPassenger()){
            double d=p.position().subtract(previous).horizontalDistance();
            check(d<1.5,"discontinuous walk "+previous+" -> "+p.position());
            walked+=d;previous=p.position();
        }
        if(!delivered){
            if(l.getEntity(Wayfarer.stableId(l,EscortMarch.FARM)) instanceof Wayfarer w)merchant=w.getId();
            if(l.getEntity(Wayfarer.stableId(l,EscortMarch.INN)) instanceof Wayfarer w)keeper=w.getId();
            var c=b.escorts.live(owner);
            if(c!=null){
                stage=c.stage;metres=c.metres;
                check(c.count()==0&&c.failed==0&&stage!=Stage.FIGHT&&stage!=Stage.DIRECT,"wrong delivery route");
                if(c.active()){
                    if(job==null)job=c.run;
                    check(job!=null&&job.equals(c.run)&&c.hp[MULE]>0,"mule or job lost");
                }else if(c.delivered!=0){
                    check(job!=null&&c.delivered==1&&c.last==Result.DELIVERED&&c.run==null&&
                            b.coins(owner)==12&&step==Step.PAID,"unearned silver");
                    delivered=true;
                    log("SADDLE_EARN start=6 pay=6 silver=12 job="+job);
                }
            }
        }
        var sale=SaddleYard.stock(l);
        var owned=b.mounts.owned(owner);
        if(owned==null){
            check(!bought&&!p.isPassenger()&&b.coins(owner)==(delivered?12:6),"unpaid ride or wrong purse");
            if(sale!=null){
                if(horse==null){horse=sale.getUUID();actor=sale.getId();stock=sale.position();}
                check(sale.getUUID().equals(horse)&&actor==sale.getId()&&!sale.isVehicle()&&
                        !sale.isTamed()&&!sale.isSaddled()&&!sale.canBeLeashed(p)&&!sale.shouldBeSaved(),
                        "unsold horse changed");
                if(step==Step.CANCEL)cancelled=true;
            }
            return;
        }
        check(owned.equals(horse)&&(step==Step.LAND||b.coins(owner)==0)&&sale==null&&delivered&&cancelled,
                "wrong deed, duplicate sale or incorrect payment");
        if(!(l.getEntity(owned) instanceof Horse h)){
            check(gate!=null&&!resumed,"purchased animal vanished");return;
        }
        check(h.isAlive()&&!h.isInWall()&&h.isTamed()&&h.isSaddled()&&owner.equals(h.getOwnerUUID()),
                "wrong horse, tack or owner");
        if(!bought){
            check(actor==h.getId()&&stock.distanceToSqr(h.position())<.04&&!p.isPassenger()&&
                    step==Step.SOLD,"sale replaced the horse or moved the customer onto it");
            if(bags!=null)bags.seed(p,b,h,save,scratch);
            bought=true;
        }
        if(bags!=null)bags.sample(p,b,h,gate!=null);
        if(land!=null){
            land.sample(p,b,h,gate!=null);
            if(step==Step.LAND)return;
        }
        if(gate!=null){
            check(parked!=null&&!p.isPassenger()&&!h.isVehicle()&&parked.distanceToSqr(h.position())<.25,
                    "horse moved or remounted on login");
            actor=h.getId();resumed=true;return;
        }
        if(p.isPassenger()){
            check(!down&&p.getVehicle()==h&&h.getControllingPassenger()==p&&h.getPassengers().size()==1,
                    "wrong controlled horse");
            riding=true;mountedTicks++;ridden=h.position().subtract(stock).horizontalDistance();
        }else if(riding){
            check(step==Step.DOWN||step==Step.PARK||step==Step.SAVE,"unexpected dismount");
            check(!h.isVehicle()&&p.distanceToSqr(h)<=25,"horse lost when dismounting");
            down=true;parked=h.position();
            // The morning caravan can send a patrol even while this player
            // is at the stables. If a dispatch is imminent, let it resolve
            // before comparing the full camp across save and login.
            var road=b.bridge.journey;
            var trip=road.trip();
            var watch=RoadCamp.get(l).patrol;
            boolean quiet=watch.done()&&(trip==null||road.finished()||
                    trip.plan().batch().equals(watch.batch())||
                    l.getGameTime()+160<trip.plan().departure()+trip.plan().intercept());
            if(quiet!=canCompareCamp&&step==Step.PARK)
                log("PARK_CAMP quiet="+quiet+" at="+l.getGameTime()+" sent="+watch.batch());
            canCompareCamp=quiet;
        }
    }

    private void next(){
        age=0;
        if(step==Step.SOLD&&bags==null&&land==null)step=Step.MOUNT;
        else if(step==Step.REJOIN&&land!=null)step=Step.LAND;
        else step=Step.values()[step.ordinal()+1];
    }
    boolean talk(Minecraft mc,int id){
        Entity who=mc.level.getEntity(id);
        if(!(who instanceof Wayfarer||who instanceof Horse)||!who.isAlive()||
                !walk.face(mc,who.getX(),who.getY()+1.17,who.getZ())||
                !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=who)return false;
        return mc.gameMode.interact(mc.player,who,InteractionHand.MAIN_HAND).consumesAction();
    }
    void press(Screen screen,Button b){
        check(b!=null&&b.active&&b.visible,"disabled action "+step);
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&x<screen.width&&y>=0&&y<screen.height&&screen.getChildAt(x,y).orElse(null)==b&&
                screen.mouseClicked(x,y,0),"covered action "+step);
        screen.mouseReleased(x,y,0);
    }
    private boolean frame(Minecraft mc,BiPredicate<Minecraft,String> capture,int i){
        var h=mc.level.getEntity(actor);
        return h instanceof Horse horse&&horse.isAlive()&&horse.getUUID().equals(this.horse)&&
                horse.isSaddled()&&walk.face(mc,h.getX(),h.getY()+1.12,h.getZ())&&capture.test(mc,SHOTS.get(i));
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))next();
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keyShift.setDown(false);
        if(step==Step.LAND)return land.ride(this,mc,horse,actor,capture);
        check(++age<2350,"saddle phase="+step+" stage="+stage+" at="+p.position()+" screen="+mc.screen);
        if(age%300==0)log("SADDLE_WAIT phase="+step+" stage="+stage+" at="+p.position()+" mounted="+p.isPassenger());
        var panel=mc.screen instanceof EscortClient.Panel ui?ui:null;
        var bill=mc.screen instanceof SaddleClient ui?ui:null;
        switch(step){
            case START->{if(age>20&&walk.go(mc,2.34,47.35,.35))next();}
            case ASK->{if(talk(mc,merchant))next();}
            case SIGN->{
                if(panel==null||age<8)break;
                check(panel.offer.place()==Place.FARM&&panel.offer.cash()==6,"wrong farm quote");
                press(panel,panel.button(Act.START,0));next();
            }
            case ROAD->{
                walk.follow(mc,metres,5.65,.48);
                if(stage==Stage.FORK){walk.stop(mc);next();}
            }
            case FORK->{
                if(mc.screen==null&&age%15==1)KeyMapping.click(EscortClient.PARTY.getKey());
                if(panel!=null&&age>12&&panel.offer.team().stage==Stage.FORK){
                    press(panel,panel.button(Act.WOODS,0));next();
                }
            }
            case WOODS->{
                walk.follow(mc,metres,5.5,.68);
                if(stage==Stage.ARRIVED){walk.stop(mc);next();}
            }
            case ARRIVE->{if(walk.go(mc,132.7,-.25,.46))next();}
            case TALK->{if(talk(mc,keeper))next();}
            case GIVE->{
                if(panel==null||age<8)break;
                check(panel.offer.place()==Place.SHELTER&&panel.offer.team().woods&&
                        panel.offer.team().pay()==6&&panel.offer.cash()==6,"wrong delivery");
                var button=panel.button(Act.GIVE,0);
                next();press(panel,button);
            }
            case PAID->{
                if(delivered&&panel!=null&&panel.offer.cash()==12&&capture.test(mc,SHOTS.get(0))){
                    panel.onClose();next();
                }
            }
            case RETURN->{
                if(p.getX()<77){next();break;}
                var path=EscortTrail.route(true);
                back=path.project(p.getX(),p.getZ(),back);
                var point=path.at(back-2.7);
                walk.go(mc,point.x(),point.z(),.35);
            }
            case CROSS->{if(walk.go(mc,.5,.5,.4))next();}
            case NORTH->{
                var h=mc.level.getEntity(actor);
                if(walk.go(mc,.5,h instanceof Horse?h.getZ():-115.5,.35)&&h instanceof Horse&&p.onGround())next();
            }
            case PREVIEW->{if(age>8&&talk(mc,actor))next();}
            case QUOTE->{
                if(bill!=null&&age>10&&capture.test(mc,SHOTS.get(1))){
                    check(bill.buy().active,"cannot afford 12 silver");bill.onClose();next();
                }
            }
            case CANCEL->{
                if(cancelled&&age>12&&mc.screen==null&&talk(mc,actor)){
                    log("SADDLE_CANCEL silver=12 horse="+horse);next();
                }
            }
            case CONFIRM->{if(bill!=null&&age>10){next();press(bill,bill.buy());}}
            case SOLD->{if(bought&&age>10&&frame(mc,capture,2))next();}
            case LOAD,UNLOAD->{
                if(land!=null){
                    if(land.accept(this,mc,horse,actor,capture))next();
                }else if(mc.screen==null){
                    mc.options.keyShift.setDown(true);
                    if(age%20==8&&p.isShiftKeyDown()&&p.getMainHandItem().isEmpty())talk(mc,actor);
                }else if(bags.exchange(this,mc,horse,actor,step==Step.LOAD,capture)){
                    if(step==Step.UNLOAD)return true;
                    next();
                }
            }
            case MOUNT->{
                if(p.getVehicle() instanceof Horse&&riding){camera=mc.options.getCameraType();next();}
                else if(age%20==1&&!p.isPassenger())talk(mc,actor);
            }
            case ROAD_OUT->{if(p.getZ()<=-126)next();else walk.go(mc,.5,-129,.5);}
            case RIDE->{if(p.getZ()<=-152)next();else walk.go(mc,.5,-160,.5);}
            case STOP->{
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                if(age>=18&&capture.test(mc,SHOTS.get(3))){mc.options.setCameraType(camera);next();}
            }
            case DOWN->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(p.onGround()&&down)next();
            }
            case PARK->{
                if(age>=26&&canCompareCamp&&frame(mc,capture,4)){
                    reload=AtlasSmokeFreeMarchSave.atStable(mc,save,scratch,seed,horse);next();
                }
            }
            case SAVE->throw new IllegalStateException("unexpected save tick");
            case REJOIN->{
                if(resumed&&age>22&&frame(mc,capture,5)){
                    if(bags==null&&land==null)return true;
                    next();
                }
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        var c=b.escorts.live(owner);
        var owned=l.getEntitiesOfClass(Horse.class,p.getBoundingBox().inflate(55),
                h->h.isAlive()&&owner.equals(h.getOwnerUUID()));
        check(step==(land!=null?Step.LAND:bags==null?Step.REJOIN:Step.UNLOAD)&&resumed&&reload.done()&&job!=null&&c!=null&&c.count()==0&&
                c.delivered==1&&c.last==Result.DELIVERED&&c.failed==0&&c.run==null&&
                walked>395&&cancelled&&bought&&riding&&down&&ridden>=30&&mountedTicks>35&&
                owned.size()==1&&horse.equals(owned.get(0).getUUID())&&horse.equals(b.mounts.owned(owner))&&
                SaddleYard.stock(l)==null&&b.coins(owner)==(land==null?0:land.finalSilver())&&!p.isPassenger()&&p.onGround()&&
                p.getInventory().isEmpty(),"incomplete saddle journey walked="+walked+" ridden="+ridden);
        if(land!=null){land.verify(p,b,owned.get(0));return;}
        if(bags!=null)bags.verify(p,b,horse);
        log((bags==null?"REGIONAL_SADDLE_OK":"REGIONAL_SADDLEBAGS_OK")+
                " deliveries=1 cost=12 silver=0 riding=true dismounted=true same=true rejoin=true "+
                "walked="+walked+" ridden="+ridden+" ticks="+mountedTicks+" horse="+horse);
    }
}
