package cn.crownatlas;

import java.util.ArrayList;
import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Wayfarer.Role.FOREMAN;

/** Working-side paths only. Local U follows the pier crossbeam, V points
 * seawards. The passenger file is kept free from the stair to the gate. */
final class PortLifeRoutes {
    private PortLifeRoutes(){}

    static Route[] workers(){
        return new Route[]{
                route(4,-27,203,   0,  0),
                route(5,-26,197, -29,140),
                route(6,-27,201,  23,139),
                route(7,-28,198, -24,139),
                route(8,-28,203, -40,141)
        };
    }

    private static Route route(int id,int dutyU,int dutyV,int stallU,int stallV){
        var h=HarbourPlan.ALL[id];
        var path=new ArrayList<Stop>();
        // The crane's overhead platform keeps the tally station dry. Walk
        // along the open strip between the driven posts and the cargo.
        path.add(point(h,-23,179,0,-90*h.ux));
        path.add(point(h,-27,179,0,0));
        path.add(point(h,-27,189,1,0));
        path.add(point(h,-27,195,2,0));
        float facing=(float)Math.toDegrees(Math.atan2((dutyU-SailingLane.GATE_U)*h.ux,
                (SailingLane.BERTH_V-dutyV)*h.vz));
        path.add(point(h,dutyU,dutyV,3,facing));

        if(id==4){
            // The frost port has ice beds rather than covered counters.
            // The night watch moves to the seaward side of the crane.
            path.add(point(h,-24,180,0,h.vz>0?0:180));
        }else{
            // The other ports have a covered counting or fish stall.
            // Follow the T-head and the quay stair rather than cutting
            // across the low landing, then enter around the counter end.
            path.add(point(h,-27,169,1,0));
            path.add(point(h,-14,169,5,0));
            path.add(point(h,-1,169,6,0));
            path.add(point(h,-1,158,7,0));
            path.add(point(h,-1,148,8,0));
            int side=id==5||id==8?1:-1,entrance=stallU+6*side;
            int u=-1;
            while(u!=entrance){
                u+=Math.max(-12,Math.min(12,entrance-u));
                path.add(point(h,u,148,path.size()-1,0));
            }
            path.add(point(h,u,stallV,path.size()-1,0));
            path.add(point(h,stallU,stallV,path.size()-1,h.vz>0?0:180));
        }
        return new Route("harbour/"+id,FOREMAN,path.toArray(Stop[]::new),path.size()-1,4);
    }
    private static Stop point(HarbourPlan h,int u,int v,int parent,float yaw){
        return new Stop(h.x(u,v),v<150?67:66,h.z(u,v),parent,yaw);
    }
}
