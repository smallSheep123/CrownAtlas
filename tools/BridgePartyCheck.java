package cn.crownatlas;

import java.util.UUID;
import static java.lang.Math.*;

/** Route and approach checks. Actual block collision, menus, unload and
 * client tracking are integration checks in a running server. */
public final class BridgePartyCheck {
    private static int checks,steps;
    private static double peak,shortest=Double.POSITIVE_INFINITY,clearance=Double.POSITIVE_INFINITY;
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
    private static void approach(){
        var watch=new RoadApproach();
        check(watch.entry(11,200*200,0,96)==RoadApproach.Entry.WAIT,"remote spawned");
        check(watch.entry(31,111*111,0,96)==RoadApproach.Entry.WAIT,"outside active radius");
        check(watch.entry(51,99*99,70*70,96)==RoadApproach.Entry.WAIT,"spectator saw pop-in");
        check(watch.entry(71,98*98,120*120,96)==RoadApproach.Entry.OUTSIDE_TRACKING,"missed approach");
        check(watch.entry(91,55*55,0,96)==RoadApproach.Entry.NORMAL_VIEW,"skipped visibility test");
    }
    public static void main(String[] args){
        identity();approach();
        for(boolean back:new boolean[]{false,true}){
            for(boolean woods:new boolean[]{false,true})
                for(int side:new int[]{0,PackRoad.SHOULDER,-PackRoad.SHOULDER})travel(woods,back,side);
            for(int flank:new int[]{-1,0,1})passing(back,flank);
        }
        System.out.println("BRIDGE_PARTY_CHECK checks="+checks+" steps="+steps+
                " peak="+peak+" rope="+shortest+" clearance="+clearance);
    }
}
