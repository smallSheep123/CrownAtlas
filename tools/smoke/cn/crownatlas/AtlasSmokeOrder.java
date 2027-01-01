package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.GrainOrders.Stage.*;

/** A real commission wraps the entire unmodified regional_iron trip. The
 * rider must still earn the horse, rejoin carrying grain and return with
 * exactly seven silver before walking back to the reeve for payment. */
final class AtlasSmokeOrder implements AtlasSmokeRegional {
    private enum Step { CROSS,EAST,LANE,ENTER,TALK,ASK,READ,REASK,SIGN,SIGNED,
        OUT,NORTH,WEST,HOME,TRADE,HANDOVER,CLAIM,RECEIPT,AGAIN,CHECK,FINISH }
    private static final List<String> FIRST=List.of("regional_order_offer","regional_order_signed");
    private static final List<String> LAST=List.of("regional_order_ready","regional_order_paid","regional_order_again");
    private final AtlasSmokeSaddle trip;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner,official;
    private final Thread original;
    private volatile Step step=Step.CROSS;
    private volatile boolean declined,signed,settled,returned;
    private volatile int progress;
    private long bonus;
    private boolean loggedIn;
    private int age;
    private UUID horse;
    private Vec3 last;
    private double walked;

    AtlasSmokeOrder(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();official=Wayfarer.stableId(p.serverLevel(),GreenReeve.ID);
        original=p.serverLevel().getServer().getRunningThread();
        last=p.position();
        trip=new AtlasSmokeSaddle(p,save,scratch,seed,new AtlasSmokeLandTrade(true));
        var b=VoyageBook.get(p.serverLevel());
        check(b.orders.view(owner).stage()==OPEN&&b.orders.view(owner).done()==0&&
                b.land.delivered()==0&&b.land.supplied()==0,"unexpected commission at spawn");
    }
    @Override public List<String> frames(){
        var all=new ArrayList<>(FIRST);
        all.addAll(trip.frames());all.addAll(LAST);
        return List.copyOf(all);
    }
    private boolean speaking(ServerPlayer p){
        return p.serverLevel().getEntity(official) instanceof Wayfarer w&&w.isAlive()&&
                w.speakingTo(p)&&p.distanceToSqr(w)<25&&p.hasLineOfSight(w);
    }
    @Override public void sample(ServerPlayer p){
        if(p.isRemoved())return;
        var phase=step;
        var level=p.serverLevel();
        var b=VoyageBook.get(level);
        var order=b.orders.view(owner);
        var company=b.escorts.live(owner);
        int escort=company==null?0:company.delivered;
        long freight=b.land.delivered();
        check(!b.locked()&&owner.equals(p.getUUID())&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.getInventory().isEmpty()&&escort<=1&&freight<=escort&&order.done()==escort+freight,
                "order and real handovers disagree "+order+" escorts="+escort+" freight="+freight);
        if(!signed&&order.stage()==ACTIVE){
            check(phase==Step.SIGNED&&declined&&speaking(p)&&order.bonus()>0&&order.done()==0&&b.coins(owner)==6,
                    "unexpected commission signature "+order);
            bonus=order.bonus();signed=true;
            log("ORDER_SIGN declined=true bonus="+bonus+" silver=6");
        }
        if(!settled&&order.stage()==PAID){
            check(phase==Step.RECEIPT&&returned&&speaking(p)&&order.done()==2&&b.coins(owner)==7+bonus,
                    "unexpected commission payment "+order);
            settled=true;
        }
        var expected=!signed?OPEN:settled?PAID:freight==1?READY:ACTIVE;
        check(order.stage()==expected&&(!signed||order.bonus()==bonus),"changed commission "+order+" expected="+expected);
        if(phase==Step.TRADE){
            trip.sample(p);
            if(progress!=order.done()){
                check(progress+1==order.done()&&(progress==0?b.coins(owner)==12:loggedIn&&b.coins(owner)==4),
                        "incorrect ordinary payment or progress "+order);
                progress++;
                log("ORDER_LOAD done="+progress+" escort="+escort+" freight="+freight+" silver="+b.coins(owner));
            }
            if(!loggedIn&&level.getServer().getRunningThread()!=original){
                var mount=b.mounts.owned(owner);
                check(progress==1&&b.coins(owner)==0&&mount!=null&&b.land.carryingFeed(mount),"order lost on rejoin");
                loggedIn=true;
                log("ORDER_REJOIN done=1 bonus="+bonus+" horse="+mount);
            }
            return;
        }
        if(phase==Step.HANDOVER&&!returned){
            trip.verify(p);
            check(loggedIn&&progress==2&&order.stage()==READY&&b.coins(owner)==7,"missing unpaid commission");
            horse=b.mounts.owned(owner);last=p.position();returned=true;
        }
        double stride=last.subtract(p.position()).horizontalDistance();
        check(stride<1.3&&!p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWaterOrBubble()&&
                !p.isInWall()&&GreenReeve.daytime(level.getDayTime()),"invalid commission walk "+last+" -> "+p.position());
        walked+=stride;last=p.position();
        if(!returned){
            check(b.coins(owner)==6&&company==null&&b.mounts.owned(owner)==null&&freight==0&&b.land.supplied()==0,
                    "changed original account before the journey");
            if(phase==Step.REASK&&order.stage()==OPEN&&speaking(p))declined=true;
        }else check(horse.equals(b.mounts.owned(owner))&&b.land.count(horse)==0&&b.land.supplied()==1&&
                b.coins(owner)==(settled?7+bonus:7),"unexplained change on return");
    }

