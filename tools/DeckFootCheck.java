package cn.crownatlas;

import static java.lang.Math.*;

/** Plain JDK 17. Replays the Salt Cliff drill from the measured player
 * position. The simulated camera aims at the actor as seen on the deck.
 * No alternate facing threshold, guard window or enemy action is used. */
public final class DeckFootCheck {
    private static final double PX=-2.765510863070646,PZ=4.783775273262451;
    private static double smallest=1,largest,step,settled;
    private static int runs,braces,attacks,ticks;
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static double dot(double u,double v,double a,double b){
        return (u*a+v*b)/(hypot(u,v)*hypot(a,b));
    }
    private static void samples(){
        var at=new DeckFoot();
        int id=1;
        for(double u=-4.5;u<4.5;u+=.09)for(double v=-12;v<12;v+=.17){
            id+=73;
            long s=DeckFoot.pack(id,u,v);
            check(DeckFoot.vessel(s)==id,"wrong ship");
            at.follow(s);
            check(hypot(at.u()-u,at.v()-v)<.00035,"signed sample or hull handoff");
        }
        // With a five-tick visual delay and .50 m/tick speed, the old
        // world-space interpolation put the first thrust behind our back.
        double du=.609,dv=2.024;
        check(dot(du,dv-2.5,du,dv-.5)<.25,"missing fast-ship control");
        check(dot(du,dv-.85,du,dv-.17)>.25,"slow-ship control");
    }
    private static void avoid(SparFloor f,boolean guest){
        f.scene(1,PX,PZ);
        f.avoid(0,-9.25);f.avoid(2.75,-6.5);
        f.avoid(-2.75,2.75);f.avoid(2.75,6.5);
        if(guest)f.avoid(3,4.50);
    }
    private static void bout(double speed,double rate,int delay,int batch,boolean guest){
        var foe=new DeckSpar(0);
        var floor=foe.floor;
        avoid(floor,guest);
        check(foe.place(PX,PZ),"spawn");
        var local=new DeckFoot();
        long[] history=new long[260];
        long guard=-100,packet=DeckFoot.pack(332,floor.x,floor.z);
        int score=0;
        double u=floor.x,v=floor.z;
        // On the server, the opponent is still at the previous tick's
        // world position until the exchange is evaluated.
        var last=ShipFrame.of(-16380.5,11973.5,169);
        double angle=169;
        for(int t=0;t<history.length&&score<3;t++){
            angle+=rate;
            var now=ShipFrame.of(last.wx(0,speed),last.wz(0,speed),(float)angle);
            var client=ShipFrame.of(now.wx(0,speed*2),now.wz(0,speed*2),(float)(angle+rate*2));
            history[t]=DeckFoot.pack(332,floor.x,floor.z);
            if(t>=delay&&(t-delay)%batch==0)packet=history[t-delay];
            local.follow(packet);
            double d=hypot(local.u()-u,local.v()-v);
            step=max(step,d);check(d<=.16001,"unbounded stride");
            u=local.u();v=local.v();
            largest=max(largest,hypot(u-floor.x,v-floor.z));
            double lookX=client.wx(u,v)-client.wx(PX,PZ),lookZ=client.wz(u,v)-client.wz(PX,PZ);
            double aim=dot(lookX,lookZ,last.wx(floor.x,floor.z)-now.wx(PX,PZ),
                    last.wz(floor.x,floor.z)-now.wz(PX,PZ));
            boolean facing=aim>.25;
            if(foe.windup==7||foe.windup==1||foe.counter==19){
                smallest=min(smallest,aim);
                settled=max(settled,hypot(u-floor.x,v-floor.z));
                check(facing,"lost facing");
            }
            if(foe.windup==7&&facing)guard=t;
            if(foe.counter==19){
                check(facing&&hypot(u-PX,v-PZ)<2.95,"unreachable reply");
                foe.counter=0;score++;attacks++;
            }
            avoid(floor,guest);
            var action=foe.play(PX,PZ,true,facing&&t-guard<10,score,t>=4?1:0,foe.windup,foe.counter);
            check(action!=DeckSpar.Action.EVADE&&action!=DeckSpar.Action.HIT,"unguarded");
            if(action==DeckSpar.Action.PARRY)braces++;
            ticks++;
            last=now;
        }
        check(score==3,"incomplete bout");
        runs++;
    }
    private static void lowerGuard(){
        var at=new DeckFoot();
        at.follow(DeckFoot.pack(8,1.5,6.5));
        for(int time:new int[]{1,3,7,8,20,200}){
            float last=0;
            for(int tick=0;tick<time+8;tick++){
                at.guard(tick<time);
                check(at.brace(0)==last,"broken pose interpolation");
                for(int sub=1;sub<=4;sub++){
                    float lift=at.brace(sub/4f);
                    check(lift>=0&&lift<=1&&Math.abs(lift-last)<.05f,"arm jump");
                    check(tick<time?lift>=last:lift<=last,"wrong direction");
                    last=lift;
                }
                if(tick==time-1&&time>=8)check(last==1,"no guard");
            }
            check(last==0&&at.u()==1.5&&at.v()==6.5,"feet or stance not recovered");
        }
        at.guard(true);
        at.follow(DeckFoot.pack(12,1.5,6.5));
        check(at.brace(.5f)==0,"stale alarm on hull change");
    }
    public static void main(String[] args){
        lowerGuard();
        samples();
        for(double speed:new double[]{0,.17,.34,.50})
            for(double rate:new double[]{-.85,0,.85})
                for(int delay=0;delay<=5;delay++)
                    for(int batch=1;batch<=4;batch++)
                        for(boolean guest:new boolean[]{true,false})bout(speed,rate,delay,batch,guest);
        check(runs==576&&braces==runs*3&&attacks==braces,"incomplete");
        check(settled<.00035,"unsettled at committed strike");
        System.out.printf(java.util.Locale.ROOT,"DECK_FOOT bouts=%d ticks=%d parries=%d strikes=%d "+
                "minFacing=%.3f maxLocalStep=%.3f maxLaggedOffset=%.3f committedOffset=%.6f%n",
                runs,ticks,braces,attacks,smallest,step,largest,settled);
    }
}
