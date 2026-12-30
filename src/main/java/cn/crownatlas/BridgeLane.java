package cn.crownatlas;

import static java.lang.Math.*;

/** The western trestles are a single file for loaded animals. A yielding
 * pedestrian can stand between two piles even if a full bypass is unsafe.
 * Distances are relative to the handler's direction, never to the camera. */
final class BridgeLane {
    private BridgeLane(){}
    static final int ATTEMPTS=48;
    static final double TRAIN=PackRoad.LAG*PackRoad.STRIDE;
    static boolean inside(double x,double z){return x>405&&x<608&&z>12&&z<69;}
    static double along(PackRoad.Mark a,double x,double z){return (x-a.x())*a.dx()+(z-a.z())*a.dz();}
    static double across(PackRoad.Mark a,double x,double z){return (z-a.z())*a.dx()-(x-a.x())*a.dz();}
    static boolean follows(double along){return along<=-TRAIN+.35&&along>=-TRAIN-13.0;}
    static boolean meets(double along){return along> -TRAIN-1.8&&along<10.5;}
    static double speed(double gap){
        // Vanilla ground friction carries the last few centimetres.
        if(gap<=1.31)return 0;
        return clamp(PackRoad.STRIDE+.053*(gap-2.42),.015,.107);
    }
    // With the road MoveControl, Mob#setSpeed scales both the forward
    // input and the ground acceleration. Speed varies quadratically with
    // the modifier. Work in metres/tick up to the actual hand-off.
    private static final double GROUND=.26*.26*.98/(1-.546);
    static double modifier(double speed,double remaining){
        return sqrt(min(speed,remaining*.335)/GROUND);
    }
    static double normal(double modifier){
        return modifier*modifier*GROUND;
    }
    private static double clamp(double x,double lo,double hi){return max(lo,min(hi,x));}

    record Bay(double x,double z,double edgeX,double edgeZ){}
    static Bay bay(int phase,double distance,double side,int attempt){
        double offset=attempt/2*.27;
        // The traveller takes the next opening if there is time, otherwise
        // backs up a step or two, staying on the lane up to the opening.
        double start=max(1.85,distance-clamp(distance-5,0,2.26));
        var a=PackRoad.at(PackRoad.cycle(phase+round((start+offset)/PackRoad.STRIDE)),0,0).guide();
        double flank=(side<0?-1:1)*((attempt&1)==0?1:-1);
        // Vanilla boxes are axis-aligned. The clearance is larger on a
        // diagonal. Include the pannier buffer used by PackTrain.occupied.
        double width=flank*(1.12*(abs(a.dx())+abs(a.dz()))+.154);
        return new Bay(a.x(),a.z(),a.x()-width*a.dz(),a.z()+width*a.dx());
    }
    static boolean conflict(Bay a,Bay b){
        return b!=null&&(hypot(a.x-b.x,a.z-b.z)<1.29||hypot(a.edgeX-b.edgeX,a.edgeZ-b.edgeZ)<1.25);
    }
}
