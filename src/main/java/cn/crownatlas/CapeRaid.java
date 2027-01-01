package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import static cn.crownatlas.CapeConvoy.*;
import static cn.crownatlas.DeckArrow.*;

/** Live crossbow escort, distinct from the two target drills. Each attacker
 * has one firing line. The player can take either side first or sail on. */
final class CapeRaid {
    private CapeRaid(){}
    private static final String PREFIX="deck/sea-raider/";
    static final ConvoyPrize PRIZE=new ConvoyPrize("crownatlas:cape_raid","mail");
    static String id(UUID wing){return PREFIX+wing;}
    static boolean foe(String id){return id.startsWith(PREFIX);}
    static Component msg(String key,Object...args){
        return Component.translatable("journey.crownatlas.cape_raid."+key,args);
    }
    static boolean valid(int score,int tick){
        return tick>=0&&tick<LAST&&score>=0&&score<=BOTH&&(score==0||tick>=FORM);
    }
    static boolean active(int score,int lane,int tick){
        int b=bit(lane);
        return b!=0&&valid(score,tick)&&(score&b)==0&&tick>=FORM&&tick<BREAK;
    }
    private static int first(int lane){return FORM+(lane==1?68:118);}
    static boolean fires(int score,int lane,int tick){
        int age=tick-first(lane);
        return active(score,lane,tick)&&age>=0&&age<=200&&age%100==0;
    }
    static int phase(int score,int lane,int tick){
        if(bit(lane)==0||tick>=BREAK||(score&bit(lane))!=0)return 3;
        int next=first(lane);
        for(int i=0;i<3;i++,next+=100){
            if(tick<next-RiverDuel.DRAW)return 0;
            if(tick<next)return 1;
            if(tick<next+10)return 2;
        }
        return 0;
    }
    static boolean requested(ServerPlayer p,Windship hull){
        return p.getMainHandItem().is(Items.CROSSBOW)&&hull.frame().v(p.getX(),p.getZ())>=3;
    }
    static boolean ready(ServerPlayer p){
        int status=PRIZE.status(CapeRange.record(p),p.getUUID());
        if(p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL||status<0){
            p.sendSystemMessage(msg("bad"));return false;
        }
        if(status==ConvoyPrize.EARNED){
            if(!retry(p))p.sendSystemMessage(msg("space"));
            return false;
        }
        var hand=p.getMainHandItem();
        if(!hand.is(Items.CROSSBOW)||p.getInventory().countItem(Items.ARROW)+(loaded(hand)?1:0)<2){
            p.sendSystemMessage(msg("empty"));return false;
        }
        if(status==ConvoyPrize.COLLECTED)p.sendSystemMessage(msg("again"));
        return true;
    }
    private static boolean loaded(ItemStack stack){
        return CrossbowItem.isCharged(stack)&&CrossbowItem.containsChargedProjectile(stack,Items.ARROW);
    }
    private record Launch(LakeLaunch trip,UUID owner,int tick,long time){}
    private static final Map<ServerPlayer,Launch> uses=new WeakHashMap<>();
    private static final Map<AbstractArrow,Launch> bolts=new WeakHashMap<>();
    static void register(){
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST,CapeRaid::use);
        bus.addListener(EventPriority.LOWEST,CapeRaid::spawn);
    }
    private static boolean guarding(ServerPlayer p,LakeLaunch trip){
        return trip!=null&&trip.raid()>=0&&trip.raid()!=BOTH&&trip.offshore()&&trip.sailing()&&
                trip.tick()>=FORM&&trip.tick()<BREAK&&trip.owns(p.getUUID())&&
                p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.serverLevel().getEntity(trip.ship()) instanceof Windship h&&h.lake()&&!h.wing()&&!h.isRemoved()&&h.aboard(p);
    }
    // A bolt must come from this sailor's loaded hand on this very tick.
    // A reloaded arrow, practice shot, firework or off-ship shot cannot count.
    private static void use(PlayerInteractEvent.RightClickItem e){
        if(!(e.getEntity() instanceof ServerPlayer p))return;
        uses.remove(p);
        if(e.getHand()!=InteractionHand.MAIN_HAND||!e.getItemStack().is(Items.CROSSBOW)||!loaded(e.getItemStack()))return;
        var l=p.serverLevel();
        if(l.dimension()!=Level.OVERWORLD||!(l.getChunkSource().getGenerator() instanceof MapGenerator)||
                !RoadCamp.single(l)||p.getZ()<15500||p.getZ()>16000||p.getX()<5400||p.getX()>5700)return;
        var trip=LakeLaunch.savedSouth(l);
        if(guarding(p,trip))uses.put(p,new Launch(trip,p.getUUID(),trip.tick(),l.getGameTime()));
    }
    private static void spawn(EntityJoinLevelEvent e){
        if(e.loadedFromDisk()||!(e.getLevel() instanceof ServerLevel l)||!(e.getEntity() instanceof Arrow a)||
                !a.shotFromCrossbow()||!(a.getOwner() instanceof ServerPlayer p))return;
        var shot=uses.remove(p);
        if(shot!=null&&l==p.level()&&a.tickCount==0&&l.getGameTime()==shot.time&&
                a.position().distanceToSqr(p.getEyePosition())<=.25)bolts.put(a,shot);
    }
    static boolean hit(Wayfarer actor,DamageSource damage,float amount){
        if(!(actor.level() instanceof ServerLevel level)||!(damage.getDirectEntity() instanceof AbstractArrow arrow)||
                !(arrow.getOwner() instanceof ServerPlayer p)||!Float.isFinite(amount)||amount<=0)return false;
        var shot=bolts.remove(arrow);
        if(shot==null||p.level()!=level||!shot.owner.equals(p.getUUID()))return false;
        var trip=LakeLaunch.savedSouth(level);
        long age=level.getGameTime()-shot.time;
        if(trip!=shot.trip||!guarding(p,trip)||age<1||age>24||trip.tick()<shot.tick||
                trip.tick()-shot.tick>age+1)return false;
        for(int lane=1;lane<=2;lane++){
            if(!actor.identity().equals(id(LakeWings.identity(trip.ship(),lane))))continue;
            if(!trip.repel(shot.owner,lane))return false;
            RiverDuel.feedback(level,actor);
            p.sendSystemMessage(msg(trip.raid()==BOTH?"won":lane==1?"stoppedWest":"stoppedEast"));
            return true;
        }
        return false;
    }
    static void advance(ServerLevel level,LakeLaunch trip,ServerPlayer p,LakeWings wings){
        int n=trip.tick(),score=trip.raid();
        if(n==FORM-70)p.sendSystemMessage(msg("near"));
        if(n==BREAK&&score!=BOTH)p.sendSystemMessage(msg("lost"));
        for(int lane=1;lane<=2;lane++){
            if(fires(score,lane,n+RiverDuel.DRAW))p.sendSystemMessage(msg(lane==1?"west":"east"));
            if(fires(score,lane,n))RiverDuel.fire(level,trip,p,wings.archer(lane));
        }
    }
    private static ItemStack prize(){return new ItemStack(Items.CHAINMAIL_CHESTPLATE).setHoverName(msg("mail"));}
    static void landed(ServerPlayer p){PRIZE.landed(p,CapeRaid::prize,msg("reward"),msg("space"));}
    static boolean retry(ServerPlayer p){return PRIZE.retry(p,CapeRaid::prize,msg("reward"));}
}
