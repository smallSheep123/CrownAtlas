package cn.crownatlas;

import java.util.ArrayList;
import static cn.crownatlas.PilgrimWay.trace;
import static cn.crownatlas.Routes.*;

/** The king's road from Greenfields to Redridge. In the shared timetable
 * "east" always means outbound, here north up the map. No new terrain. */
final class NorthWay {
    static final int FIRST=ThroughWay.NUMBER+1,COUNT=2;
    static final String POST="greenroad/4",PACK="greenroad/5";
    private NorthWay(){}
    private static final class Paths {
        static final PilgrimWay[] ROADS={survey(0),survey(1)};
    }
    static PilgrimWay road(int i){return Paths.ROADS[i];}
    static double rate(int i){return i==0?.086:.075;}
    static int exchange(int i){return i==0?152:205;}
    static String id(int i){return i==0?POST:PACK;}
    static double start(int i){return road(i).phase(i==0?road(i).length()-202:188,i==0);}

    static float facing(int lane,boolean atInn,boolean out,double ticksLeft){
        // Finish checking the dispatch or straps, then face the road.
        if(ticksLeft<25)return out==atInn?180:0;
        return lane==0?96:-96;
    }
    private static void trunk(ArrayList<PilgrimWay.Point> path,int i,double offset){
        var graph=Atlas.graph;
        var now=graph.towns.get(i).gate(N);
        var end=graph.towns.get(i+1).gate(S);
        trace(path,now.x()+offset,now.z());
        for(var leg:graph.legs){
            if(leg.type()!=KING||!leg.a().equals(now))continue;
            now=leg.b();
            trace(path,now.x()+offset,now.z());
            if(now.equals(end))return;
        }
        throw new IllegalStateException("disconnected northern highway "+i);
    }
    private static PilgrimWay survey(int i){
        var path=new ArrayList<PilgrimWay.Point>();
        boolean post=i==0;
        double side=post?-.90:.90;
        trace(path,post?-7:6,post?-22:-29);
        if(!post){trace(path,5,-29);trace(path,5,-31);}
        trace(path,post?-3:3,post?-22:-31);
        trace(path,side,-34);
        trunk(path,0,side);
        trace(path,-88+side,-750);
        if(post){
            trace(path,-91,-757);
            trace(path,-95,-760);
        }else{
            trace(path,-87,-767);
            trace(path,-82,-774);
        }
        int exchange=path.size()-1;
        if(post){
            trace(path,-91,-763);
            trace(path,-89,-772);
        }else trace(path,-86,-773);
        trace(path,-88+side,-778);
        trunk(path,1,side);
        // The south gate's dispatch runner owns x=-68 and the sentry
        // x=-75. Approach the two inner lay-bys by the public arch.
        trace(path,-71+side,-1371);
        trace(path,-71+side,-1385);
        trace(path,post?-79:-66,post?-1386:-1387);
        return new PilgrimWay(path,exchange,rate(i)*exchange(i));
    }
}
