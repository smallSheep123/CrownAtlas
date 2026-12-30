package cn.crownatlas;

import cn.crownatlas.combat.Duelist;
import cn.crownatlas.combat.Duelist.*;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;
import static java.lang.Math.*;
import static cn.crownatlas.Wayfarer.Activity.*;

/** Raider AI acts on a delayed observation in the vessel's local frame.
 * The client only reports that a guard key was pressed, never a target hit. */
final class RaidFight {
    private record Brace(int id,UUID hull,UUID rival){}
    private record Ready(int id,UUID hull,UUID rival){}
    private static SimpleChannel network;
    static final int GUARD_TICKS=10;
    private static final Tactics STYLE=new Tactics(6,23,20,8,2.44,25);
    private static final EnumSet<Way> PATHS=EnumSet.allOf(Way.class);
    private Duelist brain=Duelist.idle();
    private SparFloor floor;
    private int windup,opening,parries,hits,wounds,breath=80,rest;
    private long motion,guard=-100,lastPress=-100,lastHit=-100,covered=-100;
    private float locked;
    private Pose pose=Pose.OPEN;
    int windup(){return windup;}
    int opening(){return opening;}
    int parries(){return parries;}
    int hits(){return hits;}
    int wounds(){return wounds;}
    long covered(){return covered;}
    boolean disarmed(long now){return covered>=0&&now-covered>=7;}
    // Ship-local position and combat clocks are authoritative. Rebuild the
    // short walking path from current blockers; never persist an entity id.
    record State(double u,double v,int windup,int opening,int parries,int hits,int wounds,
                 int breath,int rest,long guard,long press,long hit,float locked,Duelist brain,long covered){}
    State state(){
        if(floor==null)return null;
        return new State(floor.x,floor.z,windup,opening,parries,hits,wounds,breath,rest,
                guard,lastPress,lastHit,locked,brain,covered);
    }
    static RaidFight restore(State s){
        var f=new RaidFight();
        if(s==null)return f;
        f.floor=new SparFloor();f.floor.x=s.u;f.floor.z=s.v;
        f.windup=s.windup;f.opening=s.opening;f.parries=s.parries;f.hits=s.hits;f.wounds=s.wounds;
        f.breath=s.breath;f.rest=s.rest;f.guard=s.guard;f.lastPress=s.press;f.lastHit=s.hit;
        f.locked=s.locked;f.brain=s.brain;f.covered=s.covered;
        var cue=s.brain.memory().orElseThrow().cue();
        f.motion=cue.motion();f.pose=cue.pose();
        return f;
    }
    void rejoin(Windship ship,Wayfarer actor,float yaw){
        stand(ship,actor,opening>0?OPENING:windup>0?WINDUP:GUARD);
        actor.setYRot(yaw);actor.setYBodyRot(yaw);actor.setYHeadRot(yaw);
        actor.yRotO=actor.yBodyRotO=actor.yHeadRotO=yaw;
    }
    static void register(SimpleChannel wire){
        network=wire;
        wire.registerMessage(6,Ready.class,(m,b)->b.writeVarInt(m.id).writeUUID(m.hull).writeUUID(m.rival),
                b->new Ready(b.readVarInt(),b.readUUID(),b.readUUID()),(m,s)->{
                    var c=s.get();var p=c.getSender();
                    if(p!=null)c.enqueueWork(()->{
                        if(!(p.level().getEntity(m.id) instanceof Windship h)||!h.getUUID().equals(m.hull))return;
                        var v=VoyageBook.get(p.serverLevel()).contract(p.getUUID());
                        if(v!=null&&v.raidState==1)v.raid.viewed(p,h,v,m.rival);
                    });
                    c.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        wire.registerMessage(5,Brace.class,(m,b)->b.writeVarInt(m.id).writeUUID(m.hull).writeUUID(m.rival),
                b->new Brace(b.readVarInt(),b.readUUID(),b.readUUID()),(m,s)->{
                    var c=s.get();var p=c.getSender();
                    if(p!=null)c.enqueueWork(()->brace(p,m));
                    c.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void ready(Windship ship,EscortBoat boat){
        network.sendToServer(new Ready(ship.getId(),ship.getUUID(),boat.getUUID()));
    }
    static void request(Windship ship,EscortBoat boat){
        network.sendToServer(new Brace(ship.getId(),ship.getUUID(),boat.getUUID()));
    }
    private static boolean blade(ServerPlayer p){
        var item=p.getMainHandItem().getItem();
        return item instanceof SwordItem||item instanceof AxeItem;
    }
    private static boolean armed(ServerPlayer p){return p.getMainHandItem().isEmpty()||blade(p);}
    static boolean readyToRaise(long now,long lastPress,long guard){
        return now-lastPress>=9&&now-guard>=14;
    }
    private static void brace(ServerPlayer p,Brace m){
        if(!(p.level().getEntity(m.id) instanceof Windship h)||!h.getUUID().equals(m.hull)||!armed(p))return;
        var book=VoyageBook.get(p.serverLevel());
        var v=book.contract(p.getUUID());
        if(v==null||!v.id.equals(m.hull)||!v.raid.duelling(p,v)||!v.raid.boat().getUUID().equals(m.rival))return;
        var f=v.raid.fight();
        long now=v.sailingTicks;
        // A held key is one guard. A fresh tap is required for a new parry.
        if(readyToRaise(now,f.lastPress,f.guard)&&DeckHands.facing(p,v.raid.raider()))f.guard=now;
        f.lastPress=now;
    }
    void land(Windship ship,Wayfarer actor,int side){
        floor=new SparFloor();
        floor.x=3*side;floor.z=RaidLadderPath.FORE;
        rest=13;stand(ship,actor,GUARD);
    }
    private void stand(Windship ship,Wayfarer w,Wayfarer.Activity move){
        var f=ship.frame();
        w.setDeltaMovement(Vec3.ZERO);
        w.deckFoot(ship,floor.x,floor.z);
        w.setPos(f.wx(floor.x,floor.z),67,f.wz(floor.x,floor.z));
        w.setActivity(move);
    }
    private void scene(ServerPlayer p,Windship ship,ShipRecord v){
        var f=ship.frame();
        floor.scene(v.load,f.u(p.getX(),p.getZ()),f.v(p.getX(),p.getZ()),ship.parcelMask());
        v.crew.clearAisle(floor);
    }
    private static float look(Wayfarer w,double x,double z){
        return (float)toDegrees(atan2(w.getX()-x,z-w.getZ()));
    }
    private static void turn(Wayfarer w,float desired){
        float yaw=Mth.approachDegrees(w.getYRot(),desired,12);
        w.setYRot(yaw);w.setYBodyRot(yaw);w.setYHeadRot(yaw);
    }
    boolean returnToRail(ServerPlayer p,Windship ship,ShipRecord v,Wayfarer w,int side){
        scene(p,ship,v);
        double x=3*side,z=RaidLadderPath.FORE;
        if(hypot(floor.x-x,floor.z-z)<.14)return true;
        var f=ship.frame();
        boolean step=floor.towards(x,z);
        stand(ship,w,step?WALK:GUARD);
        turn(w,look(w,f.wx(x,z),f.wz(x,z)));
        return false;
    }
    private void sound(Wayfarer w,net.minecraft.sounds.SoundEvent type,float pitch){
        w.level().playSound(null,w.blockPosition(),type,SoundSource.HOSTILE,.85f,pitch);
    }
    boolean strike(ServerPlayer p,Windship ship,ShipRecord v,Wayfarer w){
        long now=v.sailingTicks;
        if(!armed(p)||now-lastHit<10||p.distanceToSqr(w)>3.05*3.05||!DeckHands.facing(p,w)||
                !p.hasLineOfSight(w))return false;
        scene(p,ship,v);
        var f=ship.frame();
        if(!floor.open(f.u(p.getX(),p.getZ()),f.v(p.getX(),p.getZ())))return false;
        lastHit=now;
        float angle=abs(Mth.wrapDegrees(look(w,p.getX(),p.getZ())-w.getYRot()));
        if(opening<=0&&angle<100&&breath>=STYLE.guardCost()){
            breath-=STYLE.guardCost();
            sound(w,SoundEvents.SHIELD_BLOCK,1.2f);
            RaidRun.tell(p,"guard");return false;
        }
        hits+=blade(p)?2:1;
        opening=windup=0;rest=14;
        w.setActivity(GUARD);w.hurtTime=w.hurtDuration=8;
        sound(w,SoundEvents.PLAYER_ATTACK_STRONG,.94f);
        w.level().broadcastEntityEvent(w,(byte)2);
        RaidRun.tell(p,"bloodied");
        return hits>=3;
    }
    private void resolve(ServerPlayer p,Windship ship,ShipRecord v,Wayfarer w,boolean clear,float delta,double distance){
        w.swing(InteractionHand.MAIN_HAND,true);
        rest=10;
        if(!clear||distance>2.7||delta>54||p.getY()>68.4){
            sound(w,SoundEvents.PLAYER_ATTACK_SWEEP,1);opening=15;return;
        }
        if(DeckHands.facing(p,w)&&(v.sailingTicks-guard<=GUARD_TICKS||p.isBlocking())){
            parries++;opening=24;
            sound(w,SoundEvents.SHIELD_BLOCK,.96f);RaidRun.tell(p,"parry");
            return;
        }
        if(covered<0&&v.crew.intercept(p,ship,w,floor)){
            covered=v.sailingTicks;opening=18;
            return;
        }
        // An aboard encounter ends at a ransom. Never kill, throw overboard
        // or drop inventory, even if another hazard left only one heart.
        float damage=min(3f,max(0f,p.getHealth()-1));
        if(damage>0)p.hurt(p.damageSources().generic(),damage);
        wounds++;
        sound(w,SoundEvents.PLAYER_ATTACK_STRONG,.82f);
        RaidRun.tell(p,wounds>=3?"yield":"hit");
    }
    void tick(ServerPlayer p,Windship ship,ShipRecord v,Wayfarer w){
        var f=ship.frame();
        scene(p,ship,v);
        long now=v.sailingTicks;
        double x=f.u(p.getX(),p.getZ()),z=f.v(p.getX(),p.getZ());
        double d=hypot(floor.x-x,floor.z-z);
        boolean clear=floor.open(x,z)&&p.hasLineOfSight(w);
        if(rest>0)rest--;
        if(opening>0)opening--;
        if(windup==0&&now%2==0)breath=min(80,breath+1);
        stand(ship,w,opening>0?OPENING:windup>0?WINDUP:GUARD);
        float aim=look(w,p.getX(),p.getZ());
        turn(w,windup>0&&windup<=9?locked:aim);
        float delta=abs(Mth.wrapDegrees(aim-w.getYRot()));
        Pose observed=now-lastHit<9?Pose.RECOVERY:p.isBlocking()||now-guard<=GUARD_TICKS?Pose.GUARD:
                p.swinging?Pose.WINDUP:Pose.OPEN;
        if(observed!=pose){pose=observed;motion++;}
        var cue=new Cue(p.getUUID(),pose,motion);
        var sight=new Sight(cue,clear?d:max(2.55,d),delta<48,PATHS);
        var next=brain.observe(now,STYLE,breath,windup+opening+rest>0,Optional.of(sight));
        brain=next.after();
        if(windup>0){
            if(--windup==9)locked=w.getYRot();
            if(windup==0){
                resolve(p,ship,v,w,clear,delta,d);
                w.setActivity(opening>0?OPENING:GUARD);
            }
            return;
        }
        boolean moving=switch(next.intent()){
            case CLOSE -> floor.approach();
            case LEFT -> floor.shift(1,0)||floor.shift(-1,0);
            case RIGHT -> floor.shift(-1,0);
            case RETREAT -> floor.shift(0,-1);
            case ATTACK,COUNTER -> {
                windup=18;breath-=STYLE.strikeCost();
                w.setActivity(WINDUP);sound(w,SoundEvents.PLAYER_ATTACK_SWEEP,.69f);yield false;
            }
            default -> false;
        };
        if(moving)stand(ship,w,WALK);
    }
}
