package cn.crownatlas;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.Routes.E;
import static java.lang.Math.*;

/** Public paths after asking a local driver. No search for entities, changes
 * to a player's map or navigation through unloaded chunks. */
final class RallyRoad {
    private RallyRoad(){}
    static int fare(){return Waystation.fare(115,123)+Waystation.fare(123,134);}

    private static BlockPos station(int from,int to){
        var stop=CoachMotion.station(from,to);
        return BlockPos.containing(stop.x(),0,stop.z());
    }
    // Sample the actual carriageway. Approach the south side of the scales
    // before turning into the grain aisle or crossing to the opposite gate.
    private static List<BlockPos> gate(int dir){
        var t=Atlas.graph.towns.get(115);
        var city=CityPlan.of(t);
        var stop=station(115,dir==W?107:123);
        var line=new ArrayList<BlockPos>();
        line.add(stop);
        for(int d=abs(stop.getX()-t.x())-6;d>10;d-=6){
            int z=city.streets.offset(dir,min(city.limit,d))*DX[dir];
            line.add(new BlockPos(t.x()+d*DX[dir],0,t.z()+z));
        }
        line.add(new BlockPos(t.x()+8*DX[dir],0,t.z()));
        line.add(new BlockPos(t.x()+6*DX[dir],0,t.z()+6));
        return List.copyOf(line);
    }
    private static List<BlockPos> market(List<BlockPos> street){
        var t=Atlas.graph.towns.get(115);
        var line=new ArrayList<>(street);
        line.add(new BlockPos(t.x()-4,0,t.z()+10));
        line.add(new BlockPos(t.x()-4,0,PostDirections.Place.SEED.pos().getZ()));
        return List.copyOf(line);
    }
    private static List<BlockPos> reverse(List<BlockPos> street){
        var out=new ArrayList<>(street);Collections.reverse(out);return List.copyOf(out);
    }
    private static List<BlockPos> crossing(){
        var line=new ArrayList<>(gate(W));line.addAll(reverse(gate(E)));return List.copyOf(line);
    }
    private static final class Wheat {
        static final Path IN=new Path(market(gate(W))),BACK=new Path(market(gate(E)));
        static final Path OUT=new Path(reverse(BACK.street));
        static final Path EAST=new Path(crossing()),WEST=new Path(reverse(EAST.street));
    }
    private static final class Ford {
        static final BlockPos west=station(134,123),south=station(134,135);
        static final Path SOUTH=new Path(List.of(west,new BlockPos(south.getX(),0,west.getZ()),south));
        static final Path WEST=new Path(reverse(SOUTH.street));
    }

    // Only explicit requests override a saved marker. With no question or
    // transfer outstanding, the usual chart (including personal pins) wins.
    static BlockPos turn(CoachMotion.Service change,PostDirections.Place ask,int x,int z){
        Path road;
        if(change==null){
            if(ask!=PostDirections.Place.SEED)return null;
            road=x<=Atlas.graph.towns.get(115).x()?Wheat.IN:Wheat.BACK;
        }else if(change.from()==115&&(change.to()==123||change.to()==107)){
            road=change.to()==123?Wheat.EAST:Wheat.WEST;
        }else if(change.from()==134&&(change.to()==135||change.to()==123)){
            road=change.to()==135?Ford.SOUTH:Ford.WEST;
        }else return null;
        return road.ahead(x,z);
    }
    static ChartTrail.Step seed(int x,int z){
        var road=Wheat.OUT;
        if(x>=road.street.get(road.street.size()-1).getX()-3)return null;
        int at=road.next(x,z);
        if(at<0)return null;
        var p=road.street.get(at);
        int d=CoachMotion.metres(115,123)+(int)round(road.left[at]+hypot(p.getX()-x,p.getZ()-z));
        return new ChartTrail.Step(123,123,d,d,p);
    }

    private static final class Path {
        final List<BlockPos> street;
        final double[] left;
        Path(List<BlockPos> street){
            this.street=street;left=new double[street.size()];
            for(int i=left.length-2;i>=0;i--){
                var a=street.get(i);var b=street.get(i+1);
                left[i]=left[i+1]+hypot(b.getX()-a.getX(),b.getZ()-a.getZ());
            }
        }
        BlockPos ahead(int x,int z){
            int at=next(x,z);
            return at<0?null:street.get(at);
        }
        int next(int x,int z){
            double gap=8*8;
            int at=-1;
            for(int i=1;i<street.size();i++){
                var a=street.get(i-1);var b=street.get(i);
                double dx=b.getX()-a.getX(),dz=b.getZ()-a.getZ();
                double u=(double)x-a.getX(),v=(double)z-a.getZ();
                double t=min(1,max(0,(u*dx+v*dz)/(dx*dx+dz*dz)));
                u-=t*dx;v-=t*dz;
                double d=u*u+v*v;
                if(d<=gap){gap=d;at=i;}
            }
            if(at>=0&&at<street.size()-1){
                var b=street.get(at);
                if(hypot(x-b.getX(),z-b.getZ())<2)at++;
            }
            return at;
        }
    }
}
