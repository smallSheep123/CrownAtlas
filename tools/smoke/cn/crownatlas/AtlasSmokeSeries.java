package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Explicitly compatible, independent fresh-world routes. Never concatenate
 * timetables, restart a route, or take arbitrary paths from a queue. */
final class AtlasSmokeSeries {
    record Job(String name,List<View> views){}
    private final List<Job> jobs;
    private AtlasSmokeSeries(List<Job> jobs){this.jobs=List.copyOf(jobs);}
    Job get(int at){return jobs.get(at);}
    int size(){return jobs.size();}
    // The new groups use private controllers or named photographs. Only
    // accept the reviewed, complete sequence, including paired camera rows.
    private static String sequence(String route){
        if(AtlasSmokePreflight.fromMain(route))return route;
        return switch(route){
            case "ration_walk" -> "sky_ration_walk";
            case "ration_apple" -> "sky_ration_apple";
            case "ration_shifts" -> "rain_ration_crane sky_ration_roof sky_ration_closed";
            case "citizen_market" -> "sky_citizen_grain rain_citizen_eaves sky_citizen_night";
            case "citizen_tools" -> "sky_citizen_tools";
            case "helm" -> "helm_salt";
            case "helm_posts","helm_bindings","helm_handoff" -> route;
            case "shoal_salt" -> "helm_shoal";
            case "shoal_signal" -> "helm_signal";
            case "weather" -> "sky_fen_noon sky_fen_mist rain_fen_east storm_fen_west rain_reed sky_reed "+
                    "sky_pine rain_pine rain_port sky_port sky_night rain_summit rain_pass";
            case "seasample" -> "sky_seasample_offing sky_seasample_again sky_seasample_shift sky_seasample_near";
            case "streetseam" -> "sky_streetseam_gate";
            case "whitewalls" -> "sky_whitewall_water sky_whitewall_flowers";
            case "portbreeze" -> "sky_gull_salt sky_gull_lift sky_gull_inner sky_gull_fish rain_gull_salt sky_gull_night sky_gull_inn";
            case "gull_coast" -> "sky_coast_cap sky_coast_bank sky_coast_skim sky_coast_feed sky_coast_reef "+
                    "storm_coast_post sky_coast_night sky_coast_return";
            case "tideline" -> "sky_tideline_stones storm_tideline_dark rain_tideline_pier sky_tideline_inn";
            case "reef_slope" -> "sky_reef_flank sky_reef_bow sky_reef_south sky_reef_ribs storm_reef_near sky_reef_depth "+
                    "sky_reef_dark sky_reef_lens sky_reef_pass sky_reef_west sky_reef_late storm_reef_wet sky_reef_astern";
            case "pier_watch" -> "sky_pierrun_6_lift rain_pierrun_6_low rain_pierrun_6_roof sky_pierrun_6_ask "+
                    "sky_pierrun_7_lift rain_pierrun_7_low rain_pierrun_7_roof";
            case "pier_watch_outer" -> "sky_pierrun_4_lift rain_pierrun_4_roof sky_pierrun_5_lift rain_pierrun_5_roof "+
                    "sky_pierrun_8_lift rain_pierrun_8_roof";
            case "pack_west" -> "sky_pack_pass sky_pack_away sky_pack_span";
            case "pack_turn" -> "sky_bale_turn";
            case "pack_talk" -> "sky_bale_talk";
            case "bridge_out" -> "sky_hurdle_east";
            case "bridge_home" -> "sky_hurdle_west";
            case "bridge_rain" -> "rain_salute_east";
            case "bridge_sun" -> "sky_salute_east";
            case "bridge_late" -> "sky_salute_dark_east";
            case "voyage" -> "voyage_salt";
            case "voyage_rain" -> "rain_voyage_salt";
            case "guest" -> "voyage_guest";
            case "voyage_escort","voyage_recall","voyage_hooks","voyage_rails" -> route;
            case "voyage_board","voyage_haul","voyage_passage","voyage_watch","voyage_drift" -> route;
            default -> throw new IllegalArgumentException("Use a separate launch for "+route);
        };
    }
    // Preserve the historical names of one-off screenshots. Two independent
    // worlds in one process can exercise the same button or hold a different meal.
    static String photo(String view,String label){
        return System.getProperty("atlas.nextWorld","").isBlank()?label:"series_"+view+"_"+label;
    }
    static AtlasSmokeSeries open(Path game,String initial,String next,boolean film)throws IOException {
        if(next==null||next.isEmpty())return null;
        if(film||initial==null)throw new IllegalArgumentException("Series needs a route, no recording");
        Path tools=game.getParent().getParent().resolve("tools");
        Path first=Path.of(initial).toAbsolutePath().normalize();
        String leaf=first.getFileName().toString();
        if(!tools.equals(tools.toRealPath())||!tools.equals(first.getParent())||!leaf.endsWith(".tsv"))
            throw new IOException("Series needs the project's own tools folder");
        String[] names=(leaf.substring(0,leaf.length()-4)+","+next).split(",",-1);
        if(names.length<2||names.length>4)throw new IllegalArgumentException("Select two to four independent routes");
        var jobs=new ArrayList<Job>();
        Set<String> seen=new HashSet<>(), labels=new HashSet<>();
        for(String name:names){
            if(!seen.add(name))throw new IllegalArgumentException("Duplicate route "+name);
            String pattern=switch(name){
                case "roadface","roadface_short" -> "sky_"+name;
                case "greenway" -> "(sky|rain)_cart_(gate|board|reed|market|store)";
                case "greenrain" -> "rain_cart_gate";
                case "marketlife" -> "(sky|rain)_redlife_[a-z]+";
                case "lanternroad" -> "(sky|rain)_lamps_[a-z]+";
                case "streetfaces" -> "sky_streetface_(runner|peddler|weaver|water|flowers)";
                case "foottraffic" -> "(sky|rain)_southwalk_[a-z]+";
                case "port_workday","port_workday_outer","port_workday_loop" -> "(sky|rain)_workday_[4-8]_(day|rain|night|loop)";
                default -> null;
            };
            String rows=pattern==null?sequence(name):null;
            Path file=tools.resolve(name+".tsv");
            if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||!file.toRealPath().equals(file))
                throw new IOException("Missing or redirected route "+name);
            var views=AtlasSmokeViews.read(file.toString());
            if(rows!=null&&!views.stream().map(View::name).toList().equals(List.of(rows.split(" "))))
                throw new IllegalArgumentException("Unexpected series rows for "+name);
            for(var view:views){
                // These short drills and the passenger conversation all start on
                // the same salt pier. Reject a shortened or relocated fixture.
                if(rows!=null&&rows.startsWith("helm_")&&!view.equals(new View(rows,-16394.5,66,11973.5,
                        AtlasSmokeViews.Height.EXACT,-90,-5,1500,!name.startsWith("shoal_"),0,32)))
                    throw new IllegalArgumentException("Unexpected steering start for "+name);
                boolean guest=name.equals("guest");
                if((guest||Set.of("voyage_escort","voyage_recall","voyage_hooks","voyage_rails").contains(name))&&
                        !view.equals(new View(rows,-16394.5,66,11973.5,AtlasSmokeViews.Height.EXACT,-90,-5,
                                1500,guest,0,guest?12:32)))
                    throw new IllegalArgumentException("Unexpected salt pier setup for "+name);
                if(name.startsWith("voyage")&&(view.height()!=AtlasSmokeViews.Height.EXACT||view.y()!=66||view.walk()!=0))
                    throw new IllegalArgumentException("Expected a single pier start for "+name);
                if((pattern!=null&&!view.name().matches(pattern))||!labels.add(view.name().toLowerCase(Locale.ROOT)))
                    throw new IllegalArgumentException("Unsupported or repeated view "+view.name());
            }
            jobs.add(new Job(name,views));
        }
        return new AtlasSmokeSeries(jobs);
    }
}
