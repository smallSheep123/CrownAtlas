package cn.crownatlas;

import static java.lang.Math.*;

/** Run with production course geometry. Aimed helm, helm release, a stopped
 * ship and walk-away handover are real VesselCourse orders, never teleports. */
public final class FairwayCheck {
    private static final int[] LEGS={45,54,67,76,78,87};
    private static double nearest=1e9,normal=1e9,largestTurn,fastest;
    private static int passes,ticks,veers,stops;
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private static void test(VesselCourse start,int delay,int order){
        var meet=new Fairway(start);
        var c=start;
        int frames=0;
        var p=meet.pose();
        double first=hypot(c.x()-p.x(),c.z()-p.z());
        check(first>=69&&first<=74,"bad opening");
        double min=1e9;
        for(int i=1;;i++){
            if(i==delay){
                c=switch(order){
                    case 0 -> c.order(false,0,0,true);
                    case 1,2,3,4 -> c.order(true,2,-meet.side,false);
                    default -> c.order(true,2,meet.side,false);
                };
            }
            if(i==delay+23&&order==2)c=c.handover(true);
            if(i==delay+51&&order==3)c=c.order(true,1,meet.side,false);
            if(i==delay+40&&order==4)c=c.order(true,0,0,true);
            if(i==delay+33&&order==5)c=c.order(true,2,-meet.side,false);
            c=c.tick();
            if(!meet.advance(c))break;
            var q=meet.pose();
            fastest=max(fastest,p.distance(q));largestTurn=max(largestTurn,p.turn(q));
            check(q.distance(p)>.47&&q.distance(p)<.56&&q.turn(p)<1.55,"clipped turn");
            check(EscortHull.of(q).charted(),"charted hazard");
            double gap=EscortCourse.separation(new SailingLane.Pose(c.x(),c.z(),c.yaw(),false),q);
            min=min(min,gap);
            if(order==-1){
                check(SeaOutlook.nearest(c.x(),c.z(),94)==null,"competing lookout");
                for(var m:SeaEncounterRoute.sites(c.from(),c.to())){
                    check(hypot(c.x()-m.x(),c.z()-m.z())>SeaEncounterRoute.SIGHT+22,"rope");
                }
                var f=ShipFrame.of(c.x(),c.z(),c.yaw());
                if(abs(f.v(q.x(),q.z()))<12){
                    check(meet.side*f.u(q.x(),q.z())>18,"not clear of near rail");
                }
            }
            p=q;frames++;ticks++;
        }
        if(min<2)throw new AssertionError("near miss leg="+c.from()+c.to()+" gap="+min+" d="+delay+" order="+order);
        nearest=min(nearest,min);
        if(meet.yielding())veers++;
        check(frames>=130&&frames<=Fairway.LIMIT,"duration");
        check(hypot(c.x()-p.x(),c.z()-p.z())>=68,"retired nearby");
        if(order==-1){
            normal=min(normal,min);
            System.out.printf("leg %d%d +%.1fm side=%+d start=%.2fm visible=%dt gap=%.2fm%n",
                    start.from(),start.to(),start.progress(),meet.side,first,frames,min);
        }
        passes++;
    }
    private static void swimmer(VesselCourse c){
        for(int delay:new int[]{0,1,34,51,92,134}){
            var meet=new Fairway(c);
            var parked=c.halt().order(false,0,0,true);
            int steps=0;
            do{
                var q=meet.pose();var f=q.frame();
                check(meet.crossing(q.x(),63,q.z()),"pre-existing swimmer");
                for(double u:new double[]{-1.5,0,1.5})for(double v:new double[]{-4.2,0,4.2})
                    check(Fairway.atHull(f,f.wx(u,v),65.15,f.wz(u,v)),"standing visitor");
                check(Fairway.atHull(f,f.wx(-8,15),63,f.wz(-8,15))&&
                        !Fairway.atHull(f,f.wx(0,18),63,f.wz(0,18))&&!Fairway.atHull(f,q.x(),80,q.z()),"swimmer bounds");
                if(steps%9==0||steps>287){
                    for(int n=0;n<200;n++)check(meet.hold(true),"released too early");
                    for(int n=0;n<11;n++)check(meet.hold(false),"missed hold");
                    check(meet.hold(true),"no fresh hold");
                    for(int n=0;n<11;n++)check(meet.hold(false),"no hysteresis");
                    check(!meet.hold(false)&&!meet.hoveTo()&&meet.pose().equals(q),"interrupted trajectory");
                    stops++;
                }
                if(++steps==delay)parked=c.order(true,2,-meet.side,false);
                check(steps<=Fairway.LIMIT+1,"held forever");
            }while(meet.advance(parked));
            check(steps>280,"vanished from underfoot");
        }
    }
    public static void main(String[] args){
        for(int leg:LEGS){
            var c=VesselCourse.start(leg/10,leg%10).order(false,2,0,false);
            int at=abs(Fairway.station(c.from(),c.to()));
            int count=0;
            while(c.progress()<at&&++count<5000)c=c.tick();
            check(Fairway.ready(c)&&!Fairway.ready(c.tick())&&!Fairway.ready(c.halt()),"narrow entry");
            check(at>OffingCourse.station(c.from(),c.to(),true)+360&&at+480<OffingCourse.station(c.from(),c.to()),"raid");
            test(c,-1,-1);
            swimmer(c);
            for(int d=1;d<=140;d++)for(int k=0;k<6;k++)test(c,d,k);
            // A skipper may reduce sail while remaining on the charted course.
            c=new VesselCourse(c.from(),c.to(),c.progress(),c.x(),c.z(),c.yaw(),.26,0,true,1,false);
            check(Fairway.ready(c),"half sail");
            for(int d=1;d<=160;d+=5)for(int k=0;k<6;k++)test(c,d,k);
        }
        check(veers>200,"no physical yielding");
        System.out.println("SWIMMER_GUARD stops="+stops);
        System.out.printf("FAIRWAY_OK runs=%d frames=%d yields=%d gap=%.2f autoGap=%.2f peakSpeed=%.3f maxYaw=%.3f%n",
                passes,ticks,veers,nearest,normal,fastest,largestTurn);
    }
}
