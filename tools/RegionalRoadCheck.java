package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.abs;

/** Reconstruct the public connections from exterior legs alone. Neither the
 * extra crossing indices nor an already visited town are an input here. */
public final class RegionalRoadCheck {
    private record Gate(Town town,int direction){}
    private static void check(boolean good,Object reason){if(!good)throw new AssertionError(reason);}

    private static boolean passes(List<Point> line,Point p){
        for(int i=1;i<line.size();i++){
            var a=line.get(i-1);
            var b=line.get(i);
            double d=a.dist(b);
            if(a.dist(p)+p.dist(b)-d<1e-6)return true;
        }
        return false;
    }
    private static void geometry(Town a,int dir,Town b,int back,List<Leg> trunk){
        var road=RegionalRoads.at(a.id(),dir);
        var reverse=RegionalRoads.at(b.id(),back);
        check(road!=null&&reverse!=null,a);
        check(road.from()==a.id()&&road.to()==b.id()&&road.dir()==dir&&road.back()==back,a);
        check(reverse.from()==b.id()&&reverse.to()==a.id()&&reverse.dir()==back&&reverse.back()==dir,b);
        var line=road.line();
        check(line.get(0).equals(new Point(a.x(),a.z()))&&line.get(line.size()-1).equals(new Point(b.x(),b.z())),a);
        var other=new ArrayList<>(reverse.line());
        Collections.reverse(other);
        check(line.equals(other)&&road.metres()==reverse.metres()&&road.gateMetres()==reverse.gateMetres(),a);
        int type=trunk.get(0).type();
        check(road.type()==type&&reverse.type()==type,b);
        double middle=0,whole=0;
        for(var l:trunk){
            check(passes(line,l.a())&&passes(line,l.b()),l);
            middle+=l.len();
        }
        for(int i=1;i<line.size();i++)whole+=line.get(i-1).dist(line.get(i));
        check(road.metres()==Math.round(whole)&&road.metres()>road.gateMetres(),a);
        check(road.gateMetres()==Math.round(middle+a.approach(dir)+b.approach(back)),b);
    }
    private static int routes(Routes g,int[][] matrix){
        var gates=new HashMap<Point,Gate>();
        for(var t:g.towns)for(int d=0;d<4;d++)
            check(gates.put(t.gate(d),new Gate(t,d))==null,t);
        int n=0;
        for(int i=0;i<g.legs.size();i++){
            var l=g.legs.get(i);
            var a=gates.get(l.a());
            if(l.offset()!=0||a==null)continue;
            int first=i;
            while(!gates.containsKey(g.legs.get(i).b()))i++;
            var b=gates.get(g.legs.get(i).b());
            geometry(a.town,a.direction,b.town,b.direction,g.legs.subList(first,i+1));
            int x=a.town.id(),z=b.town.id();
            matrix[x][z]=matrix[z][x]=RegionalRoads.at(x,a.direction).metres();
            n++;
        }
        return n;
    }
    private static int cities(Routes g,int[][] matrix){
        int n=matrix.length,count=0;
        for(int k=0;k<n;k++)for(int i=0;i<n;i++)for(int j=0;j<n;j++)
            matrix[i][j]=Math.min(matrix[i][j],matrix[i][k]+matrix[k][j]);
        for(var t:g.towns){
            var c=RegionalRoads.city(t.id());
            if(t.kind()==4){check(c==null,t);continue;}
            count++;
            check(c!=null&&g.towns.get(c.city()).kind()==4,t);
            var stops=c.stops();
            check(stops.get(0)==t.id()&&stops.get(1)==c.via()&&stops.get(stops.size()-1)==c.city(),c);
            check(new HashSet<>(stops).size()==stops.size(),c);
            int via=0;
            for(int i=0;i<stops.size()-1;i++){
                var leg=RegionalRoads.city(stops.get(i));
                var next=RegionalRoads.at(stops.get(i),leg.dir());
                check(next.to()==stops.get(i+1)&&leg.city()==c.city(),leg);
                via+=next.metres();
            }
            check(via==c.metres()&&via==matrix[t.id()][c.city()],t);
            for(var other:g.towns)if(other.kind()==4)check(matrix[t.id()][other.id()]>=via,t);
        }
        return count;
    }
    private static RoadGuide.View look(int x,int z,int d){
        return RoadGuide.near(x,Atlas.at(x,z).y()+1,z,d);
    }
    private static void glances(){
        check(RoadGuide.facing(-90)==E&&RoadGuide.facing(0)==S&&RoadGuide.facing(90)==W,"yaw");
        check(RoadGuide.facing(180)==N&&RoadGuide.facing(-180)==N&&RoadGuide.facing(540)==N,"north wrap");
        check(RoadGuide.facing(45)<0&&RoadGuide.facing(-45)<0&&RoadGuide.facing(Float.NaN)<0,"diagonals");
        var v=look(0,0,N);
        check(v!=null&&!v.gate()&&v.exit().to()==1&&v.onward().city()==2,"green to red");
        check(look(0,0,S).onward()==null&&look(-88,-766,N).onward()==null,"no unnecessary transfer");
        check(look(-8051,-803,N).exit()==null&&look(-8051,-803,W).exit().to()==45,"blind street");
        check(look(-8051,-803,E).onward().stops().equals(List.of(56,67,78,77)),"western return");
        check(look(-2991,-276,N).exit().to()==77,"steel gate");
        check(RoadGuide.near(0,220,0,N)==null&&RoadGuide.near(0,25,0,N)==null,"above / below");
        check(RoadGuide.near(Integer.MAX_VALUE,80,0,N)==null&&RoadGuide.near(0,80,0,-1)==null,"invalid spot");
        check(RegionalRoads.at(-1,0)==null&&RegionalRoads.at(0,-1)==null&&RegionalRoads.at(0,4)==null
                &&RegionalRoads.city(Integer.MAX_VALUE)==null,"bad selection");
        for(var h:Inland.ports){
            int d=h.east(0,1)>h.x()?E:h.east(0,1)<h.x()?W:h.south(0,1)>h.z()?S:N;
            check(look(h.x(),h.z(),d)==null,h);
        }
        for(var h:Tidewater.cities)check(look(h.x(),h.z(),h.sign()>0?S:N)==null,h);
        var guide=new RoadGuide();
        for(int t=0;t<100;t++)check(guide.glance(v)==(t>=4&&t<65),"unstable exposure "+t);
        check(!guide.glance(null)&&!guide.glance(v),"re-entry");
        for(int t=0;t<8;t++)check(!guide.glance(look(0,0,t%2==0?N:S)),"flicker");
    }

