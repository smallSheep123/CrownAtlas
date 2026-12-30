package cn.crownatlas;

import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;

/** Sample the deck and its shoulders in the local reference frame of each
 * wetland leg. Run against the registered slope list used for baking. */
public final class FenRoadCheck {
    private int samples,road,deck,guarded,caps,wet,seams,halves,lanes;
    private final String bindings;
    private final EnumSet<FenRoad> found=EnumSet.noneOf(FenRoad.class);

    private FenRoadCheck()throws Exception{
        bindings=Files.readString(Path.of("tools/atelier/StreetBindings.json"));
    }

    private static boolean protectedSite(Atlas.Cell c,int x,int z){
        if(c.reserved()||c.spur()||c.route()!=BOARD||!c.road())return true;
        for(var t:Atlas.tile(x,z).towns)if(max(abs(x-t.x()),abs(z-t.z()))<t.edge()+19)return true;
        for(var p:Atlas.tile(x,z).places)
            if(max(abs(x-p.x()),abs(z-p.z()))<=25||max(abs(x-p.footX()),abs(z-p.footZ()))<=3)return true;
        return false;
    }
    private void check(int x,int z){
        var c=Atlas.at(x,z);
        var f=FenRoad.choose(c,x,z);
        samples++;
        if(c.route()==BOARD&&c.road())road++;
        if(f!=FenRoad.choose(c,x,z))throw new AssertionError("Unstable deck "+x+","+z);
        if(c.route()==BOARD&&c.road()&&RoadWear.surface(c,x,z)!=null)throw new AssertionError("Two pavements");
        if(Outflow.distance(x,z)<=Outflow.FAIRWAY+2)lanes++;
        if(f==null){
            if(c.route()==BOARD&&c.road())guarded++;
            return;
        }
        if(protectedSite(c,x,z)||c.y()<=63||Outflow.distance(x,z)<=Outflow.FAIRWAY+2||c.y()-c.bed()>=13||
           x>=169&&x<=320&&abs(z)<=7||!c.span()&&(c.quay()||c.water()))throw new AssertionError("Protected site "+x+","+z);
        if(!c.span()&&!bindings.contains("\""+f.name().toLowerCase(Locale.ROOT)+"\""))throw new AssertionError("Missing slope "+f);
        boolean wood=switch(f){
            case SPRUCE_PLANKS,OAK_PLANKS,DARK_OAK_PLANKS,STRIPPED_SPRUCE_LOG,STRIPPED_DARK_OAK_LOG,SPRUCE_LOG -> true;
            default -> false;
        };
        // Short runs of flat planks also reinforce damp soil on the bank.
        // Beam timbers, unlike the planks, belong exclusively on a trestle.
        if(c.span()&&!wood||!c.span()&&(f==FenRoad.STRIPPED_SPRUCE_LOG||
                f==FenRoad.STRIPPED_DARK_OAK_LOG||f==FenRoad.SPRUCE_LOG))throw new AssertionError("Deck "+x+" "+z+" "+f);
        if(c.span())deck++;
        if(f==FenRoad.SPRUCE_LOG||f==FenRoad.STRIPPED_SPRUCE_LOG){
            if((int)c.along()%9!=0||c.y()-c.bed()<=1)throw new AssertionError("Bearing");
            caps++;
        }
        if(c.step())halves++;
        if(c.water())wet++;
        if((x&15)==0||(x&15)==15||(z&15)==0||(z&15)==15)seams++;
        found.add(f);
    }
    private void run()throws Exception{
        for(String row:Files.readAllLines(Path.of("tools/seatrials.tsv"))){
            String[] el=row.trim().split("\\s+");
            if(!el[0].startsWith("fen_")||!el[0].endsWith("_walk"))continue;
            double yaw=toRadians(Double.parseDouble(el[4]));
            for(int u=-2;u<=2;u++)for(int q=-4;q<45;q++)
                check((int)floor(Double.parseDouble(el[1])-q*sin(yaw)+u*cos(yaw)),
                      (int)floor(Double.parseDouble(el[3])+q*cos(yaw)+u*sin(yaw)));
        }
        int legs=0;
        for(var l:Atlas.graph.legs)if(l.type()==BOARD){
            legs++;
            double x=(l.a().x()+l.b().x())*.5,z=(l.a().z()+l.b().z())*.5;
            for(int d=-3;d<=3;d++)for(int q=-3;q<=3;q++)
                check((int)round(x+(q*l.dx()+d*l.dz())/l.len()),(int)round(z+(q*l.dz()-d*l.dx())/l.len()));
        }
        for(int x=169;x<=320;x++)for(int z=-7;z<=7;z++)check(x,z);
        for(var c:Outflow.channels)for(int v=c.head;v<c.end;v+=190)for(int k=-16;k<=16;k+=8)check(c.east(v,k),c.south(v,k));
        if(legs==0||guarded==0||deck==0||road<=deck+guarded||wet==0||seams==0||caps==0||lanes==0||halves==0||found.size()<10)
            throw new AssertionError("Incomplete wetland check "+found);
        System.out.printf("FEN samples=%d legs=%d road=%d guards=%d dry=%d deck=%d wet=%d seams=%d caps=%d half=%d channels=%d%n",
                samples,legs,road,guarded,road-guarded-deck,deck,wet,seams,caps,halves,lanes);
    }
    public static void main(String... args)throws Exception{new FenRoadCheck().run();}
}
