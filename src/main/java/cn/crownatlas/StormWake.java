package cn.crownatlas;

import static java.lang.Math.*;

/** Presentation only. Metres relative to the real hull, +v toward the bow.
 * A short tape of actual poses allows the foam to follow a turn rather
 * than swinging a rigid triangle around the rudder. No game classes. */
final class StormWake {
    static final int NONE=0,LOW=1,FULL=2;
    static final int TEAL=0,FROTH=1,CREST=2,SPRAY=3,RAIN=4,SHEEN=5;
    static final double SURFACE=63+8./9;
    static final int MAX_QUADS=336;
    interface Ink {
        default void tile(int index){}
        void point(double x,double y,double z,int tone,double alpha);
    }
    private static final class Pose {
        double x,z,c,s;
        int water;
        double wx(double u,double v){return x+c*u-s*v;}
        double wz(double u,double v){return z+s*u+c*v;}
        void at(double x,double z,double yaw,int water){
            this.x=x;this.z=z;this.water=water;
            double a=toRadians(yaw);
            c=cos(a);s=sin(a);
        }
    }
    private final Pose[] trail=new Pose[32];
    private final Pose now=new Pose(),a=new Pose(),b=new Pose();
    private final double phase;
    private int head,samples,age,sign=1,still;
    private double oldDrive,drive,oldPath,path,oldRain,rain,storm,wet,cross,wind,turn,heading;
    private Wind air;
    static double bearing(double time){
        return .87+.57*sin(time*.00056)+.14*sin(time*.00385);
    }
    static double squall(double rain,double thunder){return unit(.57*rain+.43*thunder);}
    // One world breeze. Convert to metres per tick relative to the deck;
    // the ensign and rain lean with this, not with steering commands.
    record Wind(double port,double bow,double u,double v){
        static Wind at(double angle,double yaw,double speed,double storm){
            double relative=angle-toRadians(yaw),side=cos(relative),ahead=sin(relative);
            double strength=.14+.19*storm;
            return new Wind(side,ahead,strength*side,strength*ahead-speed);
        }
        float flag(float previous){
            // The mesh extends along -Z. Keep its bearing in a dead calm.
            return u*u+v*v<.001?previous:(float)toDegrees(atan2(-u,-v));
        }
    }
    private static double unit(double d){return max(0,min(1,d));}
    private static double ease(double d){d=unit(d);return d*d*(3-2*d);}
    private static double blend(double x,double y,double t){return x+(y-x)*t;}
    private static double wave(double x){return .5+.5*sin(x);}
    StormWake(int seed){
        phase=floorMod(seed,211);
        for(int i=0;i<trail.length;i++)trail[i]=new Pose();
    }
    int direction(){return sign;}
    double power(){return drive;}
    double wet(){return wet;}
    double bias(){return cross;}
    int count(){return samples;}
    void clear(){
        samples=age=still=0;
        drive=oldDrive=oldPath=path=wet=cross=turn=oldRain=rain=storm=0;
    }
    static double fade(double distance,double storm){
        return ease((48-14*storm-distance)/12);
    }
    static int part(int side,int index){return 1<<(index+(side<0?0:4));}
    static double half(double v){
        // WindshipRendererMesh.rib: the tar course at y=-3.12 uses
        // width/length .96, tapering toward a diagonal 12.5 m stem.
        return min(4.32,max(0,12-abs(v)));
    }
    void tick(double x,double z,double yaw,double speed,double breeze,boolean stop,
              double showers,double thunder,double skyAngle,int water){
        int dir=speed<-.01?-1:speed>.01?1:sign;
        double span=samples==0?0:hypot(x-trail[head].x,z-trail[head].z);
        double rotation=samples==0?0:IEEEremainder(yaw-heading,360);
        if(span>1.5||abs(rotation)>7){clear();span=rotation=0;}
        if(dir!=sign){
            // A short astern approach must never inherit a forward wake.
            samples=0;drive=oldDrive=oldPath=path=0;
        }
        sign=dir;heading=yaw;
        int n=(head+1)&31;
        Pose current=trail[n];
        current.at(x,z,yaw,water);
        head=n;samples=min(samples+1,trail.length);age++;
        still=span<.003?still+1:0;
        oldPath=path;path+=span;
        oldDrive=drive;
        double target=stop||still>2||water==0?0:unit((abs(speed)-.008)/.492);
        drive+=max(-.064,min(.067,target-drive));
        oldRain=rain;rain=unit(showers);
        wet=max(rain,wet-1./240);
        storm=squall(rain,thunder);
        // Vanilla has no wind vector. One slow harbour-wide gust direction
        // drives visual leeway only. Never change the authoritative course.
        air=Wind.at(skyAngle,yaw,speed,storm);
        double headwind=-sign*air.bow();
        turn=blend(turn,max(-1,min(1,rotation/1.8)),.18);
        cross=blend(cross,air.port()*(.25+.66*storm)+turn*.31,.2);
        wind=unit(.42*breeze+.36*storm+.18*headwind);
    }
    private void interpolate(Pose p,int delay,double t){
        Pose one=trail[(head-delay-1)&31],two=trail[(head-delay)&31];
        p.x=blend(one.x,two.x,t);p.z=blend(one.z,two.z,t);
        p.c=blend(one.c,two.c,t);p.s=blend(one.s,two.s,t);p.water=one.water&two.water;
    }
    private static void dot(Ink ink,Pose p,double u,double y,double v,int tone,double alpha){
        ink.point(p.wx(u,v),y,p.wz(u,v),tone,unit(alpha));
    }
    private static void strip(Ink ink,Pose one,double u,double v,double w,double up,
                              Pose two,double r,double s,double width,double rise,int tone,double alpha,int seed){
        if(alpha<.006)return;
        ink.tile((tone+1)*4+(seed&3));
        dot(ink,one,u,SURFACE+up,v,tone,alpha*.78);
        dot(ink,one,u+w,SURFACE+up,v,tone,alpha);
        dot(ink,two,r+width,SURFACE+rise,s,tone,alpha);
        dot(ink,two,r,SURFACE+rise,s,tone,alpha*.72);
    }

