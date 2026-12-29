package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.Routes.E;
import static java.lang.Math.*;

/** Routes for the short passages and service courts. A passage starts
 * and ends in the original street network. Check these anchor points
 * against the layout independently of the tool that chose the sites. */
final class LaneViews {
    private LaneViews(){}
    static void verify(){
        int through=0,large=0,small=0,streets=0,paved=0,points=0;
        var types=new HashSet<YardTrade>();
        for(var t:Atlas.graph.towns){
            var lots=LanePlan.at(t.id());
            if(t.kind()!=4){
                if(!lots.isEmpty())throw new AssertionError("Outbuilding outside city "+t);
                continue;
            }
            var p=SettlementPlan.get(t.id());
            var city=CityPlan.of(t);
            var occupied=new BitSet();
            var free=CityPlanting.of(t).margins;
            if(lots.isEmpty())throw new AssertionError("Missing survey "+t);
            for(var a:lots){
                int n=p.streets.n,r=p.streets.r;
                int from=a.through()?-1:0;
                for(int j=from;j<=a.reach();j++)for(int k=0;k<2;k++){
                    int x=a.colX(j,k),z=a.colZ(j,k);
                    int u=x-t.x(),v=z-t.z();
                    boolean anchor=j==-1||j==a.reach();
                    if(anchor){
                        if(p.forum.tile(u,v)<=0||p.streets.street(u,v)==0||Atlas.at(x,z).y()!=a.y())
                            throw new AssertionError("Missing connection "+t+" "+a);
                        points++;
                    }else if(j>=a.start()){
                        clear(t,a,x,z,free,occupied,n,r);paved++;
                    }
                }
                if(a.through()){
                    through++;streets+=2*a.reach();continue;
                }
                if(a.large())large++;else small++;
                types.add(YardTrade.choose(a.seed(t.id()),city.style,a.ward(),a.home(),a.large()));
                for(int j=-a.depth()-1;j<=0;j++)for(int k=-a.radius();k<=a.radius();k++)
                    clear(t,a,a.colX(j,k),a.colZ(j,k),free,occupied,n,r);
            }
        }
        if(types.size()!=YardTrade.values().length)throw new AssertionError("Incomplete yard trades "+types);
        System.out.printf("Street shortcuts %d (%d blocks), side sheds %d, outdoor work bays %d (%d trades), paving %d, anchors %d%n",
            through,streets,large,small,types.size(),paved,points);
    }
    private static void clear(Town t,LanePlan.Lot lot,int x,int z,BitSet free,BitSet occupied,int n,int r){
        int u=x-t.x(),v=z-t.z(),i=(v+r)*n+u+r;
        var cell=Atlas.at(x,z);
        if(abs(u)>r||abs(v)>r||!free.get(i)||occupied.get(i)||cell.y()!=lot.y()||
            cell.road()||cell.step()||cell.water()||cell.quay()||cell.spur()||cell.span())
            throw new AssertionError("Occupied back street "+t.name()+" "+lot+" at "+x+","+z);
        occupied.set(i);
    }
    public static void main(String[] args)throws Exception{
        verify();
        List<String> rows=new ArrayList<>();
        rows.add("# Original street to original street. Every cutway is walked, then photographed from the far end.");
        for(var t:Atlas.graph.towns)if(t.kind()==4){
            int order=0;
            for(var a:LanePlan.at(t.id())){
                String tag=a.photo(t.id(),order++);
                if(a.through()){
                    int ticks=(int)round((a.reach()+1)/.21585);
                    rows.add(String.format(Locale.ROOT,"%s %.1f ground %.1f %d 9 %d F1 %d 48",
                        tag,a.colX(-1,0)+.5,a.colZ(-1,0)+.5,a.dir()==0?-90:0,a.dir()==0?8770:1900,ticks));
                }else rows.add(annex(t,a,tag));
            }
        }
        Files.write(Path.of(args[0]),rows,StandardCharsets.UTF_8);
        System.out.println("Backstreet survey cameras "+(rows.size()-1));
    }
    private static String annex(Town t,LanePlan.Lot lot,String label){
        var p=SettlementPlan.get(t.id());
        int dist=lot.reach();
        // Find the far side of the street without backing into a stoop.
        outer:while(dist<(lot.large()?6:5)){
            for(int k=0;k<2;k++){
                int x=lot.colX(dist+1,k),z=lot.colZ(dist+1,k);
                if(p.forum.tile(x-t.x(),z-t.z())<=0||abs(Atlas.at(x,z).y()-lot.y())>1)break outer;
            }
            dist++;
        }
        int k=(lot.seed(t.id())>>>5)&1;
        int x=lot.colX(dist,k),z=lot.colZ(dist,k);
        double dx=lot.centreX()-x,dz=lot.centreZ()-z;
        var c=Atlas.at(x,z);
        double eye=c.y()+c.grade()+2.62,high=dist<4?1.75:0;
        double target=lot.y()+(lot.large()?3.25:2.30);
        double pitch=toDegrees(atan2(eye+high-target,hypot(dx,dz)));
        int sun=switch(lot.dir()){case E->2070;case W->9270;default->(lot.seed(t.id())&1)==0?3280:7950;};
        return String.format(Locale.ROOT,"%s %.1f %s %.1f %.2f %.2f %d F1 0 49",label,
            x+.5,high>0?"+1.75":"ground",z+.5,toDegrees(atan2(-dx,dz)),pitch,sun);
    }
}
