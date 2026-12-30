package cn.crownatlas;

import static cn.crownatlas.StormWake.*;
import static java.lang.Math.*;

/** Project the actual pairs of splash quads back to ship-local coordinates.
 * Check against world wind minus ship velocity, including at anchor. */
final class DeckWindCheck implements Ink {
    int vertices,impacts,peak;
    double s,c,x,z,u,v;
    static void check(boolean ok){if(!ok)throw new AssertionError("deck wind");}
    public void point(double wx,double y,double wz,int tone,double alpha){
        if(tone!=RAIN)return;
        double i=(wx-x)*c+(wz-z)*s,j=(wz-z)*c-(wx-x)*s;
        check(y>=67&&y<=67.11&&abs(i)>=2&&abs(i)<4.42&&abs(j)<7.5);
        double sign=(vertices&2)==0?-.25:.25;
        u+=sign*i;v+=sign*j;vertices++;
    }
    void run(){
        check(Wind.at(PI/2,0,.33,1).flag(67)==67);
        int frames=0;
        for(int yaw=-180;yaw<180;yaw+=15)for(double speed:new double[]{-.5,-.12,0,.12,.5})
        for(double rain:new double[]{.25,1}){
            var wake=new StormWake(11);
            c=cos(toRadians(yaw));s=sin(toRadians(yaw));
            x=1248.52;z=3437.88;
            for(int tick=0;tick<64;tick++){
                double angle=bearing(6000+tick),flow=.14+.19*rain;
                x-=s*speed;z+=c*speed;
                wake.tick(x,z,yaw,speed,1,speed==0,rain,rain,angle,255);
                double a=flow*cos(angle),b=flow*sin(angle);
                double side=c*a+s*b,ahead=c*b-s*a-speed;
                double flag=toRadians(Wind.at(angle,yaw,speed,squall(rain,rain)).flag(0));
                if(hypot(side,ahead)>.032)
                    check((-sin(flag)*side-cos(flag)*ahead)/hypot(side,ahead)>.99999);
                u=v=0;vertices=0;
                wake.emit(this,FULL,1,3,x,z,yaw);
                check(vertices%8==0);
                if(vertices>0){
                    int n=vertices/8;
                    check(abs(u/n-side*.11)<1e-8&&abs(v/n-ahead*.11)<1e-8);
                    impacts+=n;peak=max(peak,n);
                }
                frames++;
            }
        }
        check(impacts>10000);
        System.out.printf("DeckWindCheck frames=%d paired impacts=%d peak=%d%n",frames,impacts,peak);
    }
    public static void main(String[] args){new DeckWindCheck().run();}
}
