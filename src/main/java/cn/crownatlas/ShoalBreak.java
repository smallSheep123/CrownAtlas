package cn.crownatlas;

import static cn.crownatlas.StormWake.*;
import static java.lang.Math.*;

/** Short eddies over the submerged crown. Each tongue may spread over
 * two adjacent wet cells, never across a dry or unknown column. */
final class ShoalBreak {
    private static final int N=48;
    private final int[] x=new int[N],z=new int[N];
    private final boolean[] wet=new boolean[N];
    private final double[] curl=new double[N/2];
    final Shoal site;
    int foam,probes;
    private int cursor;
    private double time,angle,swell;
    ShoalBreak(Shoal bar){
        site=bar;
        // Scatter small forks along the ridge. No repeated screen-space
        // rows or fixed transverse white bands across the course.
        for(int i=0;i<N;i+=2){
            int group=i/4;
            double a=group*2.39996+bar.x*.017,rad=sqrt((group+.45)/12);
            int u=(int)round(6.2*rad*cos(a)),v=(int)round(9.2*rad*sin(a));
            int hash=Relief.hash(728,bar.x+i,bar.z);
            boolean along=(hash&1)==1;
            if((i&2)!=0){u+=u>0?-1:1;v+=v>0?-1:1;}
            x[i]=bar.x+u;z[i]=bar.z+v;
            x[i+1]=x[i]+(along?1:0);z[i+1]=z[i]+(along?0:1);
            curl[i/2]=(hash>>>1)/1073741824.;
        }
    }
    void tick(Sounding.Columns water,int quality,double ticks,double rain,double thunder){
        time=ticks;angle=bearing(ticks);swell=squall(rain,thunder);
        probes=quality==FULL?8:quality==LOW?4:0;
        for(int i=0;i<probes;i++){
            int p=cursor++;
            if(cursor==N)cursor=0;
            int d=water.depth(x[p],z[p],6);
            wet[p]=d>=1&&d<=5;
        }
    }
    void emit(HarbourWash.Sounding level,Ink out,int mode,double partial,double ex,double ey,double ez,
              double lookX,double lookY,double lookZ){
        foam=0;
        if(mode==NONE||ey<=SURFACE)return;
        // Each fork can straddle a chunk seam. Test only
        // the intersecting resident chunks once per pass (at most six).
        int x0=(site.x-8)>>4,z0=(site.z-11)>>4,loaded=0;
        for(int cx=x0;cx<=(site.x+7)>>4;cx++)for(int cz=z0;cz<=(site.z+11)>>4;cz++)
            if(level.ready(cx<<4,cz<<4))loaded|=1<<(cx-x0+2*(cz-z0));
        if(loaded==0)return;
        double ax=cos(angle),az=sin(angle),clock=(time+partial)*.079;
        for(int i=0;i<N;i+=2){
            boolean a=present(i,loaded,x0,z0),b=present(i+1,loaded,x0,z0);
            if(!a&&!b)continue;
            int j=a?i:i+1;
            double ux=x[i+1]-x[i],uz=z[i+1]-z[i],join=a&&b?.5:0;
            double px=x[j]+.5+join*ux,pz=z[j]+.5+join*uz;
            double dx=px-ex,dz=pz-ez,dy=SURFACE-ey;
            if(dx*lookX+dz*lookZ+dy*lookY< -1)continue;
            double range=sqrt(dx*dx+dy*dy+dz*dz);
            if(range>=102)continue;
            double bias=curl[i/2],lag=.54*sin(clock*.48+bias*9);
            double phase=clock-.51*((px-site.x)*ax+(pz-site.z)*az)+lag+1.3*bias;
            double pulse=.5+.5*sin(phase),drift=cos(phase);
            double fade=PierLights.fade(range,102,22);
            double gain=fade*(.49+.20*swell+.34*min(1,range/63))*(.74+.26*bias);
            double reach=(.47+join)*(.53+.26*pulse+.13*bias);
            double skew=(bias-.5)*.49+.068*drift;
            double shift=.069*drift;
            // A windward lip, a wider, fading patch behind it, and a low
            // ribbon of bubbles. Neither end of a curl is a square cap.
            int tile=8+((int)(bias*17)&3);
            if(mode==FULL){
                out.tile(1);
                strand(out,px,pz,ux,uz,reach*1.07,skew*.42,shift,.29,.20,.014,
                        TEAL,gain*(.10+.28*pulse));
            }
            out.tile(tile);
            strand(out,px,pz,ux,uz,reach,skew*.66,shift,.21,.14+.09*bias,.024+.042*pulse,
                    FROTH,gain*(.18+.57*pulse));
            if(mode==FULL&&pulse>.22){
                out.tile(tile+4);
                double rise=(pulse-.22)/.78;
                strand(out,px,pz,ux,uz,reach*(.61+.29*bias),skew,shift,.09+.035*rise,.054,
                        .032+(.105+.054*swell)*rise,CREST,gain*.94*rise);
            }
        }
    }
    private boolean present(int i,int mask,int x0,int z0){
        int bit=1<<((x[i]>>4)-x0+2*((z[i]>>4)-z0));
        return wet[i]&&(mask&bit)!=0;
    }
    private void strand(Ink out,double x,double z,double u,double v,double r,double skew,double shift,
                        double wide,double tip,double lift,int tone,double alpha){
        // Clamp end offsets, not vertices, retaining a continuously
        // tapered shape as the breeze swings across the two cells.
        double a=max(wide-.49,min(.49-wide,shift-skew));
        double b=max(tip-.49,min(.49-tip,shift+skew));
        double left=x-u*r,right=x+u*r,back=z-v*r,front=z+v*r;
        double low=SURFACE+.016,high=low+lift;
        out.point(left-v*(a-wide),low, back+u*(a-wide),tone,alpha*.39);
        out.point(left-v*(a+wide),high,back+u*(a+wide),tone,alpha*.83);
        out.point(right-v*(b+tip),high,front+u*(b+tip),tone,alpha);
        out.point(right-v*(b-tip),low, front+u*(b-tip),tone,alpha*.45);
        foam++;
    }
}
