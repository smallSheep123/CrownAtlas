package cn.crownatlas;

import java.util.Arrays;
import java.util.List;
import static java.lang.Math.*;

/** Surveyed centre lines for passenger coaches. No world access or tickets.
 * Callers must still check the actual road surface and loads before every move. */
final class CoachMotion {
    private CoachMotion(){}
    static final double STRIDE=.50;
    static final double TEAM=2.75;
    record Stop(double x,double y,double z,float yaw){}
    record Pose(double x,double z,float yaw){
        double aheadX(double offset){return x-sin(toRadians(yaw))*offset;}
        double aheadZ(double offset){return z+cos(toRadians(yaw))*offset;}
    }
    private static final class North {
        static final Line FIRST=survey(0),SECOND=survey(1);
    }
    /** An invalid route has no station and no quote. Never fall back to town zero. */
    static Line route(int from,int to){
        if(from==0&&to==1||from==1&&to==0)return North.FIRST;
        if(from==1&&to==2||from==2&&to==1)return North.SECOND;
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
    private static Line survey(int from){
        try{
            var exit=RegionalRoads.at(from,Routes.N);
            if(exit==null||exit.from()!=from||exit.to()!=from+1||exit.type()!=Routes.KING||
                    exit.back()!=Routes.S)return null;
            var a=Atlas.graph.towns.get(from);
            var b=Atlas.graph.towns.get(from+1);
            // Stop beyond the town edge, on the straight approach to the gate.
            return new Line(from,exit.line(),a.edge()+16,b.edge()+16);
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
        private final int south;
        private final List<Routes.Point> path;
        private final double[] stations;
        private final double start,length;
        private final Stop northbound,southbound;

        Line(int south,List<Routes.Point> points,double leave,double enter){
            this.south=south;
            path=List.copyOf(points);
            if(path.size()<2||!(leave>=0)||!(enter>=0))throw new IllegalArgumentException("coach approaches");
            stations=new double[path.size()];
            for(int i=1;i<path.size();i++){
                double step=path.get(i-1).dist(path.get(i));
                if(!Double.isFinite(step)||step<1e-6)throw new IllegalArgumentException("coach segment");
                stations[i]=stations[i-1]+step;
            }
            start=leave;
            length=stations[stations.length-1]-leave-enter;
            if(!(length>=32&&length<=4096))throw new IllegalArgumentException("coach length");
            northbound=standing(at(south,0));
            southbound=standing(at(south+1,0));
        }
        double length(){return length;}
        Stop stop(int from){return from==south?northbound:from==south+1?southbound:null;}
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
            if(!Double.isFinite(metres)||from!=south&&from!=south+1)throw new IllegalArgumentException("coach position");
            double d=max(0,min(length,metres));
            double s=start+(from==south?d:length-d),look=from==south?1.5:-1.5;
            var pos=sample(s);
            var a=sample(s-look);
            var b=sample(s+look);
            float yaw=(float)toDegrees(atan2(a.x()-b.x(),b.z()-a.z()));
            return new Pose(pos.x()+.5,pos.z()+.5,yaw);
        }
    }
}
