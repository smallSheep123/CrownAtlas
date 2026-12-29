package cn.crownatlas;

import net.minecraft.client.Minecraft;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Observe the same point on a moving deck, independent of heading and ping.
 * Only voyage_drift suppresses ticks, only for the local hull's interpolation.
 * Forge still delivers real lerpTo packets, player physics and server ticks. */
final class AtlasSmokeDrift {
    private static final int[] AT_METRES={150,250,375,530};
    private static final int[] HOLD_TICKS={8,12,8,12};
    private Windship held;
    private ShipFrame last;
    private int clock,missed,packetPeak,shots,warnings,streak,longest,unsupported;
    private int round,remaining,catching,settled;
    private double u0,v0,peak,step,lag,stallLag,lagPeak,catchup;
    private boolean reached;

    void release(){
        if(held!=null){held.canUpdate(true);held=null;}
    }
    // Reset the baseline only after an intentional walk. Keep the worst offset and all warnings.
    void leavePost(){last=null;clock=streak=0;}

    void observe(Minecraft mc,Windship ship,VesselCourse course,boolean simulate){
        // Let forward inertia from walking and recoil from sparring dissipate.
        if(++clock<30)return;
        var p=mc.player;
        var f=ship.frame();
        double u=f.u(p.getX(),p.getZ()),v=f.v(p.getX(),p.getZ());
        if(last==null){
            u0=u;v0=v;missed=ship.missedDeckFrames();
            check(!simulate||v>5.5,"not at bow u="+u+" v="+v);
            log("VOYAGE_IDLE_START along="+course.progress()+" u="+u+" v="+v+" missed="+missed);
        }else step=max(step,hypot(f.x()-last.x(),f.z()-last.z()));
        double offset=hypot(u-u0,v-v0);
        lag=hypot(f.x()-course.x(),f.z()-course.z());
        lagPeak=max(lagPeak,lag);
        peak=max(peak,offset);
        packetPeak=max(packetPeak,ship.packetPeak());
        boolean grounded=p.onGround()&&abs(p.getY()-SailingLane.DECK_Y)<.04&&ship.aboard(p);
        if(!grounded)unsupported++;
        if((clock-30)%40==0){
            shots++;
            boolean warn=offset>.85;
            if(warn)warnings++;
            streak=warn?streak+1:0;
            longest=max(longest,streak);
            log((warn?"VOYAGE_IDLE_WARN":"VOYAGE_IDLE")+" t="+clock+" along="+course.progress()+
                    " u="+u+" v="+v+" offset="+offset+" ground="+grounded+" lag="+lag+
                    " packetPeak="+packetPeak+" missed="+(ship.missedDeckFrames()-missed));
        }
        if(simulate){
            check(mc.level==ship.level()&&ship.level().isClientSide&&mc.isSameThread(),"wrong delay target");
            check(p.input.forwardImpulse==0&&p.input.leftImpulse==0&&!p.input.jumping,"input at bow");
            check(ship.missedDeckFrames()==missed&&step<=DeckMotion.STRIDE+.0001,"deck reset or jumped "+step);
            if(held!=null){
                check(held==ship&&!ship.canUpdate()&&last.equals(f),"client hull moved during hold");
                if(--remaining==0){
                    release();
                    stallLag=lag;
                    log("VOYAGE_HOLD_END round="+round+" ticks="+HOLD_TICKS[round]+" along="+course.progress()+
                            " lag="+lag+" offset="+offset+" packetPeak="+packetPeak+" ground="+grounded);
                    catching=1;
                    reached=false;
                }
            }else if(catching>0){
                if(!reached&&lag<1.25){
                    reached=true;
                    catchup=max(catchup,catching);
                    log("VOYAGE_CAUGHT round="+round+" ticks="+catching+" lag="+lag+" offset="+offset);
                }
                if(++catching>50){
                    boolean recovered=reached&&stallLag>2&&lag<2.6&&offset<=.85&&grounded;
                    if(recovered)settled++;
                    log("VOYAGE_RECOVERY round="+round+" pass="+recovered+" lag="+lag+" offset="+offset+
                            " step="+step+" ground="+grounded);
                    round++;
                    catching=0;
                }
            }else if(round<AT_METRES.length&&course.progress()>=AT_METRES[round]){
                check(ship.canUpdate()&&course.progress()<600,"missed hold");
                remaining=HOLD_TICKS[round];
                held=ship;
                held.canUpdate(false);
                log("VOYAGE_HOLD round="+round+" ticks="+remaining+" along="+course.progress()+
                        " lag="+lag+" u="+u+" v="+v+" offset="+offset+" ground="+grounded);
            }
        }
        last=f;
    }

    boolean verify(boolean simulate){
        boolean pass=shots>=25&&longest<3;
        if(simulate)pass&=held==null&&round==AT_METRES.length&&settled==round&&unsupported==0&&
                packetPeak>=8&&peak<=.85&&step<=DeckMotion.STRIDE+.0001;
        log("VOYAGE_IDLE_END pass="+pass+" samples="+shots+" warnings="+warnings+" longest="+longest+
                " maxOffset="+peak+" maxStep="+step+" unsupported="+unsupported+" maxLag="+lagPeak+
                " packetPeak="+packetPeak+" recovered="+settled+"/"+round+" maxCatchupTicks="+catchup);
        return pass;
    }
}
