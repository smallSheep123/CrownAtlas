package cn.crownatlas;

/** Signed shoulder choice for an oncoming player. A late scan plus a
 * slow traveller turning and clearing both bodies costs about one second.
 * Standing bystanders keep the existing short 2.35 m personal space. */
final class RoadPassing {
    static final double LOOK=12;
    private RoadPassing(){}
    static int sides(int passing){
        return Math.abs(passing)<2?2:1;
    }
    static int choose(double ahead,double side,double incoming){
        if(ahead<=.02||Math.abs(side)>=.90||ahead>=Math.min(LOOK,2.35+20*Math.max(0,incoming)))return 0;
        // Reserve the farther shoulder. Only permit the other side when
        // even the first metre of lateral travel leaves room for both.
        return (side>0?-1:1)*(Math.abs(side)<.25?1:2);
    }
}
