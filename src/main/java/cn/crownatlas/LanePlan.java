package cn.crownatlas;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/** Small pre-surveyed passages and outbuildings. Loading this table neither
 * samples terrain nor participates in laying out a city. Both the block
 * builder and the offline street guide read the same local directions. */
final class LanePlan {
    private LanePlan(){}
    enum Kind { THROUGH, SHED, BAY }
    record Lot(Kind kind,int x,int z,int dir,int reach,int y,
               CityPlan.Ward ward,SettlementPlan.Use home){
        Lot{
            if(dir<0||dir>(kind==Kind.THROUGH?1:3)||reach<2||reach>64||y<0||y>500)
                throw new IllegalArgumentException("Bad lane at "+x+","+z);
        }
        boolean through(){return kind==Kind.THROUGH;}
        boolean large(){return kind==Kind.SHED;}
        String photo(int town,int number){
            return (through()?"cutway_":"annex_")+town+"_"+number;
        }
        int depth(){return large()?1:0;}
        int radius(){return large()?2:1;}
        int centreX(){return x-depth()*DX[dir];}
        int centreZ(){return z-depth()*DZ[dir];}
        int start(){return through()?0:1;}
        int side(){return through()?1-dir:(dir+1)&3;}
        int colX(int along,int across){return x+along*DX[dir]+across*DX[side()];}
        int colZ(int along,int across){return z+along*DZ[dir]+across*DZ[side()];}
        int seed(int city){return SettlementPlan.mix(city,x,z);}
        int spanX(){return through()?0:DX[dir]==0?radius():1;}
        int spanZ(){return through()?0:DZ[dir]==0?radius():1;}
        int left(){return min(centreX()-spanX(),min(colX(reach-1,0),colX(reach-1,1)));}
        int right(){return max(centreX()+spanX(),max(colX(reach-1,0),colX(reach-1,1)));}
        int top(){return min(centreZ()-spanZ(),min(colZ(reach-1,0),colZ(reach-1,1)));}
        int bottom(){return max(centreZ()+spanZ(),max(colZ(reach-1,0),colZ(reach-1,1)));}
    }
    private static final Map<Integer,List<Lot>> towns=load();
    static List<Lot> at(int town){return towns.getOrDefault(town,List.of());}

    private static Map<Integer,List<Lot>> load(){
        var groups=new HashMap<Integer,List<Lot>>();
        try(var in=LanePlan.class.getResourceAsStream("infill.tsv")){
            if(in==null)throw new FileNotFoundException("infill.tsv");
            try(var rows=new BufferedReader(new InputStreamReader(in,StandardCharsets.US_ASCII))){
                for(String line;(line=rows.readLine())!=null;){
                    String[] a=line.split(" ");
                    if(a.length!=9)throw new IOException("Bad street survey row: "+line);
                    Kind kind=switch(a[0]){
                        case "L" -> Kind.THROUGH;
                        case "A" -> Kind.SHED;
                        case "B" -> Kind.BAY;
                        default -> throw new IOException("Unknown street feature: "+line);
                    };
                    var lot=new Lot(kind,Integer.parseInt(a[2]),Integer.parseInt(a[3]),
                        Integer.parseInt(a[4]),Integer.parseInt(a[5]),Integer.parseInt(a[6]),
                        kind==Kind.THROUGH?null:CityPlan.Ward.valueOf(a[7]),
                        kind==Kind.THROUGH?null:SettlementPlan.Use.valueOf(a[8]));
                    groups.computeIfAbsent(Integer.parseInt(a[1]),id->new ArrayList<>()).add(lot);
                }
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        groups.replaceAll((id,list)->List.copyOf(list));
        return Map.copyOf(groups);
    }
}
