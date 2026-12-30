package cn.crownatlas;

import static cn.crownatlas.StormWake.*;
import static java.lang.Math.*;

/** Reflected sky on actual source water, visible only at grazing angles.
 * Every rectangle owns whole, exposed cells. There is no ocean plane,
 * horizon mesh or replacement fluid sprite. The same cells catch sunflecks. */
final class SeaGlass {
    private SeaGlass(){}
    interface Water extends Ink {void sea(double x,double y,double z,int localX,int localZ,int rgb,double alpha);}
    static final int SKY=8,GLINT=9;
    static final int REACH=9,SIDE=REACH*2+1,COUNT=SIDE*SIDE;
    static final int FULL_BUDGET=512,LOW_BUDGET=232;
    // Sort once. Wavefront sampling starts by the eye, never at the outer rim.
    static final int[] ORDER=order();
    private static int[] order(){
        int[] a=new int[COUNT];
        for(int i=0;i<COUNT;i++){
            int x=i%SIDE-REACH,z=i/SIDE-REACH;
            a[i]=((x*x+z*z)<<10)|i;
        }
        java.util.Arrays.sort(a);
        for(int i=0;i<COUNT;i++)a[i]&=1023;
        return a;
    }
    static int slot(int x,int z){return floorMod(x,SIDE)+SIDE*floorMod(z,SIDE);}
    static double clamp(double f){return max(0,min(1,f));}
    static double ease(double f){f=clamp(f);return f*f*(3-2*f);}
    static int mix(int a,int b,double t){
        int x=(int)round((a>>16)+((b>>16)-(a>>16))*t);
        int y=(int)round(((a>>8)&255)+(((b>>8)&255)-((a>>8)&255))*t);
        int z=(int)round((a&255)+((b&255)-(a&255))*t);
        return (x<<16)|(y<<8)|z;
    }

    static final class Pane {
        // High four nibbles in order: west, north, width - 1, depth - 1.
        final int[] mask=new int[16],rectangles=new int[128];
        final byte[] depths=new byte[25];
        // Interpolate neighbouring 4-block soundings. Endpoints include
        // the shared column of the next chunk only if already present.
        double depth(int u,int v){
            int x=min(u>>2,3),z=min(v>>2,3);
            int a=z*5+x;
            double px=u*.25-x,pz=v*.25-z;
            double l=depths[a]*(1-px)+depths[a+1]*px;
            double r=depths[a+5]*(1-px)+depths[a+6]*px;
            return (l*(1-pz)+r*pz)/100.;
        }
        int count,epoch,cx,cz;
        long seen=-1000;
        double age;
        boolean current(int x,int z,int serial){return epoch==serial&&cx==x&&cz==z;}
        void collect(){
            count=0;
            for(int row=0;row<16;row++)while(mask[row]!=0){
                int x=Integer.numberOfTrailingZeros(mask[row]);
                int w=Integer.numberOfTrailingZeros(~(mask[row]>>>x));
                int bits=((1<<w)-1)<<x,h=0;
                while(row+h<16&&(mask[row+h]&bits)==bits)mask[row+h++]&=~bits;
                rectangles[count++]=(x<<12)|(row<<8)|((w-1)<<4)|(h-1);
            }
        }
    }

