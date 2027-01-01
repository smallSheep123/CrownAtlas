package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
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
import static cn.crownatlas.RiverDuel.*;
import static java.lang.Math.*;

/** Follow a real South Bay departure. Observe the two archers' vanilla arrows
 * without editing their motion, damage or impact. Reopen at the next pier. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRiverDuel implements AtlasSmokeRegional {
    private enum Step { KIT, HANDOFF, CAST, SIGHT, HURT, FIGHT, CLEAR, SPAN, CLAIM, SAVE, BACK }
    private record Aim(Vec3 eye,int tick,int wounds){}
    private static volatile WeakReference<AtlasSmokeRiverDuel> active=new WeakReference<>(null);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final List<String> slides=List.of("cast","rival","hurt","draw","one","stow","arch","prize","back")
            .stream().map(k->"regional_duel_"+k).toList();
    private final List<String> frames;
    private final AtlasSmokeBayBow bow;
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final Set<UUID> incoming=new HashSet<>(),outgoing=new HashSet<>(),struck=new HashSet<>(),injuries=new HashSet<>();
    private volatile Step step=Step.KIT;
    private volatile UUID hull,rival,archer;
    private volatile int tick,wear,damage,rechecked,atRest;
    private CompoundTag moored;
    private volatile boolean started,berthed,retired;
    private volatile Aim sight;
    private volatile AtlasSmokeFreeMarchSave reload;
    private int age,frame,shot,released=-100;
    private boolean writing;
    private Vec3 pos;
    private float hp;
    private volatile RuntimeException fault;
    private UUID impact;
    private long impactTime;
    private int crouch,draw,scored,firstHit,firstWear;
    private double metres;
    private boolean arch;

    AtlasSmokeRiverDuel(ServerPlayer p,Path save,String scratch,long seed){
        this.owner=p.getUUID();this.save=save;this.scratch=scratch;this.seed=seed;
        bow=new AtlasSmokeBayBow(p);
        var all=new ArrayList<>(bow.frames());all.addAll(slides);
        frames=List.copyOf(all);
    }
    @Override public List<String> frames(){return frames;}

    // Passive Forge observations. A hit must trace back to one of this trip's
    // distinct, inventory-paid arrows and an actual entity impact this tick.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void arrow(EntityJoinLevelEvent e){
        var run=active.get();
        if(run==null||e.loadedFromDisk()||!(e.getLevel() instanceof ServerLevel l)||
                !(e.getEntity() instanceof Arrow a)||a.getOwner()==null)return;
        try{run.fired(l,a);}catch(RuntimeException ex){run.fault=ex;}
    }
    private void fired(ServerLevel l,Arrow a){
        var who=a.getOwner().getUUID();
        if(!who.equals(archer)&&!who.equals(owner))return;
        var t=LakeLaunch.savedSouth(l);
        if(t==null||!t.ship().equals(hull))return;
        int n=t.tick();
        check(t.sailing()&&RiverDuel.active(t.duel(),n)&&a.tickCount==0,"invalid river shot at "+n);
        if(who.equals(archer)){
            check(fires(n)&&incoming.add(a.getUUID())&&a.getDeltaMovement().x<0&&
                    a.position().distanceToSqr(a.getOwner().position())<4,"wrong hostile launch");
            log("DUEL_VOLLEY tick="+n+" actor="+who+" id="+a.getUUID()+" origin="+a.position()+" v="+a.getDeltaMovement());
        }else{
            check(damage>0&&draw>=18&&a.getDeltaMovement().length()>2.6&&a.getDeltaMovement().x>0&&
                    outgoing.add(a.getUUID())&&a.position().distanceToSqr(a.getOwner().getEyePosition())<.25,
                    "not a charged return shot "+draw);
            log("DUEL_ARROW tick="+n+" n="+outgoing.size()+" draw="+draw+" id="+a.getUUID()+
                    " origin="+a.position()+" v="+a.getDeltaMovement());
            draw=0;
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void impact(ProjectileImpactEvent e){
        var run=active.get();
        if(run==null||e.getImpactResult()!=ProjectileImpactEvent.ImpactResult.DEFAULT||
                !(e.getProjectile() instanceof Arrow a)||!(a.level() instanceof ServerLevel l)||
                !(e.getRayTraceResult() instanceof EntityHitResult hit)||!run.outgoing.contains(a.getUUID())||
                !hit.getEntity().getUUID().equals(run.archer))return;
        run.impact=a.getUUID();run.impactTime=l.getGameTime();
    }
    private void battle(ServerPlayer p,LakeLaunch t,int n){
        var l=p.serverLevel();
        var lead=(Windship)l.getEntity(hull);
        check(l.getEntity(rival) instanceof Windship s&&s.wingLane()==LANE&&s.lakeUnderWay()&&
                s.getX()>lead.getX()&&l.getEntity(archer) instanceof Wayfarer a&&
                a.isAlive()&&a.identity().equals(RiverDuel.id(rival))&&s.aboard(a),
                "missing east archer or escort at "+n);
        var wing=(Windship)l.getEntity(rival);var foe=(Wayfarer)l.getEntity(archer);
        var pose=SouthConvoy.wing(n,LANE);
        check(wing.position().distanceToSqr(pose.x(),LakeCourse.DECK_Y,pose.z())<1e-6&&
                pose.speed()>.35&&t.pose().speed()>.35&&lead.lakeUnderWay(),"stationary target at "+n);
        if(n==OPEN){
            check(foe.getMainHandItem().is(Items.BOW)&&foe.isPickable()&&!foe.isInvulnerable()&&
                    t.duel()==0&&t.save(new CompoundTag()).getInt("v")==9,"missing real opponent");
            log("DUEL_SIGHT tick="+n+" ship="+hull+" rival="+rival+" actor="+archer+" at="+foe.position());
        }
        float health=p.getHealth();
        if(health<hp){
            var src=p.getLastDamageSource();
            check(src!=null&&src.getEntity()==foe&&src.getDirectEntity() instanceof Arrow a&&
                    incoming.contains(a.getUUID())&&injuries.add(a.getUUID()),"damage from another source");
            if(damage==0)check(n>OPEN+58&&n<=OPEN+72&&wear==0&&hp==p.getMaxHealth(),"missed first volley");
            log("DUEL_INJURY tick="+n+" actor="+archer+" id="+src.getDirectEntity().getUUID()+
                    " before="+hp+" after="+health+" feet="+p.position());
            damage++;
        }
        hp=health;
        if(t.duel()!=scored){
            check(t.duel()==scored+1&&damage>0&&n<=CLOSE&&impact!=null&&impactTime==l.getGameTime()&&
                    outgoing.contains(impact)&&struck.add(impact)&&outgoing.size()==wear&&
                    (scored==0||n>firstHit&&wear>firstWear),"unverified arrow impact at "+n);
            scored=t.duel();
            if(scored==1){firstHit=n;firstWear=wear;}
            log("DUEL_HIT tick="+n+" wounds="+scored+" wear="+wear+" id="+impact+
                    " rival="+rival+" moving=true at="+foe.position()+" feet="+p.position());
            impact=null;
        }
        if(!retired&&scored==2&&foe.getMainHandItem().isEmpty()&&foe.activity()==Wayfarer.Activity.REST){
            check(abs(wing.frame().u(foe.getX(),foe.getZ()))<WingBowman.U-.5,"foe did not withdraw");
            log("DUEL_STOW tick="+n+" actor="+archer+" at="+foe.position());
            retired=true;
        }
        sight=new Aim(p.getEyePosition(),n,scored);
    }
    private static boolean prize(ItemStack item){
        return item.is(Items.CROSSBOW)&&item.getCount()==1&&!item.isDamaged()&&!item.isEnchanted()&&
                item.hasCustomHoverName()&&item.getHoverName().equals(RiverDuel.msg("bolt"));
    }
    private int rewardSlot(){return wear==12?1:2;}
    private void awarded(ServerPlayer p,LakeLaunch t,VoyageBook book){
        var bag=p.getInventory();
        check(t!=null&&!t.locked()&&t.ship().equals(hull)&&t.atVineyard()&&!t.convoy()&&!t.upstream()&&
                t.tick()==SouthCourse.last(false)&&t.duel()==-1&&t.visitor()==null&&
                t.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null&&p.serverLevel().getEntity(hull) instanceof Windship s&&
                s.mooring()&&s.aboard(p)&&SouthLanding.ready(p.serverLevel())&&
                owner.equals(p.getUUID())&&p.isAlive()&&!book.locked()&&book.coins(owner)==2&&book.elapsed==0&&
                RiverDuel.status(CapeRange.record(p),owner)==2&&bag.countItem(Items.CROSSBOW)==1&&prize(bag.getItem(rewardSlot()))&&
                bag.countItem(Items.BOW)==1&&bag.getItem(0).is(Items.BOW)&&bag.getItem(0).getDamageValue()==wear&&
                bag.countItem(Items.ARROW)==12-wear,"landing receipt changed");
    }
    CompoundTag receipt(ServerPlayer p,Vec3 feet){
        var l=p.serverLevel();var t=LakeLaunch.savedSouth(l);
        awarded(p,t,VoyageBook.get(l));
        check(p.position().distanceToSqr(feet)<.04&&prize(p.getMainHandItem()),"unsteady passenger or missing reward");
        log("DUEL_SNAPSHOT "+t.save(new CompoundTag()));
        return t.save(new CompoundTag());
    }
    void disk(CompoundTag player,CompoundTag data,CompoundTag raw,Vec3 feet,long time,long day){
        var book=VoyageBook.read(raw);var trip=LakeLaunch.readSouth(data);
        var bag=player.getList("Inventory",Tag.TAG_COMPOUND);
        var root=player.getCompound("ForgeData").getCompound(Player.PERSISTED_NBT_TAG);
        check(!trip.locked()&&trip.ship().equals(hull)&&trip.atVineyard()&&trip.duel()==-1&&!trip.convoy()&&
                data.getInt("v")==3&&trip.tick()==SouthCourse.last(false)&&
                trip.rejoin(owner,feet.x,feet.y,feet.z)!=null&&time==day&&!book.locked()&&book.coins(owner)==2&&
                book.elapsed==0&&RiverDuel.status(root,owner)==2&&player.getInt("SelectedItemSlot")==rewardSlot()&&
                bag.size()==rewardSlot()+1,"bad berth, inventory or reward on disk");
        var slots=new HashSet<Integer>();
        for(int i=0;i<bag.size();i++){
            var row=bag.getCompound(i);var item=ItemStack.of(row);int slot=row.getByte("Slot");
            check(slots.add(slot)&&(slot==0?item.is(Items.BOW)&&item.getCount()==1&&item.getDamageValue()==wear:
                    slot==rewardSlot()?prize(item):slot==1&&item.is(Items.ARROW)&&item.getCount()==12-wear),
                    "unexpected item on disk");
        }
        log("DUEL_FILE ship="+hull+" tick="+trip.tick()+" wear="+wear+" arrows="+(12-wear)+
                " silver=2 crossbow=1 claim=2 v=3");
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(fault!=null)throw fault;
        if(phase==Step.KIT){bow.sample(p);return;}
        if(phase==Step.SAVE||p.isRemoved())return;
        if(hull==null){
            check(phase==Step.HANDOFF,"session not started");
            bow.verify(p);pos=p.position();hp=p.getHealth();hull=bow.hull();
            rival=LakeWings.identity(hull,LANE);
            archer=Wayfarer.stableId(p.serverLevel(),RiverDuel.id(rival));
            active=new WeakReference<>(this);
        }
        var l=p.serverLevel();var book=VoyageBook.get(l);var t=LakeLaunch.savedSouth(l);
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().flying&&!p.getAbilities().mayfly&&
                !p.isInWaterOrBubble()&&!p.isInWall()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()&&
                !book.locked()&&book.coins(owner)==2&&book.contract(owner)==null&&book.elapsed==0&&
                pos.distanceToSqr(p.position())<6.25,"lost passenger, silver or daylight "+pos+" -> "+p.position());
        pos=p.position();
        check(t!=null&&!t.locked()&&t.river()&&!t.upstream()&&hull.equals(t.ship())&&
                l.getEntity(hull) instanceof Windship s&&s.lake()&&!s.wing()&&s.aboard(p)&&
                s.lakeUnderWay()==t.sailing()&&s.mooring()==t.docked(),"lost berth or skipper");
        var bag=p.getInventory();var tool=bag.getItem(0);
        int used=tool.getDamageValue();
        check(tool.is(Items.BOW)&&!tool.isEnchanted()&&used>=wear&&used<=wear+1&&used<=12&&
                bag.countItem(Items.BOW)==1&&bag.countItem(Items.ARROW)==12-used,"arrow debit "+used);
        wear=used;
        int n=t.tick();
        check(n>=tick&&n<=tick+1,"skipped passage "+tick+" -> "+n);
        if(n>tick){
            var now=t.pose();var prev=SouthCourse.at(false,tick);
            double d=hypot(now.x()-prev.x(),now.z()-prev.z());
            check(d<=LakeCourse.CRUISE_SPEED+.003&&l.getEntity(hull).position().distanceToSqr(now.x(),LakeCourse.DECK_Y,now.z())<1e-6,
                    "hull left course at "+n);
            metres+=d;
        }
        if(!started&&t.docked()){
            check(t.atBay()&&n==0&&!t.convoy()&&t.duel()==-1,"unrequested patrol");
            crouch=p.isShiftKeyDown()?crouch+1:0;
            return;
        }
        if(!started){
            check(phase==Step.SIGHT&&crouch>=5&&p.isShiftKeyDown()&&n<=1&&t.duel()==0&&
                    CapeGuard.requested(p,(Windship)l.getEntity(hull)),"no Shift+B at bow");
            log("DUEL_CAST ship="+hull+" crouch="+crouch+" silver=2");
            started=true;
        }
        if(!t.docked()){
            check(t.sailing()&&t.owns(owner)&&t.convoy()&&t.duel()>=0&&t.guard()==-1&&
                    bag.selected==0&&bag.countItem(Items.CROSSBOW)==0&&RiverDuel.status(CapeRange.record(p),owner)==0,
                    "stopped patrol or premature reward at "+n);
            if(p.isUsingItem()&&p.getUseItem().is(Items.BOW))draw++;
            if(n>=OPEN&&n<=SouthConvoy.BREAK)battle(p,t,n);
            else check(n<OPEN?wear==0&&t.duel()==0&&p.getHealth()==hp:t.duel()==2&&retired,"duel out of bounds");
            if(n==CLOSE&&!arch){
                check(scored==2&&damage>=1&&outgoing.size()==wear,"failed to reach cover");
                arch=true;
                log("DUEL_ARCH tick="+n+" wounds=2 arrows="+wear+" volleys="+incoming.size());
            }
        }else{
            awarded(p,t,book);
            if(!berthed){
                check(arch&&retired&&metres>1650&&scored==2,"short crossing "+metres);
                log("DUEL_BERTH ship="+hull+" tick="+n+" metres="+metres+" silver=2 crossbow=1");
                berthed=true;
            }
            if(phase==Step.CLAIM){
                // Coast to rest on the fully moored deck before taking the
                // exact save snapshot. A late motion packet is not a new berth.
                var deck=t.save(new CompoundTag());
                atRest=deck.equals(moored)?atRest+1:0;
                moored=deck;
            }
            if(phase==Step.BACK){
                check(reload!=null&&reload.done()&&prize(p.getMainHandItem()),"missing prize on login");rechecked++;
            }
        }
        tick=n;
    }
    private void next(){step=Step.values()[step.ordinal()+1];age=0;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> put,boolean ready){
        if(!ready&&!writing)return false;
        writing=!put.test(mc,slides.get(frame));
        if(!writing)frame++;
        return !writing;
    }
    private Windship lead(Minecraft mc){
        for(var s:mc.level.getEntitiesOfClass(Windship.class,mc.player.getBoundingBox().inflate(22)))
            if(hull.equals(s.getUUID()))return s;
        return null;
    }
    private Wayfarer rival(Minecraft mc){
        for(var a:mc.level.getEntitiesOfClass(Wayfarer.class,mc.player.getBoundingBox().inflate(38)))
            if(a.getUUID().equals(archer)&&RiverDuel.foe(a.identity()))return a;
        return null;
    }
    private boolean track(Minecraft mc,Aim a){
        var p=mc.player;
        var offset=AtlasSmokeRiverAim.lead(a.tick,a.eye);
        return walk.face(mc,p.getX()+offset.x,p.getEyeY()+offset.y,p.getZ()+offset.z);
    }
    private void fight(Minecraft mc,BiPredicate<Minecraft,String> put){
        var p=mc.player;var a=sight;
        check(a!=null&&(a.wounds==2||a.tick<CLOSE),"return fire expired at "+tick);
        var body=rival(mc);
        if(a.wounds==2){mc.options.keyUse.setDown(false);next();return;}
        boolean aimed=body!=null&&track(mc,a);
        if(frame==4&&a.wounds==1){
            mc.options.keyUse.setDown(false);
            if(!photo(mc,put,aimed&&age-released>=6))return;
        }
        if(!aimed||age-released<10)return;
        check(shot<12,"out of arrows");
        mc.options.keyUse.setDown(true);
        if(!p.isUsingItem()||p.getTicksUsingItem()<22)return;
        if(frame==3&&!photo(mc,put,true))return;
        log("DUEL_DRAW tick="+tick+" n="+(shot+1)+" target="+body.position()+" shooter="+p.position()+
                " yaw="+p.getYRot()+" pitch="+p.getXRot());
        shot++;released=age;mc.options.keyUse.setDown(false);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> put){
        if(step==Step.KIT){if(bow.drive(mc,put))next();return false;}
        if(step==Step.SAVE){
            if(reload==null)reload=AtlasSmokeFreeMarchSave.atRiverPrize(mc,save,scratch,seed,this);
            if(reload.rejoin(mc))next();
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(step==Step.CAST||step==Step.SIGHT&&!started);
        if(step!=Step.FIGHT)mc.options.keyUse.setDown(false);
        if(++age%240==0)log("DUEL_WAIT step="+step+" tick="+tick+" shots="+shot+" feet="+p.position());
        check(age<(step==Step.SIGHT?5800:1200),"duel timeout "+step+" at "+tick);
        if(hull==null)return false;
        var boat=lead(mc);
        if(boat==null||boat.lakeToken()<=0)return false;
        var f=boat.frame();
        switch(step){
            case HANDOFF->{if(p.onGround()&&age>9&&SailClient.lakeAction(boat,p)==SailOrder.CAST)next();}
            case CAST->{
                boolean view=walk.face(mc,f.wx(1.9,32),69.6,f.wz(1.9,32));
                if(photo(mc,put,view&&age>16&&p.isShiftKeyDown()&&CapeGuard.requested(p,boat)&&
                        SailClient.lakeAction(boat,p)==SailOrder.DRILL)){
                    KeyMapping.click(SailClient.Keys.BOARD.getKey());next();
                }
            }
            case SIGHT->{
                if(tick<OPEN-30){walk.face(mc,f.wx(2,24),70,f.wz(2,24));break;}
                var body=rival(mc);
                boolean view=body!=null&&walk.face(mc,body.getX(),body.getY()+1.2,body.getZ());
                if(photo(mc,put,view&&tick>=OPEN+36&&body.getMainHandItem().is(Items.BOW)&&
                        body.activity()==Wayfarer.Activity.WINDUP))next();
                check(tick<OPEN+58,"missed the first draw");
            }
            case HURT->{
                var body=rival(mc);
                boolean view=body!=null&&walk.face(mc,body.getX(),body.getY()+1.2,body.getZ());
                if(photo(mc,put,view&&damage>0&&p.getHealth()<p.getMaxHealth()))next();
                check(tick<OPEN+100,"first arrow missed");
            }
            case FIGHT->fight(mc,put);
            case CLEAR->{
                var body=rival(mc);
                boolean view=body!=null&&walk.face(mc,body.getX(),body.getY()+1,body.getZ());
                if(photo(mc,put,view&&retired&&body.getMainHandItem().isEmpty()&&body.activity()==Wayfarer.Activity.REST))next();
            }
            case SPAN->{
                boolean view=walk.face(mc,f.wx(6,26),77,f.wz(6,26));
                if(photo(mc,put,view&&tick>=CLOSE-56&&tick<CLOSE+40))next();
            }
            case CLAIM->{
                if(!berthed){walk.face(mc,f.wx(1.8,29),70,f.wz(1.8,29));break;}
                boolean view=walk.face(mc,SouthLanding.X-3,68,SouthLanding.Z+.5);
                int slot=rewardSlot();
                if(prize(p.getInventory().getItem(slot))&&p.getInventory().selected!=slot)
                    KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
                if(photo(mc,put,view&&atRest>=32&&prize(p.getMainHandItem())&&boat.mooring()&&boat.aboard(p)&&p.onGround()))next();
            }
            case BACK->{
                boolean view=walk.face(mc,SouthLanding.X-4,68,SouthLanding.Z-4);
                if(photo(mc,put,view&&rechecked>=40&&prize(p.getMainHandItem())&&boat.mooring()&&boat.aboard(p)&&p.onGround()))return true;
            }
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();awarded(p,LakeLaunch.savedSouth(l),VoyageBook.get(l));
        check(step==Step.BACK&&reload!=null&&reload.done()&&rechecked>=40&&frame==slides.size()&&
                shot==outgoing.size()&&wear==shot&&shot>=2&&shot<=12&&damage>0&&injuries.size()==damage&&
                incoming.size()>=damage&&scored==2&&struck.size()==2&&arch&&retired&&berthed&&prize(p.getMainHandItem()),
                "incomplete battle or return");
        active.clear();
        log("REGIONAL_RIVER_DUEL_OK ship="+hull+" shots="+shot+" left="+(12-shot)+" wounds=2 taken="+damage+
                " silver=2 crossbow=1 rechecked="+rechecked+" reload=true");
    }
}
