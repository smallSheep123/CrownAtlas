package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.ShipFrame.*;

/** Plain JDK 17. Uses the production deck frame, crew, passenger and sparring
 * paths. The swept boxes here are world-axis-aligned like DeckParts.Piece. */
public final class ParcelDeckCheck {
    private static double aisle=9,rail=9,wet=9,lip=9,crew=9,guest=9,spar=9;
    private static int positions,steps,landings,replans,bouts,walks,climbs,walkTicks;
    private static double obstacle=9,detour=9,front=9,back=-9,inner=9,outer;
    private static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);}
    private static double gap(ShipFrame f,double u,double v,double x,double z,double a,double b,double r){
        double dx=abs(f.wx(u,v)-f.wx(x,z)),dz=abs(f.wz(u,v)-f.wz(x,z));
        double wx=abs(f.c())*a+abs(f.s())*b,wz=abs(f.s())*a+abs(f.c())*b;
        return max(dx-wx-r,dz-wz-r);
    }
    private static double clearance(ShipFrame f,int mask,double u,double v,double r){
        double result=10;
        for(int i=0;i<2;i++)if((mask&(1<<i))!=0){
            double dx=abs(f.wx(u,v)-f.wx(parcelX(i),parcelZ(i)));
            double dz=abs(f.wz(u,v)-f.wz(parcelX(i),parcelZ(i)));
            double d=max(dx-f.parcelHalfX()-r,dz-f.parcelHalfZ()-r);
            check(abs(d-gap(f,u,v,parcelX(i),parcelZ(i),PARCEL_U,PARCEL_V,r))<1e-9,"shape mismatch");
            result=min(result,d);positions++;
        }
        return result;
    }
    private static void geometry(){
        check(PARCEL_H==.5&&PARCEL_H<.6,"not a normal step");
        check(abs(parcelZ(0)-parcelZ(1))>2*PARCEL_V,"touching models");
        for(int angle=0;angle<3600;angle++){
            var f=ShipFrame.of(-16380.5,11973.5,angle*.1f);
            for(int i=0;i<2;i++){
                double x=parcelX(i),z=parcelZ(i);
                check(clearance(f,1<<i,x,z,0)<0&&clearance(f,0,x,z,0)>0,"inactive slot");
                // Both tops have a real 60 cm standing position, clear of
                // the mast and all six ordinary cases, even at 45 degrees.
                lip=min(lip,gap(f,x,z,0,-5,.34,.34,.30));
                for(int j=0;j<6;j++)
                    lip=min(lip,gap(f,x,z,crateX(j),crateZ(j),.49,.49,.30));
                check(lip>0,"cannot step on parcel");
            }
            for(int sign:new int[]{-1,1}){
                for(double v=-6;v<=-1.5;v+=.125){
                    // Existing helm and work lanes. Full freight never
                    // changes either passage or ordinary load positions.
                    aisle=min(aisle,clearance(f,3,sign*1.46,v,.30));
                    for(int j=0;j<6;j++)
                        check(gap(f,sign*1.46,v,crateX(j),crateZ(j),.49,.49,.30)>0,"freight lane");
                    rail=min(rail,clearance(f,3,sign*2.62,v,.30));
                    wet=min(wet,clearance(f,3,sign*1.46,v,.35));
                }
                for(double u=-4.5;u<=4.5;u+=.25)
                    check(clearance(f,3,u,sign,.30)>0,"gangway");
            }
        }
        check(aisle>.3&&rail>1&&wet>.25,"aisle clearance");
        // At either berth the player still has the centreline working point.
        for(int heading:new int[]{0,180}){
            var f=ShipFrame.of(-12000,17000,heading);
            check(clearance(f,1,0,-3,.30)>.08,"work spot");
            for(int i=0;i<2;i++){
                double x=parcelX(i),z=parcelZ(i);
                check(clearance(f,1<<i,x+.689,z,.30)<.08&&clearance(f,1<<i,x+.691,z,.30)>.08,"reservation X");
                check(clearance(f,1<<i,x,z+.619,.30)<.08&&clearance(f,1<<i,x,z+.621,.30)>.08,"reservation Z");
            }
        }
    }
    // Mirror the walking probe's 34 cm key-up threshold at a stationary berth.
    // Project the real broad-phase boxes for the mast and all six cases too.
    // This checks room for a step, not Minecraft's implementation of stepping.
    private static void walk(ShipFrame f,int mask,double u,double v,double speed,boolean climb){
        double du=0,dv=0;
        boolean high=false;
        int transitions=0;
        double[][] stops={{0,0},{0,-1.8},{0,-3.5},{0,-1.8},{-1.40,-1.8},
                {-1.40,-3.45},{-1.40,-5.4},{-1.40,0}};
        for(int i=0;i<stops.length;i++){
            if((i==2||i==3)&&!climb)continue;
            int coast=0;
            for(int t=0;coast<12;t++){
                check(t<60,"walk stalled");
                double dx=stops[i][0]-u,dz=stops[i][1]-v,d=hypot(dx,dz);
                if(coast>0||d<.34)coast++;
                else {du+=speed*dx/d;dv+=speed*dz/d;}
                u+=du;v+=dv;du*=.546;dv*=.546;walkTicks++;
                double p=clearance(f,mask,u,v,.30);
                if(i==2||i==3){
                    if(high!=(p<0))transitions++;
                    high=p<0;
                }else detour=min(detour,p);
                obstacle=min(obstacle,gap(f,u,v,0,-5,.34,.34,.30));
                for(int j=0;j<6;j++)
                    obstacle=min(obstacle,gap(f,u,v,crateX(j),crateZ(j),.49,.49,.30));
                check(f.covers(f.wx(u,v),f.wz(u,v),0),"left deck");
                check(obstacle>0&&detour>0,"blocked while walking");
            }
            check(high==(i==2&&mask!=0),"missed half step");
            if(i==1){
                front=min(front,v);back=max(back,v);
                check(abs(u)<.2&&abs(v+1.8)<.2,"misaligned at parcel");
            }
            if(i>=4){inner=min(inner,-u);outer=max(outer,-u);}
        }
        check(abs(v)<.2&&abs(u+1.4)<.2,"missed board");
        check(transitions==(climb&&mask!=0?2:0),"uneven step");
        if(transitions>0)climbs++;
        walks++;
    }
    private static void walking(){
        for(int a=0;a<360;a+=5)for(int mask=0;mask<4;mask++)
            for(boolean climb:new boolean[]{false,true})for(int sign:new int[]{-1,1})
                for(double force:new double[]{.090,.098,.104}){
                    var f=ShipFrame.of(-16380.5,11973.5,a);
                    walk(f,mask,-1.50+.14*sign,.10*sign,force,climb);
                }
    }
    private static void passage(int origin,int mask,boolean wetDay,int flank){
        int arrival=13-origin,sign=origin==6?1:-1;
        var g=new GuestWalk();g.berth(arrival);
        var watch=new ShipWatch();watch.parcels(mask);
        double oldX=g.u(),oldZ=g.v();
        int on=0,ashore=0;
        for(int t=0;t<5200;t++){
            boolean here=t<215,there=t>=4790,hold=t>=1140&&t<1300;
            boolean alongside=t>=2520&&t<3100,training=t>=3470&&t<4090;
            boolean rain=wetDay&&t>1450&&t<=3750;
            double along=here?0:there?2260:(t-215)*2260./(4790-215);
            double pu=sign*(t<90?-14:t<=156?-14+(t-90)*.19:-1.46);
            double pv=t<225?0:t<=265?-(t-225)*.19:-7.6;
            watch.clearVisitors();watch.avoid(pu,pv);
            if(g.aboard())watch.avoid(sign*g.u(),g.v());
            watch.flank(alongside?flank:0);
            watch.tick(!here&&!there,t>960&&t<1100,hold,training||alongside,rain,rain,
                    t<4330?origin:arrival,here||there?0:2,along,2260);
            g.clear();
            var f=ShipFrame.of(2066.5,-3200.5,(float)(.327*t));
            for(int j=0;j<4;j++){
                var a=watch.hand(j);
                g.avoid(sign*a.u(),a.v());
                if(nearParcel(mask,a.u(),a.v()))throw new AssertionError("crew entered baggage "+j+" "+a.u()+","+a.v());
                crew=min(crew,clearance(f,mask,a.u(),a.v(),.30));
            }
            g.avoid(sign*pu,pv);
            g.tick(here,there,false,here||there,sign*pu> -10,t>=790&&t<840,rain,t>=4610,alongside?sign*flank:0);
            if(g.aboard()){
                on++;
                guest=min(guest,clearance(f,mask,sign*g.u(),g.v(),.30));
                check(GuestWalk.fromSeat(g.seat())!=null,"guest restart");
            }
            if(g.phase()==GuestWalk.Phase.LANDED)ashore++;
            check(hypot(g.u()-oldX,g.v()-oldZ)<=GuestWalk.STEP+.0001,"guest jumped");
            oldX=g.u();oldZ=g.v();steps++;
        }
        check(on>4300&&ashore>50&&crew>0&&guest>0,"missed voyage");
        replans+=watch.searches();landings++;
    }
    private static void bouts(){
        var arena=new SparFloor();
        for(int load=0;load<=6;load++)for(int mask:new int[]{0,1,3,2,0}){
            check(SparFloor.walkable(0,-3.8,load,mask)==(mask==0),"footing in first bay");
            check(SparFloor.walkable(0,-2.5,load,mask)==((mask&2)==0),"independent second bay");
            for(int sign:new int[]{-1,1}){
                arena.scene(load,sign*1.5,-6.5,mask);
                check(arena.place(),"no opponent room");
                for(int i=0;i<360;i++){
                    double side=i<180?sign:-sign;
                    arena.scene(load,side*1.5,i<180?6:-6.5,mask);
                    arena.approach();
                    var f=ShipFrame.of(0,0,(float)(11*i));
                    spar=min(spar,clearance(f,mask,arena.x,arena.z,.3));
                    check(SparFloor.walkable(arena.x,arena.z,load,mask),"spar clipping");
                    if(i==179||i==359)check(hypot(arena.x-side*1.5,arena.z-(i<180?6:-6.5))<2.5,"spar disconnected");
                }
                bouts++;
            }
        }
        check(spar>=0,"spar clearance");
    }
    public static void main(String[] args){
        geometry();walking();
        for(int port:new int[]{6,7})for(int mask=0;mask<4;mask++)
            for(int side:new int[]{-1,1})for(boolean rain:new boolean[]{false,true})passage(port,mask,rain,side);
        bouts();
        System.out.printf(java.util.Locale.ROOT,"PARCEL_WALK walks=%d ticks=%d climbs=%d "+
                "mastOrCrate=%.3f detour=%.3f stopV=[%.3f,%.3f] laneAbsU=[%.3f,%.3f]%n",
                walks,walkTicks,climbs,obstacle,detour,front,back,inner,outer);
        System.out.printf(java.util.Locale.ROOT,"PARCEL_CHECK positions=%d guestTicks=%d passages=%d replans=%d bouts=%d "+
                "lane=%.3f hook=%.3f rescue=%.3f top=%.3f crew=%.3f guest=%.3f spar=%.3f%n",
                positions,steps,landings,replans,bouts,aisle,rail,wet,lip,crew,guest,spar);
    }
}
