package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.UseAnim;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;

/** A server-only adapter. Native input, weapon cooldowns, damage reduction,
 * knockback, arrows and movement remain under vanilla/Forge control. */
public final class RoadVigor {
    private RoadVigor(){}
    private static final String SHOT="crownatlas:road_shot";
    // One server-side body, never the player's bare UUID across saves.
    // Values cannot retain an entity, server or world.
    private static final Map<ServerPlayer,Session> active=new WeakHashMap<>();
    private static final class Session {
        final RoadEffort effort;
        final int skill;
        long draw=-1,synced;
        int sent=-1;
        double x,z;
        Session(ServerPlayer p,UUID run,CompoundTag tag,long now){
            effort=new RoadEffort(p.getUUID(),run,tag,now);
            skill=RoadEffort.rank(tag);x=p.getX();z=p.getZ();
        }
    }
    static void register(){
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST,RoadVigor::strike);
        bus.addListener(EventPriority.LOWEST,RoadVigor::guard);
        bus.addListener(EventPriority.LOWEST,RoadVigor::loose);
        bus.addListener(EventPriority.LOWEST,RoadVigor::arrow);
        bus.addListener(EventPriority.LOWEST,RoadVigor::damage);
        bus.addListener(RoadVigor::logout);
        bus.addListener(RoadVigor::changedWorld);
    }
    private static CompoundTag profile(ServerPlayer p,boolean start){
        return RoadEffort.profile(p.getPersistentData(),p.getUUID(),start);
    }
    public static int rank(ServerPlayer p){return RoadEffort.rank(profile(p,false));}
    static void delivered(ServerPlayer p,UUID run,boolean woods){
        // Called only after GIVE committed. Its original run and route were
        // captured before Company.end cleared them.
        int next=RoadEffort.award(profile(p,false),run,woods);
        if(next>0)RoadPulse.gain(p,next);
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent e){
        if(e.getEntity() instanceof ServerPlayer p)active.remove(p);
    }
    private static void changedWorld(PlayerEvent.PlayerChangedDimensionEvent e){
        if(e.getEntity() instanceof ServerPlayer p)hide(p);
    }
    private static void hide(ServerPlayer p){
        var s=active.remove(p);
        if(s!=null&&s.sent>=0&&!p.hasDisconnected())RoadPulse.send(p,-1,s.skill,false);
    }
    private static Session fight(ServerPlayer p,VoyageBook book){
        var c=book.escorts.live(p.getUUID());
        if(c==null||c.run==null||c.stage!=EscortLedger.Stage.FIGHT||c.woods||book.locked()||
                p.isCreative()||p.isSpectator()||!p.isAlive()||p.isRemoved()||p.hasDisconnected())return null;
        var s=active.get(p);
        long now=p.serverLevel().getGameTime();
        if(s==null||!c.run.equals(s.effort.run)){
            var data=profile(p,true);
            if(data==null)return null;
            s=new Session(p,c.run,data,now);active.put(p,s);
        }
        var anim=p.isUsingItem()?p.getUseItem().getUseAnimation():UseAnim.NONE;
        s.effort.advance(now,p.swinging||p.isSprinting()||anim==UseAnim.BLOCK||anim==UseAnim.BOW);
        return s;
    }
    static void tick(ServerPlayer p,VoyageBook book){
        var s=fight(p,book);
        if(s==null){hide(p);return;}
        var bar=s.effort;
        double dx=p.getX()-s.x,dz=p.getZ()-s.z,d=dx*dx+dz*dz;
        s.x=p.getX();s.z=p.getZ();
        if(p.isSprinting()&&!p.isPassenger()&&d>.0025&&d<2.25)bar.sprint();
        // A sword that really swung into empty space still spent the effort.
        // Ignore a matching animate packet immediately after attackEntity.
        if(p.swinging&&p.swingTime<=0&&p.swingingArm==InteractionHand.MAIN_HAND&&
                p.getMainHandItem().getItem() instanceof SwordItem)bar.miss();
        int points=bar.points();
        if(s.sent!=points&&(s.sent<0||points<s.sent||points==100||bar.tick()-s.synced>=4||
                bar.tired()!=(s.sent<RoadEffort.RULES.swing()))){
            RoadPulse.send(p,points,s.skill,bar.tired());
            s.sent=points;s.synced=bar.tick();
        }
    }
    private static Session enemy(ServerPlayer p,RoadFighter f){
        if(!f.raider()||!RoadCompany.hostile(f,p)||!(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator))
            return null;
        var s=fight(p,VoyageBook.get(p.serverLevel()));
        return s!=null&&s.effort.run.equals(f.run())?s:null;
    }
    private static void strike(AttackEntityEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!(e.getTarget() instanceof RoadFighter f))return;
        var s=enemy(p,f);
        if(s!=null)s.effort.swing();
    }
    private static void guard(ShieldBlockEvent e){
        // Forge posts this only after vanilla's directional shield test.
        if(!(e.getEntity() instanceof ServerPlayer p)||!(e.getBlockedDamage()>0)||
                !(e.getDamageSource().getEntity() instanceof RoadFighter f))return;
        var s=enemy(p,f);
        var body=e.getDamageSource().getDirectEntity();
        if(s!=null&&body!=null)e.setBlockedDamage(s.effort.shield(body.getUUID(),e.getBlockedDamage()));
    }
    private static void loose(ArrowLooseEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!e.hasAmmo()||e.getCharge()<0||
                BowItem.getPowerForTime(e.getCharge())<.1f||
                !(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator))return;
        var s=fight(p,VoyageBook.get(p.serverLevel()));
        if(s!=null)s.draw=s.effort.tick();
    }
    private static void arrow(EntityJoinLevelEvent e){
        if(e.loadedFromDisk()||e.getLevel().isClientSide()||!(e.getEntity() instanceof AbstractArrow a)||
                !(a.getOwner() instanceof ServerPlayer p))return;
        var s=active.get(p);
        if(s==null||s.draw!=e.getLevel().getGameTime()||p.level()!=e.getLevel())return;
        // Charge only a real release. A saved arrow carries its original
        // decision even if the player has rested or changed equipment.
        s.draw=-1;
        var mark=new CompoundTag();
        mark.putUUID("run",s.effort.run);mark.putBoolean("full",s.effort.release());
        a.getPersistentData().put(SHOT,mark);
    }
    private static void damage(LivingDamageEvent e){
        // Last damage stage, after armor, shields and absorption.
        if(!(e.getEntity() instanceof RoadFighter f)||!(e.getAmount()>0)||!Float.isFinite(e.getAmount())||
                !(e.getSource().getEntity() instanceof ServerPlayer p))return;
        var s=enemy(p,f);
        if(s==null)return;
        var body=e.getSource().getDirectEntity();
        boolean full;
        if(body==p&&e.getSource().is(DamageTypes.PLAYER_ATTACK))full=s.effort.swing();
        else if(body instanceof AbstractArrow arrow){
            var mark=arrow.getPersistentData().getCompound(SHOT);
            if(!mark.hasUUID("run")||!s.effort.run.equals(mark.getUUID("run")))return;
            full=mark.getBoolean("full");
        }else return;
        e.setAmount(s.effort.hit(e.getAmount(),full,s.skill));
    }
}
