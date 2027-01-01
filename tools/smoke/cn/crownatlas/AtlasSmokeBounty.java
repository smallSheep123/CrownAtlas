package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.GreenBounty.Status.*;

/** A fresh walk, not a save fixture. Reuse the solo sentry fight through the
 * last actual kill. Leave its salvage at the fire to isolate the cash reward. */
final class AtlasSmokeBounty implements AtlasSmokeRegional {
    private enum Step { CROSS,EAST,LANE,ENTER,TALK,ASK,READ,REASK,SIGN,SIGNED,OUT,NORTH,WEST,
        FIELD,CHECK,ROAD,FIRE,RETURN,CLAIM,RECEIPT,SAVE,AGAIN,FINISH }
    private static final List<String> SHOTS=List.of("regional_bounty_offer","regional_bounty_taken",
            "regional_picket_armed","regional_picket_watch","regional_picket_fight","regional_bounty_clear",
            "regional_bounty_ready","regional_bounty_paid","regional_bounty_again");
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokePicket picket;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner,official;
    private final GreenBounty.Band band;
    private AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.CROSS;
    private volatile boolean declined,signed,cleared,paid;
    private CompoundTag receipt;
    private Vec3 last;
    private double walked;
    private int age,landed,visits;

    AtlasSmokeBounty(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        var l=p.serverLevel();
        owner=p.getUUID();official=Wayfarer.stableId(l,GreenReeve.ID);
        var camp=RoadCamp.get(l);
        band=camp.band();last=p.position();
        check(band.raised()==0&&GreenBounty.status(VoyageBook.get(l),camp,owner)==OPEN&&
                camp.strike()==null&&GreenBounty.PAY==3,"expected fresh unpaid east post");
        picket=new AtlasSmokePicket(p);
    }
    @Override public List<String> frames(){return SHOTS;}
    private boolean speaking(ServerPlayer p){
        return p.serverLevel().getEntity(official) instanceof Wayfarer w&&w.isAlive()&&
                w.speakingTo(p)&&p.distanceToSqr(w)<25&&p.hasLineOfSight(w);
    }
    private CompoundTag ticket(VoyageBook b){
        var tags=new CompoundTag();
        b.bounty.wrap(tags);
        return tags.getCompound("greenBounty");
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(phase==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        var camp=RoadCamp.get(l);
        var status=GreenBounty.status(b,camp,owner);
        long cash=b.coins(owner);
        var c=b.escorts.live(owner);
        double stride=last.subtract(p.position()).horizontalDistance();
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !b.locked()&&l.getDayTime()==l.getGameTime()&&p.isAlive()&&!p.getAbilities().mayfly&&
                !p.isPassenger()&&!p.isInWall()&&stride<3&&band.equals(camp.band())&&
                (c==null||!c.active()&&c.run==null&&c.count()==0&&c.delivered==0&&c.recovered.isEmpty()),
                "changed camp, transport or company at "+p.position()+" from "+last);
        walked+=stride;last=p.position();
        if(!signed){
            check(cash==6&&p.getInventory().isEmpty()&&camp.count()==3&&camp.strike()==null,
                    "purchase or battle before signing");
            if(phase==Step.REASK&&speaking(p)&&status==OPEN&&!declined){
                check(ticket(b).isEmpty(),"inquiry signed a ticket");
                declined=true;
                log("BOUNTY_DECLINE state=OPEN silver=6 signed=false");
            }
            if(status==TAKEN){
                check(phase==Step.SIGNED&&declined&&speaking(p),"unrequested signature");
                signed=true;
                log("BOUNTY_SIGN reeve="+official+" clock=natural silver=6");
            }else check(status==OPEN,"offer changed before signing "+status);
        }
        if(!cleared){
            picket.sample(p);
            if(!signed)return;
            check(status==(camp.count()==0?READY:TAKEN),"unearned or missing bounty "+status);
            if(phase!=Step.CHECK)return;
            landed=picket.finishBounty(p);
            var row=ticket(b);
            check(status==READY&&cash==0&&camp.strike()!=null&&camp.strike().equals(row.getUUID("strike"))&&
                    band.site().equals(row.getUUID("site"))&&owner.equals(row.getUUID("owner"))&&
                    row.getLong("signed")<=row.getLong("hit")&&row.getLong("hit")<=row.getLong("cleared")&&
                    camp.clearedAt(row.getLong("cleared"))&&row.getLong("paid")==-1,"incorrect first hit or early award");
            cleared=true;
            log("BOUNTY_CLEAR hits="+landed+" silver=0 left=0 salvage=false strike="+camp.strike());
        }
        check(camp.count()==0&&p.getInventory().countItem(Items.IRON_SWORD)==1&&
                p.getOffhandItem().is(Items.SHIELD)&&p.getInventory().countItem(Items.BOW)==0,
                "changed kit or post on way home");
        if(!paid&&status==PAID){
            check(phase==Step.RECEIPT&&speaking(p)&&cash==3,"not personally collected at the reeve");
            receipt=ticket(b);
            check(receipt.getLong("paid")>receipt.getLong("cleared")&&
                    camp.strike().equals(receipt.getUUID("strike")),"mismatched payment receipt");
            paid=true;
            log("BOUNTY_PAID reeve="+official+" silver=3 strike="+camp.strike());
        }
        check(status==(paid?PAID:READY)&&cash==(paid?3:0),"missing or duplicate award "+status+" cash="+cash);
    }
    private void move(Step to){age=0;step=to;}
    private void go(Minecraft mc,double x,double z,Step to){
        if(walk.go(mc,x,z,.34)&&mc.player.onGround())move(to);
        else if(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround())
            mc.options.keyJump.setDown(true);
    }
    private void speak(Minecraft mc,BiPredicate<Minecraft,String> photo){
        Wayfarer w=null;
        for(var e:mc.level.entitiesForRendering())
            if(e instanceof Wayfarer actor&&official.equals(actor.getUUID())){w=actor;break;}
        if(step==Step.TALK){
            if(w==null||!walk.face(mc,w.getX(),w.getY()+1.3,w.getZ())||!mc.player.hasLineOfSight(w)||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return;
            check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"reeve refused");
            visits++;move(Step.ASK);return;
        }
        if(age<10||!(mc.screen instanceof TravellerClient.Conversation ui))return;
        boolean menu=step==Step.ASK||step==Step.REASK;
        check(w!=null&&ui.talkingTo(w)&&ui.reevePage()==(menu?0:5),"wrong speaker or page "+step);
        var state=ui.reeveBountyStatus();
        switch(step){
            case ASK,REASK->{
                if(step==Step.REASK&&!declined)return;
                press(ui,ui.reeveBounty());
                move(paid?Step.AGAIN:cleared?Step.CLAIM:declined?Step.SIGN:Step.READ);
            }
            case READ,SIGN->{
                if(state==null)return;
                check(state==OPEN&&ui.reeveAccept()!=null&&ui.reevePay()==null,"wrong initial offer "+state);
                if(step==Step.READ){
                    if(photo.test(mc,SHOTS.get(0))){press(ui,ui.reeveBack());move(Step.REASK);}
                }else{move(Step.SIGNED);press(ui,ui.reeveAccept());}
            }
            case SIGNED->{
                if(!signed||state!=TAKEN)return;
                check(ui.reeveAccept()==null&&ui.reevePay()==null,"second signature available");
                if(photo.test(mc,SHOTS.get(1))){ui.onClose();move(Step.OUT);}
            }
            case CLAIM->{
                if(state==null)return;
                check(state==READY&&ui.reeveAccept()==null&&ui.reevePay()!=null,"earned quote missing "+state);
                if(photo.test(mc,SHOTS.get(6))){move(Step.RECEIPT);press(ui,ui.reevePay());}
            }
            case RECEIPT,AGAIN->{
                if(!paid||state==null)return;
                check(state==PAID&&ui.reeveAccept()==null&&ui.reevePay()==null,"second reward available "+state);
                if(photo.test(mc,SHOTS.get(step==Step.RECEIPT?7:8))){
                    ui.onClose();move(step==Step.RECEIPT?Step.OUT:Step.FINISH);
                }
            }
            default->throw new IllegalStateException("unknown bounty step "+step);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.SAVE&&reload!=null){
            if(reload.rejoin(mc))move(Step.LANE);
            return false;
        }
        if(step==Step.FIELD){
            picket.drive(mc,photo);
            if(picket.beforeSalvage())move(Step.CHECK);
            return false;
        }
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyDown.setDown(false);
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(++age>1050)throw new IllegalStateException("bounty "+step+" feet="+mc.player.position()+" menu="+mc.screen);
        switch(step){
            case CROSS->go(mc,.5,33.5,Step.EAST);
            case EAST->go(mc,33.5,33.5,Step.LANE);
            case LANE->go(mc,33.5,48.5,Step.ENTER);
            case ENTER->go(mc,15.5,48.5,Step.TALK);
            case OUT->go(mc,33.5,48.5,Step.NORTH);
            case NORTH->go(mc,33.5,33.5,paid?Step.SAVE:Step.WEST);
            case WEST->go(mc,.5,33.5,Step.FIELD);
            case CHECK->{if(cleared)move(Step.ROAD);}
            case ROAD->go(mc,96.5,1.5,Step.FIRE);
            case FIRE->{
                if(age>14&&walk.face(mc,96.5,85.95,12.5)&&!RoadCampVisual.burning()&&photo.test(mc,SHOTS.get(5)))
                    move(Step.RETURN);
            }
            case RETURN->go(mc,.5,.5,Step.CROSS);
            // Save outside the grain store so its keeper can resume a normal shift out of sight.
            case SAVE->{if(age>12&&mc.screen==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);}
            case FINISH->{return age>18&&mc.screen==null;}
            default->speak(mc,photo);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        var camp=RoadCamp.get(l);
        check(step==Step.FINISH&&visits==3&&declined&&signed&&cleared&&paid&&reload.done()&&
                receipt.equals(ticket(b))&&band.equals(camp.band())&&receipt.getUUID("strike").equals(camp.strike())&&
                !speaking(p)&&GreenBounty.status(b,camp,owner)==PAID&&GreenBounty.quote(b,camp,owner)==null&&
                b.coins(owner)==3&&walked>420,"missing receipt, return trip or second claim blocked");
        log("REGIONAL_BOUNTY_OK fixture=false visits=3 enemies=3 hits="+landed+
                " silver=6/2/0/3 rejoin=true repeat=false walked="+walked);
    }
}
