package cn.crownatlas;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.ArrayList;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.Relief.*;

/** Small, deterministic rain marks on surveyed inland road courses only.
 * No client classes here: the same plan can be checked in a headless JVM. */
final class WetRoad {
    private WetRoad(){}
    static final int RADIUS=13, CACHE=32, MAX_FACES=192, MAX_POOLS=16, SCANS=40, SURVEYS=10;
    record Offset(int x,int z,int d2){}
    static final Offset[] NEAR;
    static {
        Offset[] tmp=new Offset[CACHE*CACHE];
        int n=0;
        for(int z=-14;z<=14;z++)for(int x=-14;x<=14;x++){
            int d2=x*x+z*z;
            if(d2<=14*14)tmp[n++]=new Offset(x,z,d2);
        }
        NEAR=Arrays.copyOf(tmp,n);
        Arrays.sort(NEAR,Comparator.comparingInt(Offset::d2));
    }

    static int slot(int x,int z){return (z&(CACHE-1))*CACHE+(x&(CACHE-1));}

    // The large relief field is only evaluated once for a potential road
    // in a loaded column. Use the same tie break and width as Atlas.uncut.
    static Leg near(int x,int z){
        Leg best=null;
        double nearest=Double.MAX_VALUE;
        var roads=Atlas.tile(x,z).roads;
        for(int i=0;i<roads.size();i++){
            Leg leg=roads.get(i);
            double d=leg.distanceSq(x,z,leg.factor(x,z));
            if(d<nearest){best=leg;nearest=d;}
        }
        if(best==null||best.type()==BOARD||best.len()<=0)return null;
        double w=WIDTH[best.type()];
        return nearest<=w*w?best:null;
    }

    record Road(int x,int z,int y,boolean half,RoadWear face,int tone,Pool pool){}
    static final int MAX_RUNS=28, MAX_DROPS=4;
    record Run(int x,int end,int z,int shade){}
    record Pool(float ux,float uz,int seed,List<Run> rows,int first,int second){}
    static Road survey(int x,int z,Leg leg){
        if(leg==null)return null;
        var c=Atlas.at(x,z);
        var face=RoadWear.surface(c,x,z);
        if(face==null||c.route()!=leg.type())return null;
        int tone=switch(face){
            case MOSS_BLOCK,GRASS_BLOCK -> 24;
            case GRAVEL,DIRT,PODZOL,ROOTED_DIRT,TERRACOTTA,COARSE_DIRT,PACKED_MUD -> 65;
            default -> 46;
        };
        return new Road(x,z,c.y(),c.grade()>=.5,face,tone,pool(c,x,z,leg));
    }

    private static Pool pool(Atlas.Cell c,int x,int z,Leg leg){
        boolean cart=c.route()==CART;
        if(!cart&&c.route()!=KING)return null;
        // Track centres drift with the original paving, not the camera.
        double wheel=(cart?1.22:1.45)+(cart?.20:.23)*noise(3083,x,z,17)+(cart?.10:.09)*noise(3091,x,z,3.3);
        double reach=wheel-c.dist();
        if(abs(reach)>.5)return null;
        int bits=hash(4057,x,z);
        if((bits&255)>(cart?114:73)+noise(4067,x,z,3.8)*89)return null;
        double ux=leg.dx()/leg.len(),uz=leg.dz()/leg.len();
        double side=(z-leg.a().z())*ux-(x-leg.a().x())*uz;
        double shift=max(-.14,min(.14,reach))*(side<0?-1:1);
        return pixels(ux,uz,shift,bits);
    }

