package cn.crownatlas;

import static java.lang.Math.*;

/** A traveller makes room, then the handler acknowledges them. These
 * transient offsets are cosmetic; they never alter the itinerary clock. */
final class RoadSalute {
    // Private to Wayfarer.handleEntityEvent, not animation or item ids.
    static final byte WAVE=-81, HOOD=-82, LEFT=-83, RIGHT=-84;
    static final int REPLY=10;
    static boolean event(byte code){return code>=RIGHT&&code<=WAVE;}
    static boolean nod(byte code){return code==LEFT||code==RIGHT;}
    static int duration(byte code){return nod(code)?19:26;}
    private static float ease(float x){
        x=max(0,min(1,x));return x*x*(3-2*x);
    }
    static float motion(byte code,float t){
        return ease(t/(nod(code)?6:8))*ease((duration(code)-t)/(nod(code)?8:9));
    }

    /** Require an actual approach, not a look at a static pair. A changed
     * speaker, conversation, missed scan or withdrawn hand cancels a cue.
     * The cooldown survives re-entry into view, along with the itinerary. */
    private int candidate=-1,partner=-1;
    private long at=-12,began=-200;
    private double where=Double.NaN;
    private byte reply;
    boolean pending(){return partner>=0;}
    int partner(){return partner;}
    boolean available(long time,double x){
        return !pending()&&time-began>=160&&(Double.isNaN(where)||abs(x-where)>=9);
    }
    boolean approaching(int id,long time,double x,double d,double side){
        if(id<0||!available(time,x)||!(d>=2.35&&d<=4.5&&abs(side)>=1.12&&abs(side)<=2.2))return false;
        if(d>3.32){
            at=time;candidate=id;
            return false;
        }
        if(id!=candidate||time-at!=5)return false;
        candidate=-1;partner=id;
        began=time;where=x;
        reply=side<0?LEFT:RIGHT;
        return true;
    }
    byte answer(long time,boolean free){
        if(!pending())return 0;
        if(!free||time<began||time-began>REPLY){clear();return 0;}
        if(time-began<REPLY)return 0;
        partner=-1;
        return reply;
    }
    void clear(){candidate=partner=-1;}
}