    /** Reused on the render thread. Four points make one quad for the
     * existing sea-foam batch. The near field is divided more finely. */
    static final class View {
        private double x,z,h,bound,strength,light,tick,axis,gleam;
        private int budget,sparks;
        private boolean low;
        int sky,glint,faces,flashes,frame;
        private int deep;
        private double stain,band;
        void begin(double x,double y,double z,double distance,int mode,double clock,double ageOfDay,
                   double brightness,double rain,double thunder,double coast){
            this.x=x;this.z=z;tick=clock;h=y-SURFACE;frame=SeaRipple.frame(clock);
            bound=min(138,max(0,distance-2));
            strength=h<=0||mode==NONE?0:clamp(coast)*ease(h/.56)*ease((30-h)/12);
            light=clamp((brightness-.2)*1.25);
            double a=ageOfDay*(PI/12000);
            double dusk=1-ease(abs(sin(a))/.33);
            double wet=clamp(rain*.82+thunder*.18);
            int lit=mix(0x89b5d2,0xad99a5,dusk);
            sky=mix(0x1d2a42,mix(lit,0x879ca9,wet),light);
            deep=mix(0x111f32,mix(mix(0x305876,0x3c4864,dusk),0x34495c,wet),light);
            stain=clamp((.985+.01*wet)*strength);
            band=dusk*(1-wet)*(.13+.45*light);
            glint=mix(0xa0bdd8,mix(0xe5f0ef,0xffbb7e,dusk),light);
            axis=cos(a)*(sin(a)>=0?1:-1);
            gleam=strength*(1-wet)*(1-wet)*(.19+.62*dusk)*(.24+.76*light);
            faces=flashes=0;
            low=mode==LOW;
            budget=mode==LOW?LOW_BUDGET:FULL_BUDGET;
            sparks=mode==LOW?20:52;
        }
        double alpha(double x,double z){
            double dx=x-this.x,dz=z-this.z;
            double r=sqrt(dx*dx+dz*dz);
            if(r<=4||r>=bound)return 0;
            double q=1-h/sqrt(r*r+h*h);
            double weight=q*(.34+.66*q);
            return strength*.985*weight*ease((r-4)/15)*ease((bound-r)/max(12,.25*bound));
        }
        boolean full(){return faces>=budget;}
        // Deep water loses contrast even when looking straight down.
        // A single coloured vertex combines the two optical terms.
        // Keep the vanilla fluid visible very close to an actual shelf.
        void sea(Water ink,Pane p,int u,int v,double fade){
            double a=(p.cx<<4)+u,b=(p.cz<<4)+v,dx=a-x,dz=b-z;
            double r=sqrt(dx*dx+dz*dz);
            double horizon=ease((bound-r)/max(10,bound*.18));
            double bounce=alpha(a,b);
            double water=stain*p.depth(u,v)*horizon;
            double opacity=bounce+(1-bounce)*water;
            int rgb=mix(deep,sky,bounce);
            if(band>.01&&dx*axis>0){
                double path=ease(1-abs(dz)/(3.5+.17*abs(dx)));
                double tint=band*path*ease((abs(dx)-4)/14)*(1-.34*ease((r-48)/38));
                rgb=mix(rgb,glint,tint);
            }
            ink.sea(a,SURFACE+.004,b,u,v,rgb,opacity*fade);
        }
        void draw(Pane p,Water ink,double viewX,double viewZ){
            double wx=p.cx*16,wz=p.cz*16,dx=wx+8-x,dz=wz+8-z;
            double r2=dx*dx+dz*dz;
            if(p.count==0||strength<=.001||r2>(bound+12)*(bound+12)||dx*viewX+dz*viewZ< -14)return;
            double fade=ease(p.age/9);
            int stride=r2<(low?15*15:24*24)?4:r2<(low?33*33:50*50)?8:16;
            ink.tile(0);
            for(int i=0;i<p.count;i++){
                int run=p.rectangles[i];
                int xx=run>>>12,zz=(run>>>8)&15,endX=xx+1+((run>>>4)&15),endZ=zz+1+(run&15);
                for(int k=zz;k<endZ;k+=stride)for(int j=xx;j<endX;j+=stride){
                    if(full())return;
                    double x0=wx+j,x1=wx+min(j+stride,endX),z0=wz+k,z1=wz+min(k+stride,endZ);
                    int e=min(j+stride,endX),f=min(k+stride,endZ);
                    double cx=(x0+x1)*.5-x,cz=(z0+z1)*.5-z;
                    if(cx*cx+cz*cz>(bound+stride)*(bound+stride))continue;
                    sea(ink,p,j,k,fade);sea(ink,p,e,k,fade);
                    sea(ink,p,e,f,fade);sea(ink,p,j,f,fade);
                    faces++;
                }
            }
            if(gleam<.035||flashes>=sparks||p.count!=1||p.rectangles[0]!=255||r2>74*74)return;
            // The sun rises along +X. Moonlight traverses the same arc.
            double side=axis<0?-1:1;
            double shimmer=gleam*fade*ease((side*dx+8)/19)*ease((bound-sqrt(r2))/25);
            if(abs(dz)>21||shimmer<.02)return;
            int seed=p.cx*8243+p.cz*9931;
            ink.tile(2);
            for(int n=0;n<(band>.12?24:9)&&flashes<sparks;n++){
                int k=seed+n*7489;
                double s=wx+1+(k&255)*.0547,t=wz+1+((k*5431>>>7)&255)*.0547;
                double e=t-z,wave=.5+.5*sin(.115*tick+k*.834+s*.8);
                double power=min(.96,shimmer*(1+1.45*band))*wave*wave*ease(1-abs(e)/(.18*abs(s-x)+3.5));
                if(power<.044)continue;
                double l=.12+(.26+.23*band)*wave,y=SURFACE+.016;
                ink.point(s,y,t-l,GLINT,power);ink.point(s+.12+.26*band,y,t-l,GLINT,power);
                ink.point(s+.12+.26*band,y,t+l,GLINT,power);ink.point(s,y,t+l,GLINT,power);
                flashes++;
            }
        }
    }
}
