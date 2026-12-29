package cn.crownatlas;

import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Wayfarer.Role.*;

/**
 * Port jobs share the residents' saved schedules and physical movement.
 * Coordinates are (u,v) in each harbour's frame, v increasing seawards.
 * The first day stop is a covered workstation. Rest paths branch from
 * the specified day stop and never shortcut across a counter or a berth.
 */
final class PortWorkday {
    private PortWorkday(){}

    static Route[] workers(){
        return new Route[]{
            // Frost market. Fetch ice past the west timber stacks. The
            // mender works below the lodge on the other side of the quay.
            job(4,PORTER, -1,0, new int[][]{{-31,122},{-31,130},{-39,132},{-40,142},{-42,141}},
                    0,new int[][]{{-34,121}}),
            job(4,NETTER, 0,1, new int[][]{{31,128},{31,134},{26,135},{25,144},{23,149}},
                    0,new int[][]{{31,126},{29,126}}),

            // Take baskets into the store from the west of the slate
            // arcade. The net station is below the east winch.
            job(5,PORTER, -1,0, new int[][]{{-31,121},{-31,129},{-40,132},{-41,139},{-44,140}},
                    0,new int[][]{{-28,121}}),
            job(5,NETTER, 0,1, new int[][]{{31,128},{31,135},{34,141},{36,146},{36,149}},
                    0,new int[][]{{31,126},{29,126}}),

            // Salt pans. Use the gap between the shallow beds, then
            // turn along their sea face. The mender borrows the blue
            // stall's loom and works on the quay below the jars.
            job(6,PORTER, 0,-1, new int[][]{{-25,126},{-25,132},{-23,135},{-23,144},{-16,144}},
                    0,new int[][]{{-25,122}}),
            job(6,NETTER, 0,1, new int[][]{{25,138},{29,139},{30,145},{40,145},{42,149}},
                    0,new int[][]{{27,140}}),

            // Twin masts. The second crane serves the cutter, leaving
            // both gangways free. After work follow the T pier and the
            // eastern stair file back to the covered exchange.
            job(7,PORTER, 1,0, new int[][]{{25,190},{29,190},{29,182},{29,176},{31,174}},
                    2,new int[][]{{29,169},{17,169},{5,169},{2,169},{2,157},{2,147},{2,136},{2,131}}),
            job(7,NETTER, 0,1, new int[][]{{28,138},{34,139},{36,145},{46,145},{48,149}},
                    0,new int[][]{{30,140}}),

            // Jar stacks below the store. Keep clear of the red counting
            // stall and enter the amber gallery between its columns.
            job(8,PORTER, 0,-1, new int[][]{{-31,122},{-31,130},{-27,135},{-25,143},{-19,142}},
                    0,new int[][]{{-34,121}}),
            job(8,NETTER, 0,1, new int[][]{{22,134},{20,138},{16,139},{16,146},{22,149}},
                    0,new int[][]{{25,134}})
        };
    }

    private static Route job(int port,Wayfarer.Role role,int faceU,int faceV,int[][] day,int fork,int[][] rest){
        var h=HarbourPlan.ALL[port];
        var path=new Stop[day.length+rest.length];
        for(int i=0;i<path.length;i++){
            var p=i<day.length?day[i]:rest[i-day.length];
            int parent=i==day.length?fork:Math.max(0,i-1);
            int u=i==day.length-1?faceU:0,v=i==day.length-1?faceV:1;
            float yaw=(float)Math.toDegrees(Math.atan2(-u*h.ux-v*h.vx,u*h.uz+v*h.vz));
            path[i]=new Stop(h.x(p[0],p[1]),p[1]<150?67:66,h.z(p[0],p[1]),parent,yaw);
        }
        String id=(role==PORTER?"quayload/":"netshop/")+port;
        return new Route(id,role,path,path.length-1,day.length-1);
    }
}
