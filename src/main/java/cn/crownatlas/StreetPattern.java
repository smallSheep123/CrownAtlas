package cn.crownatlas;

import static cn.crownatlas.Routes.*;
import static cn.crownatlas.Routes.E;
import static java.lang.Math.*;

/** Survey four gate streets against the pre-settlement ground, then set out
 * neighbourhoods from the public courts. All coordinates are local blocks.
 * The resulting lanes are rasterised once, before frontage allocation. */
final class StreetPattern {
    private final CityPlan c;
    private final byte[][] shifts;
    private final CityStreets plan;
    StreetPattern(CityStreets grid){
        plan=grid;c=grid.city;
        shifts=new byte[4][c.limit+1];
        for(int d=0;d<4;d++)survey(d);
    }
    int offset(int d,int at){return at<0||at>c.limit?0:shifts[d][at];}
    private void survey(int d){
        // The one centre line kept square to the water is a working pier.
        if(Tidewater.city(c.t.x(),c.t.z())!=null&&d==c.market)return;
        int a=65,b=c.radius[d]-17;
        var p=c.estate.entry;
        int u=c.rx(72+p.u(),-p.v()),v=c.rz(72+p.u(),-p.v());
        if(abs(u*DZ[d]-v*DX[d])<=5)a=max(a,u*DX[d]+v*DZ[d]+7);
        int span=b-a;
        if(span<=1)return;
        // Compare the cost of both flanks against the original slopes at the
        // actual wall and on the approach. The palace flank is off limits.
        int best=0;
        double low=Double.POSITIVE_INFINITY;
        int capacity=min(40,max(1,(int)(span*.74)));
        for(int side:new int[]{-1,1}){
            if(d==c.turn&&side<0||d==((c.turn+3)&3)&&side>0)continue;
            int q=side<0?d:(d+1)&3;
            int near=abs(court(q,(d&1)==0)),across=abs(court(q,(d&1)!=0));
            int maxShift=min(capacity,near+29>=a?max(8,across-25):40);
            int lower=min(14,maxShift);
            for(int k=lower;k<=maxShift;k++){
                int offset=k*side;
                double cost=.25*abs(k-(20+Relief.hash(137+c.t.id(),d,side)%22));
                for(int j=b-10;j<=c.limit+18;j+=9){
                    int x=j*DX[d]-offset*DZ[d],z=j*DZ[d]+offset*DX[d];
                    cost+=abs(c.raw(x,z)-c.plane(x,z))*.18;
                }
                if(cost<low){low=cost;best=offset;}
            }
        }
        // Shape the lead-in with an eased bend and a small local course
        // correction. Clamp between forward/backward unit-slope envelopes.
        for(int j=1;j<=span;j++){
            double t=(double)j/span;
            double curve=switch(c.style){
                case RED -> min(1,t*1.38);
                case RIVER -> Relief.fade(t)+.13*sin(2*PI*t);
                case FIR -> .5-.5*cos(PI*t);
                case IRON -> min(1,max(0,(t-.15)*1.52));
                case FROST -> t+.13*sin(PI*t);
                case BAY -> Relief.fade(t*.87)/Relief.fade(.87);
                case SAND -> t+.10*sin(3*PI*t);
                case MAPLE -> t+.16*sin(2*PI*t);
                case GRAIN -> t;
            };
            int ideal=(int)round(abs(best)*curve);
            int previous=abs(shifts[d][a+j-1]);
            int k=max(max(previous-1,abs(best)-span+j),min(abs(best),min(ideal,previous+1)));
            shifts[d][a+j]=(byte)(best<0?-k:k);
        }
        java.util.Arrays.fill(shifts[d],b,c.limit+1,(byte)best);
    }

