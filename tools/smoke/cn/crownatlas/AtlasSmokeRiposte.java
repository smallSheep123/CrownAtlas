package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.log;
import static java.lang.Math.*;

/** Read-only. Both the player and an accompanying guard can be the outlaw's
 * quarry. Observe the actual commitment, never infer the target by proximity. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRiposte {
    private static volatile AtlasSmokeRiposte active;
    private final String route;
    private final UUID owner;
    private final HashMap<UUID,Foe> roster=new HashMap<>();
    private UUID aimed,last;
    private long aimedAt=-1,lastAt=-1;
    private int hits,front,chain,longest,winds,cuts,landed,blocks,misses,immune,cancel,ready;
    private double push;
    AtlasSmokeRiposte(ServerPlayer p,String route){owner=p.getUUID();this.route=route;}
    void watch(RoadFighter f){
        roster.computeIfAbsent(f.getUUID(),id->new Foe(f.slot()));
        active=this;
    }
    private static Foe find(RoadFighter f){
        var run=active;
        return run!=null&&f.level() instanceof ServerLevel&&run.owner.equals(f.owner())?run.roster.get(f.getUUID()):null;
    }
    private static double fmt(double d){return round(d*1000)/1000.;}
    private static String gap(RoadFighter f,Entity target){
        if(target==null)return " target=lost";
        var d=target.position().subtract(f.position());
        return " target="+(target instanceof ServerPlayer?"player":"guard")+" gap="+fmt(d.length())+
                " dy="+fmt(d.y)+" yaw="+fmt(f.getYRot())+" front="+RoadMelee.inArc(d.x,d.z,f.getYRot(),.64)+
                " sight="+f.hasLineOfSight(target);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void aim(AttackEntityEvent e){
        var run=active;
        if(run!=null&&e.getEntity() instanceof ServerPlayer p&&p.getUUID().equals(run.owner)){
            run.aimed=e.getTarget().getUUID();run.aimedAt=p.level().getGameTime();
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void contact(LivingAttackEvent e){
        if(e.getSource().getDirectEntity() instanceof RoadFighter f){
            var a=find(f);
            if(a!=null)a.touch=f.level().getGameTime();
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void push(LivingKnockBackEvent e){
        // Keep each impulse, including a second push in the same tick.
        if(e.getEntity() instanceof RoadFighter f&&find(f)!=null)
            log("RIPOSTE_PUSH t="+f.level().getGameTime()+" slot="+f.slot()+" strength="+e.getStrength());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void block(ShieldBlockEvent e){
        if(e.getDamageSource().getDirectEntity() instanceof RoadFighter f){
            var a=find(f);
            if(a!=null)a.block=e.getBlockedDamage();
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        if(active==null||e.getAmount()<=0)return;
        var from=e.getSource().getDirectEntity();
        if(from instanceof RoadFighter f){
            var a=find(f);
            if(a!=null)a.dealt=min(e.getEntity().getHealth(),e.getAmount());
        }else if(from instanceof ServerPlayer p&&active.owner.equals(p.getUUID())&&e.getEntity() instanceof RoadFighter f){
            var a=find(f);
            if(a!=null)a.hit(p,f,e.getAmount());
        }
    }
    // Travellers orders the actors at the normal priority of LevelTick.END.
    // PlayerTick.END would move all measurements to the wrong side of the cut.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void end(TickEvent.LevelTickEvent e){
        var run=active;
        if(run==null||e.phase!=TickEvent.Phase.END||!(e.level instanceof ServerLevel l))return;
        var p=l.getPlayerByUUID(run.owner);
        if(p==null)return;
        run.roster.forEach((id,a)->{
            if(l.getEntity(id) instanceof RoadFighter f)a.step(l,f,l.getGameTime());
        });
        if(!p.isAlive())run.finish();
    }
    void finish(){
        if(active!=this)return;
        active=null;
        for(var a:roster.values())a.down();
        log("RIPOSTE_SUMMARY route="+route+" realHits="+hits+" frontMain="+front+" maxChain20="+longest+
                " peakAway="+fmt(push)+" windups="+winds+" cuts="+cuts+" landed="+landed+" blocked="+blocks+
                " missed="+misses+" noDamage="+immune+" cancelled="+cancel+" recovered="+ready);
    }
    private final class Foe {
        final int slot;
        Foe(int slot){this.slot=slot;}
        private long touch=-1,wind=-1,hitAt=-1;
        private UUID target;
        private Vec3 start,away;
        private double peak,net;
        private int elapsed;
        private boolean recovering;
        private float block,dealt;
        private String tag(String event,long tick){return "RIPOSTE_"+event+" t="+tick+" slot="+slot;}
        private void hit(ServerPlayer p,RoadFighter f,float damage){
            long now=f.level().getGameTime();
            move("next");
            start=f.position();away=start.subtract(p.position()).multiply(1,0,1).normalize();
            boolean primary=aimedAt==now&&f.getUUID().equals(aimed);
            boolean face=primary&&RoadMelee.inArc(-away.x,-away.z,f.getYRot(),.64);
            hits++;
            if(primary){
                chain=face?(f.getUUID().equals(last)&&now-lastAt<=20?chain+1:1):0;
                if(face)front++;
                longest=max(longest,chain);last=f.getUUID();lastAt=now;
            }
            log(tag("HIT",now)+gap(f,p)+" primary="+primary+" chain20="+(primary?chain:0)+
                    " since="+(hitAt<0?-1:now-hitAt)+" hp="+f.getHealth()+" damage="+min(f.getHealth(),damage)+
                    " pose="+f.pose()+" ground="+f.onGround());
            hitAt=now;peak=net=elapsed=0;
        }
        // Position samples include terrain and voluntary motion. They are
        // displacement along the original impact line, not requested impulse.
        private void move(String why){
            if(start==null)return;
            log(tag("MOVE",hitAt)+" ticks="+elapsed+" peakAway="+fmt(peak)+" net="+fmt(net)+" end="+why);
            start=null;push=max(push,peak);
        }
        private void down(){
            move("down");
            if(wind>=0){cancel++;log(tag("CANCEL",wind)+" reason=down");wind=-1;}
        }
        private void step(ServerLevel l,RoadFighter f,long now){
            if(!f.isAlive()){down();return;}
            if(start!=null){
                net=f.position().subtract(start).dot(away);peak=max(peak,net);
                elapsed=(int)(now-hitAt);
                if(elapsed>=10)move("10t");
            }
            if(wind<0&&f.pose()==Pose.WINDUP){
                wind=now;winds++;
                try{
                    var engine=RoadFighter.class.getDeclaredField("melee");engine.setAccessible(true);
                    var quarry=RoadMelee.class.getDeclaredField("quarry");quarry.setAccessible(true);
                    var m=(RoadMelee)engine.get(f);
                    target=(UUID)quarry.get(m);
                    log(tag("WIND",now)+gap(f,l.getEntity(target))+" eta="+m.untilHit(now));
                }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
            }else if(wind>=0&&f.pose()!=Pose.WINDUP){
                String result;
                if(f.pose()!=Pose.RECOVERY||!f.effort().recovering()){cancel++;result="cancel";}
                else{
                    cuts++;
                    if(dealt>0){landed++;result="hit";}
                    else if(block>0){blocks++;result="block";}
                    else if(touch==now){immune++;result="noDamage";}
                    else{misses++;result="miss";}
                }
                log(tag("CUT",now)+gap(f,l.getEntity(target))+" after="+(now-wind)+" hurt="+f.hurtTime+
                        " result="+result+" damage="+dealt+" blocked="+block);
                wind=-1;
            }
            if(recovering&&!f.effort().recovering()){ready++;log(tag("READY",now)+" pose="+f.pose());}
            recovering=f.effort().recovering();
            block=dealt=0;
        }
    }
}
