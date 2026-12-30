package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.StormWake.*;

/** A strip of white water against each exposed breakwater. Each strip
 * ends at the actual water line, including the individual steps of the
 * Salt Cliff apron. No height queries, mesh generation or RNG per frame. */
final class HarbourWash {
    static final int AMBER=6,WICK=7;
    static final int FULL_LIMIT=144,LOW_LIMIT=72;
    private static final int RANGE=54;
    interface Sounding {
        // -1 unknown or covered, 0 exposed water, 1 solid shore
        int sample(int x,int z);
        boolean light(int x,int y,int z);
        boolean ready(int x,int z);
    }

    private static final class Edge {
        final int u,v,x,z,seed;
        int water,age;
        Edge(HarbourPlan h,int u,int v){
            this.u=u;this.v=v;x=h.x(u,v);z=h.z(u,v);
            seed=floorMod(u*4373+h.id*727,97);
        }
    }
    private static final class Lamp {
        final int x,z,y;
        final boolean main;
        int age;
        boolean on;
        Lamp(HarbourPlan h,int u,int y,int v,boolean main){
            this.x=h.x(u,v);this.y=y;this.z=h.z(u,v);this.main=main;
        }
    }
    private final Lamp[] lights;
    private final Edge[] stones;
    final HarbourPlan h;
    private int offset,signal;
    private int budget;
    private double angle,storm,time;
    int foam,lampCount,spray,readings;
    HarbourWash(HarbourPlan h){
        this.h=h;
        var lamps=new java.util.ArrayList<Lamp>();
        var blocks=new java.util.ArrayList<Edge>();
        for(int side:new int[]{-1,1}){
            int end=h.end(side),tip=h.tip(side);
            int cap=MoleSection.at(h,side,end).plinth();
            for(int i=max(22,abs(tip)-cap+1);i<=min(76,abs(h.corner(side))+3);i++){
                int lip=end;
                for(int d=end+cap+2;d>end;d--){
                    if(MoleSection.at(h,side,d).edge(i)<=0){lip=d;break;}
                }
                blocks.add(new Edge(h,i*side,lip));
            }
            lamps.add(new Lamp(h,tip+(h.tall()&&side<0?1:0),PierLights.height(h,side),end,true));
            lamps.add(new Lamp(h,4*side,69,158,false));
            lamps.add(new Lamp(h,-18,69,169+side*3,false));
            lamps.add(new Lamp(h,18,69,169+side*3,false));
            lamps.add(new Lamp(h,-27+3*side,69,216,false));
            if(h.id>=4)lamps.add(new Lamp(h,-22,68,SailingLane.BERTH_V+2*side,false));
        }
        for(int u:new int[]{-30,-24,26,32})for(int v=174;v<=204;v+=6)
            if(PierLights.add(u,v))lamps.add(new Lamp(h,u,69,v,false));
        lights=lamps.toArray(Lamp[]::new);
        stones=blocks.toArray(Edge[]::new);
    }
    static HarbourPlan near(double x,double y,double z){
        if(y<63.92||y>142)return null;
        for(var port:HarbourPlan.ALL){
            int dx=(int)floor(x)-port.x,dz=(int)floor(z)-port.z;
            if(abs(dx)>355||abs(dz)>355)continue;
            int u=dx*port.ux+dz*port.uz,v=dx*port.vx+dz*port.vz;
            if(abs(u)<164&&v>=75&&v<345)return port;
        }
        return null;
    }
    private int find(Sounding s,Edge edge){
        // A sloped rubble foot may extend by five columns. The two
        // seaward cells must both have open water at mean sea level.
        int prev=0;
        for(int d=7;d>=-1;d--){
            int type=s.sample(edge.x+d*h.vx,edge.z+d*h.vz);readings++;
            if(type==1)return prev>=2&&d>=0?d+1:0;
            if(type<0)return 0;
            prev++;
        }
        return 0;
    }
    void tick(Sounding s,double x,double z,double clock,double rain,double thunder,int mode){
        time=clock;angle=bearing(time);storm=squall(rain,thunder);
        readings=0;
        int stride=mode==LOW?2:5;
        for(int i=0;i<min(stride,stones.length);i++){
            if(offset>=stones.length)offset=0;
            var e=stones[offset++];
            double a=x-e.x,b=z-e.z;
            int next=a*a+b*b<65*65?find(s,e):0;
            if(next!=e.water){e.water=next;e.age=0;}
        }
        for(int i=0;i<3;i++){
            if(signal>=lights.length)signal=0;
            var l=lights[signal++];
            l.on=s.light(l.x,l.y,l.z);readings++;
        }
        for(var e:stones)if(e.water!=0&&e.age<12)e.age++;
        for(var l:lights)l.age=l.on?min(12,l.age+1):0;
    }
    static void quad(Ink ink,double x,double y,double z,double u,double v,
                             double a,double b,double c,int tone,double opacity){
        ink.point(x-u,y,z-v,tone,opacity);
        ink.point(x+u,y,z+v,tone,opacity);
        ink.point(x+u+a,y+b,z+v+c,tone,opacity*.85);
        ink.point(x-u+a,y+b,z-v+c,tone,opacity*.85);
    }
    void emit(Sounding s,Ink ink,int mode,double partial,double sky,double x,double y,double z,
              double forwardX,double forwardY,double forwardZ){
        budget=mode==FULL?FULL_LIMIT:mode==LOW?LOW_LIMIT:0;
        foam=lampCount=spray=0;
        if(budget==0)return;
        double now=time+partial,dusk=max(0,min(1,(1-sky)*1.7+.54*storm));
        // Keep the real lamp behind its sill and parapet. These short
        // facing quads use the same depth-tested layer as the white water.
        if(dusk>.12)for(var l:lights){
            if(l.age==0||budget<2)continue;
            double dx=l.x+.5-x,dz=l.z+.5-z,dy=l.y+.43-y;
            if(dx*forwardX+dy*forwardY+dz*forwardZ<0)continue;
            double d=sqrt(dx*dx+dy*dy+dz*dz),r=hypot(dx,dz);
            if(d<3||r<1||d>(l.main?105:58)||!s.ready(l.x,l.z))continue;
            double energy=dusk*PierLights.fade(d,l.main?105:58,15)*(l.age/12.)*(.96+.04*sin(now*.115+l.z));
            if(energy<.03)continue;
            double ax=dz/r,az=-dx/r,size=l.main?2.33+.004*d:.51+.006*d;
            double near=l.main?1.32:.32;
            double a=l.x+.5+az*near,c=l.z+.5-ax*near;
            ink.tile(1);
            quad(ink,a,l.y+.43-size,c,size*ax,size*az,0,size*2,0,AMBER,.22*energy);
            size*=l.main?.54:.45;
            quad(ink,a,l.y+.43-size,c,size*ax,size*az,0,size*2,0,WICK,.56*energy);
            budget-=2;lampCount++;
        }
        double breeze=cos(angle)*h.ux+sin(angle)*h.uz;
        double rolling=now*(.061+.018*storm);
        for(var e:stones){
            if(budget<2||e.water==0||e.age==0)continue;
            int wx=e.x+e.water*h.vx,wz=e.z+e.water*h.vz;
            double dx=wx+.5-x,dz=wz+.5-z,dy=SURFACE-y;
            if(dx*forwardX+dy*forwardY+dz*forwardZ<-2)continue;
            double d=sqrt(dx*dx+dy*dy+dz*dz);
            if(d>RANGE||!s.ready(wx,wz)||!s.ready(wx+h.vx,wz+h.vz))continue;
            double pulse=sin(rolling-e.u*(.17+.22*breeze)-e.v*.142);
            double force=(pulse+1)*.5;
            double weight=(e.age/12.)*PierLights.fade(d,RANGE,12);
            double width=.32+(.85+.55*storm)*force;
            double a=wx+.5-.49*h.vx,c=wz+.5-.49*h.vz;
            double alpha=weight*(.42+.4*force+.18*storm);
            ink.tile(4+(e.seed&3));
            quad(ink,a,SURFACE+.021,c,h.ux*.5,h.uz*.5,h.vx*width,0,h.vz*width,FROTH,alpha);
            budget--;foam++;
            if(mode!=FULL||d>36)continue;
            ink.tile(12+(e.seed&3));
            double offset=.08+width*.42;
            quad(ink,a+h.vx*offset,SURFACE+.031,c+h.vz*offset,h.ux*.48,h.uz*.48,
                    .62*h.vx,0,.62*h.vz,CREST,weight*force*.84*PierLights.fade(d,36,8));
            budget--;foam++;
            if(budget>0&&d<28&&storm>.12&&force>.82&&e.seed%3==0){
                double lift=(force-.82)*5*storm;
                quad(ink,a+h.vx*.13,SURFACE+.08,c+h.vz*.13,h.ux*.09,h.uz*.09,h.vx*.23,
                        .43*lift,.23*h.vz,SPRAY,weight*lift*PierLights.fade(d,28,8)*.69);
                budget--;spray++;
            }
        }
    }
}