    public static void main(String... args){
        var g=Atlas.graph;
        int n=g.towns.size();
        int[][] matrix=new int[n][n];
        for(int i=0;i<n;i++){Arrays.fill(matrix[i],100_000_000);matrix[i][i]=0;}
        int count=routes(g,matrix);
        check(count==g.links.size(),count);
        int[] types=new int[5];
        int actual=0,blind=0;
        for(var t:g.towns)for(int d=0;d<4;d++){
            var road=RegionalRoads.at(t.id(),d);
            var centre=look(t.x(),t.z(),d);
            if(road==null){
                if(centre!=null){check(centre.exit()==null&&centre.onward()==null,t);blind++;}
                continue;
            }
            types[road.type()]++;
            actual++;
            var door=t.entrance(d);
            var gate=look((int)door.x(),(int)door.z(),d);
            check(centre!=null&&!centre.gate()&&centre.exit()==road,t);
            check(gate!=null&&gate.gate()&&gate.exit()==road,t+" door "+door);
        }
        check(actual==count*2,actual);
        int cities=cities(g,matrix);
        glances();
        System.out.printf("REGIONAL ROADS %d links %d outlets %s %d local streets %d city paths%n",
                count,actual,Arrays.toString(types),blind,cities);
        for(int id:new int[]{0,1,5,56,67,78})System.out.println(id+" "+RegionalRoads.city(id));
    }
}
