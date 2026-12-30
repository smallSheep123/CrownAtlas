package cn.crownatlas;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** The westbound apothecary knows the covered rest above the public road.
 * Keep a second, measured clock for the out-and-back. The main-road clock
 * stays at the fork until the same walker has come down the ramp. */
final class RidgePause {
    static final int WALKER=5;
    private static final PilgrimWay ROAD=PilgrimWay.reed();
    static final int FORK=fork();
    static final PilgrimWay SPUR=survey();
    static final double END=SPUR.period()-PilgrimWay.WAIT;
    private static final double PACE=PilgrimWay.pace(WALKER);
    private double metres;

    private static int fork(){
        int nearest=1;
        var entrance=new PilgrimWay.Point(1593.5,41.5);
        for(int i=2;i<ROAD.last();i++)
            if(ROAD.point(i).distance(entrance)<ROAD.point(nearest).distance(entrance))nearest=i;
        return nearest;
    }
    private static PilgrimWay survey(){
        var path=new ArrayList<PilgrimWay.Point>();
        path.add(ROAD.point(FORK));
        for(int z:new int[]{41,46,51,56,61})PilgrimWay.trace(path,1593,z);
        // Clear the lintel before turning onto the runner. Leave the
        // centre of the outlook for the resident at (1593.5,66.5).
        PilgrimWay.trace(path,1593.6,62.5);
        PilgrimWay.trace(path,1595,64);
        PilgrimWay.trace(path,1595,65);
        return new PilgrimWay(path,-1,0);
    }

    static boolean candidate(int index,int next,boolean east,double x,double z){
        var fork=SPUR.point(0);
        return index==WALKER&&!east&&next==FORK&&hypot(x-fork.x(),z-fork.z())<.75;
    }
    private static boolean occupied(ServerLevel level){
        // A resident halfway up or down has priority. Once admitted, the
        // apothecary has the single track while the resident waits at an end.
        return !level.getEntitiesOfClass(Wayfarer.class,new AABB(1592,131,39.8,1596,140,64),
                        w->w.identity().equals("ridge_traveller")&&w.isAlive()).isEmpty();
    }
    static RidgePause enter(ServerLevel level,StreetLifeGround gait,Wayfarer mob){
        if(!level.isRainingAt(mob.blockPosition().above()))return null;
        var mat=SPUR.point(SPUR.last());
        if(!level.isPositionEntityTicking(BlockPos.containing(mat.x(),137,mat.z())))return null;
        var feet=gait.probe(level,mat.x(),137,mat.z());
        if(feet==null||abs(feet.y-137)>.2||level.canSeeSky(BlockPos.containing(feet).above())||occupied(level))
            return null;
        for(var p:NearbyPlayers.around(level,feet.x,feet.z))if(!p.isSpectator()&&p.distanceToSqr(feet)<1.2)return null;
        gait.stop(mob);
        return new RidgePause(0);
    }
    RidgePause(double distance){metres=distance;}
    void save(CompoundTag tag){tag.putDouble("ridge",metres);}
    static RidgePause load(CompoundTag tag,double phase,Vec3 p){
        if(!tag.contains("ridge",Tag.TAG_DOUBLE)||
                abs(phase-ROAD.phase(ROAD.at(FORK),false))>.0001)return null;
        double d=tag.getDouble("ridge");
        if(!(d>=0&&d<END))return null;
        var at=SPUR.locate(d);
        return hypot(at.x()-p.x,at.z()-p.z)<1.25&&abs(expectedY(p.z)-p.y)<1.3?
                new RidgePause(d):null;
    }
    // Only a seed for probing the actual collision surface after a long
    // absence. Never a spawn height, movement command or forced chunk load.
    static double expectedY(double z){
        if(z<41)return 132.25;
        if(z<47)return 132.5;
        if(z<51)return 133;
        return min(137,133+(z-51)*.38);
    }
    double remaining(){return (END-metres)/PACE;}
    PilgrimWay.Place at(){return SPUR.locate(metres);}
    RidgePause later(long ticks){
        double d=metres+ticks*PACE;
        return d>=END?null:new RidgePause(d);
    }

    /** Stay on the measured leg. Touch each bend before changing direction;
     * the through-road's free sidestep is wider than this stair. */
    boolean advance(double x,double z,boolean wet){
        var here=at();
        if(here.pause()>0){
            double spent=PilgrimWay.WAIT-here.pause();
            if(!wet&&spent>=45*PACE)metres=SPUR.length()+PilgrimWay.WAIT+.00001;
            else metres+=PACE;
        }else{
            int next=here.next();
            var point=SPUR.point(next);
            if(hypot(point.x()-x,point.z()-z)<.28){
                if(next==0)return false;
                metres=SPUR.phase(SPUR.at(next),here.east())+.00001;
            }else{
                double d=SPUR.project(next,here.east(),x,z);
                double a=SPUR.at(here.east()?next-1:next+1);
                double b=SPUR.at(next);
                metres=SPUR.phase(Mth.clamp(d,min(a,b)+.00001,max(a,b)-.00001),here.east());
            }
        }
        return true;
    }

    boolean tick(ServerLevel level,Wayfarer mob,StreetLifeGround gait){
        boolean dry=!level.canSeeSky(mob.blockPosition().above());
        if(!advance(mob.getX(),mob.getZ(),dry&&level.isRaining())){
            gait.stop(mob);
            return false;
        }
        var here=at();
        if(here.pause()>0){
            gait.stop(mob);
            var activity=activity(here.pause(),dry);
            float yaw=Mth.approachDegrees(mob.getYRot(),activity==WORK?113:166,10);
            mob.setYRot(yaw);mob.setYBodyRot(yaw);mob.setYHeadRot(yaw);
            mob.setActivity(activity);
            return true;
        }
        if(!gait.onSteps(level,mob,SPUR.point(here.next()))){
            gait.stop(mob);
            mob.setActivity(IDLE);
        }
        return true;
    }
    static Wayfarer.Activity activity(double pause,boolean dry){
        double spent=(PilgrimWay.WAIT-pause)/PACE;
        return !dry?IDLE:spent<67||spent>235&&spent<295?WORK:SHELTER;
    }
}
