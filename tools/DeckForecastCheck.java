package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;

/** JDK-only movement regression. Model the integrated game's two ticks from
 * hull update to incoming player position, then the server's end-of-tick check
 * one pose later. This tests fixed feet and box overlap, not vanilla's solver. */
public final class DeckForecastCheck {
    private static final double[][] STATIONS={
            {0,0},{-1.5,-7.55},{-1.5,-6.25},{-1.5,-4},{1.5,-4},{-1.5,5},{1.5,5},{-1.46,8.54},
            {-2.62,5.85},{2.62,5.85},{-2.62,0},{2.62,0},{-2.62,-5.85},{2.62,-5.85}
    };
    private static long frames,feet,jumps,bursts;
    private static double lead,step,wireError,endError,drift,stopStep,catchUp;
    private static double bowGap=10,sternGap=10;
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static double pack(double n){return round(n*4096)/4096.0;}
    private static double drive(VesselCourse v){return round(v.speed()*200)/200f;}
    private static ShipFrame pose(DeckMotion m){return ShipFrame.of(m.x(),m.z(),m.yaw());}

    // Project the uprights as DeckParts does. Include the .6 m wide player.
    private static double gap(ShipFrame f,double u,double v,double cx,double cz,double dx,double dz){
        double x=f.c()*(u-cx)-f.s()*(v-cz),z=f.s()*(u-cx)+f.c()*(v-cz);
        return max(abs(x)-abs(f.c())*dx-abs(f.s())*dz,abs(z)-abs(f.s())*dx-abs(f.c())*dz)-.3;
    }
    private static double clearance(ShipFrame f,double u,double v,int cargo){
        double d=gap(f,u,v,0,copySign(5,v),.34,.34);
        for(var h:new HelmShape[]{HelmShape.POST,HelmShape.WHEEL})
            d=min(d,gap(f,u,v,0,h.v(),h.halfWidth(),h.halfDepth()));
        for(int i=0;i<cargo;i++)d=min(d,gap(f,u,v,ShipFrame.crateX(i),ShipFrame.crateZ(i),.49,.49));
        for(int side=-1;side<=1;side+=2){
            for(int j=-8;j<=8;j++)d=min(d,gap(f,u,v,side*4.38,j,.12,.505));
            for(int j=9;j<=12;j++)d=min(d,gap(f,u,v,side*(12.38-j),copySign(j,v),.18,.51));
        }
        return min(d,gap(f,u,v,0,copySign(12.39,v),.5,.11));
    }

    private static final class Trace {
        final DeckMotion motion=new DeckMotion();
        final ShipFrame[] sent=new ShipFrame[6];
        Trace(VesselCourse v){motion.reset(v.x(),v.z(),v.yaw());}
        ShipFrame update(VesselCourse v){
            double x=pack(v.x()),z=pack(v.z());
            motion.accept(x,z);
            require(motion.advance(v.yaw(),drive(v)),"broken ordinary stream");
            System.arraycopy(sent,0,sent,1,5);
            var now=sent[0]=pose(motion);
            lead=max(lead,hypot(now.x()-x,now.z()-z));
            if(sent[1]!=null)step=max(step,hypot(now.x()-sent[1].x(),now.z()-sent[1].z()));
            return ShipFrame.of(v.x(),v.z(),v.yaw());
        }
        double foot(ShipFrame server,int age,double u,double v,int cargo){
            var f=sent[age];
            double x=f.wx(u,v),z=f.wz(u,v);
            require(server.covers(x,z,.08),"foot outside deck");
            double a=server.u(x,z),b=server.v(x,z),err=hypot(a-u,b-v);
            if(age==2)wireError=max(wireError,err);
            if(age==3)endError=max(endError,err);
            feet++;
            double d=clearance(server,a,b,cargo);
            if(d<=0)throw new AssertionError("deck overlap age="+age+" uv="+u+","+v+" clearance="+d);
            return d;
        }
    }

    private static void passage(int from,int to){
        var v=VesselCourse.start(from,to).order(false,2,0,false);
        var trace=new Trace(v);
        var delayed=new DeckMotion();
        delayed.reset(v.x(),v.z(),v.yaw());
        var old=pose(delayed);
        double px=old.wx(-1.50,6.37),pz=old.wz(-1.50,6.37);
        int tick=0,wait=0,burst=0;
        while(!v.arrived()||wait++<40){
            require(++tick<100000,"arrival");
            if(!v.arrived()){
                v=v.tick();
                var server=trace.update(v);
                frames++;
                if(tick%23==0){
                    for(int i=0;i<STATIONS.length;i++){
                        var p=STATIONS[i];
                        // Guard stations have an empty hold, aisle checks use full freight.
                        trace.foot(server,2,p[0],p[1],i<8?6:0);
                        trace.foot(server,3,p[0],p[1],i<8?6:0);
                    }
                    for(int age=0;age<trace.sent.length;age++){
                        // At unusual packet ages check central walking lanes.
                        // A player deliberately pressing the rail has less room.
                        if(age!=2&&age!=3)trace.foot(server,age,-1.50,-6.25,6);
                        var pose=trace.sent[age];
                        for(int side=-1;side<=1;side+=2){
                            require(!server.covers(pose.wx(side*5.5,0),pose.wz(side*5.5,0),.08),"jump recaptured");
                            jumps++;
                        }
                    }
                }
                // Ordered packets can arrive in a burst while the renderer is late.
                delayed.accept(pack(v.x()),pack(v.z()));
                if(tick%173==50)burst=switch((tick/173)%4){case 0->4;case 1->8;case 2->12;default->20;};
                if(burst>1){burst--;continue;}
                if(burst==1){burst=0;bursts++;}
            }
            require(delayed.advance(v.yaw(),drive(v)),"dropped continuous burst");
            var next=pose(delayed);
            double u=old.u(px,pz),z=old.v(px,pz);
            double nx=next.wx(u,z),nz=next.wz(u,z);
            catchUp=max(catchUp,hypot(nx-px,nz-pz));
            require(hypot(next.x()-old.x(),next.z()-old.z())<=.820001,"catch-up jump");
            drift=max(drift,hypot(next.u(nx,nz)+1.50,next.v(nx,nz)-6.37));
            old=next;px=nx;pz=nz;
        }
        require(delayed.peak()>=20&&hypot(old.x()-v.x(),old.z()-v.z())<.0002,"late at berth");
        require(hypot(trace.motion.x()-v.x(),trace.motion.z()-v.z())<.0002,"berth overshoot");
        // No prediction at the quay. A new foot through the gangway is valid.
        for(int side=-1;side<=1;side+=2)for(double offset:new double[]{-.75,0,.75}){
            require(!old.covers(old.wx(side*5.5,offset),old.wz(side*5.5,offset),.08),"outside gangway");
            require(old.covers(old.wx(side*4.4,offset),old.wz(side*4.4,offset),.08),"reboarding");
        }
    }

