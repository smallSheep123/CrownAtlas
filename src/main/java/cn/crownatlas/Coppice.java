package cn.crownatlas;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;

/**
 * An asymmetric break in woodland. The road and both verges are left intact.
 * A unit normal (nx,nz) in thousandths points into the sunny gap. The growth
 * at its edges belongs to the same surveyed site, across chunk boundaries.
 */
record Coppice(int x,int z,int nx,int nz,int kind,int radius,int oakX,int oakZ,int px,int pz,int seed) {
    static final int LOGS=0,RIDGE=1,SNAG=2,MEADOW=3;
    static final int RANGE=38;
    static final String FILE="/cn/crownatlas/coppices.tsv";
    boolean oak(){return oakX!=x||oakZ!=z;}
    int axis(){return abs(nx)>abs(nz)?(nx>0?Routes.E:W):(nz>0?S:N);}
    int east(int u,int v){return x+floorDiv(u*nx-v*nz+500,1000);}
    int south(int u,int v){return z+floorDiv(u*nz+v*nx+500,1000);}
    double u(int a,int b){return ((a-x)*nx+(b-z)*nz)*.001;}
    double v(int a,int b){return ((b-z)*nx-(a-x)*nz)*.001;}
    double inside(double u,double v){
        double r=(u-12.5)/12.25,t=v/radius;
        return 1-r*r-t*t;
    }
    boolean release(int a,int b){
        if(abs(a-x)>32||abs(b-z)>32)return false;
        if(oak()&&abs(a-oakX)<=9&&abs(b-oakZ)<=9)return true;
        double u=u(a,b),v=v(a,b);
        if(u<0||u>29||abs(v)>radius+4)return false;
        return inside(u,v)>Relief.noise(3774,a,b,7)*.22-.11;
    }
    String line(){
        return x+"\t"+z+"\t"+nx+"\t"+nz+"\t"+kind+"\t"+radius+"\t"+
                oakX+"\t"+oakZ+"\t"+px+"\t"+pz+"\t"+seed;
    }
    static List<Coppice> load(){
        var stream=Coppice.class.getResourceAsStream(FILE);
        if(stream==null)return List.of(); // supports a fresh offline survey
        var sites=new ArrayList<Coppice>();
        try(var input=new BufferedReader(new InputStreamReader(stream,StandardCharsets.US_ASCII))){
            String line;
            while((line=input.readLine())!=null){
                if(line.isBlank()||line.startsWith("#"))continue;
                int[] k=Arrays.stream(line.split("\t")).mapToInt(Integer::parseInt).toArray();
                if(k.length!=11)throw new IOException("Coppice record");
                sites.add(new Coppice(k[0],k[1],k[2],k[3],k[4],k[5],k[6],k[7],k[8],k[9],k[10]));
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        return sites;
    }
}
