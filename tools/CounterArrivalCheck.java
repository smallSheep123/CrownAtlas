package cn.crownatlas;

import static cn.crownatlas.RoadApproach.Entry.*;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/** Offline coverage of the narrow admission band on a straight, clear street.
 * Each real stop, both approach directions, every district scheduling phase.
 * Chunk availability is modelled separately. A player watching a cold chunk
 * is never counted as a safe admission. Use counterreturn for live entities. */
public final class CounterArrivalCheck {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static final int TRACK=96;
    private static final class Coverage {
        int cases,possible,matched,arithmetic,edge;
        void pass(CounterFolk.Member seller,StreetLifeRoutes.Stop stop,int ux,int uz,
                  int start,double speed,int radius,int simulation,int lag){
            cases++;
            var town=Atlas.graph.towns.get(seller.town());
            double px=stop.x()+.5,pz=stop.z()+.5;
            var approach=new RoadApproach();
            boolean active=false,eligible=false,arrived=false;
            for(int step=0;;step++){
                long now=100L+step+start;
                double gap=275-step*speed;
                if(gap<=TRACK)break;
                double x=px+gap*ux,z=pz+gap*uz;
                if(now%20==3&&abs(x-town.x())<radius&&abs(z-town.z())<radius)active=true;
                // Compare against an oracle inspecting every tick, even
                // before the district index would have heard of this rider.
                boolean usable=gap<=99&&abs(floor((x+lag*speed*ux)/16)-floor(px/16))<=simulation&&
                        abs(floor((z+lag*speed*uz)/16)-floor(pz/16))<=simulation;
                if(usable)eligible=true;
                long phase=now+20-seller.slot();
                if(!active||!approach.due(phase,0))continue;
                arithmetic++;
                var decision=approach.entry(phase,gap*gap,Double.POSITIVE_INFINITY,TRACK);
                if(decision==WAIT)continue;
                check(decision==OUTSIDE_TRACKING&&gap<=99,"on-screen entry");
                edge++;
                if(usable){arrived=true;break;}
            }
            if(eligible)possible++;
            if(arrived)matched++;
        }
    }
    private static void compare(double speed,int simulation,int lag){
        var old=new Coverage();
        var live=new Coverage();
        int maxOffset=0;
        for(var member:CounterFolk.ALL){
            var town=Atlas.graph.towns.get(member.town());
            int gate=SettlementPlan.get(member.town()).forum.gate;
            for(var stop:CounterRoute.at(member).stops()){
                double range=max(abs(stop.x()+.5-town.x()),abs(stop.z()+.5-town.z()));
                maxOffset=max(maxOffset,(int)ceil(range));
                for(int side:new int[]{-1,1})for(int phase=0;phase<20;phase++){
                    old.pass(member,stop,DX[gate]*side,DZ[gate]*side,phase,speed,168,simulation,lag);
                    live.pass(member,stop,DX[gate]*side,DZ[gate]*side,phase,speed,CounterDistrict.RADIUS,simulation,lag);
                }
            }
        }
        check(live.possible==old.possible&&live.cases==333*40,"different samples");
        check(live.matched==live.possible,"missed "+(live.possible-live.matched)+" possible entries");
        System.out.println("STALL_ARRIVAL speed="+speed+" simulation="+simulation+" lag="+lag+
                " stops="+live.cases/40+" offset="+maxOffset+" radius="+CounterDistrict.RADIUS+
                " samples="+live.cases+" possible="+live.possible+" index168="+old.matched+
                " current="+live.matched+" distanceChecks="+live.arithmetic+" edgeChecks="+live.edge);
    }
    private static void cold(){
        int observations=0;
        for(var member:CounterFolk.ALL){
            var approach=new RoadApproach();
            for(long t=1;t<=1200;t++){
                long clock=t+20-member.slot();
                boolean due=approach.due(clock,0);
                check(due==(t%20==member.slot()),"slot drift");
                if(due){
                    observations++;
                    check(approach.entry(clock,132*132,Double.POSITIVE_INFINITY,TRACK)==WAIT,"woke a distant stand");
                }
            }
        }
        check(observations==50*60,"cold rate");
        System.out.println("STALL_COLD stands=50 ticks=1200 distanceChecks="+observations+" eligible=0");
    }
    public static void main(String[] args){
        cold();
        for(double pace:new double[]{.21585,.28065,.72,.75})compare(pace,6,2);
        compare(.72,5,2);
        compare(.72,8,0);
    }
}
