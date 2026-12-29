package cn.crownatlas;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.WaysidePlan.*;
import java.util.*;

/** Recreate the roadside survey after a layout change, including the
 * first example of each new place and its actual marker on the road. */
public final class FieldViews {
    final Place s;
    final int y;
    final String key;
    final Kind kind;
    FieldViews(Place site){
        s=site;y=Atlas.at(s.x(),s.z()).y();kind=kind(s);
        key=kind.name().toLowerCase(Locale.ROOT);
    }
    static String angle(double yaw){return String.format(Locale.ROOT,"%.2f",(yaw+540)%360-180);}
    void photo(String id,int u,double h,int v,double yaw,int pitch,int time,int walk){
        int x=s.x()+u*DX[s.turn()]-v*DZ[s.turn()],z=s.z()+v*DX[s.turn()]+u*DZ[s.turn()];
        String level=h==999?"ground":String.format(Locale.ROOT,"%.3f",y+h+.125);
        System.out.printf(Locale.ROOT,"%s %.1f %s %.1f %s %d %d F1 %d %d%n",id,x+.5,level,z+.5,
                angle(yaw+90*s.turn()),pitch,time,walk,walk>0?64:50);
    }
    void exterior(int index){
        int u=switch(kind){case WELL-> -21;case ARCADE,POST,SAWMILL->9;default->-9;};
        int v=switch(kind){case WELL->23;case FORT->27;case ABBEY->27;case ARCADE,POST,CHAPEL,SAWMILL->25;default->22;};
        int h=switch(kind){case WELL->35;case ARCADE,CHAPEL,POST,ABBEY->15;case FORT->24;case CRYPT,CAIRN->8;default->11;};
        int pitch=switch(kind){case WELL->49;case ARCADE->9;case POST,SAWMILL,CHAPEL->13;case FORT->26;case ABBEY->16;default->18;};
        if(index==37){u=22;v=10;h=32;pitch=33;}
        if(index==51){u=17;v=29;h=20;pitch=12;}
        photo("stop_"+index,u,h,v,180-toDegrees(atan2(u,v)),pitch,1880,0);
    }
    void inside(){
        switch(kind){
            case POST,CHAPEL,SAWMILL -> {
                photo("walk_"+key,0,999,14,180,kind==Kind.POST?-5:-8,1940,kind==Kind.POST?99:85);
                if(kind==Kind.POST){
                    photo("post_table",-3,2,-9,21,7,2220,0);
                    photo("post_counter",6,2,-8,45,3,2220,0);
                    photo("post_room",4,7,-1,138,7,2220,0);
                }
            }
            case CAIRN -> {
                photo("cairn_gate",0,2,18,180,-9,12240,0);
                photo("cairn_vault",-10,-19,-8,-102,-13,1650,0);
                photo("cairn_stone",0,-19,-6,180,-12,3800,0);
            }
            case FLOOD -> {
                photo("flood_gate",0,999,18,180,-12,12100,0);
                photo("flood_dock",0,-11,-4,-149,-5,2640,0);
                photo("flood_bier",3,-11,-9,143,-12,2960,0);
                photo("flood_skiff",5,-10,-1,42,12,2670,0);
            }
            case WELL -> {
                photo("well_flight",1,1,12,-92,33,1530,0);
                photo("well_vault",3,-21,-9,143,-11,2530,0);
                photo("well_pool",0,-21,-8,0,-18,1720,0);
                photo("well_arch",-4,3,24,-171,-9,11950,0);
                photo("well_down",6,2,7,147,58,1930,0);
            }
            case ARCADE -> photo("arcade_walk",9,17,-4,90,9,2050,0);
            case ABBEY -> {
                photo("abbey_window",0,1,6,180,-19,12200,0);
                photo("abbey_cellar",9,-7,-7,180,-10,2520,0);
            }
            case FORT -> photo("fort_view",9,6,-2,120,-7,12060,0);
            default -> {}
        }
    }
    public static void main(String[] args){
        if(args.length>0&&args[0].equals("audit")){
            long count=Atlas.graph.places.stream().filter(p->kind(p)!=Kind.ORIGINAL).count();
            for(int k=0;k*6<count;k++)
                System.out.printf(Locale.ROOT,"audit_%d -12.5 82.125 19.5 90 6 1800 F1 0 16%n",k);
            System.out.println("after_audit -70.5 ground -1341.5 180 -25 1350 F1 64 55");
            return;
        }
        var seen=EnumSet.noneOf(Kind.class);
        var counts=new EnumMap<Kind,Integer>(Kind.class);
        int marked=0;
        boolean second=args.length>0&&args[0].equals("remote");
        for(int i=0;i<Atlas.graph.places.size();i++){
            var site=Atlas.graph.places.get(i);
            var k=kind(site);
            counts.merge(k,1,Integer::sum);
            if(!SpurSurvey.hint(site).isEmpty())marked++;
            if(k==Kind.ORIGINAL||k==Kind.TOLL||k==Kind.CAMP||k==Kind.RUINS)continue;
            if(second&&max(abs(site.x()),abs(site.z()))<6500)continue;
            if(!second&&(abs(site.x())>1199||abs(site.z())>1750))continue;
            if(!seen.add(k))continue;
            var fv=new FieldViews(site);
            System.out.printf("# %s %d %d %d %d%n",k,i,site.x(),fv.y,site.z());
            fv.exterior(i);
            if(!second)fv.inside();
        }
        System.err.printf("Marked %d %s%n",marked,counts);
        if(!second){
            System.out.println("cross_toll 1089.5 ground 41.5 -90 -12 1470 F1 118 62");
            System.out.println("blue_lantern -671.5 ground 488.5 65 -6 12170 F1 0 60");
        }
    }
}
