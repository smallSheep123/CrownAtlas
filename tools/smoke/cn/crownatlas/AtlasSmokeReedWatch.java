package cn.crownatlas;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import cn.crownatlas.combat.Duelist.Pose;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** The eastbound route must see and bypass the west guard unhurt. Only the
 * extra survival route turns back with the actual reward and clicks attack. */
final class AtlasSmokeReedWatch {
    static final String SEEN="regional_vault_sentry", DUEL="regional_vault_duel", BACK="regional_vault_sentry_back";
    private static final AABB ROOM=new AABB(736,59,115,751,66,131);
    private static final Vec3 POST=new Vec3(737.5,60,126.5);
    private final Consumer<AttackEntityEvent> before=this::beforeSwing;
    private final Consumer<AttackEntityEvent> attack=this::swing;
    private final Consumer<LivingDamageEvent> damage=this::hurt;
    private final Consumer<TickEvent.LevelTickEvent> timing=this::afterOrder;
    private final UUID owner,id;
    final boolean duel;
    AtlasSmokeReedReply response;
    private volatile int body=-1,steady,inputs,swings;
    private volatile boolean ready,entered,fallen;
    private volatile String failure;
    private long lastSwing=-1,lastHit=-1;
    private long raised=-1;
    private int span;
    private volatile int answers;
    private int hits,wear,received,dead;
    private float harm;
    private int previousKey=-100,focus;
    private boolean engaged,back,finished;
    private int reserve=-1,billed;
    private boolean meter,debit,saved;
    boolean seen;

