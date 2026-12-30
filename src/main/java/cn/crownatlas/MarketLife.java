package cn.crownatlas;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Wayfarer.Role.*;
import static cn.crownatlas.Wayfarer.Activity.*;

/** Workday, props and stable street identities. Points are the centre of a
 * surveyed column and a foot-height hint, never placement instructions for
 * an already visible actor. Each route's last point is its covered night stop. */
final class MarketLife {
    private MarketLife(){}
    enum Job {
        PORTER(0,   500,11400, 48,112, 74),
        SMITH(1,    300,11700, 88,147,148),
        FLETCHER(2, 900,11000, 25,115,172),
        WATCH(3,      0,12500, 17, 81,117),
        TAILOR(4,  1250,10400,117,180,138),
        SCRIBE(5,   750,10700, 68,120,116);

        final String id,stem;
        final int slot,opens,closes,first,home,counter;
        Job(int n,int opens,int closes,int first,int home,int counter){
            id="redwork/"+n;stem="redwork."+n;
            slot=(3*n+1)%20;
            this.opens=opens;this.closes=closes;this.first=first;this.home=home;this.counter=counter;
        }
        boolean closed(long clock){return clock<opens||clock>=closes;}
        int pause(int node){return node==0?home:counter;}
        Wayfarer.Activity atWork(int node){
            // The smith, arrow maker and tailor wait under their eaves
            // between jobs. Only the street counter has the actual tools.
            return switch(this){
                case WATCH -> GUARD;
                case SMITH,FLETCHER,TAILOR -> node==0?IDLE:WORK;
                case PORTER,SCRIBE -> WORK;
            };
        }
        int beat(){
            return switch(this){
                case SMITH -> 35;
                case FLETCHER -> 64;
                case TAILOR -> 56;
                case SCRIBE -> 81;
                default -> 0;
            };
        }
        Item prop(Wayfarer.Activity action){
            if(action!=WALK&&action!=WORK)return Items.AIR;
            return switch(this){
                case FLETCHER -> action==WALK?Items.ARROW:Items.FEATHER;
                case TAILOR -> action==WALK?Items.STRING:Items.SHEARS;
                case SCRIBE -> action==WALK?Items.BOOK:Items.WRITABLE_BOOK;
                default -> Items.AIR;
            };
        }
    }
    static Job job(String id){
        return switch(id){
            case "redwork/0" -> Job.PORTER;
            case "redwork/1" -> Job.SMITH;
            case "redwork/2" -> Job.FLETCHER;
            case "redwork/3" -> Job.WATCH;
            case "redwork/4" -> Job.TAILOR;
            case "redwork/5" -> Job.SCRIBE;
            default -> null;
        };
    }

    // Conversation stops the actor before the client draws a portrait.
    // Compare the real meeting place with the scheduled work and home stops.
    static String opening(Job job,Wayfarer actor){
        if(actor.level().isRaining())return "rain";
        if(LanternRoad.dark(actor.level().getDayTime()))return "night";
        if(job==Job.PORTER)return actor.hauling()?"greet":"empty";
        if(job==Job.WATCH)return "greet";
        var route=StopsAtWork.ROUTES[job.ordinal()];
        var point=route.stops()[route.outward()];
        if(near(actor,point))return job==Job.SCRIBE?"desk":"greet";
        if(job==Job.SCRIBE&&near(actor,route.stops()[0]))return "greet";
        return "walk";
    }

    private static final class StopsAtWork {
        private static final Route[] ROUTES=workers();
    }

    private static boolean near(Wayfarer mob,Stop point){
        return mob.distanceToSqr(point.x()+.5,point.y(),point.z()+.5)<.81;
    }

    private static Route lane(Job job,Wayfarer.Role role,Stop... points){
        return new Route(job.id,role,points,points.length-1,points.length-2);
    }
    static Route[] workers(){
        return new Route[]{
            // South street. Independent shopfronts supply the three islands.
            lane(Job.PORTER,PORTER,
                    new Stop(-31,161,-1506,0,0),new Stop(-34,160,-1506,0),
                    new Stop(-38,160,-1506,1),new Stop(-38,160,-1510,2),
                    new Stop(-40,159,-1510,3,90),new Stop(-30,161,-1506,0,90)),
            lane(Job.SMITH,HAND,
                    new Stop(-31,160,-1525,0,0),new Stop(-35,161,-1525,0),
                    new Stop(-39,161,-1525,1),new Stop(-39,161,-1528,2),
                    new Stop(-40,161,-1528,3,90),new Stop(-30,160,-1525,0,90)),
            lane(Job.FLETCHER,HERB,
                    new Stop(-34,163,-1542,0,90),new Stop(-37,163,-1542,0),
                    new Stop(-38,164,-1544,1),new Stop(-38,164,-1547,2),
                    new Stop(-40,164,-1547,3,90),new Stop(-34,163,-1541,0,90)),
            // One side of the gate arch, leaving its central way clear.
            lane(Job.WATCH,WATCH,
                    new Stop(-75,154,-1368,0,-15),new Stop(-75,155,-1375,0),
                    new Stop(-75,155,-1382,1),new Stop(-75,155,-1389,2),
                    new Stop(-75,155,-1395,3,-115),new Stop(-76,155,-1373,0,-28)),
            // West of the weighing scales. The loom faces the narrow court.
            lane(Job.TAILOR,NETTER,
                    new Stop(-81,161,-1514,0,90),new Stop(-79,161,-1514,0),
                    new Stop(-77,161,-1514,1),new Stop(-77,161,-1517,2,-90),
                    new Stop(-82,161,-1514,0,-90)),
            // Library shelf to the paper desk beside the north alley.
            lane(Job.SCRIBE,COURIER,
                    new Stop(-83,170,-1578,0,-90),new Stop(-83,169,-1572,0),
                    new Stop(-89,169,-1572,1),new Stop(-93,169,-1574,2),
                    new Stop(-96,170,-1576,3,180),new Stop(-84,170,-1578,0,0))
        };
    }
}
