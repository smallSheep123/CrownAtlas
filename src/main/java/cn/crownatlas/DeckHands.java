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
    final ShipGuest guest=new ShipGuest();
    private static final Wayfarer.Role[] POSTS={MATE,PILOT,HAND,WATCH,RAIDER};
    private static final double[] LX={1.5,0,-1.5,1.75,-1.75};
    private static final double[] LZ={-6.5,-9.25,3,7.75,7};
    private final double[] x=LX.clone(),z=LZ.clone();
    private final UUID[] ids=new UUID[POSTS.length];
    // A ship owns at most five transient actors. The UUID index temporarily
    // hides a body during chunk handoff, so do not add it a second time.
    private final Wayfarer[] actors=new Wayfarer[POSTS.length];
    private DeckSpar spar;
    private ShipWatch watch;
    private SeaOutlook.Site coast;
    private net.minecraft.core.BlockPos crest;
    private net.minecraft.world.level.block.Block stone;
    private int scan;
    private ShipFrame previous;
    ShipWatch.Alarm alarm(){return watch.alarm;}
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
        if(guest.present())return true;
        for(var actor:actors)if(actor!=null)return true;
        return false;
    }
    void dismiss(ServerLevel level){
        guest.dismiss();
        watch=null;
        coast=null;crest=null;stone=null;scan=0;
        previous=null;
        spar=null;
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
    void clearAisle(SparFloor floor){
        for(int i=0;i<4;i++)floor.avoid(x[i],z[i]);
        guest.avoid(floor);
    }
    // Only the real, stationary watch on this hull can cross a blade.
    // This is called at contact, after the traveller's own defence.
    boolean intercept(ServerPlayer player,Windship ship,Wayfarer foe,SparFloor scene){
        var level=player.serverLevel();
        var guard=find(level,3);
        if(guard==null||watch==null||!watch.alarm.aboard||!watch.alarm.cover||watch.alarm.spent||
                guard.role()!=WATCH||guard.busy()||guard.activity()!=GUARD||!ship.aboard(guard)||
                !guard.getMainHandItem().is(Items.WOODEN_SWORD))return false;
        double at=scene.crossBlade(x[3],z[3]);
        if(at<0)return false;
        double dx=foe.getX()-guard.getX(),dz=foe.getZ()-guard.getZ();
        float angle=(float)Math.toDegrees(Math.atan2(-dx,dz));
        if(Math.abs(Mth.wrapDegrees(angle-guard.getYRot()))>62||!guard.hasLineOfSight(foe))return false;
        guard.swing(InteractionHand.MAIN_HAND,true);
        double cx=Mth.lerp(at,foe.getX(),player.getX()),cz=Mth.lerp(at,foe.getZ(),player.getZ());
        var splinters=new net.minecraft.core.particles.ItemParticleOption(
                net.minecraft.core.particles.ParticleTypes.ITEM,guard.getMainHandItem());
        level.sendParticles(splinters,cx,guard.getY()+1.18,cz,8,.12,.13,.12,.06);
        level.playSound(null,cx,guard.getY()+1.18,cz,net.minecraft.sounds.SoundEvents.SHIELD_BREAK,
                net.minecraft.sounds.SoundSource.NEUTRAL,.88f,1.13f);
        return true;
    }
    boolean clearStrike(Windship ship,ServerPlayer player){
        var frame=ship.frame();
        return spar!=null&&spar.floor.open(frame.u(player.getX(),player.getZ()),frame.v(player.getX(),player.getZ()));
    }
    private boolean prepare(ServerLevel level,ShipRecord trip,Windship ship,ShipFrame f,ServerPlayer player){
        double px=f.u(player.getX(),player.getZ()),pz=f.v(player.getX(),player.getZ());
        boolean fresh=spar==null||spar.start!=trip.drillStart;
        if(fresh)spar=new DeckSpar(trip.drillStart);
        var floor=spar.floor;
        floor.scene(trip.load,px,pz,ship.parcelMask());
        for(int i=0;i<4;i++)floor.avoid(x[i],z[i]);
        guest.avoid(floor);
        for(var other:NearbyPlayers.around(level,f.x(),f.z()))if(other!=player&&!other.isSpectator()&&ship.aboard(other))
            floor.avoid(f.u(other.getX(),other.getZ()),f.v(other.getX(),other.getZ()));
        if(fresh){
            if(!spar.place(px,pz)){spar=null;return false;}
            if(actors[4]!=null&&!actors[4].isRemoved()){
                floor.x=x[4];floor.z=z[4];
            }
            x[4]=floor.x;z[4]=floor.z;
        }
        return true;
    }
    private Wayfarer.Activity exchange(ServerLevel level,ShipRecord trip,ServerPlayer player,Wayfarer foe,
                                        double px,double pz){
        boolean braced=player.isShiftKeyDown()&&player.getMainHandItem().isEmpty();
        if(braced&&!trip.guarding&&trip.windup>0&&facing(player,foe))trip.lastGuard=trip.sailingTicks;
        trip.guarding=braced;
        var move=spar.play(px,pz,foe.hasLineOfSight(player),trip.sailingTicks-trip.lastGuard<10&&facing(player,foe),
                trip.guardHits,trip.blockedStrikes,trip.windup,trip.counter);
        trip.counter=spar.counter;
        trip.windup=spar.windup;
        return switch(move){
            case GUARD -> GUARD;
            case STEP -> FIGHT;
            case OPENING -> OPENING;
            case RAISE -> {
                player.displayClientMessage(SailText.get("swingSoon"),true);
                yield WINDUP;
            }
            case WINDUP -> {
                if(trip.windup==10)player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                        "journey.crownatlas.braceNow",net.minecraft.network.chat.Component.keybind("key.sneak")),true);
                yield WINDUP;
            }
            case PARRY,EVADE -> {
                foe.swing(InteractionHand.MAIN_HAND);
                boolean parry=move==DeckSpar.Action.PARRY;
                if(parry)trip.parries++;
                level.playSound(null,foe.blockPosition(),parry?net.minecraft.sounds.SoundEvents.SHIELD_BLOCK:
                        net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP,net.minecraft.sounds.SoundSource.PLAYERS,.41f,1.19f);
                player.displayClientMessage(SailText.get(parry?"parried":"missed")
                        .copy().append("  ").append(SailText.get("strikeNow")),true);
                yield OPENING;
            }
            case HIT -> {
                foe.swing(InteractionHand.MAIN_HAND);
                trip.hostileHits++;trip.revision++;
                level.playSound(null,foe.blockPosition(),net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_WEAK,
                        net.minecraft.sounds.SoundSource.PLAYERS,.4f,.85f);
                boolean lost=trip.hostileHits>=3;
                if(lost)trip.stopDrill();
                player.displayClientMessage(SailText.get(lost?"trainingLost":"tagged"),true);
                yield GUARD;
            }
        };
    }
    // A sighting is a crew movement only. The rope still belongs to the
    // passenger and the voyage ledger remains the sole source of rewards.
    private void lookout(ServerLevel level,Windship ship,ShipRecord trip,ShipFrame f){
        var c=trip.course;
        var eye=watch.bearing;
        if(!trip.onDuty()||c.anchor()||c.speed()<.1||trip.training()||
                trip.escort.active()||trip.raidState==1||trip.raid.underway()||trip.line.occupied()){
            eye.clear();scan=0;return;
        }
        boolean dim=level.isNight()||level.isRaining();
        if(c.manual()){
            scan=0;
            if(!signal(level,ship,trip,f,dim))eye.clear();
            return;
        }
        var target=trip.mooring.sight();
        if(target!=null){
            double u=f.u(target.getX(),target.getZ()),v=f.v(target.getX(),target.getZ());
            if(target.side()*u>=8)eye.set(1,u,v,target.fishing()?66.35:65.04,dim,target.step());
            else eye.clear();
            scan=0;return;
        }
        // Reuse the small published island index once per second. A mark
        // in the route book alone is insufficient on older worlds: verify
        // the actual summit in a resident chunk, never request terrain.
        if(--scan<=0){
            scan=20;
            coast=SeaOutlook.nearest(f.x(),f.z(),94);
            if(coast!=null){
                var plan=SeaOutlookPlan.of(coast);
                int col=SeaOutlookPlan.column(0,0),y=SeaOutlookPlan.TOP;
                while(y>0&&plan.get(col,y)==SeaOutlookPlan.Tile.SKIP)y--;
                if(y==0)coast=null;
                else {
                    crest=new net.minecraft.core.BlockPos(coast.x(),Relief.SEA+y,coast.z());
                    stone=SeaOutlookPainter.block(plan.get(col,y));
                }
            }
        }
        if(coast!=null){
            double u=f.u(coast.x()+.5,coast.z()+.5),v=f.v(coast.x()+.5,coast.z()+.5);
            int range=level.isThundering()?73:dim?84:94;
            if(v>0&&u*u+v*v<=range*range){
                var chunk=level.getChunkSource().getChunkNow(coast.x()>>4,coast.z()>>4);
                if(chunk!=null&&chunk.getBlockState(crest).is(stone)){
                    eye.set(-coast.id(),u,v,crest.getY()+.5,dim,-1);return;
                }
            }
        }
        if(!signal(level,ship,trip,f,dim))eye.clear();
    }
    private final net.minecraft.core.BlockPos.MutableBlockPos probe=new net.minecraft.core.BlockPos.MutableBlockPos();
    private boolean signal(ServerLevel level,Windship ship,ShipRecord trip,ShipFrame f,boolean dim){
        var bar=Shoal.near(Mth.floor(f.x()),Mth.floor(f.z()),100);
        if(bar==null||trip.course.sail()==0||trip.mooring.visible()||trip.sounding.active()||
                trip.guardingCoast()||trip.assist.assigned()||watch.hand(3).busy||
                !(level.getEntity(trip.customer) instanceof ServerPlayer p)||!p.isAlive()||p.isSpectator()||
                !ship.aboard(p)||p.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)||
                p.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS)||
                !bar.visible(f,p.getX(),p.getZ(),level.getServer().getPlayerList().getViewDistance(),dim,level.isThundering()))
            return false;
        // The chart alone never justifies a signal. Require an exposed
        // column with three to five source blocks over a real solid bed.
        var c=level.getChunkSource().getChunkNow(bar.x>>4,bar.z>>4);
        var surface=net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE;
        if(c==null||!c.hasPrimedHeightmap(surface)||c.getHeight(surface,bar.x&15,bar.z&15)!=Relief.SEA)return false;
        for(int i=0;i<6;i++){
            var block=c.getBlockState(probe.set(bar.x,Relief.SEA-i,bar.z));
            if(block.is(net.minecraft.world.level.block.Blocks.WATER)&&block.getFluidState().isSource())continue;
            if(i<3||!block.canOcclude()||!block.getFluidState().isEmpty()||
                    !watch.showShoal(bar,trip.shoalsSeen,f,dim))return false;
            return true;
        }
        return false;
    }
    private void plan(ServerLevel level,Windship ship,ShipRecord trip,ShipFrame f){
        if(watch==null)watch=new ShipWatch();
        watch.parcels(ship.parcelMask());
        watch.clearVisitors();
        guest.avoid(watch);
        for(var p:NearbyPlayers.around(level,f.x(),f.z()))if(ship.aboard(p))
            watch.avoid(f.u(p.getX(),p.getZ()),f.v(p.getX(),p.getZ()));
        if(trip.training())watch.avoid(x[4],z[4]);
        for(int i=0;i<4;i++){
            var w=find(level,i);
            watch.hand(i).busy=w!=null&&w.busy();
        }
        var c=trip.course;
        double length=SailingLane.between(c.from(),c.to()).length();
        int port=length-c.progress()<=210?c.to():c.from();
        // The hull has already advanced. The rival and boarder are moved
        // after us, so their old feet belong to the previous ship frame.
        var raid=trip.raid;
        if(raid.underway()){
            var frame=previous==null?f:previous;
            var boat=raid.boat();var actor=raid.raider();
            boolean aboard=actor!=null&&actor.isAlive()&&actor.onWindship();
            watch.alarm.set(raid.side(),frame.u(boat.getX(),boat.getZ()),frame.v(boat.getX(),boat.getZ()),
                    aboard,aboard?frame.u(actor.getX(),actor.getZ()):0,aboard?frame.v(actor.getX(),actor.getZ()):0);
            if(aboard){
                watch.avoid(watch.alarm.u,watch.alarm.v);
                watch.alarm.spent=raid.fight().disarmed(trip.sailingTicks);
            }
        }else watch.alarm.set(0,0,0,false,0,0);
        watch.alarm.cover=trip.raidState==1&&Wayfarer.underHook(ship.alert());
        previous=f;
        watch.flank(trip.escort.side());
        lookout(level,ship,trip,f);
        watch.tick(trip.onDuty(),c.manual(),c.anchor(),trip.training()||trip.escort.active()||trip.raidState==1,level.isRaining(),
                level.isThundering(),port,c.sail(),c.progress(),length);
        // Changing posts can interrupt the initial look. Only a visible
        // pointing gesture counts. The moving course is already dirty.
        if(actors[3]!=null&&!actors[3].isRemoved())trip.shoalsSeen|=watch.pointedShoal();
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
        plan(level,ship,trip,f);
        for(int i=0;i<POSTS.length;i++){
            var mob=find(level,i);
            if(i==4&&!trip.training()){
                if(mob!=null)mob.discard();
                actors[i]=null;
                spar=null;
                x[i]=LX[i];z[i]=LZ[i];
                continue;
            }
            ServerPlayer partner=null;
            if(i==4){
                if(level.getEntity(trip.customer) instanceof ServerPlayer player&&player.isAlive()&&
                        !player.isSpectator()&&ship.aboard(player)&&prepare(level,trip,ship,f,player))partner=player;
                else if(mob==null)continue;
            }
            if(mob==null){
                mob=Wayfarer.create(level,POSTS[i],"deck/"+trip.id+"/"+i);
                ids[i]=mob.getUUID();
                mob.setNoAi(true);
                mob.setNoGravity(true);
                mob.noPhysics=true;
                mob.setInvulnerable(true);
                mob.moveTo(f.wx(x[i],z[i]),67,f.wz(x[i],z[i]),ship.getYRot(),0);
                mob.deckFoot(ship,x[i],z[i]);
                if(!level.addFreshEntity(mob))continue;
                actors[i]=mob;
            }
            if(i<4){
                mob.deckFoot(ship,x[i],z[i]);
                mob.setPos(f.wx(x[i],z[i]),67,f.wz(x[i],z[i]));
                mob.setDeltaMovement(Vec3.ZERO);
                if(!mob.busy())pose(mob,watch.hand(i),ship.getYRot());
                continue;
            }
            Wayfarer.Activity action=GUARD;
            if(partner!=null&&!mob.busy()){
                action=exchange(level,trip,partner,mob,f.u(partner.getX(),partner.getZ()),f.v(partner.getX(),partner.getZ()));
                x[i]=spar.floor.x;z[i]=spar.floor.z;
            }
            mob.deckFoot(ship,x[i],z[i]);
            mob.setPos(f.wx(x[i],z[i]),67,f.wz(x[i],z[i]));
            mob.setDeltaMovement(Vec3.ZERO);
            if(mob.busy())continue;
            float yaw=ship.getYRot()+(spar==null?0:spar.yaw);
            mob.setYRot(yaw);mob.setYBodyRot(yaw);mob.setYHeadRot(yaw);
            mob.setXRot(trip.windup>0?-12:action==OPENING?12:0);
            mob.setActivity(action);
        }
        guest.tick(level,ship,trip,x,z);
    }
}
