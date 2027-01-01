package cn.crownatlas;

import java.util.Map;
import java.util.WeakHashMap;
import cn.crownatlas.conflict.Conflict.Phase;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static java.lang.Math.*;

/** The four existing wool rolls at the south road caravan camp. No use of
 * vanilla bed/spawn methods, saved intent, chunk ticket or player relocation. */
final class Bivouac {
    private Bivouac(){}
    static final int WAIT=60,EXPIRES=240,Y=89;
    static final BlockPos FIRE=new BlockPos(-116,Y,279);
    private static final BlockPos LAMP=new BlockPos(-106,Y+4,270);
    private static final Map<ServerPlayer,Visit> visits=new WeakHashMap<>();
    private static final Map<ServerPlayer,Boolean> shown=new WeakHashMap<>();

    // Wayside.camp, turn 3: the tents open to the east. Both the wool
    // blanket and its white pillow identify the same physical berth.
    enum Roll {
        NE(-112,268),SE(-112,272),NW(-122,286),SW(-122,290);
        final int x,z;
        Roll(int x,int z){this.x=x;this.z=z;}
        int aisle(){return x==-112?270:288;}
        boolean owns(BlockPos at){
            return at.getY()==Y&&at.getZ()==z&&at.getX()>=x-3&&at.getX()<=x;
        }
        boolean beside(Vec3 feet){
            return abs(feet.y-Y)<.08&&feet.x>=x-3.8&&feet.x<=x+1.8&&abs(feet.z-aisle()-.5)<=1.68;
        }
        boolean intact(ServerLevel l){
            if(!l.isPositionEntityTicking(new BlockPos(x-3,Y,z))||!l.isPositionEntityTicking(new BlockPos(x,Y,z))||
                    !l.isPositionEntityTicking(new BlockPos(x,Y,aisle()))||!l.isPositionEntityTicking(FIRE)||
                    !l.getBlockState(FIRE).is(Blocks.CAMPFIRE)||
                    !l.getBlockState(new BlockPos(x, Y+4,aisle())).is(Blocks.WHITE_WOOL))return false;
            for(int i=0;i<4;i++){
                var at=new BlockPos(x-i,Y,z);
                if(!l.getBlockState(at).is(i==3?Blocks.WHITE_WOOL:x==-112?Blocks.LIGHT_GRAY_WOOL:Blocks.RED_WOOL)||
                        !l.getBlockState(at.below()).is(Blocks.SPRUCE_PLANKS)||!l.getBlockState(at.above()).isAir())
                    return false;
            }
            return true;
        }
    }
    static Roll roll(BlockPos pos){
        if(pos.getY()!=Y||pos.getX()<-125||pos.getX()>-112)return null;
        for(var r:Roll.values())if(r.owns(pos))return r;
        return null;
    }

    /** Measured at request and commit. No clock reset or integer wrap may
     * turn an expired quote into permission to skip a subsequent night. */
    static int skip(long raw,long clock,long elapsed){
        if(raw<0||clock<0||elapsed<0||HouseholdPlan.daytime(clock))return 0;
        int ticks=(int)(24000-clock%24000);
        return elapsed>Freight.LIMIT-ticks||raw>Long.MAX_VALUE-elapsed-ticks||
                clock>Long.MAX_VALUE-ticks?0:ticks;
    }
    record Visit(Roll roll,BlockPos touch,Vec3 feet,long start,long clock,float health,boolean resting){
        boolean current(long raw,long day,Vec3 pos,float hp){
            long age=raw-start;
            return age>=0&&age<=(resting?WAIT:EXPIRES)&&day>=clock&&day-clock==age
                    &&!HouseholdPlan.daytime(day)&&hp>=health&&roll.beside(pos)
                    &&(!resting||feet.distanceToSqr(pos)<=.04);
        }
        boolean accepts(Roll other,long raw,long day,Vec3 pos,float hp){
            return !resting&&other==roll&&raw-start>=5&&current(raw,day,pos,hp);
        }
    }
    static boolean mobilised(int side,Phase phase){
        return side>0&&(phase==Phase.STANDOFF||phase==Phase.WAR);
    }

