package cn.crownatlas;

import java.util.*;
import net.minecraft.core.BlockPos;
import static java.lang.Math.*;

/** Local road directions for an already confirmed capital pin. The pointer
 * follows bends, the sign names the next junction, and the pin never moves. */
final class ChartTrail {
    record Step(int goal,int next,int metres,int total,BlockPos pointer,boolean coach,PacketPier boat){
        Step(int goal,int next,int metres,int total,BlockPos pointer,boolean coach){this(goal,next,metres,total,pointer,coach,null);}
        Step(int goal,int next,int metres,int total,BlockPos pointer){this(goal,next,metres,total,pointer,false);}
    }
    private record Visit(int stop,int distance){}
    private static final int REACH=32,ARRIVAL=10,AHEAD=24;
    private static final class Network {
        static final List<RegionalRoads.Exit> roads=roads();
        private static List<RegionalRoads.Exit> roads(){
            var out=new ArrayList<RegionalRoads.Exit>();
            for(var t:Atlas.graph.towns)for(int i=0;i<4;i++){
                var e=RegionalRoads.at(t.id(),i);
                if(e!=null&&e.from()<e.to())out.add(e);
            }
            return List.copyOf(out);
        }
    }
    private final int[] distance=new int[Atlas.graph.towns.size()];
    private final RegionalRoads.Exit[] onward=new RegionalRoads.Exit[distance.length];
    private int goal=-1,lastX,lastZ;
    private Step current;

