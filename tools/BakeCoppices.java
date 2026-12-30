package cn.crownatlas;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.Relief.hash;
import static java.lang.Math.*;

/**
 * Find broadleaf and mixed forest stretches on real roads. There is no
 * path search or reroll during chunk generation. The full verification
 * compares the checked-in list to a new survey of the same seed.
 */
public final class BakeCoppices {
    private final List<Coppice> sites=new ArrayList<>();
    private static int norm(int x,int z,int a,int b){return max(abs(x-a),abs(z-b));}
    private static boolean timber(Atlas.Cell c){
        return c.district()==1||c.district()==9||c.district()==2;
    }
    private static boolean ground(Atlas.Cell c){
        return !c.road()&&!c.span()&&!c.reserved()&&!c.spur()&&!c.quay()&&!c.water()&&
                c.bed()==c.y()&&c.bed()>=70&&c.bed()<=208&&c.route()>=0&&
                c.dist()>WIDTH[c.route()]+2.25&&c.district()!=8&&c.district()!=5&&c.district()!=10;
    }
    private static boolean verge(int x,int z){
        var tile=Atlas.tile(x,z);
        for(var p:tile.places)if(norm(x,z,p.x(),p.z())<56||norm(x,z,p.footX(),p.footZ())<48)return false;
        for(var p:tile.markers)if(norm(x,z,p.x(),p.z())<31)return false;
        for(var t:tile.towns)if(norm(x,z,t.x(),t.z())<t.edge()+56)return false;
        for(var h:HarbourPlan.ALL)if(norm(x,z,h.x,h.z)<318)return false;
        return true;
    }
    private boolean spaced(int x,int z){
        for(var p:sites)if(abs(x-p.x())<170&&abs(z-p.z())<170&&hypot(x-p.x(),z-p.z())<162)return false;
        return true;
    }
    private static boolean roots(int x,int z){
        var at=Atlas.at(x,z);
        if(!ground(at)||!timber(at)||at.dist()-WIDTH[at.route()]<4.96)return false;
        for(int a=-6;a<=6;a++)for(int b=-6;b<=6;b++){
            var c=Atlas.at(x+a,z+b);
            int r=max(abs(a),abs(b)),d=c.y()-at.y();
            if(c.reserved()||c.spur()||c.span()||c.water()||c.quay()||d>2||c.road()&&d>0)return false;
            if(r<=2&&(abs(d)>1||!ground(c)))return false;
        }
        return true;
    }
    private static boolean timberPad(int x,int z,int dir,int kind){
        int lo=999,hi=0;
        for(int i=-2;i<=2;i++)for(int j=-3;j<=3;j++){
            var c=Atlas.at(x+DX[dir]*i-DZ[dir]*j,z+DZ[dir]*i+DX[dir]*j);
            if(!ground(c))return false;
            if(abs(i)>1||abs(j)>2)continue;
            lo=min(lo,c.y());hi=max(hi,c.y());
        }
        return hi-lo<=(kind==0?1:kind==2?2:3);
    }
    private Coppice trySite(Leg l,double t,int side,int kind,boolean oak){
        int x=(int)round(l.a().x()+t*l.dx()),z=(int)round(l.a().z()+t*l.dz());
        var c=Atlas.at(x,z);
        if(c.route()!=l.type()||!timber(c)||c.span()||c.reserved()||c.spur()||c.quay()||
           c.y()<71||c.y()>202||!verge(x,z)||!spaced(x,z))return null;
        int nx=(int)round(-1000*l.dz()*side/l.len()),nz=(int)round(1000*l.dx()*side/l.len());
        int seed=hash(4921,x,z),radius=15+seed%8;
        var spot=new Coppice(x,z,nx,nz,kind,radius,x,z,x,z,seed);
        int forest=0;
        for(int u=8;u<=23;u+=3)for(int v=-radius;v<=radius;v+=3){
            if(spot.inside(u,v)<0)continue;
            int a=spot.east(u,v),b=spot.south(u,v);
            var p=Atlas.at(a,b);
            if(!ground(p)||p.route()!=l.type()||abs(p.y()-c.y())>8)return null;
            if(timber(p))forest++;
        }
        if(forest<27)return null;
        int px=0,pz=0;
        boolean found=false;
        outer:for(int u:new int[]{12,14,10,16})for(int v:new int[]{0,-4,4,-7,7}){
            px=spot.east(u,v);pz=spot.south(u,v);
            if(timberPad(px,pz,spot.axis(),kind)){found=true;break outer;}
        }
        if(!found)return null;
        int ax=x,az=z;
        if(oak){
            found=false;
            outer:for(int k=(l.type()==KING?9:8);k<=11;k++)for(int v:new int[]{0,3,-3,5,-5}){
                ax=spot.east(-k,v);az=spot.south(-k,v);
                if(roots(ax,az)){found=true;break outer;}
            }
            if(!found)return null;
        }
        return new Coppice(x,z,nx,nz,kind,radius,ax,az,px,pz,seed);
    }
    // Preserve the long views down the grade to White Sail: split the
    // near-dense portion into four different, widely spaced pauses.
    private void eastRoad(int aim,int side,int kind,boolean oak){
        var list=new ArrayList<Leg>();
        for(var l:Atlas.graph.legs)if(l.type()==KING&&l.dx()>0&&abs(l.b().x()-aim)<=40&&abs(l.b().z())<=95)list.add(l);
        list.sort(Comparator.comparingDouble(l->abs((l.a().x()+l.b().x())*.5-aim)));
        for(int d:new int[]{side,-side})for(var l:list)for(double t:new double[]{.5,.25,.75,.1,.9}){
            var choice=trySite(l,t,d,kind,oak);
            if(choice==null)continue;
            sites.add(choice);return;
        }
        throw new AssertionError("East road "+aim);
    }
    private void plan(){
        eastRoad(1234,1,0,true);
        eastRoad(1416,-1,1,false);
        eastRoad(1627,1,2,false);
        eastRoad(1808,-1,0,true);
        for(var l:Atlas.graph.legs){
            if((l.type()!=KING&&l.type()!=CART)||l.len()<3)continue;
            int x=(int)round(l.b().x()),z=(int)round(l.b().z());
            if(x>=-30&&x<=2250&&abs(z)<=154)continue;
            int seed=hash(7731,x,z);
            if(seed%10!=0||!spaced(x,z))continue;
            if(Relief.noise(717,x,z,53)<-.52)continue;
            int side=seed/10%2==0?-1:1,kind=seed/20%4;
            boolean oak=seed/80%5<2;
            var choice=trySite(l,.5,side,kind,oak);
            if(choice==null)choice=trySite(l,.5,-side,kind,oak);
            if(choice!=null)sites.add(choice);
        }
    }
    public static void main(String... args)throws Exception{
        var plan=new BakeCoppices();plan.plan();
        var lines=new ArrayList<String>();
        var counts=new int[4];int oaks=0;
        lines.add("# x z clearingNX clearingNZ kind radius oakX oakZ padX padZ seed");
        for(var p:plan.sites){
            lines.add(p.line());
            counts[p.kind()]++;
            if(p.oak())oaks++;
        }
        if(args.length==1&&!args[0].equals("--verify")){
            var path=Path.of(args[0]);Files.createDirectories(path.toAbsolutePath().getParent());
            Files.writeString(path,String.join("\n",lines)+"\n",StandardCharsets.US_ASCII);
            for(int i=0;i<4;i++)System.out.println(plan.sites.get(i));
        }else if(!Coppice.load().equals(plan.sites))throw new IllegalStateException("Stale forest survey");
        System.out.println("Coppices "+plan.sites.size()+" kinds "+Arrays.toString(counts)+" old trees "+oaks);
    }
}
