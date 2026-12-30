package cn.crownatlas;

import static java.lang.Math.*;

/** Mooring posts already occupy these cells. Keep the crane, west bird
 * perch, first-player sight line, ramps and water ladders as they were. */
final class PierLights {
    private PierLights(){}
    static boolean add(int u,int v){
        if(u==-30)return v==192||v==204;
        if(u==32)return v==186;
        return u==26&&v==174;
    }
    static boolean lime(int u,int v){
        if(u==-24&&v==192)return false;
        return abs(u)==4||u==-30||u==32||v==216||add(u,v);
    }
    static int height(HarbourPlan h,int side){
        if(h.id==7)return 98;
        if(side<0)return switch(h.id){
            case 0->78;
            case 1->74;
            case 2->72;
            case 3->81;
            case 4->77;
            case 5->105;
            case 6->73;
            case 8->82;
            default->throw new IllegalArgumentException("unknown harbour");
        };
        return switch(h.id){
            case 2->72;
            case 6->73;
            case 1,5->75;
            default->75;
        };
    }
    // Smoothed, deterministic edge colours only. Clothing, signal flags
    // and the light source itself retain the palette of the port.
    static double fade(double distance,double end,double width){
        double t=min(1,max(0,(end-distance)/width));
        return t*t*(3-2*t);
    }
}
