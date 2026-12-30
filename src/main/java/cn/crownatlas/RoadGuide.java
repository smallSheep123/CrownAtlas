package cn.crownatlas;

import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/** A short glance down a street. Diagonal views and unrelated side alleys
 * are deliberately silent. No block search or edits to the survey ledger. */
final class RoadGuide {
    record View(int town,int dir,boolean gate){
        RegionalRoads.Exit exit(){return RegionalRoads.at(town,dir);}
        RegionalRoads.Course onward(){
            var course=RegionalRoads.city(town);
            return course!=null&&course.dir()==dir&&course.city()!=course.via()?course:null;
        }
    }
    private static final int SETTLE=5,DISPLAY=65;
    private View current;
    private int age;

    boolean glance(View view){
        if(view==null||!view.equals(current)){
            current=view;
            age=0;
        }
        if(current==null||age>=DISPLAY)return false;
        return ++age>=SETTLE;
    }

    static int facing(float yaw){
        if(!Float.isFinite(yaw))return -1;
        double turn=IEEEremainder(yaw,360);
        int step=(int)round(turn/90);
        return abs(turn-step*90)<=28?(step+S)&3:-1;
    }
    static View near(int x,int y,int z,int dir){
        if(dir<0||dir>=4||!SurveySheet.inside(x,z))return null;
        for(var t:Atlas.tile(x,z).towns){
            boolean centre=abs(x-t.x())<=12&&abs(z-t.z())<=12;
            if(!centre){
                var door=t.entrance(dir);
                double dx=x-door.x(),dz=z-door.z();
                if(abs(dx*DX[dir]+dz*DZ[dir])>16||abs(dx*DZ[dir]-dz*DX[dir])>5)continue;
            }
            // The quay is a perfectly good destination. Do not mark its
            // street as a cul-de-sac. A closed wall isn't a street either.
            if(RegionalRoads.at(t.id(),dir)==null){
                if(t.kind()==4){
                    if(!Atlas.graph.gateOpen(t,dir)||Tidewater.city(t.x(),t.z())!=null)continue;
                }
                boolean quay=false;
                for(var h:Inland.ports)if(h.x()==t.x()&&h.z()==t.z()
                        &&h.east(0,1)-h.x()==DX[dir]&&h.south(0,1)-h.z()==DZ[dir])quay=true;
                if(quay)continue;
            }
            var ground=Atlas.at(x,z);
            if(ground.road()&&abs(y-ground.y()-1)<=2)return new View(t.id(),dir,!centre);
        }
        return null;
    }
}
