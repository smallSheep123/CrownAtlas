package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.ShipWatch.Pose.*;

/** Each side of a live interception, both passenger orientations and two
 * kinds of departure. Nothing here spawns actors or changes voyage state. */
public final class DeckAlarmCheck {
    private static int runs,ticks,searches,ready,late,spyglass;
    private static double nearest=99,stride;
    private static void require(boolean pass,String why){if(!pass)throw new AssertionError(why);}
    private static void run(int side,int mirror,int start,int load,int intent){
        var crew=new ShipWatch();
        crew.parcels(load);
        var guest=GuestWalk.fromSeat((64+48)|((32+72)<<8));
        double[] x={1.5,0,-1.5,1.75,3*mirror},z={-6.5,-9.25,3,7.75,4.5};
        boolean wet=load!=0;
        int back=intent==2?235:600;
        double px=switch(intent){case 1->side*3.05;case 2->-1.55;default->-2.4*side;};
        double pz=switch(intent){case 1->.6;case 2->-6.3;default->1.3;};
        boolean posts=false,worked=false;
        for(int t=-start;t<back+420;t++){
            boolean alert=t>=0&&t<back,boarding=intent==0&&t>=400&&t<520;
            double enemy=side*(3-min(3,min((t-400)*.11,(520-t)*.11)));
            double boatU=side*8.7,boatV=min(0,-70+t*.25);
            crew.alarm.set(alert?side:0,boatU,boatV,boarding,enemy,1.2);
            crew.alarm.cover=t>=300&&t<520&&alert;
            crew.clearVisitors();crew.avoid(px,pz);crew.avoid(mirror*guest.u(),guest.v());
            crew.hand(3).busy=t>=0&&t<12;
            crew.tick(true,intent==2&&t>35&&t<190,false,alert,wet,false,6,2,5000,10000);
            guest.clear();guest.avoid(mirror*px,pz);
            for(int i=0;i<4;i++)guest.avoid(mirror*crew.hand(i).u(),crew.hand(i).v());
            guest.lookOut(crew.alarm,mirror);
            guest.tick(false,false,false,false,false,t>=0&&t<16,wet,false,0);
            ticks++;
            for(int i=0;i<5;i++){
                double u=i==4?mirror*guest.u():crew.hand(i).u();
                double v=i==4?guest.v():crew.hand(i).v();
                double step=hypot(x[i]-u,z[i]-v);
                stride=max(stride,step);
                require(step<=.062501,"jump");
                x[i]=u;z[i]=v;
                for(int j=0;j<i;j++)nearest=min(nearest,hypot(x[j]-u,z[j]-v));
                if(boarding){
                    require(hypot(enemy-u,1.2-v)>=.91,"crossed sword");
                    require(v<-.4||v>2.6,"blocked waist");
                }
            }
            if(!alert){
                if(t>back&&crew.task()!=ShipWatch.Task.NONE)worked=true;
                require(!guest.sheltered(),"lingering alert");
                continue;
            }
            if(t<12)require(crew.hand(3).pose==TALK,"conversation");
            else require((crew.hand(3).gear==ShipWatch.Gear.SWORD)==crew.alarm.cover,"sword timing");
            require(crew.task()==ShipWatch.Task.NONE&&guest.sheltered(),"work during alarm");
            for(int i=0;i<4;i++)require(!crew.hand(i).swing,"tool swing");
            var mate=crew.hand(0);
            if(mate.pose==GUARD){
                double bearing=-toDegrees(atan2(boatU-x[0],boatV-z[0]));
                require(abs(IEEEremainder(bearing-mate.yaw,360))<.51,"stern bearing");
                require((mate.gear==ShipWatch.Gear.GLASS)==(boatV< -17),"wrong glass distance");
                if(boatV< -17)spyglass++;
            }
            if(boarding&&crew.hand(3).pose==GUARD)
                require(abs(IEEEremainder(crew.alarm.bearing(x[3],z[3])-crew.hand(3).yaw,360))<.51,"lost boarder");
            if(boarding&&!guest.walking)
                require(abs(IEEEremainder(crew.alarm.bearing(x[4],z[4])-mirror*guest.yaw,360))<.01,"lost passenger sight");
            if(t>=160&&intent!=2){
                require(crew.hand(1).pose==HELM,"pilot left helm");
                if(mate.pose==GUARD&&crew.hand(3).pose==GUARD&&crew.hand(2).pose==SHELTER&&
                        !guest.walking&&z[4]>6.2&&side*x[4]<-1){
                    posts=true;ready++;
                }
            }
        }
        if(!posts&&intent!=2){
            late++;
            System.out.printf("late s%d m%d start%d load%d intent%d%n",side,mirror,start,load,intent);
        }
        require(worked,"no resumption");
        searches=max(searches,crew.searches()+guest.searches());runs++;
    }
    // A visitor at the sheltered rail must still see the last rungs.
    // The 0.6 m entity box is axis-aligned in world space; use its
    // circumscribed radius so the test also covers a diagonal heading.
    private static void ladder(int side,int mirror){
        var crew=new ShipWatch();
        var guest=GuestWalk.fromSeat((64+48)|((32+72)<<8));
        double px=-side*2.75,pz=6.5;
        for(int t=0;t<700;t++){
            crew.alarm.set(side,side*8.7,0,false,0,0);
            crew.alarm.cover=t>=450&&t<650;
            crew.clearVisitors();crew.avoid(px,pz);crew.avoid(mirror*guest.u(),guest.v());
            crew.tick(true,false,false,true,false,false,6,2,5000,10000);
            guest.clear();guest.avoid(mirror*px,pz);
            for(int i=0;i<4;i++)guest.avoid(mirror*crew.hand(i).u(),crew.hand(i).v());
            guest.lookOut(crew.alarm,mirror);
            guest.tick(false,false,false,false,false,false,false,false,0);
            if(t<600||t>=641)continue;
            var foot=RaidLadderPath.foot(side,(t-600)/40.);
            double dx=foot.u()-px,dz=foot.v()-pz;
            for(int i=0;i<5;i++){
                double u=(i<4?crew.hand(i).u():mirror*guest.u())-px;
                double v=(i<4?crew.hand(i).v():guest.v())-pz;
                double along=max(0,min(1,(u*dx+v*dz)/(dx*dx+dz*dz)));
                require(hypot(u-along*dx,v-along*dz)>.425,"ladder occluded by "+i);
            }
        }
        require(crew.hand(3).gear==ShipWatch.Gear.EMPTY,"sword after departure");
    }
    public static void main(String[] args){
        for(int side:new int[]{1,-1})for(int mirror:new int[]{1,-1})ladder(side,mirror);
        for(int side:new int[]{1,-1})for(int mirror:new int[]{1,-1})
            for(int start:new int[]{65,450,965,1730})for(int load:new int[]{0,3})
                for(int intent=0;intent<3;intent++)run(side,mirror,start,load,intent);
        System.out.printf("DECK_ALARM runs=%d ticks=%d stride=%.4f separation=%.4f maxPlots=%d guards=%d late=%d%n",
                runs,ticks,stride,nearest,searches,ready,late);
        require(nearest>=.90999&&late==0&&searches<100&&spyglass>1000,"navigation");
    }
}
