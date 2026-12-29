package cn.crownatlas;

import java.util.Arrays;
import static java.lang.Math.*;

/** The ship never asks a world pathfinder to walk on water. Quarter-block
 * cells fit the two aisles beside the full hold. The clearance envelope includes
 * the worst projection of DeckParts' axis-aligned boxes when the hull yaws. */
final class WatchDeck {
    private static final int W=25,H=72,COUNT=W*H; // -3..3, -9.25..8.5
    private static final boolean[] FLOOR=new boolean[COUNT];
    private static final int[] STEP={W,-W,1,-1};
    static {
        for(int i=0;i<COUNT;i++)FLOOR[i]=walkable(x(i),z(i));
    }
    private static boolean walkable(double x,double z){
        double u=abs(x),v=abs(z);
        if(u>3||z< -9.25||z>8.5||v>8.85&&u>1||v>7.85&&u>2)return false;
        if(u<1.18&&(abs(v-5)<1.18||abs(z+8)<1.18))return false;
        return u<=1.5||z< -5.45||z>-.55;
    }
    private static double x(int i){return (i%W-12)*.25;}
    private static double z(int i){return (i/W-37)*.25;}
    private static int index(double u,double v){return ((int)round(v*4)+37)*W+(int)round(u*4)+12;}
    private static double square(double v){return v*v;}

    static final class Feet {
        double u,v;
        private int goal=-1,retry,len;
        private short[] route;
        Feet(double x,double z){u=x;v=z;}
        boolean close(double x,double z){return square(u-x)+square(v-z)<.00001;}
    }
    private final Feet[] crew;
    WatchDeck(){
        crew=new Feet[]{new Feet(1.5,-6.5),new Feet(0,-9.25),new Feet(-1.5,3),new Feet(1.75,7.75)};
    }
    // The passenger path stays on the foredeck. A detour around a visitor
    // may not lead into either aft stowage position.
    WatchDeck(Feet traveller){crew=new Feet[]{traveller};parcelMask=3;}
    private int parcelMask;
    void parcels(int mask){
        if(parcelMask==mask)return;
        parcelMask=mask;
        for(var f:crew){f.goal=-1;f.len=f.retry=0;}
    }
    private short[] from,queue;
    private double[] guests=new double[10];
    private int count;
    int searches;
    Feet feet(int i){return crew[i];}
    void clear(){count=0;}
    void avoid(double u,double v){
        if(count==guests.length)guests=Arrays.copyOf(guests,count*2);
        guests[count++]=u;guests[count++]=v;
    }
    private static boolean blocked(Feet self,double x,double z,double a,double b){
        double d=square(x-a)+square(z-b);
        // A visitor can walk straight into a stationary figure. Allow escape,
        // never a step farther into them. A speaking actor does not move.
        return d<.91*.91&&d<=square(self.u-a)+square(self.v-b)+1e-8;
    }
    boolean free(Feet self,double x,double z){
        if(ShipFrame.nearParcel(parcelMask,x,z))return false;
        for(var f:crew)if(f!=self&&blocked(self,x,z,f.u,f.v))return false;
        for(int i=0;i<count;i+=2)if(blocked(self,x,z,guests[i],guests[i+1]))return false;
        return true;
    }
    private boolean clearToStand(double x,double z){
        for(int i=0;i<count;i+=2)
            if(square(x-guests[i])+square(z-guests[i+1])<.91*.91)return false;
        return true;
    }
    // One route per new station, re-plan only when the next step is blocked.
    // The search finds the nearest available working position if a visitor
    // is already leaning against the fitting.
    private void plot(Feet f,int end){
        searches++;
        if(from==null){from=new short[COUNT];queue=new short[COUNT];}
        if(f.route==null)f.route=new short[COUNT];
        Arrays.fill(from,(short)-1);
        int first=index(f.u,f.v),head=0,tail=1,best=first;
        // A new obstruction can cut off the nearest *rounded* grid point
        // while a person is still between grid points. Rejoin the grid in
        // the unobstructed direction rather than retrying the blocked step.
        if(!free(f,x(first),z(first))&&!f.close(x(first),z(first))){
            double distance=Double.POSITIVE_INFINITY;
            for(int step:STEP){
                int n=first+step;
                if(n<0||n>=COUNT||!FLOOR[n]||abs(step)==1&&n/W!=first/W||!free(f,x(n),z(n)))continue;
                double dx=x(n)-f.u,dz=z(n)-f.v;
                if(abs(dx)>.00001&&abs(dz)>.00001)continue;
                double d=dx*dx+dz*dz;
                if(d<distance){best=n;distance=d;}
            }
            first=best;
        }
        queue[0]=from[first]=(short)first;
        double score=Double.POSITIVE_INFINITY;
        while(head<tail){
            int i=queue[head++];
            double d=square(x(i)-x(end))+square(z(i)-z(end));
            if(d<score&&clearToStand(x(i),z(i))){best=i;score=d;if(i==end)break;}
            for(int step:STEP){
                int n=i+step;
                if(n<0||n>=COUNT||from[n]!=-1||!FLOOR[n]||
                        abs(step)==1&&n/W!=i/W||!free(f,x(n),z(n)))continue;
                from[n]=(short)i;
                queue[tail++]=(short)n;
            }
        }
        f.goal=end;
        f.len=0;
        for(int i=best;i!=first;i=from[i])f.route[f.len++]=(short)i;
        if(!f.close(x(first),z(first)))f.route[f.len++]=(short)first;
        f.retry=best==end?0:36;
    }
    boolean move(int i,double u,double v){
        var f=crew[i];
        int end=index(u,v);
        if(end<0||end>=COUNT||!FLOOR[end])throw new IllegalArgumentException("Unsafe deck goal "+u+","+v);
        if(f.close(u,v)&&free(f,u,v)){f.goal=end;f.len=f.retry=0;return false;}
        if(end!=f.goal)plot(f,end);
        else if(f.len==0){
            if(f.retry>0&&--f.retry>0)return false;
            plot(f,end);
        }
        if(f.len==0)return false;
        int next=f.route[f.len-1];
        double du=x(next)-f.u,dv=z(next)-f.v,step=min(1,.0625/hypot(du,dv));
        double a=f.u+du*step,b=f.v+dv*step;
        if(!walkable(a,b)||!free(f,a,b)){
            f.len=0;f.retry=5+i;
            return false;
        }
        f.u=a;f.v=b;
        if(step>=1)f.len--;
        return true;
    }
}
