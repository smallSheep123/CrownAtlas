package cn.crownatlas;

import static cn.crownatlas.StormWake.*;
import static cn.crownatlas.SeaOutlookPlan.Tile.*;
import static java.lang.Math.*;

/** Generated shore profiles, clipped visibility, edge of loaded world and moving weather. */
public final class ReefBreakCheck implements HarbourWash.Sounding,Ink {
    private static void test(boolean value){if(!value)throw new AssertionError("reef");}
    int px,pz,points,pieces,maxHigh,maxLow,spray,total;
    int[] cells=new int[33*33];
    int sampleReads,readyReads;
    boolean absent;
    @Override public boolean ready(int x,int z){readyReads++;return !absent;}
    @Override public int sample(int x,int z){
        sampleReads++;
        int dx=x-px,dz=z-pz;
        if(abs(dx)>16||abs(dz)>16)return -1;
        return cells[(dz+16)*33+dx+16];
    }
    @Override public boolean light(int x,int y,int z){throw new AssertionError("lamps");}
    @Override public void point(double x,double y,double z,int tone,double alpha){
        test(Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)&&alpha>=0&&alpha<=1);
        test(!absent&&y>SURFACE&&y<SURFACE+2);
        int rx=(int)floor(x),rz=(int)floor(z);
        test(sample(rx,rz)==0);
        if(tone==SPRAY)spray++;
        if(++points%4==0)pieces++;
    }
    void site(SeaOutlook.Site s){
        var reef=new ReefBreak(s);
        px=s.x();pz=s.z();
        var plan=SeaOutlookPlan.of(s);
        java.util.Arrays.fill(cells,0);
        for(int u=-10;u<=10;u++)for(int v=-10;v<=10;v++){
            int idx=SeaOutlookPlan.column(u,v);
            var tile=plan.get(idx,0);
            int shore=tile==SKIP||tile==KELP?0:1;
            if(shore==0)for(int h=1;h<=SeaOutlookPlan.TOP;h++)if(plan.get(idx,h)!=SKIP){shore=-1;break;}
            cells[(s.wz(u,v)-pz+16)*33+s.wx(u,v)-px+16]=shore;
        }
        for(int mode=NONE;mode<=FULL;mode++){
            int seen=0;
            for(int k=0;k<501;k++){
                double a=k*.063,sin=sin(a),cos=cos(a),r=k%3==0?18:64;
                sampleReads=readyReads=0;absent=k%31==0;
                reef.tick(this,mode,k*5,k%2,1);
                test(reef.probes==sampleReads&&sampleReads<=(mode==FULL?32:mode==LOW?16:0));
                pieces=0;
                double y=k%53==0?58:68;
                reef.emit(this,this,mode,.44,px+sin*r,y,pz+cos*r,-sin,-.1,-cos);
                test(readyReads<=9&&points%4==0&&pieces==reef.foam+reef.spray);
                if(absent||y==58||mode==NONE)test(pieces==0);
                if(mode==FULL)maxHigh=max(maxHigh,pieces);
                if(mode==LOW)maxLow=max(maxLow,pieces);
                if(pieces>0)seen++;
                total++;
            }
            test(mode==NONE||seen>=375);
        }
        java.util.Arrays.fill(cells,0);
        absent=false;
        for(int k=0;k<22;k++)reef.tick(this,FULL,k,1,1);
        pieces=0;
        reef.emit(this,this,FULL,.43,px,67,pz+38,0,0,-1);
        test(pieces==0);
    }
    public static void main(String[] args){
        var c=new ReefBreakCheck();
        for(var s:SeaOutlook.sites())c.site(s);
        test(c.maxHigh<=ReefBreak.HIGH_LIMIT&&c.maxLow<=ReefBreak.LOW_LIMIT&&c.spray>0);
        System.out.println("REEF_BREAK_OK sites="+SeaOutlook.sites().size()+" frames="+c.total+
                " max="+c.maxHigh+" low="+c.maxLow+" spray="+c.spray/4+" quads="+c.points/4);
    }
}
