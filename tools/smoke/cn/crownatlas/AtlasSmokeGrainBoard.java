package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.BridgeConsignment.Stage.*;
import static cn.crownatlas.EscortLedger.*;

/** Watch the first loaded mule leave, let the picket decide its fate, and
 * buy supplies at the actual counter the next day. No personal contract,
 * delivery, combat or inventory fixture. Only the marked QA sky advances. */
final class AtlasSmokeGrainBoard implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_grain_depart","regional_grain_today",
            "regional_grain_tomorrow","regional_grain_bought");
    private enum Step { NORTH,VERGE,WAIT,DEPART,WATCH,POST,ASK,TODAY,SAVE,DAWN,REOPEN,TOMORROW,BUY,END }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner,farmer;
    private volatile Step step=Step.NORTH;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile int actor=-1,mule=-1,martin=-1;
    private volatile long progress;
    private volatile BridgeConsignment.Stage phase;
    private volatile boolean settled,dawn,bought;
    private UUID batch;
    private Vec3 feet;
    private long deadline,prior;
    private int outbound,inbound,age;
    private boolean pending,departed,today,tomorrow;

    AtlasSmokeGrainBoard(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();farmer=Wayfarer.stableId(p.serverLevel(),EscortMarch.FARM);
        this.save=save;this.scratch=scratch;this.seed=seed;feet=p.position();
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getInventory().isEmpty()&&
                p.serverLevel().getDayTime()==1500,"not a fresh grain survey");
    }
    @Override public List<String> frames(){return SHOTS;}

    private void sunrise(ServerPlayer p){
        var l=p.serverLevel();var s=l.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&s.isSingleplayerOwner(p.getGameProfile())&&
                s.getPlayerCount()==1&&l==s.overworld()&&l.getSeed()==seed&&RoadCamp.single(l)&&
                scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                save.getFileName().toString().equals(scratch)&&s.getWorldData().getLevelName().equals(scratch)&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                today&&settled&&reload!=null&&reload.done()&&!dawn&&l.getDayTime()<24000,"unsafe grain clock");
        l.setDayTime(25500);
        log("GRAIN_CLOCK localQA=true time=25500 tick="+l.getGameTime());
        dawn=true;
    }
    private void purse(VoyageBook b){
        var e=b.escorts;var c=e.live(owner);
        check(e.today==0&&e.pending==0&&!e.active(owner)&&!b.march.free.travelling(owner),
                "public grain altered private supply or party");
        if(c==null){
            check(!bought&&e.people.isEmpty()&&e.revision==0&&b.coins(owner)==6,"unearned personal receipt");
            return;
        }
        check(dawn&&(step==Step.BUY||step==Step.END)&&e.people.size()==1&&e.revision==1&&
                c.revision==1&&c.stage==Stage.HOME&&c.last==Result.NONE&&c.run==null&&
                c.count()==0&&c.dead==0&&c.failed==0&&c.delivered==0&&c.recovered.isEmpty()&&
                c.food==PROVISIONS&&b.coins(owner)==3,"not a single three-silver purchase");
        if(!bought)log("GRAIN_BUY cost=3 silver=3 food="+c.food+" receipts=0");
        bought=true;
    }
    private void shipment(ServerPlayer p,BridgeRoad road){
        var journey=road.journey;var trip=journey.trip();var l=p.serverLevel();
        if(trip==null){check(batch==null,"first grain shipment vanished");return;}
        if(batch==null)batch=trip.plan().batch();
        check(batch.equals(trip.plan().batch())&&!trip.plan().woods()&&!owner.equals(trip.plan().owner())&&
                !journey.robbed()&&trip.sold()==0&&trip.ledger().revision()==1&&
                trip.ledger().destination().equals(trip.snapshot().opening().destination())&&
                trip.ledger().cart().units()+trip.stolen()==4,"wrong batch, player theft or destination sale");
        long at=trip.progress();
        switch(trip.stage()){
            case ROAD->{
                check(deadline==0&&at>=prior&&trip.stolen()==0,"premature loss");
                var w=road.party.merchant();var m=road.party.mule();
                if(at>prior&&w!=null&&m!=null&&at<130&&trip.side()==BridgeConsignment.Side.SCENE){
                    check(!w.busy()&&w.identity().equals("bridge/"+batch+"/merchant")&&m.handler()==w.getId()&&
                            w.hauling()&&m.grain()&&w.distanceToSqr(m)<16,"departure has no matching loaded pair");
                    actor=w.getId();mule=m.getId();outbound++;
                }
            }
            case INTERCEPTED->{
                check(at==trip.plan().intercept()&&trip.stolen()==0&&RoadCamp.get(l).count()>=2,
                        "wrong picket or already raided");
                if(deadline==0){
                    deadline=journey.deadline();
                    check(outbound>0&&deadline-trip.time()==BridgeJourney.WAIT,"no rescue window");
                    log("GRAIN_INTERCEPT batch="+batch+" stop="+at+" deadline="+deadline);
                }
                check(journey.deadline()==deadline,"repeated deadline");
            }
            case RETURNING->{
                check(deadline>0&&trip.time()>=deadline&&journey.deadline()==0&&at<=prior&&trip.stolen()==2,
                        "early or unearned retreat");
                if(at<prior)inbound++;
            }
            case RETREATED->{
                check(inbound>0&&at==0&&journey.finished()&&trip.stolen()==2&&trip.ledger().cart().units()==2,
                        "no completed return");
                if(!settled)log("GRAIN_RETREAT sold=0 lost=2 returned=2 batch="+batch+" steps="+inbound);
                settled=true;
            }
            default->throw new IllegalStateException("unexpected grain result "+trip.stage());
        }
        prior=progress=at;
        phase=trip.stage();
    }
    @Override public void sample(ServerPlayer p){
        var gate=reload;
        if(gate!=null&&!gate.done()||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&!p.getAbilities().mayfly&&
                p.getInventory().isEmpty()&&!b.locked()&&p.position().subtract(feet).horizontalDistance()<1.2,
                "unsafe grain observer "+p.position());
        feet=p.position();purse(b);
        if(l.getEntity(farmer) instanceof Wayfarer w)martin=w.getId();
        if(!dawn)shipment(p,b.bridge);
        if(!settled)return;
        var board=b.bridge.journey;long time=l.getDayTime();
        check(board.quote(time,b.escorts.quote(time))==(dawn?3:2)&&
                board.tomorrow(time,b.escorts.tomorrow(time))==(dawn?2:3),"grain price moved on wrong day");
        if(step==Step.DAWN&&!dawn)sunrise(p);
    }

    private static boolean key(Component text,String id){
        return text!=null&&text.getContents() instanceof TranslatableContents t&&id.equals(t.getKey())&&
                I18n.exists(id)&&!text.getString().isBlank();
    }
    private boolean ask(Minecraft mc){
        if(!(mc.level.getEntity(martin) instanceof Wayfarer w)||!farmer.equals(w.getUUID())||
                !walk.face(mc,w.getX(),w.getY()+1.22,w.getZ())||
                !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return false;
        return mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction();
    }
    private void offer(EscortClient.Panel panel,int price,boolean paid){
        var v=panel.offer;var c=v.team();
        var b=panel.button(Act.FOOD,0);
        check(v.place()==Place.FARM&&v.npc().equals(farmer)&&v.actor()==martin&&v.cost()==price&&
                v.tomorrow()==5-price&&v.day()==(price==2?0:1)&&v.cash()==(paid?3:6)&&
                c.stage==Stage.HOME&&c.last==Result.NONE&&c.count()==0&&c.food==(paid?PROVISIONS:0)&&
                b!=null&&b.active&&b.visible&&b.getMessage().getString().equals(EscortWire.msg("quote",price).getString()),
                "invalid counter price or private company");
    }
    private void buy(EscortClient.Panel panel){
        var b=panel.button(Act.FOOD,0);
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&x<panel.width&&y>=0&&y<panel.height&&panel.getChildAt(x,y).orElse(null)==b&&
                panel.mouseClicked(x,y,0),"covered grain button");
        panel.mouseReleased(x,y,0);
    }
    private void next(){step=Step.values()[step.ordinal()+1];age=0;}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))next();
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;walk.stop(mc);
        var panel=mc.screen instanceof EscortClient.Panel ui?ui:null;
        if(++age%300==0){
            String status="step="+step+" stage="+phase+" progress="+progress+" viewer="+p.position()+" screen="+mc.screen;
            log("GRAIN_WAIT "+status);
            check(age<(step==Step.WATCH?6400:step==Step.WAIT?2200:1100),status);
        }
        switch(step){
            case NORTH->{if(walk.go(mc,.5,36.5,.3))next();}
            case VERGE->{if(walk.go(mc,2.65,36.5,.25)&&p.onGround())next();}
            case WAIT->{
                if(walk.face(mc,p.getX(),p.getEyeY(),.5)&&progress>5&&actor>0&&mule>0)next();
            }
            case DEPART->{
                if(!pending){
                    if(!(mc.level.getEntity(actor) instanceof Wayfarer w)||!(mc.level.getEntity(mule) instanceof PackMule m)||
                            !walk.face(mc,(w.getX()+m.getX())*.5,w.getY()+1.2,(w.getZ()+m.getZ())*.5))break;
                    check(p.getX()>2&&p.hasLineOfSight(w)&&p.hasLineOfSight(m)&&w.hauling()&&m.grain()&&
                            m.handler()==actor&&w.activity()==Wayfarer.Activity.WALK,"missing view of loaded pair");
                    log("GRAIN_DEPART actor="+actor+" mule="+mule+" player="+p.position()+" at="+w.position());
                }
                pending=!capture.test(mc,SHOTS.get(0));
                if(!pending){departed=true;next();}
            }
            case WATCH->{
                // Watch the verge, well off the shared centreline in both directions.
                walk.face(mc,p.getX(),p.getEyeY(),.5);
                if(settled)next();
            }
            case POST->{if(walk.go(mc,2.62,46.84,.26)&&p.onGround())next();}
            case ASK->{if(age>7&&ask(mc))next();}
            case TODAY->{
                if(panel==null||age<12)break;
                offer(panel,2,false);
                check(key(panel.offer.message(),"journey.crownatlas.bridge.lostFew"),"missing return report");
                if(capture.test(mc,SHOTS.get(1))){
                    log("GRAIN_TODAY cost=2 tomorrow=3 notice="+panel.offer.message().getString());
                    today=true;panel.onClose();
                    reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.GRAIN);
                    next();
                }
            }
            case DAWN->{if(dawn&&age>12&&p.onGround())next();}
            case REOPEN->{if(ask(mc))next();}
            case TOMORROW->{
                if(panel==null||age<12)break;
                offer(panel,3,false);
                if(capture.test(mc,SHOTS.get(2))){
                    tomorrow=true;next();buy(panel);
                }
            }
            case BUY->{
                if(panel==null||!bought||panel.offer.cash()!=3||age<12)break;
                offer(panel,3,true);
                check(key(panel.offer.message(),"journey.crownatlas.roadJob.supplied"),"missing supply notice");
                if(capture.test(mc,SHOTS.get(3))){panel.onClose();next();}
            }
            case END->{return age>8&&mc.screen==null;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        purse(b);
        check(step==Step.END&&departed&&settled&&today&&tomorrow&&dawn&&reload.done()&&bought&&
                b.escorts.live(owner)!=null&&RoadCamp.get(p.serverLevel()).count()>=2,"incomplete grain board");
        log("REGIONAL_GRAIN_OK intercepted=true retreated=true sold=0 lost=2 returned=2 today=2 tomorrow=3 "+
                "rejoin=true silver=3 food=3 receipts=0 batch="+batch);
    }
}
