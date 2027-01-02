package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import static cn.crownatlas.AtlasSmoke.*;

/** One new preset world per journey. No spawn probe, relocation or camera
 * flight. Inventory fixtures belong only to explicitly scoped QA routes. */
final class AtlasSmokeRyeRun {
    private static final List<String> REQUIRED=List.of("rye_entry","rye_hired","rye_fork","rye_action","rye_result");
    private final AtlasSmokeRye driver;
    private final AtlasSmokeRoadGuard guard;
    private final AtlasSmokeRoadLane lane;
    private final AtlasSmokeRegional regional;
    private final List<String> frames;
    private final String route;
    private final UUID player;
    private final HashSet<String> saved=new HashSet<>();
    private CompletableFuture<Boolean> writing;
    private String label;
    private int required;
    private volatile IllegalStateException fault;

    static FirstStop doorstep(String name){
        return switch(name){
            case AtlasSmokePreflight.RIDGE_BEACON -> FirstStop.SANDFORD;
            case "regional_wheat","regional_seed",AtlasSmokePreflight.SEED_RELAY,AtlasSmokePreflight.SHEAF_MOUNT,
                AtlasSmokePreflight.SHEAF_ARROWS,AtlasSmokePreflight.SHEAF_RIDE,AtlasSmokePreflight.SAND_NEWS,AtlasSmokePreflight.SAND_INTEL,
                    AtlasSmokePreflight.CAIRN,AtlasSmokePreflight.CAPITAL_LOCKER -> FirstStop.WHEAT;
            case "regional_copper","regional_pad",AtlasSmokePreflight.COPPER_LOCKER,AtlasSmokePreflight.QUARRY -> FirstStop.COPPER;
            case AtlasSmokePreflight.SOUTH_PACKET,AtlasSmokePreflight.SOUTH_RETURN,AtlasSmokePreflight.SOUTH_WINGS,AtlasSmokePreflight.BAY_BOW,AtlasSmokePreflight.RIVER_DUEL,AtlasSmokePreflight.BOLT_PASSAGE,AtlasSmokePreflight.BOLT_VOYAGE -> FirstStop.SOUTHBAY;
            case AtlasSmokePreflight.BEND,AtlasSmokePreflight.BEND_WARN,AtlasSmokePreflight.BEND_BARTER -> FirstStop.SANDFORD;
            case AtlasSmokePreflight.WEST_LAMP,AtlasSmokePreflight.WEST_PASS,AtlasSmokePreflight.WEST_RIDER,AtlasSmokePreflight.WEST_HORN,AtlasSmokePreflight.WEST_SCOUT,AtlasSmokePreflight.WEST_CAMP,AtlasSmokePreflight.WEST_YIELD,AtlasSmokePreflight.WEST_GUIDE,AtlasSmokePreflight.WEST_RALLY,AtlasSmokePreflight.WEST_BATTLE,AtlasSmokePreflight.WEST_JOIN,AtlasSmokePreflight.WEST_WING,AtlasSmokePreflight.WEST_FLAG,AtlasSmokePreflight.WEST_RELIC,AtlasSmokePreflight.WEST_DAWN,AtlasSmokePreflight.WEST_CROSS,AtlasSmokePreflight.WEST_PACK,AtlasSmokePreflight.WEST_POST_ROAD,AtlasSmokePreflight.WEST_BEARING,AtlasSmokePreflight.WEST_TRANSFER,AtlasSmokePreflight.WEST_TRADE,AtlasSmokePreflight.WEST_VOLLEY,AtlasSmokePreflight.BEND_AID,AtlasSmokePreflight.WEST_BYPASS,AtlasSmokePreflight.WEST_DETOUR,AtlasSmokePreflight.WEST_RELAY,AtlasSmokePreflight.BATTLE_MARK,AtlasSmokePreflight.SAND_FIELD,AtlasSmokePreflight.SAND_JOIN,AtlasSmokePreflight.SAND_HIRE,
                    AtlasSmokePreflight.SAND_RESERVE,AtlasSmokePreflight.SAND_FLANK,AtlasSmokePreflight.ABBEY_BOW,AtlasSmokePreflight.ABBEY_RANGE,AtlasSmokePreflight.STALK,AtlasSmokePreflight.FLEECE,
                    AtlasSmokePreflight.SAND_WAGON,AtlasSmokePreflight.SAND_SUPPLY,AtlasSmokePreflight.SAND_AID,AtlasSmokePreflight.SAND_MARCH,AtlasSmokePreflight.SAND_RELIEF,AtlasSmokePreflight.BENCH_LINE,AtlasSmokePreflight.BENCH_HOST,AtlasSmokePreflight.STRESS_48,AtlasSmokePreflight.STRESS_96,AtlasSmokePreflight.ARROW_EXIT,AtlasSmokePreflight.SAND_PACT,AtlasSmokePreflight.SAND_SCOPE -> FirstStop.SANDFORD;
            case AtlasSmokePreflight.SPINDLE_DOWN,AtlasSmokePreflight.SPINDLE_REST,AtlasSmokePreflight.WATER_GUIDE,
                    AtlasSmokePreflight.PACKET_CALL -> FirstStop.VINEYARD;
            case AtlasSmokePreflight.EAST_SKIFF,AtlasSmokePreflight.SHOAL -> FirstStop.AMBERFORD;
            case AtlasSmokePreflight.SPAN_OUT -> FirstStop.WHITEPORT;
            case AtlasSmokePreflight.SPAN_BACK -> FirstStop.SOUTHBAY;
            case AtlasSmokePreflight.SPINDLE_UP,AtlasSmokePreflight.DELTA_DOWN,AtlasSmokePreflight.SPINDLE_COACH,AtlasSmokePreflight.CANVAS_DROP,AtlasSmokePreflight.RALLY -> FirstStop.SPINDLE;
            case AtlasSmokePreflight.DELTA_UP,AtlasSmokePreflight.BEACON,AtlasSmokePreflight.CAPE_WINGS,AtlasSmokePreflight.CAPE_BOW,AtlasSmokePreflight.CAPE_SHOOT,AtlasSmokePreflight.CAPE_GUARD,AtlasSmokePreflight.CAPE_BOLTS -> FirstStop.CAPE;
            default -> AtlasSmokePreflight.reed(name)?FirstStop.REED:null;
        };
    }
    private static void checkOrigin(ServerPlayer p,View view){
        var level=p.serverLevel();
        var start=doorstep(view.name());
        if(start==null)start=FirstStop.MAIN;
        var pos=start.feet();
        check(level.getChunkSource().getGenerator() instanceof MapGenerator gen&&gen.start==start&&
                level.getSharedSpawnPos().equals(pos)&&p.blockPosition().equals(pos)&&
                Math.abs(Mth.wrapDegrees(level.getSharedSpawnAngle()-view.yaw()))<.5&&
                p.position().distanceToSqr(view.x(),view.y(),view.z())<.0001&&p.onGround()&&
                !p.isPassenger()&&!p.getAbilities().flying&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==(AtlasSmokePreflight.survival(view.name())?
                        GameType.SURVIVAL:GameType.ADVENTURE),"wrong "+start.id+" spawn "+p.position());
    }
    static Mark origin(ServerPlayer p,View view){
        checkOrigin(p,view);
        var level=p.serverLevel();
        var ground=AtlasSmokeField.ground(level,p.getX(),p.getZ());
        check(ground.clear()&&!ground.wet()&&Math.abs(ground.y()-view.y())<.001,"unsafe spawn "+ground);
        log((AtlasSmokePreflight.rye(view.name())?"ESCORT":"REGIONAL")+"_SPAWN route="+view.name()+" original="+p.position()+" initialYaw="+p.getYRot()+" mode="+p.gameMode.getGameModeForPlayer()+" ground="+ground.block());
        if(!AtlasSmokePreflight.naturalClock(view.name()))level.setDayTime(view.time());
        return new Mark(view,p.position(),ground,false);
    }
    AtlasSmokeRyeRun(ServerPlayer p,Mark mark,Path save,String scratch,long seed){
        checkOrigin(p,mark.view());
        check(!p.serverLevel().isRaining()&&!p.serverLevel().isThundering()&&
                p.serverLevel().getDayTime()==(AtlasSmokePreflight.naturalClock(mark.view().name())?
                        p.serverLevel().getGameTime():mark.view().time())&&
                Math.abs(Mth.wrapDegrees(p.getYRot()-mark.view().yaw()))<.5,"expected clear morning and preset yaw");
        player=p.getUUID();
        route=mark.view().name();
        guard=route.equals("rye_rearm")?new AtlasSmokeRoadGuard(p,new AtlasSmokeRearm(p,save,scratch,seed)):
                route.equals("rye_guard")?new AtlasSmokeRoadGuard(p,null):null;
        lane=route.equals("rye_lane")?new AtlasSmokeRoadLane(p,save,scratch):null;
        regional=switch(route){
            case AtlasSmokePreflight.BEACON -> new AtlasSmokeCapeBeacon(p,save,scratch,seed);
            case AtlasSmokePreflight.CAPE_WINGS -> new AtlasSmokeCapeWings(p,save,scratch,seed);
            case AtlasSmokePreflight.CAPE_BOW -> new AtlasSmokeCapeBow(p);
            case AtlasSmokePreflight.CAPE_SHOOT -> new AtlasSmokeCapeShoot(p,save,scratch,seed);
            case AtlasSmokePreflight.CAPE_GUARD -> new AtlasSmokeCapeGuard(p,save,scratch,seed);
            case AtlasSmokePreflight.CAPE_BOLTS -> new AtlasSmokeCapeBolts(p,save,scratch,seed);
            case "regional_wheat","regional_copper" -> new AtlasSmokeSoutheast(p,route.equals("regional_wheat"));
            case "regional_seed","regional_pad" -> new AtlasSmokeMarchParcel(p,route.equals("regional_seed"));
            case AtlasSmokePreflight.SEED_RELAY -> new AtlasSmokeSeedRelay(p,save,scratch,seed);
            case AtlasSmokePreflight.SHEAF_MOUNT -> new AtlasSmokeSheafMount(p,save,scratch,seed,null);
            case AtlasSmokePreflight.SHEAF_RIDE -> new AtlasSmokeSheafRide(p,save,scratch,seed);
            case AtlasSmokePreflight.SHEAF_ARROWS -> new AtlasSmokeSheafMount(p,save,scratch,seed,new AtlasSmokeGoldArrows());
            case AtlasSmokePreflight.CAIRN -> new AtlasSmokeCairn(p);
            case "regional_house" -> new AtlasSmokeHouse(p,save,scratch,seed);
            case "regional_oak_seat" -> new AtlasSmokeOakSeat(p,save,scratch,seed);
            case "regional_house_display" -> new AtlasSmokeHouse(p,save,scratch,seed,false,new AtlasSmokeHouseDisplay());
            case "regional_house_legacy" -> new AtlasSmokeHouseLegacy(p,save,scratch,seed);
            case AtlasSmokePreflight.EARN_HOME -> new AtlasSmokeHouse(p,save,scratch,seed,true);
            case "regional_house_estate" -> new AtlasSmokeHouseEstate(p,save,scratch,seed);
            case "regional_saddle" -> new AtlasSmokeSaddle(p,save,scratch,seed);
            case AtlasSmokePreflight.PASSING -> new AtlasSmokeEscortPassing(p,save,scratch,seed);
            case "regional_saddlebags" -> new AtlasSmokeSaddle(p,save,scratch,seed,new AtlasSmokeSaddlebags());
            case "regional_land" -> new AtlasSmokeSaddle(p,save,scratch,seed,new AtlasSmokeLandTrade());
            case AtlasSmokePreflight.LEAD -> new AtlasSmokeFarrier(p,save,scratch,seed);
            case "regional_iron" -> new AtlasSmokeSaddle(p,save,scratch,seed,new AtlasSmokeLandTrade(true));
            case "regional_order" -> new AtlasSmokeOrder(p,save,scratch,seed);
            case "regional_estate" -> new AtlasSmokeEstate(p,save,scratch,seed);
            case AtlasSmokePreflight.BIRCH_OFFICE -> new AtlasSmokeBirchOffice(p,save,scratch,seed);
            case AtlasSmokePreflight.BIRCH_AID -> new AtlasSmokeBirchOffice(p,save,scratch,seed,true);
            case AtlasSmokePreflight.BELFRY -> new AtlasSmokeBelfry(p,save,scratch,seed);
            case "regional_asking" -> new AtlasSmokeAsking(p);
            case "regional_east_coach" -> new AtlasSmokeEastCoach(p);
            case AtlasSmokePreflight.CANVAS_SPAN -> new AtlasSmokeCanvasSpan(p,save,scratch,seed);
            case AtlasSmokePreflight.CANVAS_RELAY -> new AtlasSmokeCanvasRelay(p,save,scratch,seed);
            case AtlasSmokePreflight.RALLY,AtlasSmokePreflight.RALLY_RELAY ->
                    new AtlasSmokeRally(p,save,scratch,seed,mark.view().name().equals(AtlasSmokePreflight.RALLY_RELAY));
            case "regional_lake_trial" -> new AtlasSmokeLakeTrial(p,save,scratch,seed);
            case "regional_lake_wings" -> new AtlasSmokeLakeTrial(p,save,scratch,seed,new AtlasSmokeLakeWings());
            case AtlasSmokePreflight.RIVER_DUEL -> new AtlasSmokeRiverDuel(p,save,scratch,seed);
            case AtlasSmokePreflight.BOLT_PASSAGE -> new AtlasSmokeBoltPassage(p,save,scratch,seed);
            case AtlasSmokePreflight.BOLT_VOYAGE -> new AtlasSmokeBoltVoyage(p,save,scratch,seed);
            case AtlasSmokePreflight.BAY_BOW -> new AtlasSmokeBayBow(p);
            case AtlasSmokePreflight.SOUTH_WINGS -> new AtlasSmokeSouthWings(p,save,scratch,seed);
            case AtlasSmokePreflight.SPINDLE_REST -> new AtlasSmokeSpindleRest(p);
            case AtlasSmokePreflight.PACKET_CALL -> new AtlasSmokePacketCall(p,save,scratch,seed);
            case AtlasSmokePreflight.SPINDLE_COACH -> new AtlasSmokeSpindleCoach(p);
            case AtlasSmokePreflight.CANVAS_TAKE -> new AtlasSmokeCanvas(p,false);
            case AtlasSmokePreflight.CANVAS_DROP -> new AtlasSmokeCanvas(p,true);
            case AtlasSmokePreflight.SPAN_OUT,AtlasSmokePreflight.SPAN_BACK ->
                    new AtlasSmokeLakeSpan(p,save,scratch,seed,route.equals(AtlasSmokePreflight.SPAN_BACK));
            case AtlasSmokePreflight.WATER_GUIDE -> new AtlasSmokeWaterGuide(p);
            case AtlasSmokePreflight.DELTA_UP,AtlasSmokePreflight.DELTA_DOWN ->
                    new AtlasSmokeDelta(p,save,scratch,seed,route.equals(AtlasSmokePreflight.DELTA_UP));
            case AtlasSmokePreflight.SPINDLE_UP,AtlasSmokePreflight.SPINDLE_DOWN ->
                    new AtlasSmokeSpindle(p,route.equals(AtlasSmokePreflight.SPINDLE_UP));
            case AtlasSmokePreflight.SOUTH_PACKET,AtlasSmokePreflight.SOUTH_RETURN ->
                    new AtlasSmokeSouthPacket(p,save,scratch,seed,route.equals(AtlasSmokePreflight.SOUTH_RETURN));
            case "regional_skiff" -> new AtlasSmokeSkiff(p);
            case "regional_harbour_skiff" -> new AtlasSmokeHarbourSkiff(p);
            case AtlasSmokePreflight.EAST_SKIFF -> new AtlasSmokeEastSkiff(p,save,scratch,seed);
            case AtlasSmokePreflight.SHOAL -> new AtlasSmokeShoalBridge(p,save,scratch,seed);
            case AtlasSmokePreflight.FEN -> new AtlasSmokeFenSkiff(p,save,scratch,seed);
            case AtlasSmokePreflight.BRACE -> new AtlasSmokeBrace(p);
            case AtlasSmokePreflight.FORK_BLADE -> new AtlasSmokeForkBlade(p);
            case AtlasSmokePreflight.DUEL,AtlasSmokePreflight.DUEL_EVADE,AtlasSmokePreflight.DUEL_SHIELD,AtlasSmokePreflight.DUEL_PROBE,AtlasSmokePreflight.DUEL_RUSH,
                    AtlasSmokePreflight.DUEL_AGAIN,AtlasSmokePreflight.DUEL_WAIT ->
                    new AtlasSmokeIronDuel(p,route,save,scratch,seed);
            case AtlasSmokePreflight.EAST_REVIVE -> new AtlasSmokeEastRevive(p,scratch);
            case AtlasSmokePreflight.EAST_EFFORT -> new AtlasSmokeEastEffort(p,save,scratch,seed);
            case AtlasSmokePreflight.ROAD_QUIET -> new AtlasSmokeRoadQuiet(p);
            case AtlasSmokePreflight.HOME_SHOP -> new AtlasSmokeHomeShop(p,save,scratch,seed);
            case AtlasSmokePreflight.CAMP_NIGHT -> new AtlasSmokeCampNight(p,save,scratch,seed);
            case AtlasSmokePreflight.QUARRY -> new AtlasSmokeQuarry(p,save,scratch,seed);
            case AtlasSmokePreflight.FEN_WATCH -> new AtlasSmokeFenWatch(p,save,scratch,seed);
            case AtlasSmokePreflight.FEN_SIGNAL -> new AtlasSmokeFenWatch(p,save,scratch,seed,new AtlasSmokeFenSignal());
            case "regional_skiff_island" -> new AtlasSmokeHarbourSkiff(p,new AtlasSmokeSkiffIsland(save,scratch,seed));
            case "regional_works" -> new AtlasSmokeWorks(p,save,scratch,seed);
            case "regional_relief" -> new AtlasSmokePatrol(p);
            case "regional_front","regional_front_join" -> new AtlasSmokeFront(p,route.equals("regional_front_join"));
            case "regional_front_pass" -> AtlasSmokeFront.passing(p,save,scratch,seed);
            case "regional_front_food" -> new AtlasSmokeFront(p,save,scratch,seed);
            case "regional_front_service","regional_front_fare" ->
                    AtlasSmokeFront.service(p,save,scratch,seed,route.equals("regional_front_fare"));
            case "regional_front_pay" -> AtlasSmokeFront.pay(p,save,scratch,seed);
            case "regional_front_post" -> new AtlasSmokeFrontPost(p,save,scratch,seed);
            case "regional_front_bows" -> new AtlasSmokeFrontBows(p,save,scratch,seed);
            case AtlasSmokePreflight.REED_MARK -> new AtlasSmokeReedMark(p);
            case AtlasSmokePreflight.REED_APPEAL -> new AtlasSmokeReedAppeal(p,save,scratch,seed);
            case "regional_front_muster" -> new AtlasSmokeFrontMuster(p,save,scratch,seed);
            case "regional_front_captain" -> new AtlasSmokeFrontCaptain(p,save,scratch,seed);
            case AtlasSmokePreflight.PATROL_ORDER -> new AtlasSmokePatrolOrder(p,save,scratch,seed);
            case AtlasSmokePreflight.PATROL_ADVANCE -> new AtlasSmokePatrolAdvance(p,save,scratch,seed);
            case AtlasSmokePreflight.PATROL_SCOUT -> new AtlasSmokePatrolScout(p,save,scratch,seed);
            case AtlasSmokePreflight.PATROL_EXIT -> new AtlasSmokePatrolExit(p,save,scratch,seed);
            case AtlasSmokePreflight.PATROL_BOW -> new AtlasSmokePatrolBow(p,save,scratch,seed);
            case AtlasSmokePreflight.PATROL_SUPPLY,AtlasSmokePreflight.PATROL_REARM ->
                    new AtlasSmokePatrolSupply(p,save,scratch,seed,route.equals(AtlasSmokePreflight.PATROL_REARM));
            case AtlasSmokePreflight.PATROL_SCREEN -> new AtlasSmokePatrolBow(p,save,scratch,seed,true);
            case "regional_front_patrol" -> new AtlasSmokeFrontPatrol(p,save,scratch,seed);
            case "regional_front_rescue" -> new AtlasSmokeFrontPatrol(p,save,scratch,seed,true);
            case "regional_front_field" -> new AtlasSmokeFrontField(p,save,scratch,seed);
            case AtlasSmokePreflight.SAND_FIELD -> new AtlasSmokeSandField(p,save,scratch,seed);
            case AtlasSmokePreflight.BATTLE_MARK -> new AtlasSmokeBattleMark(p);
            case AtlasSmokePreflight.SAND_PACT -> new AtlasSmokeSandPact(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_RELAY -> new AtlasSmokeWestRelay(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_DETOUR -> new AtlasSmokeWestDetour(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_JOIN -> new AtlasSmokeWestJoin(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_TRANSFER -> new AtlasSmokeWestTransfer(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_DAWN -> new AtlasSmokeWestDawn(p);
            case AtlasSmokePreflight.WEST_CROSS -> new AtlasSmokeWestDawn(p,new AtlasSmokeWestCross());
            case AtlasSmokePreflight.WEST_PACK,AtlasSmokePreflight.WEST_POST_ROAD ->
                    new AtlasSmokeWestPack(p,save,scratch,seed,route.equals(AtlasSmokePreflight.WEST_PACK));
            case AtlasSmokePreflight.WEST_BEARING -> new AtlasSmokeWestBearing(p);
            case AtlasSmokePreflight.WEST_WING -> new AtlasSmokeWestJoin(p,save,scratch,seed,true);
            case AtlasSmokePreflight.WEST_RELIC -> AtlasSmokeWestJoin.relic(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_FLAG -> AtlasSmokeWestJoin.flag(p,save,scratch,seed);
            case AtlasSmokePreflight.BEND_AID -> new AtlasSmokeBendAid(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_VOLLEY -> new AtlasSmokeWestVolley(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_TRADE -> new AtlasSmokeWestTrade(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_GUIDE -> new AtlasSmokeWestGuide(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_BATTLE -> new AtlasSmokeWestBattle(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_RALLY -> new AtlasSmokeWestRally(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_BYPASS -> new AtlasSmokeWestBattle(p,save,scratch,seed,new AtlasSmokeWestBypass());
            case AtlasSmokePreflight.BEND -> new AtlasSmokeBend(p,save,scratch,seed,false);
            case AtlasSmokePreflight.BEND_WARN -> new AtlasSmokeBend(p,save,scratch,seed,true);
            case AtlasSmokePreflight.BEND_BARTER -> new AtlasSmokeBend(p,save,scratch,seed,true,new AtlasSmokePannier());
            case AtlasSmokePreflight.WEST_LAMP -> new AtlasSmokeWestPass(p,true);
            case AtlasSmokePreflight.WEST_PASS -> new AtlasSmokeWestPass(p,false);
            case AtlasSmokePreflight.WEST_CAMP -> new AtlasSmokeWestCamp(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_SCOUT -> new AtlasSmokeWestScout(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_HORN -> new AtlasSmokeWestHorn(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_RIDER -> new AtlasSmokeWestRider(p,save,scratch,seed);
            case AtlasSmokePreflight.WEST_YIELD -> new AtlasSmokeWestRider(p,save,scratch,seed,new AtlasSmokeWestYield());
            case AtlasSmokePreflight.SAND_MARCH -> new AtlasSmokeSandMarch(p,save,scratch,seed);
            case AtlasSmokePreflight.RIDGE_BEACON -> new AtlasSmokeRidgeBeacon(p);
            case AtlasSmokePreflight.BENCH_LINE,AtlasSmokePreflight.BENCH_HOST -> new AtlasSmokeArmyBench(p,save,scratch,seed,route);
            case AtlasSmokePreflight.STRESS_48,AtlasSmokePreflight.STRESS_96 -> new AtlasSmokeArmyStress(p,save,scratch,seed,route);
            case AtlasSmokePreflight.SAND_RELIEF -> new AtlasSmokeSandRelief(p,save,scratch,seed);
            case AtlasSmokePreflight.ARROW_EXIT -> new AtlasSmokeSandRelief(p,save,scratch,seed,new AtlasSmokeArrowExit());
            case AtlasSmokePreflight.SAND_SCOPE -> new AtlasSmokeSandScope(p);
            case AtlasSmokePreflight.SAND_AID -> new AtlasSmokeSandAid(p,save,scratch,seed);
            case AtlasSmokePreflight.SAND_JOIN -> new AtlasSmokeSandJoin(p);
            case AtlasSmokePreflight.ABBEY_BOW -> new AtlasSmokeAbbey(p,save,scratch,seed);
            case AtlasSmokePreflight.ABBEY_RANGE -> new AtlasSmokeAbbey(p,save,scratch,seed,true);
            case AtlasSmokePreflight.STALK -> new AtlasSmokeAbbey(p,save,scratch,seed,new AtlasSmokeStalk(p,save,scratch,seed));
            case AtlasSmokePreflight.FLEECE -> new AtlasSmokeFleece(p,save,scratch,seed);
            case AtlasSmokePreflight.SAND_WAGON -> new AtlasSmokeFleece(p,save,scratch,seed,new AtlasSmokeSandWagon());
            case AtlasSmokePreflight.SAND_SUPPLY -> new AtlasSmokeSandSupply(p,save,scratch,seed);
            case AtlasSmokePreflight.SAND_HIRE -> new AtlasSmokeSandJoin(p,save,scratch,seed);
            case AtlasSmokePreflight.SAND_NEWS -> new AtlasSmokeSandNews(p,save,scratch,seed);
            case AtlasSmokePreflight.SAND_INTEL -> new AtlasSmokeSandIntel(p,save,scratch,seed);
            case AtlasSmokePreflight.SAND_RESERVE -> new AtlasSmokeSandReserve(p,save,scratch,seed);
            case AtlasSmokePreflight.SAND_FLANK -> new AtlasSmokeSandReserve(p,save,scratch,seed,true);
            case "regional_coach" -> new AtlasSmokeCoach(p);
            case "regional_vault" -> new AtlasSmokeReedVault(p,save,scratch,seed);
            case "regional_vault_guard" -> new AtlasSmokeReedVault(p,save,scratch,seed,true,false);
            case "regional_vault_watch" -> new AtlasSmokeReedVault(p,save,scratch,seed,false,true);
            case "regional_vault_reply" -> new AtlasSmokeReedVault(p,save,scratch,seed,false,true).testResponse();
            case "regional_west" -> new AtlasSmokeWest(p);
            case "regional_load" -> new AtlasSmokeLoad(p);
            case "regional_charter" -> new AtlasSmokeCharter(p);
            case "regional_wild" -> new AtlasSmokeWild(p);
            case "regional_inn" -> new AtlasSmokeInn(p);
            case "regional_locker","regional_reed_locker" -> new AtlasSmokeLocker(p,save,scratch,seed,
                    route.equals("regional_reed_locker"));
            case AtlasSmokePreflight.CAPITAL_LOCKER -> new AtlasSmokeLocker(p,save,scratch,seed,InnLocker.Site.WHEAT);
            case AtlasSmokePreflight.COPPER_LOCKER -> new AtlasSmokeLocker(p,save,scratch,seed,InnLocker.Site.COPPER);
            case "regional_reeve" -> new AtlasSmokeReeve(p);
            case "regional_village" -> new AtlasSmokeVillage(p,save,scratch);
            case "regional_bridge" -> new AtlasSmokeBridgeTrip(p);
            case "regional_home" -> new AtlasSmokeGreenHome(p,save,scratch);
            case "regional_grain" -> new AtlasSmokeGrainBoard(p,save,scratch,seed);
            case "regional_tracks_east" -> new AtlasSmokeTracksEast(p);
            case "regional_warning" -> new AtlasSmokeWarning(p,save,scratch,seed,new AtlasSmokeTracksEast(p));
            case "regional_tracks_report" -> new AtlasSmokeWarning(p,save,scratch,seed,new AtlasSmokeTracksReport(p,save,scratch,seed));
            case "regional_picket" -> new AtlasSmokePicket(p);
            case AtlasSmokePreflight.BOUNTY -> new AtlasSmokeBounty(p,save,scratch,seed);
            case "regional_guide" -> new AtlasSmokeGuide(p);
            case "regional_stride" -> new AtlasSmokeStride(p);
            case "regional_tracks" -> new AtlasSmokeTracks(p,save,scratch,seed);
            case "regional_hunt" -> new AtlasSmokeHunt(p,save,scratch,seed);
            case "regional_company" -> new AtlasSmokeHunt(p,save,scratch,seed,new AtlasSmokeCompany(p));
            case AtlasSmokePreflight.HOLD -> new AtlasSmokeCompanionHold(p,save,scratch,seed);
            case AtlasSmokePreflight.TRAIL -> new AtlasSmokeCompanionTrail(p,save,scratch,seed);
            case AtlasSmokePreflight.LORE -> new AtlasSmokeTrailLore(p,save,scratch,seed);
            case AtlasSmokePreflight.CACHE -> new AtlasSmokeCompanionCache(p,save,scratch,seed);
            case AtlasSmokePreflight.WATCH -> new AtlasSmokeCompanionWatch(p,save,scratch,seed);
            case "regional_day" -> new AtlasSmokeRoadDay(p,save,scratch,seed);
            case "regional_shops" -> new AtlasSmokeWorkshops(p);
            case "regional_patrol","regional_march" -> new AtlasSmokeFreeMarch(p,save,scratch,seed,
                    route.equals("regional_patrol"),EscortLedger.Act.FOLLOW,EscortLedger.Act.STAND_DOWN,
                    EscortWire.View::following);
            case "regional_map" -> new AtlasSmokeRegionalMap(p);
            case "regional_block" -> new AtlasSmokeRegionalBlock(p,save,scratch);
            default -> null;
        };
        frames=regional!=null?List.copyOf(regional.frames()):lane!=null?AtlasSmokeRoadLane.FRAMES:REQUIRED;
        check(!frames.isEmpty(),"no required photos "+route);
        driver=guard==null&&lane==null&&regional==null?new AtlasSmokeRye(p,route,save,scratch,seed):null;
    }
    void fallen(ServerPlayer p,RoadFighter f){if(guard!=null)guard.fallen(p,f);else if(driver!=null)driver.fallen(p,f);
        else if(regional instanceof AtlasSmokeEastRevive test)test.fallen(p,f);
    }
    boolean atServerEnd(){return regional instanceof AtlasSmokeIronDuel||regional instanceof AtlasSmokeBrace||regional instanceof AtlasSmokeEastRevive||regional instanceof AtlasSmokeEastEffort||regional instanceof AtlasSmokeRoadQuiet||regional instanceof AtlasSmokeDelta||regional instanceof AtlasSmokeTracks||regional instanceof AtlasSmokeWarning||regional instanceof AtlasSmokeEastCoach||regional instanceof AtlasSmokeCanvas||regional instanceof AtlasSmokeFront||regional instanceof AtlasSmokeFrontBows||
            regional instanceof AtlasSmokeBounty||regional instanceof AtlasSmokeForkBlade||regional instanceof AtlasSmokeOakSeat||
            regional instanceof AtlasSmokeFrontCaptain||regional instanceof AtlasSmokeFrontPatrol||regional instanceof AtlasSmokePatrolOrder||regional instanceof AtlasSmokePatrolAdvance||regional instanceof AtlasSmokePatrolScout||regional instanceof AtlasSmokePatrolExit||regional instanceof AtlasSmokePatrolBow||regional instanceof AtlasSmokeFrontMuster||regional instanceof AtlasSmokeReedAppeal||regional instanceof AtlasSmokeFrontField||
            regional instanceof AtlasSmokeWestDawn||regional instanceof AtlasSmokeWestBearing||regional instanceof AtlasSmokeWestHorn||regional instanceof AtlasSmokeWestScout||regional instanceof AtlasSmokeWestCamp||regional instanceof AtlasSmokeWestPack||
            regional instanceof AtlasSmokePatrolSupply||regional instanceof AtlasSmokeReedMark||
            regional instanceof AtlasSmokeBattleMark||regional instanceof AtlasSmokeSandField||regional instanceof AtlasSmokeSandPact||regional instanceof AtlasSmokeSandAid||regional instanceof AtlasSmokeSandMarch||regional instanceof AtlasSmokeWestPass||regional instanceof AtlasSmokeWestRider||regional instanceof AtlasSmokeWestGuide||regional instanceof AtlasSmokeWestRally||regional instanceof AtlasSmokeWestDetour||regional instanceof AtlasSmokeWestRelay||regional instanceof AtlasSmokeWestTrade||regional instanceof AtlasSmokeWestVolley||regional instanceof AtlasSmokeBendAid||regional instanceof AtlasSmokeWestTransfer||regional instanceof AtlasSmokeWestJoin||regional instanceof AtlasSmokeWestBattle||regional instanceof AtlasSmokeArmyStress||regional instanceof AtlasSmokeArmyBench||regional instanceof AtlasSmokeSandRelief||regional instanceof AtlasSmokeSandJoin||regional instanceof AtlasSmokeSandReserve||regional instanceof AtlasSmokeSandNews||regional instanceof AtlasSmokeSandIntel||regional instanceof AtlasSmokeAbbey||regional instanceof AtlasSmokeFleece||regional instanceof AtlasSmokeSandSupply||
            regional instanceof AtlasSmokeFrontPost||regional instanceof AtlasSmokeEscortPassing||regional instanceof AtlasSmokePacketCall||regional instanceof AtlasSmokeLakeSpan||regional instanceof AtlasSmokeCapeBeacon||regional instanceof AtlasSmokeCapeBow||regional instanceof AtlasSmokeCapeShoot||regional instanceof AtlasSmokeCapeGuard||
            regional instanceof AtlasSmokeTrailLore||regional instanceof AtlasSmokeCompanionWatch||regional instanceof AtlasSmokeCanvasSpan||regional instanceof AtlasSmokeCanvasRelay||regional instanceof AtlasSmokeRally||
            regional instanceof AtlasSmokeFarrier||regional instanceof AtlasSmokeEastSkiff||regional instanceof AtlasSmokeShoalBridge||regional instanceof AtlasSmokeHarbourSkiff||regional instanceof AtlasSmokeFenSkiff||regional instanceof AtlasSmokeFenWatch||
            regional instanceof AtlasSmokeBend||regional instanceof AtlasSmokeBelfry||regional instanceof AtlasSmokeSoutheast||regional instanceof AtlasSmokeCairn||regional instanceof AtlasSmokeSpindleCoach||
            regional instanceof AtlasSmokeMarchParcel||regional instanceof AtlasSmokeSeedRelay||regional instanceof AtlasSmokeSheafMount||regional instanceof AtlasSmokeSheafRide||
            regional instanceof AtlasSmokeRidgeBeacon||regional instanceof AtlasSmokeLakeTrial||
            regional instanceof AtlasSmokeCapeWings||regional instanceof AtlasSmokeCapeBolts||regional instanceof AtlasSmokeBoltPassage||regional instanceof AtlasSmokeBoltVoyage||regional instanceof AtlasSmokeRiverDuel||regional instanceof AtlasSmokeBayBow||regional instanceof AtlasSmokeSouthPacket||regional instanceof AtlasSmokeSouthWings||regional instanceof AtlasSmokeSpindle||regional instanceof AtlasSmokeSpindleRest;}
    void sample(ServerPlayer p){
        if(fault!=null||!player.equals(p.getUUID()))return;
        try{if(regional!=null)regional.sample(p);else if(lane!=null)lane.sample(p);else if(guard!=null)guard.sample(p);else driver.sample(p);}
        catch(RuntimeException|AssertionError ex){fault=new IllegalStateException("escort sample "+route,ex);}
    }
    private boolean capture(Minecraft mc,String key){
        if(writing==null){
            String pattern=regional==null?"rye_[a-z0-9_]{1,48}":"regional_[a-z0-9_]{1,48}";
            check(key!=null&&key.matches(pattern)&&!saved.contains(key),"duplicate or unsafe frame "+key);
            if(frames.contains(key))
                check(required<frames.size()&&frames.get(required).equals(key),"escort frame out of order "+key);
            label=key;
            writing=AtlasSmokePackTurn.capture(mc,AtlasSmokeSeries.photo(route,label));
        }
        check(label.equals(key),"escort frame changed before write");
        if(!writing.isDone())return false;
        check(writing.join(),"missing escort frame "+key);
        saved.add(label);
        if(frames.contains(label))required++;
        log((regional==null?"ESCORT":"REGIONAL")+"_SHOT route="+route+" label="+label);
        writing=null;
        return true;
    }
    boolean drive(Minecraft mc){
        if(fault!=null)throw fault;
        if(regional!=null)return regional.drive(mc,this::capture);
        if(lane!=null)return lane.drive(mc,this::capture);
        return guard!=null?guard.drive(mc,this::capture):driver.drive(mc,this::capture);
    }
    int verify(ServerPlayer p){
        if(fault!=null)throw fault;
        check(player.equals(p.getUUID())&&writing==null&&required==frames.size(),"incomplete escort evidence "+route);
        if(regional!=null)regional.verify(p);else if(lane!=null)lane.verify(p);else if(guard!=null)guard.verify(p);else driver.verify(p);
        log((regional==null?"ESCORT":"REGIONAL")+"_OK route="+route+" shots="+saved.size());
        return saved.size();
    }
}
