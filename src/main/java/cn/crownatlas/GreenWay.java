package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Wayfarer.Role.*;
import static cn.crownatlas.PilgrimWay.trace;

/** The western cart road, from the Green village inn to Reed Bay's
 * smithy. The signboard lies in a lay-by above the two wetland spans. */
final class GreenWay {
    private GreenWay(){}
    static final int COUNT=3;
    static final String GREEN="greenwork/0",REED="reedwork/0";
    static final int OLD_SHELTER=7,HOME=10;

    // HouseRooms, east cottage. The north side of this brown bed is
    // partitioned off. Vanilla stands the owner at the end of the footboard.
    static HouseholdPlan.Bedside cottage(){
        return new HouseholdPlan.Bedside(HOME,List.of(
                new Vec3(7.5,82,19.5),new Vec3(8.5,83,19.5),
                new Vec3(10.5,83,19.5),new Vec3(12.5,83,19.5),
                new Vec3(21.5,83,19.5),new Vec3(21.5,83,17.5),new Vec3(22.5,83,17.5)),
                new BlockPos(24,83,17),Direction.EAST,false);
    }

    // Only the server constructs a timetable. Skin and dialogue lookup
    // must never cause a client to initialise the world generator.
    private static final class Plan {
        static final PilgrimWay[] LANES={survey(0),survey(1),survey(2)};
    }
    static PilgrimWay road(int i){return Plan.LANES[i];}
    static Wayfarer.Role role(int i){
        return switch(i){case 0 -> COURIER; case 1 -> TRAVELLER; case 2 -> HERB;
            default -> throw new IllegalArgumentException("unknown road traveller");};
    }
    static String id(int i){return "greenroad/"+i;}
    static double pace(int i){return i==0?.086:i==1?.075:.059;}
    static double start(int i){
        return switch(i){
            case 0 -> road(i).phase(276,true);
            case 1 -> road(i).phase(158,false);
            case 2 -> road(i).phase(643,true);
            default -> throw new IllegalArgumentException("unknown road traveller");
        };
    }
    private static PilgrimWay survey(int i){
        var g=Atlas.graph;
        var from=g.towns.get(0).gate(Routes.E);
        var to=g.towns.get(3).gate(Routes.W);
        int west=18+2*i,board=385+2*i,east=779+2*i;
        var line=new ArrayList<PilgrimWay.Point>();
        trace(line,west,11);
        trace(line,west,2);
        trace(line,28,0);
        trace(line,from.x(),from.z());
        boolean started=false;
        int rest=-1;
        for(var leg:g.legs){
            if(!started){
                if(leg.offset()!=0||!leg.a().equals(from)||leg.dx()<=0)continue;
                started=true;
            }
            if(!leg.a().equals(from))break;
            from=leg.b();
            if(Math.round(from.x())==386){
                trace(line,board-2,11);
                trace(line,board,7);
                rest=line.size()-1;
                trace(line,board+2,12);
            }else trace(line,from.x(),from.z());
            if(from.equals(to)&&rest>0){
                trace(line,east,38);
                trace(line,east,30);
                return new PilgrimWay(line,rest,pace(i)*(94+37*i));
            }
        }
        throw new IllegalStateException("missing cart road or signboard");
    }

    static Route[] locals(){
        return new Route[]{
            // Hay store, crossroads, then the barrels outside the inn.
            new Route(GREEN,PORTER,new Stop[]{
                new Stop(17,82,-10,0,145),new Stop(17,82,-6,0),
                new Stop(6,82,-6,1),new Stop(4,82,0,2),
                new Stop(-4,82,0,3),new Stop(-5,82,8,4),
                new Stop(-5,82,14,5,90),new Stop(19,82,-10,0,-15),
                // Keep 0..7 intact for old saves. Take the verge from the
                // crossroads to the bottom of the cottage's single stair.
                new Stop(4,82,8,3),new Stop(4,82,19,8),new Stop(7,82,19,9,-90)
            },HOME,6),
            // Detached from the mender's route east of the central well.
            new Route(REED,HERB,new Stop[]{
                new Stop(779,70,49,0,90),new Stop(779,70,43,0),
                new Stop(789,70,43,1),new Stop(795,70,43,2),
                new Stop(795,70,52,3),new Stop(795,70,56,4,90),
                new Stop(782,70,49,0,-20)
            },6,5)
        };
    }
    static String ask(String id){
        return switch(id){
            case "greenroad/0","greenroad/1","greenroad/2" -> "askGreenWay";
            case PackRoad.GUIDE -> "askMuleWay";
            case ThroughWay.ID -> "askThroughWay";
            case NorthWay.POST,NorthWay.PACK -> "askNorthWay";
            case GREEN -> "askGreenMarket";
            case REED -> "askReedMarket";
            default -> null;
        };
    }
}