    void emit(Ink ink,int quality,double partial,double distance,double hullX,double hullZ,double hullYaw){
        if(quality==NONE||samples<2)return;
        double alpha=fade(distance,storm);
        if(alpha<=0)return;
        now.at(hullX,hullZ,hullYaw,trail[head].water);
        boolean detail=quality==FULL&&distance<27;
        double t=age-1+partial,clock=t+phase;
        double power=blend(oldDrive,drive,partial);
        if(power>.009){
            double flow=blend(oldPath,path,partial);
            for(int side=-1;side<=1;side+=2){
                double pressure=power*(1+side*cross*.23);
                if((now.water&part(side,0))!=0){
                    bow(ink,side,flow,clock,pressure,alpha,detail);
                    if(detail&&power>.16)spray(ink,side,clock,pressure,alpha);
                }
                if((now.water&part(side,1))!=0)wash(ink,side,flow,pressure,alpha,detail);
                if((now.water&part(side,2))!=0)trail(ink,side,flow,pressure,alpha,partial,detail);
            }
        }
        if(wet>.02&&distance<21)deck(ink,clock,alpha*ease((21-distance)/6),
                blend(oldRain,rain,partial),detail);
    }
    // Follow water rather than the planks. As each cell advances one slot
    // its seed follows it. End cells fade before wrapping to the bow.
    private void bow(Ink ink,int side,double flow,double clock,double p,double alpha,boolean detail){
        int count=detail?11:6;
        double step=6.55/count,offset=flow*.48/step;
        int slots=(int)floor(offset);
        for(int i=0;i<count;i++){
            int seed=i-slots+side*13;
            double v=12.62-(i+offset-slots)*step;
            double lift=wave(seed*4.17+side*1.1+clock*.07);
            double crest=ease((12.61-v)/1.31)*ease((v-6.04)/2.2);
            double reach=step*(.78+.39*wave(seed*4.31));
            double h=min(12.21,v+reach*.72),k=v-reach;
            double u=half(h),r=half(k);
            double high=.039+p*crest*(.105+.092*lift+.067*wind);
            double strength=alpha*min(1,p*1.69)*sqrt(crest)*(.65+.35*lift);
            double width=.49+p*(.39+crest*(.52+.36*wind));
            strip(ink,now,side*(u-.08),sign*h,side*width,.018,
                    now,side*(r+.16),sign*k,side*width,.022,TEAL,strength*.69,seed);
            strip(ink,now,side*(u-.22),sign*h,side*(width*.79),high,
                    now,side*(r-.08),sign*k,side*(width*.86),high*.74,
                    CREST,strength*(.92+.16*storm),seed+2);
            if(detail){
                double out=width*(.23+.48*lift);
                strip(ink,now,side*(u+out),sign*h,side*.47,.085,
                        now,side*(r+out+.28),sign*k,side*.76,.044,
                        FROTH,strength*(.75+.15*storm),seed+1);
            }
        }
    }
    private void wash(Ink ink,int side,double flow,double p,double alpha,boolean detail){
        int count=detail?15:8;
        double step=16./count,offset=(flow*.85+side*1.18)/step;
        int slots=(int)floor(offset);
        for(int i=0;i<count;i++){
            int seed=i-slots+side*7;
            double v=7.9-(i+offset-slots)*step;
            double pulse=wave(seed*2.73+.56*sin(v*1.57)+side*2.1);
            double vanish=ease((v+8.1)/1.65)*ease((7.9-v)/1.48);
            double value=alpha*min(1,p*1.68)*vanish;
            double reach=step*(.59+.32*wave(seed*3.7));
            double u=4.11+.23*p*pulse;
            double width=.43+p*(.39+.63*pulse+.19*storm);
            strip(ink,now,side*(u-.15),sign*(v+reach*1.18),side*width,.018,
                    now,side*u,sign*(v-reach),side*width,.016,TEAL,value*(.22+.28*pulse),seed);
            strip(ink,now,side*u,sign*(v+reach),side*(width*.67),.052,
                    now,side*(u+.19),sign*(v-reach),side*(width*.87),.036,
                    FROTH,value*(.39+.39*pulse+.13*storm),seed+1);
            if(detail){
                double gap=u+width*(.33+.36*wave(seed*1.42));
                strip(ink,now,side*gap,sign*(v+.37),side*.39,.063,
                        now,side*(gap+.22),sign*(v-.81),side*.28,.045,
                        CREST,value*ease((pulse-.12)*1.89)*(.54+.17*storm),seed);
            }
        }
    }

