package cn.crownatlas;

import static java.lang.Math.*;
import java.util.Locale;

/** Compare both inactive travel directions to the public gate survey. */
public final class PilgrimWayCheck {
    private static void require(boolean value,String message){
        if(!value)throw new AssertionError(message);
    }
    public static void main(String[] args){
        var road=PilgrimWay.reed();
        require(road.length()>1489&&road.length()<1620,"recorded path length "+road.length());
        require(road.point(0).equals(new PilgrimWay.Point(816.5,30.5))&&
                road.point(road.last()).equals(new PilgrimWay.Point(2308.5,58.5)),"missing covered stops");
        for(boolean east:new boolean[]{true,false}){
            var arrival=road.phase(east?road.length():0,east);
            require(abs(road.locate(arrival).pause()-PilgrimWay.WAIT)<1e-8,"endpoint rest skipped");
            var departure=road.locate(arrival+PilgrimWay.WAIT+.001);
            require(departure.east()!=east&&departure.pause()==0,"failed to leave terminal");
        }
        int steep=0,cells=0;
        for(int i=1;i<=road.last();i++){
            var p=road.point(i);
            var prev=road.point(i-1);
            require(p.distance(prev)<5.51,"long leg");
            require(p.x()>=prev.x()-.05,"walked backwards");
            double dx=(p.x()-prev.x())/p.distance(prev),dz=(p.z()-prev.z())/p.distance(prev);
            require(road.reached(i,true,p.x()-dz*1.35,p.z()+dx*1.35)==(i!=road.last()),"east bypass");
            require(road.reached(i-1,false,prev.x()+dz*1.35,prev.z()-dx*1.35)==(i!=1),"west bypass");
            require(!road.reached(i,true,p.x()-dx,p.z()-dz),"early advance");
            for(int k=0;k<=12;k++){
                var a=p.at(prev,k/12.);
                int x=(int)floor(a.x()),z=(int)floor(a.z());
                var c=Atlas.at(x,z);
                if(x>=905&&x<=2065)require(c.road()&&(!c.water()||c.span()),"missed road at "+x+" "+z+" "+c);
                if(c.y()>100)steep++;
                cells++;
            }
        }
        require(steep>500,"flat route");
        int frames=0;
        for(double delta:new double[]{.059,.086}){
            double run=road.period();
            var prev=road.locate(-delta);
            for(double p=0;p<run*3;p+=delta){
                var a=road.locate(p);
                require(a.next()>=0&&a.next()<=road.last(),"range");
                require(hypot(a.x()-prev.x(),a.z()-prev.z())<delta+.00001,"clock jump");
                require(abs(road.project(a.next(),a.east(),a.x(),a.z())-a.along())<1e-7,"projection");
                if(a.pause()>0)require(a.along()==0||a.along()==road.length(),"pause away from workshop");
                prev=a;frames++;
            }
        }
        for(int i=0;i<PilgrimWay.COUNT;i++){
            var a=road.locate(road.start(i));
            double phase=road.start(i),pace=PilgrimWay.pace(i);
            for(int tick=20;tick<=24000;tick+=20){
                phase=road.cycle(phase+20*pace);
                var loaded=road.locate(phase);
                var distant=road.locate(road.start(i)+tick*pace);
                require(loaded.east()==distant.east()&&hypot(loaded.x()-distant.x(),loaded.z()-distant.z())<1e-6,
                        "inactive road clock drift");
            }
            for(int j=0;j<i;j++){
                var b=road.locate(road.start(j));
                require(hypot(a.x()-b.x(),a.z()-b.z())>25,"overlapping departures");
            }
            System.out.printf(Locale.ROOT,"depart %d at x=%.2f z=%.2f y=%d direction=%s%n",
                    i,a.x(),a.z(),Atlas.at((int)a.x(),(int)a.z()).y(),a.east()?"east":"west");
        }
        double crossing=(road.locate(road.start(4)).along()-road.locate(road.start(3)).along())/
                (PilgrimWay.pace(4)+PilgrimWay.pace(3));
        var where=road.locate(road.start(3)+crossing*PilgrimWay.pace(3));
        System.out.printf(Locale.ROOT,"meeting at x=%.2f z=%.2f tick=%.0f%n",where.x(),where.z(),crossing);
        System.out.printf(Locale.ROOT,"PilgrimWayCheck distance=%.2f stops=%d samples=%d steep=%d frames=%d%n",
                road.length(),road.last()+1,cells,steep,frames);
    }
}
