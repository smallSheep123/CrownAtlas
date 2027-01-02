package cn.crownatlas;

import java.util.List;
import net.minecraft.world.entity.animal.horse.Horse;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Observe real bodies, never the steering requests. The enclosing ride
 * checks stable identities, continuous travel and the original 24 slots. */
final class AtlasSmokeWestYield {
    static final List<String> FRAMES=List.of("mount","party","empty","approach","open","cross","together")
            .stream().map(s->"regional_west_yield_"+s).toList();
    static final double OFFSET=.70;
    private final double[] before=new double[24];
    private int seen,stepped,crossed,returned,south;
    private double southMax,gap=10;
    private final int[] offset=new int[2];
    private final CoachMotion.Line road=CoachMotion.route(134,123);
    private static String fmt(double d){return String.format(java.util.Locale.ROOT,"%.4f",d);}

    void riding(boolean live,double north){
        check(north>.42&&north<.85,"did not ride into the oncoming file: "+north);
        offset[live?1:0]++;
    }
    void sample(Horse mount,RoadFighter[] men){
        for(int i=0;i<men.length;i++){
            var f=men[i];if(f==null||f.getX()<11415||f.getX()>11510)continue;
            double d=mount.getX()-f.getX();
            double z=road.at(134,11601.5-f.getX()).z();
            int bit=1<<i;
            if(i%6>=3){
                if(abs(d)<4){
                    south|=bit;
                    southMax=max(southMax,abs(f.getZ()-z-1.43));
                }
                continue;
            }
            double lane=z-f.getZ();
            if(d>20&&d<40&&lane>1.15&&lane<1.68){
                before[i]=lane;seen|=bit;
            }
            // An ordinary collision sidestep starts much later than this.
            if((seen&bit)!=0&&d>=3&&d<17&&lane-before[i]>.52)stepped|=bit;
            if(abs(d)<=1&&lane>1.94&&(stepped&bit)!=0){
                gap=min(gap,mount.getZ()-f.getZ());crossed|=bit;
            }
            if((crossed&bit)!=0&&d< -12&&abs(lane-before[i])<.21)returned|=bit;
        }
    }
    boolean reformed(){return Integer.bitCount(returned)>=4;}
    void verify(){
        log("RIDER_YIELD base="+offset[0]+" pass="+offset[1]+" seen="+Integer.bitCount(seen)+
                " early="+Integer.bitCount(stepped)+" clear="+Integer.bitCount(crossed)+
                " back="+Integer.bitCount(returned)+" copper="+Integer.bitCount(south)+
                " drift="+fmt(southMax)+" gap="+fmt(gap));
        check(offset[0]>=45&&offset[1]>=45&&reformed()&&Integer.bitCount(south)>=3&&
                southMax<.40&&gap>1.07&&gap<2.3,"no real opening or return");
    }
}
