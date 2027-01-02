package cn.crownatlas;
import java.nio.file.*;
import java.util.*;
/** Compile with AtlasSmokePreflight, AtlasSmokeViews and AtlasSmokeSeries.
 * Run cn.crownatlas.SurveyInputCheck from the project root. No world or client. */
public final class SurveyInputCheck {
    interface Validation {void run()throws Exception;}
    static int rejected;
    static void reject(Validation v,String key)throws Exception{
        try{v.run();throw new AssertionError(key);}
        catch(java.io.IOException|IllegalArgumentException ex){rejected++;}
    }
    public static void main(String[]args)throws Exception{
        Path p=Path.of("tools").toRealPath();
        int files=0,rows=0,errors=0;
        try(var all=Files.newDirectoryStream(p,"*.tsv")){
            for(var file:all){
                try{
                    var views=AtlasSmokeViews.read(file.toString());
                    files++;rows+=views.size();
                }catch(Exception ex){
                    if(file.getFileName().toString().equals("wholetrek.tsv")&&ex.getMessage().startsWith("Use trek_white_sail alone")){
                        System.out.println("legacy row rejected: "+file.getFileName());continue;
                    }
                    System.out.println(file.getFileName()+" "+ex);errors++;
                }
            }
        }
        if(errors>0)throw new AssertionError("errors="+errors);
        String v="v 1 66 1 0 0 100 HUD 0 16",rest=v.substring(1);
        reject(()->AtlasSmokeViews.parse(List.of("sky_ration_walk"+rest,"sky_ration_apple"+rest)),"shared purse");
        reject(()->AtlasSmokeViews.parse(List.of("sky_ration_walk"+rest,"rain_ration_crane"+rest)),"nonempty shift purse");
        reject(()->AtlasSmokeViews.parse(List.of("helm_shoal"+rest,"helm_salt"+rest)),"shared voyage");
        reject(()->AtlasSmokeViews.parse(List.of("sky_ration_roof"+rest)),"missing crane shift");
        for(String bad:new String[]{"","v 1 2 3","v 0 0 0 0 0 0 X","v Infinity 0 0 0 0 0","v NaN 0 0 0 0 0",
                "v 0 +5000 0 0 0 0","v 30000000 0 0 0 0 0","v 0 0 0 361 0 0","v 0 0 0 0 -91 0",
                "v 0 0 0 0 0 24000","v 0 0 0 0 0 0 HUD 3601","v 0 0 0 0 0 0 F1 0 10",
                "v 0 0 0 0 0 0 F1 0 2401","boat_bad 1 ground 2 0 0 0 F1 40","v 0 +1 0 0 0 0 HUD 20",
                "shoal_salt"+rest,"shoal_9"+rest,"shoal_0"+rest,"offing_fault"+rest,"offing_28"+rest,
                "audit_127"+rest,"under_11"+rest,"sky_workday_3_day"+rest,"sky_ration_grain"+rest,
                "stall_1_no"+rest,"sky_citizens_7_2"+rest,"boat_home_9"+rest,"sky_port_4_foo"+rest,
                "mile_123_x"+rest,"helm_abandon"+rest,"helm_shoalz"+rest,"trek_x"+rest}){
            reject(()->AtlasSmokeViews.parse(List.of(bad)),bad);
        }
        var rye="rye_safe .5 84 64.5 180 0 morning HUD 0 32";
        for(var invalid:List.of(rye.replace("safe","guess"),rye.replace("84","85"),rye.replace("180","0"),
                rye.replace("morning","night"),rye.replace("HUD","F1"),rye.replace("0 32","9 32"),
                rye.replace("84","ground"),rye.replace("64.5","64.4"),rye.replace("32","12")))
            reject(()->AtlasSmokeViews.parse(List.of(invalid)),invalid);
        reject(()->AtlasSmokeViews.parse(List.of(v,rye)),"overlapping escort");
        var saddle=rye.replace("rye_safe","regional_saddle");
        if(!AtlasSmokePreflight.survival("regional_saddle")||
                !AtlasSmokeViews.read(p.resolve("regional_saddle.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(saddle))))
            throw new AssertionError("wrong saddle start");
        reject(()->AtlasSmokeViews.parse(List.of(saddle,rye)),"funded from a shared save");
        reject(()->AtlasSmokeViews.parse(List.of(saddle.replace("64.5","-115.5"))),"starting on the sale pitch");
        if(!AtlasSmokePreflight.naturalClock("regional_coach_horse"))throw new AssertionError("lead clock");
        var priory=rye.replace("rye_safe",AtlasSmokePreflight.BELFRY);
        if(!AtlasSmokePreflight.survival(AtlasSmokePreflight.BELFRY)||!AtlasSmokePreflight.naturalClock(AtlasSmokePreflight.BELFRY)||
                !AtlasSmokeViews.read(p.resolve("regional_belfry.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(priory))))
            throw new AssertionError("priory needs the ordinary survival approach from Greenfields");
        reject(()->AtlasSmokeViews.parse(List.of(priory.replace(".5 84 64.5","-317.5 100 6.5"))),"start at the bell");
        reject(()->AtlasSmokeViews.parse(List.of(priory.replace("HUD","F1"))),"hide landmark hints");
        reject(()->AtlasSmokeViews.parse(List.of(priory,rye)),"brought other equipment");
        for(var name:List.of("regional_birch_office","regional_birch_relief")){
            var office=rye.replace("rye_safe",name).replace("morning","9200");
            if(!AtlasSmokePreflight.survival(name)||AtlasSmokePreflight.naturalClock(name)||
                    !AtlasSmokeViews.read(p.resolve(name+".tsv").toString()).equals(AtlasSmokeViews.parse(List.of(office))))
                throw new AssertionError("wrong forge office opening "+name);
            reject(()->AtlasSmokeViews.parse(List.of(office.replace("9200","9000"))),"cart already dispatched");
            reject(()->AtlasSmokeViews.parse(List.of(office.replace("64.5","-783.5"))),"skipped forge walk");
            reject(()->AtlasSmokeViews.parse(List.of(office,rye)),"shared appointment");
        }
        for(var name:List.of("regional_land","regional_iron","regional_coach_horse","regional_order","regional_estate","regional_asking","regional_east_revive","regional_east_effort","regional_road_quiet","regional_brace","regional_fork_blade","regional_bounty","regional_duel","regional_duel_evade","regional_duel_shield","regional_duel_probe","regional_duel_rush","regional_duel_again","regional_duel_wait","regional_home_shop","regional_house","regional_oak_seat","regional_house_display","regional_house_legacy","regional_east_coach","regional_canvas_take","regional_locker","regional_reeve","regional_skiff","regional_harbour_skiff","regional_skiff_island","regional_lake_trial")){
            var journey=rye.replace("rye_safe",name);
            if(!AtlasSmokePreflight.survival(name)||
                    !AtlasSmokeViews.read(p.resolve(name+".tsv").toString()).equals(AtlasSmokeViews.parse(List.of(journey))))
                throw new AssertionError("wrong land trade start");
            reject(()->AtlasSmokeViews.parse(List.of(journey,rye)),"shared earnings");
            reject(()->AtlasSmokeViews.parse(List.of(journey.replace("64.5","-115.5"))),"skipped first job");
        }
        if(!AtlasSmokePreflight.naturalClock("regional_bounty")||AtlasSmokePreflight.reed("regional_bounty"))
            throw new AssertionError("bounty requires a real Greenfields morning");
        reject(()->AtlasSmokeViews.parse(List.of("regional_bounty 96.5 85 2.5 180 0 morning HUD 0 32")),"skip the reeve");
        for(var journey:List.of("regional_wheat 7746.5 107 8782.5 90 0 morning HUD 0 32",
                "regional_capital_locker 7746.5 107 8782.5 90 0 morning HUD 0 32",
                "regional_copper_locker 12047.5 82 10956.5 180 0 morning HUD 0 32",
                "regional_sand_news 7746.5 107 8782.5 90 0 morning HUD 0 32",
                "regional_sand_intel 7746.5 107 8782.5 90 0 morning HUD 0 32",
                "regional_copper 12047.5 82 10956.5 180 0 morning HUD 0 32",
                "regional_quarry 12047.5 82 10956.5 180 0 morning HUD 0 32",
                "regional_camp_night 0.5 84 64.5 180 0 dusk HUD 0 32",
                "regional_sand_pact 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_sand_field 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_battle_mark 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_sand_march 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_ridge_beacon 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_rider 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_horn 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_scout 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_camp 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_yield 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_bend 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_bend_warn 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_bend_barter 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_lamp 11721.5 71 8124.5 0 0 night HUD 0 32",
                "regional_west_pass 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_relay 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_detour 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_rally 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_battle 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_join 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_transfer 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_dawn 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_cross 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_pack 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_post_road 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_bearing 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_wing 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_relic 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_flag 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_trade 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_volley 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_bend_aid 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_guide 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_west_bypass 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_sand_relief 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_bench_line 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_bench_host 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_arrow_exit 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_stress_48 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_stress_96 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_patrol_order 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_patrol_advance 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_patrol_scout 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_patrol_exit 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_patrol_bow 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_patrol_supply 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_patrol_rearm 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_patrol_screen 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_sand_scope 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_sand_aid 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_sand_join 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_abbey_bow 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_abbey_range 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_abbey_stalk 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_abbey_fleece 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_sand_wagon 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_sand_supply 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_sand_hire 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_sand_reserve 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_sand_flank 11721.5 71 8124.5 0 0 morning HUD 0 32",
                "regional_spindle_down 5687.5 66 2754.5 -90 0 morning HUD 0 32",
                "regional_spindle_rest 5687.5 66 2754.5 -90 0 morning HUD 0 32",
                "regional_packet_call 5687.5 66 2754.5 -90 0 morning HUD 0 32",
                "regional_east_skiff 9362.5 66 -469.5 90 0 morning HUD 0 32",
                "regional_shoal_bridge 9362.5 66 -469.5 90 0 morning HUD 0 32",
                "regional_span_out 2339.5 66 38.5 180 0 morning HUD 0 32",
                "regional_span_back 6553.5 66 2329.5 180 0 morning HUD 0 32",
                "regional_water_guide 5687.5 66 2754.5 -90 0 morning HUD 0 32",
                "regional_spindle_up 5370.5 66 8528.5 -90 0 morning HUD 0 32",
                "regional_canvas_drop 5370.5 66 8528.5 -90 0 morning HUD 0 32",
                "regional_spindle_coach 5370.5 66 8528.5 -90 0 morning HUD 0 32",
                "regional_delta_down 5370.5 66 8528.5 -90 0 morning HUD 0 32",
                "regional_delta_up 5569.5 66 15514.5 -90 0 morning HUD 0 32",
                "regional_reed_mark 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_fen_skiff 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_fen_watch 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_fen_signal 746.5 70 42.5 110 0 morning HUD 0 32",
                "regional_cape_beacon 5569.5 66 15514.5 -90 0 morning HUD 0 32",
                "regional_cape_bow 5569.5 66 15514.5 -90 0 morning HUD 0 32",
                "regional_bay_bow 6553.5 66 2329.5 180 0 morning HUD 0 32",
                "regional_river_duel 6553.5 66 2329.5 180 0 morning HUD 0 32",
                "regional_bolt_passage 6553.5 66 2329.5 180 0 morning HUD 0 32",
                "regional_bolt_voyage 6553.5 66 2329.5 180 0 morning HUD 0 32",
                "regional_cape_shoot 5569.5 66 15514.5 -90 0 morning HUD 0 32",
                "regional_cape_guard 5569.5 66 15514.5 -90 0 morning HUD 0 32",
                "regional_cape_bolts 5569.5 66 15514.5 -90 0 morning HUD 0 32",
                "regional_seed 7746.5 107 8782.5 90 0 morning HUD 0 32",
                "regional_sheaf_mount 7746.5 107 8782.5 90 0 morning HUD 0 32",
                "regional_sheaf_ride 7746.5 107 8782.5 90 0 morning HUD 0 32",
                "regional_sheaf_arrows 7746.5 107 8782.5 90 0 morning HUD 0 32",
                "regional_cairn 7746.5 107 8782.5 90 0 morning HUD 0 32",
                "regional_pad 12047.5 82 10956.5 180 0 morning HUD 0 32")){
            var name=journey.split(" ")[0];
            if(!AtlasSmokePreflight.survival(name)||!AtlasSmokePreflight.fromMain(name)||
                    !AtlasSmokeViews.read(p.resolve(name+".tsv").toString()).equals(AtlasSmokeViews.parse(List.of(journey))))
                throw new AssertionError("wrong gate start "+name);
            reject(()->AtlasSmokeViews.parse(List.of(rye.replace("rye_safe",name))),"wrong preset "+name);
            reject(()->AtlasSmokeViews.parse(List.of(journey,rye)),"shared save "+name);
        }
        if(AtlasSmokePreflight.naturalClock("regional_west_lamp")||!AtlasSmokePreflight.survival("regional_west_lamp"))
            throw new AssertionError("lantern march clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_lamp 11721.5 71 8124.5 0 0 morning HUD 0 32")),"early lantern");
        if(!AtlasSmokePreflight.naturalClock("regional_sheaf_mount"))throw new AssertionError("walking clock");
        if(!AtlasSmokePreflight.naturalClock("regional_sheaf_ride"))throw new AssertionError("natural ride clock");
        if(!AtlasSmokePreflight.naturalClock("regional_sheaf_arrows"))throw new AssertionError("arrow walk clock");
        if(!AtlasSmokePreflight.naturalClock("regional_cairn"))throw new AssertionError("driver advice clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_sand_aid 11742.5 70 8209.5 0 0 morning HUD 0 32")),"aid at battle");
        reject(()->AtlasSmokeViews.parse(List.of("regional_sand_pact 11742.5 70 8209.5 0 0 morning HUD 0 32")),"pact at flag");
        reject(()->AtlasSmokeViews.parse(List.of("regional_sand_march 11742.5 70 8209.5 0 0 morning HUD 0 32")),"march at battle");
        reject(()->AtlasSmokeViews.parse(List.of("regional_sand_relief 11742.5 70 8209.5 0 0 morning HUD 0 32")),"relief at battle");
        reject(()->AtlasSmokeViews.parse(List.of("regional_arrow_exit 11742.5 70 8209.5 0 0 morning HUD 0 32")),"exit at battle");
        reject(()->AtlasSmokeViews.parse(List.of("regional_sand_relief 11721.5 71 8124.5 0 0 evening HUD 0 32")),"relief at dusk");
        reject(()->AtlasSmokeViews.parse(List.of("regional_arrow_exit 11721.5 71 8124.5 0 0 evening HUD 0 32")),"exit at dusk");
        reject(()->AtlasSmokeViews.parse(List.of("regional_patrol_order 1109.5 88 76.5 110 0 morning HUD 0 32")),"patrol order at gate");
        reject(()->AtlasSmokeViews.parse(List.of("regional_patrol_advance 1086.5 85 40.9 110 0 morning HUD 0 32")),"already on the royal road");
        if(!AtlasSmokePreflight.naturalClock("regional_patrol_advance")||!AtlasSmokePreflight.reed("regional_patrol_advance")||
                !AtlasSmokePreflight.survival("regional_patrol_advance"))throw new AssertionError("altered march preset");
        if(!AtlasSmokePreflight.naturalClock("regional_patrol_order")||!AtlasSmokePreflight.survival("regional_patrol_order"))
            throw new AssertionError("order must walk on a natural clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_patrol_scout 1059.5 100 81.5 110 0 morning HUD 0 32")),"scout at lookout");
        reject(()->AtlasSmokeViews.parse(List.of("regional_patrol_exit 1018.2 76 41.35 110 0 morning HUD 0 32")),"skip the pass to reach the courier");
        if(!AtlasSmokePreflight.naturalClock("regional_patrol_exit")||!AtlasSmokePreflight.reed("regional_patrol_exit"))
            throw new AssertionError("courier exit needs a fresh natural Reed Bay clock");
        if(!AtlasSmokePreflight.naturalClock("regional_patrol_scout")||!AtlasSmokePreflight.reed("regional_patrol_scout"))
            throw new AssertionError("scout must start in Reed Bay on a natural clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_patrol_bow 1045.5 80 39.5 110 0 morning HUD 0 32")),"archer deployed");
        for(String key:List.of("regional_patrol_supply","regional_patrol_rearm")){
            reject(()->AtlasSmokeViews.parse(List.of(key+" 1061.5 97 84.5 110 0 morning HUD 0 32")),"direct to lookout");
            if(!AtlasSmokePreflight.naturalClock(key)||!AtlasSmokePreflight.reed(key)||!AtlasSmokePreflight.survival(key))
                throw new AssertionError("resupply skipped the old patrol route");
        }
        reject(()->AtlasSmokeViews.parse(List.of("regional_patrol_screen 1045.5 80 39.5 110 0 morning HUD 0 32")),"already in formation");
        if(!AtlasSmokePreflight.naturalClock("regional_patrol_screen")||!AtlasSmokePreflight.reed("regional_patrol_screen")||
                !AtlasSmokePreflight.naturalClock("regional_patrol_bow")||!AtlasSmokePreflight.reed("regional_patrol_bow"))
            throw new AssertionError("archer must start in Reed Bay on a natural clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_reed_mark 1109.5 91 67.5 110 0 morning HUD 0 32")),"skip walk to gate");
        if(!AtlasSmokePreflight.naturalClock("regional_reed_mark")||!AtlasSmokePreflight.reed("regional_reed_mark"))
            throw new AssertionError("wrong gate clock or area");
        reject(()->AtlasSmokeViews.parse(List.of("regional_battle_mark 11742.5 70 8209.5 0 0 morning HUD 0 32")),"mark within field");
        reject(()->AtlasSmokeViews.parse(List.of("regional_sand_scope 11742.5 70 8209.5 0 0 morning HUD 0 32")),"scope at battle");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_camp 11573.5 70 7987.5 0 0 morning HUD 0 32")),"skip west camp approach");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_scout 11404.5 85 7999.3 0 0 morning HUD 0 32")),"skip scout approach");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_horn 11742.5 70 8209.5 0 0 morning HUD 0 32")),"skip saddle ride to the flags");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_rider 11478.5 74 7997.5 90 0 morning HUD 0 32")),"skip mounted approach");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_yield 11478.5 74 7997.5 90 0 morning HUD 0 32")),"skip verge ride");
        for(String bend:List.of("regional_bend","regional_bend_warn","regional_bend_barter"))
            reject(()->AtlasSmokeViews.parse(List.of(bend+" 11064.5 105 8167.5 0 0 morning HUD 0 32")),"skip bend approach");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_pass 11460.5 76 8002.5 0 0 morning HUD 0 32")),"skip west road");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_relay 11460.5 76 7994.7 0 0 morning HUD 0 32")),"spawn with the flag");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_detour 11460.5 76 7994.7 0 0 morning HUD 0 32")),"spawn on the detour");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_rally 11460.5 76 8008.5 0 0 morning HUD 0 32")),"skip original witness walk");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_battle 11460.5 76 8008.5 0 0 morning HUD 0 32")),"spawn on the south watch");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_join 11460.5 76 8008.5 0 0 morning HUD 0 32")),"skip walking to west officer");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_transfer 11742.5 70 8209.5 0 0 morning HUD 0 32")),"start at the flag");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_bearing 11742.5 70 8209.5 0 0 morning HUD 0 32")),"skip pin at home");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_dawn 11483.5 78 8029.1 0 0 morning HUD 0 32")),"spawn at the battle");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_cross 11520.47 79 8056.56 0 0 morning HUD 0 32")),"skip the natural muster");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_pack 11413.5 84 8003.25 0 0 morning HUD 0 32")),"spawn at the mule");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_post_road 11413.5 84 8003.25 0 0 morning HUD 0 32")),"spawn at the mule");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_wing 11404.5 85 7999.3 0 0 morning HUD 0 32")),"skip the neutral march");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_relic 11460.5 78 8024.5 0 0 morning HUD 0 32")),"skip taking sides");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_flag 11444.5 78 8030.5 0 0 morning HUD 0 32")),"skip the western standard");
        reject(()->AtlasSmokeViews.parse(List.of("regional_bend_aid 11095.5 101 8141.5 0 0 morning HUD 0 32")),"skip the walk");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_volley 11460.5 76 8008.5 0 0 morning HUD 0 32")),"skip sale");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_trade 11460.5 76 8008.5 0 0 morning HUD 0 32")),"skip Sandford arrow purchase");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_guide 11386.5 86.5 8000.88 0 0 morning HUD 0 32")),"skip field aid");
        reject(()->AtlasSmokeViews.parse(List.of("regional_west_bypass 11460.5 76 8008.5 0 0 morning HUD 0 32")),"skip west bystander walk");
        for(String name:List.of("regional_sand_pact","regional_sand_field","regional_battle_mark","regional_bend","regional_bend_warn","regional_bend_barter","regional_west_pass","regional_west_rider","regional_west_horn","regional_west_scout","regional_west_camp","regional_west_yield","regional_west_guide","regional_west_rally","regional_west_detour","regional_west_relay","regional_west_bypass","regional_west_trade","regional_west_volley","regional_bend_aid","regional_west_join","regional_west_wing","regional_west_flag","regional_west_pack","regional_west_post_road","regional_west_relic","regional_west_dawn","regional_west_cross","regional_west_bearing","regional_west_transfer","regional_west_battle","regional_sand_join","regional_sand_hire","regional_sand_reserve","regional_sand_flank","regional_sand_news","regional_sand_intel","regional_sand_aid","regional_sand_march","regional_sand_scope","regional_sand_relief","regional_bench_line","regional_bench_host","regional_stress_48","regional_stress_96","regional_arrow_exit"))
            if(!AtlasSmokePreflight.naturalClock(name)||AtlasSmokePreflight.reed(name))
                throw new AssertionError("wrong Sandford clock or area "+name);
        reject(()->AtlasSmokeViews.parse(List.of("regional_sand_news 11721.5 71 8124.5 0 0 morning HUD 0 32")),"skip distant report");
        if(!AtlasSmokePreflight.naturalClock("regional_ridge_beacon")||!AtlasSmokePreflight.survival("regional_ridge_beacon"))
            throw new AssertionError("ridge clock or mode");
        reject(()->AtlasSmokeViews.parse(List.of("regional_ridge_beacon 10681 168 8554.3 0 0 morning HUD 0 32")),"skip ridge walk");
        reject(()->AtlasSmokeViews.parse(List.of("regional_stress_48 11742.5 70 8209.5 0 0 morning HUD 0 32")),"skip stress walk");
        reject(()->AtlasSmokeViews.parse(List.of("regional_stress_96 11721.5 71 8124.5 0 0 night HUD 0 32")),"different stress clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_sand_intel 11721.5 71 8124.5 0 0 morning HUD 0 32")),"skip chart report");
        if(!AtlasSmokePreflight.naturalClock("regional_packet_call"))throw new AssertionError("packet clock");
        for(var name:List.of("regional_capital_locker","regional_copper_locker")){
            if(!AtlasSmokePreflight.naturalClock(name))throw new AssertionError("changed capital clock "+name);
            String other=name.equals("regional_capital_locker")?" 12047.5 82 10956.5 180":" 7746.5 107 8782.5 90";
            reject(()->AtlasSmokeViews.parse(List.of(name+other+" 0 morning HUD 0 32")),"swapped locker origin");
        }
        if(!AtlasSmokePreflight.naturalClock("regional_fen_skiff")||!AtlasSmokePreflight.reed("regional_fen_skiff"))
            throw new AssertionError("wrong west fen origin or time");
        reject(()->AtlasSmokeViews.parse(List.of("regional_fen_skiff 556.5 64.5 72.5 110 0 morning HUD 0 32")),"start at raft");
        if(!AtlasSmokePreflight.naturalClock("regional_brace")||AtlasSmokePreflight.reed("regional_brace"))
            throw new AssertionError("brace requires a fresh green village clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_brace 69 85 2.10 180 0 morning HUD 0 32")),"skip real purchases");
        if(!AtlasSmokePreflight.naturalClock("regional_fork_blade")||AtlasSmokePreflight.reed("regional_fork_blade"))
            throw new AssertionError("fork blade requires Greenfields and a natural clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_fork_blade 73.5 85 0.5 180 0 morning HUD 0 32")),"skip solo escort");
        for(var duel:List.of("regional_duel","regional_duel_evade","regional_duel_shield","regional_duel_probe","regional_duel_rush","regional_duel_again","regional_duel_wait")){
            if(!AtlasSmokePreflight.naturalClock(duel)||AtlasSmokePreflight.reed(duel))throw new AssertionError("duel clock");
            reject(()->AtlasSmokeViews.parse(List.of(duel+" 84 85 3 180 0 morning HUD 0 32")),"skip sparring approach");
        }
        if(!AtlasSmokePreflight.naturalClock("regional_east_effort")||!AtlasSmokePreflight.naturalClock("regional_road_quiet")||AtlasSmokePreflight.reed("regional_road_quiet"))
            throw new AssertionError("wrong east approach");
        if(!AtlasSmokePreflight.naturalClock("regional_east_revive")||AtlasSmokePreflight.reed("regional_east_revive"))
            throw new AssertionError("revive requires Greenfields and a natural clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_east_revive 84.5 85 2.6 180 0 morning HUD 0 32")),"skip walk before death");
        reject(()->AtlasSmokeViews.parse(List.of("regional_east_effort 84.5 85 2.6 180 0 morning HUD 0 32")),"skip walk before arrow");
        reject(()->AtlasSmokeViews.parse(List.of("regional_road_quiet 81.5 85 19.70 180 0 morning HUD 0 32")),"skip east approach");
        if(!AtlasSmokePreflight.naturalClock("regional_home_shop")||AtlasSmokePreflight.reed("regional_home_shop"))
            throw new AssertionError("wrong rug shop start");
        reject(()->AtlasSmokeViews.parse(List.of("regional_home_shop -9.5 83 33.5 180 0 morning HUD 0 32")),"skip rug road");
        if(AtlasSmokePreflight.naturalClock("regional_camp_night")||AtlasSmokePreflight.reed("regional_camp_night"))
            throw new AssertionError("wrong camp fixture or start");
        reject(()->AtlasSmokeViews.parse(List.of("regional_camp_night -112.5 89 270.5 180 0 dusk HUD 0 32")),"skip camp road");
        if(!AtlasSmokePreflight.naturalClock("regional_quarry")||AtlasSmokePreflight.reed("regional_quarry"))
            throw new AssertionError("wrong quarry origin or clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_quarry 12063.5 83 11144.5 180 0 morning HUD 0 32")),"skip copper road");
        if(!AtlasSmokePreflight.naturalClock("regional_fen_watch")||!AtlasSmokePreflight.reed("regional_fen_watch"))
            throw new AssertionError("wrong tower origin or time");
        reject(()->AtlasSmokeViews.parse(List.of("regional_fen_watch 524.5 68 360.5 110 0 morning HUD 0 32")),"start at scope");
        if(!AtlasSmokePreflight.naturalClock("regional_fen_signal")||!AtlasSmokePreflight.reed("regional_fen_signal"))
            throw new AssertionError("wrong signal origin or time");
        reject(()->AtlasSmokeViews.parse(List.of("regional_fen_signal 524.5 68 360.5 110 0 morning HUD 0 32")),"skip tower journey");
        if(!AtlasSmokePreflight.naturalClock("regional_abbey_stalk")||AtlasSmokePreflight.reed("regional_abbey_stalk"))
            throw new AssertionError("wrong stalking clock or village");
        reject(()->AtlasSmokeViews.parse(List.of("regional_abbey_stalk 11583.5 98 8310.5 0 0 morning HUD 0 32")),"hunt at the rack");
        if(!AtlasSmokePreflight.naturalClock("regional_abbey_fleece")||AtlasSmokePreflight.reed("regional_abbey_fleece"))
            throw new AssertionError("fleece clock or spawn");
        reject(()->AtlasSmokeViews.parse(List.of("regional_abbey_fleece 11737.5 70 8209.5 0 0 morning HUD 0 32")),"fleece at the shed");
        if(!AtlasSmokePreflight.naturalClock("regional_sand_wagon")||AtlasSmokePreflight.reed("regional_sand_wagon"))
            throw new AssertionError("wagon clock or spawn");
        reject(()->AtlasSmokeViews.parse(List.of("regional_sand_wagon 11721.5 71 8116.5 0 0 morning HUD 0 32")),"wagon at coach");
        if(!AtlasSmokePreflight.naturalClock("regional_sand_supply")||AtlasSmokePreflight.reed("regional_sand_supply"))
            throw new AssertionError("supply clock or spawn");
        reject(()->AtlasSmokeViews.parse(List.of("regional_sand_supply 11737.5 70 8209.5 0 0 morning HUD 0 32")),"supply at camp");
        if(!AtlasSmokePreflight.naturalClock("regional_cape_beacon"))throw new AssertionError("beacon clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_cape_beacon 5513.5 84 15508.5 -90 0 morning HUD 0 32")),"spawn on gallery");
        if(!AtlasSmokePreflight.naturalClock("regional_cape_bow")||AtlasSmokePreflight.reed("regional_cape_bow"))
            throw new AssertionError("cape kit clock or spawn");
        reject(()->AtlasSmokeViews.parse(List.of("regional_cape_bow 5586.5 66 15508.5 -90 0 morning HUD 0 32")),"spawn at the stall");
        if(!AtlasSmokePreflight.naturalClock("regional_cape_bolts")||!AtlasSmokePreflight.delta("regional_cape_bolts")||
                AtlasSmokePreflight.reed("regional_cape_bolts")||AtlasSmokePreflight.south("regional_cape_bolts"))
            throw new AssertionError("cape raid must start at the Cape on the natural clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_cape_bolts 5591.875 67 15519.1 -90 0 morning HUD 0 32")),"spawn on armed deck");
        if(!AtlasSmokePreflight.naturalClock("regional_bay_bow")||!AtlasSmokePreflight.south("regional_bay_bow")||
                AtlasSmokePreflight.reed("regional_bay_bow"))throw new AssertionError("bay kit clock or spawn");
        reject(()->AtlasSmokeViews.parse(List.of("regional_bay_bow 6553.5 66 2316.5 180 0 morning HUD 0 32")),"spawn at bay counter");
        if(!AtlasSmokePreflight.naturalClock("regional_river_duel")||!AtlasSmokePreflight.south("regional_river_duel")||
                AtlasSmokePreflight.reed("regional_river_duel"))throw new AssertionError("river patrol clock or spawn");
        reject(()->AtlasSmokeViews.parse(List.of("regional_river_duel 6559.875 67 2312 180 0 morning HUD 0 32")),"spawn on packet");
        if(!AtlasSmokePreflight.naturalClock("regional_bolt_passage")||!AtlasSmokePreflight.south("regional_bolt_passage")||
                AtlasSmokePreflight.reed("regional_bolt_passage"))throw new AssertionError("through passage clock or spawn");
        reject(()->AtlasSmokeViews.parse(List.of("regional_bolt_passage 5569.5 66 15514.5 -90 0 morning HUD 0 32")),"started at Cape");
        if(!AtlasSmokePreflight.naturalClock("regional_bolt_voyage")||!AtlasSmokePreflight.south("regional_bolt_voyage")||
                AtlasSmokePreflight.delta("regional_bolt_voyage"))throw new AssertionError("South Bay to Cape survival");
        reject(()->AtlasSmokeViews.parse(List.of("regional_bolt_voyage 5569.5 66 15514.5 -90 0 morning HUD 0 32")),"bypassed bow purchase");
        var canvas="regional_canvas_span 0.5 84 64.5 180 0 morning HUD 0 32";
        if(!AtlasSmokePreflight.naturalClock("regional_canvas_span")||!AtlasSmokePreflight.survival("regional_canvas_span")||
                AtlasSmokePreflight.reed("regional_canvas_span")||
                !AtlasSmokeViews.read(p.resolve("regional_canvas_span.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(canvas))))
            throw new AssertionError("canvas must start in Greenfields");
        reject(()->AtlasSmokeViews.parse(List.of(canvas,rye)),"shared canvas world");
        reject(()->AtlasSmokeViews.parse(List.of(canvas.replace("0.5 84 64.5","2339.5 66 38.5"))),"skipped coaches");
        reject(()->AtlasSmokeViews.parse(List.of(canvas.replace("0.5 84 64.5","2046.5 71 38.5"))),"skipped pickup walk");
        var relay=canvas.replace("canvas_span","canvas_relay");
        if(!AtlasSmokePreflight.naturalClock("regional_canvas_relay")||!AtlasSmokePreflight.survival("regional_canvas_relay")||
                AtlasSmokePreflight.reed("regional_canvas_relay")||
                !AtlasSmokeViews.read(p.resolve("regional_canvas_relay.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(relay))))
            throw new AssertionError("through order must start in Greenfields");
        reject(()->AtlasSmokeViews.parse(List.of(relay,canvas)),"shared through journey");
        reject(()->AtlasSmokeViews.parse(List.of(relay.replace("0.5 84 64.5","6553.5 66 2329.5"))),"skipped lake");
        reject(()->AtlasSmokeViews.parse(List.of(relay.replace("0.5 84 64.5","5389.5 66 8528.5"))),"skipped river");
        for(var name:List.of("regional_rally","regional_rally_relay")){
            var start=name.endsWith("relay")?" 0.5 84 64.5 180":" 5370.5 66 8528.5 -90";
            var row=name+start+" 0 morning HUD 0 32";
            if(!AtlasSmokePreflight.naturalClock(name)||!AtlasSmokePreflight.survival(name)||
                    !AtlasSmokeViews.read(p.resolve(name+".tsv").toString()).equals(AtlasSmokeViews.parse(List.of(row))))
                throw new AssertionError("rally origin "+name);
            reject(()->AtlasSmokeViews.parse(List.of(row.replace(start," 7746.5 107 8782.5 90"))),"skipped canvas delivery");
            reject(()->AtlasSmokeViews.parse(List.of(row,canvas)),"shared rally world");
        }
        if(!AtlasSmokePreflight.naturalClock("regional_east_skiff"))throw new AssertionError("east arm clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_east_skiff 9341.5 64.5 -484.5 90 0 morning HUD 0 32")),"skip Amberford pier");
        if(!AtlasSmokePreflight.naturalClock("regional_shoal_bridge"))throw new AssertionError("east bridge clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_shoal_bridge 9348.5 96 -2215.5 90 0 morning HUD 0 32")),"skipped Amberford paddle");
        reject(()->AtlasSmokeViews.parse(List.of("regional_shoal_bridge 9362.5 66 -469.5 90 0 night HUD 0 32")),"changed bridge clock");
        for(var name:List.of("regional_span_out","regional_span_back")){
            if(!AtlasSmokePreflight.naturalClock(name))throw new AssertionError("lake calendar");
            reject(()->AtlasSmokeViews.parse(List.of(name+(name.endsWith("back")?
                    " 2339.5 66 38.5 180 0 morning HUD 0 32":" 6553.5 66 2329.5 180 0 morning HUD 0 32"))),
                    "wrong span bank");
        }
        reject(()->AtlasSmokeViews.parse(List.of("regional_packet_call 5706.5 66 2754.5 -90 0 morning HUD 0 32")),"start at the call plank");
        if(!AtlasSmokePreflight.naturalClock("regional_spindle_coach"))
            throw new AssertionError("coach clock");
        reject(()->AtlasSmokeViews.parse(List.of("regional_spindle_coach 5302 86 8254 -90 0 morning HUD 0 32")),"skipped landing walk");
        for(var travel:List.of("regional_delta_down","regional_delta_up")){
            if(!AtlasSmokePreflight.naturalClock(travel))throw new AssertionError("delta clock");
            reject(()->AtlasSmokeViews.parse(List.of(travel+(travel.endsWith("up")?
                    " 5370.5 66 8528.5 -90 0 morning HUD 0 32":" 5569.5 66 15514.5 -90 0 morning HUD 0 32"))),
                    "wrong delta bank");
        }
        var appeal="regional_reed_appeal 746.5 70 42.5 110 0 morning HUD 0 32";
        if(!AtlasSmokePreflight.survival("regional_reed_appeal")||!AtlasSmokePreflight.reed("regional_reed_appeal")||
                !AtlasSmokeViews.read(p.resolve("regional_reed_appeal.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(appeal))))
            throw new AssertionError("not a Reed survival start");
        reject(()->AtlasSmokeViews.parse(List.of(appeal,rye)),"shared appeal history");
        reject(()->AtlasSmokeViews.parse(List.of(appeal.replace("746.5","1104.5"))),"started at the inspector's table");
        var reedInn="regional_reed_locker 746.5 70 42.5 110 0 morning HUD 0 32";
        if(!AtlasSmokePreflight.survival("regional_reed_locker")||!AtlasSmokePreflight.reed("regional_reed_locker")||
                !AtlasSmokeViews.read(p.resolve("regional_reed_locker.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(reedInn))))
            throw new AssertionError("wrong Reed locker start");
        reject(()->AtlasSmokeViews.parse(List.of(reedInn,rye)),"shared locker world");
        reject(()->AtlasSmokeViews.parse(List.of(reedInn.replace("746.5","818.5"))),"started in the inn");
        var coach=rye.replace("rye_safe","regional_coach");
        var maps=rye.replace("rye_safe","regional_map");
        var day=rye.replace("rye_safe","regional_day");
        if(!AtlasSmokePreflight.survival("regional_day")||AtlasSmokePreflight.survival("regional_shops"))
            throw new AssertionError("wrong regional game mode");
        var village=rye.replace("rye_safe","regional_village");
        if(!AtlasSmokePreflight.survival("regional_village")||
                !AtlasSmokeViews.read(p.resolve("regional_village.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(village))))
            throw new AssertionError("the village observer must walk from the public spawn in survival");
        reject(()->AtlasSmokeViews.parse(List.of(village,day)),"shared village clock");
        reject(()->AtlasSmokeViews.parse(List.of(village.replace(".5 84 64.5","18.5 82 -18.5"))),"starting at the bakery");
        reject(()->AtlasSmokeViews.parse(List.of(village.replace("morning","night"))),"skipping the working day");
        var hunt=rye.replace("rye_safe","regional_hunt");
        var tracks=rye.replace("rye_safe","regional_tracks");
        if(!AtlasSmokePreflight.survival("regional_tracks")||
                !AtlasSmokeViews.read(p.resolve("regional_tracks.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(tracks))))
            throw new AssertionError("tracking must start in survival at the public spawn");
        reject(()->AtlasSmokeViews.parse(List.of(tracks,hunt)),"shared hunter or sword");
        reject(()->AtlasSmokeViews.parse(List.of(tracks.replace(".5 84 64.5","71.5 101 -570.5"))),"starting at lesson");
        reject(()->AtlasSmokeViews.parse(List.of(tracks.replace("HUD","F1"))),"hidden tracking prompts");
        var east=rye.replace("rye_safe","regional_tracks_east");
        if(!AtlasSmokePreflight.survival("regional_tracks_east")||
                !AtlasSmokeViews.read(p.resolve("regional_tracks_east.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(east))))
            throw new AssertionError("east tracking must start in survival at the public spawn");
        reject(()->AtlasSmokeViews.parse(List.of(east,tracks)),"shared lesson with skill fixture");
        reject(()->AtlasSmokeViews.parse(List.of(east.replace(".5 84 64.5","82.5 84 4.5"))),"starting on the print");
        reject(()->AtlasSmokeViews.parse(List.of(east.replace("HUD","F1"))),"hidden east observation");
        for(String name:List.of("regional_warning","regional_tracks_report")){
            var warning=rye.replace("rye_safe",name);
            if(!AtlasSmokePreflight.survival(name)||
                    !AtlasSmokeViews.read(p.resolve(name+".tsv").toString()).equals(AtlasSmokeViews.parse(List.of(warning))))
                throw new AssertionError("Martin warning must start in survival at the public spawn");
            reject(()->AtlasSmokeViews.parse(List.of(warning,tracks)),"borrowed tracking lesson");
            reject(()->AtlasSmokeViews.parse(List.of(warning.replace("64.5","46.5"))),"start at loading post");
            reject(()->AtlasSmokeViews.parse(List.of(warning.replace("HUD","F1"))),"hidden handoff");
        }
        var company=rye.replace("rye_safe","regional_company");
        if(!AtlasSmokePreflight.survival("regional_company")||
                !AtlasSmokeViews.read(p.resolve("regional_company.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(company))))
            throw new AssertionError("company must start in survival at the public spawn");
        reject(()->AtlasSmokeViews.parse(List.of(company,hunt)),"overlapping woodland rewards");
        reject(()->AtlasSmokeViews.parse(List.of(company.replace(".5 84 64.5","-82.5 113 -788.5"))),"starting at Birch");
        var wild=rye.replace("rye_safe","regional_wild");
        var trail=rye.replace("rye_safe",AtlasSmokePreflight.TRAIL);
        var lore=rye.replace("rye_safe",AtlasSmokePreflight.LORE);
        if(!AtlasSmokePreflight.naturalClock(AtlasSmokePreflight.LORE)||!AtlasSmokePreflight.survival(AtlasSmokePreflight.LORE)||
                !AtlasSmokeViews.read(p.resolve(AtlasSmokePreflight.LORE+".tsv").toString()).equals(AtlasSmokeViews.parse(List.of(lore))))
            throw new AssertionError("wayfinding needs an ordinary daylight walk from Greenfields");
        reject(()->AtlasSmokeViews.parse(List.of(lore,trail)),"shared walk");
        reject(()->AtlasSmokeViews.parse(List.of(lore.replace(".5 84 64.5","-87.5 108 -654.5"))),"skip to Birchpost");
        reject(()->AtlasSmokeViews.parse(List.of(lore.replace("HUD","F1"))),"invisible wayfinding");
        var cache=rye.replace("rye_safe",AtlasSmokePreflight.CACHE);
        if(!AtlasSmokePreflight.naturalClock(AtlasSmokePreflight.CACHE)||!AtlasSmokePreflight.survival(AtlasSmokePreflight.CACHE)||
                !AtlasSmokeViews.read(p.resolve(AtlasSmokePreflight.CACHE+".tsv").toString()).equals(AtlasSmokeViews.parse(List.of(cache))))
            throw new AssertionError("fold must start on foot at the public spawn");
        reject(()->AtlasSmokeViews.parse(List.of(cache,trail)),"shared traveller");
        reject(()->AtlasSmokeViews.parse(List.of(cache.replace(".5 84 64.5","68.5 101 -564.5"))),"skip to woodpile");
        reject(()->AtlasSmokeViews.parse(List.of(cache.replace("HUD","F1"))),"hidden harvest");
        var watch=rye.replace("rye_safe",AtlasSmokePreflight.WATCH);
        if(!AtlasSmokePreflight.survival(AtlasSmokePreflight.WATCH)||!AtlasSmokePreflight.naturalClock(AtlasSmokePreflight.WATCH)||
                !AtlasSmokeViews.read(p.resolve(AtlasSmokePreflight.WATCH+".tsv").toString()).equals(AtlasSmokeViews.parse(List.of(watch))))
            throw new AssertionError("companion warning requires an unmodified day and normal survival spawn");
        reject(()->AtlasSmokeViews.parse(List.of(watch,trail)),"borrowed guest");
        reject(()->AtlasSmokeViews.parse(List.of(watch.replace(".5 84 64.5","119.5 93 -606.9"))),"start by the watch");
        reject(()->AtlasSmokeViews.parse(List.of(watch.replace("HUD","F1"))),"hidden warning");
        if(!AtlasSmokePreflight.survival(AtlasSmokePreflight.TRAIL)||!AtlasSmokePreflight.naturalClock(AtlasSmokePreflight.TRAIL)||
                !AtlasSmokeViews.read(p.resolve(AtlasSmokePreflight.TRAIL+".tsv").toString()).equals(AtlasSmokeViews.parse(List.of(trail))))
            throw new AssertionError("traveller needs a fresh daytime survival walk and an ordinary paid coach");
        reject(()->AtlasSmokeViews.parse(List.of(trail,wild)),"shared cake and guest");
        reject(()->AtlasSmokeViews.parse(List.of(trail.replace(".5 84 64.5","-82.5 113 -788.5"))),"starting by companion");
        reject(()->AtlasSmokeViews.parse(List.of(trail.replace("HUD","F1"))),"hidden directions");
        if(!AtlasSmokePreflight.survival("regional_hunt")||AtlasSmokePreflight.survival("regional_wild")||
                !AtlasSmokeViews.read(p.resolve("regional_hunt.tsv").toString()).equals(AtlasSmokeViews.parse(List.of(hunt))))
            throw new AssertionError("hunt must start in survival at the public spawn, original trail in adventure");
        reject(()->AtlasSmokeViews.parse(List.of(hunt,wild)),"shared shelter meal");
        reject(()->AtlasSmokeViews.parse(List.of(day,hunt)),"shared sword and purse");
        reject(()->AtlasSmokeViews.parse(List.of(hunt.replace(".5 84 64.5","71.5 101 -570.5"))),"starting at the shelter");
        reject(()->AtlasSmokeViews.parse(List.of(hunt.replace("HUD","F1"))),"hidden hunter dialogue");
        reject(()->AtlasSmokeViews.parse(List.of(day,coach)),"shared adventure purse");
        reject(()->AtlasSmokeViews.parse(List.of(day.replace("64.5","47.5"))),"starting at Martin");
        reject(()->AtlasSmokeViews.parse(List.of(coach,maps)),"shared regional wallet");
        reject(()->AtlasSmokeViews.parse(List.of(coach.replace("regional_coach","regional_block"),maps)),"shared obstruction");
        reject(()->AtlasSmokeViews.parse(List.of(v,coach)),"overlapping coach");
        reject(()->AtlasSmokeViews.parse(List.of(coach.replace("64.5","-119.5"))),"starting at the coach");
        reject(()->AtlasSmokeViews.parse(List.of(maps.replace("HUD","F1"))),"hidden map interface");
        reject(()->AtlasSmokeViews.parse(List.of(maps.replace("regional_map","regional_unknown"))),"unknown regional journey");
        String loss=rye.replace("rye_safe","rye_loss");
        reject(()->AtlasSmokeViews.parse(List.of(loss,rye)),"multiple escorts in one save");
        reject(()->AtlasSmokeViews.parse(List.of(loss.replace("180","90"))),"relocated loss fixture");
        reject(()->AtlasSmokeViews.parse(List.of(v,"V"+rest)),"dupe");
        reject(()->AtlasSmokeViews.parse(List.of(v,"offing_helm"+rest)),"native");
        var fake=p.getParent().resolve(".localbuild/atlas-qa-test");
        // Use the shipped market schedule and street actors. A checkout
        // without the preview buyer scripts must still run the full matrix.
        String[][] paths={{"ration_walk","ration_apple,ration_shifts,marketlife"},{"helm","helm_posts,helm_bindings,helm_handoff"},
                {"regional_saddle","regional_map,rye_safe"},
                {"regional_warning","regional_grain,regional_tracks"},
                {"regional_tracks_report","regional_warning,regional_tracks"},
                {"regional_coach","regional_map,rye_safe"},{"regional_map","regional_coach,regional_block"},
                {"regional_guide","regional_west,regional_inn"},{"regional_load","rye_loot,rye_use"},
                {"regional_village","regional_inn,regional_shops"},
                {"regional_wild","regional_charter,regional_picket"},
                {"regional_hunt","regional_wild,regional_day"},
                {"regional_tracks","regional_hunt,regional_wild"},
                {"regional_tracks_east","regional_tracks,regional_picket"},
                {"regional_company","regional_march,regional_hunt"},
                {"regional_day","regional_shops"},
                {"regional_patrol","regional_march,regional_shops"},
                {"rye_safe","rye_battle,rye_flee,rye_loss"},{"rye_loss","rye_safe"},{"rye_free","rye_safe"},{"rye_slain","rye_loss"},{"rye_safe","rye_slain"},
                {"rye_safe","rye_battle,rye_flee"},{"rye_flee","ration_walk,rye_safe"},{"helm","rye_battle,rye_safe,marketlife"},
                {"streetfaces","shoal_salt,shoal_signal"},{"port_workday","bridge_home,greenrain"},{"voyage_escort","guest,voyage_hooks"}};
        for(var pair:paths){
            var route=AtlasSmokeSeries.open(fake,p.resolve(pair[0]+".tsv").toString(),pair[1],false);
            var jobs=(pair[0]+","+pair[1]).split(",");
            if(route.size()!=jobs.length)throw new AssertionError();
            for(int i=0;i<jobs.length;i++){
                var job=route.get(i);
                if(!job.name().equals(jobs[i]))throw new AssertionError("world order");
                if(AtlasSmokePreflight.fromMain(jobs[i])&&!job.views().equals(
                        AtlasSmokeViews.parse(List.of(rye.replace("rye_safe",jobs[i])))))
                    throw new AssertionError("wrong main spawn "+jobs[i]);
            }
        }
        for(String s:new String[]{"ration_apple,ration_walk","../../tools/markets","shoal_salt,ration_apple,helm,guest","trek","reef_perf"})
            reject(()->AtlasSmokeSeries.open(fake,p.resolve("ration_walk.tsv").toString(),s,false),s);
        for(String s:List.of("rye_battle,rye_safe","rye_flee,rye_flee","rye_loss,rye_loss","rye_slain,rye_slain","rye_unknown"))
            reject(()->AtlasSmokeSeries.open(fake,p.resolve("rye_safe.tsv").toString(),s,false),s);
        if(!AtlasSmokeSeries.photo("rye_safe","rye_entry").equals("rye_entry"))throw new AssertionError();
        if(!AtlasSmokeSeries.photo("helm_salt","original").equals("original"))throw new AssertionError();
        System.setProperty("atlas.nextWorld","helm_posts");
        var labels=new HashSet<String>();
        for(String run:List.of("rye_safe","rye_battle","rye_flee","rye_loss","rye_free","rye_slain"))
            for(String frame:List.of("rye_entry","rye_hired","rye_fork","rye_action","rye_result"))
                if(!labels.add(AtlasSmokeSeries.photo(run,frame)))throw new AssertionError("shared escort photo");
        if(AtlasSmokeSeries.photo("helm_salt","frame").equals(AtlasSmokeSeries.photo("helm_posts","frame")))throw new AssertionError();
        System.out.printf("OK files=%d rows=%d series=%d rejected=%d%n",files,rows,paths.length,rejected);
    }
}
