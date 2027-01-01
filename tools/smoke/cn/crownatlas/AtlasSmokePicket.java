package cn.crownatlas;

import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;
import static java.lang.Math.*;

/** No contract, mule, allies or injected kit. Walk up the east road, fight
 * the same three sentries seen at the fork and choose one field recovery. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePicket implements AtlasSmokeRegional {
    private static volatile AtlasSmokePicket active;
    private static final List<String> PHOTOS=List.of("regional_picket_armed","regional_picket_watch",
            "regional_picket_fight","regional_picket_far","regional_picket_choice","regional_picket_taken");
    private static final AABB CAMP=new AABB(48,65,-32,138,107,44);
    @Override public List<String> frames(){return PHOTOS;}
    private final UUID owner;
    private final AtlasSmokeRiposte probe;
    private final int purse;
    private Vec3 last;
    private double walked;
    private float lowest=20;
    private long relief,receipt;
    private UUID recovery;
    private int ticks,paid,wear,defending;
    private int arrows,drawTicks,overlap;
    private final int oldDamage,oldBlocks;
    private int cuts,shafts,blockedCuts,blockedArrows,landed,openings,wide;
    private float steel,archery;
    private final java.util.Set<UUID> winding=new java.util.HashSet<>();
    private double spread;
    private volatile int seller=-1,remaining=3;
    private volatile Map<Integer,UUID> sentries;
    private volatile boolean claimed;
    AtlasSmokePicket(ServerPlayer p){this(p,6);}
    // A traveller returning from a paid ride has only enough for a sword.
    // No shield, virtual purchases or inventory assumptions from later legs.
    AtlasSmokePicket(ServerPlayer p,int purse){
        probe=new AtlasSmokeRiposte(p,purse==6?"picket":"day");
        this.purse=purse;
        owner=p.getUUID();last=p.position();
        oldDamage=p.getStats().getValue(Stats.CUSTOM.get(Stats.DAMAGE_TAKEN));
        oldBlocks=p.getStats().getValue(Stats.CUSTOM.get(Stats.DAMAGE_BLOCKED_BY_SHIELD));
        var book=VoyageBook.get(p.serverLevel());
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.serverLevel().getDifficulty()==Difficulty.NORMAL&&
                (purse==4||purse==6)&&p.getInventory().isEmpty()&&!book.locked()&&book.coins(owner)==purse&&book.escorts.live(owner)==null&&
                RoadCamp.state(p.serverLevel())==3,"need a fresh solo survival world");
        active=this;
    }
    private boolean accounts(ServerPlayer p,RoadFighter f){
        return owner.equals(p.getUUID())&&owner.equals(f.owner())&&p.level()==f.level()&&
                sentries!=null&&f.getUUID().equals(sentries.get(f.getId()));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var run=active;
        if(run==null||e.isCanceled()||e.getEntity().level().isClientSide||e.getAmount()<=0)return;
        var source=e.getSource();
        if(e.getEntity() instanceof RoadFighter f&&source.getDirectEntity() instanceof ServerPlayer p&&run.accounts(p,f)){
            run.landed++;return;
        }
        if(!(e.getEntity() instanceof ServerPlayer p)||!(source.getEntity() instanceof RoadFighter f)||!run.accounts(p,f))return;
        if(source.getDirectEntity()==f){run.cuts++;run.steel+=e.getAmount();}
        else if(source.getDirectEntity() instanceof Arrow){run.shafts++;run.archery+=e.getAmount();}
        else return;
        log("SOLO_CONTACT slot="+f.slot()+" range="+p.distanceTo(f)+" amount="+e.getAmount()+" shield="+p.isBlocking());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void block(ShieldBlockEvent e){
        var run=active;
        var source=e.getDamageSource();
        if(run==null||e.isCanceled()||e.getBlockedDamage()<=0||!(e.getEntity() instanceof ServerPlayer p)||
                !(source.getEntity() instanceof RoadFighter f)||!run.accounts(p,f))return;
        if(source.getDirectEntity()==f)run.blockedCuts++;
        else if(source.getDirectEntity() instanceof Arrow)run.blockedArrows++;
        else return;
        log("SOLO_BLOCK slot="+f.slot()+" amount="+e.getBlockedDamage()+" shield="+p.isBlocking());
    }
    private boolean kit(Player p){
        return p.getInventory().countItem(Items.IRON_SWORD)==1&&
                p.getInventory().countItem(Items.SHIELD)==(purse==6?1:0)&&
                (purse==6?p.getOffhandItem().is(Items.SHIELD):p.getOffhandItem().isEmpty());
    }
    private static boolean oneBow(Player p){
        var bag=p.getInventory();
        if(bag.countItem(Items.BOW)!=1||bag.countItem(Items.STONE_SWORD)!=0||bag.countItem(Items.ARROW)!=0)return false;
        for(var stack:bag.items)if(stack.is(Items.BOW))return stack.getMaxDamage()-stack.getDamageValue()==64;
        return false;
    }
    private static boolean unsigned(Company c){
        return c!=null&&!c.active()&&c.count()==0&&c.run==null&&c.delivered==0&&c.failed==0&&
                c.last==Result.NONE&&c.dead==0&&c.food==0&&!c.spoils;
    }
    private void camp(ServerPlayer p){
        var level=p.serverLevel();
        if(sentries==null){
            if(p.getX()<45)return;
            var bodies=level.getEntitiesOfClass(RoadFighter.class,CAMP,RoadFighter::raider);
            if(bodies.size()<3)return;
            var roster=new HashMap<Integer,UUID>();
            int slots=0;
            for(var f:bodies){
                check(f.isAlive()&&f.onWatch()&&owner.equals(f.owner())&&f.getHealth()==FULL&&
                        f.getMainHandItem().is(f.slot()==BOWMAN?Items.BOW:Items.STONE_SWORD),"bad sentry");
                roster.put(f.getId(),f.getUUID());slots|=1<<(f.slot()-GUARDS);
                probe.watch(f);
            }
            check(p.getX()<75&&slots==7&&roster.size()==3,"duplicate or late sentry");
            sentries=Map.copyOf(roster);
            log("SOLO_WATCH beforeFork=true feet="+p.position()+" bodies="+sentries);
        }
        int live=RoadCamp.state(level);
        check(live>=0&&live<=remaining,"camp repopulated");
        Vec3 first=null,second=null;
        for(var body:sentries.entrySet()){
            var entity=level.getEntity(body.getValue());
            if(entity instanceof RoadFighter f&&f.isAlive()){
                check(f.getId()==body.getKey()&&f.onWatch()&&owner.equals(f.owner())&&
                        f.getHealth()==RoadCamp.get(level).hp(f.slot()),"replacement or mismatched defender");
                if(f.pose()!=cn.crownatlas.combat.Duelist.Pose.WINDUP)winding.remove(f.getUUID());
                else if(winding.add(f.getUUID())){
                    openings++;
                    if(f.distanceTo(p)>RoadMelee.REACH)wide++;
                    log("SOLO_WINDUP slot="+f.slot()+" range="+f.distanceTo(p)+" shield="+p.isBlocking());
                }
                if(f.slot()==BOWMAN){
                    arrows=max(arrows,f.arrowsSpent());
                    if(f.isUsingItem()&&f.getUseItem().is(Items.BOW))drawTicks++;
                }else if(f.distanceToSqr(p)<36){
                    var direction=f.position().subtract(p.position()).multiply(1,0,1).normalize();
                    if(f.slot()==GUARDS)first=direction;else second=direction;
                }
            }
        }
        if(first!=null&&second!=null){
            overlap++;
            spread=max(spread,toDegrees(acos(max(-1,min(1,first.dot(second))))));
        }
        if(live<remaining){
            log("SOLO_DOWN left="+live+" feet="+p.position()+" hp="+p.getHealth());
            if(live==0){
                probe.finish();
                relief=RoadCamp.get(level).save(new CompoundTag()).getLong("relief");
                var grant=RoadCamp.get(level).find();
                check(grant!=null&&owner.equals(grant.owner())&&grant.attempt()==relief,"no field recovery after clear");
                recovery=grant.run();
                check(relief>level.getGameTime()&&relief-level.getGameTime()<=RoadCamp.PEACE,"invalid field cooldown");
            }
            remaining=live;
        }
    }
    private void tactics(ServerPlayer p){
        var data=p.getStats();
        log("SOLO_TACTICS overlap6="+overlap+" widestDegrees="+round(spread)+" arrows="+arrows+
                " drawTicks="+drawTicks+" damage="+(data.getValue(Stats.CUSTOM.get(Stats.DAMAGE_TAKEN))-oldDamage)/10.0+
                " shield="+(data.getValue(Stats.CUSTOM.get(Stats.DAMAGE_BLOCKED_BY_SHIELD))-oldBlocks)/10.0+
                " windups="+openings+" advancing="+wide+" meleeHits="+cuts+" meleeDamage="+steel+
                " arrowHits="+shafts+" arrowDamage="+archery+" blockedCuts="+blockedCuts+
                " blockedArrows="+blockedArrows+" playerHits="+landed+
                " lowest="+lowest+" wear="+wear+" ticks="+ticks);
    }
    @Override public void sample(ServerPlayer p){
        var level=p.serverLevel();
        var book=VoyageBook.get(level);
        var c=book.escorts.live(owner);
        if(!p.isAlive())tactics(p);
        check(p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWall()&&!book.locked()&&
                (c==null||unsigned(c)),"solo character lost or accepted a job at "+p.position());
        double step=p.position().subtract(last).horizontalDistance();
        check(step<3,"solo journey skipped "+step);
        walked+=step;last=p.position();lowest=min(lowest,p.getHealth());
        if(seller<0&&level.getEntity(Wayfarer.stableId(level,EscortMarch.FARM)) instanceof Wayfarer w)seller=w.getId();
        long coins=book.coins(owner);
        if(paid==0&&coins==purse-4){
            check(p.getInventory().countItem(Items.IRON_SWORD)==1&&p.getOffhandItem().isEmpty(),"wrong sword sale");
            paid++;
        }
        if(paid==1&&coins==0){check(kit(p),"wrong personal kit");paid++;}
        check(coins==(paid==0?purse:paid==1?2:0),"non-equipment payment "+coins);
        if(paid==2){
            check(kit(p)&&unsigned(c),"lost personal kit or signed on");
            if(p.isBlocking())defending++;
            wear=max(wear,p.getOffhandItem().getDamageValue());
        }
        camp(p);
        var bag=p.getInventory();
        if(bag.countItem(Items.BOW)!=0){
            check(remaining==0&&paid==2&&oneBow(p)&&c.recovered.size()==1&&c.recovered.getOrDefault(recovery,0)==2,
                    "early, duplicate or unrecorded recovery");
            if(!claimed){
                check(p.distanceToSqr(96.5,85,12.5)<=36,"weapon awarded outside camp");
                receipt=c.revision;claimed=true;
                log("SOLO_RECOVER bow=1 durability=64 feet="+p.position());
            }else check(receipt==c.revision,"receipt changed twice");
        }else check(!claimed&&bag.countItem(Items.STONE_SWORD)==0&&bag.countItem(Items.ARROW)==0,"unearned item");
        if(++ticks%100==0)log("SOLO_STEP feet="+p.position()+" left="+remaining+" hp="+p.getHealth()+
                " guard="+defending+" wear="+wear+" silver="+coins);
    }
    @Override public void verify(ServerPlayer p){
        tactics(p);
        if(active==this)active=null;
        var level=p.serverLevel();
        var book=VoyageBook.read(VoyageBook.get(level).save(new CompoundTag()));
        var roster=book.escorts.live(owner);
        var camp=RoadCamp.read(RoadCamp.get(level).save(new CompoundTag()));
        check(!book.locked()&&book.coins(owner)==0&&unsigned(roster)&&roster.recovered.size()==1&&
                roster.finds==1&&roster.lastField==relief&&roster.recovered.getOrDefault(recovery,0)==2&&oneBow(p)&&kit(p)&&claimed&&replayed&&
                camp.count()==0&&camp.find()==null&&camp.save(new CompoundTag()).getLong("relief")==relief&&
                level.getEntitiesOfClass(RoadMule.class,CAMP).isEmpty()&&
                level.getEntitiesOfClass(RoadFighter.class,CAMP).isEmpty(),"missing field victory or ghost actors");
        var tag=p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("crownatlas:picket_spoils");
        check(owner.equals(tag.getUUID("owner"))&&recovery.equals(tag.getUUID("run"))&&
                tag.getLong("attempt")==relief,"wrong personal recovery receipt");
        check(paid==2&&walked>(purse==6?150:120)&&watched&&fightPhoto&&hits>=3&&landed>=3&&p.isAlive(),"missing fight evidence");
        log("REGIONAL_PICKET_OK enemies=3 bows=1 silver=0 deliveries=0 replay=true walked="+walked+
                " attacks="+hits+" lowest="+lowest+" shieldTicks="+defending+" wear="+wear+
                " startingSilver="+purse+" ticks="+ticks);
    }

    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private int step,age,hits,slot;
    private boolean watched,fightPhoto,replayed,guard;
    private EscortWire.View offer;
    private void next(){step++;age=0;}
    private static Button named(EscortClient.Panel ui,String key,Object... params){
        var caption=RoadKit.msg(key,params).getString();
        for(var child:ui.children())if(child instanceof Button b&&b.visible&&b.getMessage().getString().equals(caption))return b;
        return null;
    }
    private static void press(EscortClient.Panel ui,Button b){
        check(b!=null&&b.active&&b.visible,"missing solo option");
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&x<ui.width&&y>=0&&y<ui.height&&ui.getChildAt(x,y).orElse(null)==b&&ui.mouseClicked(x,y,0),
                "covered solo option "+b.getMessage());
        ui.mouseReleased(x,y,0);
    }
    private void defend(Minecraft mc,boolean on){
        if(on&&!guard)KeyMapping.click(mc.options.keyUse.getKey());
        mc.options.keyUse.setDown(on);guard=on;
    }
    boolean atLookout(){return step==10&&watched;}
    // A bounty ends at clearance. Stop before the separate salvage menu and its replay test.
    boolean beforeSalvage(){return step==13;}
    int finishBounty(ServerPlayer p){
        tactics(p);endWatch();
        check(beforeSalvage()&&remaining==0&&watched&&fightPhoto&&paid==2&&purse==6&&kit(p)&&
                p.getMainHandItem().is(Items.IRON_SWORD)&&p.getMainHandItem().getDamageValue()>0&&
                hits>=3&&landed>=3&&!claimed&&!replayed&&recovery!=null,"missing personal picket fight");
        return landed;
    }
    void endWatch(){if(active==this)active=null;probe.finish();}
    boolean seen(RoadFighter f){return f.isAlive()&&f.raider()&&f.getUUID().equals(sentries.get(f.getId()));}
    private void fight(Minecraft mc,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        if(remaining==0){
            defend(mc,false);
            if(!p.isUsingItem()&&!RoadCampVisual.burning())next();
            return;
        }
        RoadFighter foe=null;
        for(int id:sentries.keySet()){
            if(mc.level.getEntity(id) instanceof RoadFighter f&&seen(f)&&p.hasLineOfSight(f)&&
                    (foe==null||p.distanceToSqr(f)<p.distanceToSqr(foe)))foe=f;
        }
        if(foe==null){
            defend(mc,false);walk.go(mc,96.5,2.5,.5);return;
        }
        double d=p.distanceTo(foe);
        if(!fightPhoto&&d<=5)fightPhoto=photo.test(mc,PHOTOS.get(2));
        if(age%50==0)log("SOLO_DUEL blows="+hits+" step="+age+" target="+foe.slot()+
                " range="+d+" hp="+foe.getHealth()+" block="+p.isBlocking());
        if(d>3.06){
            defend(mc,false);
            walk.go(mc,foe.getX(),foe.getZ(),1.8);
            mc.options.keyJump.setDown(p.horizontalCollision&&p.onGround());
            return;
        }
        walk.face(mc,foe.getX(),foe.getEyeY()-.35,foe.getZ());
        float charge=p.getAttackStrengthScale(.5f);
        // Keep the shield up between cuts. Lower it a tick before the
        // next full swing; only attack the live target under the crosshair.
        defend(mc,purse==6&&charge<.90f);
        if(charge>=.97f&&!p.isUsingItem()&&mc.hitResult instanceof EntityHitResult h&&
                h.getEntity() instanceof RoadFighter f&&seen(f)&&p.hasLineOfSight(f)){
            mc.gameMode.attack(p,f);p.swing(InteractionHand.MAIN_HAND);hits++;
        }
        if(d<2.45&&p.getX()>79)mc.options.keyDown.setDown(true);
        else if(d>2.8)mc.options.keyUp.setDown(true);
    }
    private void party(Minecraft mc){
        if(mc.screen==null&&age%15==1)KeyMapping.click(EscortClient.PARTY.getKey());
    }
    private static void field(EscortClient.Panel ui,int state){
        check(ui.offer.place()==Place.FIELD&&ui.offer.cash()==0&&unsigned(ui.offer.team())&&
                ui.offer.salvage()==state,"wrong field status "+ui.offer.salvage()+" wanted "+state);
        var b=named(ui,"salvage");
        check(state==0?b==null:b!=null&&b.active==(state==4),"wrong salvage controls");
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        var ui=mc.screen instanceof EscortClient.Panel panel?panel:null;
        walk.stop(mc);
        mc.options.keyJump.setDown(false);
        mc.options.keyDown.setDown(false);
        if(++age>(step==12?1500:step==8?700:420))
            throw new IllegalStateException("picket step="+step+" feet="+p.position()+" left="+remaining+
                    " blows="+hits+" menu="+mc.screen+" hit="+mc.hitResult);
        switch(step){
            case 0->{if(seller>=0&&walk.go(mc,2.34,47.35,.35))next();}
            case 1->{
                if(mc.level.getEntity(seller) instanceof Wayfarer w&&walk.face(mc,w.getX(),w.getY()+1.17,w.getZ())&&
                        mc.hitResult instanceof EntityHitResult h&&h.getEntity()==w){
                    check(mc.gameMode.interact(p,w,InteractionHand.MAIN_HAND).consumesAction(),"seller refused");next();
                }
            }
            case 2,4->{
                if(ui!=null&&age>7&&ui.offer.place()==Place.FARM&&ui.offer.cash()==(step==2?purse:2)){
                    press(ui,named(ui,"open"));next();
                }
            }
            case 3->{
                if(ui!=null&&age>7){
                    press(ui,named(ui,"blade",4));
                    step=purse==4?6:4;age=0;
                }
            }
            case 5->{if(ui!=null&&age>7){press(ui,named(ui,"shield",2));next();}}
            case 6->{
                if(ui==null||ui.offer.cash()!=0||!kit(p)||age<8)break;
                while(slot<9&&!p.getInventory().getItem(slot).is(Items.IRON_SWORD))slot++;
                check(slot<9&&unsigned(ui.offer.team()),"wrong starting kit or company");
                if(photo.test(mc,PHOTOS.get(0))){ui.onClose();next();}
            }
            case 7->{
                if(!p.getMainHandItem().is(Items.IRON_SWORD)){
                    if(age%15==1)KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
                }else if(walk.go(mc,.5,.5,.35))next();
            }
            case 8->{if(walk.go(mc,69,2.10,.38))next();}
            case 9->{
                if(sentries==null||!walk.face(mc,96.5,85.95,8.5)||age<14)break;
                int visible=0;
                for(var id:sentries.keySet())if(mc.level.getEntity(id) instanceof RoadFighter f&&seen(f)&&p.hasLineOfSight(f))visible++;
                if(visible>0&&RoadCampVisual.burning()&&photo.test(mc,PHOTOS.get(1))){
                    log("SOLO_LOOK feet="+p.position()+" visible="+visible+" fire=true");watched=true;next();
                }
            }
            case 10->{if(walk.go(mc,84.85,2.25,.35))next();}
            case 11->{if(walk.face(mc,89.5,86.2,5.5))next();}
            case 12->fight(mc,photo);
            case 13->{
                if(walk.go(mc,96.5,1.5,.45)&&p.onGround())next();
                else mc.options.keyJump.setDown(p.horizontalCollision&&p.onGround());
            }
            case 14->{
                party(mc);
                if(ui!=null&&age>8){
                    field(ui,3);
                    if(photo.test(mc,PHOTOS.get(3))){ui.onClose();next();}
                }
            }
            case 15->{
                if(walk.go(mc,96.5,9.35,.4)&&p.onGround())next();
                else mc.options.keyJump.setDown(p.horizontalCollision&&p.onGround());
            }
            case 16->{
                party(mc);
                if(ui!=null&&age>8){field(ui,4);press(ui,named(ui,"salvage"));next();}
            }
            case 17->{
                if(ui==null||age<8)break;
                check(ui.button(Act.TAKE_BLADE,0)!=null&&ui.button(Act.TAKE_BOW,0)!=null,"missing choice");
                if(photo.test(mc,PHOTOS.get(4))){
                    offer=ui.offer;press(ui,ui.button(Act.TAKE_BOW,0));next();
                }
            }
            case 18->{
                if(ui==null||!claimed||!oneBow(p)||age<10||ui.offer.token()==offer.token())break;
                field(ui,0);
                EscortWire.choose(offer,Act.TAKE_BOW,0);
                replayed=true;ui.onClose();next();
            }
            case 19->{
                party(mc);
                if(ui==null||age<10)break;
                field(ui,0);
                check(ui.offer.token()!=offer.token()&&oneBow(p)&&ui.button(Act.TAKE_BLADE,0)==null&&
                        ui.button(Act.TAKE_BOW,0)==null,"second claim after replay");
                if(photo.test(mc,PHOTOS.get(5))){ui.onClose();next();}
            }
            case 20->{return mc.screen==null&&age>12;}
        }
        return false;
    }
}
