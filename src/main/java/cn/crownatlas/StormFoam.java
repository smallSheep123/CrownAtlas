package cn.crownatlas;

import static java.lang.Math.*;

/** A single little 4x4 sheet made once on first use. The affine coordinates
 * run out of the hull (u) and aft (v). The white areas are filaments and the
 * dark areas are pockets of water, never a filled tile. NativeImage ABGR. */
final class StormFoam {
    static final int TILE=32,SIDE=TILE*4;
    private StormFoam(){}
    private static double blend(double a,double b,double t){return a+(b-a)*t;}
    private static double ramp(double a){return max(0,min(1,a));}
    private static double smooth(double a){a=ramp(a);return a*a*(3-2*a);}
    private static double hash(int x,int y,int seed){
        int n=seed*19351301+x*0x9182385b+y*0x2791fadb;
        n^=n>>>16;n*=0x45d9f3b;n^=n>>>16;
        return (n&65535)/65535.;
    }
    private static double noise(double x,double y,int seed){
        int i=(int)floor(x),j=(int)floor(y);
        double s=smooth(x-i),t=smooth(y-j);
        return blend(blend(hash(i,j,seed),hash(i+1,j,seed),s),
                blend(hash(i,j+1,seed),hash(i+1,j+1,seed),s),t);
    }
    private static int tint(double opacity,double light){
        int l=(int)round(ramp(light)*255);
        return ((int)round(ramp(opacity)*255)<<24)|l*65793;
    }
    static int pixel(int x,int y){
        int tile=(x/TILE)+4*(y/TILE);
        if(tile==0)return -1;
        double u=((x%TILE)+.5)/TILE,v=((y%TILE)+.5)/TILE;
        double r=abs(u-.5),b=abs(v-.5);
        double edge=smooth((.49-r)*9)*smooth((.49-b)*8);
        if(edge==0)return 0xffffff;
        double grain=hash(x,y,1);
        if(tile==1)return tint(edge*smooth((.24-r*r-b*b)*12),.95+.05*grain);
        if(tile==3){
            int i=(x%TILE)/4,j=(y%TILE)/4;
            boolean drop=i>=2&&i<=4&&j>=3&&j<=5||i==5&&j==2||i==1&&j==6||i==4&&j==1;
            return tint(drop?.89:0,1);
        }
        if(tile==2){
            double streak=smooth((noise(u*6,v*5,tile)+.24*grain-.36)*3);
            return tint(edge*(.17+.83*streak),1);
        }
        double puff=noise(u*5,v*4,tile),curl=noise(u*11,v*9,tile+97);
        double grainy=grain*.26+curl*.39+puff*.35;
        if(tile<8)return tint(edge*(.26+.74*smooth((grainy-.28)*2.45)),.84+.16*grain);
        double bend=.42+.12*sin(v*6+tile*1.96)+.08*sin(v*12.8+tile)
                +.24*(puff-.5)+.1*(curl-.5);
        double gap=abs(u-bend);
        double spine=smooth((.23-gap)*7);
        double tide=smooth((grainy-.35+spine*.14)*4.8);
        // Ragged holes in the wake and a few detached pearls ahead of it.
        double lace=smooth((.16-abs(curl-.46))*9)*smooth((puff-.24)*3.7);
        double beads=smooth((grain+.44*puff-.98)*7);
        double strands=tile<12?.43*spine*tide+.76*lace+.63*beads:
                spine*(.18+.93*tide)+.22*lace+.54*beads;
        return tint(edge*ramp(strands),.81+.26*grainy+.14*beads);
    }
    static float coord(int cell,boolean high){return ((cell&3)*TILE+(high?TILE-.5f:.5f))/SIDE;}
}