    private void trail(Ink ink,int side,double flow,double p,double alpha,double partial,boolean detail){
        int n=detail?2:4;
        int end=min(samples-2,26);
        for(int i=0;i+n<=end;i+=n){
            int bit=part(side,i>12?3:2);
            interpolate(a,i,partial);interpolate(b,i+n,partial);
            if((a.water&b.water&bit)==0||hypot(a.x-b.x,a.z-b.z)<.015)continue;
            int seed=i/n+side*11;
            // Dispersing foam over a darker disturbed lane. The tips of the
            // two streaks are broken up, leaving a darker gap below the rudder.
            double pulse=wave(flow*1.57-i*.76+side*1.85);
            double shift=.074+.049*p+.013*cross*side-.033*abs(turn);
            double u=.33+i*shift+.27*pulse,r=u+n*shift+.13*sin(i*.86);
            double width=.62+p*(.69+.44*pulse+.38*storm);
            double fade=alpha*min(1,p*1.69)*ease((26.9-i-.5*n)/15.);
            double front=-sign*11.24,back=-sign*12.06;
            strip(ink,a,side*.02,front,side*(u+width*.85),.018,
                    b,side*.02,back,side*(r+width*.91),.019,TEAL,fade*.65,seed);
            strip(ink,a,side*u,front,side*width,.041,
                    b,side*r,back,side*width,.03,FROTH,fade*(.65+.31*pulse),seed+2);
            strip(ink,a,side*(u+width*.27),front,side*(width*.5),.059,
                    b,side*(r+width*.52),back,side*(width*.64),.045,
                    CREST,fade*(.43+.51*pulse+.15*storm),seed+1);
            if(detail){
                double mist=wave(flow*1.36-i*.61+side*2.13);
                strip(ink,a,side*(u*.41),-sign*11.68,side*(u*.44+.54),.042,
                        b,side*(r*.39),-sign*12.08,side*(r*.45+.53),.034,
                        FROTH,fade*(.24+.58*mist),seed);
            }
        }
    }

