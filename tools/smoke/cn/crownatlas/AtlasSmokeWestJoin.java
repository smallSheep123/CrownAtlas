package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestCampaign.Phase;
import static cn.crownatlas.WestRoute.*;

/** Only the same two fixtures already exercised separately at Sandford:
 * advance the fresh world's game clock once and, only for the sword test,
 * supply one worn iron sword. The northern file and standard both use empty hands.
 * Never set the sun, the march, hostility, stamina, injury or a destination. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestJoin implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeWestJoin> active=new WeakReference<>(null);
    private static final int SKIP=12000,DETOUR=14400,CALL=16400,OPEN=17400;
    private static final List<String> FRAMES=List.of("watch","captain","invite","sworn","ready","strike","road","result")
            .stream().map(n->"regional_west_join_"+n).toList();
    private enum Step { NORTH,WEST,BEND,HILL,ROAD,PERCH,WATCHING,APPROACH,OFFICER,ASK,CONFIRM,ARM,
        LINE,FACE,FIGHT,RETREAT,LEAVE,LOOK,RETURN,PERCH_BACK,FINISH,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final ServerLevel level;
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final int[] ids=new int[24];
    private Vec3 feet;
    private double metres;
    private int wear,clicks,attacks,before;
    private long offered,attackAt,seq;
    private float targetHp,amount;
    private RoadFighter target;
    private boolean turn,station;
    private volatile UUID prior,batch;
    private volatile boolean fixture,crouched,armed,contact,joined,hurt,quit;
    private volatile int deployed,count,invited,sworn,left;
    private volatile String fault,result;
    private volatile long tick,closed;
    private volatile Step step=Step.NORTH;
    private int age,inputs;
    private long clicked=-1,swung=-100;
    private boolean writing,fullBar,paidBar;
    private final AtlasSmokeWestWing wing;
    private AtlasSmokeWestFlag flag;
    private AtlasSmokeWestRelic relic;

    AtlasSmokeWestJoin(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,false);
    }
    AtlasSmokeWestJoin(ServerPlayer p,Path save,String scratch,long seed,boolean north){
        level=p.serverLevel();owner=p.getUUID();feet=p.position();
        this.save=save;this.scratch=scratch;this.seed=seed;
        wing=north?new AtlasSmokeWestWing(this,walk):null;
    }
    static AtlasSmokeWestJoin flag(ServerPlayer p,Path save,String scratch,long seed){
        var route=new AtlasSmokeWestJoin(p,save,scratch,seed);
        route.flag=new AtlasSmokeWestFlag(route,route.walk);
        return route;
    }
    static AtlasSmokeWestJoin relic(ServerPlayer p,Path save,String scratch,long seed){
        var route=new AtlasSmokeWestJoin(p,save,scratch,seed);
        route.relic=new AtlasSmokeWestRelic(route,route.walk);
        return route;
    }
    @Override public List<String> frames(){
        if(relic!=null)return AtlasSmokeWestRelic.FRAMES;
        return flag!=null?AtlasSmokeWestFlag.FRAMES:wing!=null?AtlasSmokeWestWing.FRAMES:FRAMES;
    }

    static long skipWait(ServerPlayer p,WestCampaign c,Path save,String scratch,long seed,int skip){
        var level=p.serverLevel();
        check(skip==SKIP||skip==8000,"unknown Sandford wait");
        var server=level.getServer();var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=root.getParent().getParent();long first=level.getGameTime();
        var f=SandFront.get(level);
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&RoadCamp.single(level)&&
                server.isSingleplayerOwner(p.getGameProfile())&&server.getWorldData().getLevelName().equals(scratch)&&
                level.getSeed()==seed&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                root.equals(save)&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.resolve("saves").resolve(scratch).equals(save)&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&Files.notExists(save.resolve(".atlas-sand"),LinkOption.NOFOLLOW_LINKS)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD&&
                p.distanceToSqr(11721.5,71,8124.5)<.01&&p.onGround()&&first==level.getDayTime()&&first<400&&
                c.started()<0&&!c.locked()&&c.batch()==null&&f.batch()==null&&!f.locked()&&f.musterAt()==16000,
                "not an isolated new Sandford world");
        var bag=p.getInventory();
        check(bag.isEmpty()&&bag.selected==0&&p.getHealth()==20&&active.get()==null,"nonempty fixture");
        server.getWorldData().overworldData().setGameTime(first+skip);
        check(level.getGameTime()==first+skip&&level.getDayTime()==first,"fixture changed the sun");
        return first;
    }
    private void prepare(ServerPlayer p,WestCampaign c){
        long first=skipWait(p,c,save,scratch,seed,SKIP);
        var bag=p.getInventory();
        tick=level.getGameTime();
        log("WEST_JOIN_FIXTURE world="+scratch+" before="+first+" skip=12000 sun="+first+" muster=16000 silver=6");
        if(wing==null&&flag==null){
            var sword=new ItemStack(Items.IRON_SWORD);
            wear=sword.getMaxDamage()-30;
            sword.setDamageValue(wear);bag.setItem(1,sword);bag.setChanged();p.inventoryMenu.broadcastChanges();
            log("WEST_JOIN_KIT qa=true iron_sword=1 remaining=30 slot=1 armour=0 other=0 silver=6");
        }
        active=new WeakReference<>(this);fixture=true;
    }

    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        if(a.flag!=null)a.flag.notice(t.getKey());
        if(a.relic!=null)a.relic.notice(t.getKey());
        switch(t.getKey()){
            case "journey.crownatlas.west.deploy" -> a.deployed++;
            case "journey.crownatlas.west.count" -> a.count++;
            case "journey.crownatlas.west.scout.uncertain","journey.crownatlas.west.scout.opposite" -> {
                var values=t.getArgs();
                if(values.length!=(t.getKey().endsWith("uncertain")?2:3)||a.tick>=OPEN||
                        values.length==3&&!values[1].toString().matches("[1-9]|1[0-2]")||
                        !values[values.length-1].toString().matches("[1-9]|[1-4][0-9]|50"))
                    a.fault="invalid pre-battle estimate";
                else a.count++;
            }
            case "journey.crownatlas.west.invite" -> a.invited++;
            case "journey.crownatlas.west.sworn" -> a.sworn++;
            case "journey.crownatlas.west.wing.offer" -> {if(a.wing!=null)a.wing.offers++;}
            case "journey.crownatlas.west.wing.sent" -> {if(a.wing!=null)a.wing.sent++;}
            case "journey.crownatlas.west.wing.arrive" -> {if(a.wing!=null)a.wing.arrivals++;}
            case "journey.crownatlas.west.quit" -> a.left++;
            case "journey.crownatlas.west.win","journey.crownatlas.west.tie" -> a.result=e.getMessage().getString();
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void launch(net.minecraftforge.event.entity.EntityJoinLevelEvent e){
        var a=active.get();
        if(a!=null&&a.relic!=null&&a.joined&&e.getLevel()==a.level)
            a.relic.shot(e,WestCampaign.get(a.level));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void inspect(PlayerInteractEvent.EntityInteract e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||p.serverLevel()!=a.level||!a.owner.equals(p.getUUID()))return;
        var c=WestCampaign.get(a.level);
        if(a.relic!=null&&a.joined&&c.phase()==Phase.REST){a.relic.inspect(p,c,e);return;}
        if(a.flag!=null&&a.joined&&c.phase()==Phase.WAR){a.flag.inspect(p,c,e);return;}
        var f=c.scene.fighter(0);
        int before=a.clicks;
        if(a.batch==null||!a.batch.equals(c.batch())||c.phase()!=Phase.MARCH||f==null||e.getTarget()!=f||
                !WestColumn.captain(f.sandIndex())||f.gateSide()!=3||p.distanceToSqr(f)>3.4*3.4||!p.hasLineOfSight(f)||
                !p.getMainHandItem().isEmpty()||e.getHand()!=InteractionHand.MAIN_HAND||c.fight().ally(a.owner)!=(before<2?0:1)||
                c.met(a.owner)!=(before>0)||p.isShiftKeyDown()!=(before%2!=0)||++a.clicks>(a.wing==null?2:4))
            a.fault="wrong empty-hand click on the captain "+before;
        else if(a.wing!=null)a.wing.click(f,c.fight(),a.batch,before);
    }
    private CompoundTag bar(ServerPlayer p){
        var record=RoadEffort.profile(p.getPersistentData(),owner,false);
        return record==null?new CompoundTag():record.getCompound("field");
    }
    // Bind the cost to the native strike, independently of the subsequent
    // damage callback. A shielded swing still costs one, a sweep never two.
    @SubscribeEvent(priority=EventPriority.HIGHEST,receiveCanceled=true)
    public static void attack(AttackEntityEvent e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||p.serverLevel()!=a.level||!a.owner.equals(p.getUUID()))return;
        var c=WestCampaign.get(a.level);
        var b=a.bar(p);
        if(a.target!=null||a.hurt||p.isSprinting()||!p.getMainHandItem().is(Items.IRON_SWORD)||
                !(e.getTarget() instanceof RoadFighter f)||!c.scene.belongs(f)||!f.isAlive()||!p.hasLineOfSight(f)||
                p.distanceToSqr(f)>3.65*3.65||!f.gateHostile(p)||f.gateSide()!=4||!f.visibleEnemy()||
                !b.hasUUID("run")||!b.getUUID("run").equals(a.owner)||b.getInt("steps")!=0||
                b.getInt("points")!=100||b.getLong("seq")!=a.attacks){
            a.fault="illegal sword target or reserve";return;
        }
        var fight=RoadEngagement.current(p,VoyageBook.get(a.level),f);
        if(fight==null||fight.site()!=RoadEngagement.Site.WEST||!fight.batch().equals(a.batch)||
                !fight.member(f.gateSide(),f.sandIndex(),f.run()))a.fault="not the local west encounter";
        a.before=b.getInt("points");a.seq=b.getLong("seq");a.target=f;a.amount=0;
        a.attackAt=a.level.getGameTime();a.attacks++;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var a=active.get();
        if(a==null||e.getEntity().level()!=a.level||!(e.getAmount()>0))return;
        if(e.getEntity() instanceof ServerPlayer p&&p.getUUID().equals(a.owner)&&
                e.getSource().getEntity() instanceof RoadFighter f){
            if(!a.joined||f.gateSide()!=4||a.level.getGameTime()<OPEN)a.fault="injured before combat or by an ally";
        }
        if(!(e.getSource().getEntity() instanceof ServerPlayer p)||!a.owner.equals(p.getUUID()))return;
        if(!(e.getEntity() instanceof RoadFighter f)||f.gateSide()!=4||!f.gateHostile(p)||
                !WestCampaign.get(a.level).scene.belongs(f)||e.getSource().getDirectEntity()!=p||
                !e.getSource().is(DamageTypes.PLAYER_ATTACK)||a.attackAt!=a.level.getGameTime()){
            a.fault="unauthorized damage";return;
        }
        if(a.target==f){a.targetHp=f.getHealth();a.amount=e.getAmount();}
    }
    private void impact(ServerPlayer p,WestClash w,long now){
        var b=bar(p);
        check(b.getInt("steps")==0&&b.getLong("seq")==attacks,"unmatched stamina cost at "+now+" "+b);
        if(target==null)return;
        int after=b.getInt("points"),i=target.sandIndex();
        check(!p.isSprinting()&&seq+1==attacks&&before-after==RoadEffort.RULES.swing()&&
                attackAt>=OPEN&&now-attackAt<=1,"wrong charge for one real swing "+before+" -> "+b);
        if(amount>0){
            float loss=Math.min(amount,targetHp-target.getHealth());
            int wearNow=p.getMainHandItem().getDamageValue()-wear;
            check(ids[i]==target.getId()&&loss>0&&target.getHealth()==w.hp(i)&&wearNow>0,
                    "direct sword hit missing from ledger or weapon");
            log("WEST_JOIN_HIT batch="+batch+" at="+now+" slot="+i+" hp="+targetHp+" loss="+loss+
                    " left="+w.hp(i)+" wear="+wearNow+" swings="+attacks+" effort="+before+"->"+after+
                    " seq="+seq+"->"+b.getLong("seq")+" sprint=false");
            hurt=true;
        }
        target=null;
    }

    private void battle(ServerPlayer p,WestCampaign c,long now){
        var w=c.fight();
        check(c.plan()==Plan.BATTLE&&w!=null&&w.opened()==OPEN&&c.started()==CALL&&c.batch()!=null,
                "no dispatch at "+now+" order="+c.plan()+" start="+c.started());
        if(batch==null){
            var ford=SandFront.get(level);
            check(now==CALL&&prior!=null&&!prior.equals(c.batch())&&ford.opened()==16000&&
                    ford.phase()==cn.crownatlas.conflict.Conflict.Phase.STANDOFF&&!c.met(owner)&&
                    w.ally(owner)==0&&!w.withdrawn(owner),"wrong initial allegiance or muster");
            batch=c.batch();
            log("WEST_JOIN_CALL batch="+batch+" prior="+prior+" at="+now+" muster=16000 walked="+metres);
        }
        check(batch.equals(c.batch())&&SandFront.get(level).allegiance(owner)==0,"switched battle");
        if(wing!=null)wing.observe(p,c,w,now);
        if(now<OPEN){
            check(c.phase()==Phase.MARCH&&w.alive(1)==12&&w.alive(2)==12&&
                    !w.permits(owner,now)&&!w.withdrawn(owner)&&p.getHealth()==20,"premature engagement");
            for(int i=0;i<ids.length;i++){
                var f=c.scene.fighter(i);
                if(f==null){check(now<CALL+700,"missing soldier "+i);continue;}
                check(!f.gateHostile(p)&&!f.visibleEnemy()&&f.getHealth()==20&&f.sandIndex()==i&&
                        SandFront.group(batch,i).equals(f.run())&&RoadFighter.id(level,f.run(),i%6).equals(f.getUUID()),
                        "wrong precontact actor "+i);
                ids[i]=f.getId();
            }
            if(c.met(owner)&&!contact){
                check(clicks==1&&w.ally(owner)==0&&!crouched,"first contact was binding");
                offered=now;contact=true;
                log("WEST_JOIN_OFFER batch="+batch+" at="+now+" captain=0 shift=false ally=0 empty=true");
            }
            if(w.ally(owner)>0&&!joined){
                check(clicks==2&&contact&&w.ally(owner)==1&&crouched&&now-offered>=8&&now-offered<=200,
                        "no deliberate acceptance");
                joined=true;
                log("WEST_JOIN_SWORN batch="+batch+" at="+now+" captain=0 shift=true ally=1 live=false");
            }
            return;
        }
        if(wing!=null)return;
        if(flag!=null){flag.observe(p,c,w,now,ids);return;}
        if(now==OPEN){
            check(c.phase()==Phase.WAR&&c.scene.attended(batch)&&joined&&armed&&w.permits(owner,now)&&
                    WestMelee.inside(p.position())&&w.alive(1)==12&&w.alive(2)==12,"missed real contact");
            for(int i=0;i<ids.length;i++){
                var f=c.scene.fighter(i);boolean foe=SandFront.side(i)==2;
                check(f!=null&&ids[i]==f.getId()&&foe==f.gateHostile(p)&&foe==f.visibleEnemy(),"wrong side "+i);
            }
            log("WEST_JOIN_OPEN batch="+batch+" at="+now+" company=12 enemy=12 armed=true");
        }
        impact(p,w,now);
        if(relic!=null)relic.observe(p,c,now);
        if(w.withdrawn(owner)&&!quit){
            double range=p.position().distanceTo(CENTER);
            check(hurt&&range>70&&range<73&&w.ally(owner)==0,"withdrawal without walking out");
            quit=true;
            log("WEST_JOIN_QUIT batch="+batch+" at="+now+" range="+range+" ally=0");
        }
        check(quit==w.withdrawn(owner)&&w.ally(owner)==(quit?0:1)&&(!quit||!w.canPledge(now)),
                "lost or repeated commission");
        if(w.ended()!=0&&closed==0){
            check(hurt&&w.ended()==now&&c.phase()==Phase.REST&&!w.pact(),"premature settlement");
            closed=now;
            log("WEST_JOIN_END batch="+batch+" at="+now+" winner="+w.winner()+" wheat="+w.alive(1)+
                    " copper="+w.alive(2)+" withdrawn="+quit);
        }
    }
    @Override public void sample(ServerPlayer p){
        var c=WestCampaign.get(level);
        var b=VoyageBook.get(level);
        double stride=p.position().subtract(feet).horizontalDistance();
        check(fault==null&&p.serverLevel()==level&&p.getUUID().equals(owner)&&p.isAlive()&&
                !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&b.contract(owner)==null&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.getAbilities().invulnerable&&!p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.getArmorValue()==0&&p.getOffhandItem().isEmpty()&&stride<1.3&&!c.locked(),
                "invalid west volunteer "+p.position()+" cause="+fault);
        if(!fixture){prepare(p,c);return;}
        long now=level.getGameTime();
        var blade=p.getInventory().getItem(1);
        check(now-level.getDayTime()==SKIP&&now==tick+1&&(wing!=null||flag!=null?p.getInventory().isEmpty():
                blade.is(Items.IRON_SWORD)&&blade.getDamageValue()>=wear&&p.getInventory().countItem(Items.IRON_SWORD)==1),
                "changed clock or kit at "+now);
        crouched=p.isShiftKeyDown();armed=p.getMainHandItem().is(Items.IRON_SWORD);
        metres+=stride;feet=p.position();
        if(p.distanceToSqr(11721.5,p.getY(),7996.5)<1)turn=true;
        if(turn&&p.distanceToSqr(11601.5,71.5,7996.5)<1.45)station=true;
        if(now>=DETOUR&&now<CALL){
            check(station&&metres>396&&(wing!=null&&now>=CALL-180||p.distanceToSqr(WATCH)<1)&&c.started()==DETOUR&&
                    c.plan()==Plan.DETOUR&&c.batch()!=null&&!c.met(owner),"skipped west watch or detour");
            prior=c.batch();
            if(wing!=null)wing.neutral(p,c,now);
        }
        if(now>=CALL)battle(p,c,now);
        tick=now;
    }
    boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.26)&&mc.player.onGround())return true;
        mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround());
        return false;
    }
    boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,int n,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,frames().get(n));
        return !writing;
    }
    private void next(Step value){step=value;age=0;}
    RoadFighter body(Minecraft mc,int i){
        return mc.level.getEntity(ids[i]) instanceof RoadFighter f&&f.isAlive()?f:null;
    }
    boolean face(Minecraft mc,RoadFighter f){
        return f!=null&&walk.face(mc,f.getX(),f.getY()+1.1,f.getZ())&&
                mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==f;
    }
    private void speak(Minecraft mc,BiPredicate<Minecraft,String> shot,boolean shift){
        var p=mc.player;
        var captain=body(mc,0);
        mc.options.keyShift.setDown(shift);
        boolean aimed=face(mc,captain);
        if(clicked<0){
            if(!aimed||shift!=crouched||shift!=p.isShiftKeyDown()||age<10||!p.getMainHandItem().isEmpty())return;
            check(captain.gateSide()==3&&!captain.visibleEnemy()&&p.distanceTo(captain)<3.2&&
                    RoadPulse.meter()<0&&mc.gameMode.interact(p,captain,InteractionHand.MAIN_HAND).consumesAction(),
                    "no real empty-hand conversation");
            clicked=tick;
        }
        boolean answer=shift?joined&&sworn==1:contact&&deployed==1&&count==1&&invited==1&&!joined;
        if(photo(mc,shot,shift?3:2,answer&&aimed&&tick>=clicked+9)){
            clicked=-1;next(shift?Step.ARM:Step.CONFIRM);
        }
    }
    private void strike(Minecraft mc,BiPredicate<Minecraft,String> shot){
        var p=mc.player;
        int meter=RoadPulse.meter();
        if(inputs>0&&meter==80)paidBar=true;
        if(hurt){
            if(photo(mc,shot,5,paidBar))next(Step.RETREAT);
            return;
        }
        RoadFighter closest=null;
        double best=Double.MAX_VALUE;
        for(int i=0;i<ids.length;i++)if(SandFront.side(i)==2){
            var f=body(mc,i);
            if(f==null||!f.visibleEnemy()||!p.hasLineOfSight(f))continue;
            double d=p.distanceToSqr(f);
            if(d<best){best=d;closest=f;}
        }
        if(closest==null||!face(mc,closest)||best>2.7*2.7||closest.hurtTime>0||p.isSprinting()||
                p.getAttackStrengthScale(.5f)<.97||meter!=100||tick-swung<16)return;
        check(armed&&p.getMainHandItem().is(Items.IRON_SWORD)&&closest.gateSide()==4,"wrong weapon or foe");
        inputs++;swung=tick;paidBar=false;
        mc.gameMode.attack(p,closest);p.swing(InteractionHand.MAIN_HAND);
    }

    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(!fixture||mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        check(mc.screen==null&&mc.options.renderDistance().get()>=8,"wrong west encounter view");
        if(relic!=null&&step==Step.RETREAT)return relic.drive(mc,shot,tick,crouched);
        if(wing!=null&&step==Step.WATCHING)return wing.drive(mc,shot,tick,crouched,contact&&invited==1,joined&&sworn==1);
        if(++age%300==0)log("WEST_JOIN_WALK step="+step+" at="+tick+" feet="+p.position()+
                " spoke="+contact+" joined="+joined+" sword="+armed+" meter="+RoadPulse.meter()+" inputs="+inputs);
        check(age<3000&&tick<OPEN+1850,"stalled "+step+" at="+tick+" feet="+p.position());
        if(flag!=null&&step==Step.ARM)return flag.drive(mc,shot,tick,crouched);
        boolean aim;
        switch(step){
            case NORTH->{if(go(mc,11721.5,7996.5))next(Step.WEST);}
            case WEST->{if(go(mc,11601.5,7996.5))next(Step.BEND);}
            case BEND->{if(go(mc,11521.5,7996.5))next(Step.HILL);}
            case HILL->{if(go(mc,11481.5,7997.65))next(Step.ROAD);}
            case ROAD->{if(go(mc,WATCH.x,7998.78))next(Step.PERCH);}
            case PERCH->{if(go(mc,WATCH.x,WATCH.z))next(Step.WATCHING);}
            case WATCHING->{
                aim=walk.face(mc,11442,79,8010.5);
                if(photo(mc,shot,0,aim&&batch!=null&&tick>=CALL+560))next(Step.APPROACH);
            }
            case APPROACH->{
                if(go(mc,11450.8,8030.5))next(Step.OFFICER);
            }
            case OFFICER->{
                var f=body(mc,0);
                if(photo(mc,shot,1,face(mc,f)&&p.distanceTo(f)<3&&age>=10&&RoadPulse.meter()<0))
                    next(Step.ASK);
            }
            case ASK->speak(mc,shot,false);
            case CONFIRM->speak(mc,shot,true);
            case ARM->{
                if(age==1)KeyMapping.click(mc.options.keyHotbarSlots[1].getKey());
                if(armed&&p.getMainHandItem().is(Items.IRON_SWORD)&&!crouched&&!p.isShiftKeyDown())
                    next(Step.LINE);
            }
            // One uninterrupted walk onto the northern file. Let its shield
            // close the last few blocks instead of tapping W to chase it.
            case LINE->{if(go(mc,11462.8,8018.5))next(Step.FACE);}
            case FACE->{
                var f=body(mc,21);
                aim=f!=null&&walk.face(mc,f.getX(),f.getY()+1.1,f.getZ());
                if(photo(mc,shot,4,aim&&tick>=OPEN&&f.visibleEnemy()&&RoadPulse.meter()==100)){
                    fullBar=true;next(Step.FIGHT);
                }
            }
            case FIGHT->strike(mc,shot);
            case RETREAT->{if(go(mc,WATCH.x,7998.78))next(Step.LEAVE);}
            case LEAVE->{
                if(quit||closed>0)next(Step.LOOK);
                else if(go(mc,11528.5,7996.5))check(age<420,"no withdrawal beyond 70 m");
            }
            case LOOK->{
                aim=walk.face(mc,CENTER.x,79.5,CENTER.z);
                if(photo(mc,shot,6,aim&&age>12&&RoadPulse.meter()<0&&(quit?left==1:result!=null)))
                    next(Step.RETURN);
            }
            case RETURN->{
                if(go(mc,WATCH.x,7998.78))next(Step.PERCH_BACK);
            }
            case PERCH_BACK->{if(age>=10&&go(mc,WATCH.x,WATCH.z))next(Step.FINISH);}
            case FINISH->{
                aim=walk.face(mc,CENTER.x,79.5,CENTER.z);
                if(photo(mc,shot,7,aim&&closed>0&&tick>=closed+15&&result!=null))next(Step.DONE);
            }
            case DONE->{return age>5;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var c=WestCampaign.get(level);var w=c.fight();
        var restored=WestCampaign.read(c.save(new CompoundTag()));
        if(relic!=null){
            check(fault==null&&joined&&!quit&&left==0&&deployed==1&&count==1&&clicks==2&&contact&&invited==1&&sworn==1&&
                    hurt&&fullBar&&paidBar&&inputs==attacks&&attacks>0&&closed==w.ended()&&c.result().getString().equals(result)&&
                    c.phase()==Phase.REST&&w.winner()==1&&restored.met(owner)&&!restored.locked()&&batch.equals(restored.batch()),
                    "lost west service or victory");
            relic.verify(p,c,restored);return;
        }
        if(flag!=null){
            check(fault==null&&clicks==2&&contact&&joined&&!quit&&left==0&&invited==1&&sworn==1&&
                    attacks==0&&inputs==0&&!armed&&p.getInventory().isEmpty()&&p.isAlive()&&
                    VoyageBook.get(level).coins(owner)==6&&!restored.locked()&&restored.met(owner)&&
                    batch.equals(restored.batch()),"lost the unarmed standard rescue");
            flag.verify(p,w,restored);return;
        }
        if(wing!=null){
            check(fault==null&&clicks==4&&contact&&joined&&!quit&&left==0&&invited==1&&sworn==1&&
                    attacks==0&&inputs==0&&!armed&&p.getInventory().isEmpty()&&p.getHealth()==20&&
                    VoyageBook.get(level).coins(owner)==6&&!restored.locked()&&restored.met(owner)&&
                    batch.equals(restored.batch()),"lost the unarmed western commission");
            wing.verify(p,w,restored);return;
        }
        check(step==Step.DONE&&deployed==1&&count==1&&invited==1&&sworn==1&&left==(quit?1:0)&&
                clicks==2&&contact&&joined&&inputs==attacks&&attacks>0&&hurt&&fullBar&&paidBar&&
                w.ended()==closed&&c.phase()==Phase.REST&&c.result().getString().equals(result)&&
                !w.permits(owner,tick)&&fault==null&&p.distanceToSqr(WATCH)<1&&p.isAlive()&&
                RoadVigor.rank(p)==0&&VoyageBook.get(level).coins(owner)==6&&
                !restored.locked()&&restored.met(owner)&&batch.equals(restored.batch())&&
                restored.fight().winner()==w.winner()&&restored.fight().withdrawn(owner)==quit&&
                restored.fight().ally(owner)==(quit?0:1),"west volunteer lost evidence or progress");
        log("REGIONAL_WEST_JOIN_OK batch="+batch+" at="+tick+" winner="+w.winner()+" withdrawn="+quit+
                " offers=1 sworn=1 swings="+attacks+" hud=100->80->hidden reported=true roundtrip=true silver=6 hp="+p.getHealth());
    }
}
