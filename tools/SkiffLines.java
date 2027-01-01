package cn.crownatlas;

import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.Relief.SEA;

/** Optional chart for a player rowing a vanilla boat. The lines exist only
 * in the printed field book. Nothing is added to the shipping services,
 * beacons, terrain, or list of ports in the game. */
final class SkiffLines {
    private static final int RIVER=5, SEA_LANE=6, SLIP=7, LAKE=8, OFFSHORE=9, HAVEN=10;
    private record Point(int x,int z){}
    record Edge(int a,int b,int kind,int source,List<Integer> pts){}
    private final List<Edge> edges=new ArrayList<>();
    // 0..8 launch ramps, 9..17 port fairways, 18..20 headwaters,
    // 21..23 river mouths, 24..28 harbour turns on the shipping lanes.
    private final Point[] points=new Point[29];
    private void pin(int id,int x,int z){
        Point p=new Point(x,z);
        if(points[id]!=null&&!points[id].equals(p))throw new IllegalStateException("Unjoined course at "+id);
        points[id]=p;
    }
    private void link(int a,int b,int kind,int source,List<Integer> pts){
        pin(a,pts.get(0),pts.get(1));pin(b,pts.get(pts.size()-2),pts.get(pts.size()-1));
        if(a==b||pts.size()<4||edges.stream().anyMatch(e->e.a==a&&e.b==b||e.b==a&&e.a==b))
            throw new IllegalArgumentException(a+" "+b);
        edges.add(new Edge(a,b,kind,source,List.copyOf(pts)));
    }
    private void crossing(int a,int b,int...via){
        List<Integer> line=new ArrayList<>();
        line.add(points[a].x);line.add(points[a].z);
        for(int i:via)line.add(i);
        line.add(points[b].x);line.add(points[b].z);
        link(a,b,a>=21?OFFSHORE:LAKE,-1,line);
    }
    void river(int id,List<Integer> line){link(18+id,21+id,RIVER,id,line);}
    void channel(int port,List<Integer> line){link(9+port,20+port,HAVEN,-1,line);}
    void lane(int left,int right,int id,List<Integer> line){link(20+left,20+right,SEA_LANE,id,line);}
    static SkiffLines chart(){
        var map=new SkiffLines();
        PassageBook.waters(map);
        map.fill();
        return map;
    }
    Edge edge(int a,int b){
        return edges.stream().filter(e->e.a==a&&e.b==b).findFirst().orElseThrow();
    }
    static List<Edge> trunks(){
        return chart().edges.stream().filter(e->e.kind==OFFSHORE||e.kind==LAKE&&e.a>=18).toList();
    }

    private void fill(){
        for(var h:HarbourPlan.ALL){
            // Begin in open water two blocks beyond the landing, then turn
            // into the entrance. City channels already include v=190..258.
            int u=HarbourPlan.SLIP,v=HarbourPlan.LIP+2;
            var p=new ArrayList<>(List.of(h.x(u,v),h.z(u,v),h.x(0,190),h.z(0,190)));
            if(h.id<4){p.add(h.x(0,258));p.add(h.z(0,258));}
            link(h.id,9+h.id,SLIP,-1,p);
        }
        // Five straight chords between the four town harbours touch land.
        crossing(9,10,3200,-100);crossing(9,11,4800,800);crossing(9,12,4200,700);
        crossing(10,11,6600,-800);crossing(10,12,5500,-300);crossing(11,12);
        crossing(9,18,4800,-500);crossing(9,19,4300,700);crossing(9,20,5400,1000);
        crossing(10,18);crossing(10,19);crossing(10,20,6600,-800);
        crossing(11,18,6600,-800);crossing(11,19,7500,700);crossing(11,20,8800,-900);
        crossing(12,18);crossing(12,19);crossing(12,20,7600,1200);
        crossing(18,19,5500,-300);crossing(18,20,6600,-800);crossing(19,20);
        // Join the shipping lanes at their outer turns. A route through
        // the middle harbour must never double back along its inlet.
        crossing(21,25);crossing(22,28);
        crossing(23,25,22000,-17200);crossing(23,28,22000,17300);
        if(edges.size()!=45||Arrays.asList(points).contains(null))throw new AssertionError("Missing rowing route");
    }
    String json(){
        fill();
        var rows=new StringJoiner(",\n","[","]");
        for(var e:edges)rows.add("["+e.a+","+e.b+","+e.kind+","+e.source+","+
                (e.kind==RIVER?"[]":e.pts.toString().replace(" ",""))+"]");
        return rows.toString();
    }

