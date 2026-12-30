package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import static java.lang.Math.*;
import static cn.crownatlas.Relief.hash;
import static cn.crownatlas.Routes.*;

/** Standalone Java 17 sample of the real atlas and its surface plan.
 * Reports material repetition along roads, before any client rendering.
 * Pass a previously accepted geometry fingerprint to detect map changes. */
public final class RoadSurvey {
    private static final String[] LABEL={"highway","cart","pass","towpath","trail"};
    private final int[] active=new int[5],samples=new int[5],adjacent=new int[5],
        repeats=new int[5],isolated=new int[5],triples=new int[5],margins=new int[5];
    private final boolean[] slopes=new boolean[RoadWear.values().length];
    private long oldShape=1,shape=1,look=1;
    private int guards,edges,checked;
    private RoadSurvey() throws Exception{
        String atlas=Files.readString(Path.of("tools/atelier/StreetBindings.json"));
        for(var face:RoadWear.values())
            slopes[face.ordinal()]=atlas.contains("\""+face.name().toLowerCase(Locale.ROOT)+"\"");
    }
    private static void fail(String what,int x,int z){
        throw new IllegalStateException(what+" at "+x+","+z);
    }
    // 0 untouched; 1 loose, bevelled bank; 2 solid kerb; 3 low fragment.
    private static int original(Atlas.Cell c,int x,int z){
        double d=c.dist()-WIDTH[c.route()];
        int r=hash(218,x,z)%100;
        if(c.route()==KING&&d<1.1)return 2;
        if(d<1.25&&r<51)return 1;
        return c.route()==PASS&&d<2&&r<66?3:0;
    }
    private static int profile(RoadWear face){
        if(face==null)return 0;
        if(face.raisedStone())return 3;
        return switch(face){
            case GRAVEL,GRASS_BLOCK,PODZOL,MOSS_BLOCK,COARSE_DIRT,ROOTED_DIRT,TUFF,TERRACOTTA->1;
            case MOSSY_COBBLESTONE,COBBLESTONE,STONE_BRICKS,MOSSY_STONE_BRICKS,PACKED_MUD->2;
            default->throw new IllegalStateException("Unclassified shoulder "+face);
        };
    }
    private RoadWear sample(int x,int z){
        var c=Atlas.at(x,z);
        int r=c.route();
        int prior=0,now=0;
        RoadWear surface=RoadWear.surface(c,x,z);
        if(surface!=RoadWear.surface(c,x,z))fail("Unstable wear",x,z);
        if(c.road()){
            samples[r]++;
            if(surface!=null){
                if(c.reserved()||c.water()||c.quay()||c.span()||c.spur()||c.bed()<=69||r==BOARD)
                    fail("Protected road",x,z);
                if(!slopes[surface.ordinal()])fail("Missing slope "+surface,x,z);
                active[r]++;
            }else guards++;
        }else if(r>=0&&!c.reserved()&&!c.spur()&&!c.water()){
            if(surface!=null)fail("Paving outside roadway",x,z);
            RoadWear edge=RoadWear.edge(c,x,z);
            if(edge!=RoadWear.edge(c,x,z))fail("Unstable margin",x,z);
            prior=original(c,x,z);
            now=profile(edge);
            if(prior!=now)fail("Shoulder collision changed",x,z);
            if(now>0)margins[r]++;
        }
        if((x&15)==0||(x&15)==15||(z&15)==0||(z&15)==15)edges++;
        checked++;
        // Terrain, continuous grade and route type are surveyed upstream.
        // The shoulder class is the only choice that can change walk height.
        long bed=31L*x+z;
        bed=31L*bed+c.y();bed=31L*bed+c.bed();bed=31L*bed+r;
        bed=31L*bed+Double.doubleToLongBits(c.grade());
        oldShape=(oldShape*1000003L+bed)*31+prior;
        shape=(shape*1000003L+bed)*31+now;
        look=look*1000003L+(surface==null?0:surface.ordinal()+1);
        return surface;
    }
    private void sweep(){
        int leg=0;
        for(var l:Atlas.graph.legs){
            if(++leg%83!=0||l.len()<3)continue;
            int r=l.type(),reach=(int)ceil(WIDTH[r])+2;
            double u=l.dx()/l.len(),v=l.dz()/l.len();
            double x=(l.a().x()+l.b().x())*.5,z=(l.a().z()+l.b().z())*.5;
            // City interiors already have a full separate door survey.
            boolean town=false;
            for(var t:Atlas.tile((int)x,(int)z).towns)
                if(max(abs(t.x()-x),abs(t.z()-z))<=t.edge()+104){town=true;break;}
            if(town)continue;
            for(int d=-reach;d<=reach;d++){
                int px=Integer.MIN_VALUE,pz=Integer.MIN_VALUE;
                RoadWear last=null,prev=null;
                for(int j=-4;j<=4;j++){
                    int a=(int)round(x+j*u-d*v),b=(int)round(z+j*v+d*u);
                    if(a==px&&b==pz)continue;
                    px=a;pz=b;
                    var current=sample(a,b);
                    if(last!=null&&current!=null){
                        adjacent[r]++;
                        if(current==last)repeats[r]++;
                        if(prev!=null){
                            triples[r]++;
                            if(last!=prev&&last!=current)isolated[r]++;
                        }
                    }
                    prev=last;last=current;
                }
            }
        }
        int s=0;
        for(var site:Atlas.graph.places)if(++s%31==0){
            if(sample(site.footX(),site.footZ())!=null)fail("Branch overwritten",site.footX(),site.footZ());
        }
        for(int x=174;x<=320;x+=3)if(sample(x,0)!=null)fail("Bridge overwritten",x,0);
    }
    private void verify(String[] args){
        for(int r=0;r<5;r++){
            System.out.printf(Locale.ROOT,"%s planned=%d/%d margins=%d pairs=%d runs=%.1f%% singletons=%.1f%%%n",
                    LABEL[r],active[r],samples[r],margins[r],adjacent[r],
                    repeats[r]*100./max(1,adjacent[r]),isolated[r]*100./max(1,triples[r]));
            if(r==BOARD?active[r]!=0:active[r]==0||margins[r]==0||adjacent[r]==0)
                throw new IllegalStateException("Missing or changed route "+LABEL[r]);
        }
        String id=Long.toHexString(shape);
        System.out.printf(Locale.ROOT,"samples=%d chunkEdges=%d guarded=%d geometry=%s wear=%x%n",
                checked,edges,guards,id,look);
        if(oldShape!=shape||args.length!=0&&!args[0].equalsIgnoreCase(id))
            throw new IllegalStateException("Road profile changed");
    }
    public static void main(String... args)throws Exception{
        var test=new RoadSurvey();test.sweep();test.verify(args);
    }
}