    private void move(Step to){age=0;step=to;}
    private void go(Minecraft mc,double x,double z,Step next){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())move(next);
        else if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
    }
    private Wayfarer official(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())
            if(e instanceof Wayfarer w&&official.equals(w.getUUID()))return w;
        return null;
    }
    private void speak(Minecraft mc,BiPredicate<Minecraft,String> photo){
        var w=official(mc);
        if(step==Step.TALK){
            if(w==null||!walk.face(mc,w.getX(),w.getY()+1.3,w.getZ())||!mc.player.hasLineOfSight(w)||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return;
            check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"reeve refused");
            move(Step.ASK);return;
        }
        if(age<10||!(mc.screen instanceof TravellerClient.Conversation ui))return;
        boolean menu=step==Step.ASK||step==Step.REASK||step==Step.AGAIN;
        check(w!=null&&ui.talkingTo(w)&&ui.reevePage()==(menu?0:3),"wrong commission page "+step);
        switch(step){
            case ASK,REASK,AGAIN->{
                if(step==Step.REASK&&!declined)return;
                press(ui,ui.reeveWork());
                move(step==Step.AGAIN?Step.CHECK:step==Step.REASK?Step.SIGN:returned?Step.CLAIM:Step.READ);
            }
            case READ,SIGN->{
                if(ui.reeveOrderStage()!=OPEN||ui.reeveSign()==null||!ui.reeveSign().active)return;
                if(step==Step.READ){
                    if(photo.test(mc,FIRST.get(0))){press(ui,ui.reeveBack());move(Step.REASK);}
                }else{move(Step.SIGNED);press(ui,ui.reeveSign());}
            }
            case SIGNED->{
                if(signed&&ui.reeveOrderStage()==ACTIVE&&photo.test(mc,FIRST.get(1))){
                    ui.onClose();move(Step.OUT);
                }
            }
            case CLAIM->{
                if(ui.reeveOrderStage()!=READY||ui.reeveClaim()==null||!ui.reeveClaim().active)return;
                if(photo.test(mc,LAST.get(0))){move(Step.RECEIPT);press(ui,ui.reeveClaim());}
            }
            case RECEIPT,CHECK->{
                if(!settled||ui.reeveOrderStage()!=PAID)return;
                check(ui.reeveClaim()==null||!ui.reeveClaim().active,"second commission payment offered");
                if(!photo.test(mc,LAST.get(step==Step.RECEIPT?1:2)))return;
                if(step==Step.RECEIPT){press(ui,ui.reeveBack());move(Step.AGAIN);}
                else{ui.onClose();move(Step.FINISH);}
            }
            default->throw new IllegalStateException("unexpected commission page "+step);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.TRADE){
            if(trip.drive(mc,photo))move(Step.HANDOVER);
            return false;
        }
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        check(++age<1050,"order timeout "+step+" at="+mc.player.position()+" menu="+mc.screen+" progress="+progress);
        switch(step){
            case CROSS->go(mc,.5,33.5,Step.EAST);
            case EAST->go(mc,33.5,33.5,Step.LANE);
            case LANE->go(mc,33.5,48.5,Step.ENTER);
            case ENTER->go(mc,15.5,48.5,Step.TALK);
            case OUT->go(mc,33.5,48.5,Step.NORTH);
            case NORTH->go(mc,33.5,33.5,Step.WEST);
            case WEST->go(mc,.5,33.5,Step.HOME);
            case HOME->go(mc,.5,64.5,Step.TRADE);
            case HANDOVER->{if(returned)move(Step.CROSS);}
            case FINISH->{return age>15&&mc.screen==null;}
            default->speak(mc,photo);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        var order=b.orders.view(owner);
        check(step==Step.FINISH&&declined&&signed&&loggedIn&&returned&&settled&&!speaking(p)&&
                order.stage()==PAID&&order.done()==2&&order.bonus()==bonus&&b.coins(owner)==7+bonus&&
                walked>385&&p.getInventory().isEmpty()&&horse.equals(b.mounts.owned(owner)),"incomplete commission");
        log("REGIONAL_ORDER_OK fixture=false escort=1 freight=1 rejoin=true repeat=false before=7 bonus="+
                bonus+" silver="+b.coins(owner)+" walked="+walked+" horse="+horse);
    }
}
