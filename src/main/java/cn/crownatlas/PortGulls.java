package cn.crownatlas;

import static java.lang.Math.*;

/** Client-side flight in the same local u,v frame as the two working
 * piers. Heights are feet above world zero. There are no game entities,
 * saved positions, random events, tickets or server-side ticks. */
final class PortGulls {
    private PortGulls(){}
    static final int COUNT=3;
    static final double RANGE=54;
    static final int WEST=0,FISHER=1,GLIDER=2;
    private record Key(int t,double u,double y,double v){}
    private static Key k(int t,double u,double y,double v){return new Key(t,u,y,v);}

    // Stay west of the square-rigger's yard and inboard of the moored cog.
    private static final Key[] WEST_LOOP={
        k(0,-24,67,192), k(10,-23.47,68.63,193.22), k(34,-21.64,71.45,200.62),
        k(75,-21.4,74.6,215.3), k(105,-22.9,75.4,225), k(131,-28.3,76.1,229),
        k(155,-31.1,75.7,224.6), k(181,-29.45,75.15,215.7), k(217,-26.5,72.9,204.1),
        k(240,-24.7,70.21,196.27), k(253,-24.27,68.11,192.9), k(263,-24,67,192)
    };
    // Drift briefly on the open water inside the T, away from both cranes.
    private static final Key[] INNER_LOOP={
        k(0,6,67,172), k(12,5.3,68.15,173.5), k(38,1.25,69.1,180.3),
        k(63,-.85,67.35,186.7), k(86,-.57,65.29,192.58), k(107,1.3,64.10,196.43),
        k(120,2.32,63.764,197.12), k(138,2.78,63.764,197.34), k(166,3.64,63.764,197.25),
        k(180,4.54,64.4,196.96), k(203,9.1,67.4,195.1), k(230,11.5,69.24,188.73),
        k(259,11.15,70.09,180.4), k(281,9.05,68.9,174.77), k(296,6.95,67.84,172.66),
        k(305,6,67,172)
    };
    static double smooth(double t){t=max(0,min(1,t));return t*t*(3-2*t);}
    static double light(long day,float rain,float thunder){
        double t=floorMod(day,24000);
        return smooth((t+100)/720)*smooth((12200-t)/1050)
                *smooth((.76-rain)/.63)*smooth((.38-thunder)/.34);
    }
    static double proximity(double distance){
        return smooth((RANGE-distance)/11)*smooth((distance-.68)/.9);
    }
    static int stride(double squared){return squared<18*18?1:squared<34*34?2:4;}
    static boolean inSails(double x,double z,double y){
        return abs(x)<8.15&&abs(z)<13.8&&y<87;
    }
    static double curve(double a,double b,double c,double d,double f,double slope1,double slope2){
        return b+(c-b)*f*f*(3-2*f)+f*(1-f)*((1-f)*slope1*(c-a)-f*slope2*(d-b));
    }

