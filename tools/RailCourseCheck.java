package cn.crownatlas;

import static cn.crownatlas.HookCast.*;
import static java.lang.Math.*;

/** Plain JDK 17. Uses HookCast, ShipWatch, WatchDeck, HelmShape and
 * ShipFrame directly. The moving-parts bounds below mirror DeckParts.
 * Only a full 288 tick beam is evaluated. A shorter sortie may leave early. */
public final class RailCourseCheck {
    private static final double EYE=1.62, TRACK=2.62, BOW=7.80, LEAD=.50;
    private static final int AIM=5;
    private static int ticks,runs,angles,late,early,lagMiss,shortest=WINDOW,whenLanded=WINDOW;
    private static double clearance=10,crewRoom=10,range,rayMargin=1;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static final class Legs {
        double u=-1.7,z=BOW,du,dz;
        boolean step(double a,double b,double speed){
            double dist=hypot(a-u,b-z);
            boolean go=dist>=.34;
            // Ground drag .91 * .6. Velocity converges to the requested
            // walking speed. Coasting after releasing forward is included.
            double gain=go?speed*(1-.546)/dist:0;
            du=.546*du+(a-u)*gain;dz=.546*dz+(b-z)*gain;
            u+=du;z+=dz;
            return !go;
        }
    }
    private static double separation(ShipFrame frame,double u,double z,double w,double h){
        double c=frame.c(),s=frame.s();
        return max(abs(c*u-s*z)-abs(c)*w-abs(s)*h-.30,abs(s*u+c*z)-abs(s)*w-abs(c)*h-.30);
    }
    private static void fit(ShipFrame f,double u,double z,int side,ShipWatch crew,int mask){
        // WATCH has no regular freight. A guard can take one personal parcel.
        double gap=separation(f,u,z-5,.34,.34);
        if(mask!=0)gap=min(gap,separation(f,u-ShipFrame.parcelX(0),z-ShipFrame.parcelZ(0),
                ShipFrame.PARCEL_U,ShipFrame.PARCEL_V));
        gap=min(gap,separation(f,u,z+5,.34,.34));
        var wheel=HelmShape.WHEEL;var post=HelmShape.POST;
        gap=min(gap,separation(f,u,z-wheel.v(),wheel.halfWidth(),wheel.halfDepth()));
        gap=min(gap,separation(f,u,z-post.v(),post.halfWidth(),post.halfDepth()));
        for(int k=-1;k<=1;k+=2){
            for(int i=-8;i<=8;i++)gap=min(gap,separation(f,u-k*4.38,z-i,.12,.505));
            for(int i=9;i<=12;i++)for(int end=-1;end<=1;end+=2)
                gap=min(gap,separation(f,u-k*(12.38-i),z-end*i,.18,.51));
            gap=min(gap,separation(f,u,z-k*12.39,.50,.11));
        }
        clearance=min(gap,clearance);
        if(gap<0||!f.covers(f.wx(u,z),f.wz(u,z),0))
            throw new AssertionError("collision side="+side+" local="+u+","+z+" gap="+gap);
        for(int i=0;i<4;i++){
            var npc=crew.hand(i);
            double room=hypot(npc.u()-u,npc.v()-z);
            crewRoom=min(crewRoom,room);
            if(room<.849)throw new AssertionError("crew "+i+" side="+side+" local="+u+","+z+
                    " feet="+npc.u()+","+npc.v()+" room="+room);
        }
    }
    private static void sight(ShipFrame[] track,int now,int lag,int side,int zone,double a,double b){
        var frame=track[now-lag];
        double x=frame.wx(a,b),z=frame.wz(a,b),dy=Y-EYE;
        var ship=track[now];
        double dx=ship.wx(side*U,v(zone))-x,dz=ship.wz(side*U,v(zone))-z;
        double reach=sqrt(dx*dx+dy*dy+dz*dz);
        range=max(range,reach);
        check(reach<3.5,"outside server reach");
        double hx=frame.wx(side*U,v(zone))-x,hz=frame.wz(side*U,v(zone))-z;
        double yaw=atan2(-hx,hz),pitch=atan2(-dy,hypot(hx,hz));
        // Sample a 24 degree diameter cone about the actual visible hook.
        for(int r=0;r<=12;r+=6)for(int polar=0;polar<360;polar+=30){
            double y=yaw+toRadians(r)*cos(toRadians(polar));
            double p=pitch+toRadians(r)*sin(toRadians(polar));
            double lx=-sin(y)*cos(p),ly=-sin(p),lz=cos(y)*cos(p);
            check(reachable(hx,dy,hz,lx,ly,lz),"client rejected visible line");
            if(!reachable(dx,dy,dz,lx,ly,lz))lagMiss++;
            boolean ok=false;
            for(int age=0;age<=3;age++){
                var old=track[now-age];
                if(reachable(old.wx(side*U,v(zone))-x,dy,old.wz(side*U,v(zone))-z,lx,ly,lz)){ok=true;break;}
            }
            check(ok,"server rejected visible line");
            double dot=hx*lx+dy*ly+hz*lz;
            rayMargin=min(rayMargin,.76-sqrt(max(0,hx*hx+dy*dy+hz*hz-dot*dot)));
            angles++;
        }
    }
    // One full pass at 0.5 m/tick. Optional real-route fixture supplies the
    // same time-ordered frames as Windship.previous(). Nothing writes a world.
    static int run(ShipFrame[] track,int side,int lag,double speed,int signal,int response,boolean required,
                   int port,boolean storm){
        return run(track,side,lag,speed,signal,response,required,port,storm,0);
    }
    private static int run(ShipFrame[] track,int side,int lag,double speed,int signal,int response,boolean required,
                           int port,boolean storm,int mask){
        var legs=new Legs();
        var cast=new HookCast();
        var crew=new ShipWatch();
        crew.parcels(mask);
        int ready=0,latest=0,arrival=0;
        boolean crossed=false,parked=false;
        for(int t=-550;t<=288;t++){
            double u=legs.u,z=legs.z-.5*lag;
            if(t>0){
                var current=track[t+3];var old=track[t+3-lag];
                double x=old.wx(legs.u,legs.z),y=old.wz(legs.u,legs.z);
                u=current.u(x,y);z=current.v(x,y);
            }
            crew.clearVisitors();crew.avoid(u,z);crew.flank(t>=-249?side:0);
            crew.tick(true,false,false,t>=-249,storm,storm,port,2,455+.5*t,14000);
            if(t<=0)continue;
            int slot=(t-1)/PERIOD;
            if(slot>2)break;
            cast.tick(z);
            int age=cast.age();
            if(age==1){ready=0;arrival=0;parked=false;}
            check(cast.zone()==slot,"unexpected cast order");
            if(age>=signal+lag+response&&(cast.paid()&(1<<slot))==0){
                if(!crossed){
                    crossed=legs.step(side*TRACK,BOW,speed);
                }else{
                    parked|=legs.step(side*TRACK,v(slot)+LEAD,speed);
                    if(parked&&++ready>=AIM&&age>=LAND+lag&&arrival==0)arrival=age+lag;
                }
                if(age==arrival&&cast.hanging()){
                    for(double extra:new double[]{-.25,0,.25})for(double drift:new double[]{-.20,0,.20})
                        sight(track,t+3,lag,side,slot,legs.u+extra,legs.z+drift);
                    check(cast.turnAside()&&!cast.turnAside(),"one key one removal");
                    latest=max(latest,age);
                }
            }else legs.step(legs.u,legs.z,speed);
            ticks++;
            fit(track[t+3],u,z,side,crew,mask);
            fit(track[t+3-lag],legs.u,legs.z,side,crew,mask);
            if(age==WINDOW&&(cast.paid()&(1<<slot))==0){
                if(required)throw new AssertionError("too late slot="+slot+" speed="+speed+" lag="+lag+" t="+t);
                return -1;
            }
        }
        check(cast.paid()==7&&cast.wage()==3,"missing wages");
        if(required)shortest=min(shortest,WINDOW-1-latest);
        runs++;
        return latest;
    }
    private static ShipFrame[] turn(int angle,double rate){
        var track=new ShipFrame[292];
        double x=0,z=0;
        for(int i=0;i<track.length;i++){
            var f=ShipFrame.of(x,z,(float)(angle+i*rate));
            track[i]=f;x=f.wx(0,.5);z=f.wz(0,.5);
        }
        return track;
    }
    public static void main(String[] args){
        for(int yaw=0;yaw<90;yaw+=10)for(double turn:new double[]{-.85,0,.85}){
            var track=turn(yaw,turn);
            for(int side:new int[]{-1,1})for(int lag=1;lag<=3;lag++){
                for(double speed:new double[]{.175,.195,.215})for(int mask=0;mask<=1;mask++){
                    run(track,side,lag,speed,WIND,10,true,6,false,mask);
                    int caught=run(track,side,lag,speed,LAND,10,false,6,false,mask);
                    if(caught<0)late++;
                    else {early++;whenLanded=min(whenLanded,WINDOW-1-caught);}
                }
            }
        }
        // Each speed runs twice, reacting to either the pitch or the landing.
        if(late!=0||early*2!=runs||runs==0)throw new AssertionError("missed slow approach "+late+"/"+runs);
        System.out.printf("RailCourseCheck full=%d ticks=%d minSpare=%d landedSpare=%d latestCuePassed=%d late=%d "+
                "gearGap=%.3f crewCentres=%.3f reach=%.3f coneTests=%d raySpare=%.3f noHistoryMiss=%d%n",
                runs,ticks,shortest,whenLanded,early,late,clearance,crewRoom,range,angles,rayMargin,lagMiss);
    }
}
