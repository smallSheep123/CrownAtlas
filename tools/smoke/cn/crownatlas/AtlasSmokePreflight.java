package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** The survey's actual parser, without Forge, a world, or a Gradle daemon.
 * Run with tools/RunSurvey.ps1 -PreflightOnly -Route NAME [-NextWorld ...].
 * The normal in-game parser still runs before the server is created. */
final class AtlasSmokePreflight {
    private AtlasSmokePreflight(){}
    // Keep the escort selectors independent of the game/Forge controllers.
    private static final Set<String> RYE=Set.of("rye_rearm","rye_safe","rye_battle","rye_flee","rye_loss","rye_free","rye_slain","rye_bow","rye_guard","rye_lane","rye_mail","rye_loot","rye_use");
    static final String EARN_HOME="regional_house_earned";
    static final String PASSING="regional_escort_passing";
    static final String SOUTH_PACKET="regional_south_packet",SOUTH_RETURN="regional_south_return";
    static final String SPINDLE_REST="regional_spindle_rest";
    static final String LEAD="regional_coach_horse";
    static final String EAST_SKIFF="regional_east_skiff";
    static final String SHOAL="regional_shoal_bridge";
    static final String SPAN_OUT="regional_span_out",SPAN_BACK="regional_span_back";
    static final String RALLY="regional_rally",RALLY_RELAY="regional_rally_relay";
    static final String CANVAS_SPAN="regional_canvas_span",CANVAS_RELAY="regional_canvas_relay";
    static final String PACKET_CALL="regional_packet_call";
    static final String SPINDLE_COACH="regional_spindle_coach";
    static final String CANVAS_TAKE="regional_canvas_take",CANVAS_DROP="regional_canvas_drop";
    static final String WATER_GUIDE="regional_water_guide";
    static final String SPINDLE_DOWN="regional_spindle_down",SPINDLE_UP="regional_spindle_up";
    static final String DELTA_DOWN="regional_delta_down",DELTA_UP="regional_delta_up";
    static final String BEACON="regional_cape_beacon",CAPE_WINGS="regional_cape_wings",CAPE_BOW="regional_cape_bow",CAPE_SHOOT="regional_cape_shoot",CAPE_GUARD="regional_cape_guard",CAPE_BOLTS="regional_cape_bolts";
    static final String ABBEY_BOW="regional_abbey_bow",ABBEY_RANGE="regional_abbey_range",STALK="regional_abbey_stalk",FLEECE="regional_abbey_fleece";
    static final String SAND_MARCH="regional_sand_march",WEST_LAMP="regional_west_lamp",WEST_PASS="regional_west_pass",WEST_RIDER="regional_west_rider",WEST_HORN="regional_west_horn",WEST_SCOUT="regional_west_scout",WEST_CAMP="regional_west_camp",WEST_YIELD="regional_west_yield",WEST_GUIDE="regional_west_guide",WEST_RALLY="regional_west_rally",
            WEST_DETOUR="regional_west_detour",WEST_RELAY="regional_west_relay",WEST_BATTLE="regional_west_battle",WEST_JOIN="regional_west_join",WEST_WING="regional_west_wing",WEST_FLAG="regional_west_flag",WEST_PACK="regional_west_pack",WEST_POST_ROAD="regional_west_post_road",WEST_RELIC="regional_west_relic",WEST_DAWN="regional_west_dawn",WEST_CROSS="regional_west_cross",WEST_BEARING="regional_west_bearing",WEST_TRANSFER="regional_west_transfer",WEST_TRADE="regional_west_trade",WEST_VOLLEY="regional_west_volley",BEND_AID="regional_bend_aid",WEST_BYPASS="regional_west_bypass";
    static final String BENCH_LINE="regional_bench_line",BENCH_HOST="regional_bench_host";
    static final String STRESS_48="regional_stress_48",STRESS_96="regional_stress_96";
    static final String SAND_RELIEF="regional_sand_relief";
    static final String ARROW_EXIT="regional_arrow_exit";
    static final String BATTLE_MARK="regional_battle_mark";
    static final String SAND_SCOPE="regional_sand_scope";
    static final String SAND_AID="regional_sand_aid";
    static final String SAND_WAGON="regional_sand_wagon",SAND_SUPPLY="regional_sand_supply";
    static final String SAND_HIRE="regional_sand_hire";
    static final String SAND_NEWS="regional_sand_news";
    static final String SAND_INTEL="regional_sand_intel";
    static final String SAND_FLANK="regional_sand_flank";
    static final String SAND_RESERVE="regional_sand_reserve";
    static final String SAND_JOIN="regional_sand_join";
    static final String SAND_FIELD="regional_sand_field",SAND_PACT="regional_sand_pact";
    static final String SOUTH_WINGS="regional_south_wings";
    static final String BAY_BOW="regional_bay_bow";
    static final String RIVER_DUEL="regional_river_duel";
    static final String BOLT_PASSAGE="regional_bolt_passage",BOLT_VOYAGE="regional_bolt_voyage";
    static boolean south(String name){return SOUTH_PACKET.equals(name)||SOUTH_RETURN.equals(name)||SOUTH_WINGS.equals(name)||BAY_BOW.equals(name)||RIVER_DUEL.equals(name)||BOLT_PASSAGE.equals(name)||BOLT_VOYAGE.equals(name);}
    static final String SEED_RELAY="regional_seed_relay";
    static final String SHEAF_MOUNT="regional_sheaf_mount",SHEAF_ARROWS="regional_sheaf_arrows",SHEAF_RIDE="regional_sheaf_ride",CAIRN="regional_cairn";
    static boolean delta(String name){return DELTA_DOWN.equals(name)||DELTA_UP.equals(name)||BEACON.equals(name)||CAPE_BOW.equals(name)||CAPE_GUARD.equals(name)||CAPE_BOLTS.equals(name)||CAPE_SHOOT.equals(name)||CAPE_WINGS.equals(name);}
    static final String CACHE="regional_companion_cache";
    static final String HOLD="regional_companion_hold",TRAIL="regional_companion_trail",WATCH="regional_companion_watch";
    static final String LORE="regional_trail_lore";
    static final String PATROL_ORDER="regional_patrol_order",PATROL_SCOUT="regional_patrol_scout",PATROL_EXIT="regional_patrol_exit";
    static final String PATROL_ADVANCE="regional_patrol_advance";
    static final String PATROL_BOW="regional_patrol_bow",PATROL_SCREEN="regional_patrol_screen";
    static final String PATROL_SUPPLY="regional_patrol_supply",PATROL_REARM="regional_patrol_rearm";
    static final String QUARRY="regional_quarry";
    static final String EAST_REVIVE="regional_east_revive",EAST_EFFORT="regional_east_effort",ROAD_QUIET="regional_road_quiet",BRACE="regional_brace";
    static final String BOUNTY="regional_bounty";
    static final String FORK_BLADE="regional_fork_blade";
    static final String DUEL="regional_duel",DUEL_EVADE="regional_duel_evade",DUEL_SHIELD="regional_duel_shield",DUEL_PROBE="regional_duel_probe",DUEL_RUSH="regional_duel_rush";
    static final String DUEL_AGAIN="regional_duel_again",DUEL_WAIT="regional_duel_wait";
    static final String HOME_SHOP="regional_home_shop";
    static final String BEND="regional_bend",BEND_WARN="regional_bend_warn",BEND_BARTER="regional_bend_barter";
    static final String CAMP_NIGHT="regional_camp_night";
    static final String FEN="regional_fen_skiff",FEN_WATCH="regional_fen_watch",FEN_SIGNAL="regional_fen_signal";
    static final String CAPITAL_LOCKER="regional_capital_locker",COPPER_LOCKER="regional_copper_locker";
    static final String BIRCH_OFFICE="regional_birch_office",BIRCH_AID="regional_birch_relief";
    static final String BELFRY="regional_belfry";
    static final String RIDGE_BEACON="regional_ridge_beacon";
    static boolean naturalClock(String name){return RIDGE_BEACON.equals(name)||FORK_BLADE.equals(name)||REED_MARK.equals(name)||BELFRY.equals(name)||LEAD.equals(name)||PATROL_ORDER.equals(name)||PATROL_SCOUT.equals(name)||PATROL_EXIT.equals(name)||PATROL_SUPPLY.equals(name)||PATROL_REARM.equals(name)||PATROL_BOW.equals(name)||PATROL_ADVANCE.equals(name)||PATROL_SCREEN.equals(name)||EAST_SKIFF.equals(name)||SHOAL.equals(name)||HOME_SHOP.equals(name)||EAST_REVIVE.equals(name)||EAST_EFFORT.equals(name)||ROAD_QUIET.equals(name)||BRACE.equals(name)||BOUNTY.equals(name)||DUEL.equals(name)||DUEL_EVADE.equals(name)||DUEL_SHIELD.equals(name)||DUEL_PROBE.equals(name)||DUEL_RUSH.equals(name)||DUEL_AGAIN.equals(name)||DUEL_WAIT.equals(name)||QUARRY.equals(name)||CAPITAL_LOCKER.equals(name)||COPPER_LOCKER.equals(name)||RALLY.equals(name)||RALLY_RELAY.equals(name)||FEN.equals(name)||FEN_WATCH.equals(name)||FEN_SIGNAL.equals(name)||CANVAS_RELAY.equals(name)||CANVAS_SPAN.equals(name)||CANVAS_TAKE.equals(name)||CANVAS_DROP.equals(name)||SPAN_OUT.equals(name)||SPAN_BACK.equals(name)||PASSING.equals(name)||PACKET_CALL.equals(name)||delta(name)||HOLD.equals(name)||TRAIL.equals(name)||LORE.equals(name)||CACHE.equals(name)||WATCH.equals(name)||EARN_HOME.equals(name)||SEED_RELAY.equals(name)||SHEAF_MOUNT.equals(name)||SHEAF_ARROWS.equals(name)||SHEAF_RIDE.equals(name)||CAIRN.equals(name)||south(name)||SPINDLE_DOWN.equals(name)||SPINDLE_UP.equals(name)||SPINDLE_REST.equals(name)||SPINDLE_COACH.equals(name)||WATER_GUIDE.equals(name)||SAND_PACT.equals(name)||SAND_FIELD.equals(name)||SAND_JOIN.equals(name)||SAND_HIRE.equals(name)||SAND_RESERVE.equals(name)||SAND_FLANK.equals(name)||SAND_NEWS.equals(name)||SAND_INTEL.equals(name)||ABBEY_BOW.equals(name)||ABBEY_RANGE.equals(name)||STALK.equals(name)||FLEECE.equals(name)||SAND_WAGON.equals(name)||SAND_SUPPLY.equals(name)||SAND_AID.equals(name)||BATTLE_MARK.equals(name)||BEND.equals(name)||BEND_WARN.equals(name)||BEND_BARTER.equals(name)||WEST_PASS.equals(name)||WEST_RIDER.equals(name)||WEST_HORN.equals(name)||WEST_SCOUT.equals(name)||WEST_CAMP.equals(name)||WEST_YIELD.equals(name)||WEST_GUIDE.equals(name)||WEST_RALLY.equals(name)||WEST_DETOUR.equals(name)||WEST_RELAY.equals(name)||WEST_BYPASS.equals(name)||WEST_TRADE.equals(name)||WEST_VOLLEY.equals(name)||BEND_AID.equals(name)||WEST_JOIN.equals(name)||WEST_WING.equals(name)||WEST_FLAG.equals(name)||WEST_PACK.equals(name)||WEST_POST_ROAD.equals(name)||WEST_RELIC.equals(name)||WEST_DAWN.equals(name)||WEST_CROSS.equals(name)||WEST_BEARING.equals(name)||WEST_TRANSFER.equals(name)||WEST_BATTLE.equals(name)||SAND_MARCH.equals(name)||BENCH_LINE.equals(name)||BENCH_HOST.equals(name)||STRESS_48.equals(name)||STRESS_96.equals(name)||ARROW_EXIT.equals(name)||SAND_RELIEF.equals(name)||SAND_SCOPE.equals(name);}
    private static final Set<String> REGIONAL=Set.of("regional_warning","regional_tracks_report","regional_tracks_east","regional_tracks","regional_saddle","regional_saddlebags","regional_land","regional_iron",LEAD,"regional_order","regional_estate",BIRCH_OFFICE,BIRCH_AID,"regional_works","regional_relief","regional_asking","regional_house","regional_oak_seat","regional_house_display","regional_house_legacy",EARN_HOME,"regional_house_estate","regional_east_coach","regional_coach","regional_map","regional_block",
            CAPITAL_LOCKER,COPPER_LOCKER,BELFRY,FORK_BLADE,RIDGE_BEACON,
            PASSING,"regional_west","regional_load","regional_charter","regional_wild","regional_inn","regional_locker","regional_reeve","regional_skiff","regional_harbour_skiff","regional_skiff_island","regional_village","regional_bridge","regional_home","regional_grain",
            "regional_picket","regional_guide","regional_shops","regional_patrol","regional_march","regional_day","regional_hunt","regional_company",HOLD,TRAIL,LORE,CAPE_BOLTS,BOLT_PASSAGE,BOLT_VOYAGE,CACHE,WATCH,"regional_stride","regional_front_food","regional_front_pass",
            "regional_wheat","regional_copper","regional_seed",SHEAF_MOUNT,SHEAF_ARROWS,SHEAF_RIDE,CAIRN,"regional_pad",QUARRY,CAMP_NIGHT,EAST_SKIFF,SHOAL,HOME_SHOP,EAST_REVIVE,EAST_EFFORT,ROAD_QUIET,BRACE,BOUNTY,DUEL,DUEL_EVADE,DUEL_SHIELD,DUEL_PROBE,DUEL_RUSH,DUEL_AGAIN,DUEL_WAIT,SEED_RELAY,"regional_lake_trial","regional_lake_wings",SOUTH_PACKET,SOUTH_RETURN,SOUTH_WINGS,BAY_BOW,RIVER_DUEL,SAND_FIELD,SAND_PACT,SAND_JOIN,SAND_HIRE,SAND_RESERVE,SAND_FLANK,SAND_NEWS,SAND_INTEL,ABBEY_BOW,ABBEY_RANGE,STALK,FLEECE,SAND_WAGON,SAND_SUPPLY,SAND_AID,SAND_MARCH,BATTLE_MARK,BEND,BEND_WARN,BEND_BARTER,WEST_LAMP,WEST_PASS,WEST_RIDER,WEST_HORN,WEST_SCOUT,WEST_CAMP,WEST_YIELD,WEST_GUIDE,WEST_RALLY,WEST_DETOUR,WEST_RELAY,WEST_BYPASS,WEST_TRADE,WEST_VOLLEY,BEND_AID,WEST_JOIN,WEST_WING,WEST_FLAG,WEST_PACK,WEST_POST_ROAD,WEST_RELIC,WEST_DAWN,WEST_CROSS,WEST_BEARING,WEST_TRANSFER,WEST_BATTLE,SAND_RELIEF,BENCH_LINE,BENCH_HOST,STRESS_48,STRESS_96,ARROW_EXIT,SAND_SCOPE,SPINDLE_DOWN,SPINDLE_UP,SPINDLE_REST,SPINDLE_COACH,CANVAS_TAKE,CANVAS_DROP,WATER_GUIDE,DELTA_DOWN,DELTA_UP,PACKET_CALL,SPAN_OUT,SPAN_BACK,CANVAS_SPAN,CANVAS_RELAY,BEACON,CAPE_WINGS,CAPE_BOW,CAPE_SHOOT,CAPE_GUARD,RALLY,RALLY_RELAY);
    static boolean rye(String name){return RYE.contains(name);}
    static boolean vault(String name){return name.equals("regional_vault")||name.equals("regional_vault_guard")||name.equals("regional_vault_watch")||name.equals("regional_vault_reply");}
    static final String REED_MARK="regional_reed_mark";
    static final String REED_APPEAL="regional_reed_appeal";
    static boolean reed(String name){return REED_MARK.equals(name)||REED_APPEAL.equals(name)||PATROL_ORDER.equals(name)||PATROL_SCOUT.equals(name)||PATROL_EXIT.equals(name)||PATROL_SUPPLY.equals(name)||PATROL_REARM.equals(name)||PATROL_BOW.equals(name)||PATROL_ADVANCE.equals(name)||PATROL_SCREEN.equals(name)||FEN.equals(name)||FEN_WATCH.equals(name)||FEN_SIGNAL.equals(name)||vault(name)||name.equals("regional_reed_locker")||name.equals("regional_front")||name.equals("regional_front_join")||
            name.equals("regional_front_service")||name.equals("regional_front_pay")||name.equals("regional_front_post")||name.equals("regional_front_fare")||name.equals("regional_front_bows")||
            name.equals("regional_front_muster")||name.equals("regional_front_captain")||name.equals("regional_front_patrol")||name.equals("regional_front_rescue")||name.equals("regional_front_field");}
    static boolean fromMain(String name){return rye(name)||REGIONAL.contains(name)||reed(name);}
    static boolean survival(String name){
        if(RIDGE_BEACON.equals(name))return true;
        if(BELFRY.equals(name)||FORK_BLADE.equals(name)||name.equals("regional_front_pass"))return true;
        return switch(name){
            case DELTA_DOWN,DELTA_UP,SPINDLE_COACH,CANVAS_TAKE,CANVAS_DROP,PACKET_CALL,EAST_SKIFF,SHOAL,SPAN_OUT,SPAN_BACK,CANVAS_SPAN,CANVAS_RELAY,BEACON,CAPE_WINGS,CAPE_BOW,CAPE_SHOOT,CAPE_GUARD,CAPE_BOLTS,RALLY,RALLY_RELAY->true;
            case "regional_tracks","regional_tracks_east","regional_warning","regional_tracks_report"->true;
            case "regional_wheat","regional_copper","regional_seed",SHEAF_MOUNT,SHEAF_ARROWS,SHEAF_RIDE,CAIRN,"regional_pad",QUARRY,CAMP_NIGHT,HOME_SHOP,EAST_REVIVE,EAST_EFFORT,ROAD_QUIET,BRACE,BOUNTY,DUEL,DUEL_EVADE,DUEL_SHIELD,DUEL_PROBE,DUEL_RUSH,DUEL_AGAIN,DUEL_WAIT,SEED_RELAY,"regional_lake_trial","regional_lake_wings",SOUTH_PACKET,SOUTH_RETURN,SOUTH_WINGS,BAY_BOW,RIVER_DUEL,BOLT_PASSAGE,BOLT_VOYAGE,SAND_FIELD,SAND_PACT,SAND_JOIN,SAND_HIRE,SAND_RESERVE,SAND_FLANK,SAND_NEWS,SAND_INTEL,ABBEY_BOW,ABBEY_RANGE,STALK,FLEECE,SAND_WAGON,SAND_SUPPLY,SAND_AID,SAND_MARCH,BATTLE_MARK,BEND,BEND_WARN,BEND_BARTER,WEST_LAMP,WEST_PASS,WEST_RIDER,WEST_HORN,WEST_SCOUT,WEST_CAMP,WEST_YIELD,WEST_GUIDE,WEST_RALLY,WEST_DETOUR,WEST_RELAY,WEST_BYPASS,WEST_TRADE,WEST_VOLLEY,BEND_AID,WEST_JOIN,WEST_WING,WEST_FLAG,WEST_PACK,WEST_POST_ROAD,WEST_RELIC,WEST_DAWN,WEST_CROSS,WEST_BEARING,WEST_TRANSFER,WEST_BATTLE,SAND_RELIEF,BENCH_LINE,BENCH_HOST,STRESS_48,STRESS_96,ARROW_EXIT,SAND_SCOPE,SPINDLE_DOWN,SPINDLE_UP,SPINDLE_REST,WATER_GUIDE->true;
            case REED_MARK,REED_APPEAL,PASSING,FEN,FEN_WATCH,FEN_SIGNAL,"regional_reed_locker",CAPITAL_LOCKER,COPPER_LOCKER->true;
            case "regional_saddle","regional_saddlebags","regional_land","regional_iron",LEAD,"regional_order","regional_estate",BIRCH_OFFICE,BIRCH_AID,"regional_works","regional_relief","regional_asking","regional_house","regional_oak_seat","regional_house_display","regional_house_legacy",EARN_HOME,"regional_house_estate","regional_east_coach","rye_free","rye_mail","rye_loot","rye_use","regional_charter","regional_picket","regional_village","regional_bridge","regional_home","regional_grain",
                    "regional_patrol","regional_march","regional_day","regional_hunt","regional_company",HOLD,TRAIL,LORE,CACHE,WATCH,"regional_stride"->true;
            case "regional_vault","regional_vault_guard","regional_vault_watch","regional_vault_reply","regional_locker","regional_reeve","regional_skiff","regional_harbour_skiff","regional_skiff_island"->true;
            case "regional_front","regional_front_join","regional_front_food","regional_front_service","regional_front_pay","regional_front_post","regional_front_fare","regional_front_bows","regional_front_muster","regional_front_captain","regional_front_patrol",PATROL_ORDER,PATROL_ADVANCE,PATROL_SCOUT,PATROL_EXIT,PATROL_SUPPLY,PATROL_REARM,PATROL_BOW,PATROL_SCREEN,"regional_front_rescue","regional_front_field"->true;
            default->false;
        };
    }
    // These are standalone native salt-spawn controllers. A multi-row table
    // instead passes through the numbered landfall inspector, which cannot
    // interpret a command name. Do not accept a generic offing_* exemption.
    private static final Set<String> OFFING=Set.of("offing_helm","offing_hand","offing_passage","offing_parry",
            "offing_cover","offing_defeat","offing_crate","offing_resume");
    private static final Set<String> HELM=Set.of("helm_salt","helm_posts","helm_abandon","helm_handoff",
            "helm_shoal","helm_signal","helm_bindings","helm_freight","helm_passenger");
    private static final Set<String> RATIONS=Set.of("sky_ration_walk","sky_ration_apple","rain_ration_crane",
            "sky_ration_roof","sky_ration_closed");
    private static void require(boolean ok,String key){
        if(!ok)throw new IllegalArgumentException("Reserved survey tag or invalid setup: "+key);
    }
    private static int index(String name,String field,int first,int last){
        require(field.matches("[0-9]+"),name);
        int k=Integer.parseInt(field);
        require(k>=first&&k<=last,name);
        return k;
    }
    private static void suffix(String name,String stem,int first,int last){
        if(name.startsWith(stem))index(name,name.substring(stem.length()),first,last);
    }
    // Names below share an existing controller or an integer-indexed fixture.
    // Ordinary artistic camera names remain free. Never generate terrain to
    // preflight a table. Physical access remains a separate in-game check.
    static void tag(View v){
        String s=v.name();
        if(WEST_LAMP.equals(s))
            require(v.equals(new View(s,11721.5,71,8124.5,AtlasSmokeViews.Height.EXACT,0,0,18000,false,0,32)),s);
        else if(CAMP_NIGHT.equals(s))
            require(v.equals(new View(s,.5,84,64.5,AtlasSmokeViews.Height.EXACT,180,0,12600,false,0,32)),s);
        else if(BIRCH_OFFICE.equals(s)||BIRCH_AID.equals(s))
            require(v.equals(new View(s,.5,84,64.5,AtlasSmokeViews.Height.EXACT,180,0,9200,false,0,32)),s);
        else if(reed(s))
            require(v.equals(new View(s,746.5,70,42.5,AtlasSmokeViews.Height.EXACT,110,0,1500,false,0,32)),s);
        else if(RIDGE_BEACON.equals(s)||SAND_FIELD.equals(s)||SAND_PACT.equals(s)||SAND_JOIN.equals(s)||SAND_HIRE.equals(s)||SAND_RESERVE.equals(s)||SAND_FLANK.equals(s)||ABBEY_BOW.equals(s)||ABBEY_RANGE.equals(s)||STALK.equals(s)||FLEECE.equals(s)||SAND_WAGON.equals(s)||SAND_SUPPLY.equals(s)||SAND_AID.equals(s)||BATTLE_MARK.equals(s)||BEND.equals(s)||BEND_WARN.equals(s)||BEND_BARTER.equals(s)||WEST_PASS.equals(s)||WEST_RIDER.equals(s)||WEST_HORN.equals(s)||WEST_SCOUT.equals(s)||WEST_CAMP.equals(s)||WEST_YIELD.equals(s)||WEST_GUIDE.equals(s)||WEST_RALLY.equals(s)||WEST_DETOUR.equals(s)||WEST_RELAY.equals(s)||WEST_BYPASS.equals(s)||WEST_TRADE.equals(s)||WEST_VOLLEY.equals(s)||BEND_AID.equals(s)||WEST_JOIN.equals(s)||WEST_WING.equals(s)||WEST_FLAG.equals(s)||WEST_PACK.equals(s)||WEST_POST_ROAD.equals(s)||WEST_RELIC.equals(s)||WEST_DAWN.equals(s)||WEST_CROSS.equals(s)||WEST_BEARING.equals(s)||WEST_TRANSFER.equals(s)||WEST_BATTLE.equals(s)||SAND_MARCH.equals(s)||SAND_RELIEF.equals(s)||BENCH_LINE.equals(s)||BENCH_HOST.equals(s)||STRESS_48.equals(s)||STRESS_96.equals(s)||ARROW_EXIT.equals(s)||SAND_SCOPE.equals(s))
            require(v.equals(new View(s,11721.5,71,8124.5,AtlasSmokeViews.Height.EXACT,0,0,1500,false,0,32)),s);
        else if(delta(s)){
            boolean up=DELTA_UP.equals(s)||BEACON.equals(s)||CAPE_BOW.equals(s)||CAPE_GUARD.equals(s)||CAPE_BOLTS.equals(s)||CAPE_SHOOT.equals(s)||CAPE_WINGS.equals(s);
            require(v.equals(new View(s,up?5569.5:5370.5,66,up?15514.5:8528.5,AtlasSmokeViews.Height.EXACT,-90,0,1500,false,0,32)),s);
        }
        else if(SPINDLE_DOWN.equals(s)||SPINDLE_UP.equals(s)||SPINDLE_REST.equals(s)||SPINDLE_COACH.equals(s)||RALLY.equals(s)||CANVAS_DROP.equals(s)||WATER_GUIDE.equals(s)||PACKET_CALL.equals(s)){
            boolean up=SPINDLE_UP.equals(s)||SPINDLE_COACH.equals(s)||RALLY.equals(s)||CANVAS_DROP.equals(s);
            require(v.equals(new View(s,up?5370.5:5687.5,66,up?8528.5:2754.5,AtlasSmokeViews.Height.EXACT,-90,0,1500,false,0,32)),s);
        }
        else if(EAST_SKIFF.equals(s)||SHOAL.equals(s))
            require(v.equals(new View(s,9362.5,66,-469.5,AtlasSmokeViews.Height.EXACT,90,0,1500,false,0,32)),s);
        else if(SPAN_OUT.equals(s))
            require(v.equals(new View(s,2339.5,66,38.5,AtlasSmokeViews.Height.EXACT,180,0,1500,false,0,32)),s);
        else if(south(s)||SPAN_BACK.equals(s))
            require(v.equals(new View(s,6553.5,66,2329.5,AtlasSmokeViews.Height.EXACT,180,0,1500,false,0,32)),s);
        else if(s.equals("regional_wheat")||s.equals("regional_seed")||s.equals(SEED_RELAY)||s.equals(SHEAF_MOUNT)||s.equals(SHEAF_ARROWS)||s.equals(SHEAF_RIDE)||s.equals(CAIRN)||s.equals(SAND_NEWS)||s.equals(SAND_INTEL)||s.equals(CAPITAL_LOCKER))
            require(v.equals(new View(s,7746.5,107,8782.5,AtlasSmokeViews.Height.EXACT,90,0,1500,false,0,32)),s);
        else if(s.equals("regional_copper")||s.equals("regional_pad")||s.equals(QUARRY)||s.equals(COPPER_LOCKER))
            require(v.equals(new View(s,12047.5,82,10956.5,AtlasSmokeViews.Height.EXACT,180,0,1500,false,0,32)),s);
        else if(s.startsWith("rye_")||s.startsWith("regional_"))
            require(fromMain(s)&&v.equals(new View(s,.5,84,64.5,AtlasSmokeViews.Height.EXACT,180,0,1500,false,0,32)),s);
        if(s.equals("berth_block")||s.equals("berth_salt")||s.equals("berth_risk")||s.equals("berth_rejoin")||s.equals("bill_salt"))
            require(v.equals(new View(s,-16394.5,66,11973.5,AtlasSmokeViews.Height.EXACT,-90,0,1500,false,0,32)),s);
        suffix(s,"shoal_",1,8);
        suffix(s,"boat_glow_",1,8);
        suffix(s,"boat_home_",0,8);
        suffix(s,"survey_",0,167);
        suffix(s,"audit_",0,126);
        suffix(s,"woodlot_",0,4);
        suffix(s,"under_",0,10);
        suffix(s,"outlet_",0,10);
        suffix(s,"trestle_",0,1325);
        suffix(s,"stop_",0,1325);
        if(!OFFING.contains(s))suffix(s,"offing_",1,27);
        if(s.startsWith("helm_"))require(HELM.contains(s),s);
        if(s.startsWith("rain_ration_")||s.startsWith("sky_ration_"))require(RATIONS.contains(s),s);
        if(s.startsWith("mile_")){
            String[] a=s.split("_",-1);
            require(a.length==3,s);
            for(int i=1;i<=2;i++)require(a[i].matches("-?[0-9]+")&&Math.abs((long)Integer.parseInt(a[i]))<=29_999_000,s);
        }
        if(s.startsWith("stall_")||s.startsWith("sky_citizens_")){
            String[] a=s.split("_",-1);
            int first=s.startsWith("stall_")?1:2;
            require(a.length==first+2,s);
            index(s,a[first],0,167);
            index(s,a[first+1],0,first==1?2:1);
        }
        if(s.startsWith("sky_counter_")||s.startsWith("rain_counter_")){
            String[] a=s.split("_",-1);
            require(a.length==5&&!a[4].isBlank(),s);
            index(s,a[2],0,167);index(s,a[3],0,2);
        }
        if(s.contains("_workday_"))require(s.matches("(sky|rain)_workday_[4-8]_(day|rain|night|loop)"),s);
        if(s.contains("_pierrun_"))require(s.matches("(sky|rain)_pierrun_[4-8]_(lift|low|roof|ask)"),s);
        if(s.startsWith("sky_port_")||s.startsWith("rain_port_"))require(s.matches("(sky|rain)_port_[4-8]_(day|rain|night)"),s);
    }
    static void plan(List<View> views){
        int steering=0,orders=0;
        boolean shift=false;
        for(int i=0;i<views.size();i++){
            String s=views.get(i).name();
            if(fromMain(s)||OFFING.contains(s)||s.equals("berth_block")||s.equals("berth_salt")||s.equals("berth_risk")||s.equals("berth_rejoin")||s.equals("bill_salt"))require(views.size()==1,s+" requires its own world");
            // A -Then table shares a server. A second order cannot start
            // from an empty book, and repeating a helm journey would inherit
            // an occupied berth and duplicate the evidence filenames.
            if(s.equals("sky_ration_walk")||s.equals("sky_ration_apple"))orders++;
            else if(RATIONS.contains(s))shift=true;
            if(HELM.contains(s)&&!s.equals("helm_abandon"))steering++;
            if(s.equals("sky_ration_roof"))
                require(i>0&&views.get(i-1).name().equals("rain_ration_crane"),s+" needs the previous crane observer");
            if(s.equals("helm_abandon")||s.equals("quay_release"))
                require(i>0&&views.get(i-1).name().equals("helm_posts"),s+" must follow helm_posts");
        }
        require(orders<=1&&(!shift||orders==0),"use -NextWorld for separate provision routes");
        require(steering<=1,"use -NextWorld for independent voyages");
    }
    public static void main(String...args)throws IOException{
        if(args.length<1||args.length>2)throw new IllegalArgumentException("Expected TABLE.tsv [NEXT_ROUTES]");
        Path file=Path.of(args[0]).toAbsolutePath().normalize();
        if(!file.equals(file.toRealPath())||!Files.isRegularFile(file))throw new IOException("Redirected table "+file);
        if(args.length==1){
            System.out.println("SURVEY_TABLE_OK file="+file.getFileName()+" rows="+AtlasSmokeViews.read(file.toString()).size());
            return;
        }
        if(args[1].isBlank())throw new IllegalArgumentException("Empty series");
        Path scratch=file.getParent().getParent().resolve(".localbuild/atlas-qa-validation");
        var chain=AtlasSmokeSeries.open(scratch,file.toString(),args[1],false);
        for(int i=0;i<chain.size();i++){
            var job=chain.get(i);
            System.out.println("SURVEY_TABLE_OK route="+job.name()+" rows="+job.views().size());
        }
    }
}
