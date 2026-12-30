package cn.crownatlas;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static cn.crownatlas.Wayfarer.Role.*;

/** Short errands in the occupied street inside the southern gate. Stops are
 * surveyed foot columns. Every first and last stop is under a different part
 * of an arcade and to one side of the front door. */
final class FootTraffic {
    private FootTraffic(){}

    enum Purpose {
        RUNNER(0, 2, 19, 173, 89),
        FLOWERS(1, 5, 35, 142, 211),
        PEDDLER(2, 8, 42, 232, 109),
        WEAVER(3,11, 67, 146, 182),
        WATER(4,14, 96, 155, 104);

        final String id,stem;
        final int slot,first,home,away;
        Purpose(int n,int slot,int first,int home,int away){
            id="southwalk/"+n;stem="southwalk."+n;
            this.slot=slot;this.first=first;this.home=home;this.away=away;
        }
        Item prop(Wayfarer.Activity state){
            if(state!=WALK&&state!=WORK)return Items.AIR;
            return switch(this){
                case RUNNER -> Items.PAPER;
                case FLOWERS -> Items.POPPY;
                case PEDDLER -> Items.LEATHER;
                case WEAVER -> Items.STRING;
                case WATER -> Items.AIR; // A jointed bucket swings below the palm.
            };
        }
    }

    static Purpose job(String id){
        return switch(id){
            case "southwalk/0" -> Purpose.RUNNER;
            case "southwalk/1" -> Purpose.FLOWERS;
            case "southwalk/2" -> Purpose.PEDDLER;
            case "southwalk/3" -> Purpose.WEAVER;
            case "southwalk/4" -> Purpose.WATER;
            default -> null;
        };
    }

    private static Route errand(Purpose job,Wayfarer.Role role,Stop... path){
        return new Route(job.id,role,path,path.length-1,path.length-2);
    }
    static Route[] routes(){
        return new Route[]{
            // Keep to the east side of the arch, opposite the gate patrol.
            errand(Purpose.RUNNER,COURIER,
                    new Stop(-63,155,-1391,0,90),new Stop(-67,155,-1392,0),
                    new Stop(-68,155,-1388,1),new Stop(-68,155,-1383,2),
                    new Stop(-68,154,-1375,3),new Stop(-68,154,-1367,4),
                    new Stop(-68,154,-1362,5),new Stop(-66,153,-1360,6,0),
                    new Stop(-63,155,-1392,0,90)),
            // Walk along the western frontage to the planter on the barrel.
            errand(Purpose.FLOWERS,HERB,
                    new Stop(-80,155,-1395,0,-90),new Stop(-77,155,-1394,0),
                    new Stop(-77,155,-1402,1),new Stop(-77,155,-1410,2),
                    new Stop(-77,156,-1417,3),new Stop(-77,157,-1423,4),
                    new Stop(-76,158,-1428,5,-90),new Stop(-80,155,-1396,0,-90)),
            // The peddler and water carrier can share the walk north from
            // the two facing houses. Neither depends on the other being here.
            errand(Purpose.PEDDLER,TRAVELLER,
                    new Stop(-63,155,-1402,0,90),new Stop(-68,156,-1404,0),
                    new Stop(-73,155,-1406,1),new Stop(-73,156,-1411,2),
                    new Stop(-73,156,-1417,3),new Stop(-79,156,-1417,4,90),
                    new Stop(-63,155,-1401,0,90)),
            // Reach the signed weaver's shop on its east frontage, not the
            // tailor's public loom across the square. Pass outside the planter.
            errand(Purpose.WEAVER,NETTER,
                    new Stop(-63,156,-1412,0,90),new Stop(-66,156,-1413,0),
                    new Stop(-66,157,-1421,1),new Stop(-66,158,-1429,2),
                    new Stop(-64,159,-1434,3),new Stop(-63,158,-1442,4),
                    new Stop(-62,157,-1450,5),new Stop(-61,157,-1458,6),
                    new Stop(-61,156,-1467,7),new Stop(-64,156,-1468,8,90),
                    new Stop(-63,156,-1411,0,90)),
            // Turn through the small arch before entering the water court.
            errand(Purpose.WATER,HAND,
                    new Stop(-80,155,-1407,0,-90),new Stop(-76,155,-1407,0),
                    new Stop(-71,156,-1409,1),new Stop(-71,156,-1416,2),
                    new Stop(-71,157,-1423,3),new Stop(-71,159,-1430,4),
                    new Stop(-72,159,-1435,5),new Stop(-78,159,-1435,6),
                    new Stop(-78,159,-1440,7),new Stop(-81,159,-1440,8,90),
                    new Stop(-80,155,-1408,0,-90))
        };
    }
}
