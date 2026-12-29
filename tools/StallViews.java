package cn.crownatlas;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;

/** The plan and front of an actual stand, using the same index as Directory.
 * Look diagonally along each trading island from the side of the street. */
final class StallViews {
    private StallViews(){}
    public static void main(String... args)throws Exception{
        if(args.length!=1)throw new IllegalArgumentException("output TSV required");
        int total=0;
        Set<CityForum.Stall> kinds=EnumSet.noneOf(CityForum.Stall.class);
        try(var out=new PrintWriter(args[0],StandardCharsets.UTF_8)){
            for(var t:Atlas.graph.towns)if(t.kind()==4){
                var f=SettlementPlan.get(t.id()).forum;
                if(f.procession.size()!=f.stands.size())throw new AssertionError("unassigned market "+t.id());
                int d=f.gate;
                for(int i=0;i<f.stands.size();i++){
                    var type=f.procession.get(i);
                    kinds.add(type);total++;
                    int[] p=f.stands.get(i);
                    int x=t.x()+p[0],z=t.z()+p[1];
                    int u=7,v=4;
                    // Use the same public strip as the market visitor. At
                    // a turn take one step toward the stall, never off-road.
                    while(u>5&&f.tile(p[0]+u*DX[d]-v*DZ[d],p[1]+u*DZ[d]+v*DX[d])<=0)u--;
                    int dx=u*DX[d]-v*DZ[d],dz=u*DZ[d]+v*DX[d];
                    double yaw=toDegrees(atan2(dx,-dz));
                    var ground=Atlas.at(x+dx,z+dz);
                    double aim=switch(type){
                        case FLAGS -> 4.25;
                        case BALANCE, SPICES -> 3.65;
                        case FLETCHER, TOOLS, BOOKS, SCRIBE, NAVIGATOR, LOOM, DYER, ORE, ICE, FELT -> 3.15;
                        default -> 2.42;
                    };
                    double rise=Atlas.at(x,z).y()+aim-(ground.y()+ground.grade()+1+1.62);
                    double pitch=-toDegrees(atan2(rise,hypot(u,v)));
                    if(ground.water()||ground.span()||f.tile(p[0]+dx,p[1]+dz)<=0)
                        throw new AssertionError("market camera off public lane "+t.id()+"/"+i);
                    out.printf(Locale.ROOT,"# %s %d %d%n",type,x,z);
                    // The last field is how long to wait for the scene,
                    // never a field-of-view override. Keep a fixed lens.
                    int settle=(aim>4?62:aim>3.5?57:aim>3?51:45)+(7-u)*5;
                    out.printf(Locale.ROOT,"stall_%d_%d %.1f ground %.1f %.2f %.2f %d F1 0 %d%n",
                        t.id(),i,x+dx+.5,z+dz+.5,yaw,pitch,d==W||d==S?9140:2380,settle);
                }
            }
        }
        if(total!=50||kinds.size()!=22)throw new AssertionError("market coverage "+total+" / "+kinds);
        System.out.println("Stalls: "+total+" positions, "+kinds.size()+" trades");
    }
}
