package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.combat.Duelist.Pose.WINDUP;

/** Buy a sword and a shield, not an escort. Compare front cuts from the
 * original stone swords while braced and open. Counter with one full swing. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeBrace implements AtlasSmokeRegional {
    private static final List<String> FRAMES=List.of("regional_picket_armed","regional_picket_watch",
            "regional_brace_shield","regional_brace_counter");
    private static volatile AtlasSmokeBrace active;
    private final UUID who;
    private final AtlasSmokePicket approach;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile boolean start,blocked,open,landed;
    private int blocks,attacks,expected=-1,cost,prior;
    private float unguarded,shielded,hp,enemyHp;
    private RoadFighter opponent;
    private long first=-1,cut=-1;
    private int phases,observations,nextUp=9;
    private boolean sawZero,forward;
    private boolean ready,confirmed;
    private String fault;
    private int age,raised,photo,reaction;
    private boolean guarding,sent;

    AtlasSmokeBrace(ServerPlayer p){
        who=p.getUUID();approach=new AtlasSmokePicket(p);
        active=this;
    }
    @Override public List<String> frames(){return FRAMES;}
    private CompoundTag bar(ServerPlayer p){
        var data=RoadEffort.profile(p.getPersistentData(),who,false);
        return data==null?new CompoundTag():data.getCompound("field");
    }
    private boolean matches(ServerPlayer p,RoadFighter f){
        return start&&p.getUUID().equals(who)&&p.level()==f.level()&&approach.seen(f)&&
                p.getMainHandItem().is(Items.IRON_SWORD)&&p.getOffhandItem().is(Items.SHIELD);
    }
    private static boolean front(ServerPlayer p,RoadFighter f){
        var to=f.position().subtract(p.position()).multiply(1,0,1).normalize();
        return p.getViewVector(1).dot(to)>.6&&p.distanceToSqr(f)<9&&p.hasLineOfSight(f);
    }
    // Read each pre-debit balance at HIGHEST. Never cancel or modify an
    // event. If two attackers connect in one tick, compare the first debit
    // before recording the second. Report faults from sample, not Forge.
    private void afterDebit(CompoundTag data){
        if(expected<0)return;
        int points=data.getInt("points");
        // An attack can be processed just before the next server tick.
        if(points!=expected&&!(cost==20&&points==expected+2))fault="debit "+prior+" -> "+points;
        log("BRACE_DEBIT cost="+cost+" prior="+prior+" points="+points+" seq="+data.getLong("seq"));
        expected=-1;
    }
    private void debit(ServerPlayer p,int payment){
        var data=bar(p);
        if(data.getLong("seq")!=blocks+attacks)fault="unobserved or missing contact";
        afterDebit(data);
        prior=data.getInt("points");cost=payment;expected=prior-cost;
        if(expected<0)fault="exhausted before comparison";
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void shield(ShieldBlockEvent e){
        var test=active;
        if(test==null||!(e.getBlockedDamage()>0)||!(e.getEntity() instanceof ServerPlayer p)||
                !(e.getDamageSource().getEntity() instanceof RoadFighter f)||!test.matches(p,f))return;
        test.debit(p,8);test.blocks++;
        if(test.shielded==0&&e.getDamageSource().getDirectEntity()==f&&f.getMainHandItem().is(Items.STONE_SWORD)&&
                p.isBlocking()&&front(p,f)){
            test.shielded=e.getBlockedDamage();
            test.first=p.serverLevel().getGameTime();
            log("BRACE_GUARD slot="+f.slot()+" weapon=stone front=true raw="+test.shielded+" before="+test.prior);
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void attack(AttackEntityEvent e){
        var test=active;
        if(test==null||!(e.getEntity() instanceof ServerPlayer p)||
                !(e.getTarget() instanceof RoadFighter f)||!test.matches(p,f))return;
        test.debit(p,20);test.attacks++;
        test.opponent=f;test.enemyHp=f.getHealth();test.cut=p.serverLevel().getGameTime();
        if(!front(p,f)||!test.open||!test.blocked||p.isUsingItem()||test.cut-test.first<4) test.fault="early counter";
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var test=active;
        if(test==null||e.isCanceled()||!(e.getAmount()>0))return;
        var direct=e.getSource().getDirectEntity();
        if(e.getEntity() instanceof ServerPlayer p&&direct instanceof RoadFighter f&&test.matches(p,f)&&
                test.unguarded==0&&!p.isUsingItem()&&front(p,f)&&f.getMainHandItem().is(Items.STONE_SWORD)){
            test.unguarded=e.getAmount();test.hp=p.getHealth();
            log("BRACE_OPEN slot="+f.slot()+" weapon=stone front=true lost="+test.unguarded+" before="+test.hp);
        }else if(e.getEntity() instanceof RoadFighter f&&direct instanceof ServerPlayer p&&
                f==test.opponent&&test.matches(p,f))test.confirmed=true;
    }
    // Observe at the same phase as the stamina adapter. By ServerTick.END
    // the player has already advanced the animation through another frame.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void edge(TickEvent.LevelTickEvent e){
        var test=active;
        if(test==null||!test.start||e.phase!=TickEvent.Phase.END||!(e.level instanceof ServerLevel level)||
                !(level.getEntity(test.who) instanceof ServerPlayer p)||!p.isAlive())return;
        var data=test.bar(p);
        if(data.isEmpty())return;
        test.observations++;
        if(p.isSprinting()||!data.contains("steps")||data.getInt("steps")!=0)test.fault="unexpected sprint at "+level.getGameTime();
        long dt=level.getGameTime()-test.cut;
        if(test.cut<0||dt<1||dt>3)return;
        boolean main=p.swinging&&p.swingingArm==InteractionHand.MAIN_HAND&&p.getMainHandItem().is(Items.IRON_SWORD);
        if(!main||dt!=++test.phases)test.fault="missing counter animation at "+dt;
        if(main&&p.swingTime==0)test.sawZero=true;
        log("BRACE_ANIMATION dt="+dt+" frame="+p.swingTime+" main="+main+" seq="+data.getLong("seq")+
                " points="+data.getInt("points")+" steps="+data.getInt("steps")+" sprint="+p.isSprinting());
    }
    @Override public void sample(ServerPlayer p){
        approach.sample(p);
        var tag=RoadEffort.profile(p.getPersistentData(),who,false);
        check(fault==null&&p.getArmorValue()==0&&p.serverLevel().getGameTime()==p.serverLevel().getDayTime(),
                "brace "+fault+" feet="+p.position());
        if(!start){check(tag==null,"charged outside combat");return;}
        if(!ready){
            check(tag==null&&VoyageBook.get(p.serverLevel()).coins(who)==0&&p.getX()<72&&
                    p.getMainHandItem().is(Items.IRON_SWORD)&&p.getOffhandItem().is(Items.SHIELD)&&
                    p.getOffhandItem().getDamageValue()==0,"unearned loadout");
            log("BRACE_READY clock=natural silver=6/2/0 sword=1 shield=1 escort=false hidden=true");
            ready=true;
        }
        if(tag==null)return;
        var data=bar(p);
        check(!tag.contains("fight")&&RoadEffort.rank(tag)==0&&data.hasUUID("run")&&who.equals(data.getUUID("run"))&&
                data.getInt("steps")==0&&data.getLong("seq")==blocks+attacks,
                "extra debit or rank seq="+data.getLong("seq")+" points="+data.getInt("points")+" steps="+data.getInt("steps"));
        afterDebit(data);
        check(fault==null,"brace "+fault);
        if(shielded>0&&p.getOffhandItem().getDamageValue()>0)blocked=true;
        if(unguarded>0&&p.getHealth()<hp)open=true;
        if(confirmed&&!landed&&opponent.getHealth()<enemyHp){
            log("BRACE_HIT slot="+opponent.slot()+" damage="+(enemyHp-opponent.getHealth())+
                    " sinceGuard="+(cut-first)+" bladeWear="+p.getMainHandItem().getDamageValue());
            landed=true;
        }
    }
    @Override public void verify(ServerPlayer p){
        active=null;approach.endWatch();
        var data=bar(p);
        check(blocked&&open&&landed&&p.isAlive()&&blocks>0&&attacks==1&&
                phases==3&&sawZero&&observations>=3&&data.getInt("steps")==0&&
                data.getLong("seq")==blocks+1&&p.serverLevel().getGameTime()-cut>=3&&
                p.getMainHandItem().getDamageValue()==1&&p.getOffhandItem().getDamageValue()>0&&
                !VoyageBook.get(p.serverLevel()).escorts.active(who),"no clean shield/cut comparison");
        log("REGIONAL_BRACE_OK blocks="+blocks+" counters=1 seq="+data.getLong("seq")+
                " shieldWear="+p.getOffhandItem().getDamageValue()+" hp="+p.getHealth()+
                " silver=0 rank=0 escort=false");
    }

    private void defend(Minecraft mc,boolean on){
        if(on&&!guarding)KeyMapping.click(mc.options.keyUse.getKey());
        mc.options.keyUse.setDown(on);guarding=on;
    }
    // A human can pause between approaches. Rapidly tapping forward as
    // opponents cross the reticle can instead trigger vanilla double-W.
    private void pace(Minecraft mc,boolean wanted){
        if(forward&&!wanted)nextUp=age+9;
        forward=wanted&&age>=nextUp;
        mc.options.keyUp.setDown(forward);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        if(!start){
            approach.drive(mc,capture);
            if(approach.atLookout()){
                check(RoadPulse.meter()<0,"passive sight produced a meter");start=true;
            }
            return false;
        }
        if(++age>340)throw new IllegalStateException("brace feet="+p.position()+" blocked="+blocked+
                " open="+open+" sent="+sent+" hit="+landed+" meter="+RoadPulse.meter());
        walk.stop(mc);
        if(p.getX()<84.3&&age<100){
            walk.go(mc,85.0,3.2,.25);pace(mc,mc.options.keyUp.isDown());return false;
        }
        RoadFighter foe=null;
        for(var actor:mc.level.entitiesForRendering()){
            if(actor instanceof RoadFighter f&&approach.seen(f)&&f.getMainHandItem().is(Items.STONE_SWORD)&&
                    p.hasLineOfSight(f)&&(foe==null||p.distanceToSqr(f)<p.distanceToSqr(foe)))foe=f;
        }
        if(foe==null){pace(mc,false);return false;}
        double d=p.distanceTo(foe);
        boolean facing=walk.face(mc,foe.getX(),foe.getEyeY()-.35,foe.getZ());
        pace(mc,!sent&&d>1.85&&facing);
        if(!blocked){
            // Bait an actual windup. Raising too early makes the swordsman
            // circle the shield. Put it down again if the blow missed.
            if(!guarding&&d<3.5&&foe.pose()==WINDUP)raised=age;
            defend(mc,raised>0&&age-raised<24);
        }else if(photo==0){
            defend(mc,true);
            if(p.isBlocking()&&RoadPulse.meter()>=0&&RoadPulse.meter()<100&&capture.test(mc,FRAMES.get(2)))photo++;
        }else if(!sent){
            defend(mc,false);
            if(open&&++reaction>=5&&facing&&!p.isUsingItem()&&p.getAttackStrengthScale(.5f)>=.98f&&
                    mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==foe&&d<2.85){
                mc.gameMode.attack(p,foe);p.swing(InteractionHand.MAIN_HAND);sent=true;reaction=0;
            }
        }else if(landed&&++reaction>=5&&RoadPulse.meter()>=0&&RoadPulse.meter()<=80){
            if(capture.test(mc,FRAMES.get(3)))return true;
        }
        return false;
    }
}
