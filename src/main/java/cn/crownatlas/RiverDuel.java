package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.eventbus.api.EventPriority;

/** A voluntary encounter on the east hull of the four-ship passage.
 * A shot already in the air uses vanilla collision, gravity, damage and
 * shield rules, even if the skipper subsequently stops the packet. */
final class RiverDuel {
    private RiverDuel(){}
    static final int LANE=2, OPEN=SouthConvoy.FORM, CLOSE=SouthCourse.bridge(false);
    static final int DRAW=36, FLIGHT=8;
    private static final int[] VOLLEY={OPEN+58,OPEN+136,OPEN+214};
    private static final String PREFIX="deck/river-bow/", KEY="crownatlas:river_guard";
    private static final ConvoyPrize PRIZE=new ConvoyPrize(KEY,"bow");
    static boolean foe(String id){return id.startsWith(PREFIX)||CapeRaid.foe(id);}
    static String id(UUID wing){return PREFIX+wing;}
    static Component msg(String key,Object...args){
        return Component.translatable("journey.crownatlas.river_guard."+key,args);
    }
    static boolean valid(int wounds,int tick){
        return tick>=0&&tick<SouthCourse.last(false)&&wounds>=0&&wounds<=2&&(wounds==0||tick>=OPEN);
    }
    static boolean active(int wounds,int tick){return wounds>=0&&wounds<2&&tick>=OPEN&&tick<CLOSE;}
    static boolean fires(int tick){
        for(int n:VOLLEY)if(tick==n)return true;
        return false;
    }
    static int phase(int wounds,int tick){
        if(wounds==2||tick>=CLOSE)return 3;
        for(int n:VOLLEY){
            if(tick<n-DRAW)return 0;
            if(tick<n)return 1;
            if(tick<n+10)return 2;
        }
        return 0;
    }

