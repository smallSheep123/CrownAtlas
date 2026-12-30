package cn.crownatlas;

import static java.lang.Math.*;

/**
 * Local height field around one carried lantern. Unknown columns are opaque.
 * A lane is drawn as the same four triangles as its actual model, not as a
 * horizontal sheet or a stepped collision box. Every lookup is bounded.
 */
final class Lamplight {
    static final int LIMIT=3, REACH=5, N=2*REACH+1, CELLS=N*N;
    static final double RADIUS=4.15, RANGE=21;
    static final int[] FAN={0,4,1,1,4,2,2,4,3,3,4,0};
    static final float[] X={0,1,1,0,.5f}, Z={0,0,1,1,.5f};
    final int[] base=new int[CELLS];
    final WetRoad.Top[] top=new WetRoad.Top[CELLS];
    int x0,z0;
    double x,y,z;

    void centre(int x,int z){x0=x-REACH;z0=z-REACH;}
    void source(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
    int slot(int px,int pz){
        int u=px-x0,v=pz-z0;
        return u<0||v<0||u>=N||v>=N?-1:u+N*v;
    }
    // Interpolate the correct triangle. A bilinear interpolation gives the
    // wrong horizon on the diagonal through a twisted apron.
    static double surface(WetRoad.Top t,double u,double v){
        double dx=u*2-1,dz=v*2-1;
        double cross=copySign(min(abs(dx),abs(dz)),dx*dz);
        return (t.nw()*(1-dx-dz+cross)+t.ne()*(1+dx-dz-cross)+
                t.se()*(1+dx+dz+cross)+t.sw()*(1-dx+dz-cross))*.25;
    }
    private boolean clearAt(int i,int cx,int cz,double dx,double dy,double dz,double f){
        double u=max(0,min(1,x-cx+dx*f)),v=max(0,min(1,z-cz+dz*f));
        return y+dy*f+.004>=base[i]+surface(top[i],u,v);
    }
    // A line is affine over each fan triangle. Check the two internal
    // diagonals as well as both ends of every traversed column.
    boolean visible(double tx,double ty,double tz){
        if(ty+.035>=y)return false;
        double dx=tx-x,dy=ty-y,dz=tz-z;
        int cx=(int)floor(x),cz=(int)floor(z),sx=dx<0?-1:1,sz=dz<0?-1:1;
        double ox=x-cx,oz=z-cz,inf=Double.POSITIVE_INFINITY;
        double stepX=dx==0?inf:abs(1/dx),stepZ=dz==0?inf:abs(1/dz);
        double toX=dx==0?inf:(dx>0?1-ox:ox)*stepX;
        double toZ=dz==0?inf:(dz>0?1-oz:oz)*stepZ;
        double from=0;
        for(int guard=0;guard<2*N+1;guard++){
            int i=slot(cx,cz);
            if(i<0||top[i]==null)return false;
            double to=min(1,min(toX,toZ));
            var t=top[i];
            if(t.flat()){
                if(y+dy*to+.004<base[i]+t.nw())return false;
            }else{
                if(!clearAt(i,cx,cz,dx,dy,dz,from)||!clearAt(i,cx,cz,dx,dy,dz,to))return false;
                double a=dx==dz?inf:((z-cz)-(x-cx))/(dx-dz);
                double b=dx==-dz?inf:(1-(z-cz)-(x-cx))/(dx+dz);
                if(a>from&&a<to&&!clearAt(i,cx,cz,dx,dy,dz,a)||
                        b>from&&b<to&&!clearAt(i,cx,cz,dx,dy,dz,b))return false;
            }
            if(to>=1-1e-8)return true;
            // Do not let an exact corner slip between diagonally touching walls.
            if(abs(toX-toZ)<1e-9){
                int a=slot(cx+sx,cz),b=slot(cx,cz+sz);
                if(a<0||b<0||top[a]==null||top[b]==null||
                        !clearAt(a,cx+sx,cz,dx,dy,dz,to)||!clearAt(b,cx,cz+sz,dx,dy,dz,to))return false;
            }
            if(toX<=to){cx+=sx;toX+=stepX;}
            if(toZ<=to){cz+=sz;toZ+=stepZ;}
            from=to;
        }
        return false;
    }
    float strength(double tx,double ty,double tz){
        double dx=tx-x,dz=tz-z,h=y-ty,d2=dx*dx+dz*dz;
        double rim=1-(d2+h*h*.38)/(RADIUS*RADIUS);
        if(h<.035||rim<=0)return 0;
        // A little fill around the bright centre. The squared rim has zero
        // slope where the last bit of warm light fades into the normal road.
        return (float)(rim*rim*min(1,h*3)/(.79+.32*d2+.32*h*h));
    }
    static float distanceFade(double d2){
        double t=max(0,min(1,(RANGE*RANGE-d2)/(RANGE*RANGE-14*14)));
        return (float)(t*t*(3-2*t));
    }
}
