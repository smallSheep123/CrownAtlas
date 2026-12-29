package cn.crownatlas;

import java.util.ArrayList;
import java.util.Comparator;
import static java.lang.Math.*;

/** Conservative oriented outline shared by route planning and loaded-column
 * checks. Beam and length include rub rails, forefoot and rudder. */
record EscortHull(ShipFrame frame,double c,double s){
    static EscortHull of(EscortCourse.Pose p){
        var f=p.frame();
        return new EscortHull(f,abs(f.c()),abs(f.s()));
    }
    boolean overlaps(double x,double z,double rx,double rz,double margin){
        double beam=EscortCourse.BEAM+margin,end=EscortCourse.LENGTH+margin;
        return abs(x-frame.x())<=rx+beam*c+end*s&&abs(z-frame.z())<=rz+beam*s+end*c&&
                abs(frame.u(x,z))<=beam+rx*c+rz*s&&abs(frame.v(x,z))<=end+rx*s+rz*c;
    }
    private record Mark(double x,double z,double rx,double rz){}
    private static final class Chart {
        static final Mark[] ALL=marks();
        static final double REACH=java.util.Arrays.stream(ALL).mapToDouble(Mark::rx).max().orElse(0)+6;
        static Mark[] marks(){
            var result=new ArrayList<Mark>();
            for(var b:Tidewater.lights()){
                double radius=b.kind()<2?1.5:4.5;
                result.add(new Mark(b.x()+.5,b.z()+.5,radius,radius));
            }
            for(var b:SeaMarks.sites())result.add(new Mark(b.x()+.5,b.z()+.5,b.rx()+.5,b.rz()+.5));
            for(var h:Tidewater.cities)
                result.add(new Mark(h.x()+.5,h.portZ()+.5+h.sign()*129,105,132));
            result.sort(Comparator.comparingDouble(Mark::x));
            return result.toArray(Mark[]::new);
        }
    }
    boolean charted(){
        int lo=0,hi=Chart.ALL.length;
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            if(Chart.ALL[mid].x<frame.x()-Chart.REACH)lo=mid+1;else hi=mid;
        }
        for(int n=lo;n<Chart.ALL.length;n++){
            var m=Chart.ALL[n];
            if(m.x>frame.x()+Chart.REACH)break;
            if(overlaps(m.x,m.z,m.rx,m.rz,.82))return false;
        }
        return true;
    }
}