    AtlasSmokeReedWatch(ServerPlayer p,boolean duel){
        this.duel=duel;owner=p.getUUID();id=ReedWatch.id(p.serverLevel());
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGHEST,false,AttackEntityEvent.class,before);
        bus.addListener(EventPriority.LOWEST,true,AttackEntityEvent.class,attack);
        bus.addListener(EventPriority.LOWEST,false,LivingDamageEvent.class,damage);
        bus.addListener(EventPriority.LOWEST,false,TickEvent.LevelTickEvent.class,timing);
    }

    // Observe the actual stance on the same server tick as the sentry order.
    // A player END sample alone would see the previous tick's stance.
    private void afterOrder(TickEvent.LevelTickEvent e){
        if(!duel||!entered||fallen||e.phase!=TickEvent.Phase.END||
                !(e.level instanceof net.minecraft.server.level.ServerLevel l)||
                !(l.getEntity(id) instanceof RoadFighter f)||!f.isAlive())return;
        long now=l.getGameTime();
        if(f.pose()==Pose.WINDUP){
            if(raised<0){
                raised=now;span=f.windupTicks();
                log("VAULT_WATCH_RAISE t="+now+" span="+span+" lastHit="+lastHit+" guard="+f.position());
            }
            if(span!=f.windupTicks()||now-raised>=span)failure="invalid west preparation at "+now;
        }else if(raised>=0){
            if(f.pose()==Pose.RECOVERY){
                if(now-raised!=span||!f.swinging)failure="wrong west swing tick "+now+" from "+raised;
                if(span==10)answers++;
                log("VAULT_WATCH_RELEASE t="+now+" raised="+raised+" elapsed="+(now-raised)+
                        " span="+span+" answers="+answers+" received="+received);
            }
            raised=-1;
        }
    }

    private static boolean armed(Player p){
        return p.getMainHandItem()==p.getInventory().getItem(0)&&AtlasSmokeReedVault.hasSword(p)&&
                p.getAttributeValue(Attributes.ATTACK_DAMAGE)==5&&p.getAttributeValue(Attributes.ATTACK_SPEED)==2;
    }
    private static double angle(Player p,RoadFighter f){
        var dir=f.getEyePosition().add(0,-.35,0).subtract(p.getEyePosition()).normalize();
        return toDegrees(acos(max(-1,min(1,dir.dot(p.getLookAngle())))));
    }
    private int stamina(CompoundTag root,int count){
        var profile=RoadEffort.profile(root,owner,false);
        if(profile==null&&count==0)return 100;
        check(profile!=null&&!profile.contains("fight")&&RoadEffort.rank(profile)==0,"escort effort or unearned rank");
        var field=profile.getCompound("field");
        check(field.hasUUID("run")&&owner.equals(field.getUUID("run"))&&field.getLong("seq")==count,
                "missing or duplicate personal debit "+field+" expected "+count);
        return field.getInt("points");
    }
    private void beforeSwing(AttackEntityEvent e){
        if(duel&&e.getEntity() instanceof ServerPlayer p&&owner.equals(p.getUUID()))
            reserve=stamina(p.getPersistentData(),billed);
    }
    private void swing(AttackEntityEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!owner.equals(p.getUUID()))return;
        long now=p.level().getGameTime(),gap=lastSwing<0?0:now-lastSwing;
        float charge=p.getAttackStrengthScale(0);
        if(!duel||!entered||e.isCanceled()||!(e.getTarget() instanceof RoadFighter f)||
                !id.equals(f.getUUID())||!f.isAlive()||!armed(p)||!p.hasLineOfSight(f)||
                swings>=inputs||charge<.99f||lastSwing>=0&&gap<10){
            failure="unexpected vault attack at "+now+" gap="+gap+" charge="+charge+" target="+e.getTarget();return;
        }
        // Registered after the production LOWEST handler. No other action
        // spends points on this sword-only walk. An intervening recovery
        // tick can credit at most two points before this exact debit.
        int after=stamina(p.getPersistentData(),++billed);
        check(reserve>=20&&after>=reserve-20&&after<=Math.min(100,reserve+2)-20&&
                (billed>1||reserve==100&&after==80),"unexpected cut cost "+reserve+" -> "+after);
        log("SENTRY_BLADE n="+billed+" before="+reserve+" after="+after+" id="+id+" t="+now);
        reserve=-1;
        lastSwing=now;
        log("VAULT_WATCH_SWING index="+(++swings)+" t="+now+" gap="+gap+" charge="+charge+
                " damage="+p.getAttributeValue(Attributes.ATTACK_DAMAGE)+" speed="+p.getAttributeValue(Attributes.ATTACK_SPEED)+
                " angle="+angle(p,f)+" range="+p.distanceTo(f)+" pose="+f.pose()+" feet="+p.position());
    }
    private void hurt(LivingDamageEvent e){
        if(e.getEntity().level().isClientSide||e.getAmount()<=0)return;
        var who=e.getSource().getDirectEntity();
        if(e.getEntity() instanceof ServerPlayer p&&owner.equals(p.getUUID())&&who instanceof RoadFighter f&&id.equals(f.getUUID())){
            received++;
            if(response!=null)response.hit(p,f);
            long now=p.level().getGameTime();
            log("VAULT_WATCH_COUNTER amount="+e.getAmount()+" hpBefore="+p.getHealth()+" pose="+f.pose()+
                    " t="+now+" raised="+raised+" elapsed="+(now-raised)+" span="+span);
            if(raised<0||now-raised!=span||f.pose()!=Pose.RECOVERY)failure="unannounced blow at "+now;
            if(!duel||!entered)failure="attacked on bypass";
        }else if(e.getEntity() instanceof RoadFighter f&&id.equals(f.getUUID())){
            long now=f.level().getGameTime();
            if(!(who instanceof ServerPlayer p)||!owner.equals(p.getUUID())||!armed(p)||now!=lastSwing||now==lastHit){
                failure="unaccounted guard wound at "+now;return;
            }
            lastHit=now;harm+=e.getAmount();
            log("VAULT_WATCH_HIT index="+(++hits)+" t="+now+" amount="+e.getAmount()+" hpBefore="+f.getHealth());
        }
    }

    // Server player END ticks. Count the whole room too, so a second UUID
    // cannot hide behind a successful lookup of the original body.
    ListTag sample(ServerPlayer p,ListTag paid,boolean returning){
        var l=p.serverLevel();
        check(failure==null&&id.equals(ReedWatch.id(l)),"changed west watch: "+failure);
        var bodies=l.getEntitiesOfClass(RoadFighter.class,ROOM);
        var f=l.getEntity(id);
        check(bodies.size()<2&&(bodies.isEmpty()||bodies.get(0)==f),"extra west watch "+bodies);
        float hp=ReedWatch.health(l);
        boolean west=p.getX()<740&&p.getZ()>=125&&p.getZ()<128&&p.getY()>=60&&p.getY()<62;
        if(west&&!entered){
            check(duel&&paid!=null&&armed(p)&&!returning,"entered west aisle on bypass");
            log("VAULT_WATCH_ENTER t="+l.getGameTime()+" feet="+p.position());
            entered=true;
        }
        if(!entered)check(hp==20,"unexpected injury before challenge "+hp);
        boolean atPost=p.onGround()&&abs(p.getX()-741.5)<.5&&abs(p.getZ()-126.5)<.5&&abs(p.getY()-60)<.1;
        boolean clear=false;
        if(hp>0){
            check(!fallen&&f instanceof RoadFighter&&bodies.size()==1,"missing west watch at "+p.position());
            var guard=(RoadFighter)f;
            check(guard.hasCustomName()&&guard.getCustomName().getContents() instanceof TranslatableContents title
                    &&title.getKey().equals("journey.crownatlas.reed.sentry"), "wrong sentry name");
            check(guard.slot()==3&&owner.equals(guard.owner())&&guard.isAlive()&&guard.getHealth()==hp&&
                    guard.getMainHandItem().is(Items.STONE_SWORD),"wrong west watch "+guard);
            body=guard.getId();
            if(response!=null)response.sample(p,guard,hits,POST);
            clear=p.hasLineOfSight(guard)&&guard.distanceToSqr(POST)<.25;
        }else{
            check(hp==0&&entered&&hits>0&&lastHit>=0&&harm>=19.99f,"unverified west watch death "+hp);
            if(f!=null)check(!f.isAlive()&&!fallen&&++dead<45,"west watch returned or persisted");
            else if(!fallen){
                check(paid!=null&&inputs==swings&&armed(p),"wrong hand or unprocessed strike");
                var actual=p.getInventory().save(new ListTag());
                var expected=paid.copy();
                var tag=expected.getCompound(0).getCompound("tag");
                int damage=p.getInventory().getItem(0).getDamageValue();
                wear=damage-tag.getInt("Damage");tag.putInt("Damage",damage);
                check(wear>0&&wear<=swings&&expected.equals(actual),"changed loot beyond sword wear");
                log("VAULT_WATCH_FALL id="+id+" hp=0 hits="+hits+" wear="+wear+" received="+received+
                        " health="+p.getHealth()+" feet="+p.position());
                paid=actual;fallen=true;
            }
            clear=fallen&&f==null&&bodies.isEmpty();
        }
        steady=atPost&&clear?steady+1:0;
        ready=duel&&armed(p)&&p.getAttackStrengthScale(0)>=.99f&&(lastSwing<0||l.getGameTime()-lastSwing>=10);
        return paid;
    }

    private RoadFighter local(Minecraft mc){
        return mc.level.getEntity(body) instanceof RoadFighter f&&id.equals(f.getUUID())&&f.isAlive()?f:null;
    }
    private boolean view(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> shot,boolean returning){
        var p=mc.player;var f=local(mc);
        boolean empty=returning&&duel;
        boolean visible=empty?mc.level.getEntitiesOfClass(RoadFighter.class,ROOM).isEmpty():
                f!=null&&f.getHealth()==20&&p.hasLineOfSight(f);
        boolean aligned=walk.face(mc,POST.x,POST.y+1.25,POST.z);
        focus=aligned&&visible&&p.onGround()&&steady>=(returning?41:3)?focus+1:0;
        if(focus<3||!shot.test(mc,returning?BACK:SEEN))return false;
        if(duel)check(RoadPulse.meter()<0,"combat meter on quiet bypass or after rejoin");
        log("VAULT_WATCH_"+(returning?"BACK":"SEEN")+" id="+id+" count="+(empty?0:1)+
                " hp="+(empty?0:20)+" ticks="+steady+" feet="+p.position());
        focus=0;return true;
    }
    void look(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> shot){
        seen=view(mc,walk,shot,false);
    }
    boolean revisit(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> shot){
        if(!back){
            if(walk.go(mc,741.5,126.5,.27))back=view(mc,walk,shot,true);
            return false;
        }
        return walk.go(mc,746.5,126.5,.27)&&mc.player.onGround();
    }
    boolean depart(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> shot){
        if(!duel||finished)return true;
        var p=mc.player;
        int points=RoadPulse.meter();
        if(entered&&points>=0){
            meter|=points==100;
            debit|=swings>0&&points<=80;
        }
        if(fallen){
            finished=walk.go(mc,741.5,126.5,.27)&&p.onGround();
            return false;
        }
        // Only attack speed is synchronized. The server tests both attributes
        // before enabling a click and again on the real AttackEntityEvent.
        if(!AtlasSmokeReedVault.hasSword(p)||p.getInventory().selected!=0||p.getAttributeValue(Attributes.ATTACK_SPEED)!=2){
            if(p.getInventory().selected!=0&&p.tickCount%10==0)KeyMapping.click(mc.options.keyHotbarSlots[0].getKey());
            return false;
        }
        var f=local(mc);
        if(f==null)return false;
        if(response!=null&&response.drive(mc,f,walk,shot))return false;
        if(!entered||p.getX()>=741){
            if(ready)walk.go(mc,739.60,126.5,.20);
            return false;
        }
        double range=p.distanceTo(f);
        // A fourth full-strength hit can kill the guard during the short
        // counter. Stay in reach and watch him finish before the final click.
        // Keep the normal click cadence for the first three blows. The
        // separate cross-aisle route already waits for real damage and
        // a return to post, and must keep its own retreat timing.
        if(response==null&&swings>=3&&answers==0){
            check(p.tickCount-previousKey<100,"west guard never answered before finishing hit");
            if(range>2.10)walk.go(mc,f.getX(),f.getZ(),1.85);
            else walk.face(mc,f.getX(),f.getEyeY()-.35,f.getZ());
            return false;
        }
        if(range>2.85){walk.go(mc,f.getX(),f.getZ(),2.25);return false;}
        if(!walk.face(mc,f.getX(),f.getEyeY()-.35,f.getZ())||!p.hasLineOfSight(f))return false;
        if(!engaged){
            if(!meter)return false; // include the real HUD in the opening shot
            engaged=shot.test(mc,DUEL);
            if(!engaged)return false;
        }
        float charge=p.getAttackStrengthScale(0);
        if(ready&&inputs==swings&&p.tickCount-previousKey>=10&&charge>=.99f&&!p.isUsingItem()&&
                mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==f){
            previousKey=p.tickCount;
            log("VAULT_WATCH_CLICK index="+(++inputs)+" tick="+previousKey+" charge="+charge+
                    " yaw="+p.getYRot()+" pitch="+p.getXRot()+" angle="+angle(p,f)+" range="+range+
                    " hit="+hit.getLocation()+" pose="+f.pose());
            KeyMapping.click(mc.options.keyAttack.getKey());
        }
        return false;
    }

    void disk(Path save,CompoundTag player)throws IOException{
        if(duel){
            int points=stamina(player.getCompound("ForgeData"),billed);
            check(billed==swings&&billed>=4&&points>=0&&points<=100&&meter&&debit,"lost duel meter or receipts");
            log("SENTRY_DISK id="+id+" seq="+billed+" points="+points+" shown=true spent=true");
            saved=true;
        }
        var data=save.resolve("data");
        var watch=NbtIo.readCompressed(data.resolve(ReedWatch.KEY+".dat").toFile()).getCompound("data");
        var room=NbtIo.readCompressed(data.resolve(ReedChamberData.KEY+".dat").toFile()).getCompound("data");
        check(watch.contains("version",Tag.TAG_INT)&&watch.getInt("version")==1&&owner.equals(watch.getUUID("owner"))&&
                watch.contains("hp",Tag.TAG_FLOAT)&&watch.getFloat("hp")== (duel?0:20)&&
                watch.getLongArray("effort").length==7,"wrong west watch disk state");
        check(owner.equals(room.getUUID("claimant"))&&room.getBoolean("doorOpen")&&
                room.getLong("revision")==room.getLong("receipt")+1,"wrong disk chamber receipt");
        log("VAULT_WATCH_DISK id="+id+" hp="+watch.getFloat("hp")+" receipt="+room.getLong("receipt")+
                " revision="+room.getLong("revision")+" owner="+owner);
    }
    void verify(ServerPlayer p,int receipt){
        var bus=MinecraftForge.EVENT_BUS;
        bus.unregister(before);bus.unregister(attack);bus.unregister(damage);bus.unregister(timing);
        var room=ReedChamberData.get(p.serverLevel()).snapshot();
        if(response!=null)response.verify();
        if(duel){
            check(saved&&stamina(p.getPersistentData(),billed)==100,"missing genuine rest after duel and walk");
            log("SENTRY_BACK id="+id+" seq="+billed+" points=100 hidden=true rank=0");
        }
        check(failure==null&&seen&&back&&duel==fallen&&duel==entered&&duel==engaged&&duel==finished&&
                inputs==swings&&(duel?hits>0&&wear>0&&(response!=null||answers>0):swings==0&&hits==0&&received==0&&wear==0)&&
                room!=null&&room.receipt()==receipt&&room.revision()==receipt+1&&owner.equals(room.claimant())&&
                room.lowWater()&&room.doorOpen(),"incomplete west watch "+failure);
        log("VAULT_WATCH_OK id="+id+" duel="+duel+" swords=1 receipt="+receipt+" swings="+swings+
                " hits="+hits+" wear="+wear+" received="+received+" answers="+answers);
    }
}
