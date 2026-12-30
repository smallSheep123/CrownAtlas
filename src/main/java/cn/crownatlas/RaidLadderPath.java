package cn.crownatlas;

import static java.lang.Math.*;

/** Local coordinates of the boarding ladder, valid only while alongside.
 * The two immutable endpoints also drive the client mesh. */
final class RaidLadderPath {
    private RaidLadderPath(){}
    static final double TOP=HookCast.U,BOTTOM=EscortCourse.NEAR-1.26,FORE=1.20;
    static final double HEIGHT=67+HookCast.Y-EscortCourse.DECK,LENGTH=hypot(BOTTOM-TOP,HEIGHT);
    static final int RUNGS=10;
    record Foot(double u,double y,double v){}
    private static double ease(double t){return t*t*(3-2*t);}
    // Progress starts with the thrower still on his feet on the cutter.
    // First six ticks to the gunwale, then 22 climbing and 12 over the rail.
    static Foot foot(int side,double progress){
        if(abs(side)!=1||!Double.isFinite(progress))throw new IllegalArgumentException("boarding path");
        double t=max(0,min(1,progress))*40;
        double u,y;
        if(t<6){
            u=EscortCourse.NEAR-.52-.74*ease(t/6);
            y=EscortCourse.DECK;
        }else if(t<28){
            double s=(t-6)/22;
            u=BOTTOM+(TOP-BOTTOM)*s;
            y=EscortCourse.DECK+HEIGHT*s+.035*abs(sin(s*PI*RUNGS));
        }else{
            double s=(t-28)/12;
            u=TOP+(3.1-TOP)*ease(s);
            // Clear the rail with both boots before dropping to the deck.
            y=67+HookCast.Y+.20*sin(PI*s)-HookCast.Y*ease(max(0,(s-.46)/.54));
        }
        return new Foot(side*u,y,FORE);
    }
}
