package cn.crownatlas;

import java.util.Arrays;
import static java.lang.Math.*;

/** Quarter-metre paths on the current physical loadout. Static clearances
 * bound the worst yaw of DeckParts and a 0.60 metre body. No chunk queries. */
final class SparFloor {
    private static final int WIDTH=25,SIZE=85*WIDTH;
    private static final int[] DELTA={-1,1,-WIDTH,WIDTH,-WIDTH-1,-WIDTH+1,WIDTH-1,WIDTH+1};
    private static final double SPACE=.92;
    private final short[] prev=new short[SIZE],queue=new short[SIZE],route=new short[SIZE];
    private final boolean[] deck=new boolean[SIZE];
    private double[] people=new double[12];
    private int count,load=-1,len,retry,parcelMask;
    private double lastX,lastZ,px,pz;
    double x,z;
    int plots;
    private static double sq(double x){return x*x;}
    private static double u(int i){return (i%WIDTH-12)*.25;}
    private static double v(int i){return (i/WIDTH-42)*.25;}
    private static int cell(double x,double z){return ((int)round(z*4)+42)*WIDTH+(int)round(x*4)+12;}

    static boolean walkable(double x,double z,int cargo){
        return walkable(x,z,cargo,0);
    }
    static boolean walkable(double x,double z,int cargo,int parcels){
        double a=abs(x),b=abs(z);
        if(a>3||b>10.5||b>7.8&&a>2.2||b>8.8&&a>1.25||b>9.8&&a>.20)return false;
        if(a<1.14&&abs(b-5)<1.14||a<1.04&&abs(z+8)<1.16)return false;
        for(int i=0;i<cargo;i++)if(abs(x-ShipFrame.crateX(i))<1.45&&abs(z-ShipFrame.crateZ(i))<1.45)return false;
        return !ShipFrame.nearParcel(parcels,x,z);
    }
    void scene(int cargo,double playerX,double playerZ){
        scene(cargo,playerX,playerZ,0);
    }
    void scene(int cargo,double playerX,double playerZ,int parcels){
        count=0;
        px=playerX;pz=playerZ;
        if(cargo==load&&parcels==parcelMask)return;
        load=cargo;parcelMask=parcels;
        for(int i=0;i<SIZE;i++)deck[i]=walkable(u(i),v(i),cargo,parcels);
        len=retry=0;
    }
    void avoid(double x,double z){
        if(count==people.length)people=Arrays.copyOf(people,count*2);
        people[count++]=x;people[count++]=z;
    }
    // Only used at creation. Respect a player or a sailor occupying the
    // usual bow mark; someone calling from aft needn't run the entire deck.
    boolean place(){
        double best=Double.POSITIVE_INFINITY;
        int choice=-1;
        for(int i=0;i<SIZE;i++)if(deck[i]){
            double a=u(i),b=v(i),d=hypot(a-px,b-pz);
            if(d<1.58||!free(a,b))continue;
            double score=hypot(a+1.75,b-7)+4*max(0,d-4.5);
            if(score<best){best=score;choice=i;}
        }
        if(choice<0)return false;
        x=u(choice);z=v(choice);
        return true;
    }
    private boolean free(double a,double b){
        if(sq(a-px)+sq(b-pz)<SPACE*SPACE)return false;
        for(int j=0;j<count;j+=2)if(sq(a-people[j])+sq(b-people[j+1])<SPACE*SPACE)return false;
        return true;
    }
    // A step, including a diagonal one, may never cut through a visitor.
    // If a player walked into us, only allow increasing separation.
    private boolean blocked(double a,double b,double cx,double cz){
        double dx=a-x,dz=b-z,fx=x-cx,fz=z-cz;
        double dot=fx*dx+fz*dz;
        if(dot>=0)return false;
        double t=min(1,-dot/(dx*dx+dz*dz));
        return sq(fx+dx*t)+sq(fz+dz*t)<SPACE*SPACE;
    }
    private boolean move(double a,double b,double speed){
        double dx=a-x,dz=b-z,d=hypot(dx,dz);
        if(d<1e-6)return false;
        double step=min(1,speed/d);
        a=x+dx*step;b=z+dz*step;
        if(!walkable(a,b,load,parcelMask)||!walkable((x+a)*.5,(z+b)*.5,load,parcelMask)||blocked(a,b,px,pz))return false;
        for(int j=0;j<count;j+=2)if(blocked(a,b,people[j],people[j+1]))return false;
        x=a;z=b;return true;
    }
    private static boolean crosses(double x,double z,double a,double b,double cx,double cz,double radius){
        double dx=a-x,dz=b-z;
        double t=max(0,min(1,((cx-x)*dx+(cz-z)*dz)/max(1e-9,dx*dx+dz*dz)));
        return sq(x+t*dx-cx)+sq(z+t*dz-cz)<radius*radius;
    }
    // Entity line-of-sight only considers world blocks. Blades must also
    // clear the moving ship's spars, helm, cargo and other people.
    private boolean open(double x,double z,double a,double b){
        return open(x,z,a,b,false);
    }
    private boolean open(double x,double z,double a,double b,boolean fromCrew){
        if(crosses(x,z,a,b,0,5,.51)||crosses(x,z,a,b,0,-5,.51)||
                crosses(x,z,a,b,0,HelmShape.WHEEL.v(),.46)||
                crosses(x,z,a,b,0,HelmShape.POST.v(),.31))return false;
        for(int i=0;i<load;i++)if(crosses(x,z,a,b,ShipFrame.crateX(i),ShipFrame.crateZ(i),.70))return false;
        for(int j=0;j<count;j+=2){
            if(fromCrew&&people[j]==x&&people[j+1]==z)continue;
            if(crosses(x,z,a,b,people[j],people[j+1],.54))return false;
        }
        return true;
    }
    boolean open(double a,double b){return open(x,z,a,b);}
    // The lookout meets the blade between the two fighters, not the
    // boarder's body. Return the contact fraction or -1 for no safe cut.
    double crossBlade(double u,double v){
        double friend=sq(px-u)+sq(pz-v);
        if(friend<.78*.78||friend>2.65*2.65||sq(x-u)+sq(z-v)>3.5*3.5)return -1;
        double dx=px-x,dz=pz-z,q=sq(dx)+sq(dz);
        if(q<.60*.60||q>2.70*2.70)return -1;
        double t=max(.16,min(.78,((u-x)*dx+(v-z)*dz)/q));
        double a=x+dx*t,b=z+dz*t;
        if(sq(a-u)+sq(b-v)>1.86*1.86||crosses(u,v,a,b,px,pz,.34)||
                !open(u,v,a,b,true))return -1;
        return t;
    }
    boolean towards(double a,double b){return move(a,b,.12);}
    boolean shift(double side,double radial){
        len=retry=0;
        double dx=px-x,dz=pz-z;
        return move(x+radial*dx+side*dz,z+radial*dz-side*dx,.083);
    }
    private void plot(){
        plots++;
        Arrays.fill(prev,(short)-1);
        int first=cell(x,z),head=0,tail=1,best=first;
        queue[0]=prev[first]=(short)first;
        double score=Double.POSITIVE_INFINITY;
        while(head<tail){
            int i=queue[head++];
            double a=u(i),b=v(i),d=sq(a-px)+sq(b-pz);
            if(d>=1.52*1.52&&d<=2.27*2.27&&deck[i]&&free(a,b)&&open(a,b,px,pz)){
                best=i;
                break;
            }
            if(d<score&&d>=1.2*1.2&&free(a,b)){score=d;best=i;}
            for(int delta:DELTA){
                int n=i+delta;
                if(n<0||n>=SIZE||prev[n]!=-1||!deck[n]||abs(n%WIDTH-i%WIDTH)>1||!free(u(n),v(n)))continue;
                if(abs(delta)>WIDTH-2&&abs(delta)!=WIDTH){
                    int col=i+(n%WIDTH-i%WIDTH),row=n-(n%WIDTH-i%WIDTH);
                    if(!deck[col]||!deck[row])continue;
                }
                prev[n]=(short)i;
                queue[tail++]=(short)n;
            }
        }
        len=0;
        for(int i=best;i!=first;i=prev[i])route[len++]=(short)i;
        lastX=px;lastZ=pz;
        retry=len==0?12:4;
    }
    boolean approach(){
        if(retry>0)retry--;
        if(retry==0&&(len==0||sq(px-lastX)+sq(pz-lastZ)>.45*.45))plot();
        if(len==0)return false;
        int n=route[len-1];
        if(!move(u(n),v(n),.11)){
            len=0;retry=3;
            return false;
        }
        if(sq(x-u(n))+sq(z-v(n))<1e-8)len--;
        return true;
    }
}
