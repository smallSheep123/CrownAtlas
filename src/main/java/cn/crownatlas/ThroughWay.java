package cn.crownatlas;

import java.util.ArrayList;
import static cn.crownatlas.PilgrimWay.trace;

/** One mail bag across both roads. Keep the local pairs and their old
 * clocks intact. The detour to the smith must be walkable in both directions. */
final class ThroughWay {
    static final int NUMBER=PilgrimWay.COUNT+GreenWay.COUNT;
    static final String ID="greenroad/3";
    static final double RATE=.086;
    static final int CHECK=188;
    private ThroughWay(){}
    private static final class Survey { static final PilgrimWay LINE=join(); }
    static PilgrimWay road(){return Survey.LINE;}
    static double start(){return road().at(road().sign())-152;}
    private static PilgrimWay join(){
        var west=GreenWay.road(0);
        var east=PilgrimWay.reed();
        var line=new ArrayList<PilgrimWay.Point>();
        trace(line,16,11);
        trace(line,16,2);
        // Follow the central wetland span, passing the lay-by rather
        // than joining the local reader's queue at the sign.
        for(int i=2;i<=west.last();i++){
            var p=west.point(i);
            if(p.x()>775)break;
            if(i!=west.sign())trace(line,p.x()-.5,p.z()-.5);
        }
        trace(line,780,38);
        trace(line,780,34);
        trace(line,780,30);
        int counter=line.size()-1;
        trace(line,780,34);
        trace(line,784,38);
        // Keep to the straight public lane north of the well.
        trace(line,817,38);
        for(int i=0;i<=east.last();i++){
            var p=east.point(i);
            if(p.x()<=818)continue;
            if(p.x()>2307)break;
            trace(line,p.x()-.5,p.z()-.5);
        }
        // Different side of the fish stall from the local dispatches.
        trace(line,2310,38);
        trace(line,2310,57);
        return new PilgrimWay(line,counter,RATE*CHECK);
    }
}