    /** A single reverse search per destination. No loading chunks, and no
     * route, visit or map permission ever gets written into the save. */
    private void plan(int id){
        goal=id;
        Arrays.fill(distance,Integer.MAX_VALUE);
        Arrays.fill(onward,null);
        var queue=new PriorityQueue<>(Comparator.comparingInt(Visit::distance).thenComparingInt(Visit::stop));
        distance[id]=0;
        queue.add(new Visit(id,0));
        while(!queue.isEmpty()){
            var visit=queue.remove();
            if(visit.distance()!=distance[visit.stop()])continue;
            for(int d=0;d<4;d++){
                var road=RegionalRoads.at(visit.stop(),d);
                if(road==null)continue;
                int n=road.to(),cost=visit.distance()+road.metres();
                if(cost>=distance[n])continue;
                distance[n]=cost;
                onward[n]=RegionalRoads.at(n,road.back());
                queue.add(new Visit(n,cost));
            }
        }
    }
    Step step(BlockPos pin,int x,int z){
        int id=pin==null?-1:RoadCharts.centre(pin.getX(),pin.getZ());
        if(!RoadCharts.capital(id))return null;
        if(id!=goal)plan(id);
        else if(lastX==x&&lastZ==z)return current;
        lastX=x;lastZ=z;
        return current=locate(x,z,Network.roads,null,REACH);
    }
    private MarchDelivery.Kind kind;
    private int localX,localZ;
    private Step local;
    // A receipt points along its own public road only. Do not add a pin,
    // a visit or directions through the rest of the realm.
    Step delivery(MarchDelivery.Kind parcel,int x,int z){
        if(parcel==kind&&localX==x&&localZ==z)return local;
        kind=parcel;localX=x;localZ=z;
        if(parcel==MarchDelivery.Kind.CANVAS){
            var transfer=CanvasWalk.at(x,z);
            return local=transfer==null?landing(x,z):transfer;
        }
        var desk=CoachMotion.station(parcel.destination,parcel.city);
        if(parcel==MarchDelivery.Kind.SEED){
            var exit=RallyRoad.seed(x,z);
            if(exit!=null)return local=exit;
        }
        int dir=CoachMotion.direction(parcel.city,parcel.destination);
        var road=RegionalRoads.at(parcel.city,dir);
        return local=toDriver(x,z,road,desk,REACH);
    }
    Step toDriver(int x,int z,RegionalRoads.Exit road,CoachMotion.Stop desk,int radius){
        return road==null||desk==null?null:locate(x,z,List.of(road),desk,radius);
    }
    // No road crosses the lake. Show only the last public walk, following
    // the jetty west, the winding hillside north and the paved apron west.
    private static Step landing(int x,int z){
        int root=SpindleLanding.ROOT,jetty=SpindleLanding.Z;
        int fx=SpindleLanding.FORK_X,fz=SpindleLanding.FORK_Z;
        if(z<fz-40||z>jetty+5||x<fx-60||x>SpindleLanding.X+2)return null;
        var desk=CoachMotion.station(107,115);
        if(desk==null)return null;
        var stop=BlockPos.containing(desk.x(),0,desk.z());
        double road=hypot(fx-stop.getX(),fz-stop.getZ());
        double left;
        BlockPos point;
        if(x>root+2&&abs(z-jetty)<=3){
            left=hypot(x-root,z-jetty)+jetty-fz+road;
            point=new BlockPos(root,0,jetty);
        }else if(z>fz+3){
            if(z>jetty||abs(x-SpindleLanding.centre(z))>8)return null;
            int aim=max(fz,z-16);
            point=new BlockPos(SpindleLanding.centre(aim),0,aim);
            left=hypot(point.getX()-x,z-aim)+aim-fz+road;
        }else{
            left=hypot(x-stop.getX(),z-stop.getZ());
            if(left<6||left+hypot(x-fx,z-fz)>road+12)return null;
            point=stop;
        }
        int gap=(int)round(left);
        return new Step(107,107,gap,gap,point,true);
    }
    // Snap only close to a surveyed street. In open country the ordinary
    // bearing to the capital takes over until the traveller finds a road.
    private Step locate(int x,int z,List<RegionalRoads.Exit> roads,CoachMotion.Stop desk,int radius){
        RegionalRoads.Exit best=null;
        double gap=radius*radius,along=0;
        for(var road:roads){
            var start=RoadCharts.town(road.from());
            int reach=road.metres()+radius+1;
            if(abs((long)x-start.x())>reach||abs((long)z-start.z())>reach)continue;
            var line=road.line();
            double offset=0;
            for(int i=1;i<line.size();i++){
                var a=line.get(i-1);
                var b=line.get(i);
                double dx=b.x()-a.x(),dz=b.z()-a.z(),length=hypot(dx,dz);
                if(length==0)continue;
                double u=x-a.x(),v=z-a.z();
                double t=max(0,min(1,(u*dx+v*dz)/(length*length)));
                u-=t*dx;v-=t*dz;
                double square=u*u+v*v;
                if(square<gap){
                    gap=square;best=road;along=offset+t*length;
                }
                offset+=length;
            }
        }
        if(best==null)return null;
        if(desk!=null){
            // Both receiving stands are on the straight village approach.
            // Stop at the driver, not another hundred metres into the village.
            var at=RoadCharts.town(best.to());
            var stop=BlockPos.containing(desk.x(),0,desk.z());
            var d=hypot(x-stop.getX(),z-stop.getZ());
            if(d<6)return null;
            double end=best.metres()-hypot(at.x()-stop.getX(),at.z()-stop.getZ());
            int remaining=(int)round(max(d,end-along+sqrt(gap)));
            return new Step(best.to(),best.to(),remaining,remaining,along+AHEAD>=end?stop:ahead(best,along+AHEAD));
        }
        if(distance[best.from()]==Integer.MAX_VALUE)return null;
        double left=max(0,best.metres()-along);
        if(along+distance[best.from()]<left+distance[best.to()]){
            best=RegionalRoads.at(best.to(),best.back());
            left=along;
        }
        double approach=left+sqrt(gap);
        if(approach<=ARRIVAL){
            best=onward[best.to()];
            if(best==null)return null;
            left=best.metres();
            approach+=left;
        }
        int next=best.to();
        var town=RoadCharts.town(next);
        // Once inside the gates, name the outward road. The actual needle
        // still goes through the junction, never diagonally through houses.
        if(onward[next]!=null&&abs(x-town.x())<=town.edge()&&abs(z-town.z())<=town.edge()){
            var departure=onward[next];
            next=departure.to();
            approach+=departure.metres();
        }
        int metres=max(1,(int)round(approach));
        return new Step(goal,next,metres,metres+distance[next],ahead(best,best.metres()-left+AHEAD));
    }
    private static BlockPos ahead(RegionalRoads.Exit road,double target){
        var line=road.line();
        for(int i=1;i<line.size();i++){
            var a=line.get(i-1);
            var b=line.get(i);
            double span=a.dist(b);
            if(target<=span&&span>0){
                var p=a.at(b,max(0,target/span));
                return new BlockPos((int)round(p.x()),0,(int)round(p.z()));
            }
            target-=span;
        }
        var end=RoadCharts.town(road.to());
        return new BlockPos(end.x(),0,end.z());
    }
}
