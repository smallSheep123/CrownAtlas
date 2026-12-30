package cn.crownatlas;

import static java.lang.Math.*;

/** The line has a fixed wet end in world coordinates. The sounding and
 * the short forward sweep are separate: a safe cast says nothing about
 * tomorrow's course. No unloaded column ever counts as deep water. */
final class Sounding {
    private Sounding(){}
    static final int MIN=285,MAX_DEPTH=128,UNKNOWN=-1,SLACK=55;
    private static final int WARN=5;
    enum Advice { DEEP, SHOAL, PORT, STARBOARD }
    // DEEP means no forward warning on the wire, not that the cursor
    // column is safe. A blind or truncated turn can still give a real cast.
    static boolean near(int depth,Advice advice){return depth>0&&depth<=WARN&&advice==Advice.DEEP;}
    record Lead(int side,double x,double z,int depth,int fall){
        boolean clear(ShipFrame f){
            return side*f.u(x,z)>5.35&&abs(f.v(x,z))<37;
        }
        boolean ready(long elapsed){return elapsed>=fall&&elapsed<=fall+SLACK;}
    }
    record Reading(int depth,Advice advice,int ahead){}
    @FunctionalInterface interface Columns {
        // Count source water down from the actual sea surface, up to cap.
        // 0 means dry; -1 means missing. A waterlogged wall is not water.
        int depth(int x,int z,int cap);
    }
    static boolean waters(VesselCourse c){
        return !c.manual()&&!c.pilotage()&&c.progress()>=MIN&&
                SailingLane.between(c.from(),c.to()).length()-c.progress()>=MIN;
    }
    static int station(ShipFrame f,double x,double z){
        double u=f.u(x,z),v=f.v(x,z);
        return abs(u)<2.25||abs(u)>4.32||v<5.45||v>8.40?0:u>0?1:-1;
    }
    static boolean aimed(ShipFrame f,int side,double lx,double ly,double lz){
        return abs(side)==1&&ly<=-.24&&ly>=-.93&&
                (f.c()*lx+f.s()*lz)*side>=.52*hypot(lx,lz);
    }
    static Lead cast(ShipFrame f,int side,Columns water){
        if(abs(side)!=1)return null;
        double x=f.wx(side*7.4,12.5),z=f.wz(side*7.4,12.5);
        int depth=water.depth((int)floor(x),(int)floor(z),MAX_DEPTH);
        if(depth<1||depth>=MAX_DEPTH)return null;
        return new Lead(side,x,z,depth,14+min(27,(depth+1)/2));
    }
    private static int under(ShipFrame f,Columns water){
        int low=WARN+3;
        for(int i=-1;i<=1;i++){
            int d=water.depth((int)floor(f.wx(i*3.6,0)),(int)floor(f.wz(i*3.6,0)),WARN+3);
            if(d<0)return UNKNOWN;
            low=min(low,d);
        }
        return low;
    }
    // Allow the time to walk aft and put the wheel over. Test the actual
    // rudder, chart guard and turning circle, not a parallel strip that a
    // skipper cannot reach. Only a completed cast runs this scan.
    private record Path(int low,boolean complete){}
    private static Path path(VesselCourse start,int turn,Columns water){
        var c=start.anchor()?start.order(true,2,0,false):start;
        double next=15,run=0;
        int low=WARN+3;
        for(int t=0;t<360;t++){
            if(t==78&&turn!=0)c=c.order(true,2,-turn,false);
            var n=c.tick();
            if(n.anchor()||n==c||n.pilotage())return new Path(low,false);
            run+=hypot(n.x()-c.x(),n.z()-c.z());c=n;
            if(run<next)continue;
            int d=under(ShipFrame.of(c.x(),c.z(),c.yaw()),water);
            if(d<0)return new Path(low,false);
            low=min(low,d);
            if(next>=69)return new Path(low,true);
            next+=3;
        }
        return new Path(low,false);
    }
    static Reading reel(Lead lead,VesselCourse c,Columns water){
        if(!lead.clear(ShipFrame.of(c.x(),c.z(),c.yaw()))||
                water.depth((int)floor(lead.x),(int)floor(lead.z),MAX_DEPTH)!=lead.depth)return null;
        Path straight=path(c,0,water);
        if(straight.low>WARN)return new Reading(lead.depth,Advice.DEEP,0);
        Path left=path(c,1,water),right=path(c,-1,water);
        Advice advice=Advice.SHOAL;
        if(straight.complete&&left.complete&&right.complete){
            if(left.low>=max(WARN+2,right.low+2))advice=Advice.PORT;
            if(right.low>=max(WARN+2,left.low+2))advice=Advice.STARBOARD;
        }
        return new Reading(lead.depth,advice,straight.low);
    }
}
