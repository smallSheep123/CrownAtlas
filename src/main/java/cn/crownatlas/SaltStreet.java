package cn.crownatlas;

/** Salt Cliff, in the local frame of harbour 6. Routes have a covered
 * workplace at zero, a field stop at the far end, and a sheltered night
 * branch from zero. No connection to the ship's load or the player's purse. */
final class SaltStreet {
    static final String SALTER="saltstreet/salter", FACTOR="saltstreet/factor";
    record Point(int u,int v,int y,float yaw){
        Point(int u,int v){this(u,v,v<150?67:66,0);}
    }
    record Job(String id,String stem,int homePause,int awayPause,Point rest,Point... path){
        int away(){return path.length-1;}
        int night(){return path.length;}
        int parent(int node){return node==night()?0:Math.max(0,node-1);}
        Point point(int node){return node==night()?rest:path[node];}
    }
    // Pass through the middle of the white store's doorway, then follow the
    // pale fan of paving to the dry salt on the far side of the western bed.
    static final Job PAN=new Job(SALTER,"saltstreet.salter",134,109,
            new Point(-66,116,67,8),new Point(-63,117,67,135),new Point(-62,123),
            new Point(-60,127),new Point(-55,131),new Point(-49,134),new Point(-46,136));
    // The counting booth has a western opening. Descend the public steps
    // one file east of the centre. Row 173 is water east of -24, so first
    // follow the T-head past it, then turn back to the crane's tread wheel.
    static final Job CRANE=new Job(FACTOR,"saltstreet.factor",184,132,
            new Point(19,140,67,-70),new Point(20,139),new Point(17,139),new Point(12,145),
            new Point(1,147),new Point(1,154),new Point(1,163),new Point(0,168),
            new Point(-10,168),new Point(-20,168),new Point(-26,168),new Point(-26,175),
            new Point(-23,175,66,-15));
    static Job job(String id){return SALTER.equals(id)?PAN:FACTOR.equals(id)?CRANE:null;}
    static boolean bundleAt(int stop,int remaining,boolean loaded){
        return stop==PAN.away()&&remaining<=18||loaded&&stop==0&&remaining>PAN.homePause()-16;
    }
    private SaltStreet(){}
}