    // Matching loose and spawn on the same server tick keeps old arrows,
    // the hostile volley and weapons fired from the riverbank out of a duel.
    private record Shot(LakeLaunch trip,UUID sailor,long time,int tick){}
    private static final Map<ServerPlayer,Shot> casts=new WeakHashMap<>();
    private static final Map<AbstractArrow,Shot> arrows=new WeakHashMap<>();
    static void register(){
        CapeRaid.register();
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST,RiverDuel::loose);
        bus.addListener(EventPriority.LOWEST,RiverDuel::spawn);
    }
    private static boolean onWatch(ServerPlayer p,LakeLaunch trip){
        return trip!=null&&trip.sailing()&&active(trip.duel(),trip.tick())&&trip.owns(p.getUUID())&&
                p.isAlive()&&!p.hasDisconnected()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.serverLevel().getEntity(trip.ship()) instanceof Windship s&&!s.isRemoved()&&s.lake()&&!s.wing()&&s.aboard(p);
    }
    private static void loose(ArrowLooseEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p))return;
        casts.remove(p);
        if(!e.hasAmmo()||!e.getBow().is(Items.BOW)||e.getCharge()<0||BowItem.getPowerForTime(e.getCharge())<.2f)return;
        var l=p.serverLevel();
        if(l.dimension()!=Level.OVERWORLD||!(l.getChunkSource().getGenerator() instanceof MapGenerator)||
                !RoadCamp.single(l)||p.getX()<5500||p.getX()>6000||p.getZ()<2400||p.getZ()>2850)return;
        var trip=LakeLaunch.savedSouth(l);
        if(onWatch(p,trip))casts.put(p,new Shot(trip,p.getUUID(),l.getGameTime(),trip.tick()));
    }
    private static void spawn(EntityJoinLevelEvent e){
        if(e.loadedFromDisk()||!(e.getLevel() instanceof ServerLevel l)||
                !(e.getEntity() instanceof AbstractArrow a)||!(a.getOwner() instanceof ServerPlayer p))return;
        var shot=casts.remove(p);
        if(shot!=null&&l==p.level()&&l.getGameTime()==shot.time&&a.tickCount==0&&
                a.position().distanceToSqr(p.getEyePosition())<=.25)arrows.put(a,shot);
    }
    static boolean hit(Wayfarer body,DamageSource source,float amount){
        if(!(body.level() instanceof ServerLevel l)||!(source.getDirectEntity() instanceof AbstractArrow a)||
                !(a.getOwner() instanceof ServerPlayer p)||!Float.isFinite(amount)||amount<=0)return false;
        var shot=arrows.remove(a);
        if(shot==null||!p.getUUID().equals(shot.sailor)||l!=p.level())return false;
        var trip=LakeLaunch.savedSouth(l);
        long age=l.getGameTime()-shot.time;
        if(shot.trip!=trip||!onWatch(p,trip)||age<1||age>24||trip.tick()<shot.tick||
                trip.tick()-shot.tick>age+1||!body.identity().equals(id(LakeWings.identity(trip.ship(),LANE)))||
                !trip.wound(shot.sailor))return false;
        feedback(l,body);
        p.sendSystemMessage(msg(trip.duel()==1?"first":"won"));
        return true;
    }
    static void feedback(ServerLevel l,Wayfarer body){
        body.hurtTime=7;
        l.broadcastEntityEvent(body,(byte)2);
        l.playSound(null,body.blockPosition(),SoundEvents.ARROW_HIT_PLAYER,SoundSource.HOSTILE,.85f,1f);
        l.sendParticles(ParticleTypes.CRIT,body.getX(),body.getEyeY()-.25,body.getZ(),10,.2,.2,.2,.1);
    }
    // Compute where a stationary sailor will be after the hull has moved
    // and turned. The arrow is not steered after release.
    static Vec3 velocity(Vec3 from,Vec3 to,int ticks){
        double sum=0,drop=0,fall=0,k=1;
        for(int i=0;i<ticks;i++){
            sum+=k;k*=.99;
            drop+=fall;fall=fall*.99+.05;
        }
        return to.subtract(from).add(0,drop,0).scale(1/sum);
    }
    static void advance(ServerLevel l,LakeLaunch trip,ServerPlayer p,WingBowman bow){
        int tick=trip.tick();
        if(tick==OPEN-80)p.sendSystemMessage(msg("near"));
        if(tick==CLOSE&&trip.duel()<2)p.sendSystemMessage(msg("lost"));
        if(!active(trip.duel(),tick))return;
        if(fires(tick+DRAW))p.sendSystemMessage(msg("fire"));
        if(!fires(tick))return;
        fire(l,trip,p,bow);
    }
    static void fire(ServerLevel l,LakeLaunch trip,ServerPlayer p,WingBowman bow){
        int tick=trip.tick();
        var start=bow.muzzle();
        var actor=bow.actor();
        if(start==null||actor==null||!foe(actor.identity()))return;
        var frame=trip.at(tick-1).frame();
        double u=frame.u(p.getX(),p.getZ()),v=frame.v(p.getX(),p.getZ());
        var next=trip.at(tick-1+FLIGHT).frame();
        var aim=new Vec3(next.wx(u,v),p.getY()+p.getBbHeight()*.64,next.wz(u,v));
        var vel=velocity(start,aim,FLIGHT);
        var arrow=new Arrow(l,actor);
        arrow.pickup=AbstractArrow.Pickup.DISALLOWED;
        arrow.setPos(start.x,start.y,start.z);
        arrow.setBaseDamage(1.9);
        arrow.shoot(vel.x,vel.y,vel.z,(float)vel.length(),0);
        if(l.addFreshEntity(arrow))
            l.playSound(null,actor.blockPosition(),SoundEvents.ARROW_SHOOT,SoundSource.HOSTILE,1.3f,.86f);
    }

    static int status(CompoundTag root,UUID who){return PRIZE.status(root,who);}
    static boolean transition(CompoundTag root,UUID who,int target){return PRIZE.transition(root,who,target);}
    static boolean ready(ServerPlayer p){
        int stage=status(CapeRange.record(p),p.getUUID());
        if(p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL||stage<0){
            p.sendSystemMessage(msg("bad"));return false;
        }
        if(stage==ConvoyPrize.EARNED){p.sendSystemMessage(msg("space"));return false;}
        if(p.getInventory().countItem(Items.ARROW)<2){
            p.sendSystemMessage(msg("empty"));return false;
        }
        if(stage==ConvoyPrize.COLLECTED)p.sendSystemMessage(msg("again"));
        return true;
    }
    private static ItemStack prize(){return new ItemStack(Items.CROSSBOW).setHoverName(msg("bolt"));}
    static void landed(ServerPlayer p){PRIZE.landed(p,RiverDuel::prize,msg("reward"),msg("space"));}
    static boolean retry(ServerPlayer p){return PRIZE.retry(p,RiverDuel::prize,msg("reward"));}
}
