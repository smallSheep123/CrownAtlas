package cn.crownatlas;

import java.util.HashSet;
import java.util.Locale;
import static java.lang.Math.*;

/** Offline progress, exact pause transitions, save/resume and lane separation. */
public final class GreenWayCheck {
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        var people=new HashSet<String>();
        var points=new HashSet<PilgrimWay.Point>();
        var interactions=new HashSet<String>();
        int frames=0;
        for(int n=0;n<GreenWay.COUNT;n++){
            String id=GreenWay.id(n);
            require(people.add(id)&&GreenWay.ask(id)!=null,"through identity");
            double pace=GreenWay.pace(n);
            var road=GreenWay.road(n);
            int sign=road.sign();
            require(road.length()>797&&road.length()<801&&sign>0,"cart road geometry");
            for(int i:new int[]{0,sign,road.last()})require(points.add(road.point(i)),"duplicate stopping point");
            require(!road.reached(sign,true,road.point(sign).x(),road.point(sign).z()+1),"missed stop");
            int spans=0;
            for(int i=1;i<=road.last();i++){
                var p=road.point(i-1);var q=road.point(i);
                require(p.distance(q)<=PilgrimWay.STEP+.01,"long step");
                for(int k=0;k<20;k++){
                    var s=p.at(q,k/20.);
                    var col=Atlas.at((int)floor(s.x()),(int)floor(s.z()));
                    if(col.span())spans++;
                    if(args.length>0)System.out.printf(Locale.ROOT,"%d %.6f %.6f %d %b%n",n,s.x(),s.z(),col.y()+1,col.span());
                }
            }
            require(spans>100,"missed spans");
            for(boolean east:new boolean[]{true,false}){
                double at=road.at(sign);
                var stop=road.locate(road.phase(at,east));
                double wait=stop.pause();
                require(stop.next()==sign&&stop.east()==east&&abs(wait/pace-(94+37*n))<1e-8,"missed pause");
                require(road.locate(road.moving(sign,east,at)).pause()==0,"premature pause");
                int next=sign+(east?1:-1);
                var leaving=road.locate(road.phase(at,east)+wait);
                require(leaving.pause()==0&&leaving.next()==next,"direction after pause");
                require(road.locate(road.moving(next,east,at)).next()==next,"paused twice");
                var end=road.locate(road.phase(east?road.length():0,east));
                require(abs(end.pause()-PilgrimWay.WAIT)<1e-7,"missing terminal");
            }
            double phase=GreenWay.start(n);
            var prev=road.locate(phase);
            int visits=0;
            for(int tick=1;tick*pace<road.period()*3;tick++){
                phase=road.cycle(phase+pace);
                var cur=road.locate(phase);
                require(hypot(prev.x()-cur.x(),prev.z()-cur.z())<=pace+1e-7,"jump");
                require(abs(road.project(cur.next(),cur.east(),cur.x(),cur.z())-cur.along())<1e-7,"projection");
                if(cur.pause()>0&&prev.pause()<=0)visits++;
                if(tick%20==0){
                    var after=road.locate(GreenWay.start(n)+tick*pace);
                    require(hypot(after.x()-cur.x(),after.z()-cur.z())<1e-6,"offline drift");
                }
                prev=cur;frames++;
            }
            require(visits==12,"unexpected number of pauses "+visits);
            if(args.length==0)System.out.printf(Locale.ROOT,"lane %s %.2fm spans=%d stops=%d rest=%s%n",
                    id,road.length(),spans,visits,road.point(sign));
        }
        for(var r:GreenWay.locals()){
            require(people.add(r.id())&&GreenWay.ask(r.id())!=null,"local identity");
            var path=r.stops();
            for(int i=0;i<path.length;i++){
                var a=path[i];var b=path[a.parent()];
                require(hypot(a.x()-b.x(),a.z()-b.z())<=12,"oversized local leg");
                require(interactions.add(a.x()+"/"+a.z()),"overlapping workers");
                for(int target=0;target<path.length;target++){
                    int k=0,j=i;
                    while(j!=target&&k++<path.length)j=r.next(j,target);
                    require(j==target,"disconnected branch");
                }
            }
        }
        require(GreenWay.ask("herbs/1")==null&&GreenWay.ask("dispatch/2")==null&&GreenWay.ask("sail_porter")==null,
                "original route dialogue overwritten");
        if(args.length==0)System.out.println("GREEN_OK people="+people.size()+" ticks="+frames+" distinct="+points.size());
    }
}