    private void spray(Ink ink,int side,double clock,double p,double alpha){
        // Short staggered ballistic chips outside the hull. Even in a gale
        // the top stays well below the rail, never at the helmsman's face.
        for(int i=0;i<7;i++){
            double cycle=clock+side*4.25+i*6.19;
            double life=13+(i%3)*2,beat=floor(cycle/life),t=cycle/life-beat;
            double seed=sin(beat*2.8+i*1.69+side);
            double v=11.15-i*.45+seed*.18;
            double push=(.47+1.05*t)*p+side*cross*t*.28;
            double z=sign*(v-t*(1.2+2.63*p));
            double x=side*(half(z)+.21+.83*push);
            double y=SURFACE+.075+4*t*(1-t)*(.14+p*(.44+.29*wind+.09*seed));
            double w=.047+.043*p,d=.064+.11*p;
            double value=alpha*ease((p-.12)*1.47)*(.42+.14*wind)*ease(t*5)*ease((1-t)*4);
            dot(ink,now,x-w,y,z,SPRAY,value);
            dot(ink,now,x+w,y,z,SPRAY,value);
            dot(ink,now,x+w,y+d,z+sign*.09,SPRAY,value*.75);
            dot(ink,now,x-w,y+d,z+sign*.09,SPRAY,value*.75);
            dot(ink,now,x,y,z-w,SPRAY,value);
            dot(ink,now,x,y,z+w,SPRAY,value);
            dot(ink,now,x+side*.055,y+d,z+w,SPRAY,value*.61);
            dot(ink,now,x+side*.055,y+d,z-w,SPRAY,value*.61);
        }
    }
    private void deck(Ink ink,double clock,double alpha,double rain,boolean detail){
        // Leave hatches, brass marks, the storm wheel and the central
        // footpath bare. These small glints sit on the deck's exact plane.
        for(int side=-1;side<=1;side+=2){
            for(int i=0;i<7;i++){
                double u=side*(2.04+(i*11%7)*.278);
                double v=i<2?-7.4+i*1.13:1.84+(i-2)*1.13;
                double w=side*(.42+.19*wave(i*3.3)),d=.048+.044*wave(i*1.71);
                double opacity=alpha*wet*(.085+.046*wave(i*.91+clock*.042));
                dot(ink,now,u,67,v,SHEEN,opacity);
                dot(ink,now,u+w,67,v,SHEEN,opacity);
                dot(ink,now,u+w,67,v+d,SHEEN,opacity);
                dot(ink,now,u,67,v+d,SHEEN,opacity);
                if(!detail||rain<.2)continue;
                double cycle=clock+i*5.65+side*7.51;
                double period=22+i%3*4,beat=floor(cycle/period),t=cycle/period-beat;
                if(t>.235)continue;
                double x=u+side*.27,z=v+.20+.20*sin(beat*1.43+i);
                double strength=alpha*rain*sin(t*PI/.235);
                for(int j=-1;j<=1;j+=2){
                    double raised=.034+4*t*(.235-t)*1.23;
                    double r=x+j*t*.4;
                    dot(ink,now,r-.025,67.004,z,RAIN,strength*.21);
                    dot(ink,now,r+.025,67.004,z,RAIN,strength*.21);
                    double top=r+j*.026+.11*air.u(),tip=z+.11*air.v();
                    dot(ink,now,top+.023,67+raised,tip,RAIN,strength*.37);
                    dot(ink,now,top-.023,67+raised,tip,RAIN,strength*.37);
                }
            }
        }
    }
}
