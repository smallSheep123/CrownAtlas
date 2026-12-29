package cn.crownatlas;

import static java.lang.Math.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Local check of actual Atlas.at columns around every Place. Measurements in
 * blocks. The same slope can be sampled once per nearby site. The ground of a span is
 * its bed, not its deck. No Minecraft bootstrap, writes only local TSVs.
 */
public final class RoadsideAudit {
    static final int ANGLES=32;
    static final class Stats {
        long n, half, one, three, five, ten;
        int sites3, sites5, sites10, id3=-1,id5=-1,id10=-1,owner,x,z,dx,dz;
        double worst;
        void add(double a,int x,int z,int sx,int sz) {
            n++;if(a>.500001)half++;if(a>1.000001)one++;
            if(a>3.000001){three++;if(id3!=id){id3=id;sites3++;}}
            if(a>5.000001){five++;if(id5!=id){id5=id;sites5++;}}
            if(a>10.000001){ten++;if(id10!=id){id10=id;sites10++;}}
            if(a>worst){worst=a;owner=id;this.x=x;this.z=z;dx=sx;dz=sz;}
        }
        void dump(String name){
            System.out.printf("%-16s %10d %8d %8d %8d %8d %8d %4d %4d %4d %7.3f #%d (%d,%d) to (%d,%d)%n",
                    name,n,half,one,three,five,ten,sites3,sites5,sites10,worst,owner,x,z,x+dx,z+dz);
        }
    }
    static final String[] GROUPS={"All","Land","Shore","BedWater","Span","RoadDeck","RoadShoulder","SpurDeck","SpurSide",
        "Found19","Apron23","AtEdge19","AtEdge23","R27","R61","R72","ChunkEdge","NakedLand","NearRoad","WaterSurface",
        "R00-26","R27-34","R35-43","R44-52","R53-60","R61-71","R72+","KinkLand","KinkAt27","KinkAt61","KinkAt72"};
    static final Stats[] metrics=new Stats[GROUPS.length];
    static final String[] LOCKS={"core19","verge20_23","door14","entry","road","spur","wet","river","dock","routeMask","roadY","spurY","center","zone73plus","cue"};
    static final class Lock{
        long sum,n,hash; int changed,first=-1;
        void add(long v){hash=hash*0x9e3779b97f4a7c15L+v;n++;}
        void finish(){sum=sum*1013+hash;hash=0;}
    }
    static final Lock[] seals=new Lock[LOCKS.length];
    static int id,R,D; static double[] y; static byte[] flags;
    static int[] radius;
    static Stats local;static long wet,land,bridges,spurBridge,foundWet,roadWet,spurWet,deckInvalid,spurHalfFault,roadHalfFault,waterHull;
    static int floodSites,drySites,wetSites,cue,steps,approachFault,centerDiff,aligned,pit,mesa,ring,peaks,ringSum;
    static double worstStep;
    static final List<String> hot=new ArrayList<>();
    static boolean nearPort(int x,int z){
        if(Inland.within(x,z))for(var p:Inland.ports){
            int v=p.v(x,z);if(v>=98&&v<=334&&abs(p.u(x,z))<=125)return true;
        }
        var p=Tidewater.reach(x,z);
        return p!=null && abs(x-p.x())<=112 && p.distance(z)>=155&&p.distance(z)<=413;
    }
    static long token(Atlas.Cell c,int i){
        int m=(c.road()?1:0)|(c.spur()?2:0)|(c.span()?4:0)|(c.reserved()?8:0)|(c.quay()?16:0)|(c.water()?32:0);
        return Double.doubleToLongBits(c.y()+c.grade())+i*10891L+c.bed()*4711L+c.route()*503L+c.district()*79L+m;
    }
    static void point(Atlas.Cell c,int x,int z,int i,int r,int d,int dx,int dz,Routes.Place site) {
        long code=token(c,i);
        if(d<=19){seals[0].add(code);if(c.water())foundWet++;}
        else if(d<=23)seals[1].add(code);
        if(d==0){seals[12].add(code);if(c.y()!=site.y())centerDiff++;}
        int side=site.turn()+1&3;
        if(abs(dx-Routes.DX[side]*14)<=1&&abs(dz-Routes.DZ[side]*14)<=1)seals[2].add(code);
        if(c.road()){seals[4].add(code);seals[10].add(i*31L+Double.doubleToLongBits(c.y()+c.grade()));if(!c.span()&&c.water())roadWet++;}
        if(c.spur()){seals[5].add(code);seals[11].add(i*31L+Double.doubleToLongBits(c.y()+c.grade()));if(!c.span()&&c.water())spurWet++;}
        if(c.water()){wet++;seals[6].add(code);}else land++;
        if(c.span()){
            bridges++;if(c.spur())spurBridge++;
            if((!c.road()&&!c.spur())||c.bed()>=c.y())deckInvalid++;
        }
        if(Outflow.distance(x,z)<=Outflow.FAIRWAY){seals[7].add(code);if(c.bed()>59||c.spur()||c.road()&&!c.span())waterHull++;}
        if(nearPort(x,z))seals[8].add(code);
        if(c.road()||c.spur()||c.reserved())seals[9].add(i*131L+(c.road()?1:0)+(c.spur()?2:0)+(c.reserved()?4:0));
        if(r>=73)seals[13].add(code);
    }
    static int half(Atlas.Cell c){return 2*c.y()+(c.grade()>=.5?1:0);}
    static void pair(Atlas.Cell a,Atlas.Cell b,int x,int z,int dx,int dz,int i,int j,int d,int h){
        double change=abs(y[i]-y[j]);int r=min(radius[i],radius[j]),s=max(radius[i],radius[j]);
        metrics[0].add(change,x,z,dx,dz);
        boolean span=a.span()||b.span(),water=a.water()||b.water();
        int type=span?4:water?a.water()&&b.water()?3:2:1;
        metrics[type].add(change,x,z,dx,dz);
        if(water&&!span)metrics[19].add(abs(max(y[i],63)-max(y[j],63)),x,z,dx,dz);
        if(a.road()&&b.road()){
            metrics[5].add(abs(a.y()+a.grade()-b.y()-b.grade()),x,z,dx,dz);
            if(abs(half(a)-half(b))>1)roadHalfFault++;
        } else if((a.road()||b.road())&&!span)metrics[6].add(change,x,z,dx,dz);
        if(a.spur()&&b.spur()){
            metrics[7].add(abs(a.y()+a.grade()-b.y()-b.grade()),x,z,dx,dz);
            if(abs(half(a)-half(b))>1)spurHalfFault++;
        }else if((a.spur()||b.spur())&&!span)metrics[8].add(change,x,z,dx,dz);
        if(d<=19&&h<=19)metrics[9].add(change,x,z,dx,dz);
        if(d<=23&&h<=23&&max(d,h)>19)metrics[10].add(change,x,z,dx,dz);
        if(min(d,h)==19&&max(d,h)>19)metrics[11].add(change,x,z,dx,dz);
        if(min(d,h)==23&&max(d,h)>23)metrics[12].add(change,x,z,dx,dz);
        if(r<27&&s>=27)metrics[13].add(change,x,z,dx,dz);
        if(r<61&&s>=61)metrics[14].add(change,x,z,dx,dz);
        if(r<72&&s>=72)metrics[15].add(change,x,z,dx,dz);
        if((x>>4)!=((x+dx)>>4)||(z>>4)!=((z+dz)>>4))metrics[16].add(change,x,z,dx,dz);
        if(type==1&&!a.spur()&&!b.spur()&&!a.road()&&!b.road()){
            metrics[min(a.dist(),b.dist())>=16?17:18].add(change,x,z,dx,dz);
        }
        metrics[r<27?20:r<35?21:r<44?22:r<53?23:r<61?24:r<72?25:26].add(change,x,z,dx,dz);
        if(r<=72)local.add(change,x,z,dx,dz);
        int k=j+(j-i);if((dx!=0&&i%D<2)||k<0||flags[i]!=0||flags[j]!=0||flags[k]!=0)return;
        double second=abs(y[i]+y[k]-2*y[j]);
        metrics[27].add(second,x,z,2*dx,2*dz);
        if(abs(radius[j]-27)<=1)metrics[28].add(second,x,z,2*dx,2*dz);
        if(abs(radius[j]-61)<=1)metrics[29].add(second,x,z,2*dx,2*dz);
        if(abs(radius[j]-72)<=1)metrics[30].add(second,x,z,2*dx,2*dz);
    }
    static int ix(int u,int v){return (u+R)+(v+R)*D;}
    static int ray(double x,double z,int r){return ix((int)round(x*r),(int)round(z*r));}
    // Find radial alignment of the steepest drop, an indicator for a
    // repeated ring of cut terrain. Skip water, road and spur samples.
    // Its presence alone does not classify a natural cliff as an error.
    static int[] ring(){
        int up=0,down=0,cliff=0,cluster=0;
        int[] hist=new int[R+4];
        for(int k=0;k<ANGLES;k++){
            double x=cos(k*2*PI/ANGLES),z=sin(k*2*PI/ANGLES);
            int a=ray(x,z,21),b=ray(x,z,61);
            if(flags[b]!=0||flags[a]!=0)continue;
            double rise=y[b]-y[a];
            if(rise>8)up++;if(rise< -8)down++;
            double maxD=0;int peak=0;
            for(int r=26;r<=min(R-3,70);r++){
                int left=ray(x,z,r-2),right=ray(x,z,r+2);
                if(flags[left]!=0||flags[right]!=0)continue;
                double h=abs(y[left]-y[right])*.25;
                if(h>maxD){maxD=h;peak=r;}
            }
            if(maxD>1){
                cliff++;
                for(int j=peak-3;j<=peak+3;j++)cluster=max(cluster,++hist[j]);
            }
        }
        if(up>=16)pit++;if(down>=16)mesa++;if(cliff>=16)ring++;if(cluster>=12)aligned++;
        peaks+=cliff;ringSum+=cluster;
        return new int[]{up,down,cliff,cluster};
    }
    static void site(Routes.Place site,PrintWriter out,String old){
        int x0=site.x(),z0=site.z();Atlas.Cell[] row=new Atlas.Cell[D];
        long oldWet=wet,oldFoundation=foundWet;local=new Stats();
        for(int v=-R;v<=R;v++){
            Atlas.Cell last=null;
            for(int u=-R;u<=R;u++){
                int i=ix(u,v),r=radius[i],x=x0+u,z=z0+v;Atlas.Cell c=null;
                if(r<=R){
                    c=Atlas.at(x,z);int d=max(abs(u),abs(v));
                    y[i]=c.span()?c.bed():c.y()+c.grade();
                    flags[i]=(byte)(c.span()||c.water()||c.road()||c.spur()?1:0);
                    point(c,x,z,i,r,d,u,v,site);
                    if(last!=null)pair(c,last,x,z,-1,0,i,i-1,d,max(abs(u-1),abs(v)));
                    if(row[u+R]!=null)pair(c,row[u+R],x,z,0,-1,i,i-D,d,max(abs(u),abs(v-1)));
                }
                last=row[u+R]=c;
            }
        }
        if(wet==oldWet)drySites++;else wetSites++;
        if(foundWet!=oldFoundation)floodSites++;
        int ax=WaysidePlan.approachX(site),az=WaysidePlan.approachZ(site);
        for(int z=az-1;z<=az+1;z++)for(int x=ax-1;x<=ax+1;x++)seals[3].add(token(Atlas.at(x,z),ix(x-x0,z-z0)));
        var mark=SpurSurvey.of(site); if(!SpurSurvey.hint(site).isEmpty())cue++;
        seals[14].add((((mark.mark().ordinal()*31L+mark.x())*31+mark.z())*31+mark.span())*31+mark.top());
        int oldY=-1;boolean bad=false;
        for(int n=0;n<=70;n++){
            int x=(int)round(Relief.mix(x0,site.footX(),n/70.)),z=(int)round(Relief.mix(z0,site.footZ(),n/70.));
            var c=Atlas.at(x,z);int h=c.y();
            if(oldY!=-1){steps++;worstStep=max(worstStep,abs(oldY-h));if(abs(h-oldY)>1)bad=true;}
            oldY=h;
        }
        if(bad)approachFault++;
        int[] ring=ring();
        StringBuilder buf=new StringBuilder().append(id).append('\t').append(x0).append('\t').append(z0);
        String[] ref=old==null?null:old.split("\\t");
        if(ref!=null&&(!ref[0].equals(""+id)||!ref[1].equals(""+x0)||!ref[2].equals(""+z0)))throw new IllegalStateException("Place order changed: "+id);
        for(int j=0;j<seals.length;j++){
            Lock lock=seals[j];buf.append('\t').append(lock.hash);
            if(ref!=null&&Long.parseLong(ref[3+j])!=lock.hash){if(lock.changed++==0)lock.first=id;}
            lock.finish();
        }
        buf.append('\t').append(WaysidePlan.label(site)).append('\t').append(wet-oldWet).append('\t').append(local.three)
           .append('\t').append(local.five).append('\t').append(local.ten).append('\t').append(local.worst).append('\t').append(local.x)
           .append('\t').append(local.z).append('\t').append(local.dx).append('\t').append(local.dz);
        for(int k:ring)buf.append('\t').append(k);
        out.println(buf);
        if(local.worst>5)hot.add(String.format(Locale.ROOT,"%08.3f #%d %s site=%d,%d max=%d,%d to %d,%d wet=%d >5=%d rays=%d cluster=%d",
            local.worst,id,WaysidePlan.label(site),x0,z0,local.x,local.z,local.x+local.dx,local.z+local.dz,wet-oldWet,local.five,ring[2],ring[3]));
    }
    public static void main(String... args)throws Exception{
        Locale.setDefault(Locale.ROOT);
        if(args.length<1||args.length>3)throw new IllegalArgumentException("tag [radius default 73] [reference tag]");
        R=args.length<2?73:Integer.parseInt(args[1]);if(R<73||R>160)throw new IllegalArgumentException("radius");
        D=2*R+1;Path dir=Path.of(".localbuild","roadmarks61");
        Files.createDirectories(dir);
        for(String arg:args)if(!arg.matches("[0-9a-zA-Z_-]+"))throw new IllegalArgumentException("bad tag");
        if(args.length>=3&&args[0].equals(args[2]))throw new IllegalArgumentException("do not overwrite reference");
        var t0=System.nanoTime();
        y=new double[D*D];flags=new byte[D*D];radius=new int[D*D];
        for(int v=-R;v<=R;v++)for(int u=-R;u<=R;u++){
            int i=ix(u,v);radius[i]=(int)sqrt(u*u+v*v);flags[i]=1;
        }
        Arrays.setAll(metrics,i->new Stats());Arrays.setAll(seals,i->new Lock());
        var ref=args.length<3?null:Files.readAllLines(dir.resolve(args[2]+".tsv"),UTF_8);
        String head="id\tx\tz\t"+String.join("\t",LOCKS)+"\ttype\twet\tgt3\tgt5\tgt10\tmax\tworstX\tworstZ\tdx\tdz\tup8\tdown8\tsteep32\tcluster7";
        if(ref!=null&&(!ref.get(0).equals(head)||ref.size()!=Atlas.graph.places.size()+1))throw new IllegalStateException("incompatible reference");
        try(var out=new PrintWriter(Files.newBufferedWriter(dir.resolve(args[0]+".tsv"),UTF_8))){
            out.println(head);
            for(var p:Atlas.graph.places){
                site(p,out,ref==null?null:ref.get(id+1));id++;
                if(id%200==0){out.flush();System.out.printf("progress %d sites %.1fs%n",id,(System.nanoTime()-t0)/1e9);}
            }
        }
        System.out.println("sites="+id+" radius<"+(R+1)+" dry="+drySites+" shore="+wetSites+" land="+land+" wet="+wet+" spans="+bridges+" spurSpans="+spurBridge);
        System.out.printf("foundationWet=%d atSites=%d center!=nominal=%d invalidSpans=%d submergedRoad=%d submergedSpur=%d channelFault=%d cues=%d%n",foundWet,floodSites,centerDiff,deckInvalid,roadWet,spurWet,waterHull,cue);
        System.out.printf("steps=%d max=%g approachFaultSites=%d halfRoadJumps=%d halfSpurJumps=%d%n",steps,worstStep,approachFault,roadHalfFault,spurHalfFault);
        System.out.printf("32 rays per site: up>8 on >=16=%d down>8 on >=16=%d cliff>1 on >=16=%d peak cluster>=12 in 7m=%d total steep=%d clustered=%d%n",pit,mesa,ring,aligned,peaks,ringSum);
        System.out.printf("%-16s %10s %8s %8s %8s %8s %8s %4s %4s %4s %7s %s%n","group","pairs",">.5",">1",">3",">5",">10","S3","S5","S10","max","peak coordinates");
        for(int i=0;i<metrics.length;i++)metrics[i].dump(GROUPS[i]);
        for(int i=0;i<seals.length;i++){
            var lock=seals[i];System.out.printf("check %-12s n%10d hash=%20d %s%n",LOCKS[i],lock.n,lock.sum,ref==null?"":"changedSites="+lock.changed+" first="+lock.first);
        }
        hot.sort(Comparator.reverseOrder());hot.stream().limit(12).forEach(System.out::println);
        if(foundWet+centerDiff+deckInvalid+roadWet+spurWet+waterHull+approachFault!=0)
            throw new IllegalStateException("Wet foundations, disconnected entrances or blocked channel");
        System.out.printf("elapsed %.1fs%n",(System.nanoTime()-t0)/1e9);
    }
}
