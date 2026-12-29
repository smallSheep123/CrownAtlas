package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/**
 * No game bootstrap. Reconstruct the distance along each published road
 * independently of the sign selector. Check both approaches to the board.
 */
public final class RoadNotesCheck {
    private static void check(boolean good,Object reason){if(!good)throw new AssertionError(reason);}
    private static boolean end(Town t,Point p){
        for(int d=0;d<4;d++)if(t.gate(d).dist(p)<.00001)return true;
        return false;
    }
    private record Side(Town town,int dir){}
    // Validate every exterior route, including the minor roads with no boards.
    private static Map<Point,Integer> approaches(Routes g){
        var gates=new HashMap<Point,Side>();
        for(var t:g.towns)for(int d=0;d<4;d++)gates.put(t.gate(d),new Side(t,d));
        var leads=new HashMap<Point,Integer>();
        for(int i=0;i<g.legs.size();i++){
            var l=g.legs.get(i);
            if(l.offset()!=0||!gates.containsKey(l.a()))continue;
            while(!gates.containsKey(g.legs.get(i).b()))i++;
            for(var p:List.of(l.a(),g.legs.get(i).b())){
                var e=gates.get(p);var t=e.town();int d=e.dir();
                var door=t.entrance(d);
                var c=t.kind()==4?CityPlan.of(t):null;
                int lead=0;
                if(c!=null){
                    check(c.hasGate(d)&&FortPurpose.of(c,d)!=FortPurpose.WATCH,e);
                    check(door.x()==t.x()+c.gateX(d,0)&&door.z()==t.z()+c.gateZ(d,0),e);
                    lead=t.edge()-c.radius[d];
                }else check(door.equals(p),e);
                check(lead==t.approach(d)&&door.x()+DX[d]*lead==p.x()&&door.z()+DZ[d]*lead==p.z(),e);
                int last=0;
                for(int k=0;k<=lead;k++){
                    int x=(int)door.x()+DX[d]*k,z=(int)door.z()+DZ[d]*k;
                    var a=Atlas.at(x,z);
                    check(a.road()&&!a.water(),e);
                    int level=2*a.y()+(a.step()?1:0);
                    check(k==0||abs(level-last)<=2,e);last=level;
                    if(c!=null)check(c.streets.offset(d,c.radius[d]+k)==c.gateShift(d)
                            &&abs(c.wall(x-t.x(),z-t.z())-k)<.001,e);
                }
                check(leads.put(p,lead)==null,e);
            }
        }
        check(leads.size()==2*g.links.size(),"missing entrances");
        return leads;
    }
    private static int estimate(String line){
        // Conservative advances here. Actual resource pack widths are
        // measured separately on the client inside the smoke run.
        int n=0;
        for(int c:line.codePoints().toArray())n+=c==' '?4:c==','?2:c=='-'||c>='0'&&c<='9'?6:10;
        return n;
    }
    private static boolean next(Leg a,Leg b){
        return a.type()==b.type()&&abs(a.offset()+a.len()-b.offset())<.00001&&a.b().dist(b.a())<.00001;
    }

