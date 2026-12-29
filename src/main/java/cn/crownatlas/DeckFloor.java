package cn.crownatlas;

import static java.lang.Math.*;

/** Scratch space reused by one hull's existing 27 horizontal collision strips. */
final class DeckFloor {
    static final int RADIUS=13;
    double minX,maxX,minZ,maxZ;

    // Intersect a world-Z strip with the eight sides of the rotated hull.
    boolean slice(ShipFrame f,int i){
        double c=f.c(),s=f.s(),lo=-13,hi=13;
        for(int k=0;k<4;k++){
            double a=switch(k){case 0->c;case 1->-s;case 2->c-s;default->c+s;};
            double b=i*switch(k){case 0->s;case 1->c;case 2->s+c;default->s-c;};
            double w=k==0?4.5:k==1?12.5:12.52;
            if(abs(a)<1e-7){
                if(abs(b)>w){lo=1;hi=-1;break;}
            }else{
                double p=(-w-b)/a,q=(w-b)/a;
                lo=max(lo,min(p,q));
                hi=min(hi,max(p,q));
            }
        }
        minX=f.x()+lo;maxX=f.x()+max(lo,hi);
        minZ=f.z()+i-.501;maxZ=f.z()+i+.501;
        return hi>lo;
    }
    // The tapered rows in ShipFrame.covers can clip a grounded player's
    // centre earlier than a rotated collision strip. Never extend the beam
    // or either tip, and never consult an earlier hull pose for support.
    static int strip(ShipFrame f,double x,double z){
        double forward=abs(f.v(x,z));
        if(forward<8.5||forward>=12.5||abs(f.u(x,z))>=4.5)return -1;
        int i=(int)floor(z-f.z()+.5);
        return abs(i)<=RADIUS?i+RADIUS:-1;
    }
    static boolean touches(double x,double y,double z,double top,double x1,double z1,double x2,double z2){
        return abs(y-top)<1e-5&&x>=x1&&x<x2&&z>=z1&&z<z2;
    }
}
