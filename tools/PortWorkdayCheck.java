package cn.crownatlas;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import static cn.crownatlas.StreetLifeRoutes.*;
import static java.lang.Math.*;

/** Pure route checks. AtlasSmokePortWorkday additionally checks real terrain
 * in both directions and follows the production actors through their shifts. */
public final class PortWorkdayCheck {
    private PortWorkdayCheck(){}
    private record Sample(double x,double z){}
    private static void check(boolean ok,String detail){
        if(!ok)throw new AssertionError(detail);
    }
    private static List<Sample> samples(Route route){
        var points=new ArrayList<Sample>();
        var stops=route.stops();
        for(int i=1;i<stops.length;i++){
            var a=stops[i];
            check(a.parent()>=0&&a.parent()<i,"bad parent "+route.id());
            var b=stops[a.parent()];
            double dx=b.x()-a.x(),dz=b.z()-a.z(),d=hypot(dx,dz);
            check(d>=1&&d<=13&&abs(a.y()-b.y())<=1,"bad leg "+route.id());
            int n=(int)ceil(d*4);
            for(int j=0;j<=n;j++)points.add(new Sample(a.x()+dx*j/n,a.z()+dz*j/n));
        }
        return points;
    }
    private static double distance(List<Sample> a,List<Sample> b){
        double best=Double.POSITIVE_INFINITY;
        for(var x:a)for(var y:b)best=min(best,hypot(x.x-y.x,x.z-y.z));
        return best;
    }
    private static double walk(Route route,int at,int to){
        double distance=0;
        var stops=route.stops();
        for(int i=0;at!=to;i++){
            check(i<stops.length,"route loop "+route.id());
            int next=route.next(at,to);
            var a=stops[at];var b=stops[next];
            check(a.parent()==next||b.parent()==at,"shortcut "+route.id());
            distance+=hypot(a.x()-b.x(),a.z()-b.z());
            at=next;
        }
        return distance;
    }
    private static void verify(int port,Route route){
        check(route.dayGoal(0)==route.outward()&&route.dayGoal(route.outward())==0,"no return");
        check(route.atWork(route.outward())==Wayfarer.Activity.WORK,"not working");
        check(walk(route,0,route.outward())>=14&&route.pause(route.outward())>=80,"short task");
        var h=HarbourPlan.ALL[port];
        for(int i=0;i<route.stops().length;i++){
            var s=route.stops()[i];
            check(s.y()==(h.v(s.x(),s.z())<150?67:66),"wrong pier elevation");
            for(int goal:new int[]{0,route.night(),route.outward()})
                check(walk(route,i,goal)<105,"distant goal "+route.id());
        }
        for(var p:samples(route)){
            double u=(p.x-h.x)*h.ux+(p.z-h.z)*h.uz,v=(p.x-h.x)*h.vx+(p.z-h.z)*h.vz;
            check(!(v>=165&&u<0)&&!(u>=30&&abs(v-179)<2),"boarding aisle "+route.id());
        }
    }
    public static void main(String[] args){
        var people=PortWorkday.workers();var chiefs=PortLifeRoutes.workers();
        check(people.length==10&&chiefs.length==5,"port coverage");
        var ids=new HashSet<String>();
        for(var chief:chiefs)ids.add(chief.id());
        for(int p=4;p<=8;p++){
            int i=p-4;
            var porter=people[i*2];var netter=people[i*2+1];
            check(porter.id().equals("quayload/"+p)&&porter.role()==Wayfarer.Role.PORTER,"wrong porter");
            check(netter.id().equals("netshop/"+p)&&netter.role()==Wayfarer.Role.NETTER,"wrong netter");
            check(ids.add(porter.id())&&ids.add(netter.id()),"duplicate worker");
            verify(p,porter);verify(p,netter);
            var a=samples(porter);var b=samples(netter);var c=samples(chiefs[i]);
            double gap=min(distance(a,b),min(distance(a,c),distance(b,c)));
            check(gap>=1.95,"crossing at port "+p+" gap "+gap);
            System.out.printf(Locale.ROOT,"PortWorkdayCheck port=%d cargo=%.2f nets=%.2f gap=%.2f samples=%d%n",
                    p,walk(porter,0,porter.outward()),walk(netter,0,netter.outward()),gap,a.size()+b.size());
        }
    }
}
