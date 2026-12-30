package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.round;

/**
 * Immutable public road directions, not exploration records. The two streets
 * inside a town pair were surveyed outwards; reverse the second street when
 * joining them. Keep bends and distances from the actual generated roads.
 */
final class RegionalRoads {
    record Exit(int from,int to,int dir,int back,int type,int metres,int gateMetres,List<Point> line){
        Exit {line=List.copyOf(line);}
    }
    record Course(int city,int dir,int via,int metres,List<Integer> stops){
        Course {stops=List.copyOf(stops);}
    }

    // Do not enter Atlas from its own constructor or require the directory
    // while generating terrain. No dimension, player or chunk references.
    private static final class Index {
        static final RegionalRoads ALL=new RegionalRoads(Atlas.graph);
    }
    private final Exit[][] exits;
    private final Course[] courses;

    /** Null for a blind street, quay, closed gate, or invalid selection. */
    static Exit at(int town,int dir){
        var table=Index.ALL.exits;
        return town<0||town>=table.length||dir<0||dir>=4?null:table[town][dir];
    }
    /** Nearest walled city by road. No direction from inside a city to itself. */
    static Course city(int town){
        var table=Index.ALL.courses;
        return town<0||town>=table.length?null:table[town];
    }
    static String direction(int dir){
        return switch(dir){
            case E->"e";case S->"s";case W->"w";case N->"n";
            default->throw new IllegalArgumentException("Unknown road direction");
        };
    }
    private RegionalRoads(Routes graph){
        exits=new Exit[graph.towns.size()][4];
        courses=new Course[exits.length];
        for(var crossing:graph.crossings)connect(graph.legs,crossing);
        cities(graph.towns);
    }
    private void connect(List<Leg> legs,Crossing c){
        var a=c.from();
        var b=c.to();
        int ad=c.dir(),bd=c.back();
        var points=new ArrayList<Point>();
        points.add(legs.get(c.first()).a());
        // Distances use all the rounded street segments, before removing
        // collinear samples for the paper map.
        double span=0,total=0;
        for(int i=c.first();i<c.outside();i++){
            var l=legs.get(i);
            total+=l.len();
            if(i<c.second())append(points,l.b());
        }
        for(int i=c.outside();i<c.limit();i++){
            var l=legs.get(i);
            append(points,l.b());
            span+=l.len();
        }
        for(int i=c.outside()-1;i>=c.second();i--)append(points,legs.get(i).a());
        int metres=(int)round(total+span);
        int gates=(int)round(span+a.approach(ad)+b.approach(bd));
        int type=legs.get(c.outside()).type();
        exits[a.id()][ad]=new Exit(a.id(),b.id(),ad,bd,type,metres,gates,points);
        Collections.reverse(points);
        exits[b.id()][bd]=new Exit(b.id(),a.id(),bd,ad,type,metres,gates,points);
    }
    private static void append(ArrayList<Point> line,Point next){
        int n=line.size();
        if(n>=2){
            var a=line.get(n-2);
            var b=line.get(n-1);
            // Preserve reversing sections as well as turns.
            if(a.dist(b)+b.dist(next)-a.dist(next)<1e-9){
                line.set(n-1,next);
                return;
            }
        }
        line.add(next);
    }

    // Multi-source Dijkstra, once for the entire atlas. Distances decrease
    // strictly at each transfer. A traveller never gets sent round a loop.
    private void cities(List<Town> towns){
        record Step(int town,int cost,int goal,Exit onward){}
        var queue=new PriorityQueue<>(Comparator.comparingInt(Step::cost)
                .thenComparingInt(Step::goal).thenComparingInt(Step::town)
                .thenComparingInt(s->s.onward()==null?-1:s.onward().dir()));
        boolean[] visited=new boolean[exits.length];
        for(var t:towns)if(t.kind()==4)queue.add(new Step(t.id(),0,t.id(),null));
        while(!queue.isEmpty()){
            var s=queue.remove();
            if(visited[s.town()])continue;
            visited[s.town()]=true;
            var leg=s.onward();
            if(leg!=null){
                var stops=new ArrayList<Integer>();
                stops.add(s.town());
                if(leg.to()==s.goal())stops.add(s.goal());
                else stops.addAll(courses[leg.to()].stops());
                courses[s.town()]=new Course(s.goal(),leg.dir(),leg.to(),s.cost(),stops);
            }
            for(var e:exits[s.town()])if(e!=null&&!visited[e.to()])
                queue.add(new Step(e.to(),s.cost()+e.metres(),s.goal(),exits[e.to()][e.back()]));
        }
    }
}
