package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;

/**
 * The only compressed passage is a voluntary, on-board, private world trip.
 * Keep the existing manifest, ship, passenger and position untouched until
 * the pilot AND the actual destination water are ready. A save during that
 * interval is an ordinary voyage. There is no player-supplied destination.
 */
final class BerthPassage {
    private static final TicketType<UUID> WATER=TicketType.create("crownatlas_berth",UUID::compareTo,680);
    private static final int HOLD=48,MAX_WAIT=620;
    private ShipRecord vessel;
    private long run,started,landed,departureClock;
    private UUID passenger;
    private PassengerPlan.Cursor preview;
    private VesselCourse start;
    private double u,v;
    private ChunkPos landing,mark;
    private int readyWait;

    static Component text(String key,Object...args){
        return Component.translatable("journey.crownatlas.berth."+key,args);
    }
    static boolean berth(double x,double z){
        return x>=-3.2&&x<=-2.0&&z>=-7.7&&z<=-5.6;
    }
    static boolean privateTrip(ServerPlayer p){
        var s=p.serverLevel().getServer();
        return PassengerPlan.solo(s.isDedicatedServer(),s.isSingleplayer(),s.isPublished(),s.getPlayerCount(),
                s.isSingleplayerOwner(p.getGameProfile()),p.serverLevel()==s.overworld());
    }
    private static boolean isPassenger(ServerPlayer p,Windship ship,ShipRecord a){
        return a.onDuty()&&a.job==ShipRecord.Job.PASSAGE&&a.owns(p)&&ship.aboard(p)&&
                p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&!p.isSpectator()&&!p.getAbilities().flying&&
                !p.isInWaterOrBubble()&&!p.isSleeping()&&abs(p.getY()-SailingLane.DECK_Y)<.08&&
                !a.course.manual()&&!a.course.anchor()&&a.course.sail()>0&&!a.protection&&!a.heldApproach()&&
                !a.raid.underway()&&a.raidState!=1&&!a.escort.active()&&!a.training()&&!a.assist.assigned()&&
                !a.line.occupied()&&a.clearance==PassageClearance.Status.CLEAR&&a.wait==0;
    }
    private static boolean risk(VoyageBook book,ShipRecord a){
        return a.raidState==0&&RaidRun.draw(a,book.completed(a.customer),
                OffingCourse.station(a.course.from(),a.course.to()))!=0;
    }
    static boolean alert(ShipRecord a,VoyageBook book){
        return a.onDuty()&&a.job==ShipRecord.Job.PASSAGE&&
                (a.raidState==1||PassengerPlan.warning(a.course)&&risk(book,a));
    }
    long choices(ServerPlayer p,Windship ship,ShipRecord a,VoyageBook book){
        if(vessel==a)return preview!=null?WAKE.bit():0;
        if(vessel!=null||!isPassenger(p,ship,a)||!privateTrip(p)||a.course.progress()<25||a.remaining()<90)return 0;
        var f=ship.frame();
        if(!berth(f.u(p.getX(),p.getZ()),f.v(p.getX(),p.getZ())))return 0;
        return PassengerPlan.begin(a.course,false,risk(book,a))==null?0:REST_PORT.bit()|REST_EVENT.bit();
    }
    String request(ServerPlayer p,Windship ship,ShipRecord a,VoyageBook book,SailOrder order){
        if(order==WAKE){
            if(a!=vessel||preview==null||!p.getUUID().equals(passenger))return "berth.busy";
            release(p.serverLevel());
            return null;
        }
        if(!privateTrip(p))return "berth.shared";
        if((choices(p,ship,a,book)&order.bit())==0)return "berth.where";
        var plan=PassengerPlan.begin(a.course,order==REST_EVENT,risk(book,a));
        if(plan==null)return "berth.close";
        var f=ship.frame();
        u=f.u(p.getX(),p.getZ());v=f.v(p.getX(),p.getZ());
        start=a.course;started=p.serverLevel().getGameTime();departureClock=a.sailingTicks;
        vessel=a;passenger=p.getUUID();run=a.run;preview=plan;
        return null;
    }
    private void release(ServerLevel l){
        if(landing!=null)l.getChunkSource().removeRegionTicket(WATER,landing,3,vessel.id);
        if(mark!=null)l.getChunkSource().removeRegionTicket(WATER,mark,3,vessel.id);
        if(preview!=null)preview.cancel();
        landing=mark=null;preview=null;passenger=null;vessel=null;start=null;readyWait=0;
    }
    void disconnect(ServerPlayer p){
        if(p.getUUID().equals(passenger))release(p.serverLevel());
    }
    void validate(ServerLevel l){
        if(vessel!=null&&(!vessel.onDuty()&&!(preview==null&&vessel.stage==ShipRecord.Stage.ARRIVAL)||
                preview==null&&l.getGameTime()-landed>Voyages.DECK_WAIT||
                vessel.run!=run||!passenger.equals(vessel.customer)||
                !(l.getEntity(passenger) instanceof ServerPlayer p)||!privateTrip(p)||!p.isAlive()||
                !(l.getEntity(vessel.id) instanceof Windship)))release(l);
    }
    void seen(ServerPlayer p,UUID ship,long run){
        if(vessel!=null&&preview==null&&vessel.id.equals(ship)&&this.run==run&&
                p.getUUID().equals(passenger)&&p.serverLevel().getEntity(ship) instanceof Windship hull&&
                hull.aboard(p))release(p.serverLevel());
    }
    private void cancelled(ServerPlayer p,ShipRecord a,VoyageBook book,Windship ship,String reason){
        release(p.serverLevel());
        a.revision++;
        book.setDirty();
        p.displayClientMessage(text(reason),true);
        Voyages.workerUpdate(p,ship,a,book);
    }
    private void warm(ServerLevel l,PassengerPlan.Trip trip){
        var end=trip.end();
        landing=new ChunkPos(BlockPos.containing(end.x(),67,end.z()));
        l.getChunkSource().addRegionTicket(WATER,landing,3,vessel.id);
        if(trip.site()>=0){
            var s=SeaEncounterRoute.sites(end.from(),end.to()).get(trip.site());
            mark=new ChunkPos(BlockPos.containing(s.x(),64,s.z()));
            l.getChunkSource().addRegionTicket(WATER,mark,3,vessel.id);
        }
    }
    private boolean ready(ServerLevel l,PassengerPlan.Trip trip){
        var end=trip.end();
        if(!l.isPositionEntityTicking(BlockPos.containing(end.x(),67,end.z())))return false;
        if(end.arrived()){
            var gate=SeaBerth.gate(end.to());
            if(!l.isPositionEntityTicking(gate)||!l.getBlockState(gate).is(Blocks.SPRUCE_FENCE_GATE))return false;
        }
        if(trip.site()>=0){
            var s=SeaEncounterRoute.sites(end.from(),end.to()).get(trip.site());
            if(!MooringRun.water(l,s.x(),s.z(),MooringPass.fishing(run,trip.site())))return false;
        }
        return true;
    }
    /** As in ordinary sailing, even the ticks spent waiting for chunks
     * count as time aboard. A cancellation never rewinds that time. */
    private boolean holding(ShipRecord a,VoyageBook book){
        a.sailingTicks++;
        book.setDirty();
        return true;
    }
    /** True suppresses the ordinary sail() on this very tick, including the
     * commit tick. On the following frames resume only once the local player
     * sees a real collision strip, not merely the loaded sky over the sea. */
    boolean tick(ServerLevel l,Windship ship,ShipRecord a,VoyageBook book){
        if(vessel!=a)return false;
        if(!(l.getEntity(passenger) instanceof ServerPlayer p)||!privateTrip(p)){
            release(l);return false;
        }
        if(preview==null){
            if(++readyWait>Voyages.DECK_WAIT||!ship.aboard(p)){release(l);return false;}
            return holding(a,book);
        }
        var f=ship.frame();
        long time=l.getGameTime()-started;
        if(!start.equals(a.course)||time<0||time>MAX_WAIT||!isPassenger(p,ship,a)||
                time>6&&hypot(f.u(p.getX(),p.getZ())-u,f.v(p.getX(),p.getZ())-v)>1.55){
            cancelled(p,a,book,ship,time>MAX_WAIT?"tight":"stop");return false;
        }
        if(!preview.advance(768))return holding(a,book);
        var trip=preview.result();
        long held=a.sailingTicks-departureClock;
        if(trip==null||held<0||trip.elapsed()<=held+1){
            cancelled(p,a,book,ship,"close");return false;
        }
        if(landing==null)warm(l,trip);
        if(time<HOLD||!ready(l,trip))return holding(a,book);
        var end=trip.end();
        var clearance=PassageClearance.test(l,end);
        if(clearance==PassageClearance.Status.UNLOADED)return holding(a,book);
        var frame=ShipFrame.of(end.x(),end.z(),end.yaw());
        double x=frame.wx(u,v),z=frame.wz(u,v);
        var box=p.getBoundingBox().move(x-p.getX(),SailingLane.DECK_Y-p.getY(),z-p.getZ());
        if(clearance!=PassageClearance.Status.CLEAR||book.occupied(end.to(),a)||
                !l.getWorldBorder().isWithinBounds(box)||!l.noCollision(p,box)||
                a.sailingTicks>Long.MAX_VALUE/2-trip.elapsed()||
                book.elapsed>Freight.LIMIT-trip.elapsed()||l.getDayTime()>Long.MAX_VALUE-trip.elapsed()){
            cancelled(p,a,book,ship,"clear");return false;
        }
        // Requests can arrive before or after the level tick. Count actual
        // calls to holding(), plus this commit tick, so splitting a voyage
        // can never make the same pilot complete the lane a tick quicker.
        int skipped=trip.elapsed()-(int)held-1;
        book.advancePassage(l,skipped);
        a.sailingTicks+=skipped+1L;
        a.mooring.dismiss();a.fairway.dismiss();a.sounding.clear();
        a.moved(end);
        a.revision++;
        if(end.arrived()){
            a.stage=ShipRecord.Stage.ARRIVAL;a.stopDrill();a.idle=0;
        }
        float yaw=Mth.wrapDegrees(p.getYRot()+end.yaw()-start.yaw());
        ship.present(end,a.load,a.docked(),false,book.hold(a));
        p.setDeltaMovement(Vec3.ZERO);p.resetFallDistance();
        p.connection.teleport(x,SailingLane.DECK_Y,z,yaw,p.getXRot());
        // Retain the short water ticket across the client handoff, including
        // mooring. The old chunk can stop ticking before an ordinary lerp.
        BerthWire.wake(p,ship,a,trip.stop(),trip.elapsed());
        preview=null;landed=l.getGameTime();
        Voyages.workerUpdate(p,ship,a,book);
        return true;
    }
}
