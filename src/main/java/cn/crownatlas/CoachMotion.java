package cn.crownatlas;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import static java.lang.Math.*;

/** Surveyed centre lines for passenger coaches. No world access or tickets.
 * Callers must still check the actual road surface and loads before every move. */
final class CoachMotion {
    private CoachMotion(){}
    static final double STRIDE=.50;
    static final double TEAM=2.75;
    record Stop(double x,double y,double z,float yaw){}
    /** Gate direction is for the map. The actual carriage faces stop.yaw(). */
    record Service(int from,int to,int dir,Stop stop,int metres){}
    record Pose(double x,double z,float yaw){
        double aheadX(double offset){return x-sin(toRadians(yaw))*offset;}
        double aheadZ(double offset){return z+cos(toRadians(yaw))*offset;}
    }
    private static final class Network {
        static final List<Line> LINES=Stream.of(
                survey(0,Routes.N,1,Routes.KING,16,16),
                survey(1,Routes.N,2,Routes.KING,16,16),
                // The east approach to Stonepine slopes downward under the
                // horse. Park on the surveyed tread, not the one below it.
                survey(0,Routes.W,5,Routes.CART,16,14),
                survey(5,Routes.W,78,Routes.KING,15,17),
                // Board below the steep bank at the Old Bridge. The west
                // gate at Reed Bay is the last dry stand before the marsh.
                survey(0,Routes.E,3,Routes.CART,85,0),
                survey(3,Routes.E,158,Routes.KING,46,20),
                // Four separate legs. Passengers change stands on foot.
                survey(115,Routes.E,123,Routes.KING,24,16),
                survey(123,Routes.E,134,Routes.CART,16,16),
                // Copper's north apron ends five metres before the bridge.
                survey(134,Routes.S,135,Routes.KING,16,10),
                // Copper's south wall is 41 m inside the survey edge.
                // Board on the dry apron 19 m beyond it, before the bridge.
                survey(135,Routes.S,136,Routes.KING,-22,10),
                // The landing trail joins the king's road on the approach
                // to the arch. Load on dry paving 40 m west of that turn.
                survey(107,Routes.E,115,Routes.KING,630,16)
        ).filter(Objects::nonNull).toList();
        static final List<Service> SERVICES=LINES.stream().flatMap(line->
                Stream.of(line.service(line.road.from()),line.service(line.road.to()))).toList();
        // The waystation draws this list every frame while its menu is open.
        static final Map<Integer,List<Service>> DEPARTURES=SERVICES.stream().collect(
                Collectors.groupingBy(Service::from,Collectors.toUnmodifiableList()));
    }
    static List<Service> services(){return Network.SERVICES;}
    static List<Service> services(int from){return Network.DEPARTURES.getOrDefault(from,List.of());}
    static int direction(int from,int to){
        for(var s:services(from))if(s.to()==to)return s.dir();
        return -1;
    }
    /** An invalid route has no station and no quote. Never fall back to town zero. */
    static Line route(int from,int to){
        for(var line:Network.LINES){
            var road=line.road;
            if(from==road.from()&&to==road.to()||from==road.to()&&to==road.from())return line;
        }
        return null;
    }
    static Stop station(int from,int to){
        var line=route(from,to);
        return line==null?null:line.stop(from);
    }
    static int metres(int from,int to){
        var line=route(from,to);
        return line==null?0:(int)round(line.length());
    }
    private static Line survey(int from,int dir,int to,int kind,int leave,int enter){
        try{
            var exit=RegionalRoads.at(from,dir);
            if(exit==null||exit.from()!=from||exit.to()!=to||exit.type()!=kind||exit.dir()!=dir)return null;
            var back=RegionalRoads.at(to,exit.back());
            if(back==null||back.to()!=from||back.type()!=kind||back.back()!=dir)return null;
            var a=Atlas.graph.towns.get(from);
            var b=Atlas.graph.towns.get(to);
            return new Line(exit,a.edge()+leave,b.edge()+enter);
        }catch(RuntimeException|ExceptionInInitializerError|NoClassDefFoundError unavailable){
            // A broken survey closes only this service. Never invent a straight
            // line to the destination over terrain the road does not follow.
            return null;
        }
    }
    static double stride(double speed,double remaining){
        if(!Double.isFinite(speed)||!Double.isFinite(remaining)||speed<0||remaining<=0)return 0;
        return min(remaining,min(STRIDE,min(speed+.016,sqrt(.032*remaining))));
    }
    static final class Line {
        private final RegionalRoads.Exit road;
        private final List<Routes.Point> path;
        private final double[] stations;
        private final double start,length,lookAhead;
        private final Stop origin,destination;

        Line(RegionalRoads.Exit road,double leave,double enter){
            this.road=road;
            path=road.line();
            if(road.from()==road.to()||path.size()<2||!(leave>=0)||!(enter>=0))
                throw new IllegalArgumentException("coach approaches");
            stations=new double[path.size()];
            for(int i=1;i<path.size();i++){
                double step=path.get(i-1).dist(path.get(i));
                if(!Double.isFinite(step)||step<1e-6)throw new IllegalArgumentException("coach segment");
                stations[i]=stations[i-1]+step;
            }
            // Aim the complete front overhang into the timber-deck bends
            // before it reaches a parapet. Keep both directions reciprocal.
            lookAhead=road.from()==0&&road.to()==3?3.6:1.5;
            start=leave;
            length=stations[stations.length-1]-leave-enter;
            if(!(length>=32&&length<=4096))throw new IllegalArgumentException("coach length");
            origin=standing(at(road.from(),0));
            destination=standing(at(road.to(),0));
        }
        double length(){return length;}
        Stop stop(int from){return from==road.from()?origin:from==road.to()?destination:null;}
        private Service service(int from){
            boolean outbound=from==road.from();
            return new Service(from,outbound?road.to():road.from(),outbound?road.dir():road.back(),
                    stop(from),(int)round(length));
        }
        private static Stop standing(Pose p){
            var c=Atlas.at((int)floor(p.x),(int)floor(p.z));
            if(!c.road()||c.water()||c.span())throw new IllegalArgumentException("unusable coach station");
            return new Stop(p.x,c.y()+1+(c.step()?.5:0),p.z,p.yaw);
        }
        private Routes.Point sample(double s){
            int i=Arrays.binarySearch(stations,s);
            if(i>=0)return path.get(i);
            i=-i-1;
            if(i==0)return path.get(0);
            if(i==stations.length)return path.get(i-1);
            return path.get(i-1).at(path.get(i),(s-stations[i-1])/(stations[i]-stations[i-1]));
        }
        Pose at(int from,double metres){
            if(!Double.isFinite(metres)||from!=road.from()&&from!=road.to())throw new IllegalArgumentException("coach position");
            double d=max(0,min(length,metres));
            boolean outbound=from==road.from();
            double s=start+(outbound?d:length-d),look=outbound?lookAhead:-lookAhead;
            var pos=sample(s);
            var a=sample(s-look);
            var b=sample(s+look);
            float yaw=(float)toDegrees(atan2(a.x()-b.x(),b.z()-a.z()));
            return new Pose(pos.x()+.5,pos.z()+.5,yaw);
        }
    }
}
