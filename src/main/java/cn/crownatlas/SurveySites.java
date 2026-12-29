package cn.crownatlas;

import java.util.HashMap;
import java.util.Map;

/** Stable identity is the site and original world coordinates. A city and
 * its harbour are visited independently. No undiscovered name is sent. */
final class SurveySites {
    private SurveySites(){}
    record Site(int town,int x,int z,int type) {
        String id(){return (type==5?"quay/":"place/")+town+"/"+x+"/"+z;}
    }
    static final Map<String,Site> ALL=index();

    private static Map<String,Site> index(){
        var sites=new HashMap<String,Site>();
        for(var t:Atlas.graph.towns){
            add(sites,new Site(t.id(),t.x(),t.z(),t.kind()));
            for(var h:Inland.ports)if(t.x()==h.x()&&t.z()==h.z())
                add(sites,new Site(t.id(),h.east(0,133),h.south(0,133),5));
            for(var h:Tidewater.cities)if(t.x()==h.x()&&t.z()==h.z()){
                var gate=SeaBerth.gate(h.style());
                add(sites,new Site(t.id(),gate.getX(),gate.getZ(),5));
            }
        }
        return Map.copyOf(sites);
    }
    private static void add(Map<String,Site> sites,Site s){
        if(sites.put(s.id(),s)!=null)throw new IllegalStateException("Duplicate chart location");
    }
}
