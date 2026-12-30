package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.WildReach.Part.*;
import cn.crownatlas.WildReach.Part;

/** The same block plan as generation, on the real Atlas survey. No game or registry. */
public final class WildReachCheck {
    private record Pos(int x,int y,int z){}
    private record Chunk(int x,int z){}
    private static final int[][] TRAIL={{2,-484},{7,-495},{17,-506},{27,-516},
            {38,-527},{46,-539},{56,-549},{61,-557}};
    private static void check(boolean ok,String why){
        if(!ok)throw new IllegalStateException(why);
    }
    private static void owned(Chunk c,int x,int z){
        check(Math.floorDiv(x,16)==c.x&&Math.floorDiv(z,16)==c.z,"outside chunk "+x+","+z);
    }
    private static Map<Pos,Part> build(List<Chunk> order){
        var blocks=new HashMap<Pos,Part>();
        for(Chunk c:order){
            WildReach.draw(c.x*16,c.z*16,(x,z)->{
                owned(c,x,z);
                return Atlas.at(x,z).y();
            },(x,y,z,part)->{
                owned(c,x,z);
                int u=Math.floorMod(x,16),v=Math.floorMod(z,16);
                check(u>0&&u<15&&v>0&&v<15,"touching a seam");
                var old=blocks.put(new Pos(x,y,z),part);
                check(old!=PILLOW&&old!=BLANKET&&old!=RATIONS&&old!=BENCH,"overwrote furniture");
            });
        }
        return blocks;
    }
    private static void survey(Map<Pos,Part> blocks){
        var road=Atlas.graph.legs.stream().min(Comparator.comparingDouble(l->
                l.distanceSq(71,-569,l.factor(71,-569)))).orElseThrow();
        double distance=Math.sqrt(road.distanceSq(71,-569,road.factor(71,-569)));
        check(road.type()==Routes.KING&&distance>115&&distance<119,"wrong side road");
        for(var at:blocks.keySet()){
            int x=at.x,z=at.z;
            var c=Atlas.at(x,z);
            check(!c.water()&&!c.span()&&!c.quay()&&!c.reserved()&&!c.spur()&&!c.road()
                    &&c.dist()>5.5&&c.y()==c.bed(),"reserved or wet "+at);
            for(var town:Atlas.tile(x,z).towns)
                check(Math.max(Math.abs(x-town.x()),Math.abs(z-town.z()))>183,"town frontage");
            for(var site:Atlas.tile(x,z).places)
                check(Math.max(Math.abs(x-site.x()),Math.abs(z-site.z()))>72,"wayside lot");
            for(var marker:Atlas.tile(x,z).markers)
                check(Math.max(Math.abs(x-marker.x()),Math.abs(z-marker.z()))>5,"old marker");
            if(x>=68){
                check(c.district()==1&&c.y()>=99&&c.y()<=100,"forest changed "+at);
                check(at.y>=c.y(),"dug under ground");
            }
        }
        System.out.printf(Locale.ROOT,"WILD_SURVEY distance=%.3f chunk=(4,-36) entry=(71,101,-566)%n",distance);
    }
    // Test the ground profile only. Visibility past branches needs a new world.
    private static void sight(int x,int z,int a,int b,double y){
        double eye=Atlas.at(x,z).y()+2.62;
        int samples=(int)Math.ceil(Math.hypot(a-x,b-z)*8);
        int previous=Atlas.at(x,z).y();
        for(int k=1;k<=samples;k++){
            double f=(double)k/samples;
            int u=(int)Math.floor(x+.5+(a-x)*f),v=(int)Math.floor(z+.5+(b-z)*f);
            var c=Atlas.at(u,v);
            check(!c.water()&&!c.span()&&!c.spur()&&!c.reserved()&&!c.quay(),"obstructed trace "+u+","+v);
            check(c.y()+1<eye+(y-eye)*f,"ridge masks blaze "+u+","+v);
            check(Math.abs(c.y()-previous)<=1,"cliff "+u+","+v);
            previous=c.y();
        }
    }
    private static void approach(Map<Pos,Part> blocks){
        int x=-5,z=-481;var c=Atlas.at(x,z);
        check(c.road()&&c.route()==Routes.KING,"no road to leave");
        for(int[] point:TRAIL){
            int u=point[0],v=point[1],y=Atlas.at(u,v).y();
            check(blocks.get(new Pos(u,y+1,v))==FOOTING&&blocks.get(new Pos(u,y+2,v))==CLOTH,"lost trail mark");
            check(Math.hypot(x-u,z-v)<16,"marker spacing");
            sight(x,z,u,v,y+2.5);
            x=u;z=v;
        }
        sight(x,z,71,-566,103.5);
        for(int i=70;i<=71;i++)for(int j=-565;j<=-564;j++)
            check(Atlas.at(i,j).y()==100&&blocks.get(new Pos(i,101,j))==null,"south threshold");
    }
    private static void shelter(Map<Pos,Part> b){
        for(int z=-566;z>=-571;z--){
            check(b.get(new Pos(71,100,z))==(z==-566?CROSS:BOARD),"hole in floor");
            Part low=b.get(new Pos(71,101,z));
            check((low==CLEAR||low==MAT)&&b.get(new Pos(71,102,z))==CLEAR,"blocked aisle");
        }
        for(int x=68;x<=74;x++)for(int z=-573;z<=-566;z++)
            check(b.get(new Pos(x,107-Math.abs(x-71),z))==(x<71?ROOF_E:x>71?ROOF_W:CAP),"roof");
        check(b.get(new Pos(70,101,-571))==PILLOW&&b.get(new Pos(70,101,-570))==BLANKET,"bed");
        check(b.get(new Pos(72,101,-571))==BENCH&&b.get(new Pos(72,101,-570))==BOARD
                &&b.get(new Pos(72,102,-570))==RATIONS,"work table or meal");
        for(Part one:List.of(PILLOW,BLANKET,BENCH,RATIONS))
            check(Collections.frequency(b.values(),one)==1,"duplicate "+one);
        for(var e:b.entrySet())if(e.getValue()==LAMP){
            var p=e.getKey();
            check(b.get(new Pos(p.x,p.y+1,p.z))==CROSS,"unsupported lantern");
        }
        check(b.get(new Pos(71,103,-566))==LAMP,"no porch beacon");
    }
    public static void main(String[] args){
        var order=new ArrayList<Chunk>();
        for(int x=-2;x<=6;x++)for(int z=-38;z<=-29;z++)order.add(new Chunk(x,z));
        var b=build(order);
        survey(b);approach(b);shelter(b);
        Collections.reverse(order);
        check(b.equals(build(order)),"order-dependent chunks");
        Collections.shuffle(order,new Random(143748));
        check(b.equals(build(order)),"non-deterministic plan");
        var used=new HashSet<Chunk>();
        for(var p:b.keySet())used.add(new Chunk(Math.floorDiv(p.x,16),Math.floorDiv(p.z,16)));
        check(used.size()==7,"unexpected footprint "+used);
        System.out.println("WILD_REACH_OK marks="+TRAIL.length+" surveyedChunks="+order.size()+
                " usedChunks="+used.size()+" plannedBlocks="+b.size()+" generationOrders=3");
    }
}