    // Rasterise only when a surveyed column first enters the cache. The
    // low point follows the wheel, but every edge snaps to a block texel.
    // At most 43/256 m²: a broader splash, never a second roadway.
    static Pool pixels(double ux,double uz,double shift,int seed){
        double aspect=1.42+((seed>>>8)&15)*.019;
        double flank=((seed>>>12)&1)==0?1:-1;
        double bend=((seed>>>13)&1)==0?1:-1;
        float[] rank=new float[256];
        Arrays.fill(rank,Float.MAX_VALUE);
        for(int z=1;z<15;z++)for(int x=1;x<15;x++){
            double along=(x-7.5)*ux+(z-7.5)*uz;
            double cross=(z-7.5)*ux-(x-7.5)*uz-16*shift;
            double v=cross+bend*(.038*along*along-.23);
            rank[z*16+x]=(float)(along*along/(aspect*aspect)+v*v*(1+.042*flank*along)
                    +noise(seed,x,z,2.8)*1.25+(hash(seed,x,z)&255)*.002);
        }
        float[] sorted=rank.clone();
        Arrays.sort(sorted);
        int area=33+(seed>>>15)%11;
        float edge=sorted[area-1];
        int[] mask=new int[16];
        int left=area;
        for(int i=0;i<256&&left>0;i++)if(rank[i]<=edge){mask[i>>4]|=1<<(i&15);left--;}
        int first=-1,second=-1;
        double low=100,high=-100;
        var runs=new ArrayList<Run>(24);
        for(int z=1;z<15;z++){
            int start=0,shade=-1;
            for(int x=1;x<=15;x++){
                int tone=-1;
                if((mask[z]&(1<<x))!=0){
                    double along=(x-7.5)*ux+(z-7.5)*uz;
                    double cross=(z-7.5)*ux-(x-7.5)*uz-16*shift;
                    // One bank catches a little sky. The other shows more
                    // of the material underneath. No dark outline or radial shading.
                    double reflection=flank*cross+.25*bend*along+noise(seed,z,x,3);
                    tone=reflection<-.95?0:reflection>.55?2:1;
                    if(tone==2&&abs(along-.8*bend)<1.1&&reflection<1.8)tone=3;
                    // A 3x3 interior is enough to contain the entire impact.
                    int band=7<<(x-1);
                    if((mask[z-1]&mask[z]&mask[z+1]&band)==band){
                        if(along<low){first=z*16+x;low=along;}
                        if(along>high){second=z*16+x;high=along;}
                    }
                }
                if(tone!=shade){
                    if(shade>=0)runs.add(new Run(start,x,z,shade));
                    start=x;shade=tone;
                }
            }
        }
        // Bound the run count even for a very oblique wheel track.
        while(runs.size()>MAX_RUNS){
            int best=-1,size=32;
            for(int i=1;i<runs.size();i++){
                var a=runs.get(i-1);var b=runs.get(i);
                if(a.z==b.z&&a.end==b.x&&b.end-a.x<size){best=i;size=b.end-a.x;}
            }
            if(best<0)return null;
            var a=runs.get(best-1);var b=runs.remove(best);
            runs.set(best-1,new Run(a.x,b.end,a.z,(a.shade+b.shade+1)/2));
        }
        return new Pool((float)ux,(float)uz,seed,List.copyOf(runs),first,second);
    }

    // Smooth on/off around three discrete rings. No continuous drift or
    // client-frame-dependent noise. The game clock also stops on pause.
    static float pulse(float time,float centre,float radius){
        return (float)fade(1-abs(time-centre)/radius);
    }

    // Four corners + centre match the five vertices of the actual top fan.
    record Top(float nw,float ne,float se,float sw){
        float y(int i){return switch(i){case 0->nw;case 1->ne;case 2->se;case 3->sw;default->(nw+ne+se+sw)*.25f;};}
        boolean flat(){return nw==ne&&nw==se&&nw==sw;}
        boolean valid(){return min(min(nw,ne),min(se,sw))>=0&&max(max(nw,ne),max(se,sw))<=1;}
    }
    static final Top BLOCK=new Top(1,1,1,1), SLAB=new Top(.5f,.5f,.5f,.5f);
    static boolean height(Road road,int y,boolean base,boolean full){
        if(y==road.y)return full||!road.half;
        return y==road.y+1&&base&&road.half&&!full;
    }
    static int shade(int x,int z,int tone){
        return (int)round(tone*(.92+.23*noise(4073,x,z,3.7)+.09*noise(4079,x,z,1.8)));
    }
    static float wet(float was,float rain){
        return rain>.20f?min(1,was+rain/64):max(0,was-1/600f);
    }
    static float poolStrength(float wet){return (float)fade((wet-.44)/.56);}
    static float attenuation(double d2,double bound){
        return (float)fade((bound-d2)/(bound*.56));
    }
}