    static void register(){
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(Bivouac::touch);
        bus.addListener(Bivouac::tick);
        bus.addListener(Bivouac::leave);
    }
    private static void leave(PlayerEvent.PlayerLoggedOutEvent e){
        if(e.getEntity() instanceof ServerPlayer p){visits.remove(p);shown.remove(p);}
    }
    private static void tell(ServerPlayer p,String key){
        p.displayClientMessage(Component.translatable("journey.crownatlas.bivouac."+key),true);
    }
    private static boolean local(ServerPlayer p){
        var l=p.serverLevel();
        return l.getChunkSource().getGenerator() instanceof MapGenerator&&BerthPassage.privateTrip(p)&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.isAlive()&&!p.isRemoved()&&
                !p.hasDisconnected()&&!p.isPassenger()&&!p.isVehicle()&&!p.isSleeping()&&!p.isFallFlying()&&
                p.onGround()&&!p.getAbilities().flying&&!p.isInWaterOrBubble()&&!p.isInWall()&&
                !p.isUsingItem()&&p.containerMenu==p.inventoryMenu&&l.getEntity(p.getUUID())==p;
    }
    private static boolean ready(ServerPlayer p,Roll r,BlockPos touch){
        var l=p.serverLevel();
        return local(p)&&p.getMainHandItem().isEmpty()&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                r.beside(p.position())&&r.intact(l)&&touch.closerToCenterThan(p.getEyePosition(),4.3)&&
                StoneFerry.reachable(p,touch);
    }
    private static boolean danger(ServerPlayer p,VoyageBook b){
        var l=p.serverLevel();
        if(p.hurtTime>0||p.isOnFire()||p.isFreezing()||b.march.free.fighting(p)||
                Companion.get(l).recentlyHit(p)||p.getLastHurtMob()!=null&&p.tickCount-p.getLastHurtMobTimestamp()<100)
            return true;
        // No assumption of safety just because a canvas wall cuts the sightline.
        return !l.getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(12,6,12),m->
                m.isAlive()&&!m.isSpectator()&&(m instanceof Enemy||m.getTarget()==p||
                        m instanceof RoadFighter f&&f.visibleEnemy())).isEmpty();
    }
    private static boolean clear(ServerPlayer p,VoyageBook b){
        var l=p.serverLevel();var who=p.getUUID();
        // Ordinary parcels, private companions and civilian deliveries stay put.
        if(b.locked()||b.escorts.active(who)||b.assigned(p)||who.equals(b.packWork.helper()))return false;
        var reed=ReedFront.get(l);var sand=SandFront.get(l);
        if(mobilised(reed.sideOf(who),reed.phase())||mobilised(sand.sideOf(who),sand.phase()))return false;
        var patrol=ReedPatrol.get(l);
        return !(patrol.active()&&who.equals(patrol.owner()))&&!danger(p,b);
    }
    private static void touch(PlayerInteractEvent.RightClickBlock e){
        var at=e.getPos();var r=roll(at);
        if(r==null||!(e.getEntity() instanceof ServerPlayer p)||p.serverLevel()!=e.getLevel()||
                !p.getMainHandItem().isEmpty())return;
        var l=p.serverLevel();
        if(!(l.getChunkSource().getGenerator() instanceof MapGenerator)||!r.intact(l))return;
        e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
        if(e.getHand()!=InteractionHand.MAIN_HAND)return;
        var prior=visits.get(p);
        if(prior!=null&&prior.resting)return;
        long now=l.getGameTime(),clock=l.getDayTime();
        if(prior!=null&&now-prior.start<5)return;
        visits.remove(p);
        if(HouseholdPlan.daytime(clock)){tell(p,"day");return;}
        if(!ready(p,r,at)){tell(p,"unsafe");return;}
        var b=VoyageBook.get(l);
        if(!clear(p,b)||skip(now,clock,b.elapsed)==0){tell(p,"unsafe");return;}
        // Holding sneak and use together must never count as both choices.
        boolean go=p.isShiftKeyDown();
        if(go&&(prior==null||!prior.accepts(r,now,clock,p.position(),p.getHealth()))){tell(p,"hint");return;}
        visits.put(p,new Visit(r,at.immutable(),p.position(),now,clock,p.getHealth(),go));
        tell(p,go?"wait":"offer");
    }

    private static void hint(ServerPlayer p){
        if(p.tickCount%10!=0||p.getX()<-128||p.getX()>-65||p.getZ()<256||p.getZ()>302||
                shown.containsKey(p)||!local(p))return;
        var l=p.serverLevel();
        var road=new BlockPos(-85,Atlas.at(-85,290).y()+4,290);
        for(var light:new BlockPos[]{road,LAMP}){
            if(!light.closerToCenterThan(p.getEyePosition(),16)||!l.isPositionEntityTicking(light)||
                    !l.getBlockState(light).is(Blocks.LANTERN)||!StoneFerry.reachable(p,light)||!Roll.NE.intact(l))continue;
            shown.put(p,true);tell(p,"hint");break;
        }
    }
    private static void tick(TickEvent.PlayerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.player instanceof ServerPlayer p))return;
        var v=visits.get(p);
        if(v==null){hint(p);return;}
        var l=p.serverLevel();
        long now=l.getGameTime(),clock=l.getDayTime();
        if(!v.current(now,clock,p.position(),p.getHealth())||!ready(p,v.roll,v.touch)){
            visits.remove(p);
            if(v.resting&&!p.hasDisconnected())tell(p,"cancel");
            return;
        }
        if(!v.resting)return;
        boolean due=now-v.start==WAIT;
        if(!due&&(now-v.start)%5!=0&&p.hurtTime==0)return;
        var book=VoyageBook.get(l);
        if(!clear(p,book)){visits.remove(p);tell(p,"unsafe");return;}
        if(!due)return;
        visits.remove(p);
        int n=skip(now,clock,book.elapsed);
        if(n==0){tell(p,"cancel");return;}
        book.advancePassage(l,n);
        tell(p,"dawn");
    }
}
