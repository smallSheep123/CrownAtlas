package cn.crownatlas;

import static cn.crownatlas.Relief.*;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/**
 * A civil survey of the original hillside, at four metre intervals. Sampled
 * once, independently of chunk order. Preserve local spurs and gullies, but
 * project the profile onto a slope a player can walk up. The only height
 * constraints shared between settlements are road crossings, not terraces.
 */
final class CityRelief {
    private static final int STEP=4;
    private static final double RISE=.177*STEP;
    private final int r,n;
    private final float[] h;
    private final CityPlan city;

    CityRelief(CityPlan c){
        city=c;
        r=(c.limit+67)/STEP;
        n=r*2+1;
        h=new float[n*n];
        double rough=switch(c.style){
            case RED,IRON,FROST -> 1;
            case FIR,MAPLE -> .86;
            case SAND,GRAIN -> .71;
            case RIVER,BAY -> .55;
        };
        var entry=c.estate.entry;
        int gx=c.rx(72+entry.u(),-entry.v()),gz=c.rz(72+entry.u(),-entry.v());
        double mean=c.raw(0,0);
        for(int j=-r;j<=r;j++)for(int i=-r;i<=r;i++){
            int x=i*STEP,z=j*STEP;
            double base=c.plane(x,z);
            double cut=c.raw(x,z)-mean-(base-c.t.y());
            int X=x+c.t.x(),Z=z+c.t.z();
            // Actual local relief, fine weathering, and slope changes across
            // the underlying rock. No distance-to-axis height function.
            double slope=12*tanh(cut/35.)+noise(952,X,Z,47)*2.8+
                    noise(421,X,Z,22)*1.27+noise(661,X,Z,10)*.54;
            double weight=fade((hypot(x,z)-11)/40.)*fade((hypot(x-gx,z-gz)-6)/32.);
            weight*=fade((r*STEP-max(abs(x),abs(z))-6)/42.);
            int side=abs(x)>abs(z)?(x>=0?0:2):(z>=0?1:3);
            int lateral=abs(x*DZ[side]-z*DX[side]);
            int depth=x*DX[side]+z*DZ[side]-c.radius[side];
            if(depth>-53&&lateral<83)
                weight*=1-fade((depth+53)/51.)*fade((83-lateral)/34.);
            h[(i+r)+(j+r)*n]=(float)max(66,base+weight*rough*slope);
        }
        // A lower and upper walkable envelope avoid the systematic downhill
        // bias of a single cut pass. Smooth only short outcrops between them.
        float[] upper=h.clone();
        limit(h,1);limit(upper,-1);
        for(int i=0;i<h.length;i++)h[i]=(h[i]+upper[i])*.5f;
        for(int step:new int[]{1,n}){
            System.arraycopy(h,0,upper,0,h.length);
            for(int j=1;j<n-1;j++)for(int i=j*n+1;i<j*n+n-1;i++)
                h[i]=(2*upper[i]+upper[i-step]+upper[i+step])*.25f;
        }
        // A cut from a high outcrop must not drag the portal away from the
        // exact grade of a neighbouring road. Constrain the final, smoothed
        // field between walkable approach planes, on both sides of every seam.
        for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++){
            int u=x*STEP,v=z*STEP;
            double room=min(hypot(u,v)-10,hypot(u-gx,v-gz)-6);
            for(int d=0;d<4;d++)room=min(room,max(c.radius[d]-u*DX[d]-v*DZ[d]-3,
                    abs(u*DZ[d]-v*DX[d])-47));
            double base=max(66,c.plane(u,v)),allow=.109*max(0,room);
            int k=(x+r)+(z+r)*n;
            h[k]=(float)max(base-allow,min(base+allow,h[k]));
        }
    }
    private void limit(float[] a,int sign){
        for(int dir:new int[]{1,-1}){
            int dx=dir,dz=dir*n;
            for(int k=0;k<a.length;k++){
                int i=dir==1?k:a.length-1-k;
                double y=sign*a[i];
                if(k%n!=0)y=min(y,sign*a[i-dx]+RISE);
                if(k>=n)y=min(y,sign*a[i-dz]+RISE);
                a[i]=(float)(sign*y);
            }
        }
    }
    double surface(int x,int z){
        int a=x+r*STEP,b=z+r*STEP;
        if(a<0||b<0||a>=2*r*STEP||b>=2*r*STEP)return max(66,city.plane(x,z));
        int i=a/STEP+b/STEP*n;
        double u=(a%STEP)/(double)STEP,v=(b%STEP)/(double)STEP;
        return mix(mix(h[i],h[i+1],u),mix(h[i+n],h[i+n+1],u),v);
    }
}
