package cn.crownatlas;

/** Identity is stable when a thrower leaves the cutter. Slot zero is
 * forward, +1 port and -1 starboard. The key, never passenger order,
 * decides where to put an actor after entity tracking resumes. */
final class RaidSeats {
    private RaidSeats(){}
    static final double SEAT=.58,BENCH=-.35;
    static int company(String key){
        if(!key.startsWith("deck/raid/")||key.length()<13||key.charAt(11)!='/')return 0;
        int n=key.charAt(10)-'0';
        return n>=1&&n<=3?n:0;
    }
    static int row(String key){return key.startsWith("port/",12)?1:key.startsWith("star/",12)?-1:0;}
    static double u(int side,int row){return row==0?-side*.52:row*SEAT;}
    static double v(int row){return row==0?RaidLadderPath.FORE:BENCH;}
}
