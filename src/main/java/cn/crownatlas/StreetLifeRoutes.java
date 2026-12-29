package cn.crownatlas;

import static cn.crownatlas.Wayfarer.Role.*;
import static cn.crownatlas.Wayfarer.Activity.*;

/** Short, bidirectional paths surveyed on the ground. Each stop's parent
 * leads back towards the dry workshop, stall or hill refuge at index zero.
 * Coordinates are floor columns, not commands to reposition a live actor. */
final class StreetLifeRoutes {
    private StreetLifeRoutes(){}

    record Stop(int x,int y,int z,int parent,float facing) {
        Stop(int x,int y,int z,int parent){this(x,y,z,parent,0);}
    }
    record Route(String id,Wayfarer.Role role,Stop[] stops,int night,int outward) {
        // Walk up to the shared fork before taking the other branch. Do not
        // cut diagonally through walls when the weather or destination changes.
        int next(int here,int goal){
            if(here==goal)return here;
            int i=goal;
            while(i>0){
                if(stops[i].parent==here)return i;
                i=stops[i].parent;
            }
            return stops[here].parent;
        }
        int dayGoal(int last){
            if(role==TRAVELLER&&last==outward&&FootTraffic.job(id)==null&&SaltStreet.job(id)==null)
                return stops.length-1;
            return last==0?outward:0;
        }
        Wayfarer.Activity atWork(int node){
            if(SaltStreet.job(id)!=null)return WORK;
            if(FootTraffic.job(id)!=null)return node==0?IDLE:WORK;
            if(role==TRAVELLER)return node==0?REST:IDLE;
            return WORK;
        }
        int pause(int node){
            var coast=SaltStreet.job(id);
            if(coast!=null)return node==0?coast.homePause():coast.awayPause();
            var visitor=FootTraffic.job(id);
            if(visitor!=null)return node==0?visitor.home:visitor.away;
            return switch(role){
                case NETTER -> node==0?350:105;
                case FOREMAN -> node==0?190:280;
                case PORTER -> node==0?135:93;
                case TRAVELLER -> node==0?240:73;
                default -> 100;
            };
        }
    }

    static Route salt(SaltStreet.Job job){
        var h=HarbourPlan.ALL[6];
        Stop[] stops=new Stop[job.night()+1];
        for(int i=0;i<stops.length;i++){
            var p=job.point(i);
            stops[i]=new Stop(h.x(p.u(),p.v()),p.y(),h.z(p.u(),p.v()),job.parent(i),p.yaw());
        }
        return new Route(job.id(),job==SaltStreet.PAN?PORTER:TRAVELLER,stops,job.night(),job.away());
    }

    // Reed Bay has a covered well south of the junction, no dock. The
    // mender carries the net to the water there and lodges across the road.
    static final Route NETS=new Route("reed_netter",NETTER,new Stop[]{
        new Stop(819,69,46,0,90),new Stop(819,69,42,0),
        new Stop(812,69,40,1),new Stop(800,70,40,2),
        new Stop(800,70,53,3),new Stop(800,70,64,4),
        new Stop(800,70,73,5),new Stop(790,70,73,6,0),
        new Stop(818,69,33,1),new Stop(817,69,30,8,30)
    },9,7);

    // Work behind the blue fish counter. Round its north post, walk past
    // the flag, descend the public steps, then turn towards the cargo crane.
    static final Route QUAY=new Route("sail_porter",PORTER,new Stop[]{
        new Stop(2309,67,59,0,-90),new Stop(2309,67,52,0),
        new Stop(2313,67,52,1),new Stop(2313,67,40,2),
        new Stop(2326,66,40,3),new Stop(2339,66,40,4),
        new Stop(2339,66,53,5),new Stop(2339,66,65,6),
        new Stop(2349,66,65,7,180),new Stop(2309,67,61,0,90)
    },9,8);

    // The trail forks beneath the ridge. The traveller uses the graded
    // approach rather than taking a direct line up the retaining wall.
    static final Route RIDGE=new Route("ridge_traveller",TRAVELLER,new Stop[]{
        new Stop(1593,137,66,0,90),new Stop(1593,137,61,0),
        new Stop(1593,133,51,1),new Stop(1593,133,40,2),
        new Stop(1593,133,38,3),new Stop(1600,132,38,4),
        new Stop(1612,130,40,5),new Stop(1621,129,42,6,-75),
        new Stop(1582,134,35,4),new Stop(1570,136,33,8,101)
    },0,7);
}
