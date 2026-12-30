package cn.crownatlas;

import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.SeaGlass.*;
import static cn.crownatlas.StormWake.*;

/** Verify cell coverage, grazing transfer, load budgets and below-water bypass. */
public final class SeaGlassCheck implements Water {
    private static int passes,quads,n,maxHigh,maxLow,current;
    private static void ok(boolean hit){if(!hit)throw new AssertionError("surface "+passes+" / "+n);}
    private int lastRgb;
    private double lastAlpha;
    @Override public void sea(double x,double y,double z,int localX,int localZ,int rgb,double alpha){
        ok(localX>=0&&localX<=16&&localZ>=0&&localZ<=16);
        ok(rgb>=0&&rgb<=0xffffff);
        lastRgb=rgb;lastAlpha=alpha;
        point(x,y,z,SKY,alpha);
    }
    @Override public void tile(int t){current=t;}
    @Override public void point(double x,double y,double z,int tone,double alpha){
        ok(Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)&&Double.isFinite(alpha));
        ok(alpha>=0&&alpha<=1&&(tone==SKY&&current==0||tone==GLINT&&current==2));
        ok(y>SURFACE&&y<SURFACE+.02);
        if(++n%4==0)quads++;
    }
    public static void main(String[] args){
        int peak=0,bottom=255;
        for(int n=0;n<SeaRipple.FRAMES;n++){
            int frame=SeaRipple.frame(3*n+2.99);
            ok(frame==1+n&&SeaRipple.frame(3*n+45)==frame);
            for(int axis:new int[]{frame&3,frame>>2}){
                ok(SeaRipple.uv(axis,0)>axis*.25&&SeaRipple.uv(axis,16)<(axis+1)*.25);
            }
            for(int i=0;i<SeaRipple.EDGE;i++){
                ok(SeaRipple.pixel(i,0,n)==SeaRipple.pixel(i,SeaRipple.EDGE-1,n));
                ok(SeaRipple.pixel(0,i,n)==SeaRipple.pixel(SeaRipple.EDGE-1,i,n));
                for(int j=0;j<SeaRipple.EDGE;j++){
                    int l=SeaRipple.pixel(i,j,n)&255;
                    peak=max(l,peak);bottom=min(l,bottom);
                }
            }
        }
        ok(peak>=249&&bottom>185&&bottom<215);
        var sea=new SeaGlassCheck();
        var gauge=new Pane();
        var sight=new View();
        sight.begin(0,68.62,0,96,FULL,0,6000,1,0,0,1);
        double previousAlpha=-1;
        for(int depth:new int[]{0,32,74,100}){
            Arrays.fill(gauge.depths,(byte)depth);
            sight.sea(sea,gauge,2,2,1);
            ok(sea.lastAlpha>previousAlpha&&abs(sea.lastAlpha-.985*depth/100.)<.001);
            previousAlpha=sea.lastAlpha;
        }
        gauge.depths[0]=0;
        ok(gauge.depth(0,0)==0&&gauge.depth(3,2)>.8&&gauge.depth(4,0)==1);
        for(int i=0;i<2;i++){
            sight.begin(0,68.62,0,96,FULL,0,i==0?180:11820,1,0,0,1);
            gauge.cx=i==0?2:-2;
            sight.sea(sea,gauge,0,0,1);
            int sun=sea.lastRgb;
            gauge.cx=-gauge.cx;
            sight.sea(sea,gauge,0,0,1);
            ok((sun>>16)>(sea.lastRgb>>16)+32);
        }
        n=quads=0;
        int[] a=new int[16],actual=new int[16];
        var p=new Pane();
        var gen=new Random(89372);
        for(int run=0;run<12000;run++){
            Arrays.fill(actual,0);
            for(int r=0;r<16;r++)a[r]=p.mask[r]=run==0?0xffff:run==1?(r%2==0?0x5555:0xaaaa):run==2?0:gen.nextInt(65536);
            p.collect();
            for(int i=0;i<p.count;i++){
                int s=p.rectangles[i],x=s>>>12,z=(s>>>8)&15;
                int w=1+((s>>>4)&15),h=1+(s&15),m=((1<<w)-1)<<x;
                ok(x+w<=16&&z+h<=16);
                for(int b=z;b<z+h;b++){ok((actual[b]&m)==0);actual[b]|=m;}
            }
            ok(Arrays.equals(a,actual));
        }
        var pens=new Pane[COUNT];int last=-1;
        for(int s:ORDER){
            int x=s%SIDE-REACH,z=s/SIDE-REACH,j=slot(x,z);
            ok(pens[j]==null&&x*x+z*z>=last);last=x*x+z*z;
            var pane=pens[j]=new Pane();pane.cx=x;pane.cz=z;pane.age=9;
            Arrays.fill(pane.mask,65535);pane.collect();
        }
        var draw=new SeaGlassCheck();var v=new View();
        v.begin(0,68.62,0,96,FULL,0,6000,1,0,0,1);
        ok(v.alpha(4,0)==0&&v.alpha(8,0)<.08&&v.alpha(24,0)>.30&&v.alpha(70,0)>.67&&v.alpha(96,0)==0);
        System.out.printf(Locale.ROOT,"GRAZE 8=%.3f 24=%.3f 70=%.3f%n",v.alpha(8,0),v.alpha(24,0),v.alpha(70,0));
        for(int mode=NONE;mode<=FULL;mode++)for(double y:new double[]{60,63.85,64,65.62,68.62,73,94})
            for(int range=80;range<=240;range+=16)for(int r=0;r<25;r++){
                int start=quads;
                double angle=r*PI/12;
                double wet=r%3==2?1:0;
                v.begin(r%8,y,r%16,range,mode,44*r,r*1000,.7,wet,wet,1);
                for(int k:ORDER){
                    var row=pens[slot(k%SIDE-REACH,k/SIDE-REACH)];
                    v.draw(row,draw,sin(angle),cos(angle));
                    if(v.full())break;
                }
                ok(quads-start==v.faces+v.flashes&&n%4==0);
                if(y<=SURFACE||mode==NONE||y>=94)ok(start==quads);
                if(wet>0)ok(v.flashes==0);
                if(mode==LOW)maxLow=max(maxLow,quads-start);
                if(mode==FULL)maxHigh=max(maxHigh,quads-start);
                passes++;
            }
        ok(maxHigh<=FULL_BUDGET+52&&maxLow<=LOW_BUDGET+20);
        System.out.println("SEAGLASS_OK masks=12000 frames="+passes+" peak="+maxHigh+" low="+maxLow+" quads="+quads);
    }
}