    static final class Pose {
        double u,y,v,yaw,pitch,roll,spread,row,head,peck,floatOnWater,wing;
        void between(Pose a,Pose b,double t){
            u=a.u+(b.u-a.u)*t;y=a.y+(b.y-a.y)*t;v=a.v+(b.v-a.v)*t;
            yaw=a.yaw+IEEEremainder(b.yaw-a.yaw,2*PI)*t;
            pitch=a.pitch+(b.pitch-a.pitch)*t;roll=a.roll+(b.roll-a.roll)*t;
            spread=a.spread+(b.spread-a.spread)*t;row=a.row+(b.row-a.row)*t;
            head=a.head+(b.head-a.head)*t;peck=a.peck+(b.peck-a.peck)*t;
            floatOnWater=a.floatOnWater+(b.floatOnWater-a.floatOnWater)*t;
            wing=a.wing+(b.wing-a.wing)*t;
        }
    }
    static final class Bird {
        final int id;
        private final Key[] keys;
        private final int duration,seed;
        private final Pose before=new Pose(),after=new Pose();
        private int t,rest,cycle;
        private double alarm,facing=1;
        Bird(int id,int port){
            this.id=id;seed=port*47+id*71;
            keys=id==WEST?WEST_LOOP:INNER_LOOP;
            duration=id==GLIDER?254:keys[keys.length-1].t;
            t=id==GLIDER?seed%duration:0;
            rest=id==GLIDER?0:id==WEST?178+seed%47:105+seed%53;
        }
        boolean perched(){return rest>0;}
        void step(boolean depart,boolean nearFeet){step(depart,nearFeet,false);}
        void step(boolean depart,boolean nearFeet,boolean stay){
            alarm+=max(-.012,min(.031,(depart?1:0)-alarm));
            if(perched()){
                if(stay)return;
                if(nearFeet||depart)rest=min(rest,10);
                rest--;
                facing=max(smooth((rest-75)/65.),facing-.1);
            }else if(++t>=duration){
                t=0;
                if(id!=GLIDER){rest=151+(seed+cycle++*83)%161;facing=1;}
            }
        }
        private void flight(Pose p,double time){
            if(id==GLIDER){
                double angle=time*(2*PI/duration);
                p.u=6.1+8.85*cos(angle)+alarm*4.3;
                p.v=212.25+13.4*sin(angle);
                p.y=74.5+1.73*sin(angle*2+.6)+alarm*4.1;
                return;
            }
            time=max(0,min(duration,time));
            int i=0;
            while(i+2<keys.length&&keys[i+1].t<time)i++;
            Key b=keys[i],c=keys[i+1],a=keys[max(0,i-1)],d=keys[min(i+2,keys.length-1)];
            double span=c.t-b.t,f=(time-b.t)/span;
            double r=i==0?0:span/(c.t-a.t),s=d==c?0:span/(d.t-b.t);
            p.u=curve(a.u,b.u,c.u,d.u,f,r,s);
            p.v=curve(a.v,b.v,c.v,d.v,f,r,s);
            p.y=max(63.764,curve(a.y,b.y,c.y,d.y,f,r,s));
            double lift=alarm*smooth(min(time,duration-time)/34);
            if(id==WEST){p.u-=lift*.95;p.y+=2.7*lift;}
            else {p.u+=lift*.85;p.y+=lift*3.2;}
        }
        void sample(Pose out,int clock){
            double elapsed=t;
            flight(out,elapsed);
            flight(before,elapsed-2);flight(after,elapsed+2);
            double du=after.u-before.u,dv=after.v-before.v;
            double angle=atan2(du,dv);
            if(perched()){
                // Turn on the bollard, between a landing and the next leap.
                double incoming=atan2(keys[keys.length-1].u-keys[keys.length-2].u,
                        keys[keys.length-1].v-keys[keys.length-2].v);
                angle+=IEEEremainder(incoming-angle,2*PI)*facing;
            }
            out.yaw=angle;
            double time=clock+seed;
            double drift=id==FISHER?smooth((t-98)/22.)*smooth((182-t)/16.)*(1-smooth(alarm*5)):0;
            double flight=id==GLIDER?1:smooth(min(t,duration-t)/10.)*(1-drift);
            double rise=max(0,min(1,(after.y-before.y)*1.75));
            out.floatOnWater=drift;
            out.y+=.016*drift*sin(.172*time);
            out.pitch=flight*max(-.36,min(.28,atan2(after.y-before.y,hypot(du,dv))*.52));
            double bank=sin(atan2(after.u-out.u,after.v-out.v)-atan2(out.u-before.u,out.v-before.v));
            out.roll=-flight*max(-.48,min(.48,bank*5));
            out.spread=flight;
            out.row=flight*max(max(rise,alarm),smooth((sin(time*.069)+.25)*1.4));
            out.wing=time*(.772+.031*id);
            out.head=(1-flight*.91)*(.51*sin(time*.075)+.16*sin(time*.153));
            out.peck=(1-flight)*(.2+.8*drift)*pow(max(0,cos((time+11)*.218)),5);
        }
    }
}