    /** Observed orders on the salt departure. Ticks are relative to casting off.
     * The two traces differ by one tick at several human inputs. */
    private static void turn(boolean stern){
        int[] orders=stern?new int[]{775,782,799,823,871,933,1053,1067}:
                new int[]{776,782,800,823,870,932,1053,1067};
        var v=VesselCourse.start(6,7).order(false,2,0,false);
        var trace=new Trace(v);
        int next=0;
        for(int tick=0;tick<=1355;tick++){
            if(next<orders.length&&tick==orders[next])v=switch(next++){
                case 0,6->v.order(true,v.sail(),0,false);
                case 1->v.order(true,v.sail(),1,false);
                case 2->v.order(true,v.sail(),0,false);
                case 4->v.order(v.manual(),0,0,true);
                default->v.order(false,2,0,false);
            };
            var server=trace.update(v);
            if(stern&&tick==1163){
                require(abs(v.progress()-270.72060981)<.001,"stern replay");
                // Last accepted packet from the original loss of support.
                require(!server.covers(-16357.86719722,12232.59689432,.08),"stern trigger changed");
            }
            if(stern&&tick>=1157&&tick<=1172){
                sternGap=min(sternGap,trace.foot(server,2,-2.75888,-7.82541,1));
                trace.foot(server,3,-2.75888,-7.82541,1);
            }
            if(!stern&&tick>=1325){
                // The former 2.44-tick lead clipped the bow rail by .00068 m.
                bowGap=min(bowGap,trace.foot(server,2,-3.646305,7.151813,1));
                trace.foot(server,3,-3.646305,7.151813,1);
            }
            v=v.tick();
        }
        require(next==orders.length,"missed turn");
    }

    private static void lifecycle(){
        var m=new DeckMotion();
        m.reset(0,0,0);
        for(int i=1;i<=24;i++){
            m.accept(0,i*.5);
            require(m.advance(0,.5),"cruise");
            require(abs(m.z()-i*.5)<=1.000001,"forecast limit");
        }
        require(abs(m.z()-13)<1e-7,"missing two-tick lead");
        for(int i=0;i<30;i++)require(m.advance(0,.5)&&abs(m.z()-13)<1e-7,"empty ticks extrapolated");
        for(int i=0;i<12;i++){
            double z=m.z();
            require(m.advance(0,0)&&m.z()>=12&&m.z()<=z,"stop");
            stopStep=max(stopStep,z-m.z());
        }
        require(stopStep<=.120001&&abs(m.z()-12)<1e-7,"emergency halt");
        m.accept(0,12.12);
        require(m.advance(0,.12)&&abs(m.z()-12.12)<1e-7,"harbour forecast");
        for(int i=1;i<=12;i++){
            double target=12.12+i*.26;
            m.accept(0,target);
            require(m.advance(0,.26)&&m.z()>target&&m.z()<=target+.520001,"reefed sail lead");
        }
        m.reset(50,100,90);
        for(int i=0;i<12;i++)require(m.advance(90,.5)&&m.x()==50&&m.z()==100,"lead survived reset");
        m.accept(49.5,100);
        require(m.advance(90,.5)&&m.x()<49.5&&m.z()==100,"new heading ignored");
        m.accept(65,100);
        require(!m.advance(90,.5)&&m.x()==65,"carried across discontinuity");
    }

    public static void main(String[] args){
        lifecycle();
        turn(true);turn(false);
        int routes=0;
        for(var pair:Tidewater.lanes)for(int i=0;i<2;i++){
            passage(Tidewater.cities[pair[i]].style(),Tidewater.cities[pair[1-i]].style());
            routes++;
        }
        require(routes>=6&&feet>100000&&jumps>10000&&bursts>100,"missing service coverage");
        require(lead<=1.000001&&step<=.63&&drift<.00001&&catchUp<1.06,"forecast discontinuity");
        require(wireError<.40&&endError<.68,"client and server hulls diverged");
        require(bowGap>.10&&sternGap>.10,"unsafe rail clearance");
        System.out.printf(Locale.ROOT,"DeckForecastCheck routes=%d ticks=%d feet=%d jumps=%d bursts=%d "+
                "lead=%.5f step=%.5f stopStep=%.5f catchUp=%.5f drift=%.10f wireError=%.5f endError=%.5f "+
                "sternGap=%.5f bowGap=%.5f%n",routes,frames,feet,jumps,bursts,
                lead,step,stopStep,catchUp,drift,wireError,endError,sternGap,bowGap);
    }
}
