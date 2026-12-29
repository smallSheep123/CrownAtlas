package cn.crownatlas;

import java.util.List;
import static java.lang.Math.*;

/** A cross section for each diagonal ray in a corner. The lower envelope
 * preserves built plots. The upper one keeps the work inside the surveyed
 * ground. Limiting the change of width to one gives a connected rampart. */
final class Perimeter {
    final int lo,hi;
    final int[] span;
    final double[] scale;
    private final int a,b;
    Perimeter(CityPlan c,int q,List<SettlementPlan.Plot> lots){
        int sx=CityPlan.sx(q),sz=CityPlan.sz(q);
        a=c.radius[sx>0?0:2];b=c.radius[sz>0?1:3];
        lo=77-b;hi=a-77;
        span=new int[hi-lo+1];scale=new double[span.length];
        int[] base=new int[span.length];
        for(int d=lo;d<=hi;d++){
            int i=d-lo;
            int old=min(a+b-c.cut[q],min(2*a-d,2*b+d));
            base[i]=old;
            double t=i/(double)(hi-lo),s=sin(t*PI);
            int x=(old+d)/2,z=old-x;
            double relief=Relief.natural(c.t.x()+sx*x,c.t.z()+sz*z)-c.t.y();
            double grade=min(1,abs(relief)/48);
            double wave=switch(c.style){
                case RED -> 18*cos(4*PI*t)-24*sin(2*PI*t+q);
                case RIVER -> 27*sin(2*PI*t+q*1.3)-38+24*cos(4*PI*t);
                case FIR -> 23-56*abs(cos(PI*t));
                case IRON -> 36-120*abs(.5-t)-45*max(0,cos(4*PI*(t-.25)));
                case FROST -> 18*sin(3*PI*t+q)-46*t;
                case BAY -> 60*sin(1.5*PI*t+.8*q)-19;
                case SAND -> 31-125*abs(t-.5);
                case MAPLE -> 32*sin(4*PI*t+q)-16;
                case GRAIN -> 21*cos(3*PI*t+q)+12;
            };
            int value=(int)round(old+s*wave-36*s*grade);
            int depth=min(i,hi-lo-i);
            span[i]=max(old-88,min(min(2*(c.limit-17)-abs(d),old+depth),value));
            span[i]=max(span[i],old-depth);
        }
        // No cliff retreat may cut through a manor, service yard or the bailey.
        if(q==c.turn)protect(135,135,base);
        for(var site:lots){
            int dx=site.x()-c.t.x(),dz=site.z()-c.t.z();
            if(CityPlan.quadrant(dx,dz)!=q)continue;
            boolean along=(site.face()&1)==0;
            int x=abs(dx)+(along?site.b():site.a())+2;
            int z=abs(dz)+(along?site.a():site.b())+2;
            protect(x,z,base);
            protect(abs(dx+Routes.DX[site.face()]*(site.b()+site.approach()))+1,
                    abs(dz+Routes.DZ[site.face()]*(site.b()+site.approach()))+1,base);
        }
        for(var yard:c.streets.courts)if(yard.turn()==q)protect(abs(yard.x())+18,abs(yard.z())+18,base);
        // Streets were fitted to the initial envelope. A bend in the wall
        // must not cut back across a lane between those protected frontages.
        // Look inward only where a retreat could affect a street. Since the
        // final ray scale is >= 1/2, 30 units of x+z give 15 blocks of setback
        // even beside a straight flight. The slope passes join adjacent rays.
        for(int d=lo;d<=hi;d++){
            int i=d-lo;
            int x=min(a-15,b-15+d),z=x-d;
            for(;min(x,z)>77 && x+z+30>span[i];x--,z--){
                if(c.streets.street(sx*x,sz*z)==0)continue;
                span[i]=min(base[i],x+z+30);
                break;
            }
        }
        // Leave room for the full turret and its landing beyond the last
        // straight flight. Pin the end courses to both gatehouse faces.
        int mid=a-b;
        span[mid-lo]=max(span[mid-lo],198+abs(mid));
        for(int i=0;i<span.length;i++){
            int d=i+lo;
            span[i]=min(span[i],min(2*a-d,2*b+d));
        }
        for(int i=1;i<span.length;i++)span[i]=max(span[i],span[i-1]-1);
        for(int i=span.length-2;i>=0;i--)span[i]=max(span[i],span[i+1]-1);
        for(int i=0;i<span.length;i++){
            int l=max(0,i-4),r=min(span.length-1,i+4);
            double slope=(span[r]-span[l])/(double)(r-l);
            scale[i]=1/sqrt(2+2*slope*slope);
        }
        int centre=a-b,h=span[centre-lo];
        c.bx[q]=sx*((h+centre)/2);
        c.bz[q]=sz*((h-centre+1)/2);
    }
    private void protect(int x,int z,int[] base){
        for(int d=lo;d<=hi;d++){
            int i=d-lo;
            span[i]=max(span[i],min(base[i],x+z+32-abs(x-z-d)));
        }
    }
    double distance(int x,int z){
        int d=x-z;
        if(d<lo||d>hi)return max(x-a,z-b);
        int i=d-lo;
        return (x+z-span[i])*scale[i];
    }

    /** For the hillside beyond the masonry use the same rays, measured in
     * diagonal steps. The wall's local normal is suitable for a projecting
     * corbel, but extending that normal a hundred metres amplifies even a
     * small turn into a cliff. Adjacent rays differ by at most one in span.
     * With the fixed half scale a single east or north step changes this
     * distance by at most one and both ends meet the straight walls exactly. */
    double foothill(int x,int z){
        int d=x-z;
        if(d<lo||d>hi)return max(x-a,z-b);
        return (x+z-span[d-lo])*.5;
    }
}
