package cn.crownatlas;

import java.util.Locale;

import static java.lang.Math.*;

/** Pure Java, no Minecraft startup. Compare ship movement in server ticks. */
public final class VesselCourseCheck {
    private VesselCourseCheck(){}
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    private static VesselCourse reload(VesselCourse s){
        return new VesselCourse(s.from(),s.to(),s.progress(),s.x(),s.z(),s.yaw(),s.speed(),
                s.rudder(),s.manual(),s.sail(),s.anchor(),s.helm());
    }
    private static double distance(VesselCourse a,VesselCourse b){return hypot(a.x()-b.x(),a.z()-b.z());}
    private static double deviation(VesselCourse s){
        var centre=SailingLane.between(s.from(),s.to()).at(s.progress());
        return hypot(s.x()-centre.x(),s.z()-centre.z());
    }
    private static VesselCourse step(VesselCourse before){
        var s=before.tick();
        if(distance(s,before)>.500001||abs(s.yaw()-before.yaw())>1.01
                ||!SailingLane.safe(s.x(),s.z(),s.yaw()))
            throw new AssertionError("discontinuity "+before+" -> "+s);
        return s;
    }
    private static long passage(SailingLane lane){
        var s=VesselCourse.start(lane.from(),lane.to());
        check(s.anchor()&&s.sail()==0&&s.tick().equals(s),"initial anchor");
        s=s.order(false,2,0,false);
        int ticks=0,reloads=0;
        boolean stopped=false,astern=false;
        double top=0,maxYaw=0,maxStep=0;
        long start=System.nanoTime();
        while(!s.arrived()){
            var before=s;
            s=step(before);ticks++;
            if(ticks>100_000||s.anchor()&&!s.arrived())throw new AssertionError("grounded "+s);
            if(ticks%197==0){
                var copy=reload(s);
                check(s.equals(copy)&&s.tick().equals(copy.tick()),"reload drift");
                s=copy;reloads++;
            }
            if(s.progress()<before.progress()||abs(s.speed()-before.speed())>.009001)
                throw new AssertionError("acceleration "+before+" -> "+s);
            top=max(top,s.speed());
            maxStep=max(maxStep,distance(before,s));
            maxYaw=max(maxYaw,abs(before.yaw()-s.yaw()));
            if(s.progress()==lane.asternAt()&&s.speed()==0)stopped=true;
            if(s.speed()<0){
                check(stopped&&s.progress()>lane.asternAt(),"reverse without stopping");
                astern=true;
            }
        }
        long elapsed=System.nanoTime()-start;
        var dock=SailingLane.berth(lane.to());
        check(astern&&top==.5&&s.speed()==0&&s.anchor()&&s.sail()==0,"did not moor");
        check(hypot(s.x()-dock.x(),s.z()-dock.z())<1e-6&&abs(IEEEremainder(s.yaw()-dock.yaw(),360))<.0001,"wrong berth");
        check(s.tick().equals(s),"drift while docked");
        check(s.order(true,2,1,false).tick().equals(s),"unexpected departure after delivery");
        System.out.printf(Locale.ROOT,"auto %d>%d ticks=%d seconds=%.2f peak=%.2f step=%.5f yaw=%.4f reloads=%d wallMs=%.2f%n",
                s.from(),s.to(),ticks,ticks/20.,20*top,maxStep,maxYaw,reloads,elapsed/1e6);
        return ticks;
    }
    private static VesselCourse running(SailingLane lane,double s){
        var p=lane.at(s);
        return new VesselCourse(lane.from(),lane.to(),s,p.x(),p.z(),p.yaw(),.5,0,false,2,false);
    }
    private static void helm(SailingLane lane){
        var s=running(lane,lane.length()*.5).order(true,2,1,false);
        var p=s;
        for(int i=0;i<42;i++)s=step(s);
        check(s.helm()==1&&s.yaw()>p.yaw()&&deviation(s)>.25,"helm has no effect "+s);
        var change=reload(s).order(true,2,-1,false);
        var lag=step(change);
        check(lag.helm()>0&&lag.yaw()>change.yaw(),"instant rudder reversal");
        s=lag;
        for(int i=0;i<40;i++)s=step(s);
        check(s.helm()<0,"helm never returned");
        double off=deviation(s);
        s=s.order(false,2,0,false);
        int ticks=0;
        while((deviation(s)>1e-7||s.helm()!=0)&&ticks++<1500)s=step(s);
        check(deviation(s)<1e-7&&s.helm()==0&&!s.anchor(),"rejoin "+s);
        System.out.printf(Locale.ROOT,"helm %d>%d crossTrack=%.2f recoveredTicks=%d%n",s.from(),s.to(),off,ticks);
        var braking=s.order(false,2,0,true);
        for(int i=0;i<50;i++)braking=step(braking);
        check(braking.speed()==0&&braking.anchor()&&braking.progress()>s.progress(),"anchor brake");
        check(braking.tick().equals(braking),"anchor drag");
        check(distance(s,s.halt())==0&&s.halt().speed()==0&&s.halt().anchor(),"emergency halt");
        s=braking.order(false,1,0,false);
        for(int i=0;i<90;i++)s=step(s);
        check(s.speed()==.26,"reefed speed");
        for(int i=0;i<80;i++)s=step(s.order(false,0,0,false));
        check(s.speed()==0&&!s.anchor(),"coast to rest");
    }
    private static void handovers(SailingLane lane){
        var moving=running(lane,220).order(true,2,1,false);
        for(int i=0;i<18;i++)moving=step(moving);
        // A captain can give up the wheel while braking, coasting with
        // furled sails, or stationary after a rescue or a reconnect.
        var coast=moving.order(true,0,0,false);
        var brake=moving.order(true,0,0,true);
        var parked=moving.halt();
        for(var c:new VesselCourse[]{coast,brake,parked,reload(parked)})for(int mode=0;mode<2;mode++){
            var s=c.handover(mode==0);
            check(s.anchor()&&!s.manual()&&s.sail()==0&&s.rudder()==0&&s.helm()==c.helm(),"no resume after handover");
            check(s.progress()==c.progress()&&distance(s,c)==0&&s.speed()==c.speed(),"handover jumped");
            for(int i=0;i<100;i++){
                var next=step(s);
                check(next.anchor()&&!next.manual()&&next.sail()==0&&abs(next.speed())<=abs(s.speed()),"raised anchor");
                if(s.speed()==0)check(distance(s,next)==0&&next.progress()==s.progress(),"parked drift");
                s=next;
            }
            check(s.speed()==0&&s.helm()==0&&s.tick().equals(s),"pilot did not hold");
            var resumed=s.order(false,2,0,false);
            for(int i=0;i<200;i++)resumed=step(resumed);
            check(resumed.speed()==.5&&!resumed.anchor()&&!resumed.manual()&&resumed.progress()>s.progress()+30,
                    "resume from held handover");
        }
        for(int sail=1;sail<=2;sail++){
            var s=moving.order(true,sail,-1,false);
            check(s.handover(true).equals(s.order(false,2,0,false)),"changed normal pilot order");
            check(s.handover(false).equals(s.order(false,sail,0,false)),"changed walking trim");
        }
    }
    private static void diversions(SailingLane lane){
        long start=System.nanoTime();
        int blocked=0,longest=0,total=0;
        double far=0;
        for(int i=0;i<24;i++){
            double station=switch(i){
                case 0,1 -> 134;
                case 2,3 -> lane.length()-215;
                default -> lane.length()*(i-3)/21;
            };
            var s=running(lane,station).order(true,2,i%2==0?1:-1,false);
            int turns=i<4?260:60+19*i;
            for(int t=0;t<turns&&s.manual()&&!s.anchor();t++){
                if(t==80&&i%3==1)s=s.order(true,2,0,false);
                s=step(s);total++;
                if(t%47==0)s=reload(s);
            }
            if(s.anchor())blocked++;
            far=max(far,deviation(s));
            var before=s;
            s=reload(s).order(false,2,0,false);
            int ticks=0;
            while(ticks<1600){
                var p=lane.at(s.progress());
                if(deviation(s)<1e-7&&abs(IEEEremainder(p.yaw()-s.yaw(),360))<.0001)break;
                s=step(s);
                ticks++;total++;
                if(s.anchor()&&!s.arrived())break;
            }
            if(ticks==1600||s.anchor()&&!s.arrived())throw new AssertionError("recovery "+i+" "+before+" -> "+s);
            longest=max(longest,ticks);
            if(i==2||i==3){
                for(int k=0;k<3200&&!s.arrived();k++)s=step(s);
                check(s.arrived(),"pilot takeover did not reach the gate");
            }
        }
        check(blocked>0&&far>10,"insufficient manual excursion");
        System.out.printf(Locale.ROOT,"stress %d>%d attempts=24 stopped=%d far=%.2f longestTicks=%d ticks=%d wallMs=%.2f%n",
                lane.from(),lane.to(),blocked,far,longest,total,(System.nanoTime()-start)/1e6);
    }
    private static void invalid(Runnable r){
        try{r.run();throw new AssertionError("invalid state accepted");}
        catch(IllegalArgumentException expected){/* invalid save or order */}
    }
    public static void main(String[] args){
        invalid(()->VesselCourse.start(6,8));
        var start=VesselCourse.start(4,5);
        invalid(()->start.order(true,2,Float.NaN,false));
        invalid(()->start.order(true,3,0,false));
        invalid(()->start.order(true,2,-1.1f,false));
        invalid(()->new VesselCourse(4,5,-1,0,0,0,0,0,false,0,true));
        invalid(()->new VesselCourse(4,5,0,0,Double.NaN,0,0,0,false,0,true));
        invalid(()->new VesselCourse(4,5,0,0,0,Float.POSITIVE_INFINITY,0,0,false,0,true));
        invalid(()->new VesselCourse(4,5,0,0,0,0,Double.NaN,0,false,0,true));
        invalid(()->new VesselCourse(4,5,0,0,0,0,0,0,false,0,true,Float.NaN));
        var light=Tidewater.lights().get(0);
        var obstruction=new VesselCourse(4,5,100,light.x()+.5,light.z()+.5,0,.2,0,false,2,false);
        check(obstruction.atRisk()&&obstruction.tick().equals(obstruction.halt()),"chart obstruction");
        int count=0;
        long total=0;
        for(int from=4;from<=8;from++)for(int to=4;to<=8;to++){
            var lane=SailingLane.between(from,to);
            if(lane==null)continue;
            total+=passage(lane);
            helm(lane);
            handovers(lane);
            diversions(lane);
            count++;
        }
        check(count==6,"missing service");
        System.out.println("VesselCourseCheck OK passages="+count+" ticks="+total);
    }
}
