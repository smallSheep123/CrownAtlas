package cn.crownatlas;

import java.util.Arrays;
import java.util.Random;
import static cn.crownatlas.Lamplight.*;

/** A dense independent triangle sampler, including boundaries and blacked
 * out columns. No world, display, texture pack or daylight cycle required. */
public final class LamplightCheck {
    private static int checks;
    private static void check(boolean ok){
        checks++;if(!ok)throw new AssertionError("Lamplight check "+checks);
    }
    // Determine the barycentric weights in a top fan independently.
    private static double height(WetRoad.Top t,double x,double z){
        for(int j=0;j<4;j++){
            int k=(j+1)&3;
            double ax=X[j]-.5,az=Z[j]-.5,bx=X[k]-.5,bz=Z[k]-.5;
            double det=ax*bz-az*bx;
            double a=((x-.5)*bz-(z-.5)*bx)/det;
            double b=((z-.5)*ax-(x-.5)*az)/det;
            if(a>=-1e-10&&b>=-1e-10)return a*t.y(j)+b*t.y(k)+(1-a-b)*t.y(4);
        }
        throw new AssertionError();
    }
    private static boolean unobstructed(Lamplight g,double x,double y,double z){
        for(int j=0;j<=640;j++){
            double f=j/640d,u=g.x+(x-g.x)*f,v=g.z+(z-g.z)*f,h=g.y+(y-g.y)*f;
            int a=(int)Math.floor(u),b=(int)Math.floor(v);
            int i=g.slot(a,b);
            if(i<0||g.top[i]==null||h+.00400001<g.base[i]+height(g.top[i],u-a,v-b))return false;
        }
        return true;
    }
    public static void main(String[] args){
        var g=new Lamplight();
        Arrays.fill(g.top,WetRoad.BLOCK);
        double before=0;
        for(int i=0;i<=2000;i++){
            double along=-4+i/250d;
            g.centre((int)Math.floor(along),0);
            g.source(along,1.86,.5);
            double a=g.strength(0,1,.5);
            check(a>=0&&a<=1.1&&Math.abs(a-before)<.008);
            check(g.visible(0,1,.5));
            before=a;
        }
        check(distanceFade(RANGE*RANGE)==0&&distanceFade(14*14)==1);
        g.centre(0,0);g.source(.5,1.83,.5);
        check(g.strength(0,1.84,0)==0&&g.strength(5,1,0)==0);
        check(g.visible(4.5,1,.5)&&!g.visible(12,1,.5));
        int barrier=g.slot(1,0);
        g.top[barrier]=null;
        check(!g.visible(2.5,1,.5)&&!g.visible(2.5,1,2.5));
        g.base[barrier]=1;g.top[barrier]=WetRoad.BLOCK;
        check(!g.visible(2.5,1,.5)&&g.visible(-2.5,1,.5));
        g.top[barrier]=WetRoad.SLAB;
        check(g.visible(1.75,1.5,.5)&&!g.visible(2.5,1,.5));
        int lit=0,blocked=0;
        var random=new Random(0x4c616d70);
        for(int i=0;i<640;i++){
            for(int k=0;k<CELLS;k++){
                g.base[k]=0;
                g.top[k]=new WetRoad.Top(random.nextInt(5)*.25f,random.nextInt(5)*.25f,
                        random.nextInt(5)*.25f,random.nextInt(5)*.25f);
                double x=random.nextDouble(),z=random.nextDouble();
                check(Math.abs(surface(g.top[k],x,z)-height(g.top[k],x,z))<1e-8);
            }
            g.source(random.nextDouble(),1.45,random.nextDouble());
            for(int j=0;j<40;j++){
                double x=random.nextDouble()*8-3.5,z=random.nextDouble()*8-3.5;
                int a=(int)Math.floor(x),b=(int)Math.floor(z);
                int target=g.slot(a,b);
                double y=height(g.top[target],x-a,z-b);
                boolean clear=g.visible(x,y,z);
                if(clear){lit++;check(unobstructed(g,x,y,z));}
                else blocked++;
            }
        }
        check(lit>3200&&blocked>3200);
        check(CELLS*LIMIT*FAN.length*16<=98304);
        System.out.println("LAMPLIGHT_OK checked="+checks+" lit="+lit+" blocked="+blocked+
                " sources="+LIMIT+" maxColumns="+(CELLS*LIMIT)+" triangles="+(CELLS*4*LIMIT));
    }
}
