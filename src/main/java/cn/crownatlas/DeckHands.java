package cn.crownatlas;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.Wayfarer.Activity.*;
import static cn.crownatlas.Wayfarer.Role.*;

/** The crew walk in ship-local corridors. No path search into open water.
 * A resident and a deckhand have the same interaction and rendering rules. */
final class DeckHands {
    private static final Wayfarer.Role[] POSTS={MATE,PILOT,HAND,WATCH,RAIDER};
    private static final double[] LX={1.5,0,-1.5,1.75,-1.75};
    private static final double[] LZ={-6.5,-9.25,3,7.75,7};
    private final double[] x=LX.clone(),z=LZ.clone();
    private final UUID[] ids=new UUID[POSTS.length];
    // A ship owns at most five transient actors. The UUID index temporarily
    // hides a body during chunk handoff, so do not add it a second time.
    private final Wayfarer[] actors=new Wayfarer[POSTS.length];
    private int delay;
    private double lockedX,lockedZ;
    private ShipWatch watch;
    ShipWatch.Task task(){return watch==null?ShipWatch.Task.NONE:watch.task();}
    ShipWatch.Task available(){return watch==null?ShipWatch.Task.NONE:watch.available();}
    boolean help(ShipWatch.Task task){return watch!=null&&watch.help(task);}
    boolean helping(ShipWatch.Task task){return watch!=null&&watch.helping(task);}
    void cancelHelp(){if(watch!=null)watch.cancelHelp();}

