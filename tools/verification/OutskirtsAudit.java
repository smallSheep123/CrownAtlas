package cn.crownatlas;

import java.io.*;
import java.nio.file.*;
import java.util.Locale;
import static java.lang.Math.*;

/**
 * Compare the ground in different released maps. Use each edition's own
 * curtain wall, start 15 blocks outside it, and compare adjacent columns
 * of the cut height field. A span carries two surfaces: sample only its bed.
 * This does not treat a vertical castle wall or the stairs as a hill.
 */
public final class OutskirtsAudit {
    static final class Stats {
        long edges,high,severe,near;
        double peak;
        void add(double a,double b,double d) {
            if(Double.isNaN(a)||Double.isNaN(b))return;
            double step=abs(a-b);
            if(!Double.isFinite(step))throw new AssertionError("Invalid ground");
            edges++;peak=max(peak,step);
            if(step>5)high++;
            if(step>6)severe++;
            if(step>5&&d<=22)near++;
        }
        void merge(Stats t){
            edges+=t.edges;high+=t.high;severe+=t.severe;near+=t.near;peak=max(peak,t.peak);
        }
        void dump(String name){
            System.out.printf(Locale.ROOT,"%s pairs=%d gt5=%d gt6=%d gt5_nearRoad=%d peak=%.3f%n",name,edges,high,severe,near,peak);
        }
    }
    // Capture the old field in one JVM, load it in the other. Restrict
    // both tallies to the same pairs of geographic coordinates.
    public static void main(String... args)throws IOException{
        if(args.length>1||args.length==1&&!args[0].equals("record")&&!args[0].equals("compare"))
            throw new IllegalArgumentException("[record|compare]");
        Path path=Path.of(".localbuild","urban61","reference.bin");
        Files.createDirectories(path.getParent());
        try(var out=args.length>0&&args[0].equals("record")?
                    new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(path))):null;
            var in=args.length>0&&args[0].equals("compare")?
                    new DataInputStream(new BufferedInputStream(Files.newInputStream(path))):null) {
            survey(out,in);
        }
    }
    private static void survey(DataOutputStream out,DataInputStream in)throws IOException{
        Stats total=new Stats(),original=new Stats();
        int cities=0;
        for(var t:Atlas.graph.towns)if(t.kind()==4){
            var plan=CityPlan.of(t);
            int limit=plan.limit+105;
            if(limit>448)throw new AssertionError("Survey grid too small");
            int r=448;
            if(out!=null){out.writeInt(t.id());out.writeInt(t.x());out.writeInt(t.z());}
            if(in!=null&&(in.readInt()!=t.id()||in.readInt()!=t.x()||in.readInt()!=t.z()))
                throw new IOException("Mismatched settlements");
            Stats s=new Stats(),old=new Stats();
            double[] height=new double[2*r+1],distance=new double[height.length];
            double[] earlier=new double[height.length],road=new double[height.length];
            java.util.Arrays.fill(height,Double.NaN);
            java.util.Arrays.fill(earlier,Double.NaN);
            for(int dz=-r;dz<=r;dz++){
                double prev=Double.NaN,last=0,prior=Double.NaN,dr=0;
                for(int dx=-r;dx<=r;dx++){
                    double y=Double.NaN,d=0;
                    int i=dx+r;
                    boolean sample=abs(dx)<=limit&&abs(dz)<=limit&&plan.wall(dx,dz)>=15;
                    if(out!=null)out.writeBoolean(sample);
                    if(!sample&&in==null){
                        height[i]=prev=Double.NaN;
                        continue;
                    }
                    if(sample){
                        var cell=Atlas.at(t.x()+dx,t.z()+dz);
                        y=cell.span()?cell.bed():cell.y()+cell.grade();
                        d=cell.dist();
                        if(out!=null){out.writeDouble(y);out.writeDouble(d);}
                    }
                    if(in!=null){
                        double v=Double.NaN,b=0;
                        if(in.readBoolean()){v=in.readDouble();b=in.readDouble();}
                        if(!sample||Double.isNaN(v))v=y=Double.NaN;
                        old.add(prior,v,min(dr,b));
                        old.add(earlier[i],v,min(road[i],b));
                        prior=earlier[i]=v;dr=road[i]=b;
                    }
                    s.add(prev,y,min(last,d));
                    s.add(height[i],y,min(distance[i],d));
                    prev=height[i]=y;last=distance[i]=d;
                }
            }
            if(in!=null)old.dump(t.id()+" "+t.name()+" former");
            s.dump(t.id()+" "+t.name());total.merge(s);original.merge(old);cities++;
        }
        if(in!=null){
            if(in.read()!=-1||total.edges!=original.edges)throw new IOException("Mismatched coverage");
            original.dump("former cities="+cities);
        }
        total.dump("cities="+cities);
        if(cities!=24||total.edges==0)throw new AssertionError("Incomplete city sampling");
    }
}
