package cn.crownatlas;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.MooringPass.*;
import static java.lang.Math.*;

/** One meeting per near hull. This controller survives neither a release nor an
 * unload. Only settled bits travel with the voyage and its silver balance. */
final class MooringRun {
    private record Cast(int entity,UUID target){}
    private static SimpleChannel network;
    private SeaEncounterRoute.Site site;
    private MooringTarget target;
    private Wayfarer sailor;
    private long retryAt;
    private int prepared;
    static void register(SimpleChannel wire){
        network=wire;
        wire.registerMessage(4,Cast.class,(m,b)->b.writeVarInt(m.entity).writeUUID(m.target),
                b->new Cast(b.readVarInt(),b.readUUID()),(m,s)->{
                    var ctx=s.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->receive(p,m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void request(MooringTarget target){network.sendToServer(new Cast(target.getId(),target.getUUID()));}
    private static void receive(ServerPlayer p,Cast m){
        if(!p.isAlive()||p.isSpectator()||!(p.level().getEntity(m.entity) instanceof MooringTarget t)
                ||t.isRemoved()||!m.target.equals(t.getUUID())||t.step()!=-1||t.yielding())return;
        var ship=t.source();
        if(ship==null||!ship.aboard(p))return;
        var book=VoyageBook.get(p.serverLevel());
        if(book.locked())return;
        ShipRecord v=book.find(ship.getUUID());
        if(v==null||!v.onDuty()||!v.owns(p)||v.mooring.target!=t||busy(v))return;
        var run=v.mooring;
        long now=p.serverLevel().getGameTime();
        if(now<run.retryAt||run.done(v)||!p.onGround()||p.isPassenger())return;
        run.retryAt=now+3;
        Cue cue=run.cue(p,ship,v);
        if(cue==Cue.CAST_LINE||cue==Cue.PREPARE_LINE){
            if(cue==Cue.PREPARE_LINE){run.prepared=36;t.step(-2);}
            else run.launch(p);
        }
    }
    private static boolean busy(ShipRecord v){
        return v.course.manual()||v.training()||v.escort.active()||v.line.occupied();
    }
    private boolean done(ShipRecord v){return (v.salvaged&(1<<site.index()))!=0;}
    private Cue cue(ServerPlayer p,Windship ship,ShipRecord v){
        var look=p.getLookAngle();
        var f=ship.frame();
        if(target.side()*f.u(target.getX(),target.getZ())<8)return Cue.DISTANT;
        return MooringPass.cue(f.v(target.getX(),target.getZ()),target.getX()-p.getX(),
                66-p.getEyeY(),target.getZ()-p.getZ(),look.x,look.y,look.z,
                onRail(ship.frame(),target.side(),p.getX(),p.getZ()));
    }
    private void launch(ServerPlayer p){
        prepared=0;
        target.step(0);
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND,true);
        target.playSound(net.minecraft.sounds.SoundEvents.FISHING_BOBBER_THROW,1F,.74F);
    }
    void dismiss(){
        if(sailor!=null)sailor.discard();
        if(target!=null)target.discard();
        sailor=null;target=null;site=null;prepared=0;retryAt=0;
    }
    boolean visible(){return target!=null&&!target.isRemoved();}
    MooringTarget sight(){return visible()&&!target.yielding()&&!target.safe()?target:null;}
    boolean clear(VesselCourse next){
        return !visible()||MooringPass.clear(next,target.getX(),target.getZ());
    }
    private static boolean water(ServerLevel level,double px,double pz,boolean fishing){
        int d=fishing?3:2,x0=Mth.floor(px)-d,z0=Mth.floor(pz)-d,x1=x0+2*d,z1=z0+2*d;
        var b=new BlockPos.MutableBlockPos();
        // Read only resident columns on both sides of a chunk seam.
        for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++){
            var chunk=level.getChunkSource().getChunkNow(cx,cz);
            if(chunk==null||!level.isPositionEntityTicking(b.set(cx*16,63,cz*16)))return false;
            for(int x=max(x0,cx*16);x<=min(x1,cx*16+15);x++)
                for(int z=max(z0,cz*16);z<=min(z1,cz*16+15);z++){
                    if(!chunk.getBlockState(b.set(x,63,z)).is(net.minecraft.world.level.block.Blocks.WATER)||
                            !chunk.getFluidState(b).isSource())return false;
                    for(int y=64;y<=(fishing?68:66);y++)if(!chunk.getBlockState(b.setY(y)).isAir())return false;
                }
        }
        return true;
    }
    private boolean open(ServerLevel level,Windship hull,ShipRecord v,SeaEncounterRoute.Site mark){
        if(!arrival(mark,v.course)||v.escort.active())return false;
        boolean fishing=MooringPass.fishing(v.run,mark.index());
        if(!water(level,mark.x(),mark.z(),fishing))return false;
        var body=new MooringTarget(Voyages.MARK.get(),level);
        body.place(hull,mark,fishing);
        if(!level.addFreshEntity(body))return false;
        target=body;site=mark;
        if(fishing){
            String key="deck/adrift/"+v.id+"/"+v.run+"/"+mark.index();
            if(level.getEntity(Wayfarer.stableId(level,key))!=null){dismiss();return false;}
            var actor=Wayfarer.create(level,Wayfarer.Role.NETTER,key);
            actor.noPhysics=true;
            actor.setNoGravity(true);actor.setNoAi(true);actor.setInvulnerable(true);
            var f=ShipFrame.of(mark.x(),mark.z(),mark.yaw());
            actor.moveTo(f.wx(0,-.58),64.90,f.wz(0,-.58),mark.yaw(),0);
            if(!level.addFreshEntity(actor)){dismiss();return false;}
            sailor=actor;
            if(!actor.startRiding(target,true)){dismiss();return false;}
        }
        return true;
    }
    private void signal(Windship ship){
        if(sailor==null)return;
        sailor.setDeltaMovement(Vec3.ZERO);
        double dx=ship.getX()-sailor.getX(),dz=ship.getZ()-sailor.getZ();
        boolean away=target.safe()||target.yielding();
        float heading=away?target.getYRot():(float)toDegrees(atan2(-dx,dz));
        float yaw=Mth.approachDegrees(sailor.getYRot(),heading,12);
        sailor.setYRot(yaw);sailor.setYBodyRot(yaw);sailor.setYHeadRot(yaw);
        sailor.setXRot(away?9:(float)-toDegrees(atan2(1.6,hypot(dx,dz))));
        sailor.setActivity(away?Wayfarer.Activity.HELM:
                target.step()>=0?Wayfarer.Activity.WORK:Wayfarer.Activity.GUARD);
        if(!away&&sailor.tickCount%33==4)sailor.swing(net.minecraft.world.InteractionHand.MAIN_HAND,true);
    }
    void tick(ServerLevel level,Windship ship,ShipRecord v,VoyageBook book){
        SeaEncounterRoute.Site mark=v.onDuty()?at(v.course):null;
        if(!v.onDuty()||mark==null&&target==null||!(level.getEntity(v.customer) instanceof ServerPlayer p)||!ship.aboard(p)||
                !p.isAlive()||p.isSpectator()||v.escort.active()){
            if(target!=null)dismiss();
            return;
        }
        if(target!=null&&(mark!=site&&target.distanceToSqr(ship)>60*60||target.isRemoved()||
                sailor!=null&&(sailor.isRemoved()||sailor.getVehicle()!=target)||
                target.source()!=ship||target.distanceToSqr(ship)>96*96||
                !level.isPositionEntityTicking(target.blockPosition())))dismiss();
        if(target==null){
            if(mark==null||(v.salvaged&(1<<mark.index()))!=0||level.getGameTime()<retryAt)return;
            if(!open(level,ship,v,mark)){retryAt=level.getGameTime()+8;return;}
        }
        var shift=avoid(v.course,ship.previous(1),target.getX(),target.getZ(),target.side(),
                (x,z)->water(level,x,z,target.fishing()));
        if(shift!=null){target.shift(shift);prepared=0;}
        signal(ship);
        if(target.yielding())return;
        if(mark!=site){if(!target.safe())target.step(-1);prepared=0;return;}
        if(done(v)||target.step()==-1)return;
        if(busy(v)){target.step(-1);prepared=0;return;}
        if(target.armed()){
            if(--prepared<=0||!onRail(ship.frame(),target.side(),p.getX(),p.getZ())||
                    site.along()-v.course.progress()<-SeaEncounterRoute.WINDOW){
                target.step(-1);return;
            }
            if(cue(p,ship,v)==Cue.CAST_LINE&&p.onGround()&&!p.isPassenger())launch(p);
            return;
        }
        if(target.distanceToSqr(ship)>46*46){target.step(-1);return;}
        int age=target.step()+1;
        target.step(age);
        if(age==MooringTarget.CAST)target.playSound(net.minecraft.sounds.SoundEvents.FISHING_BOBBER_SPLASH,1F,.9F);
        if(age<MooringTarget.FINISH)return;
        // Advance the voyage and the account together. Replaying a cast, a
        // save/reload or a manual turn back to this site cannot pay twice.
        var pay=book.recover(v,p.getUUID(),site);
        if(pay==VoyageBook.LinePay.REJECTED){dismiss();return;}
        String key=pay==VoyageBook.LinePay.FULL?"full":target.fishing()?"saved":"salvaged";
        p.displayClientMessage(Component.translatable("journey.crownatlas.rope."+key),true);
        Voyages.workerUpdate(p,ship,v,book);
        if(!target.fishing())dismiss();
    }
}