    public static void main(String... args){
        var g=Atlas.graph;
        var leads=approaches(g);
        var lookup=new IdentityHashMap<Leg,Integer>();
        for(int i=0;i<g.legs.size();i++)lookup.put(g.legs.get(i),i);
        int[] turns=new int[4];
        int count=0,eligible=0,king=0,cart=0,width=0,shelters=0,seams=0,gate=0;
        Map<Leg,List<Double>> placed=new IdentityHashMap<>();
        double narrowest=Double.MAX_VALUE;
        for(var m:g.markers){
            var b=g.notes.at(m);
            if(m.type()==KING||m.type()==CART)eligible++;
            if(m.type()==KING&&m.variant()%3==0){shelters++;check(b==null,m);}
            if(b==null)continue;
            check(b==g.notes.at(m)&&b.marker()==m&&b.safe(),m);
            check(m.type()==KING||m.type()==CART,m);
            int i=lookup.get(b.tangent()),start=i,last=i;
            while(start>0&&next(g.legs.get(start-1),g.legs.get(start)))start--;
            while(last+1<g.legs.size()&&next(g.legs.get(last),g.legs.get(last+1)))last++;
            var first=g.legs.get(start);
            double from=0,to=0;
            for(int j=start;j<=last;j++){
                var l=g.legs.get(j);
                if(j<=i)from+=l.a().dist(l.b());
                else to+=l.a().dist(l.b());
            }
            check(abs(b.roadOffset()-from)<.0001,b);
            from+=leads.get(first.a());to+=leads.get(g.legs.get(last).b());
            check(abs(b.station()-from)<.0001&&abs(b.length()-from-to)<.0001,b);
            placed.computeIfAbsent(first,k->new ArrayList<>()).add(from);
            int x=switch(m.dir()){case S->1;case N->-1;default->0;};
            int z=switch(m.dir()){case W->1;case Routes.E->-1;default->0;};
            check(b.x(1,0)==m.x()+x&&b.z(1,0)==m.z()+z&&b.x(-1,0)==m.x()-x&&b.z(-1,0)==m.z()-z,b);
            double forward=x*b.tangent().dx()+z*b.tangent().dz();
            check(abs(forward)>.69*b.tangent().len(),m);
            if(i<last){
                var after=g.legs.get(i+1);
                check((x*after.dx()+z*after.dz())*forward>0,"reversing curve "+m);
            }
            var entry=forward>0?b.left():b.right();var exit=forward>0?b.right():b.left();
            check(end(entry.town(),first.a())&&end(exit.town(),g.legs.get(last).b()),b);
            check(entry.distance()+exit.distance()==round(from+to),b);
            check(abs(entry.distance()-from)<=.750001&&abs(exit.distance()-to)<=.750001,b);
            check(b.left().line(true).equals("← "+b.left().title())&&b.right().line(false).equals(b.right().title()+" →"),b);
            for(var place:List.of(b.left(),b.right())){
                check(place.distance()>=90&&place.length().equals(place.distance()+"格"),b);
                var town=place.town();
                check(!place.title().isBlank(),b);
                if(town.name().isBlank())check(place.coords().equals(town.x()+","+town.z()),b);
                else check(place.title().equals(town.name())&&place.coords().isEmpty(),b);
                width=max(width,estimate(place.coords()));
                width=max(width,max(estimate(place.line(place==b.left())),estimate(place.length())));
            }
            check(width<=90,"panel too wide "+b);
            if(min(from,to)<320)gate++;
            if((b.x(-1,0)>>4)!=(b.x(1,0)>>4)||(b.z(-1,0)>>4)!=(b.z(1,0)>>4))seams++;
            turns[m.dir()]++;
            if(m.type()==KING)king++;else cart++;
            count++;
        }
        for(var group:placed.values()){
            Collections.sort(group);
            for(int i=1;i<group.size();i++)narrowest=min(narrowest,group.get(i)-group.get(i-1));
        }
        check(narrowest>=200,"spacing "+narrowest);
        for(int n:turns)check(n>0,"missing direction");
        check(king>0&&cart>0&&count<eligible*.25&&seams>0,"density or class");
        long total=g.links.stream().filter(link->link[2]==KING||link[2]==CART).count();
        check(placed.size()==total,"unmarked link, coverage "+placed.size()+"/"+total);
        System.out.printf(Locale.ROOT,"ROAD NOTES %d of %d posts; king=%d cart=%d; links=%d/%d; near gates=%d; shelters kept=%d; E/S/W/N=%s; seams=%d; min separation=%.1f; max estimated width=%d px%n",
                count,eligible,king,cart,placed.size(),total,gate,shelters,Arrays.toString(turns),seams,narrowest,width);
    }
}
