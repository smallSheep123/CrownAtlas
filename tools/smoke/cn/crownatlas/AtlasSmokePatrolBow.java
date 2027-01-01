package cn.crownatlas;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.ReedPatrol.*;

/** Replay the same captain's historical commission. Do not grant this patrol,
 * its equipment, any hits, coin, free arrows or time skips from the driver. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePatrolBow implements AtlasSmokeRegional {
    private final boolean screen;
    private final String prefix;
    private int offers,orders;
    private volatile boolean intact,grouped,collect,freed,pressed;
    private static final List<String> LABELS=List.of("choice","terms","issue","pair","held","aim",
            "clear","count","rescue","again","home");
    private enum Step { START, COLUMN, LOOK, BRING, APART, MARK, ASK_SHAPE, HOLD, WATCH, OFFSET, LURE, AIM, BACK, FIGHT, RECALL,
        CHECK,COUNT, ROAD, AID, WALK, SAVE, AGAIN, END, HOME, DONE }
    private final AtlasSmokePatrolOrder start;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final UUID[] ids=new UUID[4];
    private final Vec3[] feet=new Vec3[3],before=new Vec3[3];
    private final double[] walked=new double[3];
    private final float[] hp={20,20};
    private final HashSet<UUID> arrows=new HashSet<>();
    private final CoachMotion.Line road=CoachMotion.route(3,158);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private static volatile AtlasSmokePatrolBow active;
    private volatile Step step=Step.START;
    private volatile UUID run;
    private UUID batch;
    private ServerLevel level;
    private Vec3 previous;
    private boolean different,first;
    private volatile boolean armed,shift,ready,drawing,hurt,clear,returned,helped,stopped,rejoined,home;
    private volatile ReedOrder order;
    private volatile int used;
    private int pause,age,point=130,read=-1;
    private boolean writing,clicked;
    private AtlasSmokeFreeMarchSave reload;
    AtlasSmokePatrolBow(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,false);
    }
    AtlasSmokePatrolBow(ServerPlayer p,Path save,String scratch,long seed,boolean screen){
        this.screen=screen;
        prefix=screen?"regional_patrol_screen_":"regional_patrol_bow_";
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();level=p.serverLevel();
        start=new AtlasSmokePatrolOrder(p,save,scratch,seed,true);
        active=this;
    }
    @Override public List<String> frames(){return LABELS.stream().map(s->prefix+s).toList();}
    @SubscribeEvent public static void quiver(ClientChatReceivedEvent.System event){
        var a=active;
        if(a==null||!(event.getMessage().getContents() instanceof TranslatableContents msg))return;
        if(a.screen&&msg.getKey().equals("journey.crownatlas.front.patrol.screen.offer"))a.offers++;
        if(a.screen&&msg.getKey().equals("journey.crownatlas.front.patrol.screen.set"))a.orders++;
        if(!msg.getKey().equals("journey.crownatlas.front.patrol.bow.left"))return;
        var args=msg.getArgs();
        if(args.length==2&&"8".equals(String.valueOf(args[1])))a.read=Integer.parseInt(String.valueOf(args[0]));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event){
        var a=active;
        if(a==null||a.run==null||event.getEntity().level()!=a.level||event.getAmount()<=0||
                !(event.getSource().getDirectEntity() instanceof AbstractArrow arrow)||
                !(arrow.getOwner() instanceof RoadFighter g)||!a.run.equals(g.run()))return;
        check(g.slot()==REAR&&a.arrows.contains(arrow.getUUID())&&event.getEntity().getUUID().equals(a.ids[BANDIT]),
                "friendly damage or unobserved flight");
        if(!a.hurt)log("PBOW_HIT run="+a.run+" target=3 hpLoss="+event.getAmount()+" arrow="+arrow.getUUID());
        a.hurt=true;
    }
    private void count(ServerPlayer p,int expected){
        var found=new HashSet<UUID>();
        for(var g:level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(100),
                g->g.isAlive()&&run.equals(g.run())))
            check(g.slot()>=0&&g.slot()<4&&ids[g.slot()].equals(g.getUUID())&&found.add(g.getUUID()),"duplicate soldier");
        check(found.size()==expected,"wrong number of live bodies "+found.size());
    }
    void checkpoint(ReedFront f,ReedPatrol r){
        check(stopped&&!r.locked()&&batch.equals(f.batch())&&r.inService(f)&&owner.equals(r.owner())&&
                run.equals(r.run())&&!r.available(batch)&&r.order()==null&&r.hp(BANDIT)==0&&r.helping()&&
                r.bow(REAR)&&r.spent()==used&&used>0&&used<=8&&r.hp(0)==hp[0]&&r.hp(1)==hp[1],
                "changed rank, casualties or arrows");
        for(int i=0;i<3;i++)check(before[i].distanceToSqr(r.feet(i))<.16,"stored feet moved "+i);
    }
    private void fire(RoadFighter bow,ReedPatrol r){
        if(bow.isUsingItem()&&bow.getUseItem().is(Items.BOW)&&bow.getTicksUsingItem()>=8)drawing=true;
        check(bow.arrowsSpent()==r.spent()&&used<=r.spent()&&r.spent()<=used+1,"quiver diverged");
        if(used==r.spent())return;
        check(drawing&&ready&&!clear&&!helped&&r.spent()>0&&order!=null,"unearned arrow");
        var flight=level.getEntitiesOfClass(AbstractArrow.class,bow.getBoundingBox().inflate(5),a->a.getOwner()==bow);
        check(flight.size()==1,"no actual arrow on release");
        var arrow=flight.get(0);
        check(arrow.pickup==AbstractArrow.Pickup.DISALLOWED&&!arrow.shouldBeSaved()&&
                arrows.add(arrow.getUUID())&&arrow.getDeltaMovement().length()>1,"duplicate or recoverable shot");
        used=r.spent();
        log("PBOW_SHOT run="+run+" paid="+used+" left="+r.arrows()+" arrow="+arrow.getUUID());
    }
    private void observe(ServerPlayer p,ReedPatrol r){
        boolean present=true,stationary=true;
        if(screen&&!freed&&(step==Step.BRING||step==Step.APART)){
            if(r.order()!=null){
                check(!r.order().screen()&&r.spent()==0,"gather on two shoulders");
                grouped=true;boolean setPair=true;
                for(int i=0;i<2;i++){
                    if(level.getEntity(ids[i]) instanceof RoadFighter man&&man.isAlive()&&
                            man.position().distanceToSqr(r.order().post(i))<.49)continue;
                    setPair=false;
                }
                collect=setPair;
            }else if(grouped){
                check(step==Step.APART&&r.spent()==0,"lost original post");
                freed=true;
            }
        }else if(order==null&&r.order()!=null){
            check(p.isShiftKeyDown()&&step==Step.HOLD&&r.spent()==0,"unsignalled post");
            order=r.order();
            check(order.screen()==screen,"wrong formation");
            if(screen){
                Vec3 d=order.post(REAR).subtract(order.post(0));
                check(Math.abs(d.x-6.5)<1e-5&&Math.abs(d.z-2.7)<1e-5,"wrong depth or blocked centre "+d);
                var restored=ReedPatrol.read(r.save(new net.minecraft.nbt.CompoundTag()));
                check(!restored.locked()&&order.equals(restored.order())&&restored.spent()==0&&
                        run.equals(restored.run()),"screen round trip");
                intact=true;
                log("SCREEN_ORDER run="+run+" shield="+order.post(0)+" bow="+order.post(REAR)+" depth=6.5 width=2.7 nbt=true");
            }
        }
        if(order!=null&&!returned&&r.order()==null){
            check(clear&&!p.isShiftKeyDown()&&step==Step.RECALL,"abandoned watch");
            returned=true;
        }
        boolean set=order!=null&&!returned;
        for(int i=0;i<3;i++){
            var e=level.getEntity(ids[i]);
            if(e==null){
                check(different&&!rejoined||i==RUNNER&&feet[i]==null&&p.getX()>1070,"missing slot "+i);
                present=false;continue;
            }
            check(e instanceof RoadFighter g&&g.isAlive()&&g.owner().equals(owner)&&g.run().equals(run)&&
                    g.slot()==i&&g.detailSide()==1&&!g.raider(),"wrong patrol body "+i);
            var man=(RoadFighter)e;
            var at=man.position();
            if(i==RUNNER){
                check(man.getHealth()==6&&man.courier()&&man.isShiftKeyDown()!=r.helping()&&
                        man.getMainHandItem().is(Items.PAPER),"courier armed or wounded");
            }else{
                check(man.getHealth()>0&&man.getHealth()==r.hp(i)&&man.getHealth()<=hp[i],"soldier replaced "+i);
                hp[i]=r.hp(i);
                set&=order!=null&&at.distanceToSqr(order.post(i))<.85*.85;
                if(i==0)check(man.gear()==1&&man.getOffhandItem().is(Items.SHIELD),"no shield");
                else{
                    check(man.getOffhandItem().isEmpty()&&man.getItemBySlot(EquipmentSlot.CHEST).is(Items.CHAINMAIL_CHESTPLATE)&&
                            (man.getMainHandItem().is(Items.BOW)||man.getMainHandItem().is(Items.STONE_SWORD)),"wrong bow kit");
                    fire(man,r);
                }
            }
            if(feet[i]!=null){
                double d=at.subtract(feet[i]).horizontalDistance();
                check(d<1.6,"body jumped "+i);
                if(i!=RUNNER||helped)walked[i]+=d;
                stationary&=d<.012;
            }
            stationary&=man.onGround()&&at.distanceToSqr(r.feet(i))<.001;
            feet[i]=at;
        }
        if(!present)return;
        if(!first){
            first=true;
            log("PBOW_PAIR run="+run+" shield="+ids[0]+" archer="+ids[1]+" arrows=8");
        }
        if(set&&!ready&&level.getEntity(ids[BANDIT]) instanceof RoadFighter foe){
            double gap=feet[1].distanceTo(foe.position());
            check(foe.getHealth()==20&&gap>10&&gap<16&&r.spent()==0,"wrong line "+gap);
            if(screen){
                double shield=feet[0].distanceTo(foe.position());
                double leader=p.distanceTo(foe);
                check(leader>10&&shield<10&&shield<leader,"forward man failed to cover commander "+leader+"/"+shield);
                pressed=true;
                log("SCREEN_SPAN run="+run+" commander="+leader+" first="+shield+" rear="+gap);
            }
            count(p,4);ready=true;
            log("PBOW_HELD run="+run+" range="+gap+" hp=20 waiting=2");
        }
        if(!clear&&r.hp(BANDIT)==0){
            check(hurt&&used>0&&order!=null,"no damage from a real arrow");
            log("PBOW_CLEAR run="+run+" used="+used+" left="+r.arrows()+" raider=0");
            clear=true;
        }
        if(!helped&&r.helping()){
            check(clear&&returned&&p.getMainHandItem().isEmpty()&&feet[RUNNER].distanceToSqr(p.position())<3.25*3.25,
                    "aid out of reach");
            log("PBOW_AID run="+run+" runner="+ids[RUNNER]+" left="+r.arrows());helped=true;
        }
        armed=present;
        if(step==Step.WALK&&!stopped){
            pause=p.getX()<1001&&stationary&&p.onGround()&&p.position().distanceToSqr(feet[RUNNER])<144?pause+1:0;
            if(pause>=18){
                count(p,3);
                System.arraycopy(feet,0,before,0,3);stopped=true;
            }
        }
        if(different&&!rejoined){
            checkpoint(ReedFront.get(level),r);count(p,3);
            for(int i=0;i<3;i++)check(feet[i].distanceToSqr(before[i])<.16,"different live feet");
            log("PBOW_BACK run="+run+" archer="+ids[REAR]+" left="+r.arrows()+" feet=3");rejoined=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.START){start.sample(p);return;}
        if(step==Step.SAVE||p.isRemoved())return;
        if(level!=p.serverLevel()){
            check(stopped&&!different&&p.position().distanceToSqr(previous)<.04,"different world");
            level=p.serverLevel();different=true;
        }
        var f=ReedFront.get(level);var r=ReedPatrol.get(level);var b=VoyageBook.get(level);
        if(batch==null){
            batch=f.batch();
            check(run.equals(ReedPatrol.identity(batch,owner,1))&&r.arrows()==8&&p.getX()>1108,"wrong initial quiver");
            for(int i=0;i<4;i++)ids[i]=RoadFighter.id(level,run,i);
        }
        check(!f.locked()&&!r.locked()&&!b.locked()&&batch.equals(f.batch())&&run.equals(r.run())&&
                !r.available(batch)&&r.bow(REAR)&&f.service(owner,1).rank()==ReedService.Rank.CAPTAIN&&
                f.service(owner,1).merit()==2&&p.getUUID().equals(owner)&&p.isAlive()&&!p.isPassenger()&&
                p.getInventory().isEmpty()&&!p.getAbilities().mayfly&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                b.escorts.live(owner)==null&&b.contract(owner)==null&&b.coins(owner)==6&&
                level.getGameTime()==level.getDayTime(),"unexpected march state");
        if(previous!=null)check(p.position().subtract(previous).horizontalDistance()<1.35,"skipped road");
        previous=p.position();shift=p.isShiftKeyDown();
        if(r.active()){
            check(r.inService(f)&&!home,"expired command");
            observe(p,r);
        }else{
            check(rejoined&&r.rescue()==Rescue.SAFE&&r.view(batch,owner,1).state()==State.HOME&&
                    r.hp(BANDIT)==0&&r.hp(0)==hp[0]&&r.hp(1)==hp[1]&&r.spent()==used&&
                    ReedPatrolMarch.arrived(p.position())&&ReedPatrolMarch.arrived(r.feet(RUNNER))&&
                    walked[0]>140&&walked[1]>140&&walked[2]>50,"unfinished escort");
            count(p,0);
            if(!home)log("PBOW_HOME run="+run+" left="+r.arrows()+" shield="+walked[0]+" bow="+walked[1]+
                    " runner="+walked[2]+" rescue=SAFE issued=1");
            home=true;
        }
    }
    private void move(Step next){step=next;age=0;clicked=false;}
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> shot,String name,boolean aim){
        if(!writing&&!aim)return false;
        writing=!shot.test(mc,prefix+name);return !writing;
    }
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.29)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean road(Minecraft mc,int d){var a=road.at(3,d);return go(mc,a.x(),a.z());}
    private RoadFighter body(Minecraft mc,int i){
        for(var e:mc.level.entitiesForRendering())if(e instanceof RoadFighter g&&g.isAlive()&&g.getUUID().equals(ids[i]))return g;
        return null;
    }
    private boolean look(Minecraft mc,int slot){
        var g=body(mc,slot);
        return g!=null&&walk.face(mc,g.getX(),g.getY()+1.25,g.getZ());
    }
    private void inspect(Minecraft mc,int slot,boolean hold){
        var p=mc.player;var g=body(mc,slot);
        if(clicked||g==null||age<(screen?11:7))return;
        if(p.distanceTo(g)>(step==Step.ASK_SHAPE||step==Step.HOLD&&screen?3.04:2.5)){walk.go(mc,g.getX(),g.getZ(),2.1);return;}
        mc.options.keyShift.setDown(hold);
        if(!look(mc,slot)||shift!=hold||p.isShiftKeyDown()!=hold||!p.onGround()||
                p.getDeltaMovement().horizontalDistance()>.004||!(mc.hitResult instanceof EntityHitResult hit)||
                hit.getEntity()!=g||!p.hasLineOfSight(g)||!p.getMainHandItem().isEmpty())return;
        clicked=true;KeyMapping.click(mc.options.keyUse.getKey());
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.START){
            start.drive(mc,(game,key)->shot.test(game,key.replace("regional_patrol_order_",prefix)));
            if(start.atFork()!=null){run=start.atFork();move(Step.COLUMN);}
            return false;
        }
        if(step==Step.SAVE){if(reload.rejoin(mc))move(Step.AGAIN);return false;}
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keySprint.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown((step==Step.HOLD&&order==null||step==Step.BRING&&!grouped)&&clicked);
        if(++age%225==0)log("PBOW_WAIT step="+step+" feet="+mc.player.position()+" shield="+feet[0]+
                " archer="+feet[1]+" draw="+drawing+" used="+used+" hit="+hurt+" check="+read);
        check(age<1250,"bow patrol stalled "+step+" "+mc.player.position());
        switch(step){
            case COLUMN->{if(road(mc,point)){
                if(point==92)move(Step.LOOK);else point=Math.max(92,point-20);
            }}
            case LOOK->{if(snap(mc,shot,"pair",armed&&age>=12&&look(mc,REAR)))move(screen?Step.BRING:Step.HOLD);}
            case BRING->{inspect(mc,0,true);if(collect)move(Step.APART);}
            case APART->{if(age>10)inspect(mc,REAR,false);if(freed)move(Step.MARK);}
            case MARK->{if(go(mc,1042.25,39.9))move(Step.ASK_SHAPE);}
            case ASK_SHAPE->{
                inspect(mc,REAR,false);
                if(clicked&&offers==1&&read==8){
                    log("SCREEN_ASK run="+run+" arrows=8 order=false");
                    read=-1;move(Step.HOLD);
                }
            }
            case HOLD->{inspect(mc,screen?REAR:0,true);if(order!=null&&(!screen||orders==1))move(Step.WATCH);}
            case WATCH->{if(snap(mc,shot,"held",ready&&look(mc,screen?0:REAR)))move(Step.OFFSET);}
            // Approach on the northern verge. The captain stays out of
            // the archer's line on the southern shoulder of the road.
            case OFFSET->{if(go(mc,screen?1042.1:1041.5,36.5))move(screen?Step.AIM:Step.LURE);}
            case LURE->{if(go(mc,1038.5,36.5))move(Step.AIM);}
            case AIM->{
                boolean face=look(mc,REAR);
                if(snap(mc,shot,"aim",face&&drawing))move(Step.BACK);
            }
            case BACK->{if(used>0&&go(mc,1049.5,36.5))move(Step.FIGHT);}
            case FIGHT->{
                if(!clear)look(mc,BANDIT);
                else if(snap(mc,shot,"clear",look(mc,REAR)))move(Step.RECALL);
            }
            case RECALL->{inspect(mc,REAR,false);if(returned)move(Step.CHECK);}
            case CHECK->{if(age>10)inspect(mc,REAR,false);if(read>=0&&clicked)move(Step.COUNT);}
            case COUNT->{
                check(read==8-used,"wrong arrow count after firing");
                if(snap(mc,shot,"count",look(mc,REAR))){
                    log("PBOW_COUNT run="+run+" shown="+read+" left="+(8-used));point=80;move(Step.ROAD);
                }
            }
            case ROAD->{if(road(mc,point)){if(point==70)move(Step.AID);else point=70;}}
            case AID->{inspect(mc,RUNNER,false);if(helped)move(Step.WALK);}
            case WALK->{if(road(mc,50)&&snap(mc,shot,"rescue",stopped&&look(mc,RUNNER))){
                reload=AtlasSmokeFreeMarchSave.bowDetail(mc,save,scratch,seed,this);move(Step.SAVE);
            }}
            case AGAIN->{if(snap(mc,shot,"again",rejoined&&age>=14&&look(mc,REAR))){point=40;move(Step.END);}}
            case END->{if(road(mc,point)){if(point==0)move(Step.HOME);else point-=20;}}
            case HOME->{if(snap(mc,shot,"home",home&&age>=14))move(Step.DONE);}
            case DONE->{return age>=8&&mc.screen==null;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(home&&hurt&&reload.done()&&read==8-used&&used==arrows.size()&&p.getInventory().isEmpty()&&step==Step.DONE,
                "incomplete bow patrol");
        if(screen){
            check(pressed&&intact&&freed&&offers>=1&&orders==1,"missing screen confirmation");
            log("REGIONAL_PATROL_SCREEN_OK run="+run+" formations=1 roundtrip=true rescue=SAFE");
        }
        active=null;
        log("REGIONAL_PATROL_BOW_OK batch="+batch+" run="+run+" paid="+used+" left="+read+" prior=2 silver=6 natural=true");
    }
}
