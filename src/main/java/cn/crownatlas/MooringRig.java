package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.WindshipRendererMesh.*;

/** Everything is in target-local metres from sea level, +Z towards its bow.
 * Only a single bound parcel ever moves. The boat and sailor stay put. */
final class MooringRig {
    private MooringRig(){}
    static final double DECK=.90, SAILOR=-.58, MAST=1.32, FLAG=2.51;
    static final float FISH_EYE=.66f, BALE_EYE=1.04f;
    static final int STEPS=16;
    static final float HAND=4.15f;
    static P fairlead(ShipFrame local,ShipFrame ship,int side){
        double x=ship.wx(side*3.60,.60),z=ship.wz(side*3.60,.60);
        return p(local.u(x,z),HAND,local.v(x,z));
    }
    private static double ease(double t){
        t=max(0,min(1,t));
        return t*t*(3-2*t);
    }
    private static P blend(P a,P b,double t,double rise){
        return p(a.x()+t*(b.x()-a.x()),a.y()+t*(b.y()-a.y())+rise,a.z()+t*(b.z()-a.z()));
    }
    record Pose(P base,P hook,P hand,float phase,float gap,float trail){
        // Soften only the close perspective. Keep distant hemp thick enough
        // to read above the sea, and at least 29 mm diameter at the hand.
        float width(int segment){
            return (float)(.5+.5*ease((gap*(segment-.5)/STEPS-1.5)/4));
        }
        // The first metre passes over the main ship's rail. Ease out the
        // slack under load instead of drawing a straight line through it.
        P line(double t){
            double g=min(.4,1.3/max(1,gap));
            double slack=min(1,phase)*(1-.87*ease((phase-1)*4));
            double lift=max(0,HAND-.015-(hand.y()+(hook.y()-hand.y())*g));
            double u=max(0,(t-g)/(1-g));
            var q=blend(hand,hook,t,lift*(t<g?t/g:1-u)-.72*slack*u*(1-u));
            // A loop of line trails aft as the hook flies. Its crest is
            // one third along the line, well behind the moving iron.
            return trail==0?q:p(q.x(),q.y(),q.z()+trail*6.75*t*(1-t)*(1-t));
        }
    }
    static Pose at(boolean fishing,int side,P hand,float phase,float bob){
        float eye=fishing?FISH_EYE:BALE_EYE;
        double sign=hand!=null&&abs(hand.x())>.01?signum(hand.x()):-side;
        var rest=fishing?p(.51*sign,DECK,.21):p(0,.29+bob,.18);
        if(hand==null||phase<0||!Float.isFinite(phase))return new Pose(rest,null,null,-1,0,0);
        phase=min(2,phase);
        var catchPoint=p(rest.x(),rest.y()+eye,rest.z());
        double range=hypot(hand.x()-catchPoint.x(),hand.z()-catchPoint.z());
        if(phase<=1){
            double arch=(3.2+min(1.3,range*.048))*4*phase*(1-phase);
            double flight=4.0*phase*(1-phase);
            double trail=.20*flight*flight*side*hand.x()/max(1,hypot(hand.x(),hand.z()));
            return new Pose(rest,blend(hand,catchPoint,phase,arch),hand,phase,(float)(range*phase),(float)trail);
        }
        // Lift vertically clear of the gunwale, draw across, then lower
        // into the crew's hands. No horizontal drift during either lift.
        double t=phase-1,haul=ease((t-.20)/.65);
        double up=ease((t-.045)/.155),down=ease((t-.85)/.15);
        double rise=up*(fishing?.98:1.36)*(1-haul)+4*haul*(1-haul)*.83+
                (eye+.65)*haul*(1-down);
        var hook=blend(catchPoint,hand,haul,rise);
        return new Pose(p(hook.x(),hook.y()-eye,hook.z()),hook,hand,phase,(float)(range*(1-haul)),0);
    }
}
