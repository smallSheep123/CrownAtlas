package cn.crownatlas;

import java.nio.file.*;
import java.io.*;
import java.util.*;

import static cn.crownatlas.Routes.*;
import static cn.crownatlas.SettlementPlan.*;
import static java.lang.Math.*;

/** Keep the atlas key, the actual porch brackets and the close-ups together. */
final class SignViews {
    record Location(Town town,Plot p,int score){
        String key(){return p.use().name().toLowerCase(Locale.ROOT);}
        int step(){return 2;}
        int bx(){return p.x()+DX[p.face()]*(p.b()+step())+2*DZ[p.face()];}
        int bz(){return p.z()+DZ[p.face()]*(p.b()+step())-2*DX[p.face()];}
        int ground(){return Atlas.at(p.doorX(),p.doorZ()).y();}
        void shoot(){
            int dx=DX[p.face()],dz=DZ[p.face()],side=-1;
            int offset=3;
            int x=bx()+dx*2+dz*offset*side,z=bz()+dz*2-dx*offset*side;
            double yaw=toDegrees(atan2(2*dx+side*offset*dz,-2*dz+side*offset*dx));
            var cell=Atlas.at(x,z);
            double y=max(ground()+1.125,cell.y()+(cell.grade()>=.5?1.625:1.125));
            int pitch=(int)round(toDegrees(atan2(y+1.62-ground()-3.43,sqrt(13))));
            System.out.printf(Locale.ROOT,"sign_%s %.1f %.3f %.1f %.2f %d 1980 F1 0 46%n",
                key(),x+.5,y,z+.5,yaw,pitch);
        }
    }
    static List<Location> places(){
        var byUse=new EnumMap<Use,Location>(Use.class);
        for(var t:Atlas.graph.towns)if(t.kind()==4){
            var plan=get(t.id());
            for(var p:plan.plots){
                if(p.use()==Use.HOME||p.use()==Use.MILL)continue;
                int score=(t.id()==2?250:0)+min(8,p.approach())*4+(plan.streets.row(p)!=null?12:0);
                var loc=new Location(t,p,score);
                var prev=byUse.get(p.use());
                if(prev==null||prev.score<score)byUse.put(p.use(),loc);
            }
        }
        if(byUse.size()!=12)throw new IllegalStateException("Missing trades "+byUse.keySet());
        return List.copyOf(byUse.values());
    }
    static String index()throws IOException{
        var list=new StringJoiner(",\n","[","]");
        for(var v:places()){
            var p=v.p;
            var art=Files.readAllBytes(Path.of("src/main/resources/assets/crownatlas/textures/block/sign",v.key()+".png"));
            list.add(String.format(Locale.ROOT,
                "{key:'%s',label:'%s',city:'%s',door:[%d,%d],icon:'data:image/png;base64,%s'}",
                v.key(),p.use().label,v.town.name(),p.doorX(),p.doorZ(),Base64.getEncoder().encodeToString(art)));
        }
        return list.toString();
    }
    public static void main(String[] args){
        for(var loc:places()){
            System.out.printf(Locale.ROOT,"# %s %d %d %d %d%n",loc.key(),loc.town.id(),loc.bx(),loc.ground()+3,loc.bz());
            loc.shoot();
        }
        System.out.println("clock_road -70.5 ground -1341.5 180 -25 1350 F1 64 55");
    }
}
