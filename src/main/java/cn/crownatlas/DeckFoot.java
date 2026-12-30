package cn.crownatlas;

/** The deck moves faster than a person walking on it. Interpolate steps in
 * metres on that deck, apart from the vessel's own network interpolation.
 * One entity id and two signed local offsets fit in one tracked long. */
final class DeckFoot {
    private static final double SCALE=2048;
    private int hull;
    private double u,v;
    private int last,raised;

    // Only a presentation blend. A short alert can reverse part way up.
    void guard(boolean danger){
        last=raised;
        raised=danger?Math.min(8,raised+1):Math.max(0,raised-1);
    }
    float brace(float partial){
        float t=(last+(raised-last)*Math.max(0,Math.min(1,partial)))/8;
        return t*t*(3-2*t);
    }

    static long pack(int ship,double u,double v){
        return (long)ship<<32 | (Math.round(u*SCALE)&0xffffL)<<16 | Math.round(v*SCALE)&0xffffL;
    }
    static int vessel(long sample){return (int)(sample>>>32);}
    double u(){return u;}
    double v(){return v;}
    void follow(long sample){
        double a=(short)(sample>>>16)/SCALE,b=(short)sample/SCALE;
        int id=vessel(sample);
        if(hull!=id){
            last=raised=0;
            hull=id;u=a;v=b;
            return;
        }
        // Duel footwork travels at most .11 m per tick. Absorb batched
        // samples gradually, without forecasting a step into another player.
        double d=Math.hypot(a-u,b-v);
        if(d<=.16){u=a;v=b;return;}
        u+=(a-u)*.16/d;
        v+=(b-v)*.16/d;
    }
}