    // Exercise every segment drawn on the chart. At the ramp the boat is
    // normally 2 blocks from land. Keep the strip narrow there. Elsewhere
    // include a two-block steering margin on either side of the centre.
    private int samples,minimumDepth=999,minimumAir=999,bridges,checks;
    private void verify(int x,int z,int radius){
        samples++;
        for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
            int a=x+dx,b=z+dz;
            var c=Atlas.at(a,b);
            int depth=SEA-c.bed();
            boolean clear=depth>=2&&!c.spur()&&!c.quay()&&(!c.span()||c.road());
            checks++;minimumDepth=min(minimumDepth,depth);
            if(c.road()){
                int d=Outflow.distance(a,b);
                int height=RiverSpan.air(a,b,c);
                clear&=c.span()&&d<=Outflow.FAIRWAY&&height>=RiverSpan.AIR;
                minimumAir=min(minimumAir,height);bridges++;
            }
            boolean inside=false;
            for(var h:HarbourPlan.ALL){
                if(abs(a-h.x)>270||abs(b-h.z)>270)continue;
                int u=h.u(a,b),v=h.v(a,b);
                if(abs(u)<=80&&v>=98&&v<=253){
                    inside=true;clear&=v>HarbourPlan.LIP&&u>=-17&&u<=16;
                }
            }
            if(c.reserved()&&!inside)clear=false;
            var tile=Atlas.tile(a,b);
            for(var m:tile.lights)if(max(abs(a-m.x()),abs(b-m.z()))<=(m.kind()<2?1:4))clear=false;
            for(var s:SeaMarks.sites())if(abs(a-s.x())<=s.rx()&&abs(b-s.z())<=s.rz())clear=false;
            for(var s:tile.places)if(max(abs(a-s.x()),abs(b-s.z()))<=34)clear=false;
            if(!clear)throw new IllegalStateException("Unsafe rowing position "+a+" "+b);
        }
    }
    static int checkedDepth(Edge... route){
        var survey=new SkiffLines();
        for(var e:route)survey.checkLine(e.pts,e.kind==SLIP);
        return survey.minimumDepth;
    }
    static int checkedLakeDepth(List<Integer> track){
        var survey=new SkiffLines();
        survey.checkLine(track,false);
        return survey.minimumDepth;
    }
    private void checkLine(List<Integer> p,boolean slip){
        for(int j=2;j<p.size();j+=2){
            int x=p.get(j-2),z=p.get(j-1),dx=p.get(j)-x,dz=p.get(j+1)-z;
            int steps=max(abs(dx),abs(dz));
            for(int k=0;k<=steps;k++){
                double t=steps==0?0:k/(double)steps;
                verify(x+(int)round(dx*t),z+(int)round(dz*t),slip&&j==2?1:2);
            }
        }
    }
    private void checkRoutes(){
        for(var e:edges)checkLine(e.pts,e.kind==SLIP);
        if(bridges==0)throw new AssertionError("No bridge checked");
        System.out.printf(Locale.ROOT,"ROWING %d stops, %d links, %d samples, %d columns, depth >= %d, headroom >= %d%n",
                points.length,edges.size(),samples,checks,minimumDepth,minimumAir);
    }
    public static void main(String[] args){
        var map=chart();map.checkRoutes();
        LakeAudit.verify(map.edges);
    }
}
