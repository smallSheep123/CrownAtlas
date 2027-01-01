package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;

/** The two local witnesses must see damage between real actors. A third
 * traveller buys food at Green Village, delivers it without enlisting,
 * leaves before hostilities and later inspects the gate again. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeFront implements AtlasSmokeRegional {
    private static final int[] SLOTS={0,1,3,5};
    private static volatile AtlasSmokeFront active;
    private enum Step { GRANARY,MARTIN,PRICE,PAID,CROSS,RIDE,TRANSFER,
        STREET,CENTRE,EAST,ROAD,FLAG,APPROACH,MUSTER,
        ARCH,RED,OFFER,CONFIRM,JOINED,LEFT,BAY,SWITCH,RETURN,AGAIN,ACCEPT,BACK,
        DONATED,EXIT,FORK,WEST,SAVE,AWAY,REVIEW,FARE,
        LINE,WAIT,HIT,RETIRE,WATCH,RESULT,DONE }
    private final boolean join;
    private final Delivery delivery;
    private final AtlasSmokeFrontService service;
    private AtlasSmokeFrontPay pay;
    private volatile AtlasSmokeEastCoach fareCoach;
    private final UUID player;
    private ServerLevel level;
    private final float health;
    private final BlockPos gate=ReedGate.center();
    private final BlockPos cloth;
    private final CoachMotion.Line east=CoachMotion.route(3,158);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private UUID batch;
    private long opened,declared;
    private Vec3 last;
    private double walked;
    private int visible;
    private final RoadFighter[] soldiers=new RoadFighter[6];
    private final float[] lost=new float[6];
    private volatile int red,bay,volunteer,changes,holder,announced,notice,awards;
    // Only entity IDs cross to the client. Server entities stay on the server thread.
    private final int[] actors=new int[6];
    private volatile boolean muster;
    private volatile Phase phase=Phase.PEACE;
    private volatile Step step=Step.STREET;
    private int age,metres,clicks,swings;
    private boolean writing;
    private record Blow(RoadFighter victim,float before,float amount,int side,long tick){}
    private final ArrayList<Blow> hits=new ArrayList<>();

    AtlasSmokeFront(ServerPlayer p,boolean join){this(p,join,null,null,0,false);}
    AtlasSmokeFront(ServerPlayer p,Path save,String scratch,long seed){this(p,false,save,scratch,seed,false);}
    static AtlasSmokeFront service(ServerPlayer p,Path save,String scratch,long seed,boolean stay){
        return new AtlasSmokeFront(p,true,save,scratch,seed,stay);
    }
    private boolean nextMuster;
    // The independent field survey waits here, far enough from the gate
    // for each ordinary watch to change before approaching the formations.
    boolean handOverFork(){
        if(step!=Step.APPROACH)return false;
        check(active==this&&!join&&delivery==null&&phase==Phase.STANDOFF&&muster&&walked>345&&clicks==0,
                "missed the original toll-road fork");
        active=null;
        return true;
    }
    private boolean byCoach(){return service!=null&&service.stay&&!nextMuster;}
    static AtlasSmokeFront firstTerm(ServerPlayer p,Path save,String scratch,long seed){
        var route=service(p,save,scratch,seed,true);
        route.nextMuster=true;
        return route;
    }
    static AtlasSmokeFront pay(ServerPlayer p,Path save,String scratch,long seed){
        var route=firstTerm(p,save,scratch,seed);
        route.pay=new AtlasSmokeFrontPay();
        return route;
    }
    // The independent call-up route uses just this walk and the first right click.
    boolean handOverPost(){
        if(step!=Step.OFFER)return false;
        check(active==this&&clicks==1&&join&&changes==0&&muster&&phase==Phase.STANDOFF&&walked>350,
                "missing walk from Reed Bay to the red post");
        active=null;
        return true;
    }
    private AtlasSmokeFront(ServerPlayer p,boolean join,Path save,String scratch,long seed,boolean stay){
        this.join=join;level=p.serverLevel();player=p.getUUID();last=p.position();health=p.getHealth();
        delivery=save==null||join?null:new Delivery(save,scratch,seed);
        service=save!=null&&join?new AtlasSmokeFrontService(save,scratch,seed,stay):null;
        if(delivery!=null)step=Step.GRANARY;
        check((delivery==null?FirstStop.REED:FirstStop.MAIN).feet().equals(p.blockPosition())&&RoadCamp.single(level)&&
                ReedFront.get(level).phase()==Phase.PEACE&&level.getDayTime()==1500&&health==20&&east!=null,
                "wrong gate journey start");
        var site=Atlas.graph.places.stream().filter(v->v.x()==gate.getX()&&v.z()==gate.getZ()).findFirst().orElseThrow();
        var sign=SpurSurvey.of(site);
        check(sign.mark()==SpurSurvey.Mark.TOLL&&site.turn()==2,"missing toll road sign "+sign);
        int dy=sign.span()==0?5:sign.top()-1;
        cloth=new BlockPos(sign.x()+(sign.span()==0?0:1),Atlas.at(sign.x(),sign.z()).y()+dy,sign.z()-sign.span()/2);
        active=this;
    }
    @Override public List<String> frames(){
        if(delivery!=null){
            var order=new ArrayList<>(List.of("regional_front_price","regional_front_paid"));
            order.addAll(AtlasSmokeEastCoach.transferFrames());
            order.addAll(List.of("regional_front_flag","regional_front_muster","regional_front_food",
                    "regional_front_pledge",delivery.pass?"regional_front_cancelled":"regional_front_given","regional_front_away"));
            if(delivery.pass)order.add("regional_front_announced");
            order.add("regional_front_returned");
            return order;
        }
        var names=new ArrayList<>(List.of("flag","muster"));
        if(service!=null)names.addAll(List.of("file","decline","enlisted","confirm","joined","strike"));
        else if(join)names.addAll(List.of("offer","confirm","joined","left","refused","return","strike"));
        names.addAll(List.of("clash","result"));
        if(service!=null){
            names.addAll(List.of("merit","promoted"));
            if(pay!=null)names.addAll(List.of("pay_enemy","pay_ask","pay_cancel","pay_paid"));
            names.add("reopened");
            if(!service.stay)names.add("retired");
        }
        var frames=new ArrayList<>(names.stream().map(s->"regional_front_"+s).toList());
        if(byCoach())frames.addAll(AtlasSmokeEastCoach.gateFrames());
        return frames;
    }

    static AtlasSmokeFront passing(ServerPlayer p,Path save,String scratch,long seed){
        var route=new AtlasSmokeFront(p,save,scratch,seed);
        route.delivery.pass=true;
        return route;
    }

    /** Only the two provision journeys have a personal ledger. The original two
     * worlds must still have no entry at all, not even an empty company. */
    private final class Delivery {
        final Path save;
        final String scratch;
        final long seed;
        final UUID farmer=Wayfarer.stableId(level,EscortMarch.FARM);
        volatile int martin=-1;
        volatile AtlasSmokeEastCoach coach;
        volatile AtlasSmokeFreeMarchSave reload;
        volatile boolean transferred,given,away,rejoined;
        boolean pass;
        volatile boolean cancelled;
        boolean decided(){return pass?cancelled:given;}
        int winner(){return pass?2:1;}
        int distant;
        Delivery(Path save,String scratch,long seed){this.save=save;this.scratch=scratch;this.seed=seed;}

        boolean loading(ServerPlayer p){
            var r=reload;
            if(r==null)return false;
            if(!r.done()||p.isRemoved())return true;
            if(!rejoined){
                check(decided()&&away&&level!=p.serverLevel()&&RoadCamp.single(p.serverLevel())&&
                        p.position().distanceToSqr(last)<.04&&p.serverLevel().getSeed()==seed,"wrong provision reload");
                level=p.serverLevel();
                var f=ReedFront.get(level);
                check(batch.equals(f.batch())&&f.phase()==Phase.STANDOFF&&f.supplied()==(pass?0:1)&&
                        !ReedGate.active(level),"lost provisioned standoff");
                rejoined=true;
                log("FRONT_REJOIN batch="+batch+" tick="+level.getGameTime());
            }
            return false;
        }
        boolean travelling(ServerPlayer p,VoyageBook b,ReedFront front){
            var c=b.escorts.live(player);
            if(c==null){
                check(coach==null&&b.coins(player)==6&&b.escorts.revision==0&&!p.isPassenger()&&
                        p.position().subtract(last).horizontalDistance()<1.3,"unearned grain or lost ledger");
                if(level.getEntity(farmer) instanceof Wayfarer w)martin=w.getId();
                return true;
            }
            check(c.stage==EscortLedger.Stage.HOME&&c.count()==0&&c.last==EscortLedger.Result.NONE&&
                    c.run==null&&c.delivered==0&&c.failed==0&&c.dead==0&&!b.march.free.travelling(player),
                    "unexpected personal order or guard");
            if(!transferred&&coach==null){
                check(step==Step.PAID&&martin>=0&&b.coins(player)==4&&c.food==3,"unexpected supply purchase");
                coach=AtlasSmokeEastCoach.withProvisions(p);
                log("FRONT_BUY seller="+farmer+" cost=2 silver=4 food=3");
            }
            if(!given&&front.supplied()!=0){
                check(!pass&&step==Step.DONATED&&front.phase()==Phase.STANDOFF&&front.supplied()==1&&
                        front.allegiance(player)==0&&batch.equals(front.batch())&&ReedGate.active(level)&&
                        b.pledge.side(batch)==1&&c.food==0&&c.revision==2&&b.coins(player)==3,"unexpected delivery");
                given=true;
                log("FRONT_GIVEN batch="+batch+" side=1 food=0 silver=3 revision=2 allegiance=0");
            }
            check(c.food==(given?0:3)&&c.revision==(given?2:1)&&b.escorts.revision==c.revision&&
                    b.pledge.side(batch)==(given?1:0)&&front.supplied()==(given?1:0),"duplicate or lost supplies");
            if(pass&&step==Step.DONATED&&!cancelled){
                check(!given&&front.phase()==Phase.STANDOFF&&front.allegiance(player)==0&&ReedGate.active(level)&&
                        batch.equals(front.batch())&&b.coins(player)==3,"unrequested levy");
                cancelled=true;
                log("FRONT_KEPT batch="+batch+" side=0 food=3 silver=3 revision=1 allegiance=0");
            }
            if(transferred)return false;
            coach.sample(p);
            if(step==Step.TRANSFER){
                coach.verify(p);
                coach=null; // Drop the removed coach and its level before the later world reload.
                transferred=true;
            }
            return true;
        }
        void remote(ServerPlayer p,ReedFront f){
            if(!away){
                check(decided()&&f.phase()==Phase.STANDOFF&&p.distanceToSqr(Vec3.atBottomCenterOf(gate.north(5)))>60*60,
                        "lost gate while still nearby");
                for(int slot:SLOTS)soldiers[slot]=null;
                away=true;
            }
            if(f.phase()==Phase.WAR){
                check(rejoined&&step==Step.AWAY&&p.distanceToSqr(Vec3.atBottomCenterOf(gate.north(5)))>110*110,
                        "present at remote battle");
                distant++;
            }
        }
        void shop(Minecraft mc,BiPredicate<Minecraft,String> shot){
            if(step==Step.GRANARY){
                if(age>18&&go(mc,2.34,47.35))move(Step.MARTIN);
            }else if(step==Step.MARTIN){
                if(mc.level.getEntity(martin) instanceof Wayfarer w&&farmer.equals(w.getUUID())&&
                        walk.face(mc,w.getX(),w.getY()+1.22,w.getZ())&&
                        mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==w&&
                        mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction())move(Step.PRICE);
            }else if(age>=9&&mc.screen instanceof EscortClient.Panel ui){
                var o=ui.offer;
                boolean paid=step==Step.PAID;
                if(paid&&(coach==null||o.cash()!=4))return;
                check(o.actor()==martin&&o.npc().equals(farmer)&&o.place()==EscortLedger.Place.FARM&&o.day()==0&&
                        o.cost()==2&&o.cash()==(paid?4:6)&&o.team().food==(paid?3:0)&&o.team().count()==0,
                        "incorrect first-day grain counter");
                if(!photo(mc,shot,paid?"paid":"price",true))return;
                if(paid){ui.onClose();move(Step.CROSS);}
                else{move(Step.PAID);press(ui,ui.button(EscortLedger.Act.FOOD,0));}
            }
        }
        void supply(Minecraft mc,ReedGateClient ui,BiPredicate<Minecraft,String> shot){
            check(ui.allegiance()==0&&ui.owner()==(step==Step.REVIEW?winner():1),"courier enlisted or unexpected gate owner");
            switch(step){
                case OFFER,CONFIRM->{
                    check(!given&&!ui.truce()&&ui.food()==3&&ui.supplied()==0,"early food deduction");
                    if(step==Step.OFFER){
                        if(!photo(mc,shot,"food",true))return;
                        move(Step.CONFIRM);press(ui,ui.supplyButton());
                    }else{
                        if(!photo(mc,shot,"pledge",true))return;
                        if(pass){
                            check(ui.confirmButton()!=null&&ui.confirmButton().active,"no decision to cancel");
                            press(ui,ui.backButton());
                            check(mc.screen==ui&&ui.confirmButton()==null,"refusal did not return to gate post");
                            move(Step.DONATED);
                        }else{move(Step.DONATED);press(ui,ui.confirmButton());}
                    }
                }
                case DONATED->{
                    if(pass){
                        if(!cancelled||ui.supplyButton()!=null&&!ui.supplyButton().active)return;
                        check(ui.food()==3&&ui.supplied()==0&&ui.supplyButton()!=null&&ui.supplyButton().active&&
                                !ui.truce(),"refusal consumed the offer or inventory");
                        if(photo(mc,shot,"cancelled",true)){ui.onClose();move(Step.EXIT);}
                        return;
                    }
                    if(!given||ui.supplied()!=1)return;
                    check(ui.food()==0&&ui.supplyButton()==null&&!ui.truce(),"second issue or wrong stock");
                    if(photo(mc,shot,"given",true)){ui.onClose();move(Step.EXIT);}
                }
                case REVIEW->{
                    check(ui.truce()&&ui.owner()==holder&&ui.food()==(pass?3:0)&&ui.supplied()==(pass?0:1)&&
                            ui.joinButton()==null&&ui.supplyButton()==null&&ui.withdrawButton()==null,
                            "wrong truce on return");
                    if(photo(mc,shot,"returned",true)){ui.onClose();move(Step.DONE);}
                }
                default->throw new IllegalStateException("unexpected donation page "+step);
            }
        }
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var run=active;
        if(run==null||!(e.getMessage().getContents() instanceof TranslatableContents msg))return;
        if(msg.getKey().equals("journey.crownatlas.front.won")){run.awards++;return;}
        if(run.pay!=null&&msg.getKey().equals("journey.crownatlas.front.pay.hint"))run.pay.hint(msg.getArgs());
        if(!msg.getKey().equals("journey.crownatlas.front.result"))return;
        run.notice++;
        if(msg.getArgs().length==1&&msg.getArgs()[0] instanceof Component who){
            for(int side=1;side<=2;side++)if(who.getString().equals(ReedGateDesk.name(side).getString()))
                run.announced=side;
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event){
        var run=active;
        if(run==null||event.getAmount()<=0||event.getEntity().level()!=run.level||
                !(event.getEntity() instanceof RoadFighter f)||f.gateSide()==0||!f.run().equals(run.batch))return;
        var source=event.getSource().getEntity();
        int side=source instanceof RoadFighter a&&f.run().equals(a.run())?a.gateSide():
                source instanceof ServerPlayer p&&p.getUUID().equals(run.player)&&p.getMainHandItem().isEmpty()?3:0;
        run.hits.add(new Blow(f,f.getHealth(),event.getAmount(),side,run.level.getGameTime()));
    }
    private void countBlows(){
        for(var hit:hits){
            var f=hit.victim;
            float loss=Math.min(hit.amount,hit.before-f.getHealth());
            if(loss<=0)continue;
            check(soldiers[f.slot()]==f&&hit.side>0&&hit.side!=f.gateSide()&&
                    (hit.side!=3||join&&changes==(service==null?3:1)&&f.gateSide()==2),"wrong combatant "+hit);
            if(hit.side==1)red++;else if(hit.side==2)bay++;else volunteer++;
            lost[f.slot()]+=loss;
            log("FRONT_BLOW tick="+hit.tick+" side="+hit.side+" target="+f.gateSide()+" slot="+f.slot()+
                    " loss="+loss+" health="+f.getHealth());
        }
        hits.clear();
    }
    private final int[] raised=new int[6],swung=new int[6],tired=new int[6],braced=new int[6],apart=new int[6];
    private final boolean[] preparing=new boolean[6],cutting=new boolean[6];
    private final int[] swingingFor=new int[6];
    private void describe(RoadFighter f){
        int i=f.slot();
        boolean wind=f.pose()==cn.crownatlas.combat.Duelist.Pose.WINDUP;
        if(wind&&!preparing[i])raised[i]++;
        if(f.swinging&&!cutting[i])swung[i]++;
        swingingFor[i]=f.swinging?swingingFor[i]+1:0;
        check(swingingFor[i]<=12,"unfinished hand swing at gate slot "+i);
        preparing[i]=wind;
        cutting[i]=f.swinging;
        if(f.effort().tired())tired[i]++;
        if(f.isUsingItem())braced[i]++;
        double gap=100;
        for(int j:SLOTS){
            var other=soldiers[j];
            if(other!=null&&other.isAlive()&&other.gateSide()!=f.gateSide()&&f.hasLineOfSight(other))
                gap=Math.min(gap,f.distanceTo(other));
        }
        if(gap>2.34)apart[i]++;
        if(level.getGameTime()%100==0)
            log("FRONT_STANCE tick="+level.getGameTime()+" slot="+i+" pose="+f.pose()+" wind="+raised[i]+
                    " swung="+swung[i]+" spent="+tired[i]+" braced="+braced[i]+" apart="+apart[i]+
                    " gap="+Math.round(gap*100)+" vigor="+f.effort().points()+" at="+f.blockPosition());
    }
    private void roster(ServerPlayer p,ReedFront front){
        if(!ReedGate.active(level)){check(!muster,"battle switched to remote simulation");return;}
        int seen=0;
        for(int slot:SLOTS){
            if(front.hp(slot)==0)continue;
            if(soldiers[slot]==null){
                check(!muster&&front.phase()==Phase.STANDOFF&&front.hp(slot)==20,"unexpected first roll call");
                soldiers[slot]=(RoadFighter)level.getEntity(RoadFighter.id(level,batch,slot));
            }
            var f=soldiers[slot];
            check(f!=null&&f.isAlive()&&player.equals(f.owner())&&f.gateSide()==ReedFront.side(slot)&&
                    f.run().equals(batch)&&level.getEntity(f.getId())==f&&f.getHealth()==front.hp(slot)&&
                    f.gateHostile(p)==(join&&front.phase()==Phase.WAR&&f.gateSide()==2&&ReedGate.inside(p.position())),
                    "inconsistent gate unit "+slot+" at "+p.position());
            if(p.hasLineOfSight(f))seen|=f.gateSide();
            if(front.phase()==Phase.WAR)describe(f);
            if(!muster)actors[slot]=f.getId();
        }
        if(seen==3&&ReedGate.inside(p.position()))visible++;
        if(!muster)log("FRONT_MUSTER batch="+batch+" red=2 bay=2 hp=80 owner=1");
        muster=true;
    }
    private void allegiance(ReedFront f){
        int a=f.allegiance(player);
        check(f.sideOf(player)==Math.max(0,a),"active side disagrees with allegiance");
        if(!join||f.phase()==Phase.TRUCE){check(a==0,"unexpected allegiance "+a);return;}
        if(service!=null){
            if(a==changes)return;
            check(f.phase()==Phase.STANDOFF&&changes==0&&a==1&&service.requested(),"unrequested service allegiance");
            log("FRONT_CHOICE n="+(++changes)+" side="+a);
            return;
        }
        int previous=switch(changes){case 0->0;case 1,3->1;default->-1;};
        if(a==previous)return;
        check(f.phase()==Phase.STANDOFF&&switch(changes){
            case 0->step==Step.JOINED&&a==1;
            case 1->step==Step.LEFT&&a==-1;
            case 2->step==Step.BACK&&a==1;
            default->false;
        },"unexpected banner change "+previous+" -> "+a);
        log("FRONT_CHOICE n="+(++changes)+" side="+a);
    }
    @Override public void sample(ServerPlayer p){
        if(delivery!=null&&delivery.loading(p))return;
        if(service!=null){
            if(service.loading(p))return;
            if(service.returned()){
                check(level!=p.serverLevel()&&RoadCamp.single(p.serverLevel())&&p.position().distanceToSqr(last)<.04,
                        "unexpected soldier reload");
                level=p.serverLevel();
            }
        }
        var b=VoyageBook.get(level);
        var front=ReedFront.get(level);
        var state=front.phase();
        long now=level.getGameTime();
        double stride=p.position().subtract(last).horizontalDistance();
        check(level==p.serverLevel()&&player.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                (join&&declared!=0||p.getHealth()==health)&&p.getInventory().isEmpty()&&!front.locked()&&!b.locked()&&
                b.contract(player)==null&&b.mounts.owned(player)==null,"unexpected visitor change at "+p.position());
        if(delivery!=null&&delivery.travelling(p,b,front)){
            check(state==Phase.PEACE,"battle started before the eastern stand");
            last=p.position();return;
        }
        if(step==Step.FARE){
            check(service!=null&&service.stay&&state==Phase.TRUCE&&front.owner()==1&&front.supplied()==0&&
                    b.escorts.live(player)==null,"invalid gate pass");
            if(fareCoach==null){
                check(stride<1.3&&walked>560&&Waystation.quote(3,158,front,player,now)==1,
                        "wrong entitlement or skipped the walk back");
                walked+=stride;
                log("FRONT_FARE batch="+batch+" from=3 to=158 base=2 quote=1 rank=REGULAR silver="+b.coins(player));
                fareCoach=AtlasSmokeEastCoach.withRank(p);
            }
            fareCoach.sample(p);
        }else{
            check(!p.isPassenger()&&stride<1.3&&(delivery==null?
                    front.supplied()==0&&b.coins(player)==(pay==null?6:pay.purse(b,front,player))&&
                            b.escorts.live(player)==null:b.coins(player)==3),
                    "unexpected transport, supplies or silver");
            walked+=stride;
        }
        last=p.position();
        if(state==Phase.PEACE){check(batch==null,"battle reset");return;}
        if(batch==null){
            check(state==Phase.STANDOFF&&front.owner()==1&&front.batch()!=null&&ReedGate.intact(level)&&
                    p.distanceToSqr(Vec3.atBottomCenterOf(gate.north(5)))<100*100,"unexpected gate opening");
            opened=now;batch=front.batch();
        }
        check(batch.equals(front.batch()),"different battle");
        allegiance(front);countBlows();
        if(service!=null)service.sample(player,front,volunteer);
        if(state==Phase.WAR&&phase!=Phase.WAR){
            check(phase==Phase.STANDOFF&&now-opened==ReedFront.MUSTER&&muster&&visible>5&&
                    (!join||changes==(service==null?3:1)&&step==Step.WAIT),"skipped muster or absent visitor "+step);
            declared=now;
            log("FRONT_START batch="+batch+" wait="+(now-opened)+" joined="+join);
        }
        if(state!=Phase.TRUCE){
            if(delivery!=null&&delivery.decided()&&!ReedGate.active(level))delivery.remote(p,front);
            else{
                check(delivery==null||!delivery.away,"left distant simulation early");
                roster(p,front);
            }
        }
        else if(phase!=Phase.TRUCE){
            check(phase==Phase.WAR&&now-declared<=ReedFront.BATTLE&&!ReedGate.active(level),"invalid battle clock");
            holder=front.owner();
            if(delivery==null)check(red>0&&bay>0,"incomplete local fight red="+red+" bay="+bay);
            else check(delivery.distant==ReedFront.BATTLE&&holder==delivery.winner()&&red==0&&bay==0&&volunteer==0&&
                    front.hp(0)==0&&front.hp(1)==(delivery.pass?2f:15.5f)&&front.hp(3)==0&&
                    front.hp(5)==(delivery.pass?18.5f:15.5f),"unexpected distant battle");
            var t=front.save(new CompoundTag());
            var back=ReedFront.read(t);
            check((holder==1||holder==2)&&!back.locked()&&back.owner()==holder&&batch.equals(back.batch())&&
                    back.phase()==Phase.TRUCE&&back.supplied()==front.supplied(),"invalid saved truce");
            for(int i:SLOTS)check((delivery!=null||Math.abs(20-lost[i]-front.hp(i))<.01)&&
                    back.hp(i)==front.hp(i),"uncounted damage "+i);
            log("FRONT_END batch="+batch+" ticks="+(now-declared)+" owner="+holder+" held="+t.getInt("held")+
                    " health="+front.hp(0)+","+front.hp(1)+","+front.hp(3)+","+front.hp(5));
        }
        phase=state;
    }

    private void move(Step s){step=s;age=0;}
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String key,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,"regional_front_"+key);
        return !writing;
    }
    private void flag(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(delivery!=null&&delivery.cancelled){
            boolean aim=walk.face(mc,1109.5,gate.getY()+3.5,75.5);
            if(photo(mc,shot,"announced",aim&&age>12&&notice==1&&announced==2)){
                log("FRONT_NOTICE batch="+batch+" owner="+announced+" feet="+mc.player.position());
                move(Step.APPROACH);
            }
            return;
        }
        var top=mc.level.getBlockState(cloth);var low=mc.level.getBlockState(cloth.below());
        check(top.is(Blocks.BLACK_WOOL)&&low.is(Blocks.YELLOW_WOOL)||top.is(Blocks.YELLOW_WOOL)&&low.is(Blocks.BLACK_WOOL),
                "missing checkered toll banner "+cloth+" "+top+" "+low);
        boolean aimed=walk.face(mc,cloth.getX()+.5,cloth.getY()+.5,cloth.getZ()+.5);
        if(photo(mc,shot,"flag",aimed&&age>18)){
            log("FRONT_TURN banner="+cloth+" feet="+mc.player.position());
            move(Step.APPROACH);
        }
    }
    private void touch(Minecraft mc,int side,Step to){
        var post=ReedGate.post(side);
        if(age<6||mc.screen!=null||!walk.face(mc,post.getX()+.5,post.getY()+.5,post.getZ()+.5)||
                !(mc.hitResult instanceof BlockHitResult hit)||!hit.getBlockPos().equals(post))return;
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
        log("FRONT_POST n="+(++clicks)+" side="+side+" at="+post);
        move(to);
    }
    private void panel(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(age<9||!(mc.screen instanceof ReedGateClient ui))return;
        check(ui.side()==(step==Step.SWITCH?2:1),"wrong banner panel");
        if(delivery!=null){delivery.supply(mc,ui,shot);return;}
        if(service!=null){
            if(pay!=null){
                if(step==Step.SWITCH||step==Step.AGAIN){
                    if(pay.visit(mc,ui,shot))move(step==Step.SWITCH?Step.RETURN:Step.SAVE);
                    return;
                }
                if(pay.paid()&&ui.retireButton()!=null)pay.reopened(ui);
            }
            switch(service.visit(mc,ui,shot,changes)){
                case LINE->move(Step.LINE);
                case SAVE->move(pay==null?Step.SAVE:Step.BAY);
                case DONE->move(byCoach()?Step.EXIT:Step.DONE);
                case WAIT->{}
            }
            return;
        }
        switch(step){
            case OFFER,AGAIN->{
                check(ui.allegiance()==(step==Step.OFFER?0:-1),"already enlisted");
                if(step==Step.OFFER&&!photo(mc,shot,"offer",true))return;
                press(ui,ui.joinButton());move(step==Step.OFFER?Step.CONFIRM:Step.ACCEPT);
            }
            case CONFIRM,ACCEPT->{
                check(ui.allegiance()==(step==Step.CONFIRM?0:-1),"enlisted before confirmation");
                if(step==Step.CONFIRM&&!photo(mc,shot,"confirm",true))return;
                move(step==Step.CONFIRM?Step.JOINED:Step.BACK);press(ui,ui.confirmButton());
            }
            case JOINED,BACK->{
                if(ui.allegiance()!=1||changes!=(step==Step.JOINED?1:3))return;
                if(step==Step.BACK){
                    if(photo(mc,shot,"return",true)){ui.onClose();move(Step.LINE);}
                }else if(photo(mc,shot,"joined",true)){
                    move(Step.LEFT);press(ui,ui.withdrawButton());
                }
            }
            case LEFT->{
                if(photo(mc,shot,"left",changes==2&&ui.allegiance()==-1)){ui.onClose();move(Step.BAY);}
            }
            case SWITCH->{
                check(changes==2&&ui.allegiance()==-1&&(ui.joinButton()==null||!ui.joinButton().active),
                        "defection offered after standing down");
                if(photo(mc,shot,"refused",true)){ui.onClose();move(Step.RETURN);}
            }
            default->throw new IllegalStateException("unexpected gate panel "+step);
        }
    }
    private void engage(Minecraft mc,BiPredicate<Minecraft,String> shot){
        var p=mc.player;
        var target=mc.level.getEntity(actors[3]);
        if(volunteer>0){
            if(photo(mc,shot,"strike",true))move(Step.RETIRE);
            return;
        }
        if(!(target instanceof RoadFighter f)||f.gateSide()!=2||!f.isAlive())return;
        walk.face(mc,f.getX(),f.getY()+1.2,f.getZ());
        if(phase!=Phase.WAR||!f.visibleEnemy()||!p.hasLineOfSight(f)||p.distanceToSqr(f)>3*3||
                p.getAttackStrengthScale(.5f)<.97||!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=f)return;
        check(++swings<=3,"no legitimate unarmed hit");
        mc.gameMode.attack(p,f);p.swing(InteractionHand.MAIN_HAND);
        move(Step.HIT);
    }
    private boolean formed(Minecraft mc){
        if(!muster||phase!=Phase.STANDOFF)return false;
        for(int slot:SLOTS){
            if(!(mc.level.getEntity(actors[slot]) instanceof RoadFighter f)||!f.isAlive()||
                    f.slot()!=slot||f.gateSide()!=ReedFront.side(slot)||f.visibleEnemy())return false;
        }
        return true;
    }
    private boolean struck,clashed;
    private int cooldown;
    // Remain at the arch with the Red Ridge guards. Only a visible enemy
    // actually under the crosshair can be struck, at normal fist cooldown.
    private void defend(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(phase==Phase.STANDOFF){
            if(mc.level.getEntity(actors[3]) instanceof RoadFighter f)
                walk.face(mc,f.getX(),f.getY()+1.2,f.getZ());
            return;
        }
        if(!struck&&volunteer>0){struck=photo(mc,shot,"strike",true);return;}
        if(!clashed&&struck&&red+bay>0){clashed=photo(mc,shot,"clash",phase==Phase.WAR);return;}
        if(phase==Phase.TRUCE){
            check(struck&&clashed,"missed the player's battle");
            boolean face=walk.face(mc,1109.5,gate.getY()+1.5,75.5);
            if(photo(mc,shot,"result",face&&announced==1))move(Step.ARCH);
            return;
        }
        if(fightAtArch(mc,actors,struck,age>=cooldown)){swings++;cooldown=age+10;}
    }
    // Same survival controls for both earned victories. No target or damage
    // is sent unless the player's actual crosshair and fist cooldown agree.
    boolean fightAtArch(Minecraft mc,int[] actors,boolean struck,boolean rested){
        var p=mc.player;
        if(p.getHealth()<=11&&struck){
            if(!go(mc,1109.5,88.5)&&mc.options.keyUp.isDown())mc.options.keySprint.setDown(true);
            return false;
        }
        RoadFighter foe=null;
        for(int slot:SLOTS)if(mc.level.getEntity(actors[slot]) instanceof RoadFighter f&&f.isAlive()&&
                f.gateSide()==2&&f.visibleEnemy()&&p.hasLineOfSight(f)&&
                (foe==null||p.distanceToSqr(f)<p.distanceToSqr(foe)))foe=f;
        // A regular who has already made one hit need not stand under the
        // arch while both allies are fighting just outside it. Keep up with
        // them on the short apron, then fall back to contest the arch.
        if(foe==null||struck&&(Math.abs(foe.getZ()-75.5)>8||Math.abs(foe.getX()-1109.5)>5)){
            go(mc,1109.5,75.5);return false;
        }
        double d=p.distanceToSqr(foe);
        if(d>2.88*2.88){
            walk.go(mc,foe.getX(),foe.getZ(),2.45);
            return false;
        }
        boolean facing=walk.face(mc,foe.getX(),foe.getY()+1.2,foe.getZ());
        if(facing&&d<2.20*2.20)mc.options.keyDown.setDown(true);
        if(!facing||!rested||foe.hurtTime>0||p.getAttackStrengthScale(.5f)<.97||
                !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=foe)return false;
        mc.gameMode.attack(p,foe);p.swing(InteractionHand.MAIN_HAND);
        return true;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        if(service!=null){
            mc.options.keyDown.setDown(false);
            if(step==Step.SAVE){
                if(service.rejoin(mc,pay!=null))move(Step.ARCH);
                return false;
            }
        }
        if(step==Step.SAVE){
            if(delivery.reload==null){
                check(++age<180,"courier failed to leave the gate before saving");
                if(!delivery.away||mc.player==null||!mc.player.onGround()||
                        mc.player.getDeltaMovement().horizontalDistance()>.006)return false;
                check(mc.player.distanceToSqr(Vec3.atBottomCenterOf(gate.north(5)))>110*110,"still near gate");
                delivery.reload=new AtlasSmokeFreeMarchSave(mc,delivery.save,delivery.scratch,delivery.seed,false);
            }
            if(delivery.reload.rejoin(mc))move(Step.AWAY);
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        if(step==Step.FARE){
            check(++age<4500,"regular did not reach White Sail");
            return fareCoach!=null&&fareCoach.drive(mc,shot);
        }
        if(step==Step.RIDE){
            if(delivery.coach.drive(mc,shot))move(Step.TRANSFER);
            return false;
        }
        if(++age%500==0)log("FRONT_WAIT step="+step+" phase="+phase+" age="+age+" at="+mc.player.position()+
                " banner="+changes+" blows="+red+"/"+bay+" menu="+mc.screen+" hit="+mc.hitResult);
        int limit=switch(step){
            case WAIT->ReedFront.MUSTER+300+(service==null?0:ReedFront.BATTLE);
            case AWAY->ReedFront.MUSTER+ReedFront.BATTLE+300;
            default->1600;
        };
        check(age<limit,"front timeout "+step+" phase="+phase);
        double y=gate.getY();
        switch(step){
            case GRANARY,MARTIN,PRICE,PAID->delivery.shop(mc,shot);
            case CROSS->{if(go(mc,.5,47.35))move(Step.RIDE);}
            case TRANSFER->{if(delivery.transferred)move(Step.ROAD);}
            case STREET->{if(go(mc,746.5,38.5))move(Step.CENTRE);}
            case CENTRE->{if(go(mc,800.5,38.5))move(Step.EAST);}
            case EAST->{var stop=east.stop(3);if(go(mc,stop.x(),stop.z()))move(Step.ROAD);}
            case ROAD->{
                var at=east.at(3,metres+20);
                if(go(mc,at.x(),at.z())&&(metres+=20)==160)
                    move(delivery!=null&&delivery.given?Step.APPROACH:Step.FLAG);
            }
            case FLAG->flag(mc,shot);
            case APPROACH->{if(go(mc,1109.5,65.5))move(delivery!=null&&delivery.decided()?Step.ARCH:Step.MUSTER);}
            case MUSTER->{
                boolean face=walk.face(mc,1109.5,y+2.4,75.5);
                if(photo(mc,shot,"muster",face&&age>13&&formed(mc)))move(join||delivery!=null?Step.ARCH:Step.WAIT);
            }
            case ARCH->{if(go(mc,1109.5,76.5))move(Step.RED);}
            case RED->touch(mc,1,delivery!=null&&delivery.decided()?Step.REVIEW:Step.OFFER);
            case EXIT->{if(go(mc,1109.5,65.5))move(Step.FORK);}
            case FORK->{var at=east.at(3,160);if(go(mc,at.x(),at.z()))move(Step.WEST);}
            case WEST->{
                var at=east.at(3,metres-20);
                if(go(mc,at.x(),at.z())){
                    metres-=20;
                    if(delivery!=null&&metres==40)move(Step.SAVE);
                    else if(service!=null&&service.stay&&metres==0)move(Step.FARE);
                }
            }
            case AWAY->{
                boolean aimed=walk.face(mc,1109.5,y+4,75.5);
                if(photo(mc,shot,"away",delivery.rejoined&&aimed&&phase==Phase.TRUCE))move(Step.ROAD);
            }
            case BAY->touch(mc,2,Step.SWITCH);
            case RETURN->touch(mc,1,Step.AGAIN);
            case LINE->{if(go(mc,1108.1,72.95))move(Step.WAIT);}
            case WAIT,HIT->{
                check(mc.screen==null,"waiting in a gate panel");
                if(service!=null)defend(mc,shot);
                else if(join)engage(mc,shot);
                else if(phase==Phase.WAR)move(Step.WATCH);
            }
            case RETIRE->{
                if(go(mc,1109.5,87.5))move(Step.WATCH);
                else if(mc.options.keyUp.isDown())mc.options.keySprint.setDown(true);
            }
            case WATCH,RESULT->{
                boolean face=walk.face(mc,1109.5,y+1.5,75.5);
                if(step==Step.WATCH){
                    if(photo(mc,shot,"clash",face&&phase==Phase.WAR&&red+bay>0))move(Step.RESULT);
                }else if(photo(mc,shot,"result",face&&phase==Phase.TRUCE&&announced!=0))move(Step.DONE);
            }
            case DONE->{return age>=18&&mc.screen==null;}
            default->panel(mc,shot);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        if(delivery!=null){
            var b=VoyageBook.get(p.serverLevel());
            var f=ReedFront.get(p.serverLevel());
            var c=b.escorts.live(player);
            check(step==Step.DONE&&delivery.transferred&&delivery.rejoined&&delivery.reload.done()&&
                    delivery.decided()&&delivery.distant==ReedFront.BATTLE&&phase==Phase.TRUCE&&holder==delivery.winner()&&
                    f.owner()==holder&&batch.equals(f.batch())&&f.supplied()==(delivery.pass?0:1)&&b.pledge.side(batch)==f.supplied()&&
                    c!=null&&c.revision==(delivery.pass?1:2)&&c.food==(delivery.pass?3:0)&&b.coins(player)==3&&f.allegiance(player)==0&&
                    changes==0&&swings==0&&clicks==2&&visible>10&&walked>470&&p.isAlive()&&p.onGround()&&
                    p.getInventory().isEmpty()&&p.getHealth()==health,"unverified provision journey");
            if(delivery.pass){
                check(!delivery.given&&notice==1&&announced==holder,"missing unassisted gate result");
                log("REGIONAL_FRONT_PASS_OK fixture=false silver=3 food=3 posts=2 joined=false owner=2 announced=2 saved=true "+
                        "remote="+delivery.distant+" hp="+p.getHealth()+" walked="+walked+" batch="+batch);
            }else log("REGIONAL_FRONT_FOOD_OK fixture=false silver=3 food=0 posts=2 joined=false owner=1 saved=true "+
                    "remote="+delivery.distant+" hp="+p.getHealth()+" walked="+walked+" batch="+batch);
            return;
        }
        if(service!=null){
            service.verify();
            if(pay!=null)pay.verify(VoyageBook.get(level),ReedFront.get(level),player);
            // Relog and returning to the fork by coach each report the holder.
            // Neither grants the award a second time.
            check(awards==1&&notice==(byCoach()?3:2),"award or post repeated "+awards+"/"+notice);
            if(byCoach()){
                check(step==Step.FARE&&fareCoach!=null&&walked>560,"missed east coach");
                fareCoach.verify(p);
            }
            log("FRONT_SERVICE_OK batch="+batch+" announced="+notice+" awards="+awards+" retired="+!service.stay+" merit=1");
        }
        check(step==(fareCoach==null?Step.DONE:Step.FARE)&&walked>382&&phase==Phase.TRUCE&&visible>10&&holder==announced&&(service!=null||notice==1)&&
                holder==ReedFront.get(level).owner()&&p.isAlive()&&p.onGround()&&p.getInventory().isEmpty()&&
                (join?changes==(service==null?3:1)&&volunteer>0&&swings>=volunteer&&clicks==(pay==null?3:5):
                    changes==0&&volunteer==0&&swings==0&&clicks==0&&p.getHealth()==health),"unverified toll verdict");
        log("REGIONAL_FRONT_OK join="+join+" fixture=false redHits="+red+" bayHits="+bay+" ownHits="+volunteer+
                " posts="+clicks+" changes="+changes+" owner="+holder+" announced="+announced+" silver="+VoyageBook.get(level).coins(player)+" hp="+
                p.getHealth()+" walked="+walked+" seen="+visible);
    }
}
