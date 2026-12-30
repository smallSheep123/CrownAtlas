package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.SaltStreet.*;

/** Plain Java route checks. The live test also walks real blocks and stairs. */
public final class SaltStreetCheck {
    private static int sweeps;
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    private static void survey(double u,double v){
        int x=(int)floor(u+.5),z=(int)floor(v+.5);
        if(z>=150){
            boolean approach=abs(x)<=3&&z<=172;
            boolean cross=z>=167&&z<=171&&x>=-29&&x<=30;
            boolean arm=x>=-29&&x<=-24&&z>=166&&z<=175;
            boolean crane=x>=-25&&x<=-19&&z>=174&&z<=175;
            check(approach||cross||arm||crane,"water gap or boarding lane");
        }
        if(z>=137&&z<=143)for(int pan:new int[]{-49,-32,-16})
            check(abs(x-pan)>5,"walked through salt bed");
        check(z<176,"crane, tally or guest");
        sweeps++;
    }
    private static double walk(Job job){
        double dist=0;
        for(int i=1;i<=job.night();i++){
            int parent=job.parent(i);
            check(parent>=0&&parent<i,"cycle");
            var a=job.point(parent);var b=job.point(i);
            double d=hypot(a.u()-b.u(),a.v()-b.v());
            check(d>=1&&d<=12,"leg length");
            if(i!=job.night())dist+=d;
            check((b.v()<150?67:66)==b.y()&&abs(a.y()-b.y())<=1,"height");
            for(int j=0;j<=ceil(d*16);j++){
                double t=j/ceil(d*16);
                double x=a.u()*(1-t)+b.u()*t,z=a.v()*(1-t)+b.v()*t;
                for(double dx:new double[]{-.31,.31})for(double dz:new double[]{-.31,.31})
                    survey(x+dx,z+dz);
            }
            int r=i;while(r!=0)r=job.parent(r);
        }
        check(job.parent(job.night())==0,"night branch");
        return dist;
    }
    public static void main(String[] args){
        check(job(SALTER)==PAN&&job(FACTOR)==CRANE&&job("harbour/6")==null&&
                job("quayload/6")==null&&job("southwalk/0")==null,"identity collision");
        double dry=walk(PAN),trade=walk(CRANE);
        check(dry>27&&trade>78&&trade>dry*2.5,"short errands");
        boolean loaded=false;
        int lifts=0,drops=0;
        for(int cycle=0;cycle<20;cycle++){
            for(int i=PAN.awayPause();i>0;i--){
                boolean now=bundleAt(PAN.away(),i,loaded);
                if(now!=loaded){check(i==18&&now,"early pickup");lifts++;}
                loaded=now;
            }
            for(int i=PAN.homePause();i>0;i--){
                boolean now=bundleAt(0,i,loaded);
                if(now!=loaded){check(i==PAN.homePause()-16&&!now,"wrong drop");drops++;}
                loaded=now;
            }
        }
        check(!loaded&&lifts==20&&drops==20&&!bundleAt(0,PAN.homePause(),false),"phantom parcel");
        System.out.println("SaltStreetCheck day="+dry+"/"+trade+" samples="+sweeps+" handovers="+drops);
    }
}
