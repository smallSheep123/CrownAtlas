package cn.crownatlas;

import static cn.crownatlas.RiverDuel.LANE;
import static java.lang.Math.*;
import net.minecraft.world.phys.Vec3;

/** Test steering only. Used by the live camera and by its offline aim check. */
final class AtlasSmokeRiverAim {
    private AtlasSmokeRiverAim(){}
    private static Vec3 spot(int tick){
        var f=SouthConvoy.wing(tick,LANE).frame();
        return new Vec3(f.wx(-WingBowman.U,WingBowman.V),LakeCourse.DECK_Y+1.02,f.wz(-WingBowman.U,WingBowman.V));
    }
    /** A full draw launches at 3 blocks/tick. Aim in relative deck space:
     * both hulls keep moving together, even between a packet and the next
     * game tick. The target advances once between vanilla collision sweeps. */
    static Vec3 lead(int tick,Vec3 eye){
        double ticks=spot(tick).distanceTo(eye)/2.95;
        double lead=max(0,ticks-.5);
        int n=tick+(int)floor(lead);
        var intercept=spot(n).lerp(spot(n+1),lead-floor(lead));
        return intercept.subtract(eye).add(0,.1+.025*ticks*(ticks-1),0);
    }
}