    // Survey the three yards at different distances along the contour.
    int court(int q,boolean x){
        int sign=x?CityPlan.sx(q):CityPlan.sz(q);
        int dim=c.radius[x?(sign>0?E:W):(sign>0?S:N)];
        double grade=abs(x?c.gx:c.gz);
        double bias=switch(c.style){
            case RED -> x?.59:.39;
            case RIVER -> x?.38:.66;
            case FIR -> .53;
            case IRON -> x?.64:.46;
            case FROST -> x?.58:.44;
            case BAY -> x?.36:.62;
            case SAND -> .44;
            case MAPLE -> x?.60:.50;
            case GRAIN -> .58;
        };
        int variation=SettlementPlan.mix(c.t.id(),q,x?17:43)%23-11;
        int target=(int)round(dim*(bias-grade*1.35))+variation;
        return sign*max(53,min(dim-40,target));
    }
    private int sx,sz;
    private boolean swap;
    private void line(int width,int type,int... path){
        for(int k=2;k<path.length;k+=2){
            int u=path[k-2],v=path[k-1],dx=path[k]-u,dz=path[k+1]-v;
            int len=max(1,max(abs(dx),abs(dz)));
            for(int j=0;j<=len;j++){
                int x=u+(int)round((double)dx*j/len),z=v+(int)round((double)dz*j/len);
                plan.paint(sx*(swap?z:x),sz*(swap?x:z),width,type);
            }
        }
    }
    void lanes(CityStreets.Court yard){
        int q=yard.turn();
        sx=CityPlan.sx(q);sz=CityPlan.sz(q);
        int a=c.radius[sx>0?E:W]-23,b=c.radius[sz>0?S:N]-23;
        // Rotate the long run to follow a contour, or the waterfront.
        swap=switch(c.style){
            case BAY,RIVER -> (c.market&1)==0;
            case GRAIN -> Tidewater.city(c.t.x(),c.t.z())!=null||a<b;
            default -> abs(c.gx)>abs(c.gz);
        };
        int w=swap?b:a,h=swap?a:b;
        int x=abs(swap?yard.z():yard.x()),z=abs(swap?yard.x():yard.z());
        int l=x-18,r=x+18,n=z-18,s=z+18;
        int far=w-12,deep=h-12;
        int ox=min(far,r+26),oz=min(deep,s+28);
        int cut=c.cut[q];
        int bx=w-cut/2-6,bz=h-cut/2-6;
        switch(c.style){
            case RED -> { // stepped switchbacks, lookouts on the uphill bends
                line(2,2,0,n,r,n,r,s,l,s,l,0);
                line(2,1,r,0,r,n,ox,n+13,ox,s+8,bx,bz,l,oz,0,oz);
                line(1,1,l,s,l,deep);
                if(w>140)line(1,1,far,0,far,n,ox,n+13);
            }
            case RIVER -> { // paired quay streets joined by short cross-passages
                line(2,2,l,0,l,deep);
                line(2,2,r,0,r,oz,l,oz);
                line(1,1,0,n,w,n);line(1,1,0,s,w,s);
                if(far>r+25)line(1,1,far,0,far,n,ox,s,ox,oz);
            }
            case FIR -> { // cloister rings around a grove, intersected by radial walks
                for(int j=0;j<(c.capital()?2:1);j++){
                    int ru=22+30*j,rv=25+26*j;
                    for(int k=0;k<48;k++){
                        double v0=k*PI/24,v1=(k+1)*PI/24;
                        line(j==0?2:1,1,
                            max(0,x+(int)round(ru*cos(v0))),max(0,z+(int)round(rv*sin(v0))),
                            max(0,x+(int)round(ru*cos(v1))),max(0,z+(int)round(rv*sin(v1))));
                    }
                }
                line(1,2,0,z,x-22,z);line(2,1,x,z-24,x,0);
                line(1,1,x+21,z,bx,bz);line(1,1,x,s,x,deep);
            }
            case IRON -> { // staggered industrial blocks, broad haulage lane
                line(3,2,0,n,far,n,far,0);
                line(2,2,l,0,l,s,r,s,r,n);
                line(1,1,0,oz,min(ox,bx),oz,min(ox,bx),s,far,s);
                line(1,1,r,0,r,n);line(1,1,l,s,l,deep);
            }
            case FROST -> { // sheltered crofts leeward of a single bent high street
                line(2,2,0,s,x,s,r,s+8,ox,s+8,ox,n,r,n,r,0);
                line(1,1,l,0,l,s,0,oz);
                line(1,1,l,n,l-18,n,l-18,n+16);
                line(1,1,x,s,x,deep,min(bx,x+22),deep);
                line(1,1,ox,n,w,n-13);
            }
            case BAY -> { // short rows of stairs from the warehouses to the quay
                line(2,2,0,s,ox,s,far,max(15,n-7),far,0);
                line(2,1,0,n,r,n,r,s);
                for(int j=0;j<=w-20;j+=32){
                    int k=j<r&&j>l?l:j;
                    if(k<20)continue;
                    line(1,1,k,0,k,k<=r?n:n-6);
                    if(k<bx)line(1,1,k,s,k+6,min(deep,h-max(0,cut-w+k)));
                }
            }
            case SAND -> { // inward-facing caravan courts, covered elbows
                line(1,2,l,0,l,n,r,n,r,s,l,s,l,n);
                line(1,2,0,s-9,l-12,s-9,l-12,s,l,s);
                line(1,1,r,n,ox,n,ox,n+13,far,n+13,far,16,far-12,16,far-12,0);
                line(1,1,x,s,x,oz,x-18,oz,x-18,deep,0,deep);
                if(c.capital())line(1,1,r,s,ox,s,ox,bz,bx,bz,bx,oz,x,oz);
            }
            case MAPLE -> { // wandering garden paths with offset entrances
                line(2,2,0,n,l,n,l,s,x,s,x+13,s+13,x+33,s+13,ox,z,r,z,r,0);
                line(1,1,l,0,l-9,n/2,l,n);
                line(1,1,0,oz,l,oz,x,s,x,deep);
                line(1,1,ox,z,far,n,far-5,0);
                if(c.capital())line(1,1,ox,z,bx,bz,x,deep);
            }
            case GRAIN -> { // wide cart loop encircling a tithe and threshing yard
                line(3,2,l,0,l,s,r,s,r,n,0,n);
                line(2,1,0,oz,x,oz,ox,s,ox,0);
                line(1,1,x,oz,x,deep);
                line(1,1,r,n,w,n);
            }
        }
    }
}
