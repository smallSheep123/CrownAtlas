package cn.crownatlas;

import java.util.UUID;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Route and approach checks. Actual block collision, menus, unload and
 * client tracking are integration checks in a running server. */
public final class BridgePartyCheck {
    private static int checks,steps,acknowledged,inverseErrors,minEntryTicks=Integer.MAX_VALUE;
    private static double peak,shortest=Double.POSITIVE_INFINITY,clearance=Double.POSITIVE_INFINITY;
    private static int assemblyTicks;
    private static double yardGap=Double.POSITIVE_INFINITY;
    private static void check(boolean ok,String message){
        checks++;
        if(!ok)throw new AssertionError(message);
    }
    private static double gap(EscortTrail.Point a,EscortTrail.Point b){
        return hypot(a.x()-b.x(),a.z()-b.z());
    }
    private static void positions(BridgePartyPath from,BridgePartyPath to,double maxDistance){
        double rope=gap(to.mark(false),to.mark(true));
        shortest=min(shortest,rope);
        check(rope>2.18&&rope<2.49,"collapsed or stretched rope");
        for(boolean mule:new boolean[]{false,true}){
            double d=gap(from.mark(mule),to.mark(mule));
            check(d<=maxDistance+1e-8,"position jump "+d);
            peak=max(peak,d);
        }
    }
    private static void travel(boolean woods,boolean back,int shoulder){
        var route=EscortTrail.route(woods);
        double end=back?0:route.length();
        var here=new BridgePartyPath(woods,back,back?route.length():0,0);
        for(int tick=0;here.metres()!=end;tick++){
            check(tick<2000,"never arrived");
            var next=here.step(end,shoulder);
            double step=here.sign()*(next.metres()-here.metres());
            check(step>0&&step<=BridgePartyPath.STRIDE+1e-8,"elapsed time skipped a live step");
            check(abs(here.side()-next.side())<=1,"abrupt lane change");
            check(here.step(here.metres(),shoulder)==here,"idle drift");
            check(here.step(here.metres()-here.sign(),shoulder)==here,"wrong direction advanced");
            if(woods&&next.metres()>route.fork()+1&&next.metres()<route.merge()-1)
                check(next.side()==0,"strayed off woods track");
            positions(here,next,.16);
            var yield=here.sidestep(next);
            check(yield.metres()==here.metres(),"yielding earned progress");
            positions(here,yield,PackRoad.WIDTH);
            var turned=here.align(woods,!back);
            check(turned.metres()==here.metres()&&turned.returning()!=here.returning(),"turn advanced");
            positions(here,turned,0);
            var other=here.align(!woods,back);
            if(here.metres()>route.fork()&&here.metres()<route.merge())
                check(other==null,"jumped across woodland");
            else{
                check(other!=null,"cannot switch on shared road");
                positions(here,other,0);
                check(abs(other.align(woods,back).metres()-here.metres())<1e-7,"route remap drift");
            }
            here=next;steps++;
        }
        check(gap(here.mark(back),back?EscortTrail.START:EscortTrail.END)<1e-7,"wrong stop");
    }
    private static void passing(boolean back,int flank){
        var line=EscortTrail.route(false);
        var here=new BridgePartyPath(false,back,back?110:65,0);
        var watch=new PackRoad.Passing();
        var obstruction=line.at(88);
        int wish=0;
        for(int tick=0;tick<310;tick++){
            var head=here.mark(back);
            if(tick%5==0){
                var mark=new PackRoad.Mark(head.x(),head.z(),here.sign(),0);
                watch.begin(here.side()*here.sign());
                watch.watch(mark,obstruction.x()-head.x(),obstruction.z()-head.z());
                if(flank!=0)watch.watch(mark,obstruction.x()-head.x(),obstruction.z()+flank*1.65-head.z());
                wish=watch.finish();
            }
            for(boolean mule:new boolean[]{false,true}){
                var foot=here.mark(mule);
                clearance=min(clearance,gap(foot,obstruction));
                if(flank!=0)clearance=min(clearance,gap(foot,obstruction.aside(flank*1.65)));
                if(abs(foot.x()-obstruction.x())<.15&&flank!=0)
                    check(here.side()==-flank*PackRoad.SHOULDER,"steered into occupied side");
            }
            here=here.step(back?0:line.length(),wish);
        }
        check(clearance>1.4,"no room for panniers");
        check(here.side()==0,"did not return to centre");
    }
    private static void identity(){
        var trip=new UUID(1,2);
        var out=new BridgeParty.Leg(trip,false,false,-1,true,true,true);
        var back=new BridgeParty.Leg(trip,true,true,500,true,false,false);
        check(out.metres()==0&&back.metres()==EscortTrail.route(true).length(),"unbounded progress");
        check(BridgeParty.is(out.key(false))&&!BridgeParty.is(out.key(true)),"actor identity");
        check(!BridgeParty.is(PackRoad.GUIDE)&&!BridgeParty.is(PackRoad.BEAST),"wrong train");
        check(!BridgeParty.is(null)&&!BridgeParty.is("bridge/merchant"),"invalid actor");
        var another=new BridgeParty.Leg(new UUID(2,1),true,true,0,true,true,true);
        for(boolean mule:new boolean[]{false,true}){
            check(out.key(mule).equals(back.key(mule)),"identity changed mid-trip");
            check(!out.key(mule).equals(another.key(mule)),"two trips shared one body");
            check(out.key(mule).length()<=96,"identity too long");
        }
        try{
            new BridgeParty.Leg(trip,true,true,Double.NaN,false,false,false);
            throw new AssertionError("accepted NaN");
        }catch(IllegalArgumentException expected){checks++;}
    }
    private static void numbered(boolean woods,boolean back){
        int total=woods?2044:1810;
        double length=EscortTrail.route(woods).length();
        var trip=new UUID(100,200);
        var here=new BridgePartyPath(woods,back,back?length:0,0);
        check(length/total<BridgePartyPath.STRIDE,"one numbered step needs more than one stride");
        int finished=0;
        while(finished<total){
            int requested=finished+1;
            int index=back?total-requested:requested;
            var target=new BridgeParty.Leg(trip,woods,back,length*index/total,true,true,true);
            if((int)floor(target.metres()/length*total)<index)inverseErrors++;
            var before=new BridgeParty.Result(true,here.metres(),false);
            check(!before.reached(target),"previous position credited a new step");
            check(!new BridgeParty.Result(false,target.metres(),false).reached(target),"remote body");
            check(!new BridgeParty.Result(true,target.metres(),true).reached(target),"blocked turn or speech");
            check(!new BridgeParty.Result(true,nextDown(target.metres()),false).reached(target),"rounded to target");
            var next=here.step(target.metres(),PackRoad.SHOULDER);
            check(next!=here&&next.metres()==target.metres(),"step fell behind "+requested);
            positions(here,next,.16);
            for(boolean mule:new boolean[]{true,false}){
                var old=here.mark(mule);
                var mark=next.mark(mule);
                check(!BridgePartyPath.onMark(mark,old.x(),old.z()),"curve credited without a footfall");
                check(!BridgePartyPath.onMark(mark,mark.x()+.005,mark.z()),"blocked toe credited");
                check(BridgePartyPath.onMark(mark,mark.x(),mark.z()),"precise footfall lost");
            }
            var aside=here.sidestep(next);
            check(!new BridgeParty.Result(true,aside.metres(),true).reached(target),"sidestep advanced");
            var result=new BridgeParty.Result(true,next.metres(),false);
            check(result.reached(target),"missed numbered step "+requested);
            finished=requested;
            here=next;
            acknowledged++;
        }
        check(gap(here.mark(back),back?EscortTrail.START:EscortTrail.END)<1e-7,"missed final stop");
    }
    private static void crossing(){
        var body=new AABB(-.3,0,-.3,.3,1.83,.3);
        var delta=new Vec3(.11,.5,.06);
        var swept=BridgeParty.sweep(body,delta);
        check(swept.intersects(new AABB(.4,0,-.3,1,1.8,.3)),"visitor walked into step");
        check(swept.intersects(new AABB(-.29,0,-.3,.29,.37,.3)),"missed low obstacle on stair");
        check(!swept.intersects(new AABB(.6,0,-.3,1.2,1.8,.3)),"blocked a clear adjacent lane");
        check(!swept.intersects(new AABB(0,3,0,.3,5,.3)),"blocked from overhead");
    }
    private static Vec3 torso(EscortTrail.Point p){return new Vec3(p.x(),p.y()+.92,p.z());}
    private static void departure(boolean woods,double playerX,boolean due){
        var start=new BridgePartyPath(woods,false,0,0);
        var here=BridgePartyPath.south(woods);
        var eye=new Vec3(playerX,85.62,64.5);
        var north=new Vec3(0,0,-1);
        var ahead=new Vec3(-1.5,84.62,26.5);
        var observer=new AABB(playerX-.30,0,64.2,playerX+.30,1.81,64.8);
        for(boolean mule:new boolean[]{false,true}){
            var normal=torso(start.mark(mule));
            var rear=torso(here.mark(mule));
            check(!BridgeParty.behind(eye,north,normal),"default spawn faces the open post");
            check(BridgeParty.behind(eye,north,rear),"approach in front of spawn");
            check(!BridgeParty.behind(eye,north.scale(-1),rear),"south-facing observer missed");
            check(BridgeParty.behind(ahead,north,normal),"northbound player cannot admit at post");
        }
        check(!BridgeParty.behind(eye,north,eye.add(0,0,2.5)),"close camera admission");
        var watch=new PackRoad.Passing();
        int wish=0,tick=0;
        while(here.assembling()){
            check(tick<300,"missed assembly window");
            if(tick%5==0){
                var head=here.mark(false);
                var mark=new PackRoad.Mark(head.x(),head.z(),0,-1);
                watch.begin(here.side());
                watch.watch(mark,playerX-head.x(),64.5-head.z());
                wish=watch.finish();
            }
            var next=here.step(due?.1:0,wish);
            check(next.metres()==0&&next.yard()<here.yard(),"assembly counted as freight movement");
            check(here.sidestep(next).yard()==here.yard(),"side-step advanced assembly");
            check(here.align(!woods,false).yard()==here.yard(),"detour lost the loading post");
            positions(here,next,.16);
            for(boolean mule:new boolean[]{false,true}){
                var from=here.mark(mule);
                var to=next.mark(mule);
                double r=mule?.699:.3;
                var box=new AABB(from.x()-r,0,from.z()-r,from.x()+r,1.9,from.z()+r);
                var sweep=BridgeParty.sweep(box,new Vec3(to.x()-from.x(),0,to.z()-from.z()));
                check(!sweep.intersects(observer),"step clipped stationary player "+tick);
                yardGap=min(yardGap,hypot(to.x()-playerX,to.z()-64.5));
            }
            here=next;
            tick++;
        }
        check(here.equals(start)&&here.step(0,0)==here,"did not wait on both loading spots");
        check(here.step(.1,0).metres()==.1,"failed to start after assembly");
        assemblyTicks=max(assemblyTicks,tick);
    }
    private static boolean simulated(EscortTrail.Point p,EscortTrail.Point observer){
        return abs(floor(p.x()/16)-floor(observer.x()/16))<=6&&abs(floor(p.z()/16)-floor(observer.z()/16))<=6;
    }
    // A player watching the incoming train from either desk, at six
    // chunks. Geometry only: a real world must also pass the loaded,
    // entity-ticking, clear-floor and unobstructed-body checks.
    private static void desk(boolean woods,boolean back){
        var observer=back?EscortTrail.HIRER:EscortTrail.RECEIVER;
        int total=woods?2044:1810;
        double length=EscortTrail.route(woods).length();
        var gate=new BridgePartyPath.Approach();
        int available=0,seen=0;
        for(int tick=0;tick<=total;tick++){
            var p=new BridgePartyPath(woods,back,length*(back?total-tick:tick)/total,0);
            var driver=p.mark(false);
            var mule=p.mark(true);
            double d=min(gap(observer,driver),gap(observer,mule));
            if(d<=96)break;
            boolean good=d<=99&&simulated(driver,observer)&&simulated(mule,observer);
            if(good)available++;
            if(!gate.due(tick))continue;
            var admit=gate.entry(tick,d*d,Double.POSITIVE_INFINITY,96);
            if(admit==RoadApproach.Entry.OUTSIDE_TRACKING&&good)seen++;
        }
        check(available>0&&seen==available,"missed incoming pair from "+observer+" "+seen+"/"+available);
        minEntryTicks=min(minEntryTicks,seen);
    }
    private static void approach(){
        var watch=new BridgePartyPath.Approach();
        check(watch.entry(11,200*200,0,96)==RoadApproach.Entry.WAIT,"remote spawned");
        check(watch.entry(31,111*111,0,96)==RoadApproach.Entry.WAIT,"outside active radius");
        check(watch.entry(51,99*99,70*70,96)==RoadApproach.Entry.NORMAL_VIEW,"spectator bypassed visibility");
        check(watch.entry(71,98*98,120*120,96)==RoadApproach.Entry.OUTSIDE_TRACKING,"missed approach");
        check(watch.entry(91,55*55,0,96)==RoadApproach.Entry.NORMAL_VIEW,"skipped visibility test");
        check(watch.entry(93,96*96,120*120,96)==RoadApproach.Entry.NORMAL_VIEW,"tracking includes boundary");
        check(watch.entry(95,1,120*120,96)==RoadApproach.Entry.WAIT,"spawned on player");
        var first=new BridgePartyPath.Approach();
        check(first.due(303)&&first.entry(303,97*97,120*120,96)==RoadApproach.Entry.OUTSIDE_TRACKING,
                "initial contact inside untracked seam was lost");
        for(int range:new int[]{64,80,96})for(int phase=0;phase<20;phase++){
            var gate=new BridgePartyPath.Approach();
            int eligible=0;
            for(int tick=0;tick<500;tick++){
                double d=138+phase*.8-tick*.84;
                if(d<=range)break;
                if(!gate.due(tick))continue;
                var verdict=gate.entry(tick,d*d,Double.POSITIVE_INFINITY,range);
                if(verdict==RoadApproach.Entry.OUTSIDE_TRACKING){
                    check(d<=99,"remote spawn");
                    eligible++;
                }
            }
            check(eligible>=3,"missed perimeter on horseback phase "+phase);
        }
    }
    public static void main(String[] args){
        identity();approach();crossing();
        for(boolean woods:new boolean[]{false,true})
            for(double x:new double[]{.5,-.25,1.25})
                for(boolean due:new boolean[]{false,true})departure(woods,x,due);
        for(boolean back:new boolean[]{false,true}){
            for(boolean woods:new boolean[]{false,true}){
                numbered(woods,back);
                desk(woods,back);
                for(int side:new int[]{0,PackRoad.SHOULDER,-PackRoad.SHOULDER})travel(woods,back,side);
            }
            for(int flank:new int[]{-1,0,1})passing(back,flank);
        }
        check(acknowledged==7708&&inverseErrors>0,"missing integer regression cases");
        System.out.println("BRIDGE_PARTY_CHECK checks="+checks+" steps="+steps+
                " numbered="+acknowledged+" inverseErrorsAvoided="+inverseErrors+" minEntryTicks="+minEntryTicks+
                " assemblyTicks="+assemblyTicks+" yardGap="+yardGap+
                " peak="+peak+" rope="+shortest+" clearance="+clearance);
    }
}
