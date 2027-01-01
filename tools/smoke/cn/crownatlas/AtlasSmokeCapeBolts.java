package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.CapeConvoy.*;
import static java.lang.Math.*;

/** Fresh Cape world or the same river winner still aboard. Only the fresh
 * preset brings equipment. Neither path writes a prize or modifies a shot. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCapeBolts implements AtlasSmokeRegional {
    private enum Step { EDGE, PIER, BOARD, PROW, CAST, WATCH, WEST, EAST, TURNING, CLAIM, SAVE, BACK }
    private record Aim(Vec3 eye,int tick,int mask){}
    private record Round(int lane,int tick){}
    private static volatile WeakReference<AtlasSmokeCapeBolts> active=new WeakReference<>(null);
    private static final double X=DeltaLanding.CAPE_X+.5,Z=DeltaLanding.CAPE_Z+.5;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final List<String> frames;
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed,elapsed;
    private final int silver,stock,slot;
    private final boolean river;
    private final UUID[] wings=new UUID[3],actors=new UUID[3];
    private final Map<UUID,Round> hostile=new HashMap<>(),shots=new HashMap<>();
    private final Set<UUID> wounds=new HashSet<>(),hits=new HashSet<>();
    private volatile UUID hull;
    private volatile Step step;
    private volatile int tick,crouch,spent,damage,withdrawn,stable,checks;
    private volatile boolean started,loaded,moored;
    private volatile RuntimeException fault;
    private volatile Aim aim;
    private volatile AtlasSmokeFreeMarchSave reload;
    private UUID impact;
    private long impactTime;
    private float hp;
    private Vec3 previous;
    private double metres,walked;
    private int roundMast;
    private int draw,rounds,mask,parallel;
    private CompoundTag berth;
    private ListTag pack;
    private boolean writing;
    private int age,frame,clicks,attempt=-100;

    static List<String> labels(boolean fromRiver){
        return List.of("pier","cast","ambush","hurt","west","stow","east","clear","turn","mail","back")
                .stream().skip(fromRiver?1:0).map(s->"regional_bolts_"+s).toList();
    }
    @Override public List<String> frames(){return frames;}
    boolean fromRiver(){return river;}
    static AtlasSmokeCapeBolts handoff(ServerPlayer p,Path save,String scratch,long seed,UUID ship){
        return new AtlasSmokeCapeBolts(p,save,scratch,seed,java.util.Objects.requireNonNull(ship));
    }
    AtlasSmokeCapeBolts(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,null);
    }
    private AtlasSmokeCapeBolts(ServerPlayer p,Path save,String scratch,long seed,UUID ship){
        owner=p.getUUID();this.save=save;this.scratch=scratch;this.seed=seed;
        river=ship!=null;frames=labels(river);silver=river?2:6;
        var l=p.serverLevel();var b=VoyageBook.get(l);var bag=p.getInventory();
        previous=p.position();hp=p.getHealth();elapsed=b.elapsed;
        check(Boolean.getBoolean("atlas.smoke")&&scratch.startsWith("AtlasQA-")&&
                l.getServer().isSingleplayerOwner(p.getGameProfile())&&l.getServer().getPlayerCount()==1&&
                l==l.getServer().overworld()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !b.locked()&&b.coins(owner)==silver&&p.isAlive()&&p.onGround()&&prior(CapeRange.record(p),0),
                "unexpected Cape host, funds or award");
        if(!river){
            check(FirstStop.CAPE.feet().equals(p.blockPosition())&&p.getPersistentData().getBoolean(FirstStop.CAPE.seen())&&
                    previous.distanceToSqr(X-19,66,Z)<.1&&hp==20&&elapsed==0&&bag.isEmpty()&&bag.selected==0,
                    "not the fresh unarmed Cape fixture");
            slot=0;
            bag.setItem(slot,new ItemStack(Items.CROSSBOW).setHoverName(RiverDuel.msg("bolt")));
            bag.setItem(1,new ItemStack(Items.ARROW,10));bag.setChanged();p.inventoryMenu.broadcastChanges();
            step=Step.EDGE;
        }else{
            var t=LakeLaunch.savedSouth(l);
            check(departure(t)&&t.ship().equals(ship)&&
                    l.getEntity(ship) instanceof Windship lead&&lead.aboard(p)&&lead.mooring()&&
                    bag.countItem(Items.BOW)==1,"not the river ship or crew");
            int which=-1;
            for(int i=0;i<9;i++)if(bag.getItem(i).is(Items.CROSSBOW))which=i;
            check(which>=0,"missing carried river crossbow");slot=which;step=Step.PROW;
        }
        stock=bag.countItem(Items.ARROW);
        check(stock>=2&&(river||stock==10)&&tool(bag.getItem(slot))&&!bag.getItem(slot).isDamaged()&&
                !CrossbowItem.isCharged(bag.getItem(slot))&&bag.countItem(Items.CROSSBOW)==1&&
                bag.countItem(Items.CHAINMAIL_CHESTPLATE)==0,"expected unspent river prize");
        log("BOLTS_KIT fixture="+!river+" loaded=false wear=0 arrows="+stock+" silver="+silver+" river="+(river?2:0)+" cape=0");
        if(river)bind(l,ship);
        active=new WeakReference<>(this);
    }
    // A downriver arrival records the end of the Cape leg. Only the
    // fresh Cape preset and the later offshore return are at tick zero.
    private boolean departure(LakeLaunch t){
        return t!=null&&!t.locked()&&t.atCape()&&t.docked()&&!t.convoy()&&
                (river?t.reach()==RiverReach.CAPE&&!t.upstream()&&t.tick()==RiverReach.CAPE.last(false):t.tick()==0);
    }
    private boolean prior(CompoundTag root,int stage){
        return root!=null&&CapeRaid.PRIZE.status(root,owner)==stage&&RiverDuel.status(root,owner)==(river?2:0)&&
                DeckArrow.marks(root,owner)==0&&CapeGuard.stamp(root,owner)==0;
    }
    private static boolean tool(ItemStack item){
        return item.is(Items.CROSSBOW)&&item.getCount()==1&&!item.isEnchanted()&&item.hasCustomHoverName()&&
                item.getHoverName().equals(RiverDuel.msg("bolt"));
    }
    private static boolean mail(ItemStack item){
        return item.is(Items.CHAINMAIL_CHESTPLATE)&&item.getCount()==1&&!item.isDamaged()&&!item.isEnchanted()&&
                item.hasCustomHoverName()&&item.getHoverName().equals(CapeRaid.msg("mail"));
    }
    private void bind(ServerLevel level,UUID id){
        for(int i=0;i<3;i++){
            wings[i]=LakeWings.identity(id,i);
            if(i>0)actors[i]=Wayfarer.stableId(level,CapeRaid.id(wings[i]));
        }
        check(Set.of(id,wings[0],wings[1],wings[2],actors[1],actors[2]).size()==6,"duplicate sea crew");
        log("BOLTS_PIER ship="+id+" walked="+walked+" relay="+river);
        hull=id;
    }
    private static int target(int mask){return mask==0?1:mask==1?2:0;}
    private int lane(UUID id){return id.equals(actors[1])?1:id.equals(actors[2])?2:0;}

    // Observe vanilla spawns and impact events, never move or replace a projectile.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void spawn(EntityJoinLevelEvent e){
        var run=active.get();
        if(run==null||run.hull==null||e.loadedFromDisk()||!(e.getLevel() instanceof ServerLevel l)||
                !(e.getEntity() instanceof Arrow a)||a.getOwner()==null)return;
        try{run.fire(l,a);}catch(RuntimeException ex){run.fault=ex;}
    }
    private void fire(ServerLevel l,Arrow a){
        UUID who=a.getOwner().getUUID(),id=a.getUUID();int i=lane(who);
        if(i==0&&!owner.equals(who))return;
        var trip=LakeLaunch.savedSouth(l);
        check(trip!=null&&trip.ship().equals(hull)&&trip.sailing()&&trip.offshore()&&trip.raid()>=0&&
                trip.tick()>=FORM&&trip.tick()<BREAK&&a.tickCount==0&&
                !shots.containsKey(id)&&!hostile.containsKey(id),"foreign bolt or voyage");
        int n=trip.tick();
        if(i!=0){
            int first=i==1?580:630;
            check(n>=first&&n<=first+200&&(n-first)%100==0&&(mask&DeckArrow.bit(i))==0&&
                    !a.shotFromCrossbow()&&a.getDeltaMovement().x*DeckArrow.side(i)>0&&
                    a.position().distanceToSqr(a.getOwner().position())<4,"invalid launch from "+i+" at "+n);
            hostile.put(id,new Round(i,n));
            log("BOLTS_IN tick="+n+" lane="+i+" actor="+who+" id="+id);
        }else{
            int side=target(mask);
            check(trip.raid()==mask&&side!=0&&damage>0&&loaded&&a.shotFromCrossbow()&&shots.size()==spent&&rounds==spent+1&&
                    a.getDeltaMovement().length()>2.85&&a.getDeltaMovement().x*DeckArrow.side(side)<0&&
                    a.position().distanceToSqr(a.getOwner().getEyePosition())<.25,
                    "unobserved crossbow release at "+n);
            shots.put(id,new Round(side,n));
            log("BOLTS_OUT tick="+n+" lane="+side+" n="+shots.size()+" id="+id+" v="+a.getDeltaMovement());
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hit(ProjectileImpactEvent e){
        var run=active.get();
        if(run==null||e.getImpactResult()!=ProjectileImpactEvent.ImpactResult.DEFAULT||
                !(e.getProjectile() instanceof Arrow a)||!(a.level() instanceof ServerLevel l)||
                !(e.getRayTraceResult() instanceof EntityHitResult body))return;
        var round=run.shots.get(a.getUUID());
        if(round!=null&&round.lane==run.lane(body.getEntity().getUUID())){
            run.impact=a.getUUID();run.impactTime=l.getGameTime();
        }
    }

    private void quiver(ServerPlayer p,int n){
        var bag=p.getInventory();var bow=bag.getItem(slot);
        int used=bow.getDamageValue();boolean now=CrossbowItem.isCharged(bow);
        check(tool(bow)&&bag.countItem(Items.CROSSBOW)==1&&bag.countItem(Items.BOW)==(river?1:0)&&
                used==shots.size()&&used>=spent&&used<=spent+1&&
                bag.countItem(Items.ARROW)==stock-used-(now?1:0),"wrong arrow debit tick="+n+" used="+used+
                " loose="+bag.countItem(Items.ARROW)+" loaded="+now+" shots="+shots.size());
        if(p.isUsingItem()&&p.getUseItem().is(Items.CROSSBOW)){
            check(started&&n>=FORM&&n<BREAK&&mask!=3,"loading outside broadside");
            draw++;
        }
        if(now&&!loaded){
            check(draw>=CrossbowItem.getChargeDuration(bow)-1&&CrossbowItem.containsChargedProjectile(bow,Items.ARROW)&&
                    rounds==used&&mask!=3,"unverified load at "+n+" draw="+draw);
            log("BOLTS_LOAD tick="+n+" lane="+target(mask)+" n="+(++rounds)+" draw="+draw+" left="+(stock-rounds));
            draw=0;
        }
        check(rounds==used+(now?1:0),"lost charged projectile");
        spent=used;loaded=now;
    }
    private void battle(ServerPlayer p,LakeLaunch t,int n){
        var level=p.serverLevel();
        for(int i=0;i<3;i++){
            var pose=wing(n,i);
            check(level.getEntity(wings[i]) instanceof Windship wing&&wing.wingLane()==i&&
                    wing.lakeUnderWay()&&pose.speed()>.36&&wing.position().distanceToSqr(pose.x(),67,pose.z())<1e-6&&
                    wing.getParts()[DeckFloor.RADIUS].canBeCollidedWith(),"lost physical deck "+i+" at "+n);
            if(i==0)continue;
            var ship=(Windship)level.getEntity(wings[i]);
            check(level.getEntity(actors[i]) instanceof Wayfarer hand&&hand.isAlive()&&ship.aboard(hand)&&
                    hand.identity().equals(CapeRaid.id(wings[i])),"lost pirate "+i+" at "+n);
            var hand=(Wayfarer)level.getEntity(actors[i]);
            int bit=DeckArrow.bit(i);
            if((t.raid()&bit)==0){
                var frame=ship.frame();
                check(hand.isPickable()&&!hand.isInvulnerable()&&hand.getMainHandItem().is(Items.BOW)&&
                        abs(frame.u(hand.getX(),hand.getZ())-DeckArrow.side(i)*WingBowman.U)<.01&&
                        abs(frame.v(hand.getX(),hand.getZ())-WingBowman.V)<.01,"unarmed or misplaced pirate "+i);
            }else if((withdrawn&bit)==0&&hand.getMainHandItem().isEmpty()&&hand.activity()==Wayfarer.Activity.REST){
                check((mask&bit)!=0&&abs(ship.frame().u(hand.getX(),hand.getZ()))<WingBowman.U-.5,"early withdrawal");
                withdrawn|=bit;log("BOLTS_RETREAT tick="+n+" lane="+i+" actor="+actors[i]);
            }
        }
        if(n==FORM&&tick<FORM){
            check(t.save(new CompoundTag()).getInt("v")==10&&t.raid()==0,"raid not saveable");
            log("BOLTS_FORM tick="+n+" ship="+hull+" far="+wings[0]+" west="+wings[1]+" east="+wings[2]+
                    " left="+actors[1]+" right="+actors[2]+" v=10");
        }
        if(n>tick&&n<BREAK)parallel++;
        float health=p.getHealth();
        if(health<hp){
            var src=p.getLastDamageSource();
            check(src!=null&&src.getEntity()!=null&&src.getDirectEntity() instanceof Arrow,"unrelated wound");
            var id=src.getDirectEntity().getUUID();var r=hostile.get(id);
            check(r!=null&&wounds.add(id)&&lane(src.getEntity().getUUID())==r.lane&&
                    n>r.tick&&n-r.tick<=16,"not a live hostile arrow");
            log("BOLTS_HURT tick="+n+" lane="+r.lane+" id="+id+" hp="+hp+" to="+health);
            damage++;
        }
        hp=health;
        if(t.raid()!=mask){
            int i=target(mask);var r=shots.get(impact);
            check(r!=null&&impactTime==level.getGameTime()&&r.lane==i&&hits.add(impact)&&
                    n>r.tick&&n-r.tick<=16&&t.raid()==(mask|DeckArrow.bit(i))&&n<BREAK&&
                    spent==shots.size()&&damage>0,"no matching impact at "+n+" old="+mask+" now="+t.raid());
            mask=t.raid();
            log("BOLTS_HIT tick="+n+" lane="+i+" mask="+mask+" id="+impact+" actor="+actors[i]+" wear="+spent);
            impact=null;
        }
        aim=new Aim(p.getEyePosition(),n,mask);
    }
    private void paid(ServerPlayer p,LakeLaunch trip){
        var bag=p.getInventory();
        check(owner.equals(p.getUUID())&&trip!=null&&trip.atCape()&&!trip.locked()&&trip.docked()&&
                trip.tick()==0&&!trip.convoy()&&trip.raid()==-1&&trip.guard()==-1&&trip.duel()==-1&&
                hull.equals(trip.ship())&&trip.visitor()==null&&trip.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null&&
                p.serverLevel().getEntity(hull) instanceof Windship s&&s.mooring()&&s.aboard(p)&&
                prior(CapeRange.record(p),2)&&!loaded&&bag.countItem(Items.CHAINMAIL_CHESTPLATE)==1&&
                bag.countItem(Items.ARROW)==stock-spent&&bag.countItem(Items.CROSSBOW)==1&&
                tool(bag.getItem(slot))&&bag.getItem(slot).getDamageValue()==spent,"wrong receipt or ship");
    }
    CompoundTag receipt(ServerPlayer p,Vec3 feet){
        var trip=LakeLaunch.savedSouth(p.serverLevel());paid(p,trip);
        check(p.position().distanceToSqr(feet)<.04&&mail(p.getMainHandItem()),"lost selected mail or berth");
        var items=p.getInventory().save(new ListTag());
        if(pack==null)pack=items;
        else check(pack.equals(items),"changed inventory or second mail after rejoin");
        return trip.save(new CompoundTag());
    }
    void disk(CompoundTag player,CompoundTag data,CompoundTag account,Vec3 feet,long time,long day){
        var b=VoyageBook.read(account);var trip=LakeLaunch.readSouth(data);
        var root=player.getCompound("ForgeData").getCompound(Player.PERSISTED_NBT_TAG);
        check(data.getInt("v")==6&&trip.atCape()&&!trip.locked()&&trip.docked()&&trip.tick()==0&&!trip.convoy()&&
                trip.raid()==-1&&trip.rejoin(owner,feet.x,feet.y,feet.z)!=null&&hull.equals(trip.ship())&&
                day==time+elapsed&&!b.locked()&&b.elapsed==elapsed&&b.coins(owner)==silver&&prior(root,2)&&
                player.getList("Inventory",Tag.TAG_COMPOUND).equals(pack),"damaged Cape file");
        log("BOLTS_DISK world="+scratch+" ship="+hull+" silver="+silver+" mail=1 cape=2 wear="+spent+
                " arrows="+(stock-spent)+" v=6");
    }
    @Override public void sample(ServerPlayer p){
        if(fault!=null)throw fault;
        var phase=step;if(phase==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var book=VoyageBook.get(l);var bag=p.getInventory();
        double stride=p.position().subtract(previous).horizontalDistance();
        check(l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()+elapsed&&
                book.elapsed==elapsed&&!book.locked()&&book.coins(owner)==silver&&book.contract(owner)==null&&
                owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.isInWaterOrBubble()&&!p.isInWall()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                stride<(started?2.5:1.4)&&abs(previous.y-p.getY())<1.5,"lost sailor, wallet or clock at "+p.position());
        if(!started)walked+=stride;previous=p.position();
        if(phase==Step.EDGE)return;
        var t=LakeLaunch.savedSouth(l);
        if(hull==null){
            if((t==null||l.getEntity(t.ship())==null)&&phase==Step.PIER)return;
            check(t!=null&&!t.locked()&&t.atCape()&&t.tick()==0&&walked>18&&p.position().distanceToSqr(X,66,Z)<.7&&
                    DeltaLanding.ready(l,true),"missed Cape pier");
            bind(l,t.ship());
        }
        check(t!=null&&!t.locked()&&hull.equals(t.ship())&&l.getEntity(hull) instanceof Windship lead&&
                lead.river()&&!lead.wing()&&lead.mooring()==t.docked()&&lead.lakeUnderWay()==t.sailing(),"lost packet");
        var ship=(Windship)l.getEntity(hull);
        if(!started&&t.docked()){
            check(departure(t)&&t.raid()<0&&prior(CapeRange.record(p),0),"unrequested voyage");
            crouch=ship.aboard(p)&&p.isShiftKeyDown()&&tool(p.getMainHandItem())&&
                    ship.frame().v(p.getX(),p.getZ())>=3?crouch+1:0;
            hp=p.getHealth();return;
        }
        if(!started){
            check(phase==Step.WATCH&&crouch>=5&&p.isShiftKeyDown()&&t.raid()==0&&t.tick()<=1&&
                    tool(p.getMainHandItem())&&ship.frame().v(p.getX(),p.getZ())>=3,"missing Shift+B on prow");
            started=true;log("BOLTS_CAST ship="+hull+" crouch="+crouch+" silver="+silver);
        }
        int n=t.docked()?LAST:t.tick();var pose=at(n);
        check(n>=tick&&n<=tick+1&&ship.aboard(p)&&ship.position().distanceToSqr(pose.x(),67,pose.z())<1e-6,
                "lost moving deck "+tick+" -> "+n);
        if(n>tick)metres+=hypot(pose.x()-at(tick).x(),pose.z()-at(tick).z());
        quiver(p,n);
        if(!t.docked()){
            check(t.offshore()&&t.owns(owner)&&t.sailing()&&t.raid()>=0&&t.guard()==-1&&t.duel()==-1&&
                    tool(p.getMainHandItem())&&bag.countItem(Items.CHAINMAIL_CHESTPLATE)==0&&
                    prior(CapeRange.record(p),0),"stopped drill or early payout at "+n);
            if(n>=FORM&&n<BREAK)battle(p,t,n);
            else check(n<FORM?t.raid()==0&&spent==0:t.raid()==3&&withdrawn==3,"outside raid window");
            if(n==BREAK&&n>tick){
                check(parallel==BREAK-FORM&&mask==3&&damage>0&&spent==rounds&&!loaded,"lost broadside");
                log("BOLTS_BREAK tick="+n+" decks=4 steps="+parallel+" mask="+mask+" shots="+spent+" hurt="+damage);
            }
        }else{
            paid(p,t);
            if(!moored){
                check(mask==3&&withdrawn==3&&metres>952&&DeltaLanding.ready(l,true),"short voyage");
                log("BOLTS_DOCK ship="+hull+" tick="+n+" metres="+metres+" silver="+silver+" mail=1");
                moored=true;
            }
            if(phase==Step.CLAIM){
                var data=t.save(new CompoundTag());stable=data.equals(berth)?stable+1:0;berth=data;
            }
            if(phase==Step.BACK){
                check(reload.done()&&mail(p.getMainHandItem())&&bag.save(new ListTag()).equals(pack),"repeat mail");
                checks++;
            }
        }
        tick=n;
    }

    private void next(){step=Step.values()[step.ordinal()+1];age=0;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> put,boolean ready){
        if(!ready&&!writing)return false;
        writing=!put.test(mc,frames.get(frame));
        if(!writing)frame++;
        return !writing;
    }
    private boolean move(Minecraft mc,double x,double z){
        boolean near=walk.go(mc,x,z,.3);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&(mc.player.horizontalCollision||
                step==Step.BOARD&&mc.player.getY()<66.5))mc.options.keyJump.setDown(true);
        return near&&mc.player.onGround();
    }
    private Wayfarer enemy(Minecraft mc,int i){
        for(var body:mc.level.getEntitiesOfClass(Wayfarer.class,mc.player.getBoundingBox().inflate(38)))
            if(body.getUUID().equals(actors[i])&&CapeRaid.id(wings[i]).equals(body.identity()))return body;
        return null;
    }
    // The moving torso is sampled once per collision sweep. Aim downrange
    // from the actual eye, factoring in a 3.15 m/tick release and gravity.
    static Vec3 lead(int tick,Vec3 eye,int i){
        var f=wing(tick,i).frame();double u=WingBowman.U*DeckArrow.side(i),v=WingBowman.V;
        var spot=new Vec3(f.wx(u,v),LakeCourse.DECK_Y+1.02,f.wz(u,v));
        double time=spot.distanceTo(eye)/3.07;
        return spot.subtract(eye).add(0,.15+.025*time*(time-1),LakeCourse.CRUISE_SPEED*(time-.5));
    }
    private void engage(Minecraft mc,BiPredicate<Minecraft,String> put,int i){
        var p=mc.player;var a=aim;var body=enemy(mc,i);
        check(a!=null&&tick<BREAK,"missed pirate window lane="+i+" tick="+tick);
        if(body==null){mc.options.keyUse.setDown(false);return;}
        int bit=DeckArrow.bit(i);
        if((a.mask&bit)!=0){
            mc.options.keyUse.setDown(false);
            boolean view=walk.face(mc,body.getX(),body.getY()+1,body.getZ());
            if(photo(mc,put,view&&(withdrawn&bit)!=0&&body.getMainHandItem().isEmpty()&&
                    body.activity()==Wayfarer.Activity.REST))next();
            return;
        }
        var offset=lead(a.tick,a.eye,i);
        boolean view=walk.face(mc,p.getX()+offset.x,p.getEyeY()+offset.y,p.getZ()+offset.z);
        if(tick-attempt<12||spent<clicks){
            mc.options.keyUse.setDown(false);
            check(tick-attempt<20,"crossbow click did not fire");
            return;
        }
        check(clicks<stock,"arrows exhausted");
        var bow=p.getMainHandItem();
        if(!tool(bow)||!view)return;
        if(!CrossbowItem.isCharged(bow)){
            boolean hold=!p.isUsingItem()||p.getTicksUsingItem()<CrossbowItem.getChargeDuration(bow)+2;
            mc.options.keyUse.setDown(hold&&!loaded);
            return;
        }
        mc.options.keyUse.setDown(false);
        if(p.isUsingItem()||!loaded)return;
        if(frames.get(frame).endsWith("_hurt")){
            photo(mc,put,damage>0&&p.getHealth()<p.getMaxHealth());
            return;
        }
        if(frames.get(frame).endsWith(i==1?"_west":"_east")&&!photo(mc,put,true))return;
        log("BOLTS_AIM tick="+tick+" lane="+i+" n="+(++clicks)+" target="+body.position()+
                " yaw="+p.getYRot()+" pitch="+p.getXRot());
        attempt=tick;KeyMapping.click(mc.options.keyUse.getKey());
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> put){
        if(step==Step.SAVE){
            if(reload==null)reload=AtlasSmokeFreeMarchSave.atCapePrize(mc,save,scratch,seed,this);
            if(reload.rejoin(mc))next();
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(step==Step.CAST||step==Step.WATCH&&!started);
        if(step!=Step.WEST&&step!=Step.EAST)mc.options.keyUse.setDown(false);
        if(++age%360==0)log("BOLTS_WAIT step="+step+" tick="+tick+" spent="+spent+" feet="+p.position());
        check(age<2050,"Cape timeout "+step+" tick="+tick);
        if(step==Step.EDGE){if(move(mc,X,Z))next();return false;}
        if(hull==null)return false;
        Windship boat=null;
        for(var s:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(24)))
            if(hull.equals(s.getUUID()))boat=s;
        if(boat==null||boat.lakeToken()<=0)return false;
        var f=boat.frame();
        switch(step){
            case PIER->{if(photo(mc,put,age>16&&boat.mooring()&&walk.face(mc,X+8,70,Z)))next();}
            case BOARD->{if(move(mc,X+3.3,Z))next();}
            case PROW->{
                if(p.getInventory().selected!=slot){KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());break;}
                // The river pilot hands us the starboard post. A direct
                // line to the other side runs into the foremast at (0,5).
                if(river&&roundMast<2){
                    double aisle=roundMast==0?2:-2;
                    if(move(mc,f.wx(aisle,3),f.wz(aisle,3)))roundMast++;
                    break;
                }
                if(move(mc,f.wx(-2,4.6),f.wz(-2,4.6))&&tool(p.getMainHandItem())&&
                        SailClient.lakeAction(boat,p)==SailOrder.CAST)next();
            }
            case CAST->{
                boolean look=walk.face(mc,f.wx(-2,26),69.3,f.wz(-2,26));
                if(photo(mc,put,look&&crouch>=8&&p.isShiftKeyDown()&&SailClient.lakeAction(boat,p)==SailOrder.DRILL)){
                    KeyMapping.click(SailClient.Keys.BOARD.getKey());next();
                }
            }
            case WATCH->{
                if(tick<FORM-24){walk.face(mc,f.wx(-4,27),70,f.wz(-4,27));break;}
                var body=enemy(mc,1);
                boolean view=body!=null&&walk.face(mc,body.getX(),body.getY()+1.18,body.getZ());
                if(photo(mc,put,view&&tick>=FORM+36&&body.activity()==Wayfarer.Activity.WINDUP&&enemy(mc,2)!=null))next();
                check(tick<580,"missed first windup");
            }
            case WEST,EAST->engage(mc,put,step==Step.WEST?1:2);
            case TURNING->{
                boolean look=walk.face(mc,f.wx(5,26),70,f.wz(5,26));
                if(photo(mc,put,look&&tick>=TURN+70&&tick<TURN+170))next();
            }
            case CLAIM,BACK->{
                if(!moored){walk.face(mc,f.wx(2,26),70,f.wz(2,26));break;}
                int prize=-1;for(int i=0;i<9;i++)if(mail(p.getInventory().getItem(i)))prize=i;
                if(prize>=0&&prize!=p.getInventory().selected)KeyMapping.click(mc.options.keyHotbarSlots[prize].getKey());
                boolean look=walk.face(mc,X-6,68,Z+(step==Step.BACK?-5:0));
                if(photo(mc,put,look&&mail(p.getMainHandItem())&&boat.mooring()&&boat.aboard(p)&&p.onGround()&&
                        (step==Step.CLAIM?stable>=35:checks>=60))){
                    if(step==Step.BACK)return true;
                    next();
                }
            }
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();paid(p,LakeLaunch.savedSouth(l));
        check(step==Step.BACK&&reload.done()&&checks>=60&&frame==frames.size()&&mask==3&&withdrawn==3&&
                shots.size()==spent&&rounds==spent&&clicks==spent&&spent>=2&&hits.size()==2&&
                damage>0&&damage==wounds.size()&&moored&&mail(p.getMainHandItem())&&
                l.getEntity(actors[1])==null&&l.getEntity(actors[2])==null,"incomplete raid or stale crew");
        active.clear();
        log("REGIONAL_CAPE_BOLTS_OK ship="+hull+" shots="+spent+" arrows="+(stock-spent)+" hurt="+damage+
                " hits=2 mask=3 mail=1 silver="+silver+" checks="+checks+" reload=true fixture="+!river);
    }
}
