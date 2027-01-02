package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** One moving opening in the file nearest a mounted traveller. No changes
 * to the timetable, roster or remote path. The normal walk controller still
 * chooses the actual next step and avoids nearby people. */
final class WestYield {
    // The carriage line has a clear shoulder on both sides here. Fade
    // out before the bridge rail at the east end or either turn to camp.
    static final int WEST=11400,EAST=11524;
    private static final double SHOULDER=2.43;
    private static final CoachMotion.Line LINE=CoachMotion.route(134,123);
    private final Vec3 rider;
    private final double bank,reach,direction;
    private final boolean party;
    private WestYield(Vec3 rider,double offset,double heading,boolean party){
        this.rider=rider;
        bank=signum(offset);
        reach=ramp((abs(offset)-.20)/.28);
        direction=signum(heading);
        this.party=party;
    }
    private static double ramp(double t){return max(0,min(1,t));}
    static double centre(double x){
        // X is monotone along the entire pass. Correct for the small
        // difference between westward distance and road arclength.
        double s=LINE.stop(134).x()-x;
        return LINE.at(134,s+LINE.at(134,s).x()-x).z();
    }
    static WestYield meet(WestCampaign c,ServerPlayer p){
        if(c.phase()!=WestCampaign.Phase.MARCH||c.plan()!=WestRoute.Plan.PASS||c.guide()!=null||
                !(p.getVehicle() instanceof Horse h)||!h.isAlive()||h.getControllingPassenger()!=p||
                !h.isSaddled()||h.isInWaterOrBubble())return null;
        return passing(h.position(),-sin(toRadians(h.getYRot())),VoyageBook.get(p.serverLevel()).march.free.present()>0);
    }
    static WestYield passing(Vec3 at,double heading,boolean party){
        if(at.x<WEST||at.x>EAST||abs(heading)<.75)return null;
        double offset=at.z-centre(at.x);
        if(abs(offset)<=.20||abs(offset)>1.22)return null;
        return new WestYield(at,offset,heading,party);
    }
    Vec3 aim(int i,Vec3 feet,Vec3 goal){
        if((SandFront.side(i)==1)!=(bank<0)||goal.x<=WEST||goal.x>=EAST)return goal;
        double along=direction*(feet.x-rider.x);
        // Start early enough for a head-on meeting. Leave the opening
        // longer behind a horse with accompanying infantry.
        double tail=party?22:3;
        if(along>=19||along<=-tail-10||abs(feet.y-rider.y)>2+.21*abs(along))return goal;
        double centre=centre(goal.x);
        double normal=bank*(goal.z-centre);
        if(normal<1||normal>=SHOULDER)return goal;
        double room=min(ramp((goal.x-WEST)/6),ramp((EAST-goal.x)/6));
        double approach=min(ramp((19-along)/11),ramp((along+tail+10)/10));
        return goal.add(0,0,bank*(SHOULDER-normal)*reach*room*approach);
    }
    Vec3 step(ServerLevel level,int i,Vec3 feet,Vec3 goal){
        var target=aim(i,feet,goal);
        if(target==goal)return goal;
        var floor=StreetLifeGround.footing(level,target.x,feet.y,target.z);
        if(floor==null||abs(floor.y-feet.y)>.601||
                !level.isPositionEntityTicking(BlockPos.containing(floor)))return goal;
        return floor;
    }
}
