package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.Routes.*;

/** Fixed survey information about the realm is independent of a player's
 * terrain, fog and visit history. Buying a sheet adds roads, never visits. */
final class RoadCharts {
    static final int PRICE=1;
    static final int LIMIT=512;
    private static final class Catalog {
        static final List<Town> capitals=Atlas.graph.towns.stream().filter(t->capital(t.id())).toList();
        static final Map<Long,Integer> centres=index();
        static final RoadCharts publicOnly=new RoadCharts(new int[0]);
        private static Map<Long,Integer> index(){
            Map<Long,Integer> ids=new HashMap<>();
            for(var t:Atlas.graph.towns)ids.put(key(t.x(),t.z()),t.id());
            return Map.copyOf(ids);
        }
    }
    static RoadCharts empty(){return Catalog.publicOnly;}
    static List<Town> capitals(){return Catalog.capitals;}
    static boolean valid(int id){return id>=0&&id<Atlas.graph.towns.size();}
    static Town town(int id){return Atlas.graph.towns.get(id);}
    static boolean capital(int id){
        return valid(id)&&town(id).kind()==4&&RealmAtlas.capital(id);
    }
    // A public outline, separate from purchased sheets. Its intermediate
    // settlements are never added to listed or made pinnable by this route.
    private static final class Outline {
        static final List<RegionalRoads.Exit> southeast=build();
        private static List<RegionalRoads.Exit> build(){
            var roads=new ArrayList<RegionalRoads.Exit>();
            join(roads,2,1,0,3,158,165,167,161,114,115,123,134,135,146,156,157);
            join(roads,164,161);
            return List.copyOf(roads);
        }
        private static void join(List<RegionalRoads.Exit> roads,int... stops){
            for(int i=1;i<stops.length;i++){
                for(int dir=0;dir<4;dir++){
                    var e=RegionalRoads.at(stops[i-1],dir);
                    if(e!=null&&e.to()==stops[i]){roads.add(e);break;}
                }
            }
        }
    }
    static List<RegionalRoads.Exit> southeast(){return Outline.southeast;}
    private static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
    static int centre(int x,int z){return Catalog.centres.getOrDefault(key(x,z),-1);}

    private final BitSet paid=new BitSet(),listed=new BitSet();
    private final List<RegionalRoads.Exit> routes;
    private final List<Town> stops;
    private RoadCharts(int[] purchases){
        var roads=new ArrayList<RegionalRoads.Exit>();
        var covered=new HashSet<Long>();
        for(var t:capitals())listed.set(t.id());
        int prev=-1;
        for(int id:purchases){
            if(id<=prev||!valid(id))throw new IllegalArgumentException("Unknown or duplicate road sheet");
            prev=id;paid.set(id);
            for(int i=0;i<4;i++)include(RegionalRoads.at(id,i),roads,covered);
            // Include at most one connecting leg towards the nearest city.
            var course=RegionalRoads.city(id);
            if(course!=null&&course.stops().size()==3){
                var onward=RegionalRoads.city(course.via());
                if(onward!=null)include(RegionalRoads.at(course.via(),onward.dir()),roads,covered);
            }
        }
        routes=List.copyOf(roads);
        stops=listed.stream().mapToObj(RoadCharts::town).filter(t->!capital(t.id())).toList();
    }
    private void include(RegionalRoads.Exit e,List<RegionalRoads.Exit> roads,Set<Long> covered){
        if(e==null)return;
        listed.set(e.from());listed.set(e.to());
        if(covered.add(key(Math.min(e.from(),e.to()),Math.max(e.from(),e.to()))))roads.add(e);
    }
    List<RegionalRoads.Exit> routes(){return routes;}
    record Region(int town,double x,double z,double width,double height){}
    /** Only evaluated when the player explicitly unfolds the nearest sheet.
     * Include turns in the envelope, even where the pass doubles back. */
    Region nearest(double x,double z){
        int selected=-1;
        double best=Double.POSITIVE_INFINITY;
        for(int n=paid.nextSetBit(0);n>=0;n=paid.nextSetBit(n+1)){
            var t=town(n);
            double d=Math.hypot(t.x()+.5-x,t.z()+.5-z);
            if(d<best){best=d;selected=n;}
        }
        if(selected<0)return null;
        var local=new RoadCharts(new int[]{selected});
        var t=town(selected);
        double l=t.x(),r=l,a=t.z(),b=a;
        for(var e:local.routes)for(var p:e.line()){
            l=Math.min(l,p.x());r=Math.max(r,p.x());
            a=Math.min(a,p.z());b=Math.max(b,p.z());
        }
        return new Region(selected,(l+r+1)/2,(a+b+1)/2,Math.max(180,r-l),Math.max(180,b-a));
    }
    List<Town> stops(){return stops;}
    boolean bought(int id){return id>=0&&paid.get(id);}
    boolean lists(int id){return id>=0&&listed.get(id);}
    boolean allows(int x,int z){return lists(centre(x,z));}
    boolean any(){return !paid.isEmpty();}
    int[] ids(){return paid.stream().toArray();}
    RoadCharts add(int id){
        if(!valid(id)||bought(id))return this;
        var next=(BitSet)paid.clone();
        next.set(id);
        return new RoadCharts(next.stream().toArray());
    }
    static RoadCharts restore(int[] ids){
        if(ids.length>LIMIT)throw new IllegalArgumentException("Excess road sheets");
        return ids.length==0?empty():new RoadCharts(ids);
    }
}
