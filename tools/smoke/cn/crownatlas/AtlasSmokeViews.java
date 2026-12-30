package cn.crownatlas;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * UTF-8, one view per line. Delimit with tabs, spaces or commas. # is a comment.
 * name x y z yaw pitch time [gui] [walkTicks] [settleTicks]
 * village 10.5 ground 64.5   0  4 sunset  F1  110 80
 * ridge   10.5 +90    64.5 180 25 sunrise F1    0 140
 * boat_bay 2350.5 64 38.5 -90 -3 morning F1 160 100
 * A boat_ row with a positive duration starts in open water at Y=64.
 * The driver boards a fresh vanilla boat, rows, takes an end photo and
 * dismounts. The single trek_white_sail row requests the entire walk from
 * the default spawn, with the route and photos supplied by AtlasSmokeTrek.
 * Height is the player's feet, not eye height. Absolute Y is accepted as well.
 * Positive pitch looks down. Yaw 0 is south, 90 west, 180 north, -90 east.
 */
final class AtlasSmokeViews {
    private AtlasSmokeViews(){}
    enum Height { GROUND, ABOVE, EXACT }
    record View(String name,double x,double y,double z,Height height,float yaw,float pitch,
                int time,boolean hide,int walk,int settle){
        double feet(double floor){return switch(height){
            case GROUND->floor;
            case ABOVE->floor+y;
            case EXACT->y;
        };}
        boolean trek(){return name.equals("trek_white_sail");}
        boolean crossing(){return name.equals("boat_bell")&&walk>0;}
        boolean boat(){return name.startsWith("boat_")&&walk>0;}
        boolean airborne(){return height!=Height.GROUND&&walk==0;}
    }
    static int ticks(String raw,int min,int max){
        int i=Integer.parseInt(raw);
        if(i<min||i>max)throw new IllegalArgumentException("Expected "+min+".."+max+", got "+raw);
        return i;
    }
    static double number(String value,double min,double max){
        double d=Double.parseDouble(value);
        if(!Double.isFinite(d)||d<min||d>max)throw new IllegalArgumentException("Bad coordinate or angle "+value);
        return d;
    }
    private static int sky(String value){
        return switch(value.toLowerCase(Locale.ROOT)){
            case "sunrise","dawn"->23400;
            case "morning"->1500;
            case "noon","day"->6000;
            case "sunset","dusk"->12600;
            case "night","midnight"->18000;
            default->ticks(value,0,23999);
        };
    }
    private static boolean hide(String raw){
        return switch(raw.toLowerCase(Locale.ROOT)){
            case "f1","hide","off"->true;
            case "hud","show","on"->false;
            default->throw new IllegalArgumentException("GUI must be F1 or hud");
        };
    }
    static List<View> read(String file) throws IOException {
        if(file==null||file.isBlank())return List.of();
        var path=Path.of(file).toAbsolutePath().normalize();
        if(!Files.isRegularFile(path)||Files.size(path)>262144)
            throw new IOException("Bad view file "+path);
        var views=parse(Files.readAllLines(path,StandardCharsets.UTF_8));
        var fileName=path.getFileName().toString();
        if((fileName.startsWith("rye_")||fileName.startsWith("regional_")||AtlasSmokePreflight.fromMain(views.get(0).name()))&&
                (!AtlasSmokePreflight.fromMain(views.get(0).name())||!fileName.equals(views.get(0).name()+".tsv")))
            throw new IllegalArgumentException("Main spawn survey needs its matching standalone table");
        return views;
    }
    static List<View> parse(List<String> lines){
        var views=new ArrayList<View>();
        var tags=new HashSet<String>();
        for(int i=0;i<lines.size();i++){
            String raw=lines.get(i).replace("\ufeff","").split("#",2)[0].trim();
            if(raw.isEmpty())continue;
            String[] s=raw.split("[,\\s]+",-1);
            if(s.length>=3&&s[0].equalsIgnoreCase("name")&&s[1].equalsIgnoreCase("x"))continue;
            try{
                if(s.length<7||s.length>10)throw new IllegalArgumentException("Expected 7..10 columns");
                if(!s[0].matches("[\\p{L}0-9_-]{1,60}")||!tags.add(s[0].toLowerCase(Locale.ROOT)))
                    throw new IllegalArgumentException("Unsafe or duplicate name "+s[0]);
                double x=number(s[1],-29999000,29999000),z=number(s[3],-29999000,29999000);
                Height h=s[2].equalsIgnoreCase("ground")?Height.GROUND:
                        s[2].startsWith("+")?Height.ABOVE:Height.EXACT;
                double y=h==Height.GROUND?0:number(s[2],h==Height.ABOVE?0:-4096,4096);
                float yaw=(float)number(s[4],-360,360),pitch=(float)number(s[5],-90,90);
                int walk=s.length>8?ticks(s[8],0,3600):0;
                if(walk>0&&h==Height.ABOVE)throw new IllegalArgumentException("Walk requires ground or solid absolute Y");
                if(walk>0&&s[0].startsWith("boat_")&&(h!=Height.EXACT||y!=64))
                    throw new IllegalArgumentException("Boat requires Y=64 at the water surface");
                var view=new View(s[0],x,y,z,h,yaw,pitch,sky(s[6]),s.length<=7||hide(s[7]),
                        walk,s.length<=9?85:ticks(s[9],12,2400));
                AtlasSmokePreflight.tag(view);
                views.add(view);
            }catch(IllegalArgumentException ex){
                throw new IllegalArgumentException("View line "+(i+1)+": "+ex.getMessage(),ex);
            }
        }
        if(views.isEmpty())throw new IllegalArgumentException("View file contains no rows");
        for(var v:views)if(v.name().startsWith("trek_")&&
                (!v.trek()||views.size()!=1||v.walk()!=0||v.x()!=.5||v.z()!=64.5||v.height()!=Height.GROUND))
            throw new IllegalArgumentException("Use trek_white_sail alone at the default spawn with walkTicks=0");
        AtlasSmokePreflight.plan(views);
        return List.copyOf(views);
    }
}
