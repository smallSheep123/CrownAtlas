package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.BirchWorks.Act.*;

/**
 * The whole six-silver estate run precedes this opt-in test. Start after
 * today's departure window, skip to morning, then wait for a real dispatch
 * and its ordinary rescue window. The relief route also observes the next
 * morning's market and subsequent dispatch after a real reload. No account,
 * guards, convoy, stock, horse, equipment or server tick are injected.
 */
final class AtlasSmokeBirchOffice implements AtlasSmokeRegional {
    private static final long AFTERNOON=9200,DAWN=25500,MARKET=49500;
    private static final List<String> EXTRA=List.of("regional_office_offer","regional_office_take",
            "regional_office_confirm","regional_office_ready","regional_office_rejoin",
            "regional_office_leave","regional_office_used");
    private static final List<String> RELIEF=List.of("regional_birch_aid_offer","regional_birch_aid_take",
            "regional_birch_aid_return","regional_birch_aid_confirm","regional_birch_aid_paid","regional_birch_aid_rejoin",
            "regional_birch_aid_leave","regional_birch_aid_market");
    private enum Step {ESTATE,HANDOVER,ASK,CHAT,DESK,OFFER,SERVING,CONFIRM,CANCELLED,YES,READY,BACK,SAVE,
        ASK_AGAIN,CHAT_AGAIN,DESK_AGAIN,REJOIN,LEFT,WAIT,ASK_RESULT,CHAT_RESULT,DESK_RESULT,USED,DONE,
        WAIT_RETURN,ASK_RETURN,CHAT_RETURN,DESK_RETURN,BID}
    private final boolean relief;
    private final List<String> shots;
    private final BirchWorks.Act order;
    private volatile boolean rerouted;
    private UUID following;
    private long marketTick=-1;
    private final UUID owner,smith;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeEstate estate;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.ESTATE;
    private volatile boolean handed,delivered;
    private UUID horse,batch;
    private long silver,supply,token,started=-1,deadline=-1;
    private Vec3 counter;
    private boolean covered;
    private int age;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeBirchOffice(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,false);
    }
    AtlasSmokeBirchOffice(ServerPlayer p,Path save,String scratch,long seed,boolean relief){
        this.relief=relief;shots=relief?RELIEF:EXTRA;order=relief?RELIEVE:FIT;
        this.save=save.toAbsolutePath().normalize();this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();smith=Wayfarer.stableId(p.serverLevel(),HouseholdPlan.SMITH);
        estate=new AtlasSmokeEstate(p,save,scratch,seed);
        check(p.serverLevel().getDayTime()==AFTERNOON&&VoyageBook.get(p.serverLevel()).bridge.journey.trip()==null,
                "expected a new afternoon world without a departed wagon");
    }

    @Override public List<String> frames(){
        var all=new ArrayList<>(estate.frames());all.addAll(shots);return List.copyOf(all);
    }
    boolean relief(){return relief;}
    private void state(BirchWorks.View v,long cash,long revision){
        boolean market=relief&&revision==5;
        check(v.revision()==revision&&owner.equals(v.owner())&&v.mode()==BirchWorks.Mode.TOOLS&&
                v.made()==(market?1:0)&&v.till()==(market?2:0)&&v.supplied()==supply&&
                v.stock()==(relief||revision<3?2:1)&&cash==silver-(relief&&revision>=3?2:0),
                "forge, stock or purse changed "+v+" silver="+cash);
    }
    private void live(VoyageBook b){
        var delivery=b.escorts.live(owner);
        var wagon=b.bridge.journey.trip();
        boolean paid=relief&&(marketTick>=0||wagon!=null&&wagon.distributed()==2);
        check(!b.locked()&&owner.equals(b.works.owner())&&horse.equals(b.mounts.owned(owner))&&
                b.coins(owner)==silver-(paid?2:0)&&b.ironSupply()==supply&&delivery!=null&&delivery.delivered==1&&
                !b.escorts.active(owner)&&b.land.count(horse)==0&&b.contract(owner)==null,
                "merchant identity, delivery, horse or purse changed");
    }
    private void ledger(VoyageBook b,long clock,long revision,boolean used){
        state(b.works.view(owner,clock,b.ironSupply(),b.grainPrice(clock)),b.coins(owner),revision);
        if(relief){
            check(b.works.office.status(b,owner).equals(new BirchOffice.Status(true,revision<4,false,false))&&
                    b.works.office.issued()==0,"unexpected fittings or duty");
            return;
        }
        check(b.works.office.status(b,owner).equals(new BirchOffice.Status(true,revision==3,!used,used))&&
                b.works.office.issued()==1&&b.works.office.protects(1)!=used,"incorrect duty or reserve");
    }
    CompoundTag receipt(VoyageBook b,long clock){
        live(b);ledger(b,clock,3,false);
        if(relief){
            check(clock==DAWN&&b.bridge.journey.finished()&&b.bridge.journey.trip().distributed()==2&&
                    batch.equals(b.bridge.journey.trip().plan().batch())&&b.tomorrowGrain(clock)==2,
                    "lost donated sacks or pending price on rejoin");
            var raw=b.save(new CompoundTag());
            var audit=new CompoundTag();
            audit.put("birchWorks",raw.getCompound("birchWorks"));
            audit.put("bridgeRoad",raw.getCompound("bridgeRoad"));
            return audit;
        }
        check(clock==AFTERNOON&&b.bridge.journey.trip()==null,"reload changed the calendar or shipment");
        return b.save(new CompoundTag()).getCompound("birchWorks");
    }
    private void advanceDay(ServerPlayer p,VoyageBook b){
        var l=p.serverLevel();var s=l.getServer();
        boolean after=relief&&started>=0;
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&s.isSingleplayerOwner(p.getGameProfile())&&
                s.getPlayerCount()==1&&l==s.overworld()&&scratch.startsWith("AtlasQA-")&&l.getSeed()==seed&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                s.getWorldData().getLevelName().equals(scratch)&&l.getDayTime()==(after?DAWN:AFTERNOON)&&
                l.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.MAIN&&
                RoadCamp.get(l).count()==3,"unsafe calendar precondition");
        if(after){
            check(marketTick<0&&reload.done()&&b.bridge.journey.finished()&&b.bridge.journey.trip().distributed()==2&&
                    b.tomorrowGrain(DAWN)==2,"missing payment on subsequent dawn");
            ledger(b,DAWN,4,false);
            marketTick=l.getGameTime();
            l.setDayTime(MARKET);
            return;
        }
        check(started<0&&b.bridge.journey.trip()==null,"early cart");
        ledger(b,AFTERNOON,relief?2:4,false);
        started=l.getGameTime();
        l.setDayTime(DAWN);
        if(relief)log("BIRCH_AID_DAWN from="+AFTERNOON+" to="+DAWN+" game="+started+" silver="+silver+" ready=false");
        else log("OFFICE_DAWN from="+AFTERNOON+" to="+DAWN+" game="+started+" stock=1 serving=false ready=true");
    }
    private void secondCart(ServerPlayer p,VoyageBook b){
        var l=p.serverLevel();var j=b.bridge.journey;var t=j.trip();
        check(l.getDayTime()==MARKET&&b.grainPrice(MARKET)==2&&t!=null,"relief price missed dawn");
        if(batch.equals(t.plan().batch())){
            check(!rerouted&&l.getGameTime()-marketTick<=24,"no subsequent dispatch");
            return;
        }
        ledger(b,MARKET,5,false);
        check(j.loaded()==2&&t.plan().woods()&&t.distributed()==0&&t.stolen()==0&&
                t.ledger().cart().units()==4&&t.stage()==BridgeConsignment.Stage.ROAD,"not a fresh forest load");
        if(!rerouted){
            following=t.plan().batch();
            log("BIRCH_AID_MARKET from="+DAWN+" to="+MARKET+" price=2 stock=2 till=2 next="+following+
                    " road=woods loaded=4");
            rerouted=true;
        }
        check(following.equals(t.plan().batch()),"extra morning cart");
    }
    private void shipment(ServerPlayer p,VoyageBook b){
        var l=p.serverLevel();var j=b.bridge.journey;var t=j.trip();long now=l.getGameTime();
        check(l.getDayTime()==DAWN&&now>=started,"changed server time");
        if(t==null){check(batch==null&&now-started<=24,"no scheduled cart");return;}
        if(batch==null){
            batch=t.plan().batch();
            check(t.stage()==BridgeConsignment.Stage.ROAD&&t.plan().departure()>=started+BridgeJourney.LEAD&&
                    t.plan().departure()<=started+BridgeJourney.LEAD+24,"unexpected departure");
            log((relief?"BIRCH_AID":"OFFICE")+"_CART batch="+batch+" loaded=4 road=main guards="+RoadCamp.get(l).count());
        }
        check(batch.equals(t.plan().batch())&&!t.plan().woods()&&t.side()==BridgeConsignment.Side.DISTANT&&
                j.loaded()==1&&!j.robbed()&&RoadCamp.get(l).count()==3,"dispatch, bandits or remote state changed");
        switch(t.stage()){
            case ROAD->check(deadline<0&&t.stolen()==0,"cart went backwards");
            case INTERCEPTED->{
                if(deadline<0){
                    deadline=j.deadline();
                    check(deadline==t.time()+BridgeJourney.WAIT,"incorrect rescue window");
                    log((relief?"BIRCH_AID":"OFFICE")+"_ALARM batch="+batch+" rescue="+BridgeJourney.WAIT+" ready="+!relief);
                }
                check(!covered&&j.deadline()==deadline&&t.stolen()==0&&b.works.office.protects(1)!=relief,
                        "fitting used before the rescue window closed");
            }
            case RETURNING,RETREATED->{
                check(relief&&deadline>0&&now>=deadline&&t.stolen()==2&&j.deadline()==0&&t.sold()==0&&
                        t.ledger().cart().units()+t.distributed()==2,"missing sacks on the return trip");
                if(t.stage()==BridgeConsignment.Stage.RETURNING)covered=true;
                else if(!delivered){
                    ledger(b,DAWN,2,false);
                    check(covered&&j.finished()&&t.distributed()==0&&b.tomorrowGrain(DAWN)==3,
                            "no physical return or no shortage");
                    log("BIRCH_AID_RETURN batch="+batch+" lost=2 cart=2 tomorrow=3 silver="+silver);
                    delivered=true;
                }
            }
            case CLEAR->{
                check(!relief&&deadline>0&&now>=deadline&&t.stolen()==1&&j.deadline()==0,"missing emergency fitting");
                if(!covered){ledger(b,DAWN,4,true);covered=true;}
            }
            case DELIVERED->{
                check(covered&&t.stolen()==1&&t.sold()==3&&j.finished()&&b.tomorrowGrain(DAWN)==1,
                        "wrong security or market outcome");
                ledger(b,DAWN,4,true);
                if(!delivered){
                    log("OFFICE_DELIVERED batch="+batch+" sold=3 lost=1 tomorrow=1 silver="+silver+" stock=1");
                    delivered=true;
                }
            }
            default->throw new IllegalStateException("unexpected cart state "+t.stage());
        }
    }
    @Override public void sample(ServerPlayer p){
        Step phase=step;
        if(phase==Step.ESTATE){estate.sample(p);return;}
        if(phase==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);
        if(!handed){
            estate.verify(p);
            counter=p.position();silver=b.coins(owner);horse=b.mounts.owned(owner);supply=b.ironSupply();
            check(horse!=null&&b.bridge.journey.trip()==null&&l.getDayTime()==AFTERNOON&&
                    b.works.office.status(b,owner).equals(new BirchOffice.Status(true,false,false,false)),
                    "wrong estate handover");
            handed=true;
        }
        check(owner.equals(p.getUUID())&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.isPassenger()&&counter.distanceToSqr(p.position())<.1&&p.getInventory().isEmpty(),
                "customer left the counter");
        live(b);
        if(phase==Step.WAIT&&(!relief&&started<0||relief&&marketTick<0)||phase==Step.WAIT_RETURN&&started<0)
            advanceDay(p,b);
        if(marketTick>=0)secondCart(p,b);
        else if(started>=0)shipment(p,b);
    }

    private void go(Step next){age=0;step=next;}
    private void next(){go(Step.values()[step.ordinal()+1]);}
    private Wayfarer smith(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&smith.equals(w.getUUID()))return w;
        return null;
    }
    private void open(Minecraft mc,Wayfarer w){
        if(w==null||!mc.player.hasLineOfSight(w)||!walk.face(mc,w.getX(),w.getY()+1.28,w.getZ())||
                age<8||!mc.player.onGround()||w.distanceToSqr(mc.player)>8.3||
                !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return;
        check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"refused smith");
        next();
    }
    private void page(Minecraft mc,BirchWorksClient ui,BiPredicate<Minecraft,String> shot){
        if(ui.waiting()||age<9)return;
        int rev=switch(step){
            case DESK,OFFER->1;
            case SERVING,DESK_RETURN,BID,CONFIRM,CANCELLED,YES->2;
            case READY,BACK,DESK_AGAIN,REJOIN->3;
            case LEFT->4;
            case DESK_RESULT,USED->relief?5:4;
            default->throw new IllegalStateException("unexpected office step "+step);
        };
        boolean spent=!relief&&(step==Step.DESK_RESULT||step==Step.USED);
        state(ui.snapshot(),ui.cash(),rev);
        check(ui.status().equals(new BirchOffice.Status(true,rev==2||rev==3,!relief&&rev>=3&&!spent,spent))&&
                ui.confirming()==(step==Step.CONFIRM||step==Step.YES),"wrong offer "+step+" "+ui.status());
        if(relief){
            var expected=rev==2&&step!=Step.SERVING?BirchOffice.Aid.THREE:
                    rev==3?BirchOffice.Aid.PAID:BirchOffice.Aid.NONE;
            check(ui.aid()==expected,"incorrect visible relief state "+step+" "+ui.aid());
            if(expected==BirchOffice.Aid.THREE)check(ui.tomorrow()==0,"iron projected despite shortage");
            if(expected==BirchOffice.Aid.PAID)check(ui.tomorrow()==1,"iron supply projection did not recover");
        }
        switch(step){
            case DESK,DESK_AGAIN,DESK_RETURN->{press(ui,ui.officeButton());next();}
            case OFFER->{if(shot.test(mc,shots.get(0))){press(ui,ui.action(TAKE));next();}}
            case SERVING->{if(shot.test(mc,shots.get(1))){
                if(relief){
                    check(!ui.action(RELIEVE).active&&ui.action(FIT).active,"premature aid");
                    ui.onClose();go(Step.WAIT_RETURN);
                }else{token=ui.token();press(ui,ui.action(FIT));next();}
            }}
            case BID->{if(shot.test(mc,shots.get(2))){
                check(ui.action(FIT).active&&ui.action(RELIEVE).active,"either option missing");
                token=ui.token();press(ui,ui.action(RELIEVE));go(Step.CONFIRM);
            }}
            case CONFIRM->{if(shot.test(mc,shots.get(relief?3:2))){press(ui,ui.cancel());next();}}
            case CANCELLED->{
                check(ui.token()==token,"cancel spent an order");
                press(ui,ui.action(order));next();
            }
            case YES->{
                check(ui.token()==token,"confirmation changed ticket");
                press(ui,ui.action(order));next();
            }
            case READY->{
                check(ui.token()!=token&&!ui.action(order).active,"duplicate road order available");
                if(shot.test(mc,shots.get(relief?4:3))){press(ui,ui.officeButton());next();}
            }
            case BACK->{
                check(ui.action(PAUSE).active,"ordinary production blocked");
                ui.onClose();reload=AtlasSmokeFreeMarchSave.atBirch(mc,save,scratch,seed,this);next();
            }
            case REJOIN->{
                check(!ui.action(order).active,"reload restored duplicate order");
                if(shot.test(mc,shots.get(relief?5:4))){press(ui,ui.action(LEAVE));next();}
            }
            case LEFT->{
                check(ui.action(TAKE).active,"appointment became compulsory");
                if(shot.test(mc,shots.get(relief?6:5))){ui.onClose();next();}
            }
            case DESK_RESULT->{
                if(!relief){press(ui,ui.officeButton());next();}
                else if(shot.test(mc,shots.get(7))){
                    check(ui.snapshot().local()==1&&ui.action(COLLECT).active,"production blocked after relief");
                    ui.onClose();go(Step.DONE);
                }
            }
            case USED->{if(shot.test(mc,shots.get(6))){ui.onClose();next();}}
            default->throw new IllegalStateException("unexpected office offer");
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.ESTATE){if(estate.drive(mc,shot))next();return false;}
        if(step==Step.SAVE){if(reload.rejoin(mc))next();return false;}
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
        check(++age<(step==Step.WAIT||step==Step.WAIT_RETURN?6500:1200),"office timeout "+step+" screen="+mc.screen);
        switch(step){
            case HANDOVER->{if(handed)next();}
            case ASK,ASK_AGAIN,ASK_RESULT,ASK_RETURN->open(mc,smith(mc));
            case CHAT,CHAT_AGAIN,CHAT_RESULT,CHAT_RETURN->{
                var w=smith(mc);
                if(age>8&&mc.screen instanceof TravellerClient.Conversation ui&&w!=null&&ui.talkingTo(w)){
                    press(ui,ui.worksButton());next();
                }
            }
            case WAIT_RETURN->{if(delivered)next();}
            case WAIT->{if(relief?rerouted:delivered)next();}
            case DONE->{return mc.screen==null&&age>8;}
            default->{if(mc.screen instanceof BirchWorksClient ui)page(mc,ui,shot);}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        check(step==Step.DONE&&delivered&&covered&&reload.done()&&p.onGround(),"incomplete duty route");
        live(b);
        if(relief){
            check(rerouted,"no subsequent market check");
            secondCart(p,b);
            log("REGIONAL_BIRCH_RELIEF_OK silver="+b.coins(owner)+" horse="+horse+" batch="+batch+
                    " next="+following+" cost=2 distributed=2 cart=0 lost=2 sold=0 price=2 stock=2 till=2"+
                    " serving=false cancelled=true rejoin=true");
            return;
        }
        shipment(p,b);
        log("REGIONAL_BIRCH_OFFICE_OK silver="+silver+" horse="+horse+" batch="+batch+
                " stock=1 serving=false issued=1 cancelled=true rejoin=true sold=3 lost=1 tomorrow=1");
    }
}
