package cn.crownatlas;

import static java.lang.Math.*;

/** Moulded sections of the open cutter. The mesh and deck both use these
 * stations. Coordinates are metres, with positive v pointing forwards. */
final class EscortLines {
    static final double[] V={-3.82,-3.25,-2,-.4,1.5,2.9,3.6,3.94};
    static final double[] W={.68,1.06,1.31,1.35,1.30,.98,.56,.04};
    static final int STRIPS=19;
    static final double MAST=-1.37,FLAG=5.18,BOUND=.25;
    private final double[] x=new double[V.length*2],z=new double[x.length];
    double low,high;
    void orient(ShipFrame f){
        for(int i=0;i<V.length;i++)for(int side=-1;side<=1;side+=2){
            int j=side<0?i:x.length-1-i;
            x[j]=f.wx(W[i]*side,V[i]);z[j]=f.wz(W[i]*side,V[i]);
        }
    }
    boolean strip(double centre){
        low=Double.POSITIVE_INFINITY;high=Double.NEGATIVE_INFINITY;
        for(int i=0,j=x.length-1;i<x.length;j=i++){
            double a=z[i]-centre,b=z[j]-centre;
            if(min(a,b)>BOUND||max(a,b)<-BOUND)continue;
            double l=0,r=1;
            if(abs(a-b)>1e-10){
                double p=(-BOUND-a)/(b-a),q=(BOUND-a)/(b-a);
                l=max(l,min(p,q));r=min(r,max(p,q));
            }
            if(l>r)continue;
            double s=x[i]+l*(x[j]-x[i]),t=x[i]+r*(x[j]-x[i]);
            low=min(low,min(s,t));high=max(high,max(s,t));
        }
        return high>low;
    }
}
