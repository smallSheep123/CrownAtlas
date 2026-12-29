package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import static cn.crownatlas.Wayfarer.Activity.*;

/** A short branch off the existing harbour tally walk. This never enters
 * the steps at -23 or the passenger file centred on v=200. */
final class ShoreHaul {
    final int port;
    private final StreetLifeRoutes.Stop yard,shore;
    final ShoreShift shift=new ShoreShift();
    private boolean working;

    static ShoreHaul forRoute(StreetLifeRoutes.Route route){
        if(route.role()!=Wayfarer.Role.FOREMAN)return null;
        for(int port=4;port<=8;port++)if(route.id().equals("harbour/"+port))return new ShoreHaul(port);
        return null;
    }
    private ShoreHaul(int port){
        this.port=port;
        var h=HarbourPlan.ALL[port];
        yard=new StreetLifeRoutes.Stop(h.x(-28,202),66,h.z(-28,202),0,90*h.ux);
        shore=new StreetLifeRoutes.Stop(h.x(-24,202),66,h.z(-24,202),0,-90*h.ux);
    }
    private void observe(ServerLevel level){
        var book=VoyageBook.get(level);
        for(var customer:level.players()){
            var trip=book.contract(customer.getUUID());
            if(trip==null||!trip.docked()||trip.port()!=port||
                    trip.job!=ShipRecord.Job.HAND&&trip.job!=ShipRecord.Job.CAPTAIN)continue;
            if(!(level.getEntity(trip.id) instanceof Windship ship)||ship.isRemoved()||ship.cargo()!=trip.load)continue;
            shift.see(trip.id,trip.run,trip.stage==ShipRecord.Stage.ARRIVAL,trip.load,trip.delivered);
            return;
        }
        shift.gone();
    }
    boolean needed(ServerLevel level,Wayfarer mob){
        observe(level);
        if(!shift.active()){
            working=false;
            mob.setHauling(false);
        }
        return shift.active();
    }
    void advance(ServerLevel level,Wayfarer mob,StreetLifeGround gait){
        if(!working){working=true;gait.stop(mob);}
        var stop=shift.rail()?shore:yard;
        var target=new BlockPos(stop.x(),stop.y(),stop.z());
        double x=stop.x()+.5,z=stop.z()+.5;
        mob.setHauling(shift.carrying);
        if(!level.isPositionEntityTicking(target)||
                !safe(level,x,z)||blocked(level,mob,x,z)){
            gait.stop(mob);
            mob.setActivity(IDLE);
            return;
        }
        if(Math.hypot(x-mob.getX(),z-mob.getZ())>.35||!mob.onGround()){
            if(!gait.advance(level,mob,stop,false))gait.stop(mob);
            return;
        }
        gait.stop(mob);
        shift.stood();
        mob.setHauling(shift.carrying);
        mob.setActivity(WORK);
        float yaw=Mth.approachDegrees(mob.getYRot(),stop.facing(),16);
        mob.setYRot(yaw);mob.setYHeadRot(yaw);mob.setYBodyRot(yaw);
    }
    private static boolean safe(ServerLevel level,double x,double z){
        var foot=StreetLifeGround.footing(level,x,66,z);
        return foot!=null&&Math.abs(foot.y-66)<.01;
    }
    private static boolean blocked(ServerLevel level,Wayfarer mob,double x,double z){
        // Wait in the working lane rather than sidestepping onto a stair.
        double dx=x-mob.getX(),dz=z-mob.getZ();
        for(var p:level.players())if(!p.isSpectator()&&Math.abs(p.getY()-66)<1.8){
            double a=p.getX()-mob.getX(),b=p.getZ()-mob.getZ();
            double t=Mth.clamp((a*dx+b*dz)/Math.max(.01,dx*dx+dz*dz),0,1);
            if(t>0&&Math.hypot(a-t*dx,b-t*dz)<.95)return true;
        }
        return false;
    }
}
