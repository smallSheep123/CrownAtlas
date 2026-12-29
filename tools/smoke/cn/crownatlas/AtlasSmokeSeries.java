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
                default -> throw new IllegalArgumentException("Use a separate launch for "+name);
            };
            Path file=tools.resolve(name+".tsv");
            if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||!file.toRealPath().equals(file))
                throw new IOException("Missing or redirected route "+name);
            var views=AtlasSmokeViews.read(file.toString());
            for(var view:views){
                if(!view.name().matches(pattern)||!labels.add(view.name().toLowerCase(Locale.ROOT)))
                    throw new IllegalArgumentException("Unsupported or repeated view "+view.name());
            }
            jobs.add(new Job(name,views));
        }
        return new AtlasSmokeSeries(jobs);
    }
}
