package cn.crownatlas;

import java.util.List;

/** Fixed marks measured from departure, in order along each sailing lane.
 * No chunk queries or session state. Each target stays at its world position,
 * including when a helmsperson leaves the scheduled centreline. */
final class SeaEncounterRoute {
    private SeaEncounterRoute(){}
    static final double OFFSET=17.5;
    static final int SIGHT=78,PREPARE=26,WINDOW=17;
    static final double REACH=25.5,AIM=Math.cos(Math.toRadians(24));

    // Positive local u is port. A site's index is zero-based within its leg.
    record Site(int index,int along,int side,double x,double z,float yaw){}
    private static List<Site> leg(int from,int to,int... signed){
        var lane=SailingLane.between(from,to);
        var marks=new Site[signed.length];
        for(int i=0;i<signed.length;i++){
            int along=Math.abs(signed[i]),side=Integer.signum(signed[i]);
            var p=lane.at(along);
            var f=ShipFrame.of(p.x(),p.z(),p.yaw());
            marks[i]=new Site(i,along,side,f.wx(side*OFFSET,0),f.wz(side*OFFSET,0),p.yaw());
        }
        return List.of(marks);
    }
    private static final List<Site> NORTH_EAST=leg(4,5,2050,-6630,11875,-14530,18495);
    private static final List<Site> NORTH_WEST=leg(5,4,-2055,6445,-11025,14179,-20190);
    private static final List<Site> SALT_OUT=leg(6,7,-1852,4657,-6658,11574);
    private static final List<Site> SALT_HOME=leg(7,6,3647,-7245,10072,-12704);
    private static final List<Site> AMBER_OUT=leg(7,8,-2954,7280,-9864);
    private static final List<Site> AMBER_HOME=leg(8,7,1685,-4590,8232);

    static List<Site> sites(int from,int to){
        return switch(from){
            case 4 -> to==5?NORTH_EAST:List.of();
            case 5 -> to==4?NORTH_WEST:List.of();
            case 6 -> to==7?SALT_OUT:List.of();
            case 7 -> to==6?SALT_HOME:to==8?AMBER_OUT:List.of();
            case 8 -> to==7?AMBER_HOME:List.of();
            default -> List.of();
        };
    }
}
