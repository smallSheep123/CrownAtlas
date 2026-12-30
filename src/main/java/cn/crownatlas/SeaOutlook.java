package cn.crownatlas;

import java.util.List;
import java.util.Arrays;
import static cn.crownatlas.SeaOutlook.Form.*;

/** An immutable route book. A rider on either service out of port 7 sees
 * the very same four islands and the same IDs. Worldgen and encounters
 * may use this index without querying terrain or fetching a chunk. */
final class SeaOutlook {
    private SeaOutlook(){}
    enum Form { BEACON, ARCH, SPAR, WEIR, CLIFF, ROOST, CHAPEL, CRANE }
    static final int R=10;
    record Site(int id,int x,int z,int turn,Form form) {
        // Local u follows the island, v points inland from its lit face.
        int wx(int u,int v){return x+switch(turn){case 0->u;case 1->-v;case 2->-u;default->v;};}
        int wz(int u,int v){return z+switch(turn){case 0->v;case 1->u;case 2->-v;default->-u;};}
        int u(int x,int z){return switch(turn){case 0->x-this.x;case 1->z-this.z;case 2->this.x-x;default->this.z-z;};}
        int v(int x,int z){return switch(turn){case 0->z-this.z;case 1->this.x-x;case 2->this.z-z;default->x-this.x;};}
    }
    private static final List<Site> ALL=List.of(
        // 4 -> 5. The last pair are back in the winding northern inlet.
        new Site( 1, -8980,-15508,1,WEIR),
        new Site( 2, -8800,-16884,3,BEACON),
        new Site( 3, -7931,-17433,0,ARCH),
        new Site( 4, -6727,-17311,2,SPAR),
        new Site( 5, -4998,-17245,2,ROOST),
        new Site( 6, -3598,-17215,0,CHAPEL),
        new Site( 7, -2309,-17121,2,CLIFF),
        new Site( 8,  -645,-17008,0,CRANE),
        new Site( 9,   557,-17433,2,SPAR),
        new Site(10,  1996,-17497,2,ARCH),
        new Site(11,  3519,-17144,0,BEACON),
        new Site(12,  3649,-15885,3,ROOST),
        new Site(13,  3498,-14323,1,CLIFF),
        new Site(14,  3627,-13102,3,WEIR),
        // 6 -> 7, including the common reach at the end (21..24).
        new Site(15,-16370, 13180,3,CRANE),
        new Site(16,-16567, 14635,1,CLIFF),
        new Site(17,-16422, 16010,3,SPAR),
        new Site(18,-16283, 17259,0,BEACON),
        new Site(19,-14965, 17176,0,CHAPEL),
        new Site(20,-13374, 17198,2,ARCH),
        new Site(21,-12296, 16793,1,ROOST),
        new Site(22,-12239, 15598,3,SPAR),
        new Site(23,-12494, 14395,1,CRANE),
        new Site(24,-12216, 13145,3,WEIR),
        // 7 -> 8 beyond the fork.
        new Site(25,-11300, 16948,2,BEACON),
        new Site(26, -9758, 17300,0,CLIFF),
        new Site(27, -9623, 15916,3,ROOST),
        new Site(28, -9589, 14600,1,CHAPEL)
    );
    static List<Site> sites(){return ALL;}
    static Site byId(int id){return id<1||id>ALL.size()?null:ALL.get(id-1);}
    static Site nearest(double x,double z,double range){
        if(!(range>=0))return null;
        Site hit=null;
        double best=range*range;
        for(int i=0;i<ALL.size();i++){
            var site=ALL.get(i);
            double a=site.x+.5-x,b=site.z+.5-z,d=a*a+b*b;
            if(d<=best){best=d;hit=site;}
        }
        return hit;
    }

    // Sorted chunk keys, built once. The low byte holds the site ID.
    private static long key(int x,int z){return ((long)x<<40)|((z&0xffffffffL)<<8);}
    private static final class Chunks {
        static final long[] KEYS=keys();
        static long[] keys(){
            // The outer cells only modify the floor, below ten water layers.
            int reach=ReefFoot.REACH;
            int width=2+(reach*2-1)/16;
            long[] tmp=new long[ALL.size()*width*width];
            int n=0;
            for(var s:ALL)for(int x=(s.x-reach)>>4;x<=(s.x+reach)>>4;x++)
                for(int z=(s.z-reach)>>4;z<=(s.z+reach)>>4;z++)tmp[n++]=key(x,z)|s.id;
            var index=Arrays.copyOf(tmp,n);
            Arrays.sort(index);
            return index;
        }
    }
    static Site chunk(int x,int z){
        if(z> -800&&z<800)return null;
        long k=key(x,z);
        var keys=Chunks.KEYS;
        int i=~Arrays.binarySearch(keys,k);
        return i<keys.length&&(keys[i]&~255L)==k?byId((int)keys[i]&255):null;
    }
}
