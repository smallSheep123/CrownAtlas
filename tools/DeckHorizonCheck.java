package cn.crownatlas;

import static java.lang.Math.*;

/** Headless near/far regression, not a pixel or shader-pack measurement. */
final class DeckHorizonCheck {
    static void check(boolean ok){if(!ok)throw new AssertionError("deck horizon");}
    static double contrast(double metres,float start,float end){
        // Remaining silhouette after a smoothstep terrain fog blend.
        double t=min(1,max(0,(metres-start)/(end-start)));
        return 1-t*t*(3-2*t);
    }
    static double distance(double approach,double u,double v){
        return hypot(hypot(approach-v,17.5-u),68.62-64.35);
    }
    public static void main(String[] args){
        int cases=0;
        double centre=distance(78,0,0),rail=distance(78,3.12,.6);
        for(int chunks=4;chunks<=32;chunks++){
            float far=16*chunks,near=far-min(64,max(4,far/10));
            for(int rain=0;rain<=8;rain++)for(int zone=0;zone<4;zone++)
            for(int time=0;time<24000;time+=173){
                var air=RoadAir.at(time,rain/8f,max(0,rain/4f-1),zone==0?1:0,
                        zone==1?1:0,zone==2?1:0,1,1);
                float n=air.start(near,far),f=air.end(far),a=n,b=f;
                for(int stage=0;stage<=20;stage++){
                    float oldA=a,oldB=b;
                    a=air.start(near,far,stage/20f);b=air.end(far,stage/20f);
                    check(a>=n-.0001&&b>=f-.0001&&b<=far+.0001&&a<=near+.0001&&a<b);
                    check(a>=oldA-.0001&&b>=oldB-.0001&&a-oldA<=1.6&&b-oldB<.41);
                    if(stage==0||chunks>=9)check(n==a&&f==b);
                    cases++;
                }
                if(chunks>=6){
                    check(contrast(centre,a,b)>.30&&contrast(rail,a,b)>.31);
                    check(contrast(distance(17,3.12,.6),a,b)>.99);
                }
            }
        }
        var rain=RoadAir.at(100,1,1,0,1,0,1,1);
        float n=rain.start(86.4f,96),f=rain.end(96);
        float a=rain.start(86.4f,96,1),b=rain.end(96,1);
        System.out.printf("DeckHorizonCheck cases=%d thunder %.2f..%.2f -> %.2f..%.2f%n",cases,n,f,a,b);
        for(double d:new double[]{centre,rail,distance(78,3.12,8),distance(78,3.12,-8),distance(17,3.12,.6)})
            System.out.printf("%.2f m residual %.3f -> %.3f%n",d,contrast(d,n,f),contrast(d,a,b));
    }
}
