package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.RoadApproach.Entry.*;

/** JDK 17. Compare the old straight, unoccluded sight line against the new
 * gate. Ticking gaps are separate from admission, just as on the server. */
public final class RoadApproachCheck {
    record Pass(long tick,double gap,int cold,int checks){}
    private static void require(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private static Pass pass(boolean old,double start,double target,int phase,double speed,int tickDistance,
                             int view,int lag){
        RoadApproach a=new RoadApproach();
        int cold=0,checks=0;
        for(long tick=phase;tick<phase+900;tick++){
            if(old?(tick+27)%20!=0:!a.due(tick,9))continue;
            checks++;
            double player=start+speed*max(0,tick-phase-lag);
            double npc=target-(tick-phase)*.075;
            double dx=npc-player;
            var gate=old?(abs(dx)<=88?NORMAL_VIEW:WAIT):a.entry(tick,dx*dx,Double.POSITIVE_INFINITY,view);
            if(gate==WAIT)continue;
            require(abs(dx)<100,"outside retirement distance");
            if(gate==OUTSIDE_TRACKING)require(abs(dx)>view,"visible edge");
            double last=start+speed*max(0,tick-phase-2*lag);
            if(abs(floor(npc/16)-floor(last/16))>tickDistance){cold++;continue;}
            // Within normal range: an unobstructed front view and the
            // first 3 m in any direction always suppress materialization.
            if(gate==NORMAL_VIEW&&dx>=-3)continue;
            return new Pass(tick,dx,cold,checks);
        }
        throw new AssertionError("never met");
    }
    private static void compare(int simulation,int track,int lag,double speed){
        int n=0,front=0,oldFront=0,cold=0,attempts=0,eligible=0;
        for(int x=-32;x<32;x++)for(int phase=0;phase<60;phase++){
            var old=pass(true,x+.5,x+145.25,phase,speed,simulation,track,lag);
            var next=pass(false,x+.5,x+145.25,phase,speed,simulation,track,lag);
            // Compare to an oracle inspecting the chunk gap every tick.
            // A short simulation can cover only a subset of the tracking
            // circle. Never claim those cases are safe materializations.
            boolean possible=false;
            for(int t=0;t<900;t++){
                double p=x+.5+speed*max(0,t-lag),npc=x+145.25-t*.075;
                if(npc-p<=track)break;
                if(npc-p>99)continue;
                double applied=x+.5+speed*max(0,t-2*lag);
                if(abs(floor(npc/16)-floor(applied/16))<=simulation){possible=true;break;}
            }
            if(possible)eligible++;
            n++;cold+=next.cold;attempts+=next.checks;
            if(old.gap>0)oldFront++;
            if(next.gap>0)front++;
            require(next.gap>track||next.gap<-3,"popped into view");
        }
        require(oldFront==0,"old sight line");
        require(front==eligible,"missed available window "+front+"/"+eligible);
        System.out.printf(java.util.Locale.ROOT,
                "PASS sim=%d track=%d lag=%d speed=%.3f front=%d/%d possible=%d old=%d cold=%d arithmetic=%d%n",
                simulation,track,lag,speed,front,n,eligible,oldFront,cold,attempts);
    }
    private static void multi(){
        int calls=0;
        for(int range:new int[]{48,64,80,96,128,192})for(int ring=1;ring<=120;ring++)
            for(int other=1;other<=120;other++)for(boolean spectator:new boolean[]{false,true}){
                var a=new RoadApproach();
                a.entry(100,121*121,121*121,range);
                double nearest=spectator?ring:min(ring,other);
                var e=a.entry(120,nearest*nearest,spectator?other*other:Double.POSITIVE_INFINITY,range);
                if(e==OUTSIDE_TRACKING)require(ring>range&&other>range&&nearest<=99,"second observer");
                if(nearest<=88&&min(ring,other)<=range)require(e==NORMAL_VIEW,"lost occlusion guard");
                if(nearest>99)require(e==WAIT,"overshoot");
                calls++;
            }
        var far=new RoadApproach();
        int checks=0;
        for(int i=0;i<120000;i++)if(far.due(i,9)){
            checks++;
            require(far.entry(i,200*200,1,96)==WAIT,"far observer");
        }
        require(checks==6000,"distant polling rate");
        for(int i=0;i<1000;i++)for(int gap=97;gap<=115;gap++)
            require(far.entry(120000L+i*20+gap,gap*gap,Double.POSITIVE_INFINITY,96)!=OUTSIDE_TRACKING||
                    gap==97,"departing walker");
        System.out.println("OBSERVERS cases="+calls+" distant="+checks+"/120000");
    }
    public static void main(String[] args){
        for(int tracking:new int[]{96,80}){
            var old=pass(true,21.5,169.25378874876466-540*.075,540,.215859,tracking/16,tracking,0);
            var now=pass(false,21.5,169.25378874876466-540*.075,540,.215859,tracking/16,tracking,0);
            require(old.gap<-3&&now.gap>tracking,"Green village first encounter");
            System.out.println("HELLO tracking="+tracking+" old="+old+" now="+now);
        }
        multi();
        for(double move:new double[]{.215859,.281,.712})for(int lag:new int[]{0,5,12}){
            compare(6,96,lag,move);
            compare(5,80,lag,move);
            compare(5,96,lag,move);
            compare(7,96,lag,move);
        }
    }
}
