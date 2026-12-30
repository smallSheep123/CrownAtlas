package cn.crownatlas;

import static cn.crownatlas.PortGulls.*;
import static java.lang.Math.*;

/** A pair at a surveyed feeding ground, not a flock attached to the camera.
 * +u follows the shore, +v points from the cap of the post towards the sea. */
final class CoastGulls {
    static final int RANGE=96, DETAIL=48, REACH=130;
    record Bank(int id,int x,int y,int z,int ux,int uz,int vx,int vz){
        double x(Pose p){return x+.5+p.u*ux+p.v*vx;}
        double z(Pose p){return z+.5+p.u*uz+p.v*vz;}
        double heading(double yaw){
            double a=sin(yaw),b=cos(yaw);
            return atan2(ux*a+vx*b,uz*a+vz*b);
        }
        int hand(){return ux*vz-uz*vx;}
    }
    private static Bank[] grounds(){
        var banks=new java.util.ArrayList<Bank>();
        for(var h:HarbourPlan.ALL)if(h.id>=4){
            int u=h.tip(-1),v=h.end(-1);
            v+=MoleSection.at(h,-1,v).plinth();
            banks.add(new Bank(-h.id,h.x(u,v),67,h.z(u,v),h.ux,h.uz,h.vx,h.vz));
        }
        for(var s:SeaOutlook.sites()){
            boolean rock=s.form()==SeaOutlook.Form.ROOST;
            if(!rock&&s.form()!=SeaOutlook.Form.WEIR)continue;
            // The painter mirrors the *plan* before rotating the island.
            int hand=(s.id()&1)==0?1:-1,u=hand*(rock?4:3),v=rock?-3:-6;
            banks.add(new Bank(s.id(),s.wx(u,v),rock?70:67,s.wz(u,v),
                    s.wx(hand,0)-s.x(),s.wz(hand,0)-s.z(),s.wx(0,-1)-s.x(),s.wz(0,-1)-s.z()));
        }
        return banks.toArray(Bank[]::new);
    }
    static final Bank[] BANKS=grounds();
    static boolean outer(HarbourPlan h,int v){
        return h.id>=4&&v>=h.end(-1)-2;
    }
    static Bank near(double x,double z){
        if(abs(z)<11000)return null;
        for(var b:BANKS){
            double a=x-b.x-.5,c=z-b.z-.5;
            if(a*a+c*c>=REACH*REACH)continue;
            if(b.id<0&&(a*b.vx+c*b.vz)<-18)return null;
            return b;
        }
        return null;
    }
    static double fade(double distance){
        return smooth((RANGE-distance)/8)*smooth((distance-1.35)/1.25);
    }
    // Keep the whole wingspan out of the aiming cone, including the moving tips.
    static double guard(double distance,double forward){
        double off=sqrt(max(0,distance*distance-forward*forward));
        return smooth((off-1.02-.025*distance)/(.85+.025*distance));
    }
    static double pair(float rain,float thunder){
        return smooth((.66-rain)/.42)*smooth((.32-thunder)/.26);
    }
    static boolean roost(float rain,float thunder){return thunder>.06||rain>.52;}
    private record Key(int t,double u,double y,double v){}
    // High outside turn, flat run just over the water, one deliberate bill
    // dip, climb into the wind and a braking flare before the feet touch.
    private static final Key[] PATH={
            new Key(0,0,67,0),new Key(11,1.3,68.67,1.83),new Key(39,7.12,71.76,9.71),
            new Key(69,10.3,71.68,18.54),new Key(90,8.44,68.53,23.89),
            new Key(112,2.82,65.72,25.67),new Key(132,-4.96,64.44,24.16),
            new Key(151,-10.72,64.36,21.28),new Key(163,-12.22,63.79,19.89),
            new Key(175,-12.56,63.77,19.13),new Key(194,-12.88,63.77,18.31),
            new Key(207,-13,64.21,17.25),new Key(236,-13.5,68.38,10.56),
            new Key(263,-9.62,71.68,5.64),new Key(291,-3.95,70.22,3.44),
            new Key(306,-1.33,68.26,1.46),new Key(316,0,67,0)
    };
    private static final int END=PATH[PATH.length-1].t;
    private final Bank bank;
    private final Pose a=new Pose(),b=new Pose();
    private final int seed;
    private int phase,rest,cycle;
    private double cross,down,lee,turnBack=1;
    CoastGulls(Bank bank){
        this.bank=bank;seed=27*abs(bank.id);
        rest=41+seed%76;
    }
    boolean perched(){return rest>0;}
    void step(long time,float rain,float thunder,boolean startle){
        double bearing=StormWake.bearing(time),x=cos(bearing),z=sin(bearing);
        double strength=.76+1.08*rain;
        cross=strength*(bank.ux*x+bank.uz*z);
        down=strength*(bank.vx*x+bank.vz*z);
        lee=3.6*smooth(rain*1.7+thunder);
        boolean stay=roost(rain,thunder);
        if(rest>0){
            if(stay)return;
            if(startle)rest=min(14,rest);
            rest--;
            turnBack=max(turnBack-.08,smooth((rest-9)/31.));
        }else if(++phase==END){
            phase=0;
            turnBack=1;
            rest=116+floorMod(seed+79*cycle++,97);
        }
    }
    private void point(Pose p,int t){
        t=max(0,min(END,t));
        int i=0;
        while(PATH[i+1].t<t)i++;
        var l=PATH[max(0,i-1)];var m=PATH[i];var n=PATH[i+1];var r=PATH[min(PATH.length-1,i+2)];
        double span=n.t-m.t,f=(t-m.t)/span,dl=l==m?0:span/(n.t-l.t),dr=r==n?0:span/(r.t-m.t);
        double sea=smooth(min(t,END-t)/59.);
        p.u=curve(l.u,m.u,n.u,r.u,f,dl,dr)+cross*sea;
        p.v=curve(l.v,m.v,n.v,r.v,f,dl,dr)+(down-lee)*sea;
        p.y=max(63.764,curve(l.y,m.y,n.y,r.y,f,dl,dr)+(bank.y-67)*(1-sea));
    }
    void sample(Pose p,boolean high,long time){
        double clock=time+seed;
        double flight=1,rise,turn,water=0;
        if(high){
            double angle=clock*(2*PI/241);
            double s=sin(angle),c=cos(angle);
            // Shorter radius inside the two narrow southern harbour arms.
            double width=bank.id==-7||bank.id==-6?9.2:13.2;
            p.u=width*s+cross*2;
            p.v=17+8.3*c+down*2-lee;
            p.y=76.5+1.46*sin(angle*2+.2);
            p.yaw=atan2(width*c,-8.3*s);
            rise=.72*cos(angle*2+.2);
            turn=.2+.24*s*s;
        }else{
            point(p,phase);point(a,phase-2);point(b,phase+2);
            double dx=b.u-a.u,dz=b.v-a.v;
            p.yaw=atan2(dx,dz);
            if(perched()){
                double arrival=atan2(1.33,-1.46);
                p.yaw+=IEEEremainder(arrival-p.yaw,2*PI)*turnBack;
            }
            water=smooth((phase-151)/17.)*smooth((209-phase)/14.);
            p.y+=water*.016*sin(clock*.157);
            flight=smooth(min(phase,END-phase)/10.)*(1-water);
            rise=max(-1,min(1,(b.y-a.y)*1.6));
            turn=4.7*sin(atan2(b.u-p.u,b.v-p.v)-atan2(p.u-a.u,p.v-a.v));
        }
        p.pitch=flight*rise*.27;
        p.roll=-flight*max(-.54,min(.54,turn+.039*cross));
        p.spread=flight;
        p.row=flight*max(max(0,rise),smooth((sin(clock*.064)-(high?.55:.27))*2.3));
        p.wing=clock*(high?.71:.76);
        p.floatOnWater=water;
        p.head=(1-flight*.9)*(.32*sin(.089*clock)+.11*cos(.196*clock));
        p.peck=high?0:water*pow(max(0,cos((phase-181)*.175)),4);
    }
}
