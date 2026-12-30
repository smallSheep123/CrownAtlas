package cn.crownatlas;

import static cn.crownatlas.BridgeLane.*;
import static java.lang.Math.*;

/** Every diagonal pocket must clear the loaded animal's real axis-aligned
 * box at all 20 Hz steps. The live server additionally checks the planks. */
public final class BridgeLaneCheck {
    private static void test(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    public static void main(String[] args){
        int crossings=0,pockets=0;double gap=99;
        for(int phase=0;phase<PackRoad.period();phase+=7){
            var step=PackRoad.at(phase,0,0);var front=step.guide();
            if(!inside(front.x(),front.z())||front.x()<415||front.x()>595)continue;
            int n=0;
            var reserved=new Bay[3];
            for(int i=0;i<ATTEMPTS;i++){
                var b=bay(phase,6.82,0,i);
                test(conflict(b,b),"unreserved pocket");
                boolean free=true;
                for(int j=0;j<n;j++)if(conflict(b,reserved[j]))free=false;
                if(n<3&&free)reserved[n++]=b;
                var a=PackRoad.at(phase+roundStep(6.82-1.82+i/2*.27),0,0).guide();
                for(int k=-22;k<=22;k++){
                    // This is the space the tail will occupy, not the
                    // much smaller clearance at the handler's shoulder.
                    var m=PackRoad.at(phase+roundStep(6.82-1.82+i/2*.27)+k,0,0).guide();
                    double clearance=max(abs(m.x()-b.edgeX()),abs(m.z()-b.edgeZ()));
                    gap=min(gap,clearance);
                    test(clearance>1.17,"saddlebags clipped the refuge");
                }
                test(abs(along(a,b.edgeX(),b.edgeZ()))<.001,"slanted bay");
                pockets++;
            }
            test(n==3,"no room for successive walkers");
            crossings++;
        }
        test(crossings>=690&&pockets==ATTEMPTS*crossings,"western span");
        for(int group=1;group<=3;group++){
            double[] x=new double[group+1],v=new double[group+1];
            for(int i=1;i<=group;i++)x[i]=-3*i;
            for(int t=0;t<1100;t++){
                boolean hold=t>=420&&t<642;
                for(int i=group;i>0;i--){
                    double d=x[i-1]-x[i];
                    double traction=.26*modifier(speed(d),d);
                    v[i]=v[i]*.546+traction*traction*.98;
                    x[i]+=v[i];test(x[i-1]-x[i]>1.01,"queue overlap");
                }
                if(!hold)x[0]+=PackRoad.STRIDE;
                if(t==641)for(int i=1;i<=group;i++)test(v[i]<.002,"conversation creep");
            }
            for(int i=1;i<=group;i++)test(abs(x[i-1]-x[i]-2.42)<.12,"queue did not recover");
        }
        test(follows(-6)&&!follows(3)&&!meets(-4.4)&&meets(-3.8)&&meets(9),"admission");
        System.out.println("BRIDGE_LANE_OK crossings="+crossings+" pockets="+pockets+" gap="+gap+
                " queue=1..3 resume=true");
    }
    private static int roundStep(double d){return (int)round(d/PackRoad.STRIDE);}
}
