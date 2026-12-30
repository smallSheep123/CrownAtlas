package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;

/** Replay ordinary continuous packets delivered in bursts of 1 to 20 ticks.
 * Measure a stationary passenger relative to the physical deck at each step. */
public final class DeckMotionCheck {
    private static void require(boolean pass,String why){if(!pass)throw new AssertionError(why);}
    private static long samples,rejectedBefore;
    private static double drift,stride;
    private static void exercise(SailingLane lane,int burst){
        var c=VesselCourse.start(lane.from(),lane.to()).order(false,2,0,false);
        var blend=new DeckMotion();
        blend.reset(c.x(),c.z(),c.yaw());
        final double localX=-1.5,localZ=6.37;
        var deck=ShipFrame.of(c.x(),c.z(),c.yaw());
        double px=deck.wx(localX,localZ),pz=deck.wz(localX,localZ);
        double oldX=c.x(),oldZ=c.z();
        int delay=0,round=0,settling=0;
        while(!c.arrived()||settling++<40){
            require(++round<100000,"arrival");
            if(!c.arrived()){
                c=c.tick();
                blend.accept(c.x(),c.z());
                if(round%157==42)delay=burst-1;
                if(delay>0){delay--;continue;}
            }
            if(hypot(oldX-c.x(),oldZ-c.z())>=sqrt(3))rejectedBefore++;
            oldX=c.x();oldZ=c.z();
            require(blend.advance(c.yaw()),"ordinary burst rejected");
            var next=ShipFrame.of(blend.x(),blend.z(),blend.yaw());
            double u=deck.u(px,pz),v=deck.v(px,pz);
            double nx=next.wx(u,v),nz=next.wz(u,v);
            drift=max(drift,hypot(next.u(nx,nz)-localX,next.v(nx,nz)-localZ));
            stride=max(stride,hypot(px-nx,pz-nz));
            deck=next;px=nx;pz=nz;
            samples++;
        }
        require(hypot(deck.x()-c.x(),deck.z()-c.z())<1e-7,"lag after landing");
        require(blend.peak()>=burst,"no burst");
    }
    public static void main(String[] args){
        for(var pair:Tidewater.lanes)for(int i=0;i<2;i++){
            var a=Tidewater.cities[pair[i]];
            var b=Tidewater.cities[pair[1-i]];
            for(int burst:new int[]{1,4,8,12,20})exercise(SailingLane.between(a.style(),b.style()),burst);
        }
        var motion=new DeckMotion();
        motion.reset(1000,1000,0);
        motion.accept(1000,1012);
        require(!motion.advance(0),"a disconnected target moved the passenger");
        motion.reset(1000,1000,0);
        require(!motion.advance(180),"a discontinuous turn moved the passenger");
        require(drift<.0001&&stride<1.06&&rejectedBefore>500,"deck drift");
        System.out.printf(Locale.ROOT,"DeckMotionCheck samples=%d burst=1/4/8/12/20 priorSkips=%d maxDrift=%.10f maxStep=%.4f%n",
                samples,rejectedBefore,drift,stride);
    }
}
