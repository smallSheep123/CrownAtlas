package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** Walk with the real mule, pass the waiting post without provoking it,
 * then make one visible opening cut. Never choose a road or enter FIGHT. */
final class AtlasSmokeForkBlade implements AtlasSmokeRegional {
    private static final String PREFIX="regional_fork_blade_";
    private final UUID owner;
    private final AtlasSmokeRoadGuard start;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Consumer<AttackEntityEvent> strike=this::strike;
    private final Consumer<LivingDamageEvent> wound=this::wound;
    private volatile UUID run,foe;
    private volatile int actor=-1;
    private volatile boolean sent,landed;
    private volatile String fault;
    private long attack=-1;
    private int age,ready;
    private boolean sight,paid;
    private Vec3 last;
    private float damage;

    AtlasSmokeForkBlade(ServerPlayer p){
        owner=p.getUUID();start=new AtlasSmokeRoadGuard(p,null);
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST,true,AttackEntityEvent.class,strike);
        bus.addListener(EventPriority.LOWEST,false,LivingDamageEvent.class,wound);
    }
    @Override public List<String> frames(){
        return List.of(PREFIX+"entry",PREFIX+"armoury",PREFIX+"hired",PREFIX+"quiet",PREFIX+"cut");
    }
    private boolean debit(ServerPlayer p){
        var tag=RoadEffort.profile(p.getPersistentData(),owner,false);
        if(tag==null||tag.contains("fight")||RoadEffort.rank(tag)!=0)return false;
        var field=tag.getCompound("field");
        return field.hasUUID("run")&&owner.equals(field.getUUID("run"))&&field.getLong("seq")==1&&
                field.getInt("points")==80&&field.getInt("steps")==0;
    }
    private void strike(AttackEntityEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!owner.equals(p.getUUID()))return;
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        if(!sent||attack>=0||e.isCanceled()||!(e.getTarget() instanceof RoadFighter f)||f.getId()!=actor||
                !f.getUUID().equals(foe)||!f.onWatch()||f.slot()!=GUARDS||!run.equals(f.run())||
                !RoadEngagement.waiting(b.escorts.live(owner))||!run.equals(b.march.pressure(p,f,false))||
                !RoadCompany.hostile(f,p)||!p.hasLineOfSight(f)||p.distanceTo(f)>3||
                f.getHealth()!=20||!p.getMainHandItem().is(Items.IRON_SWORD)||p.getAttackStrengthScale(0)<.99f||
                !p.onGround()||p.isSprinting()||!debit(p)){
            fault="expected one full visible cut at the fork and a same-tick personal debit";return;
        }
        attack=l.getGameTime();
        log("FORK_BLADE_CUT run="+run+" foe="+foe+" t="+attack+" gap="+p.distanceTo(f)+" before=100 after=80 seq=1");
    }
    private void wound(LivingDamageEvent e){
        if(!(e.getSource().getEntity() instanceof ServerPlayer p)||!owner.equals(p.getUUID()))return;
        if(e.getSource().getDirectEntity()!=p||!e.getEntity().getUUID().equals(foe)||damage!=0||
                p.serverLevel().getGameTime()!=attack||!(e.getAmount()>0)||!debit(p)){
            fault="unexpected damage or duplicate billing";return;
        }
        damage=e.getAmount();
    }
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();
        check(fault==null&&p.getUUID().equals(owner)&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&l.getGameTime()==l.getDayTime()&&
                (last==null||p.position().distanceToSqr(last)<2.5),"fork travel or combat "+fault);
        last=p.position();
        if(attack<0)check(RoadEffort.profile(p.getPersistentData(),owner,false)==null,"billed quiet approach");
        if(run==null){start.sample(p);return;}
        var b=VoyageBook.get(l);var c=b.escorts.live(owner);
        check(!b.locked()&&b.coins(owner)==0&&RoadEngagement.waiting(c)&&run.equals(c.run)&&
                !c.paused&&c.absent==0&&c.count()==0&&c.delivered==0&&c.failed==0&&c.hp[MULE]==20&&
                l.getEntity(RoadMule.id(l,run)) instanceof RoadMule m&&m.isAlive()&&p.distanceTo(m)<42&&
                p.getMainHandItem().is(Items.IRON_SWORD)&&p.getOffhandItem().is(Items.SHIELD),
                "missing live solo delivery or route chosen");
        var id=RoadFighter.id(l,run,GUARDS);
        var f=(RoadFighter)l.getEntity(id);
        check(f!=null&&f.isAlive()&&f.onWatch()&&owner.equals(f.owner())&&f.slot()==GUARDS&&
                f.getMainHandItem().is(Items.STONE_SWORD)&&(actor<0||actor==f.getId()),"wrong east sentry");
        if(actor<0){
            foe=id;actor=f.getId();
            log("FORK_BLADE_WAIT run="+run+" foe="+foe+" stage=FORK silver=0 guards=0 mule=20 feet="+p.position());
        }
        if(attack<0){
            check(f.getHealth()==20&&p.getHealth()==20&&b.march.pressure(p,null,false)==null,
                    "the waiting picket attacked first");
        }else if(!landed&&damage>0){
            check(debit(p)&&f.getHealth()<20&&Math.abs(20-f.getHealth()-damage)<.001&&
                    RoadCamp.get(l).hp(GUARDS)==f.getHealth()&&run.equals(b.march.pressure(p,null,false))&&
                    p.getMainHandItem().getDamageValue()==1,"no matching wound, alarm, wear or reserve");
            log("FORK_BLADE_HIT run="+run+" foe="+id+" t="+attack+" health="+f.getHealth()+" wear=1");
            landed=true;
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(run==null){
            check(RoadPulse.meter()<0,"meter on the walk to the fork");
            start.drive(mc,(game,label)->capture.test(game,label.replace("rye_",PREFIX)));
            run=start.takeUnchosenFork();
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        check(++age<200&&mc.screen==null,"fork timeout "+p.position()+" actor="+actor+" sent="+sent+
                " landed="+landed+" meter="+RoadPulse.meter());
        if(!(mc.level.getEntity(actor) instanceof RoadFighter f)||!f.getUUID().equals(foe))return false;
        if(!sent){
            check(RoadPulse.meter()<0,"mere proximity triggered the meter");
            if(p.distanceTo(f)>2.58){
                walk.go(mc,f.getX(),f.getZ(),2.05);
                if(mc.options.keyUp.isDown()&&p.horizontalCollision&&p.onGround())mc.options.keyJump.setDown(true);
                return false;
            }
            boolean clear=walk.face(mc,f.getX(),f.getEyeY()-.35,f.getZ())&&p.hasLineOfSight(f)&&p.onGround()&&
                    p.getDeltaMovement().horizontalDistance()<.01&&p.getAttackStrengthScale(0)>=.99f&&
                    mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==f;
            ready=clear?ready+1:0;
            if(ready<8)return false;
            if(!sight){
                sight=capture.test(mc,PREFIX+"quiet");
                return false;
            }
            log("FORK_BLADE_INPUT foe="+foe+" quiet="+ready+" meter=off stage=FORK");
            sent=true;KeyMapping.click(mc.options.keyAttack.getKey());
            return false;
        }
        walk.face(mc,f.getX(),f.getEyeY()-.35,f.getZ());
        if(!paid)paid=landed&&RoadPulse.meter()==80&&f.getHealth()<20;
        return paid&&capture.test(mc,PREFIX+"cut");
    }
    @Override public void verify(ServerPlayer p){
        var bus=MinecraftForge.EVENT_BUS;
        bus.unregister(strike);bus.unregister(wound);
        var b=VoyageBook.get(p.serverLevel());
        var profile=RoadEffort.profile(p.getPersistentData(),owner,false);
        check(fault==null&&sight&&sent&&landed&&paid&&attack>0&&RoadEngagement.waiting(b.escorts.live(owner))&&
                profile!=null&&profile.getCompound("field").getLong("seq")==1&&!profile.contains("fight")&&
                RoadEffort.rank(profile)==0&&b.coins(owner)==0,"missing personal cut at the unchosen fork "+fault);
        log("REGIONAL_FORK_BLADE_OK run="+run+" foe="+foe+" stage=FORK meter=80 swings=1 fight=false rank=0 silver=0");
    }
}
