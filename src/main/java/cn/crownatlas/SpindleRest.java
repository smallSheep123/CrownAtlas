package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * The packet has to be at anchor before a passenger can use the bedroll.
 * A preview holds a short-lived ticket at one river bend. It never advances
 * the voyage, touches the purse, or overwrites the last real deck footprint.
 */
final class SpindleRest {
    private static final TicketType<UUID> WATER=TicketType.create("crownatlas_river_rest",UUID::compareTo,700);
    private static final int WARM=55,TIMEOUT=650;
    private SpindleRestPlan plan;
    private Vec3 bed;
    private ChunkPos ticket;
    private UUID hull;
    private long since;
    static Component msg(String key,Object...args){
        return Component.translatable("journey.crownatlas.riverRest."+key,args);
    }
    private static void note(ServerPlayer p,String key){
        p.displayClientMessage(msg(key),true);
    }
    static boolean atBed(Windship ship,double x,double z){
        var f=ship.frame();
        return BerthPassage.berth(f.u(x,z),f.v(x,z));
    }
    private static boolean safe(ServerPlayer p,ServerLevel l,Windship ship,LakeLaunch trip){
        var b=VoyageBook.get(l);
        var id=p.getUUID();
        return ship!=null&&!ship.isRemoved()&&ship.lake()&&!ship.wing()&&!ship.mooring()&&
                ship.getUUID().equals(trip.ship())&&trip.owns(id)&&trip.longReach()&&
                trip.state()==LakeLaunch.State.STOPPED&&!trip.locked()&&!trip.convoy()&&
                p.isAlive()&&p.level()==l&&!p.isPassenger()&&!p.isSleeping()&&!p.isSpectator()&&
                !p.hasDisconnected()&&p.onGround()&&!p.getAbilities().flying&&!p.isInWaterOrBubble()&&
                ship.aboard(p)&&atBed(ship,p.getX(),p.getZ())&&Math.abs(p.getY()-LakeCourse.DECK_Y)<.08&&
                !b.locked()&&b.contract(id)==null&&!b.escorts.active(id)&&!id.equals(b.packWork.helper());
    }
    private void release(ServerLevel l,Windship s){
        if(ticket!=null){
            l.getChunkSource().removeRegionTicket(WATER,ticket,3,hull);
            if(s!=null&&s.getUUID().equals(hull))s.riverResting(false);
        }
        ticket=null;plan=null;bed=null;hull=null;
    }
    void release(ServerLevel l){
        if(hull!=null)release(l,l.getEntity(hull) instanceof Windship s?s:null);
    }
    boolean busy(){return plan!=null;}
    void ask(ServerPlayer p,Windship ship,LakeLaunch trip){
        if(busy()||!p.isShiftKeyDown())return;
        var l=p.serverLevel();
        if(!BerthPassage.privateTrip(p)){note(p,"only");return;}
        if(!safe(p,l,ship,trip))return;
        if(!trip.remember(p.getUUID(),p.getX(),p.getY(),p.getZ()))return;
        var q=trip.restPlan(p.getUUID());
        if(q==null){note(p,"near");return;}
        if(ticket!=null)release(l,ship);
        plan=q;bed=p.position();since=l.getGameTime();hull=trip.ship();
        var a=q.pose();
        ticket=new ChunkPos(BlockPos.containing(a.x(),LakeCourse.DECK_Y,a.z()));
        l.getChunkSource().addRegionTicket(WATER,ticket,3,hull);
        ship.riverResting(true);
        note(p,"start");
    }
    void cancel(ServerPlayer p,Windship ship){
        if(plan==null||!plan.who().equals(p.getUUID())||!plan.ship().equals(ship.getUUID()))return;
        release(p.serverLevel(),ship);note(p,"cancel");
    }
    // Called before updating player footprints. A drifting or moving passenger
    // cancels the preview. No remote load can commit a trip on the wrong deck.
    void tick(ServerLevel l,ServerPlayer p,LakeLaunch trip,Windship ship){
        if(ticket==null)return;
        if(plan==null){
            if(l.getGameTime()-since>=Voyages.DECK_WAIT||!ship.aboard(p))release(l,ship);
            return;
        }
        var q=plan;var id=p.getUUID();
        long age=l.getGameTime()-since;
        if(age<0||age>TIMEOUT||!safe(p,l,ship,trip)||!BerthPassage.privateTrip(p)||
                !q.valid(trip,id)||p.position().distanceToSqr(bed)>.04){
            release(l,ship);note(p,age>TIMEOUT?"blocked":"cancel");return;
        }
        if(age<WARM)return;
        var end=q.pose();
        var at=BlockPos.containing(end.x(),LakeCourse.DECK_Y,end.z());
        if(!l.isPositionEntityTicking(at))return;
        var check=PassageClearance.physical(l,end.frame());
        if(check==PassageClearance.Status.UNLOADED)return;
        var foot=trip.restFoot(id,q);
        var b=VoyageBook.get(l);
        int skip=q.skipped();
        if(check!=PassageClearance.Status.CLEAR||foot==null||LakeFerry.waterTraffic(l,end.frame(),ship,p)||
                skip<=0||skip>96000||b.elapsed>Freight.LIMIT-skip||
                l.getDayTime()>Long.MAX_VALUE-skip||l.getGameTime()>Long.MAX_VALUE-b.elapsed-skip){
            release(l,ship);note(p,"blocked");return;
        }
        var box=p.getBoundingBox().move(foot.x()-p.getX(),foot.y()-p.getY(),foot.z()-p.getZ());
        float yaw=Mth.wrapDegrees(p.getYRot()+end.yaw()-trip.pose().yaw());
        if(!l.getWorldBorder().isWithinBounds(box)||!l.noCollision(p,box)||!trip.rest(id,q)){
            release(l,ship);note(p,"blocked");return;
        }
        b.advancePassage(l,skip);
        ship.riverResting(false);ship.presentLake(trip);
        p.setDeltaMovement(Vec3.ZERO);p.resetFallDistance();
        p.connection.teleport(foot.x(),foot.y(),foot.z(),yaw,p.getXRot());
        BerthWire.river(p,ship,q.bridge()<0,skip);
        // Keep the target loaded only until the normal player ticket replaces
        // it. Never retain tickets for multiple crossings.
        plan=null;bed=null;since=l.getGameTime();
    }
}