    private Wayfarer find(ServerLevel level,int i){
        var existing=actors[i];
        if(existing!=null&&!existing.isRemoved()&&existing.level()==level)return existing;
        actors[i]=null;
        return ids[i]!=null&&level.getEntity(ids[i]) instanceof Wayfarer w?(actors[i]=w):null;
    }
    boolean present(){
        for(var actor:actors)if(actor!=null)return true;
        return false;
    }
    void dismiss(ServerLevel level){
        watch=null;
        for(int i=0;i<POSTS.length;i++){
            var w=find(level,i);
            if(w!=null)w.discard();
            actors[i]=null;
        }
    }
    boolean owns(Wayfarer actor){
        for(var id:ids)if(actor.getUUID().equals(id))return true;
        return false;
    }
    boolean opponent(Wayfarer actor){return actor.getUUID().equals(ids[4]);}
    static boolean facing(ServerPlayer player,Wayfarer foe){
        var diff=foe.position().subtract(player.position()).multiply(1,0,1);
        var look=player.getLookAngle().multiply(1,0,1);
        return diff.horizontalDistanceSqr()<.12||look.normalize().dot(diff.normalize())>.25;
    }
    private Wayfarer.Activity exchange(ServerLevel level,ShipRecord trip,ServerPlayer player,Wayfarer foe,
                                        double px,double pz,double distance){
        boolean braced=player.isShiftKeyDown()&&player.getMainHandItem().isEmpty();
        if(braced&&!trip.guarding&&trip.windup>0&&facing(player,foe))trip.lastGuard=trip.sailingTicks;
        trip.guarding=braced;
        if(trip.counter>0){
            trip.counter--;
            return OPENING;
        }
        if(trip.windup>0){
            if(--trip.windup>0){
                if(trip.windup==10)player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                        "journey.crownatlas.braceNow",net.minecraft.network.chat.Component.keybind("key.sneak")),true);
                return WINDUP;
            }
            foe.swing(InteractionHand.MAIN_HAND);
            boolean evaded=distance>=2.7||Math.hypot(px-lockedX,pz-lockedZ)>=1.08||!foe.hasLineOfSight(player);
            boolean parry=!evaded&&trip.sailingTicks-trip.lastGuard<10&&facing(player,foe);
            if(parry||evaded){
                trip.counter=parry?22:16;
                if(parry)trip.parries++;
                level.playSound(null,foe.blockPosition(),parry?net.minecraft.sounds.SoundEvents.SHIELD_BLOCK:
                        net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP,net.minecraft.sounds.SoundSource.PLAYERS,.41f,1.19f);
                player.displayClientMessage(SailText.get(parry?"parried":"missed")
                        .copy().append("  ").append(SailText.get("strikeNow")),true);
            }else{
                trip.hostileHits++;trip.revision++;
                level.playSound(null,foe.blockPosition(),net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_WEAK,
                        net.minecraft.sounds.SoundSource.PLAYERS,.4f,.85f);
                boolean lost=trip.hostileHits>=3;
                if(lost)trip.stopDrill();
                player.displayClientMessage(SailText.get(lost?"trainingLost":"tagged"),true);
            }
            delay=22+(int)Math.floorMod(trip.sailingTicks,12);
            return trip.counter>0?OPENING:FIGHT;
        }
        if(--delay<=0&&distance<2.65&&foe.hasLineOfSight(player)){
            // A visibly raised practice sword marks a committed strike. Once
            // raised it no longer follows a sidestep to a new deck position.
            trip.windup=20-Math.min(trip.guardHits*2,4);
            lockedX=px;lockedZ=pz;
            player.displayClientMessage(SailText.get("swingSoon"),true);
            return WINDUP;
        }
        return FIGHT;
    }
    private void plan(ServerLevel level,Windship ship,ShipRecord trip,ShipFrame f){
        if(watch==null)watch=new ShipWatch();
        watch.clearVisitors();
        for(var p:level.players())if(ship.aboard(p))
            watch.avoid(f.u(p.getX(),p.getZ()),f.v(p.getX(),p.getZ()));
        if(trip.training())watch.avoid(x[4],z[4]);
        for(int i=0;i<4;i++){
            var w=find(level,i);
            watch.hand(i).busy=w!=null&&w.busy();
        }
        var c=trip.course;
        double length=SailingLane.between(c.from(),c.to()).length();
        int port=length-c.progress()<=210?c.to():c.from();
        watch.flank(trip.escort.side());
        watch.tick(trip.onDuty(),c.manual(),c.anchor(),trip.training()||trip.escort.active(),level.isRaining(),
                level.isThundering(),port,c.sail(),c.progress(),length);
        for(int i=0;i<4;i++){
            x[i]=watch.hand(i).u();z[i]=watch.hand(i).v();
        }
    }
    private static void pose(Wayfarer mob,ShipWatch.Hand hand,float heading){
        float yaw=Mth.approachDegrees(mob.getYRot(),heading+hand.yaw,18);
        mob.setYRot(yaw);mob.setYBodyRot(yaw);mob.setYHeadRot(yaw);
        mob.setXRot(Mth.approachDegrees(mob.getXRot(),hand.pitch,6));
        mob.setActivity(switch(hand.pose){
            case IDLE -> IDLE;
            case TALK -> TALK;
            case REST -> REST;
            case GUARD -> GUARD;
            case WORK -> WORK;
            case WALK -> WALK;
            case SHELTER -> SHELTER;
            case HELM -> HELM;
        });
        var item=switch(hand.gear){
            case EMPTY -> Items.AIR;
            case LINE -> Items.LEAD;
            case SHEARS -> Items.SHEARS;
            case COMPASS -> Items.COMPASS;
            case GLASS -> Items.SPYGLASS;
            case LOG -> Items.WRITABLE_BOOK;
            case SWORD -> Items.WOODEN_SWORD;
            case LANTERN -> Items.LANTERN;
        };
        if(!mob.getMainHandItem().is(item))mob.setItemInHand(InteractionHand.MAIN_HAND,
                item==Items.AIR?ItemStack.EMPTY:new ItemStack(item));
        if(hand.swing)mob.swing(InteractionHand.MAIN_HAND);
    }
    void tick(ServerLevel level,Windship ship,ShipRecord trip){
        var f=ship.frame();
        int clock=(int)(level.getGameTime()%1200);
        plan(level,ship,trip,f);
        for(int i=0;i<POSTS.length;i++){
            var mob=find(level,i);
            if(i==4&&!trip.training()){
                if(mob!=null)mob.discard();
                actors[i]=null;
                delay=30;
                x[i]=LX[i];z[i]=LZ[i];
                continue;
            }
            if(mob==null){
                mob=Wayfarer.create(level,POSTS[i],"deck/"+trip.id+"/"+i);
                ids[i]=mob.getUUID();
                mob.setNoAi(true);
                mob.setNoGravity(true);
                mob.noPhysics=true;
                mob.setInvulnerable(true);
                mob.moveTo(f.wx(x[i],z[i]),67,f.wz(x[i],z[i]),ship.getYRot(),0);
                if(!level.addFreshEntity(mob))continue;
                actors[i]=mob;
            }
            if(i<4){
                mob.setPos(f.wx(x[i],z[i]),67,f.wz(x[i],z[i]));
                mob.setDeltaMovement(Vec3.ZERO);
                if(!mob.busy())pose(mob,watch.hand(i),ship.getYRot());
                continue;
            }
            // The practice opponent keeps the original targeting and exchange rules.
            double targetX=LX[i],targetZ=LZ[i];
            Wayfarer.Activity action=WORK;
            float facing=0;
            if(level.getEntity(trip.customer) instanceof ServerPlayer player&&ship.aboard(player)){
                double px=f.u(player.getX(),player.getZ()),pz=f.v(player.getX(),player.getZ());
                // Cross the centre only through the clear waist, never through
                // the mast or the cargo stack. The flagged exercise deals no damage.
                double lane=px<0?-1.54:1.54;
                boolean change=x[i]*lane<0;
                targetX=change&&Math.abs(z[i])>.18?x[i]:lane;
                targetZ=change?0:Mth.clamp(pz+(pz<z[i]?1.45:-1.45),-8,9);
                facing=(float)-Math.toDegrees(Math.atan2(px-x[i],pz-z[i]));
                double distance=Math.hypot(px-x[i],pz-z[i]);
                if(distance<1.96||trip.windup>0||trip.counter>0){targetX=x[i];targetZ=z[i];}
                action=exchange(level,trip,player,mob,px,pz,distance);
            }
            double dx=targetX-x[i],dz=targetZ-z[i],d=Math.hypot(dx,dz);
            if(!mob.busy()&&d>.05){
                double stride=Math.min(.1,d);
                x[i]+=stride*dx/d;z[i]+=stride*dz/d;
            }
            mob.setPos(f.wx(x[i],z[i]),67,f.wz(x[i],z[i]));
            mob.setDeltaMovement(Vec3.ZERO);
            if(mob.busy())continue;
            float yaw=Mth.approachDegrees(mob.getYRot(),ship.getYRot()+facing,18);
            mob.setYRot(yaw);mob.setYBodyRot(yaw);mob.setYHeadRot(yaw);
            mob.setXRot(trip.windup>0?-12:action==WORK?14:0);
            mob.setActivity(action);
            if(action==WORK&&(clock+i*9)%61==0)mob.swing(InteractionHand.MAIN_HAND);
        }
    }
}
