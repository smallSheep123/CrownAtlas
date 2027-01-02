package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.level.Level;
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
    // Weak keys bind one body to its server save. Values retain no entity.
    private static final Map<ServerPlayer,Session> active=new WeakHashMap<>();
    private static final Map<ServerPlayer,Draw> draws=new WeakHashMap<>();
    private record Draw(RoadEngagement battle,long tick,boolean opening){}
    private static final class Session {
        RoadEngagement battle;
        final RoadEffort effort;
        final BladeAnimation blade=new BladeAnimation();
        final int skill;
        long synced,ignore=-2;
        int sent=-1;
        double x,z;
        Session(ServerPlayer p,RoadEngagement battle,RoadEffort effort,int skill){
            this.effort=effort;this.battle=battle;this.skill=skill;x=p.getX();z=p.getZ();
        }
    }
    // Level END precedes ServerPlayer.doTick. One native swing can therefore
    // appear as -1 now and 0 next tick, or first appear at 0. Observe even an
    // exempt click so its continuation cannot be billed as a new air cut.
    static final class BladeAnimation {
        private long observed=-2;
        private int previous;
        void observe(RoadEffort bar,int frame,boolean exempt){
            if(frame!=0&&frame!=-1){observed=-2;return;}
            boolean same=bar.tick()-observed<=1&&frame>=previous;
            observed=bar.tick();previous=frame;
            if(!same&&!exempt)bar.miss();
        }
    }
    static void register(){
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST,RoadVigor::strike);
        bus.addListener(EventPriority.LOWEST,RoadVigor::guard);
        bus.addListener(EventPriority.LOWEST,RoadVigor::loose);
        bus.addListener(EventPriority.LOWEST,RoadVigor::arrow);
        bus.addListener(EventPriority.LOWEST,RoadVigor::damage);
        bus.addListener(RoadVigor::login);
        bus.addListener(RoadVigor::respawn);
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
    private static boolean eligible(ServerPlayer p){
        return !p.isSpectator()&&!p.isCreative()&&p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&
                p.serverLevel().dimension()==Level.OVERWORLD&&
                p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator;
    }
    private static void login(PlayerEvent.PlayerLoggedInEvent e){
        if(e.getEntity() instanceof ServerPlayer p)recover(p);
    }
    private static void respawn(PlayerEvent.PlayerRespawnEvent e){
        if(e.isEndConquered()||!(e.getEntity() instanceof ServerPlayer p))return;
        // The replacement can reuse the dead body's entity ID. Remove the
        // old weak key first. Only the copied personal reserve survives.
        detach(p);
        recover(p);
    }
    private static void recover(ServerPlayer p){
        if(!eligible(p))return;
        var bar=recover(p.getPersistentData(),p.getUUID(),p.serverLevel().getGameTime());
        if(bar!=null)active.put(p,new Session(p,null,bar,0));
    }
    // Recovery alone must never start a battle, repair a malformed record
    // or credit time spent offline or on the death screen.
    static RoadEffort recover(CompoundTag root,UUID owner,long now){
        var tag=RoadEffort.profile(root,owner,false);
        if(tag==null||!tag.contains("v",Tag.TAG_INT))return null;
        var field=tag.getCompound("field");
        if(!field.contains("points",Tag.TAG_INT)||!field.contains("delay",Tag.TAG_INT)||
                !field.contains("steps",Tag.TAG_INT)||!field.contains("seq",Tag.TAG_LONG))return null;
        if(field.contains("hit")&&(!field.contains("hit",Tag.TAG_BYTE)||
                field.getByte("hit")<0||field.getByte("hit")>1))return null;
        int points=field.getInt("points"),delay=field.getInt("delay"),steps=field.getInt("steps");
        long seq=field.getLong("seq");
        if(points<0||points>=RoadEffort.RULES.capacity()||delay<0||delay>RoadEffort.RULES.delay()||
                steps<0||steps>=RoadEffort.RULES.swing()||seq<0||seq==Long.MAX_VALUE)return null;
        return RoadEffort.field(owner,tag,now);
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent e){
        if(e.getEntity() instanceof ServerPlayer p){active.remove(p);draws.remove(p);RoadSentry.forget(p);}
    }
    private static void changedWorld(PlayerEvent.PlayerChangedDimensionEvent e){
        if(e.getEntity() instanceof ServerPlayer p)detach(p);
    }
    private static void detach(ServerPlayer p){
        draws.remove(p);RoadSentry.forget(p);hide(p,active.remove(p));
    }
    private static void hide(ServerPlayer p,Session s){
        if(s!=null&&s.sent>=0&&!p.hasDisconnected()){
            RoadPulse.send(p,-1,s.skill,false);
            s.sent=-1;
        }
    }
    private static boolean busy(ServerPlayer p){
        var anim=p.isUsingItem()?p.getUseItem().getUseAnimation():UseAnim.NONE;
        return p.swinging||p.isSprinting()||anim==UseAnim.BLOCK||anim==UseAnim.BOW||anim==UseAnim.CROSSBOW;
    }
    private static Session attach(ServerPlayer p,RoadEngagement battle){
        var s=active.get(p);
        long now=p.serverLevel().getGameTime();
        // All companies within a field share a personal reserve. Transferring
        // between duties changes attribution once, without a second HUD.
        if(s==null||battle.escort()&&!battle.equals(s.battle)||!battle.escort()&&s.battle!=null&&s.battle.escort()){
            var tag=profile(p,true);
            if(tag==null)return null;
            var bar=battle.escort()?new RoadEffort(p.getUUID(),battle.batch(),tag,now):
                    RoadEffort.field(p.getUUID(),tag,now);
            if(bar==null)return null;
            var previous=s;
            s=new Session(p,battle,bar,battle.escort()?RoadEffort.rank(tag):0);
            if(previous!=null){
                s.sent=previous.sent;
                s.ignore=now;
            }
            active.put(p,s);
        }
        s.battle=battle;
        s.effort.advance(now,busy(p));
        return s;
    }
    private static RoadEngagement current(ServerPlayer p,VoyageBook book){
        var session=active.get(p);
        return RoadEngagement.current(p,book,null,session==null?null:session.battle);
    }
    static void tick(ServerPlayer p,VoyageBook book){
        if(book.locked()||!eligible(p)){hide(p,active.remove(p));return;}
        var battle=current(p,book);
        if(battle==null){
            var s=active.get(p);
            if(s==null)return;
            hide(p,s);
            if(s.battle!=null&&s.battle.escort()){active.remove(p);return;}
            s.battle=null;
            s.x=p.getX();s.z=p.getZ();
            s.effort.advance(p.serverLevel().getGameTime(),busy(p));
            if(s.effort.points()==RoadEffort.RULES.capacity())active.remove(p);
            return;
        }
        var s=attach(p,battle);
        if(s==null){hide(p,active.remove(p));return;}
        var bar=s.effort;
        double dx=p.getX()-s.x,dz=p.getZ()-s.z,d=dx*dx+dz*dz;
        s.x=p.getX();s.z=p.getZ();
        if(p.isSprinting()&&!p.isPassenger()&&d>.0025&&d<2.25)bar.sprint();
        int frame=p.swinging&&p.swingingArm==InteractionHand.MAIN_HAND?p.swingTime:1;
        s.blade.observe(bar,frame,bar.tick()-s.ignore<=1||!(p.getMainHandItem().getItem() instanceof SwordItem));
        int points=bar.points();
        if(s.sent!=points&&(s.sent<0||points<s.sent||points==100||bar.tick()-s.synced>=4||
                bar.tired()!=(s.sent<RoadEffort.RULES.swing()))){
            RoadPulse.send(p,points,s.skill,bar.tired());
            s.sent=points;s.synced=bar.tick();
        }
    }
    private static Session enemy(ServerPlayer p,RoadFighter f){
        if(!eligible(p)||!RoadCompany.hostile(f,p))return null;
        var book=VoyageBook.get(p.serverLevel());
        if(book.locked())return null;
        var battle=RoadEngagement.current(p,book,f);
        return battle!=null&&battle.member(f.gateSide(),f.sandIndex(),f.run())?attach(p,battle):null;
    }
    private static void strike(AttackEntityEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p))return;
        var s=e.getTarget() instanceof RoadFighter f?enemy(p,f):null;
        if(s!=null)s.effort.swing();
        else{
            // A click on an ally is not a sword miss.
            var other=active.get(p);
            if(other!=null)other.ignore=p.serverLevel().getGameTime();
        }
    }
    private static void guard(ShieldBlockEvent e){
        // Forge posts this only after vanilla's directional shield test.
        if(!(e.getEntity() instanceof ServerPlayer p)||!(e.getBlockedDamage()>0)||
                !(e.getDamageSource().getEntity() instanceof RoadFighter f))return;
        var s=enemy(p,f);
        var body=e.getDamageSource().getDirectEntity();
        if(s!=null&&body!=null)e.setBlockedDamage(s.effort.shield(body.getUUID(),e.getBlockedDamage()));
    }
    private static Draw draw(ServerPlayer p){
        var l=p.serverLevel();var book=VoyageBook.get(l);
        if(book.locked())return null;
        var battle=current(p,book);
        if(battle!=null)return new Draw(battle,l.getGameTime(),false);
        var c=book.escorts.live(p.getUUID());
        if(c!=null&&c.active()){
            if(!RoadEngagement.waiting(c))return null;
            // Identity only. A miss or an arrow released at another target
            // never attaches a session, raises the alarm or charges a shot.
            var watch=RoadEngagement.fork(c,book.march.pressure(p,null,true),true,null);
            return watch==null?null:new Draw(watch,l.getGameTime(),true);
        }
        var opening=RoadEngagement.picket(book.march.pressure(p,null,true));
        if(opening==null)opening=RoadSentry.current(p,null,true);
        return opening==null?null:new Draw(opening,l.getGameTime(),true);
    }
    private static void loose(ArrowLooseEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!eligible(p))return;
        draws.remove(p);
        if(!e.hasAmmo()||e.getCharge()<0||BowItem.getPowerForTime(e.getCharge())<.1f)return;
        var shot=draw(p);
        if(shot!=null)draws.put(p,shot);
    }
    private static void arrow(EntityJoinLevelEvent e){
        if(e.loadedFromDisk()||e.getLevel().isClientSide()||!(e.getEntity() instanceof AbstractArrow a)||
                !(a.getOwner() instanceof ServerPlayer p)||p.level()!=e.getLevel()||a.tickCount!=0||!eligible(p))return;
        var cast=draws.remove(p);
        if(a.shotFromCrossbow()){
            boolean charged=false;
            for(var held:p.getHandSlots())if(held.getItem() instanceof CrossbowItem&&CrossbowItem.isCharged(held))charged=true;
            if(!charged)return;
            cast=draw(p);
        }
        if(cast==null||cast.tick!=e.getLevel().getGameTime())return;
        if(cast.opening){
            // No alarm yet. Do not charge a hunter or a target shooter just
            // because the distant camp happens to be loaded in this world.
            var mark=cast.battle.shot(false);mark.putBoolean("opening",true);
            a.getPersistentData().put(SHOT,mark);
        }else{
            var book=VoyageBook.get(p.serverLevel());
            if(book.locked()||!cast.battle.equals(current(p,book)))return;
            var s=attach(p,cast.battle);
            if(s!=null)a.getPersistentData().put(SHOT,cast.battle.shot(s.effort.volley()));
        }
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
            if(!s.battle.matches(mark))return;
            if(mark.getBoolean("opening")){
                mark.putBoolean("full",s.effort.volley());mark.remove("opening");
            }
            full=mark.getBoolean("full");
        }else return;
        e.setAmount(s.effort.hit(e.getAmount(),full,s.skill));
    }
}
