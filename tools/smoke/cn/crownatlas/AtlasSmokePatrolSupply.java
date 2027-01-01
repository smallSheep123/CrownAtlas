package cn.crownatlas;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.ReedPatrol.*;
import static cn.crownatlas.ReedBeacon.CASK;

/** Both paths issue the real mixed detail and fetch four ordinary arrows
 * from the lookout. Only REARM begins with a declared prior-shot fixture.
 * Quiet handoff, actual releases, hits and reloads have no substitutes. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePatrolSupply implements AtlasSmokeRegional {
    private enum Step { START, FORK, UP, TURN, BARREL, OPEN, TAKE, RETRACE, DOWN, COLUMN, HOLD, SET,
        NORTH, LURE, AIM, BACK, FIGHT, WALK, ASK, OFFER, CONFIRM, FILLED, LOGOUT, SAVE, AGAIN, RECALL, DONE }
    private AtlasSmokePatrolOrder start;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line road=CoachMotion.route(3,158);
    private static volatile AtlasSmokePatrolSupply active;
    private final UUID owner;
    private final Path save;
    private final String scratch,prefix;
    private final long seed;
    private final boolean dry;
    private final int previous;
    private final UUID[] ids=new UUID[4];
    private final HashSet<UUID> flights=new HashSet<>();
    private volatile Step step=Step.START;
    private volatile UUID run;
    private volatile boolean stock,packed,shift,stationed,armed,drawing,hurt,clear,paid,returned;
    private volatile int shots,given;
    private volatile ReedOrder line;
    private ServerLevel level;
    private UUID batch;
    private Vec3 last;
    private int age,metres,still,asked,receipt;
    private boolean clicked,writing;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokePatrolSupply(ServerPlayer p,Path save,String scratch,long seed,boolean dry){
        this.dry=dry;previous=dry?8:0;
        prefix=dry?"regional_patrol_rearm_":"regional_patrol_supply_";
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();level=p.serverLevel();
        start=new AtlasSmokePatrolOrder(p,save,scratch,seed,true);
        active=this;
    }
    @Override public List<String> frames(){
        var route=dry?List.of("choice","terms","issue","stores","empty","offer","filled","again","held","aim","hit"):
                List.of("choice","terms","issue","stores","held","aim","clear","offer","filled","again");
        return route.stream().map(k->prefix+k).toList();
    }
    private boolean beforeFight(){return dry&&!returned;}
    private int cost(){return Math.min(4,previous+shots);}
    private int stockLeft(){return 8+given-previous-shots;}
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void capture(ClientChatReceivedEvent.System e){
        var a=active;
        if(a!=null)a.message(e);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void impact(LivingDamageEvent e){
        var a=active;
        if(a!=null)a.damage(e);
    }
    private void message(ClientChatReceivedEvent.System e){
        if(!(e.getMessage().getContents() instanceof TranslatableContents t)||
                !t.getKey().startsWith("journey.crownatlas.front.patrol.bow."))return;
        boolean preview=t.getKey().endsWith(".give");
        if(!preview&&!t.getKey().endsWith(".filled"))return;
        int amount=cost(),expected=8-previous-shots+(preview?0:amount);
        check(amount>0&&t.getArgs().length==2&&Integer.toString(amount).equals(String.valueOf(t.getArgs()[0]))&&
                Integer.toString(expected).equals(String.valueOf(t.getArgs()[1])),"wrong offer/receipt quantities");
        if(preview)asked++;else receipt++;
    }
    private void damage(LivingDamageEvent e){
        if(run==null||e.getEntity().level()!=level||e.getAmount()<=0||
                !(e.getSource().getDirectEntity() instanceof AbstractArrow a)||
                !(a.getOwner() instanceof RoadFighter f)||!run.equals(f.run()))return;
        check(e.getEntity().getUUID().equals(ids[BANDIT])&&f.getUUID().equals(ids[REAR])&&
                flights.contains(a.getUUID())&&(!dry||returned),"stray or unobserved missile");
        if(!hurt)log("FLETCH_HIT run="+run+" arrow="+a.getUUID()+" hpLoss="+e.getAmount());
        hurt=true;
    }
    private void first(ServerPlayer p,ReedPatrol r){
        batch=r.batch();
        check(run.equals(ReedPatrol.identity(batch,owner,1))&&p.getX()>1108&&r.bow(REAR)&&
                r.supplied()==0&&r.spent()==0&&r.arrows()==8&&p.getInventory().isEmpty(),"not a fresh mixed column");
        for(int i=0;i<=BANDIT;i++)ids[i]=RoadFighter.id(level,run,i);
        if(dry){
            // AtlasSmokePatrolOrder has verified an isolated, newly created
            // scratch save. Debit the eight historical receipts on this same
            // idle archer before today's encounter. Never add arrows or hits.
            var f=(RoadFighter)level.getEntity(ids[REAR]);
            check(Boolean.getBoolean("atlas.smoke")&&f!=null&&f.isAlive()&&!f.isUsingItem()&&f.arrowsSpent()==0&&
                    f.getMainHandItem().is(Items.BOW)&&r.order()==null&&r.hp(BANDIT)==20,"dry fixture context");
            for(int n=1;n<=8;n++)check(r.shot(run,REAR,n),"dry history");
            f.resumeQuiver(8);
            var prior=r.save(new CompoundTag());
            var old=ReedPatrol.read(prior);
            check(!prior.contains("bowSupply")&&!old.locked()&&old.arrows()==0&&
                    f.getMainHandItem().is(Items.STONE_SWORD),"old empty quiver");
        }
        log("FLETCH_PAIR run="+run+" archer="+ids[REAR]+" fixture="+(dry?"priorEight":"none")+" left="+r.arrows());
    }
    private static boolean store(BarrelBlockEntity box,boolean taken){
        var bread=box.getItem(0);var stack=box.getItem(1);
        return bread.is(Items.BREAD)&&bread.getCount()==2&&
                (taken?stack.isEmpty():ReedSupply.plain(stack)&&stack.getCount()==4);
    }
    boolean inventory(ServerPlayer p){
        int n=4-given;
        var hand=p.getInventory().getItem(1);
        return n==0?p.getInventory().isEmpty():ReedSupply.plain(hand)&&hand.getCount()==n&&
                p.getInventory().save(new net.minecraft.nbt.ListTag()).size()==1;
    }
    void checkpoint(ReedFront f,ReedPatrol r){
        check(paid&&!r.locked()&&batch.equals(f.batch())&&r.inService(f)&&run.equals(r.run())&&
                owner.equals(r.owner())&&r.bow(REAR)&&r.spent()==previous+shots&&r.supplied()==given&&
                r.arrows()==stockLeft()&&r.hp(0)>0&&r.hp(REAR)>0&&r.hp(BANDIT)==(dry?20:0)&&
                line!=null&&line.equals(r.order()),"lost paid quiver or post");
    }
    void disk(ReedFront f,ReedPatrol r,CompoundTag player){
        checkpoint(f,r);
        var bag=player.getList("Inventory",Tag.TAG_COMPOUND);
        int left=4-given;
        check(left==0?bag.isEmpty():bag.size()==1&&bag.getCompound(0).getByte("Slot")==1&&
                ReedSupply.plain(ItemStack.of(bag.getCompound(0)))&&bag.getCompound(0).getByte("Count")==left,
                "hand was refunded or charged twice");
        log("FLETCH_DISK world="+scratch+" run="+run+" player="+left+" quiver="+r.arrows()+" spent="+r.spent());
    }
    private void fire(RoadFighter f,ReedPatrol r){
        if(f.isUsingItem()&&f.getUseItem().is(Items.BOW)&&f.getTicksUsingItem()>=8)drawing=true;
        check(f.arrowsSpent()==r.spent(),"unbilled arrow");
        if(r.spent()==previous+shots)return;
        check(drawing&&armed&&(!dry||returned)&&line!=null&&r.spent()==previous+shots+1,"unearned release");
        var live=level.getEntitiesOfClass(AbstractArrow.class,f.getBoundingBox().inflate(5),a->a.getOwner()==f);
        check(live.size()==1,"missing single physical arrow");
        var a=live.get(0);
        check(!a.shouldBeSaved()&&a.pickup==AbstractArrow.Pickup.DISALLOWED&&
                flights.add(a.getUUID())&&a.getDeltaMovement().length()>1,"replayed release");
        shots++;
        log("FLETCH_SHOT run="+run+" n="+shots+" left="+r.arrows()+" arrow="+a.getUUID());
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.START){start.sample(p);return;}
        if(step==Step.SAVE||p.isRemoved())return;
        if(level!=p.serverLevel()){
            check(!returned&&paid&&step==Step.AGAIN&&p.position().distanceToSqr(last)<.04,"unexpected login");
            level=p.serverLevel();
        }
        var r=ReedPatrol.get(level);var front=ReedFront.get(level);var b=VoyageBook.get(level);
        if(batch==null)first(p,r);
        check(r.inService(front)&&run.equals(r.run())&&owner.equals(p.getUUID())&&owner.equals(r.owner())&&
                r.hp(0)>0&&r.hp(REAR)>0&&r.bow(REAR)&&front.service(owner,1).merit()==2&&
                !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&p.isAlive()&&!p.isPassenger()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                level.getGameTime()==level.getDayTime()&&(last==null||p.position().subtract(last).horizontalDistance()<1.35),
                "invalid party, purse, stride or clock");
        last=p.position();shift=p.isShiftKeyDown();
        var bow=(RoadFighter)level.getEntity(ids[REAR]);
        var shield=(RoadFighter)level.getEntity(ids[0]);
        if((bow==null||shield==null)&&step==Step.AGAIN&&!returned)return;
        check(bow!=null&&shield!=null&&bow.isAlive()&&shield.isAlive()&&bow.slot()==REAR&&shield.slot()==0&&
                shield.getOffhandItem().is(Items.SHIELD)&&run.equals(bow.run())&&run.equals(shield.run())&&
                owner.equals(bow.owner())&&bow.detailSide()==1,"missing or replaced mixed patrol");
        if(!stock&&step==Step.BARREL&&p.getInventory().isEmpty()&&level.getBlockEntity(CASK) instanceof BarrelBlockEntity box&&
                store(box,false))stock=true;
        if(!packed&&stock&&inventory(p)&&level.getBlockEntity(CASK) instanceof BarrelBlockEntity box&&store(box,true)){
            log("FLETCH_STORES run="+run+" arrows=4 breadLeft=2 silver=6");packed=true;
        }
        if(r.supplied()!=given){
            check(step==Step.CONFIRM&&packed&&!paid&&shift&&r.supplied()==cost()&&p.hasLineOfSight(bow)&&
                    p.distanceTo(bow)<=3.25&&bow.getMainHandItem().is(Items.BOW)&&line!=null,"unrequested supply");
            given=r.supplied();
            check(inventory(p)&&given>0&&given<=4&&r.arrows()==stockLeft(),"lost or free arrows");
            log("FLETCH_PAID run="+run+" archer="+ids[REAR]+" given="+given+" player="+(4-given)+
                    " quiver="+r.arrows()+" spent="+r.spent());
            paid=true;
        }
        if(packed)check(inventory(p),"wrong carried balance");
        fire(bow,r);
        check(r.arrows()==stockLeft()&&r.arrows()>=0&&r.arrows()<=8,"quiver changed without a release");
        if(line==null&&r.order()!=null){
            check(step==Step.HOLD&&shift&&!r.order().screen()&&p.getMainHandItem().isEmpty(),"invalid post order");
            line=r.order();
        }else if(line!=null&&r.order()==null){
            check(step==Step.RECALL&&returned&&dry&&!shift&&p.getMainHandItem().isEmpty(),"premature recall");
            stationed=false;line=null;
        }
        if(line!=null){
            boolean at=bow.onGround()&&shield.onGround()&&bow.position().distanceToSqr(line.post(REAR))<.85*.85&&
                    shield.position().distanceToSqr(line.post(0))<.85*.85;
            if(at&&!stationed&&level.getEntity(ids[BANDIT]) instanceof RoadFighter enemy){
                double gap=bow.distanceTo(enemy);
                check(r.hp(BANDIT)==20&&shots==0&&(beforeFight()?gap>25&&r.arrows()==0&&
                        bow.getMainHandItem().is(Items.STONE_SWORD):gap>10&&gap<16&&bow.getMainHandItem().is(Items.BOW)),
                        "unexpected range or arm at post "+gap);
                if(!beforeFight())armed=true;
                log("FLETCH_POST run="+run+" dry="+beforeFight()+" range="+gap+" arrows="+r.arrows());
                stationed=true;
            }
            if(step==Step.AGAIN&&!returned&&at){
                checkpoint(front,r);
                var all=new HashSet<UUID>();
                for(var g:level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(90),
                        g->g.isAlive()&&run.equals(g.run())&&g.slot()<RUNNER))
                    check(all.add(g.getUUID()),"duplicated soldier");
                check(all.size()==2&&bow.getMainHandItem().is(Items.BOW)&&bow.arrowsSpent()==r.spent(),
                        "changed detail or weapon on rejoin");
                log("FLETCH_BACK run="+run+" archer="+ids[REAR]+" player="+(4-given)+" quiver="+r.arrows());
                returned=true;
            }
            if(step==Step.FIGHT&&at&&r.hp(BANDIT)==0&&hurt&&!clear){
                if(++still>=46){
                    log("FLETCH_CLEAR run="+run+" shots="+shots+" left="+r.arrows());clear=true;
                }
            }
        }
    }

    private void next(Step s){step=s;age=0;clicked=false;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String label,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,prefix+label);return !writing;
    }
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.29)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean road(Minecraft mc,int point){var a=road.at(3,point);return go(mc,a.x(),a.z());}
    private RoadFighter body(Minecraft mc,int i){
        for(var e:mc.level.entitiesForRendering())if(e instanceof RoadFighter f&&f.isAlive()&&f.getUUID().equals(ids[i]))return f;
        return null;
    }
    private boolean face(Minecraft mc,int i){
        var f=body(mc,i);return f!=null&&walk.face(mc,f.getX(),f.getY()+1.25,f.getZ());
    }
    private void inspect(Minecraft mc,int slot,boolean crouch,boolean carrying){
        var p=mc.player;var f=body(mc,slot);
        int hand=carrying?1:0;
        if(p.getInventory().selected!=hand){
            if(age%6==1)KeyMapping.click(mc.options.keyHotbarSlots[hand].getKey());
            return;
        }
        if(clicked||f==null||age<12)return;
        if(p.distanceTo(f)>2.5){walk.go(mc,f.getX(),f.getZ(),2.1);return;}
        mc.options.keyShift.setDown(crouch);
        if(!face(mc,slot)||shift!=crouch||p.isShiftKeyDown()!=crouch||!p.onGround()||
                p.getDeltaMovement().horizontalDistance()>.004||!(mc.hitResult instanceof EntityHitResult h)||
                h.getEntity()!=f||!p.hasLineOfSight(f)||
                !(carrying?ReedSupply.plain(p.getMainHandItem()):p.getMainHandItem().isEmpty()))return;
        clicked=true;KeyMapping.click(mc.options.keyUse.getKey());
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.START){
            start.drive(mc,(game,key)->shot.test(game,key.replace("regional_patrol_order_",prefix)));
            if(start.atFork()!=null){run=start.atFork();next(Step.FORK);}
            return false;
        }
        if(step==Step.SAVE){
            if(mc.getSingleplayerServer()==null){start=null;level=null;}
            if(reload.rejoin(mc))next(Step.AGAIN);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keySprint.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown((step==Step.HOLD||step==Step.CONFIRM)&&clicked);
        if(++age%200==0)log("FLETCH_WAIT step="+step+" feet="+p.position()+" post="+line+" draw="+drawing+
                " shots="+shots+" hit="+hurt+" asked="+asked+" receipt="+receipt+" given="+given+" clear="+clear);
        check(age<1450,"patrol supply stalled "+step+" "+p.position());
        switch(step){
            case FORK->{if(road(mc,130))next(Step.UP);}
            case UP->{if(go(mc,1080.5,84.5))next(Step.TURN);}
            case TURN->{if(go(mc,1066.5,84.5))next(Step.BARREL);}
            case BARREL->{
                if(go(mc,1061.5,84.5)&&stock&&age>6&&p.getMainHandItem().isEmpty()&&
                        walk.face(mc,CASK.getX()+.5,CASK.getY()+.5,CASK.getZ()+.5)&&
                        mc.hitResult instanceof BlockHitResult hit&&hit.getBlockPos().equals(CASK)){
                    mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);next(Step.OPEN);
                }
            }
            case OPEN->{
                if(age<10||!(mc.screen instanceof ContainerScreen screen))break;
                var m=screen.getMenu();
                check(m.getRowCount()==3&&m.getCarried().isEmpty()&&m.getSlot(0).getItem().is(Items.BREAD)&&
                        m.getSlot(0).getItem().getCount()==2&&ReedSupply.plain(m.getSlot(1).getItem())&&
                        m.getSlot(1).getItem().getCount()==4&&p.getInventory().isEmpty(),"wrong lookout supplies");
                for(int i=2;i<27;i++)check(!m.getSlot(i).hasItem(),"extra lookout supplies");
                if(photo(mc,shot,"stores",true)){
                    mc.gameMode.handleInventoryMouseClick(m.containerId,1,1,ClickType.SWAP,p);next(Step.TAKE);
                }
            }
            case TAKE->{
                if(age>=8&&packed&&mc.screen instanceof ContainerScreen screen&&
                        p.getInventory().getItem(1).is(Items.ARROW)&&!screen.getMenu().getSlot(1).hasItem()){
                    screen.onClose();next(Step.RETRACE);
                }
            }
            case RETRACE->{if(go(mc,1080.5,84.5))next(Step.DOWN);}
            case DOWN->{if(road(mc,130)){metres=dry?120:110;next(Step.COLUMN);}}
            case COLUMN->{if(road(mc,metres)){
                if(beforeFight()||metres==92)next(Step.HOLD);else metres=92;
            }}
            case HOLD->{if(line==null)inspect(mc,0,true,false);else next(Step.SET);}
            case SET->{if(photo(mc,shot,beforeFight()?"empty":"held",stationed&&age>=10&&face(mc,REAR)))
                next(beforeFight()?Step.WALK:Step.NORTH);}
            // Approach on the same northern verge as regional_patrol_bow.
            case NORTH->{if(go(mc,1041.5,36.5))next(Step.LURE);}
            case LURE->{if(go(mc,1038.5,36.5))next(Step.AIM);}
            case AIM->{
                boolean aimed=face(mc,REAR);
                if(photo(mc,shot,"aim",aimed&&drawing))next(Step.BACK);
            }
            case BACK->{if(shots>0&&go(mc,1049.5,36.5))next(Step.FIGHT);}
            case FIGHT->{
                if(dry){
                    if(photo(mc,shot,"hit",hurt&&face(mc,REAR)))next(Step.DONE);
                }else if(!clear)face(mc,BANDIT);
                else if(photo(mc,shot,"clear",face(mc,REAR)))next(Step.WALK);
            }
            case WALK->{var at=line.post(REAR);if(go(mc,at.x+1.8,at.z))next(Step.ASK);}
            case ASK->{inspect(mc,REAR,false,true);if(clicked&&asked==1)next(Step.OFFER);}
            case OFFER->{
                if(photo(mc,shot,"offer",age>=7&&!paid&&face(mc,REAR))){
                    log("FLETCH_OFFER run="+run+" given="+cost()+" player=4 quiver="+stockLeft());
                    next(Step.CONFIRM);
                }
            }
            case CONFIRM->{inspect(mc,REAR,true,true);if(clicked&&receipt==1&&paid)next(Step.FILLED);}
            case FILLED->{if(photo(mc,shot,"filled",age>=6&&face(mc,REAR)))next(Step.LOGOUT);}
            case LOGOUT->{
                if(p.getInventory().selected!=0){
                    if(age%6==1)KeyMapping.click(mc.options.keyHotbarSlots[0].getKey());
                }else if(age>15&&p.getMainHandItem().isEmpty()&&p.onGround()&&mc.screen==null&&
                        p.getDeltaMovement().horizontalDistance()<.004){
                    reload=AtlasSmokeFreeMarchSave.fletching(mc,save,scratch,seed,this);next(Step.SAVE);
                }
            }
            case AGAIN->{if(photo(mc,shot,"again",returned&&age>=14&&face(mc,REAR)))next(dry?Step.RECALL:Step.DONE);}
            case RECALL->{
                if(line!=null)inspect(mc,REAR,false,false);else{metres=110;next(Step.COLUMN);}
            }
            case DONE->{return age>=8&&mc.screen==null;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var r=ReedPatrol.get(p.serverLevel());
        check(step==Step.DONE&&packed&&reload.done()&&paid&&returned&&asked==1&&receipt==1&&inventory(p)&&
                (dry?given==4:clear&&given==Math.min(shots,4))&&given>0&&shots>0&&shots==flights.size()&&hurt&&
                r.supplied()==given&&r.arrows()==stockLeft()&&r.spent()==previous+shots&&run.equals(r.run())&&
                VoyageBook.get(p.serverLevel()).coins(owner)==6,"incomplete patrol resupply");
        log("REGIONAL_PATROL_SUPPLY_OK run="+run+" dry="+dry+" given="+given+" spent="+(previous+shots)+
                " player="+(4-given)+" quiver="+stockLeft()+" shots="+shots+" silver=6 rejoined=true");
        active=null;start=null;level=null;
    }
}
