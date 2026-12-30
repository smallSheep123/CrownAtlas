package cn.crownatlas;

import static java.lang.Math.*;

/** One small, seamless loop in the foam atlas. The world grid fixes
 * the wave phase even when glass quads split or a chunk changes LOD.
 * There are no new sea vertices and no animation uploads while sailing. */
final class SeaRipple {
    private SeaRipple(){}
    static final int EDGE=StormFoam.SIDE,SIZE=4*EDGE,FRAMES=15;
    private static final float[] RING=loop();
    private static float[] loop(){
        var f=new float[FRAMES];
        for(int i=0;i<f.length;i++)f[i]=(float)sin(i*2*PI/FRAMES);
        return f;
    }
    static int frame(double tick){return 1+floorMod((long)floor(tick/3),FRAMES);}
    static float uv(int tile,int local){return (tile*EDGE+.5f+local*((EDGE-1)/16f))/SIZE;}
    private static double value(int i,int j,int seed){
        int h=i*0x49398427+j*0x33874d21+seed;
        h^=h>>>15;h*=0x7feb352d;h^=h>>>16;
        return (h&65535)/32767.5-1;
    }
    private static double mix(double a,double b,double c){return a+c*(b-a);}
    private static double wave(double x,double z,int w,int h,int salt){
        int i=(int)floor(x),j=(int)floor(z);
        double a=x-i,b=z-j;
        i&=w-1;j&=h-1;
        int r=(i+1)&(w-1),t=(j+1)&(h-1);
        return mix(mix(value(i,j,salt),value(r,j,salt),a),
                mix(value(i,t,salt),value(r,t,salt),a),b);
    }
    static int pixel(int x,int z,int n){
        // Closed periodic coordinates. Local gusts lengthen short ripples
        // without producing parallel bands extending across the whole sea.
        double u=(x%(EDGE-1))/(double)(EDGE-1),v=(z%(EDGE-1))/(double)(EDGE-1);
        double drift=RING[n],lift=RING[(n+4)%FRAMES];
        double gust=wave(u*8+.4*drift,v*8+.5*lift,8,8,713);
        double tilt=wave(u*16+lift*.5,v*16+drift*.5,16,16,2458);
        double chop=wave(u*32+.48*drift+gust,v*64+.83*lift+.7*tilt,32,64,127);
        double cross=wave(u*64+.74*lift+.47*gust,v*32+.52*drift+tilt,64,32,7891);
        double fork=wave(u*64+gust-lift*.48,v*64+tilt+drift*.74,64,64,9102);
        double crest=max(0,.61*chop+.36*cross+.17*gust-.21);
        double amp=gust*6+tilt*5+(.76+gust*.23)*(chop*16+cross*8+fork*7);
        int l=(int)round(min(255,221+amp+105*crest*crest));
        return 0xff000000|l*65793;
    }
}
