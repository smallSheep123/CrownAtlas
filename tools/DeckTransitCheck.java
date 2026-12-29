package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;

/** Real chart, deck motion, work schedules and boarding lanes. Compare a
 * three-step world-space mob interpolation with the same hull-relative sample.
 * No Minecraft process, clock, saved data or game assets are required. */
public final class DeckTransitCheck {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static int landings,cancellations,missed;
    private static final class Stats {
        int samples,turns;
        double world,bound,late,straight,steering;
        void sample(double old,double fresh,double batch,boolean turn){
            samples++;world=max(world,old);bound=max(bound,fresh);late=max(late,batch);
            if(turn){
                turns++;
                steering=max(steering,old);
                straight=max(straight,fresh);
            }
        }
        void report(String name){
            System.out.printf(Locale.ROOT,"TRANSIT %s samples=%d fastTurns=%d world=%.4f hull=%.4f "+
                    "turnOld=%.4f turnNew=%.4f fourTickBatch=%.4f%n",
                    name,samples,turns,world,bound,steering,straight,late);
            check(turns>0&&steering>1&&straight<.17&&bound<.17&&late<.45,"offset "+name);
        }
    }
    private static final Stats crew=new Stats(),guest=new Stats();
    private static final class Trace {
        private final DeckFoot same=new DeckFoot(),batch=new DeckFoot();
        private long sample,slow;
        private double x,z,toX,toZ;
        private int lerp;
        void frame(int t,ShipFrame f,ShipFrame screen,double u,double v,boolean turn,Stats stats){
            long foot=DeckFoot.pack(845,u,v);
            if(sample==0){
                sample=slow=foot;
                x=f.wx(u,v);z=f.wz(u,v);
            }
            // The ordinary mob is updated every two ticks. Include one
            // intermediate step towards the most recent absolute position.
            if((t&1)==0){
                toX=f.wx(u,v);toZ=f.wz(u,v);sample=foot;lerp=3;
            }
            if((t&3)==0)slow=foot;
            if(lerp>0){x+=(toX-x)/lerp;z+=(toZ-z)/lerp;lerp--;}
            same.follow(sample);batch.follow(slow);
            double old=hypot(screen.u(x,z)-u,screen.v(x,z)-v);
            double active=hypot(same.u()-u,same.v()-v);
            stats.sample(old,active,hypot(batch.u()-u,batch.v()-v),turn);
        }
    }
    private static void route(int from,int to,boolean rain){
        int mirror=from==6?1:-1;
        var c=VesselCourse.start(from,to);
        double length=SailingLane.between(from,to).length();
        var team=new ShipWatch();
        team.parcels(1);
        var visitor=(from+to==13&&min(from,to)==6)?new GuestWalk():null;
        if(visitor!=null)visitor.berth(to);
        var motion=new DeckMotion();motion.reset(c.x(),c.z(),c.yaw());
        var people=new Trace[]{new Trace(),new Trace(),new Trace(),new Trace(),new Trace()};
        int berth=0;
        boolean entered=false,exited=false;
        for(int t=0;t<120000;t++){
            double last=c.yaw();
            if(t==205)c=c.order(false,2,0,false);
            if(t>=205&&!c.arrived())c=c.tick();
            boolean arrived=c.arrived(),turn=abs(c.speed())>.35&&abs(IEEEremainder(c.yaw()-last,360))>.15;
            if(arrived&&berth++>240)break;
            motion.accept(c.x(),c.z());
            motion.advance(c.yaw(),c.speed());
            var f=ShipFrame.of(c.x(),c.z(),c.yaw());
            var screen=ShipFrame.of(motion.x(),motion.z(),motion.yaw());
            team.clearVisitors();
            if(visitor!=null&&visitor.aboard())team.avoid(mirror*visitor.u(),visitor.v());
            boolean drill=t>=3100&&t<=3380;
            team.flank(drill?-mirror:0);
            team.tick(t>=205&&!arrived,false,false,drill,rain,rain,
                    length-c.progress()<=210?to:from,t<205?0:2,c.progress(),length);
            if(visitor!=null)visitor.clear();
            for(int i=0;i<4;i++){
                var actor=team.hand(i);
                people[i].frame(t,f,screen,actor.u(),actor.v(),turn,crew);
                if(visitor!=null)visitor.avoid(mirror*actor.u(),actor.v());
            }
            if(visitor==null)continue;
            visitor.tick(t<205,arrived,false,t<205||arrived,false,false,rain,
                    !arrived&&length-c.progress()<60,drill?-1:0);
            if(visitor.phase()==GuestWalk.Phase.DECK){
                check(!exited&&visitor.y()==67,"invalid deck binding");
                entered=true;
                people[4].frame(t,f,screen,mirror*visitor.u(),visitor.v(),turn,guest);
            }else if(entered){
                check(arrived,"detached from moving deck");
                exited=true;
            }
        }
        check(berth>240,"did not reach berth");
        if(visitor!=null)check(entered&&exited&&visitor.phase()==GuestWalk.Phase.LANDED,"passenger stranded");
        landings++;
    }
    private static void cancel(){
        for(int withdraw=0;withdraw<480;withdraw++){
            var path=new GuestWalk();path.berth(6);
            for(int t=0;t<withdraw;t++)path.tick(true,false,false,true,false,false,false,false,0);
            boolean deck=path.phase()==GuestWalk.Phase.DECK;
            boolean detached=false;
            for(int t=0;t<360;t++){
                path.withdraw();
                path.tick(true,false,false,true,false,t<5,false,false,0);
                if(path.phase()!=GuestWalk.Phase.DECK)detached=true;
                else check(deck&&!detached&&path.y()==67,"rebound during refund");
                if(path.beyondGate(7))break;
            }
            check(detached&&path.beyondGate(7),"failed refund");
            if(deck)cancellations++;else missed++;
        }
    }
    public static void main(String[] args){
        cancel();
        for(int[] pair:new int[][]{{4,5},{5,4},{6,7},{7,6},{7,8},{8,7}})
            for(boolean wet:new boolean[]{false,true})route(pair[0],pair[1],wet);
        crew.report("crew");guest.report("guest");
        System.out.printf("DECK_TRANSIT arrivals=%d refundsOnDeck=%d refundsOnRamp=%d%n",
                landings,cancellations,missed);
    }
}
