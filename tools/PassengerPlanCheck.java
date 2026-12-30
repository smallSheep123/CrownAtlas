package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import static cn.crownatlas.PassengerPlan.*;
import static cn.crownatlas.PassengerPlan.Stop.*;

/** Run with the compiled game-independent navigation classes. No world,
 * entity, artificial pose, movement shortcut or clock is used. */
public final class PassengerPlanCheck {
    private static int sights,warnings,checks;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static ArrayList<VesselCourse> sail(int from,int to,int sail){
        var c=VesselCourse.start(from,to).order(false,sail,0,false);
        var steps=new ArrayList<VesselCourse>();
        steps.add(c);
        while(!c.arrived()){
            var next=c.tick();
            if(next.progress()<=c.progress()||steps.size()>100000)throw new AssertionError("stalled "+c);
            steps.add(c=next);
        }
        return steps;
    }
    private static int crossing(List<VesselCourse> steps,double along){
        int lo=0,hi=steps.size()-1;
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            if(steps.get(mid).progress()<along)lo=mid+1;
            else hi=mid;
        }
        return lo;
    }
    private static void expected(Trip trip,List<VesselCourse> steps,int from,int to,Stop stop,int site){
        check(trip!=null&&trip.stop()==stop&&trip.site()==site,"wrong stop "+trip);
        check(trip.start().equals(steps.get(from))&&trip.end().equals(steps.get(to))&&
                trip.elapsed()==to-from&&to>from,"wrong time or position "+trip);
    }
    private static void frames(List<VesselCourse> steps){
        var start=steps.get(0);
        var gone=begin(start,false,false);
        check(gone!=null&&!gone.advance(0)&&gone.elapsed()==0,"empty frame");
        check(!gone.advance(57)&&gone.elapsed()==57&&gone.result()==null,"unfinished result");
        gone.cancel();
        check(gone.advance(5000)&&gone.elapsed()==57&&gone.result()==null,"cancelled trip advanced");
        var cursor=begin(start,false,false);
        int n=0;
        while(!cursor.advance(n++%2==0?511:1024)){
            check(cursor.result()==null&&cursor.elapsed()<steps.size()-1,"partial commitment");
            check(n<300,"stuck planner");
        }
        var finished=cursor.result();
        expected(finished,steps,0,steps.size()-1,PORT,-1);
        check(cursor.advance(999)&&cursor.result()==finished&&cursor.elapsed()==finished.elapsed(),"poll charged twice");
        check(finished.equals(plan(start,false,false)),"frame budget changed docking");
        cursor.cancel();
        check(cursor.advance(1)&&cursor.result()==null,"discarded plan remains claimable");
    }
    private static void leg(int from,int to){
        var steps=sail(from,to,2);
        var departure=steps.get(0);
        int last=steps.size()-1;
        check(begin(departure.halt(),true,false)==null&&begin(steps.get(last),true,false)==null,"anchored");
        var mid=steps.get(last/2);
        check(begin(mid.order(true,2,0,false),true,false)==null&&
                begin(mid.order(false,2,0,true),false,false)==null&&
                begin(mid.order(false,0,0,false),false,true)==null,"wrong control");
        var turn=mid.order(true,2,1,false).tick().handover(true);
        check(begin(turn,false,false)==null,"helm recovery");
        frames(steps);
        int reverse=crossing(steps,SailingLane.between(from,to).asternAt());
        check(steps.get(reverse).speed()==0&&!steps.get(reverse).arrived()&&
                steps.get(reverse+1).speed()<0,"missing backing leg");
        expected(plan(steps.get(reverse),true,false),steps,reverse,last,PORT,-1);
        expected(plan(steps.get(last-1),false,false),steps,last-1,last,PORT,-1);

        int station=OffingCourse.station(from,to);
        int moment=crossing(steps,station);
        var danger=plan(departure,false,true);
        check(danger!=null&&danger.stop()==DANGER,"no warning");
        int wake=danger.elapsed(),lead=moment-wake;
        expected(danger,steps,0,wake,DANGER,-1);
        check(lead>=220&&lead<300&&wake>0,"warning too early or late");
        var gate=steps.get(moment);
        check(OffingCourse.begin(gate,1,true,0,0,p->true)==null,"first crossing raided");
        check(OffingCourse.begin(steps.get(moment-1),2,true,0,0,p->true)==null&&
                OffingCourse.begin(gate,2,true,0,0,p->true)!=null&&
                OffingCourse.begin(steps.get(moment+1),2,true,0,0,p->true)==null,"missed exact gate");
        for(int k=wake;k<=moment;k++)
            check(begin(steps.get(k),true,true)==null&&begin(steps.get(k),false,true)==null,"slept through danger");
        expected(plan(steps.get(wake-1),true,true),steps,wake-1,wake,DANGER,-1);
        expected(plan(steps.get(moment+1),false,false),steps,moment+1,last,PORT,-1);
        check(!warning(steps.get(wake-1))&&warning(steps.get(wake))&&warning(gate)&&
                !warning(steps.get(moment+1)),"incorrect warning display");
        warnings++;

        int previous=0;
        for(var site:SeaEncounterRoute.sites(from,to)){
            var trip=plan(steps.get(previous),true,false);
            int index=crossing(steps,site.along()-75);
            expected(trip,steps,previous,index,SIGHT,site.index());
            var end=trip.end();
            check(site.equals(MooringPass.at(end))&&MooringPass.arrival(site,end),"unreachable sight "+site);
            check(site.along()-end.progress()>74.5&&site.along()-end.progress()<=75,"sight distance");
            var first=plan(steps.get(previous),true,true);
            if(previous<wake&&wake<index)expected(first,steps,previous,wake,DANGER,-1);
            else check(trip.equals(first),"risk changed an earlier sight");
            previous=index;
            sights++;
        }
        expected(plan(steps.get(previous),true,false),steps,previous,last,PORT,-1);
        System.out.printf("%d->%d ticks=%d station=%d wake=%.3f lead=%d sites=%d%n",
                from,to,last,station,danger.end().progress(),lead,SeaEncounterRoute.sites(from,to).size());
    }
    public static void main(String[] args){
        check(plan(null,true,true)==null,"empty course");
        for(int mask=0;mask<32;mask++)for(int n=0;n<=3;n++)
            check(solo((mask&1)!=0,(mask&2)!=0,(mask&4)!=0,n,(mask&8)!=0,(mask&16)!=0)
                    ==(mask==26&&n==1),"non-private server or absent owner");
        for(int leg:new int[]{45,54,67,76,78,87}){
            leg(leg/10,leg%10);
            var slow=sail(leg/10,leg%10,1);
            expected(plan(slow.get(0),false,false),slow,0,slow.size()-1,PORT,-1);
        }
        check(sights==24&&warnings==6,"service coverage");
        System.out.printf("PASS passenger checks=%d sights=%d warnings=%d%n",checks,sights,warnings);
    }
}
