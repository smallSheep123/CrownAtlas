package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.combat.Duelist.Pose.*;
import static java.lang.Math.*;

/** Separate scratch worlds. Keep the actual eastern watch, including its
 * sight test, target choice, movement, attack timing, reserve and riposte.
 * No entity is summoned or positioned here. No event is changed or cancelled. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeIronDuel implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeIronDuel> active=new WeakReference<>(null);
    private static boolean listening;
    private static final int LIMIT=600;
    private enum Style { PRESS, EVADE, SHIELD, PROBE, RUSH, AGAIN, WAIT }
    private final Style style;
    private final UUID owner;
    private final ServerPlayer hero;
    private final List<String> frames;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private RoadFighter foe;
    private long equipped=-1,opened=-1,now;
    private double walked;
    private Vec3 feet;
    private int playerHits,enemyHits,playerBlocks,enemyBlocks,attempts,windups,enemyCuts;
    private int playerLow=100,enemyLow=100;
    private float healed,enemyHealed;
    private boolean winding,matched,heroDied,foeDied,debit;
    private String fault;
    private volatile int body=-1;
    private volatile UUID soldier;
    private volatile boolean fitted;
    private volatile String result;
    private volatile int elapsed;
    private record Reserve(int points,long seq){}
    private record Block(ShieldBlockEvent event,long tick,Reserve player,Reserve soldier){}
    private Block observed,late;
    private Reserve preAttack;
    private long attackAt;
    private int step,age,cuts,framesDone,react,openUntil=-1,nextUp;
    private volatile boolean back;
    private boolean raise,walking,viewWritten,respawn;
    private volatile int reversals,guards;
    private double backMetres;
    // PRESS retains its native .98 cooldown threshold (typically 12 ticks).
    // Both repeat-guard samples add the same 13-tick floor: the follow-up
    // then tests the middle of a shield hold, away from the 5/16 tick edges.
    private static final int CADENCE=13;
    private int nextCut,withheld,warmUse;
    private boolean high;
    private long first=-1,second=-1,warm=-1,lower=-1,landed=-1;
    private Block secondBlock;
    private boolean secondPaid;
    private boolean repeat(){return style==Style.AGAIN||style==Style.WAIT;}

    AtlasSmokeIronDuel(ServerPlayer p,String route,Path save,String scratch,long seed){
        style=switch(route){
            case AtlasSmokePreflight.DUEL->Style.PRESS;
            case AtlasSmokePreflight.DUEL_EVADE->Style.EVADE;
            case AtlasSmokePreflight.DUEL_SHIELD->Style.SHIELD;
            case AtlasSmokePreflight.DUEL_PROBE->Style.PROBE;
            case AtlasSmokePreflight.DUEL_RUSH->Style.RUSH;
            case AtlasSmokePreflight.DUEL_AGAIN->Style.AGAIN;
            case AtlasSmokePreflight.DUEL_WAIT->Style.WAIT;
            default->throw new IllegalArgumentException("unknown duel");
        };
        frames=List.of(route+"_post",route+"_exchange",route+"_result");
        hero=p;owner=p.getUUID();feet=p.position();
        var l=p.serverLevel();var server=l.getServer();var b=VoyageBook.get(l);
        var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=root.getParent().getParent();
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&server.isSingleplayerOwner(p.getGameProfile())&&
                server.getWorldData().getLevelName().equals(scratch)&&l==server.overworld()&&l.getSeed()==seed&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&root.equals(save)&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&home.getParent().endsWith(".localbuild")&&
                home.resolve("saves").resolve(scratch).equals(root)&&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&
                Files.notExists(save.resolve("data/crownatlas_green_picket.dat"),LinkOption.NOFOLLOW_LINKS)&&
                l.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.MAIN&&
                RoadCamp.single(l)&&RoadCamp.state(l)==3&&l.getDifficulty()==Difficulty.NORMAL&&
                l.getGameTime()==l.getDayTime()&&l.getGameTime()<400&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.onGround()&&p.getHealth()==20&&
                p.distanceToSqr(.5,84,64.5)<.01&&p.getInventory().isEmpty()&&!b.locked()&&
                b.coins(owner)==6&&b.escorts.live(owner)==null&&RoadEffort.profile(p.getPersistentData(),owner,false)==null,
                "not an isolated fresh duel world");
        check(RoadTell.read(p,true)==OPEN,"empty hands drew a guard");
        checkTells();
        // Fixture only: a post already down to one man before loading its
        // area, plus matching ordinary iron equipment. Never edit slot 3's
        // health, the player's health, clocks, AI orders or either reserve.
        var camp=RoadCamp.get(l);
        camp.report(4,0,0,l.getGameTime());camp.report(5,0,0,l.getGameTime());
        check(camp.count()==1&&camp.hp(3)==20,"incorrect picket fixture");
        p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
        p.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
        p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
        p.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.IRON_CHESTPLATE));
        p.setItemSlot(EquipmentSlot.LEGS,new ItemStack(Items.IRON_LEGGINGS));
        p.setItemSlot(EquipmentSlot.FEET,new ItemStack(Items.IRON_BOOTS));
        p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
        check(RoadTell.read(p,true)==WINDUP&&RoadTell.read(p,false)==OPEN,"drawn sword was not visible");
        listen();active=new WeakReference<>(this);
        log("DUEL_FIXTURE style="+style+" world="+scratch+" seed="+seed+" clock=natural normal=true left=3 absent=4,5"+
                " kit=iron_sword,shield,iron_armor qa=true hp=20/20 silver=6");
    }
    private static void checkTells(){
        var empty=ItemStack.EMPTY;
        for(var item:List.of(Items.BREAD,Items.APPLE,Items.SHIELD,Items.BOW,Items.CROSSBOW,Items.ARROW,
                Items.MAP,Items.OAK_LOG,Items.IRON_PICKAXE,Items.SPYGLASS)){
            var stack=new ItemStack(item);
            check(!RoadTell.melee(stack)&&RoadTell.weapon(stack,empty)==OPEN,"guarded an idle "+item);
        }
        for(var item:List.of(Items.WOODEN_SWORD,Items.IRON_SWORD,Items.IRON_AXE,Items.TRIDENT)){
            var stack=new ItemStack(item);
            check(RoadTell.melee(stack)&&RoadTell.weapon(stack,empty)==WINDUP,"missed weapon "+item);
            check(RoadTell.weapon(stack,new ItemStack(Items.BREAD))==OPEN,"eating looked like a thrust");
        }
        var crossbow=new ItemStack(Items.CROSSBOW);
        net.minecraft.world.item.CrossbowItem.setCharged(crossbow,true);
        check(RoadTell.weapon(crossbow,empty)==WINDUP&&!RoadTell.melee(crossbow),"charged crossbow");
        check(RoadTell.weapon(empty,new ItemStack(Items.BOW))==WINDUP,"drawn offhand bow");
        check(RoadTell.weapon(empty,new ItemStack(Items.TRIDENT))==WINDUP,"readied trident");
        log("ROAD_TELL_OK idle=10 weapons=4 eating=4 drawn=3");
    }
    @Override public List<String> frames(){return frames;}
    private static synchronized void listen(){
        // Register after mod initialization. Read the actual result of both
        // production shield handlers in the *same* Forge event dispatch.
        if(!listening){
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,AtlasSmokeIronDuel::afterBlock);
            listening=true;
        }
    }
    private Reserve playerBar(){
        var data=RoadEffort.profile(hero.getPersistentData(),owner,false);
        if(data==null||!data.contains("field"))return new Reserve(100,0);
        var field=data.getCompound("field");
        if(!owner.equals(field.getUUID("run"))||data.contains("fight")||RoadEffort.rank(data)!=0)fault="not field stamina";
        return new Reserve(field.getInt("points"),field.getLong("seq"));
    }
    private Reserve soldierBar(){
        var data=foe.effort().save();
        return new Reserve((int)data[0],data[2]);
    }
    private boolean pair(Object actor,Object other){
        return result==null&&foe!=null&&(actor==hero&&other==foe||actor==foe&&other==hero);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void attack(AttackEntityEvent e){
        var a=active.get();
        if(a==null||e.getEntity()!=a.hero||a.result!=null)return;
        if(!a.pair(e.getTarget(),a.hero)||!a.hero.getMainHandItem().is(Items.IRON_SWORD)||
                a.hero.isSprinting()||a.hero.isUsingItem()||!a.hero.hasLineOfSight(a.foe)||a.hero.distanceTo(a.foe)>3.55){
            a.fault="invalid target, range or weapon";return;
        }
        a.attackAt=a.hero.level().getGameTime();a.preAttack=a.playerBar();
        log("DUEL_CUT style="+a.style+" at="+a.attackAt+" n="+(++a.attempts)+" points="+a.preAttack.points+
                " seq="+a.preAttack.seq+" charge="+a.hero.getAttackStrengthScale(.5f)+" range="+a.hero.distanceTo(a.foe));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeBlock(ShieldBlockEvent e){
        var a=active.get();
        if(a==null||!a.pair(e.getEntity(),e.getDamageSource().getDirectEntity()))return;
        if(a.observed!=null)a.fault="unpaired shield callback";
        a.observed=new Block(e,a.hero.level().getGameTime(),a.playerBar(),a.soldierBar());
    }
    private static void afterBlock(ShieldBlockEvent e){
        var a=active.get();
        if(a==null||a.observed==null||a.observed.event!=e)return;
        var before=a.observed;a.observed=null;
        var u=a.playerBar();var f=a.soldierBar();
        boolean man=e.getEntity()==a.foe;
        if(man)a.enemyBlocks++;else a.playerBlocks++;
        if(before.tick!=a.hero.level().getGameTime()||e.getBlockedDamage()<=0||!e.getEntity().isBlocking()||
                man&&(a.preAttack==null||a.attackAt!=before.tick)){a.fault="not a live directed block";return;}
        if(man&&a.second>=0&&a.lower<0&&a.secondBlock==null)a.secondBlock=before;
        var blade=man?a.preAttack:before.player;
        boolean clean=man&&blade.points==100&&blade.seq==0&&before.player.points==80&&before.player.seq==1&&
                before.player.equals(u)&&before.soldier.points==100&&before.soldier.seq==0&&f.points==92&&f.seq==1;
        if(clean)a.debit=true;
        else if(man&&blade.equals(new Reserve(100,0))&&before.player.equals(new Reserve(80,1))&&
                before.soldier.equals(new Reserve(100,0))&&f.equals(before.soldier))a.late=before;
        log("DUEL_GUARD style="+a.style+" at="+before.tick+" defender="+(man?"SENTRY":"PLAYER")+
                " amount="+e.getBlockedDamage()+" user="+blade.points+"/"+before.player.points+"/"+u.points+
                " userSeq="+blade.seq+"/"+before.player.seq+"/"+u.seq+" sentry="+before.soldier.points+"/"+f.points+
                " sentrySeq="+before.soldier.seq+"/"+f.seq+" clean="+clean);
    }
    // If another LOWEST subscriber happened to follow ours, inspect the
    // same clock edge before accepting the debit. Never use a later tick.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent e){
        var a=active.get();
        if(a!=null&&a.late!=null&&a.hero.getServer()==e.getServer())a.recheck();
    }
    private void recheck(){
        if(late==null)return;
        if(hero.level().getGameTime()!=late.tick){late=null;return;}
        var player=playerBar();var soldier=soldierBar();
        if(!player.equals(late.player)||!soldier.equals(new Reserve(92,1)))return;
        log("DUEL_RECHECK style="+style+" at="+late.tick+" user=80 userSeq=1 sentry=92 sentrySeq=1");
        late=null;debit=true;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var a=active.get();
        if(a==null||a.result!=null||e.isCanceled()||e.getAmount()<=0||
                e.getEntity()!=a.hero&&e.getEntity()!=a.foe)return;
        if(!a.pair(e.getEntity(),e.getSource().getDirectEntity())){a.fault="third party or terrain damage";return;}
        if(e.getEntity()==a.foe){
            a.playerHits++;
            if(a.lower>=0&&a.landed<0)a.landed=a.hero.level().getGameTime();
        }else a.enemyHits++;
        log("DUEL_CONTACT style="+a.style+" at="+a.hero.level().getGameTime()+" victim="+
                (e.getEntity()==a.foe?"SENTRY":"PLAYER")+" eventAmount="+e.getAmount()+" before="+e.getEntity().getHealth());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void heal(LivingHealEvent e){
        var a=active.get();
        if(a==null||a.result!=null||e.isCanceled()||e.getAmount()<=0)return;
        var u=e.getEntity();
        if(u==a.hero||u==a.foe){
            float restored=min(e.getAmount(),u.getMaxHealth()-u.getHealth());
            if(u==a.hero)a.healed+=restored;else a.enemyHealed+=restored;
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void death(LivingDeathEvent e){
        var a=active.get();
        if(a==null||e.isCanceled()||!a.pair(e.getEntity(),e.getSource().getDirectEntity()))return;
        if(e.getEntity()==a.hero)a.heroDied=true;else a.foeDied=true;
    }
    private static String attribute(LivingEntity actor,Attribute type){
        var m=actor.getAttribute(type);
        return m==null?"none":Double.toString(m.getValue());
    }
    private static String pair(LivingEntity a,LivingEntity b,Attribute t){
        return attribute(a,t)+"/"+attribute(b,t);
    }
    private void fit(ServerPlayer p){
        if(p.getX()<28||now%5!=0)return;
        var nearby=p.serverLevel().getEntitiesOfClass(RoadFighter.class,new AABB(78,70,-3,114,99,22),
                f->f.isAlive()&&f.onWatch()&&f.raider()&&f.owner().equals(owner));
        if(nearby.isEmpty())return;
        foe=nearby.get(0);
        check(nearby.size()==1&&foe.slot()==3&&foe.gateSide()==0&&foe.getHealth()==20&&
                foe.gear()==0&&p.distanceTo(foe)>23&&p.getX()<66&&RoadCompany.hostile(foe,p),
                "not one ordinary undisturbed sword sentry");
        foe.gear(1);equipped=now;
        soldier=foe.getUUID();body=foe.getId();
    }
    private void compare(ServerPlayer p){
        if(now<equipped+5||matched)return;
        for(var slot:EquipmentSlot.values()){
            var ours=p.getItemBySlot(slot);var theirs=foe.getItemBySlot(slot);
            check(!ours.isEmpty()&&ItemStack.matches(ours,theirs)&&!ours.isDamaged()&&!ours.isEnchanted(),
                    "different "+slot+" "+ours+" vs "+theirs);
        }
        var load=RoadLoad.read(p,VoyageBook.get(p.serverLevel()));
        log("DUEL_ATTRIBUTES style="+style+" order=player/sentry hp="+pair(p,foe,Attributes.MAX_HEALTH)+
                " armor="+pair(p,foe,Attributes.ARMOR)+" toughness="+pair(p,foe,Attributes.ARMOR_TOUGHNESS)+
                " damage="+pair(p,foe,Attributes.ATTACK_DAMAGE)+" speed="+pair(p,foe,Attributes.MOVEMENT_SPEED)+
                " attackSpeed="+pair(p,foe,Attributes.ATTACK_SPEED)+" resist="+pair(p,foe,Attributes.KNOCKBACK_RESISTANCE)+
                " load="+load.grams()+" slow="+load.slowPercent()+" food="+p.getFoodData().getFoodLevel()+
                " saturation="+p.getFoodData().getSaturationLevel()+" naturalRegen="+
                p.level().getGameRules().getBoolean(GameRules.RULE_NATURAL_REGENERATION)+
                " mobReach="+(RoadMelee.REACH+.22)+" playerReach="+p.getEntityReach());
        check(foe.getHealth()==20&&p.getHealth()==20&&p.getArmorValue()==15&&foe.getArmorValue()==15&&
                foe.getActiveEffects().isEmpty()&&p.getActiveEffects().isEmpty()&&p.getAbsorptionAmount()==0&&
                foe.getAbsorptionAmount()==0&&load.slowPercent()==0&&playerBar().points==100&&soldierBar().points==100,
                "not matched at start");
        log("DUEL_READY style="+style+" slot=3 actor="+soldier+" kitMatched=true stamina=100/100 hp=20/20 armor=15/15");
        matched=true;fitted=true;
    }
    private void observeShield(Reserve bar){
        boolean up=foe.pose()==GUARD;
        if(up&&!high&&second<0){
            if(first<0)first=now;
            else{
                second=now;
                check(second-first>=RoadReserve.BRACE&&playerHits>=2&&enemyBlocks==1&&debit,
                        "no initial paid catch and sustained pressure");
                log("DUEL_REARM style="+style+" first="+first+" second="+second+" hits="+playerHits+
                        " cuts="+attempts+" cadence="+CADENCE);
            }
        }
        high=up;
        if(second<0||lower>=0)return;
        if(up&&foe.isBlocking()&&warm<0){
            warm=now;warmUse=foe.getTicksUsingItem();
            check(warmUse>=5,"shield effective before vanilla warmup");
        }
        if(secondBlock!=null&&!secondPaid){
            var before=secondBlock.soldier;
            check(secondBlock.tick>=warm&&warm>=0&&now<=secondBlock.tick+1&&
                    bar.points==before.points-8&&bar.seq==before.seq+1&&
                    playerBar().equals(secondBlock.player),"second block was not charged exactly once");
            secondPaid=true;
            log("DUEL_IMPACT style="+style+" at="+secondBlock.tick+" sentry="+before.points+"/"+bar.points+
                    " sentrySeq="+before.seq+"/"+bar.seq);
        }
        if(!up){
            lower=now;
            check(warm>second&&lower>warm,"missed shield startup");
        }
    }
    private void proveResponse(){
        check(lower>0&&viewWritten&&guards==0&&reversals==0,"no witnessed second guard");
        if(style==Style.AGAIN){
            check(secondPaid&&secondBlock.tick<lower&&withheld==0,"no second paid block under pressure");
        }else{
            check(!secondPaid&&withheld>0&&lower-second==16&&landed>=lower&&landed-lower<=20,
                    "did not punish the dropped guard");
        }
        log("DUEL_RELEASE style="+style+" warm="+warm+" use="+warmUse+" lower="+lower+" withheld="+withheld+
                " caught="+(secondPaid?secondBlock.tick:-1)+" landed="+landed);
    }
    @Override public void sample(ServerPlayer p){
        if(result!=null)return;
        var l=p.serverLevel();var b=VoyageBook.get(l);
        now=l.getGameTime();recheck();
        check(p==hero&&now==l.getDayTime()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&!p.isInvulnerable()&&!p.isPassenger()&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&!b.locked()&&b.escorts.live(owner)==null&&
                RoadVigor.rank(p)==0&&fault==null,"invalid duel: "+fault);
        double stride=feet.subtract(p.position()).horizontalDistance();
        check(stride<1.5,"unexpected displacement "+feet+" -> "+p.position());
        walked+=stride;
        if(back&&foe!=null&&opened>=0){
            var direction=feet.subtract(foe.position()).multiply(1,0,1).normalize();
            backMetres+=max(0,p.position().subtract(feet).dot(direction));
        }
        feet=p.position();
        if(foe==null){fit(p);return;}
        compare(p);
        if(!matched)return;
        var heroBar=playerBar();var enemyBar=soldierBar();
        if(repeat())observeShield(enemyBar);
        if(opened<0){
            if(RoadEngagement.current(p,b,null)==null)return;
            check(p.getX()>=83&&walked>140&&p.distanceTo(foe)<10&&p.getHealth()==20&&foe.getHealth()==20&&
                    heroBar.points==100&&enemyBar.points==100&&foe.onWatch(),"interrupted approach "+feet);
            opened=now;
            log("DUEL_BEGIN style="+style+" at="+now+" walked="+walked+" range="+p.distanceTo(foe)+" feet="+feet);
        }
        elapsed=(int)(now-opened);
        if(attempts==1&&now-attackAt<=5){
            var data=RoadEffort.profile(hero.getPersistentData(),owner,false);
            log("DUEL_FIRST style="+style+" at="+now+" swing="+p.swingTime+" active="+p.swinging+
                    " sprint="+p.isSprinting()+" steps="+(data==null?-1:data.getCompound("field").getInt("steps"))+
                    " points="+heroBar.points+" seq="+heroBar.seq+" pose="+foe.pose()+" shield="+foe.isBlocking());
        }
        playerLow=min(playerLow,heroBar.points);enemyLow=min(enemyLow,enemyBar.points);
        if(foe.pose()==WINDUP&&!winding)windups++;
        if((style==Style.PRESS||style==Style.SHIELD)&&(foe.pose()==WINDUP||winding)){
            log("DUEL_STEP style="+style+" t="+now+" guard="+p.isBlocking()+" use="+p.getTicksUsingItem()+" pose="+foe.pose()+" distance="+p.distanceTo(foe)+
                    " front="+RoadMelee.inArc(p.getX()-foe.getX(),p.getZ()-foe.getZ(),foe.getYRot(),.64)+
                    " hurt="+foe.hurtTime+" ground="+foe.onGround()+" pos="+foe.position());
        }
        if(winding&&foe.pose()==RECOVERY&&foe.effort().save()[6]==RoadReserve.RECOVERY)enemyCuts++;
        winding=foe.pose()==WINDUP;
        boolean fell=foe.isDeadOrDying(),down=p.isDeadOrDying();
        if(!fell&&!down){
            check(!foe.isInvulnerable()&&foe.onWatch()&&l.getEntity(soldier)==foe&&foe.getId()==body&&
                    RoadCamp.state(l)==1&&foe.gear()==1&&p.getMainHandItem().is(Items.IRON_SWORD)&&
                    p.getOffhandItem().is(Items.SHIELD)&&p.getArmorValue()==15&&foe.getArmorValue()==15,
                    "lost equipment or opponent");
        }
        if(elapsed%80==0)log("DUEL_OBS style="+style+" t="+elapsed+" hp="+p.getHealth()+"/"+foe.getHealth()+
                " range="+p.distanceTo(foe)+" bar="+heroBar.points+"/"+enemyBar.points+" pose="+foe.pose());
        boolean probe=style==Style.PROBE;
        if(probe&&enemyBlocks>0){
            check(debit&&attempts==1&&enemyBlocks==1&&p.getHealth()==20&&foe.getHealth()==20,
                    "first shield impact did not debit both efforts in one tick");
        }else if(!down&&!fell&&elapsed<LIMIT)return;
        check(heroDied==down&&foeDied==fell&&!(down&&fell)&&(!probe||debit),"unaccounted death or no probe");
        String outcome=down?"PLAYER_DIED":fell?"SENTRY_DIED":probe?"PROBE":"TIME";
        log("DUEL_RESULT style="+style+" outcome="+outcome+" ticks="+elapsed+" hp="+p.getHealth()+"/"+foe.getHealth()+
                " taken="+(20-p.getHealth()+healed)+"/"+(20-foe.getHealth()+enemyHealed)+" healed="+healed+"/"+enemyHealed+
                " hits="+playerHits+"/"+enemyHits+" blocks="+playerBlocks+"/"+enemyBlocks+" cuts="+attempts+"/"+enemyCuts+
                " low="+playerLow+"/"+enemyLow+" bar="+heroBar.points+"/"+enemyBar.points+" seq="+heroBar.seq+"/"+enemyBar.seq+
                " deaths="+(down?1:0)+"/"+(fell?1:0)+" windups="+windups+" reversals="+reversals+" raises="+guards+
                " retreat="+backMetres+" clean="+debit);
        result=outcome;
    }

    private void defend(Minecraft mc,boolean enabled){
        if(enabled&&!raise){KeyMapping.click(mc.options.keyUse.getKey());guards++;}
        mc.options.keyUse.setDown(enabled);raise=enabled;
    }
    private void footwork(Minecraft mc,boolean forward,boolean backwards){
        // A second quick W tap can otherwise trigger vanilla sprinting.
        if(walking&&!forward)nextUp=age+9;
        walking=forward&&age>=nextUp;
        if(backwards&&!back)reversals++;
        back=backwards;
        mc.options.keyUp.setDown(walking);mc.options.keyDown.setDown(back);
    }
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.28)&&mc.player.onGround())return true;
        mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround());
        return false;
    }
    private void play(Minecraft mc,RoadFighter f){
        var p=mc.player;
        boolean aim=walk.face(mc,f.getX(),f.getEyeY()-.34,f.getZ());
        boolean ready=f.pose()==WINDUP;
        if(ready){react++;openUntil=-1;}
        else if(react>0){openUntil=age+19;react=0;}
        double range=p.distanceTo(f);
        boolean answer=style==Style.EVADE||style==Style.SHIELD;
        boolean avoid=answer&&react>=4;
        boolean retreat=avoid&&style==Style.EVADE&&range<3.15;
        defend(mc,avoid&&style==Style.SHIELD);
        boolean counter=answer&&age<=openUntil;
        boolean advance=aim&&!avoid&&range>(counter?2.25:1.76);
        footwork(mc,advance,retreat);
        if(advance&&range>3.5&&p.horizontalCollision&&p.onGround())mc.options.keyJump.setDown(true);
        boolean attack=switch(style){
            case PRESS,RUSH,AGAIN,WAIT->true;
            case EVADE,SHIELD->counter;
            case PROBE->cuts==0&&f.isBlocking();
        };
        if(!attack||!aim||p.isUsingItem()||p.isSprinting()||p.getAttackStrengthScale(.5f)<(style==Style.RUSH?.46f:.98f)||range>2.85||
                !p.hasLineOfSight(f)||!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=f)return;
        if(repeat()){
            // Only client-visible posture governs the input. The server
            // counters above audit it after the fact and never steer play.
            if(age<nextCut||cuts==0&&!f.isBlocking())return;
            if(style==Style.WAIT&&cuts>=2&&f.pose()==GUARD){withheld++;return;}
            nextCut=age+CADENCE;
        }
        mc.gameMode.attack(p,f);p.swing(InteractionHand.MAIN_HAND);
        cuts++;openUntil=-1;
    }
    private void photo(Minecraft mc,BiPredicate<Minecraft,String> take){
        if(take.test(mc,frames.get(framesDone)))framesDone++;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> take){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        check(++age<2800&&fault==null,"stalled duel "+style+" step="+step+" feet="+p.position()+" cause="+fault);
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(result!=null){
            defend(mc,false);footwork(mc,false,false);
            boolean death=result.equals("PLAYER_DIED");
            if(framesDone<3){
                if(!death||mc.screen instanceof DeathScreen)photo(mc,take);
                return false;
            }
            if(!death)return true;
            if(!respawn&&mc.screen instanceof DeathScreen ui){
                for(var item:ui.children())if(item instanceof Button b&&b.active&&b.visible&&
                        b.getMessage().equals(Component.translatable("deathScreen.respawn"))){
                    respawn=true;b.onPress();break;
                }
            }
            return respawn&&mc.screen==null&&p.isAlive()&&p.onGround();
        }
        if(!p.isAlive()||mc.screen!=null)return false;
        if(step==0){
            if(age>=16&&p.getMainHandItem().is(Items.IRON_SWORD)&&go(mc,.5,.5))step++;
            return false;
        }
        if(step==1){if(go(mc,69,2.1))step++;return false;}
        if(step==2){if(go(mc,80.5,2.6))step++;return false;}
        if(!fitted||!(mc.level.getEntity(body) instanceof RoadFighter f)||!soldier.equals(f.getUUID())||!f.isAlive())return false;
        if(step==3){
            if(walk.face(mc,f.getX(),f.getEyeY()-.34,f.getZ())&&p.hasLineOfSight(f)&&f.getArmorValue()==15&&
                    f.getMainHandItem().is(Items.IRON_SWORD)&&f.getOffhandItem().is(Items.SHIELD))photo(mc,take);
            if(framesDone==1){step++;nextUp=age+10;}
            return false;
        }
        play(mc,f);
        if(framesDone==1&&(viewWritten||(repeat()?cuts>=2&&f.pose()==GUARD&&f.isBlocking():
                f.pose()==WINDUP||f.isBlocking()||cuts>0))){
            viewWritten=true;photo(mc,take);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        check(result!=null&&fault==null&&observed==null&&owner.equals(p.getUUID())&&p.isAlive()&&
                framesDone==3&&attempts==cuts&&attempts>0&&elapsed>0&&elapsed<=LIMIT&&matched&&
                heroDied==(respawn&&p!=hero)&&(!heroDied||p!=hero),"incomplete duel "+style+" fault="+fault);
        check(switch(style){
            case PRESS,RUSH,AGAIN,WAIT->guards==0&&reversals==0;
            case EVADE->guards==0&&reversals>0&&backMetres>0;
            case SHIELD->guards>0&&reversals==0;
            case PROBE->guards==0&&reversals==0&&debit;
        },"missing fighting style "+style);
        if(repeat())proveResponse();
        log("REGIONAL_DUEL_OK style="+style+" mode=survival roster=1 native=true outcome="+result+
                " respawn="+respawn+" weapon=iron_sword");
    }
}
